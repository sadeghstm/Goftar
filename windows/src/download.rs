use super::*;
use std::process::Command;
use std::sync::atomic::{AtomicBool, Ordering};
use std::time::Duration;
pub static CANCEL: AtomicBool = AtomicBool::new(false);
const SIZE: [u64; 4] = [30111631, 35815700, 33400935, 1936861];
fn download(url: &str, dst: &Path, progress: &dyn Fn(u64)) -> ResultT<()> {
    #[cfg(windows)]
    let mut cmd = {
        use std::os::windows::process::CommandExt;
        let mut c = Command::new(
            Path::new(&std::env::var_os("SystemRoot").ok_or("Windows")?).join("System32/curl.exe"),
        );
        c.creation_flags(0x08000000);
        c
    };
    #[cfg(not(windows))]
    let mut cmd = Command::new("curl");
    let mut child = cmd
        .args([
            "-q",
            "-fsL",
            "--proto",
            "=https",
            "--proto-redir",
            "=https",
            "--connect-timeout",
            "8",
            "--speed-limit",
            "1024",
            "--speed-time",
            "12",
            "--max-time",
            "360",
            "--max-filesize",
            "42000000",
            "-o",
        ])
        .arg(dst)
        .arg(url)
        .spawn()
        .map_err(|_| "curl.exe در دسترس نیست")?;
    loop {
        if let Some(s) = child.try_wait().map_err(|e| e.to_string())? {
            return if s.success() {
                Ok(())
            } else {
                Err(format!("curl {}", s.code().unwrap_or(-1)))
            };
        }
        let size = fs::metadata(dst).map_or(0, |m| m.len());
        if CANCEL.load(Ordering::Relaxed) || size > 42000000 {
            let _ = child.kill();
            let _ = child.wait();
            return Err("دریافت متوقف شد".into());
        }
        progress(size);
        std::thread::sleep(Duration::from_millis(180));
    }
}
fn fetch(
    dir: &Path,
    i: usize,
    report: &dyn Fn(String),
    mut get: impl FnMut(&str, &Path, &dyn Fn(u64)) -> ResultT<()>,
) -> ResultT<Vec<u8>> {
    let file = dir.join(NAMES[i]);
    if let Some(v) = verified(&file, i) {
        return Ok(v);
    }
    let tmp = dir.join(format!("{}.{}.part", NAMES[i], std::process::id()));
    let mut err = String::new();
    for (k, base) in SOURCES.iter().enumerate() {
        if CANCEL.load(Ordering::Relaxed) {
            break;
        }
        let _ = fs::remove_file(&tmp);
        let notify = |n: u64| {
            report(format!(
                "{}    /    {}    •    {}%",
                ["GitHub", "Hugging Face"][k],
                NAMES[i],
                (n * 100 / SIZE[i]).min(100)
            ))
        };
        notify(0);
        match get(&format!("{}{}", base, NAMES[i]), &tmp, &notify) {
            Ok(()) => {
                if let Some(v) = verified(&tmp, i) {
                    if fs::rename(&tmp, &file).is_err() {
                        let _ = fs::remove_file(&tmp);
                        return Err("ذخیرهٔ مدل روی دیسک ممکن نیست".into());
                    }
                    return Ok(v);
                } else {
                    err = "فایل دریافتی نامعتبر است".into()
                }
            }
            Err(e) => err = e,
        }
    }
    let _ = fs::remove_file(&tmp);
    if CANCEL.load(Ordering::Relaxed) {
        return Err("دریافت لغو شد".into());
    }
    Err(format!("دریافت ناموفق بود   •   {err}"))
}
pub fn load(dir: &Path, i: usize, report: impl Fn(String)) -> ResultT<Models> {
    fs::create_dir_all(dir).map_err(|e| e.to_string())?;
    let asr = fetch(dir, i, &report, download)?;
    let vad = fetch(dir, 3, &report, download)?;
    report("در حال آماده‌سازی مدل…".into());
    make_model(&asr, &vad)
}
#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn fallback_and_cache() {
        let root = Path::new("../mirror");
        if !root.is_dir() {
            return;
        }
        for i in 0..4 {
            let dir = PathBuf::from(format!("target/check-{}-{i}", std::process::id()));
            fs::create_dir_all(&dir).unwrap();
            let mut count = 0;
            let raw = fetch(&dir, i, &|_| {}, |url, path, _| {
                count += 1;
                if count == 1 {
                    assert!(url.starts_with(SOURCES[0]));
                    if i % 2 == 0 {
                        return Err("offline".into());
                    }
                    fs::write(path, b"broken").unwrap()
                } else {
                    assert!(url.starts_with(SOURCES[1]));
                    fs::copy(root.join(NAMES[i]), path).unwrap();
                }
                Ok(())
            })
            .unwrap();
            assert_eq!(count, 2);
            assert!(raw.len() > 10000);
            assert_eq!(
                raw,
                fetch(&dir, i, &|_| {}, |_, _, _| panic!(
                    "unnecessary network request"
                ))
                .unwrap()
            );
            fs::remove_dir_all(dir).unwrap();
        }
    }
    #[test]
    fn both_fail() {
        let d = PathBuf::from(format!("target/failed-{}", std::process::id()));
        fs::create_dir_all(&d).unwrap();
        let mut calls = 0;
        assert!(fetch(&d, 0, &|_| {}, |_, p, _| {
            calls += 1;
            fs::write(p, b"truncated").unwrap();
            Ok(())
        })
        .is_err());
        assert_eq!(calls, 2);
        assert_eq!(fs::read_dir(&d).unwrap().count(), 0);
        fs::remove_dir(d).unwrap();
    }
}
