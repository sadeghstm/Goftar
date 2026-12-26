use std::{
    ffi::{c_char, CStr, CString},
    io::Read,
    path::Path,
};
use tinyasr::{Event, Files, Models, Options, Session, Word};
fn unpack(input: impl Read) -> Result<Vec<u8>, String> {
    let mut data = vec![];
    flate2::read::GzDecoder::new(input)
        .take(100_000_000)
        .read_to_end(&mut data)
        .map_err(|e| e.to_string())?;
    Ok(data)
}
pub fn read_model(path: &Path) -> Result<Models, String> {
    let mut m = Models::load(Files {
        asr: &unpack(std::io::BufReader::new(
            std::fs::File::open(path).map_err(|e| e.to_string())?,
        ))?,
        vad: &unpack(&include_bytes!("../assets/silero_vad.onnx.gz")[..])?,
    })?;
    m.set_threads(2);
    Ok(m)
}
pub fn session<'a>(m: &'a Models, lang: &str) -> Result<Session<'a>, String> {
    Session::new(
        m,
        lang,
        Options {
            beam: 2,
            low_cpu: true,
            ..Default::default()
        },
    )
}
#[derive(Default)]
pub struct Stream {
    previous: Vec<Word>,
    sent: usize,
    started: bool,
    fast: bool,
}
impl Stream {
    pub fn update(&mut self, events: Vec<Event>) -> String {
        let mut text = String::new();
        for event in events {
            let offset = self.sent;
            let words = match event {
                Event::Commit(w) => {
                    self.previous.clear();
                    self.sent = self.sent.saturating_sub(w.len());
                    w
                }
                Event::Partial { mut open, tail } if self.fast => {
                    open.extend(tail);
                    let n = open
                        .iter()
                        .zip(&self.previous)
                        .take_while(|(a, b)| a.text == b.text)
                        .count()
                        .min(open.len().saturating_sub(1));
                    self.sent = self.sent.max(n);
                    let w = open[..n].to_vec();
                    self.previous = open;
                    w
                }
                _ => continue,
            };

            for w in words.into_iter().skip(offset) {
                if self.started && !w.join {
                    text.push(' ')
                }
                text.push_str(&w.text);
                self.started = true;
            }
        }
        text
    }
}
impl Stream {
    pub fn new(fast: bool) -> Self {
        Self {
            fast,
            ..Self::default()
        }
    }
}
// These handles are private to the single recognition executor. Session is dropped before its model.
struct Run {
    session: Session<'static>,
    stream: Stream,
}
#[no_mangle]
pub unsafe extern "C" fn engine_load(path: *const c_char) -> *mut Models {
    match read_model(Path::new(CStr::from_ptr(path).to_str().unwrap_or(""))) {
        Ok(m) => Box::into_raw(Box::new(m)),
        Err(_) => std::ptr::null_mut(),
    }
}
#[no_mangle]
pub unsafe extern "C" fn engine_free(m: *mut Models) {
    drop(Box::from_raw(m))
}
#[no_mangle]
pub unsafe extern "C" fn engine_begin(
    m: *const Models,
    lang: *const c_char,
    fast: i32,
) -> *mut std::ffi::c_void {
    match session(&*m, CStr::from_ptr(lang).to_str().unwrap_or("")) {
        Ok(s) => Box::into_raw(Box::new(Run {
            session: s,
            stream: Stream::new(fast != 0),
        }))
        .cast(),
        Err(_) => std::ptr::null_mut(),
    }
}
#[no_mangle]
pub unsafe extern "C" fn engine_feed(
    ptr: *mut std::ffi::c_void,
    data: *const i16,
    n: i32,
) -> *mut c_char {
    let r = &mut *ptr.cast::<Run>();
    let events = if n < 0 {
        r.session.finish()
    } else {
        let v: Vec<_> = std::slice::from_raw_parts(data, n as usize)
            .iter()
            .map(|&x| x as f32 / 32768.)
            .collect();
        r.session.push(&v)
    };
    let text = r.stream.update(events);
    if text.is_empty() {
        return std::ptr::null_mut();
    }
    CString::new(text).unwrap_or_default().into_raw()
}
#[no_mangle]
pub unsafe extern "C" fn engine_text_free(p: *mut c_char) {
    drop(CString::from_raw(p))
}
#[no_mangle]
pub unsafe extern "C" fn engine_end(ptr: *mut std::ffi::c_void) {
    drop(Box::from_raw(ptr.cast::<Run>()))
}
