fn main() {
    println!("cargo:rerun-if-changed=goftar.ico");
    println!("cargo:rerun-if-changed=icon.rc");
    if std::env::var("TARGET").unwrap() == "x86_64-pc-windows-gnu" {
        let dst = std::path::PathBuf::from(std::env::var_os("OUT_DIR").unwrap()).join("icon.o");
        let mut c = std::process::Command::new("x86_64-w64-mingw32-windres");
        if cfg!(unix) {
            c.arg("--preprocessor=cat");
        }
        if c.args(["-i", "icon.rc", "-O", "coff", "-o"])
            .arg(&dst)
            .status()
            .is_ok_and(|s| s.success())
        {
            println!("cargo:rustc-link-arg={}", dst.display());
        }
    }
}
