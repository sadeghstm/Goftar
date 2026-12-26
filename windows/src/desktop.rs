use super::*;
use std::{
    mem::{size_of, zeroed},
    ptr::{null, null_mut},
    sync::{
        atomic::{AtomicBool, Ordering::SeqCst},
        mpsc,
    },
    thread,
    time::Duration,
};
use windows_sys::Win32::{
    Foundation::*,
    Graphics::Gdi::*,
    Media::Audio::*,
    System::{LibraryLoader::GetModuleHandleW, Threading::CreateMutexW},
    UI::{Input::KeyboardAndMouse::*, WindowsAndMessaging::*},
};
static STOP: AtomicBool = AtomicBool::new(false);
fn wide(s: &str) -> Vec<u16> {
    s.encode_utf16().chain([0]).collect()
}
unsafe fn focus() -> (usize, usize) {
    let mut g: GUITHREADINFO = zeroed();
    g.cbSize = size_of::<GUITHREADINFO>() as _;
    GetGUIThreadInfo(0, &mut g);
    (GetForegroundWindow() as _, g.hwndFocus as _)
}
type Target = (usize, usize);
unsafe fn type_text(target: Target, text: &str) -> ResultT<()> {
    if text.is_empty() {
        return Ok(());
    }
    let mut keys = vec![];
    for c in text.encode_utf16().filter(|&v| v >= 32) {
        for flag in [0, KEYEVENTF_KEYUP] {
            let mut k: INPUT = zeroed();
            k.r#type = INPUT_KEYBOARD;
            k.Anonymous.ki.wScan = c;
            k.Anonymous.ki.dwFlags = KEYEVENTF_UNICODE | flag;
            keys.push(k);
        }
    }
    if focus() != target {
        return Err("به دلیل تغییر پنجره، ضبط متوقف شد".into());
    }
    if [VK_CONTROL, VK_MENU, VK_LWIN, VK_RWIN]
        .iter()
        .any(|&v| GetAsyncKeyState(v as i32) < 0)
    {
        return Err("کلیدهای میان‌بر را رها کنید".into());
    }
    if !keys.is_empty()
        && SendInput(keys.len() as _, keys.as_ptr(), size_of::<INPUT>() as _) != keys.len() as u32
    {
        return Err("ویندوز اجازهٔ تایپ در این پنجره را نداد".into());
    }
    Ok(())
}
const COUNT: usize = 64;
const LEN: u32 = size_of::<WAVEHDR>() as _;
struct Mic {
    handle: HWAVEIN,
    headers: Vec<WAVEHDR>,
    audio: Vec<[i16; 640]>,
    prepared: usize,
}
impl Drop for Mic {
    fn drop(&mut self) {
        unsafe {
            if !self.handle.is_null() {
                waveInReset(self.handle);
                for h in &mut self.headers[..self.prepared] {
                    waveInUnprepareHeader(self.handle, h, LEN);
                }
                waveInClose(self.handle);
            }
        }
    }
}
fn check(rc: u32) -> ResultT<()> {
    if rc == 0 {
        Ok(())
    } else {
        Err(format!("میکروفون را بررسی کنید  •  {rc}"))
    }
}
impl Mic {
    unsafe fn start() -> ResultT<Self> {
        let fmt = WAVEFORMATEX {
            wFormatTag: 1,
            nChannels: 1,
            nSamplesPerSec: 16000,
            nAvgBytesPerSec: 32000,
            nBlockAlign: 2,
            wBitsPerSample: 16,
            cbSize: 0,
        };
        let mut m = Self {
            handle: null_mut(),
            headers: vec![zeroed(); COUNT],
            audio: vec![[0; 640]; COUNT],
            prepared: 0,
        };
        check(waveInOpen(&mut m.handle, WAVE_MAPPER, &fmt, 0, 0, 0))?;
        for (h, b) in m.headers.iter_mut().zip(&mut m.audio) {
            h.lpData = b.as_mut_ptr().cast();
            h.dwBufferLength = 1280;
            check(waveInPrepareHeader(m.handle, h, LEN))?;
            m.prepared += 1;
            check(waveInAddBuffer(m.handle, h, LEN))?;
        }
        check(waveInStart(m.handle))?;
        Ok(m)
    }
}
use std::cell::RefCell;
enum Job {
    Load(usize),
    Listen(&'static str, Target, usize),
}
enum Notice {
    Ready,
    Live,
    Preview(String),
    Status(String),
    Done(ResultT<()>),
    Error(String),
}
unsafe fn listen(
    m: &Models,
    lang: &str,
    target: Target,
    mode: usize,
    tx: &mpsc::Sender<Notice>,
) -> ResultT<()> {
    let mut s = session(m, lang, mode)?;
    let mut out = Stream {
        fast: mode == 0,
        ..Default::default()
    };
    // Keep the device responsive even while a long final pass is running.
    let (send, chunks) = mpsc::sync_channel::<Vec<f32>>(300);
    let status = tx.clone();
    let recorder = thread::spawn(move || capture(target, status, send));
    let decoded = (|| -> ResultT<()> {
        for pcm in chunks {
            let events = s.push(&pcm);
            for e in &events {
                if let Event::Partial { open, tail } = e {
                    let mut parts: Vec<_> = tail
                        .iter()
                        .rev()
                        .chain(open.iter().rev())
                        .take(9)
                        .map(|w| w.text.as_str())
                        .collect();
                    parts.reverse();
                    let _ = tx.send(Notice::Preview(parts.join(" ")));
                }
            }
            type_text(target, &out.update(events))?
        }
        Ok(())
    })();
    STOP.store(true, SeqCst);
    let captured = recorder.join().map_err(|_| "خطا در ضبط")?;
    decoded?;
    captured?;
    type_text(target, &out.update(s.finish()))
}
unsafe fn capture(
    target: Target,
    tx: mpsc::Sender<Notice>,
    chunks: mpsc::SyncSender<Vec<f32>>,
) -> ResultT<()> {
    let mut mic = Mic::start()?;
    let _ = tx.send(Notice::Live);
    let mut i = 0;
    let mut remaining = None;
    loop {
        if focus() != target {
            return Err("ضبط با تغییر پنجره متوقف شد".into());
        }
        if STOP.load(SeqCst) && remaining.is_none() {
            check(waveInReset(mic.handle))?;
            remaining = Some(COUNT)
        }
        let h = mic.headers.as_mut_ptr().add(i);
        if std::ptr::read_volatile(std::ptr::addr_of!((*h).dwFlags)) & WHDR_DONE == 0 {
            if remaining.is_some() {
                break;
            }
            thread::sleep(Duration::from_millis(6));
            continue;
        }
        let n = ((*h).dwBytesRecorded as usize / 2).min(640);
        let mut pcm = [0f32; 640];
        for (dst, src) in pcm.iter_mut().zip(&mic.audio[i][..n]) {
            *dst = *src as f32 / 32768.
        }
        if remaining.is_none() {
            check(waveInAddBuffer(mic.handle, h, LEN))?
        }
        if n > 0 {
            chunks
                .try_send(pcm[..n].to_vec())
                .map_err(|_| "سرعت پردازش کافی نیست. مدل مشترک را امتحان کنید.")?;
        }
        i = (i + 1) % COUNT;
        if let Some(ref mut left) = remaining {
            *left -= 1;
            if *left == 0 {
                break;
            }
        }
    }
    Ok(())
}
const WIDTH: i32 = 548;
const HEIGHT: i32 = 598;
#[derive(Clone, Default)]
struct Ui {
    dark: bool,
    en: bool,
    alt: [bool; 2],
    mode: usize,
    ready: Option<usize>,
    loading: bool,
    recording: bool,
    cached: [bool; 3],
    msg: String,
    preview: String,
    focus: usize,
    hot: usize,
    failed: bool,
}
impl Ui {
    fn model(&self) -> usize {
        if self.alt[self.en as usize] {
            1 + self.en as usize
        } else {
            0
        }
    }
    fn ready(&self) -> bool {
        self.ready == Some(self.model()) && !self.loading
    }
    fn lang(&self) -> &'static str {
        if self.en {
            "en"
        } else {
            "fa"
        }
    }
    fn save(&self, p: &Path) {
        let _ = fs::write(
            p,
            [
                self.dark as u8,
                self.en as u8,
                self.alt[0] as u8,
                self.alt[1] as u8,
                self.mode as u8,
            ],
        );
    }
    fn sync_cache(&mut self, dir: &Path) {
        for i in 0..3 {
            self.cached[i] = dir.join(NAMES[i]).is_file() && dir.join(NAMES[3]).is_file()
        }
    }
}
thread_local! {static SCREEN:RefCell<Ui>=RefCell::new(Ui::default());}
type Box4 = (i32, i32, i32, i32);
const BTN: [Box4; 8] = [
    (22, 16, 110, 36),
    (278, 220, 248, 44),
    (22, 220, 248, 44),
    (278, 310, 248, 78),
    (22, 310, 248, 78),
    (278, 430, 248, 46),
    (22, 430, 248, 46),
    (22, 532, 504, 48),
];
const RTL: u32 = DT_RIGHT | DT_RTLREADING;
fn color(c: u32) -> u32 {
    ((c & 255) << 16) | (c & 0xff00) | ((c >> 16) & 255)
}
unsafe fn rect(dc: HDC, (x, y, w, h): Box4, c: u32, r: i32) {
    let b = CreateSolidBrush(color(c));
    let old = SelectObject(dc, b);
    let pen = SelectObject(dc, GetStockObject(NULL_PEN));
    if r == 0 {
        Rectangle(dc, x, y, x + w + 1, y + h + 1);
    } else {
        RoundRect(dc, x, y, x + w, y + h, r * 2, r * 2);
    }
    SelectObject(dc, pen);
    SelectObject(dc, old);
    DeleteObject(b);
}
unsafe fn txt(dc: HDC, b: Box4, s: &str, size: i32, c: u32, align: u32) {
    let (x, y, w, h) = b;
    let mut rc = RECT {
        left: x,
        top: y,
        right: x + w,
        bottom: y + h,
    };
    let f = CreateFontW(
        -size.abs(),
        0,
        0,
        0,
        if size < 0 { 650 } else { 400 },
        0,
        0,
        0,
        1,
        0,
        0,
        5,
        0,
        wide("Segoe UI").as_ptr(),
    );
    let old = SelectObject(dc, f);
    SetTextColor(dc, color(c));
    SetBkMode(dc, TRANSPARENT as _);
    let buf = wide(s);
    DrawTextW(
        dc,
        buf.as_ptr(),
        -1,
        &mut rc,
        align | DT_NOPREFIX | DT_SINGLELINE | DT_VCENTER | DT_END_ELLIPSIS,
    );
    SelectObject(dc, old);
    DeleteObject(f);
}
unsafe fn wave(dc: HDC, x: i32, y: i32, ink: u32) {
    for (i, h) in [10, 21, 32, 17, 26, 12].iter().enumerate() {
        rect(dc, (x + i as i32 * 6, y - h / 2, 4, *h), ink, 2)
    }
}
unsafe fn paint(dc: HDC, u: &Ui, popup: bool) {
    let (bg, card, ink, muted, line, accent, pale, button) = if u.dark {
        (
            0x101923, 0x1b2835, 0xf2f7fc, 0xabbbcb, 0x314559, 0x55dec6, 0x183f41, 0x12665f,
        )
    } else {
        (
            0xf4f7fa, 0xffffff, 0x14293e, 0x52667c, 0xd4dfe8, 0x00766b, 0xdef5ef, 0x006e64,
        )
    };
    let mint = 0x70efd3;
    if popup {
        rect(dc, (0, 0, 476, 62), 0x102e3a, 0);
        rect(dc, (450, 23, 15, 15), 0xff667c, 8);
        txt(dc, (10, 6, 56, 48), "F8", -17, mint, DT_CENTER);
        let s = if STOP.load(SeqCst) {
            "در حال ثبت متن…"
        } else if u.preview.is_empty() {
            "در حال شنیدن…"
        } else {
            &u.preview
        };
        txt(
            dc,
            (75, 4, 361, 54),
            s,
            17,
            0xffffff,
            if u.en && !u.preview.is_empty() {
                DT_LEFT
            } else {
                RTL
            },
        );
        return;
    }
    rect(dc, (0, 0, WIDTH, HEIGHT), bg, 0);
    wave(dc, 491, 35, accent);
    txt(dc, (290, 8, 189, 49), "گفتار", -27, ink, RTL);
    txt(dc, (275, 13, 121, 42), "GOFTAR   2.0", -13, muted, DT_RIGHT);
    let panel = (22, 70, 504, 110);
    rect(dc, panel, 0x103446, 18);
    for j in 0..34 {
        let h =
            6 + ((j as f64 * 0.52).sin().abs() * 21.0 + (j as f64 * 1.6).cos().abs() * 15.) as i32;
        rect(
            dc,
            (42 + 5 * j, 127 - h / 2, 3, h),
            if j % 3 == 0 { 0x287079 } else { 0x235562 },
            2,
        );
    }
    rect(dc, (77, 102, 92, 49), 0x275564, 12);
    rect(dc, (80, 103, 86, 43), 0xe5fffa, 10);
    txt(dc, (80, 103, 86, 43), "F8", -24, 0x103446, DT_CENTER);
    let title = if u.recording {
        "در حال شنیدن"
    } else if u.loading {
        "آماده‌سازی مدل"
    } else if u.ready() {
        "آمادهٔ تایپ"
    } else {
        "مدل را آماده کنید"
    };
    rect(
        dc,
        (491, 103, 11, 11),
        if u.recording {
            0xff7882
        } else if u.ready() {
            mint
        } else {
            0xffc971
        },
        6,
    );
    txt(dc, (201, 84, 280, 44), title, -22, 0xffffff, RTL);
    txt(
        dc,
        (175, 126, 327, 37),
        "در کادر متن، برای شروع و توقف F8 را بزنید.",
        16,
        0xc3e6ee,
        RTL,
    );
    for (y, s) in [
        (184, "زبان گفتار"),
        (272, "مدل تشخیص گفتار"),
        (392, "روش تایپ"),
    ] {
        txt(dc, (240, y, 284, 34), s, -17, ink, RTL)
    }
    txt(
        dc,
        (23, 273, 194, 30),
        "TinyASR   /   INT4",
        14,
        muted,
        DT_LEFT,
    );
    let k = u.model();
    for (i, &(x, y, w, h)) in BTN.iter().enumerate() {
        let selected = match i {
            1 => !u.en,
            2 => u.en,
            3 => k == 0,
            4 => k != 0,
            5 => u.mode == 1,
            6 => u.mode == 0,
            _ => false,
        };
        let highlight = u.focus == i + 1 || u.hot == i + 1;
        let edge = if highlight || selected { accent } else { line };
        let fill = if i == 7 {
            if u.recording {
                0xa63248
            } else {
                button
            }
        } else if selected {
            pale
        } else {
            card
        };
        rect(dc, (x, y, w, h), edge, 12);
        let d = if highlight { 2 } else { 1 };
        rect(dc, (x + d, y + d, w - d * 2, h - d * 2), fill, 11);
        if i == 3 || i == 4 {
            let n = if i == 3 { 0 } else { 1 + u.en as usize };
            let name = ["فارسی و انگلیسی", "فارسی اختصاصی", "انگلیسی چندزبانه"][n];
            rect(dc, (x + w - 30, y + 18, 15, 15), edge, 8);
            rect(dc, (x + w - 28, y + 20, 11, 11), fill, 6);
            if selected {
                rect(dc, (x + w - 26, y + 22, 7, 7), accent, 4)
            }
            txt(
                dc,
                (x + 8, y + 7, w - 48, 34),
                name,
                -17,
                if selected { accent } else { ink },
                RTL,
            );
            let label = format!(
                "{}    •    {} MB",
                ["en-fa", "fa", "en-ru-uk"][n],
                [30, 36, 33][n]
            );
            txt(dc, (x + 12, y + 41, 142, 27), &label, 14, muted, DT_LEFT);
            txt(
                dc,
                (x + 150, y + 41, w - 164, 27),
                if u.cached[n] {
                    "روی دستگاه"
                } else {
                    "دانلود"
                },
                14,
                if u.cached[n] { accent } else { muted },
                RTL,
            );
        } else {
            let cap = match i {
                0 => {
                    if u.dark {
                        "تم روشن"
                    } else {
                        "تم تیره"
                    }
                }
                1 => "فارسی",
                2 => "English",
                5 => "دقیق • پس از مکث",
                6 => "زنده • حین صحبت",
                _ => {
                    if u.loading {
                        "لغو دریافت"
                    } else if u.recording {
                        "توقف ضبط"
                    } else if u.ready() {
                        "کوچک کردن و شروع با F8"
                    } else if u.cached[k] {
                        "بارگذاری مدل"
                    } else {
                        "دانلود و فعال‌سازی مدل"
                    }
                }
            };
            txt(
                dc,
                (x, y, w, h),
                cap,
                if i == 0 { 16 } else { -17 },
                if i == 7 {
                    0xffffff
                } else if selected {
                    accent
                } else {
                    ink
                },
                DT_CENTER | if i == 2 { 0 } else { DT_RTLREADING },
            );
        }
    }
    let hint = if !u.msg.is_empty() {
        &u.msg
    } else if u.mode == 1 {
        "پیش‌نمایش زنده است. متن نهایی پس از مکث یا توقف تایپ می‌شود."
    } else {
        "واژه‌های اولیه سریع‌تر تایپ می‌شوند و امکان خطا بیشتر است."
    };
    txt(
        dc,
        (20, 480, 508, 47),
        hint,
        15,
        if u.failed {
            if u.dark {
                0xff8993
            } else {
                0xb2203b
            }
        } else {
            muted
        },
        DT_CENTER
            | if hint.starts_with("Git") || hint.starts_with("Hug") {
                0
            } else {
                DT_RTLREADING
            },
    );
}
unsafe extern "system" fn proc(h: HWND, msg: u32, w: WPARAM, l: LPARAM) -> LRESULT {
    match msg {
        WM_ERASEBKGND => 1,
        WM_PAINT => {
            let mut ps: PAINTSTRUCT = zeroed();
            let screen = BeginPaint(h, &mut ps);
            let popup = GetWindowLongPtrW(h, GWL_EXSTYLE) & WS_EX_TOOLWINDOW as isize != 0;
            let (width, height) = if popup { (476, 62) } else { (WIDTH, HEIGHT) };
            let dc = CreateCompatibleDC(screen);
            let image = CreateCompatibleBitmap(screen, width, height);
            let old = SelectObject(dc, image);
            let u = SCREEN.with(|s| s.borrow().clone());
            paint(dc, &u, popup);
            BitBlt(screen, 0, 0, width, height, dc, 0, 0, SRCCOPY);
            SelectObject(dc, old);
            DeleteObject(image);
            DeleteDC(dc);
            EndPaint(h, &ps);
            0
        }
        WM_DESTROY => {
            STOP.store(true, SeqCst);
            download::CANCEL.store(true, SeqCst);
            PostQuitMessage(0);
            0
        }
        _ => DefWindowProcW(h, msg, w, l),
    }
}
fn hit(l: LPARAM) -> usize {
    let x = l as i16 as i32;
    let y = (l >> 16) as i16 as i32;
    BTN.iter()
        .position(|&(a, b, w, h)| x >= a && x < a + w && y >= b && y < b + h)
        .map_or(0, |i| i + 1)
}
unsafe fn refresh(u: &Ui, win: HWND, badge: HWND) {
    SCREEN.with(|s| *s.borrow_mut() = u.clone());
    InvalidateRect(win, null(), 0);
    if u.recording {
        InvalidateRect(badge, null(), 0);
    }
}
fn load(u: &mut Ui, tx: &mpsc::Sender<Job>) {
    download::CANCEL.store(false, SeqCst);
    u.loading = true;
    u.failed = false;
    u.msg = "در حال بررسی فایل‌های محلی…".into();
    let _ = tx.send(Job::Load(u.model()));
}
pub unsafe fn run() {
    let nil = null_mut();
    let mutex = CreateMutexW(null(), 0, wide("Local\\GoftarTinyASR1").as_ptr());
    if mutex.is_null() || GetLastError() == ERROR_ALREADY_EXISTS {
        MessageBoxW(
            nil,
            wide("گفتار از قبل باز است.").as_ptr(),
            wide("Goftar").as_ptr(),
            0,
        );
        return;
    }
    let dir = PathBuf::from(std::env::var_os("LOCALAPPDATA").unwrap_or_default()).join("Goftar");
    let _ = fs::create_dir_all(&dir);
    let pref = dir.join("settings2");
    let model_dir = std::env::current_exe()
        .ok()
        .and_then(|p| p.parent().map(|d| d.join("models")))
        .filter(|p| p.is_dir())
        .unwrap_or_else(|| dir.join("models"));
    let mut u = Ui {
        mode: 1,
        ..Default::default()
    };
    if let Ok(v) = fs::read(&pref) {
        if v.len() == 5 {
            u.dark = v[0] != 0;
            u.en = v[1] != 0;
            u.alt = [v[2] != 0, v[3] != 0];
            u.mode = (v[4] != 0) as usize;
        }
    } else {
        u.en = fs::read_to_string(dir.join("language")).unwrap_or_default() == "en";
    }
    u.sync_cache(&model_dir);
    let (jobs, rx) = mpsc::channel();
    let (tx, notes) = mpsc::channel();
    let cache = model_dir.clone();
    thread::Builder::new()
        .stack_size(8 * 1024 * 1024)
        .spawn(move || {
            let mut model = None;
            for job in rx {
                let result = match job {
                    Job::Load(i) => match download::load(&cache, i, |s| {
                        let _ = tx.send(Notice::Status(s));
                    }) {
                        Ok(m) => {
                            model = Some(m);
                            Notice::Ready
                        }
                        Err(e) => Notice::Error(e),
                    },
                    Job::Listen(lang, t, mode) => {
                        Notice::Done(listen(model.as_ref().unwrap(), lang, t, mode, &tx))
                    }
                };
                if tx.send(result).is_err() {
                    break;
                }
            }
        })
        .unwrap();
    let instance = GetModuleHandleW(null());
    let class = wide("GoftarWindow2");
    let mut wc: WNDCLASSW = zeroed();
    wc.hInstance = instance;
    wc.lpfnWndProc = Some(proc);
    wc.lpszClassName = class.as_ptr();
    wc.hCursor = LoadCursorW(nil, IDC_ARROW);
    wc.hIcon = LoadIconW(instance, 1 as _);
    RegisterClassW(&wc);
    let style = WS_CAPTION | WS_SYSMENU | WS_MINIMIZEBOX;
    let mut r = RECT {
        left: 0,
        top: 0,
        right: WIDTH,
        bottom: HEIGHT,
    };
    AdjustWindowRect(&mut r, style, 0);
    let win = CreateWindowExW(
        0,
        class.as_ptr(),
        wide("Goftar   •   گفتار").as_ptr(),
        style,
        CW_USEDEFAULT,
        CW_USEDEFAULT,
        r.right - r.left,
        r.bottom - r.top,
        nil,
        nil,
        instance,
        null(),
    );
    if win.is_null() {
        return;
    }
    let badge = CreateWindowExW(
        WS_EX_NOACTIVATE | WS_EX_TOPMOST | WS_EX_TOOLWINDOW | WS_EX_TRANSPARENT,
        class.as_ptr(),
        wide("Goftar Live").as_ptr(),
        WS_POPUP,
        12,
        12,
        476,
        62,
        nil,
        nil,
        instance,
        null(),
    );
    if RegisterHotKey(win, 1, MOD_NOREPEAT, VK_F8 as _) == 0 {
        MessageBoxW(
            win,
            wide("کلید F8 در برنامهٔ دیگری استفاده می‌شود. آن را ببندید و دوباره گفتار را باز کنید.")
                .as_ptr(),
            wide("Goftar").as_ptr(),
            MB_ICONERROR,
        );
        return;
    }
    if u.cached[u.model()] {
        load(&mut u, &jobs)
    }
    refresh(&u, win, badge);
    ShowWindow(win, SW_SHOW);
    SetTimer(win, 1, 50, None);
    let mut msg: MSG = zeroed();
    while GetMessageW(&mut msg, nil, 0, 0) > 0 {
        let mut button = 0;
        match msg.message {
            WM_MOUSEMOVE if msg.hwnd == win => {
                let high = hit(msg.lParam);
                if high > 0 {
                    SetCursor(LoadCursorW(nil, IDC_HAND));
                }
                if high == u.hot {
                    continue;
                }
                u.hot = high;
            }
            WM_LBUTTONUP if msg.hwnd == win => {
                button = hit(msg.lParam);
                u.focus = 0;
            }
            WM_KEYDOWN if msg.hwnd == win => match msg.wParam as u16 {
                VK_TAB => {
                    u.focus = if GetKeyState(VK_SHIFT as i32) < 0 {
                        if u.focus <= 1 {
                            8
                        } else {
                            u.focus - 1
                        }
                    } else {
                        u.focus % 8 + 1
                    };
                }
                VK_SPACE | VK_RETURN => {
                    if msg.lParam & (1 << 30) == 0 {
                        button = if u.focus == 0 { 8 } else { u.focus }
                    }
                }
                VK_ESCAPE => {
                    ShowWindow(win, SW_MINIMIZE);
                }
                _ => {
                    TranslateMessage(&msg);
                    DispatchMessageW(&msg);
                    continue;
                }
            },
            WM_HOTKEY => {
                if u.recording {
                    STOP.store(true, SeqCst);
                } else if u.ready() {
                    let t = focus();
                    if t.0 == 0 || t.0 == win as usize {
                        u.msg = "ابتدا نشانگر را در یک کادر متنی قرار دهید.".into();
                    } else {
                        STOP.store(false, SeqCst);
                        u.recording = true;
                        u.preview.clear();
                        u.failed = false;
                        u.msg.clear();
                        let _ = jobs.send(Job::Listen(u.lang(), t, u.mode));
                    }
                } else if !u.loading {
                    ShowWindow(win, SW_RESTORE);
                    u.msg = "ابتدا مدل را آماده کنید.".into();
                }
            }
            WM_TIMER => {
                let mut change = false;
                while let Ok(note) = notes.try_recv() {
                    change = true;
                    match note {
                        Notice::Live => {
                            ShowWindow(badge, SW_SHOWNOACTIVATE);
                        }
                        Notice::Status(s) => u.msg = s,
                        Notice::Preview(s) => u.preview = s,
                        Notice::Ready => {
                            u.ready = Some(u.model());
                            u.loading = false;
                            u.msg.clear();
                            u.sync_cache(&model_dir);
                            u.save(&pref);
                        }
                        Notice::Error(s) => {
                            u.failed = true;
                            u.loading = false;
                            u.msg = s;
                            u.sync_cache(&model_dir);
                        }
                        Notice::Done(result) => {
                            ShowWindow(badge, SW_HIDE);
                            u.recording = false;
                            u.preview.clear();
                            u.failed = result.is_err();
                            u.msg = result.err().unwrap_or_default();
                            if u.failed && IsIconic(win) != 0 {
                                ShowWindow(win, SW_SHOWNOACTIVATE);
                            }
                        }
                    }
                }
                if !change {
                    continue;
                }
            }
            _ => {
                TranslateMessage(&msg);
                DispatchMessageW(&msg);
                continue;
            }
        }
        if button == 1 {
            u.dark = !u.dark;
            u.save(&pref);
        } else if button == 8 {
            if u.recording {
                STOP.store(true, SeqCst);
            } else if u.loading {
                download::CANCEL.store(true, SeqCst);
                u.msg = "در حال لغو…".into();
            } else if u.ready() {
                ShowWindow(win, SW_MINIMIZE);
            } else {
                load(&mut u, &jobs);
            }
        } else if button >= 2 && !u.loading && !u.recording {
            u.failed = false;
            u.msg.clear();
            match button {
                2 | 3 => u.en = button == 3,
                4 | 5 => {
                    u.alt[u.en as usize] = button == 5;
                    if button == 5 {
                        u.mode = 1;
                    }
                }
                6 | 7 => u.mode = (button == 6) as usize,
                _ => {}
            }
            u.save(&pref);
            if button <= 5 && !u.ready() && u.cached[u.model()] {
                load(&mut u, &jobs)
            }
        }
        refresh(&u, win, badge);
    }
}
