use goftar::*;
use std::path::Path;
fn main() {
    let dir = Path::new("../tinyasr-main/models");
    let mut last = String::new();
    let mut model = None;
    let mut n = 0;
    for row in include_str!("../../assets/models.tsv").lines() {
        let p: Vec<_> = row.split('\t').collect();
        if last != p[1] {
            model = None;
            assert!(model.is_none());
            model = Some(read_model(&dir.join(p[1])).unwrap());
            last = p[1].into()
        }
        let m = model.as_ref().unwrap();
        let Ok(mut s) = session(m, p[0]) else {
            println!("FAIL {} {:?}", p[0], m.langs());
            continue;
        };
        n += 1;
        if ["fa", "en"].contains(&p[0]) {
            let pcm = std::fs::read(format!("../{}.pcm", p[0])).unwrap();
            let mut stream = Stream::new(true);
            let mut text = String::new();
            for frame in pcm.chunks(1600) {
                let a: Vec<_> = frame
                    .chunks_exact(2)
                    .map(|p| i16::from_le_bytes([p[0], p[1]]) as f32 / 32768.)
                    .collect();
                text += &stream.update(s.push(&a))
            }
            text += &stream.update(s.finish());
            println!("{} {text}", p[0]);
        } else {
            let _ = s.push(&[0.; 1600]);
            let _ = s.finish();
        }
    }
    println!("verified {n}");
}
