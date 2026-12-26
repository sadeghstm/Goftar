#![cfg_attr(windows, windows_subsystem = "windows")]
mod download;
use sha2::{Digest, Sha256};
use std::{
    fs,
    io::Read,
    path::{Path, PathBuf},
};
use tinyasr::{Event, Files, Models, Options, Session, Word};
type ResultT<T> = Result<T, String>;
const NAMES: [&str; 4] = [
    "en-fa.tzf.gz",
    "fa.tzf.gz",
    "en-ru-uk.tzf.gz",
    "silero_vad.onnx.gz",
];
const HASH: [&str; 4] = [
    "026ec5da9f9eede7619f2c18e1fe2766a389dd6368f998572d2edc7cb9e36411",
    "aaec798b1752cac92070a21f76ade1eb5773d118990345006f92891978a81514",
    "5215d4e6c90b9c119f1267862d83833ba5b6ea9c28c5df4ebefe4265e26f2f53",
    "4f4fd094f7d05a852d037c5c190c91fd2c0b87047f4f788da63ad7322e7fbc13",
];
const HF_FA: &str = "88dce8f9af55e337f325834222808017fe5764a35e5a8ac52375b4779808e71f";
const SOURCES:[&str;2]=["https://raw.githubusercontent.com/dkaraush/tinyasr/39021c5372df3d311c9968583c60331e03ab097b/models/","https://huggingface.co/TelegramMessenger/TinyASR/resolve/7a22af6ecb5b28aab96afb92be6b528b079a4d7d/models/"];
fn verified(file: &Path, i: usize) -> Option<Vec<u8>> {
    if fs::metadata(file).ok()?.len() > 42_000_000 {
        return None;
    }
    let bytes = fs::read(file).ok()?;
    let hash = format!("{:x}", Sha256::digest(&bytes));
    if hash != HASH[i] && !(i == 1 && hash == HF_FA) {
        return None;
    }
    let mut raw = vec![];
    flate2::read::GzDecoder::new(&bytes[..])
        .read_to_end(&mut raw)
        .ok()?;
    Some(raw)
}
fn make_model(asr: &[u8], vad: &[u8]) -> ResultT<Models> {
    let mut m = Models::load(Files { asr, vad })?;
    m.set_threads(std::thread::available_parallelism().map_or(2, |x| x.get().min(2)));
    Ok(m)
}
fn session<'a>(m: &'a Models, lang: &str, mode: usize) -> ResultT<Session<'a>> {
    Session::new(
        m,
        lang,
        Options {
            beam: [2, 6][mode],
            low_cpu: true,
            ..Default::default()
        },
    )
}
#[derive(Default)]
struct Stream {
    previous: Vec<Word>,
    sent: usize,
    started: bool,
    fast: bool,
}
impl Stream {
    fn update(&mut self, events: Vec<Event>) -> String {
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
#[cfg(windows)]
mod desktop;
#[cfg(windows)]
fn main() {
    unsafe { desktop::run() }
}
#[cfg(not(windows))]
fn main() {
    let d = Path::new("../mirror");
    for i in [0, 1, 2] {
        let m = make_model(
            &verified(&d.join(NAMES[i]), i).unwrap(),
            &verified(&d.join(NAMES[3]), 3).unwrap(),
        )
        .unwrap();
        let mut files: Vec<_> = fs::read_dir("../clips")
            .unwrap()
            .flatten()
            .map(|f| f.path())
            .filter(|p| {
                p.extension().is_some_and(|e| e == "pcm") && p.metadata().unwrap().len() > 9000
            })
            .collect();
        files.sort();
        if i == 2 {
            files.clear()
        }
        if i != 1 {
            files.push(PathBuf::from("../en.pcm"))
        }
        for f in files {
            let lang = if f.ends_with("en.pcm") { "en" } else { "fa" };
            let audio: Vec<_> = fs::read(&f)
                .unwrap()
                .chunks_exact(2)
                .map(|p| i16::from_le_bytes([p[0], p[1]]) as f32 / 32768.)
                .collect();
            for mode in [1, 0] {
                let mut s = session(&m, lang, mode).unwrap();
                let mut out = Stream {
                    fast: mode == 0,
                    ..Default::default()
                };
                let mut text = String::new();
                let mut first = 0;
                let mut preview = 0;
                let t = std::time::Instant::now();
                for (k, v) in audio.chunks(640).enumerate() {
                    let events = s.push(v);
                    if preview==0&&events.iter().any(|e|matches!(e,Event::Partial{open,tail} if !open.is_empty()||!tail.is_empty())){preview=(k+1)*40}
                    text += &out.update(events);
                    if first == 0 && !text.is_empty() {
                        first = (k + 1) * 40
                    }
                }
                text += &out.update(s.finish());
                println!(
                    "{i}\t{mode}\t{}\t{preview}\t{first}\t{:.2}\t{text}",
                    f.file_name().unwrap().to_string_lossy(),
                    t.elapsed().as_secs_f32()
                );
            }
        }
    }
}
#[cfg(test)]
mod stream_tests {
    use super::*;
    fn words(s: &str) -> Vec<Word> {
        s.split_whitespace()
            .map(|w| Word {
                text: w.into(),
                join: false,
                start: 0.,
                end: 0.,
            })
            .collect()
    }
    fn partial(s: &str) -> Event {
        Event::Partial {
            open: words(s),
            tail: vec![],
        }
    }
    #[test]
    fn stable_only() {
        let mut s = Stream {
            fast: true,
            ..Default::default()
        };
        assert_eq!(
            s.update(vec![partial("این سند"), partial("این سند بر")]),
            "این سند"
        );
        assert_eq!(s.update(vec![partial("این سند بر اساس")]), " بر");
        assert_eq!(
            s.update(vec![Event::Commit(words("این سند بر اساس"))]),
            " اساس"
        );
        assert_eq!(
            s.update(vec![Event::Commit(words("آزمون است."))]),
            " آزمون است."
        );
    }
    #[test]
    fn accurate() {
        let mut s = Stream::default();
        assert_eq!(
            s.update(vec![partial("one two"), partial("one two three")]),
            ""
        );
        assert_eq!(s.update(vec![Event::Commit(words("One too."))]), "One too.");
    }
}
