# گفتار | Goftar

گفتار صدای میکروفون را روی دستگاه به متن تبدیل می‌کند و آن را در کادر فعال می‌نویسد. برای استفادهٔ آفلاین ابتدا مدل موردنیاز را دریافت کنید. این مخزن شامل سورس ویندوز ۲٫۰ و اندروید ۱٫۱ است.

| نسخه | راه‌اندازی | راهنما |
| --- | --- | --- |
| ویندوز ۱۰ و ۱۱، x64 | زبان و مدل را انتخاب کنید. در کادر متن با F8 ضبط را شروع و متوقف کنید. | [راهنمای ویندوز](windows/README-FA.txt) |
| اندروید ۱۳ به بالا، ARM64 | پس از انتخاب زبان، سرویس دسترس‌پذیری گفتار و مجوز میکروفون را فعال کنید. در کادر متن روی دکمهٔ شناور بزنید. | [راهنمای اندروید](android/README.md) |

برای آزمایش، ابتدا یک کادر خالی باز کنید. تا پایان ثبت متن، کادر فعال را تغییر ندهید. در حالت زنده ممکن است واژه‌های اولیه با نتیجهٔ نهایی تفاوت داشته باشند. در ویندوز برای دقت بیشتر حالت «دقیق» را انتخاب کنید. در اندروید تیک «تایپ زنده» را بردارید.

## مدل‌ها و حریم خصوصی

- مدل مشترک فارسی و انگلیسی با نام en-fa عرضه می‌شود. در ویندوز می‌توان مدل اختصاصی فارسی یا مدل چندزبانهٔ انگلیسی را هم انتخاب کرد.
- ویندوز در صورت خطای دریافت از گیت‌هاب، Hugging Face را امتحان می‌کند. اندروید ۱٫۱ از گیت‌هاب یا فایل انتخابی روی گوشی استفاده می‌کند. [فهرست مدل‌های اندروید](android/assets/models.tsv) اندازه و SHA-256 هر فایل را نشان می‌دهد.
- برنامه‌ها صدا را برای تبدیل به متن به سرور نمی‌فرستند. برنامهٔ مقصد می‌تواند متن واردشده را ذخیره کند. هنگام وارد کردن گذرواژه یا اطلاعات حساس از گفتار استفاده نکنید.

## Build from source

Use a recent stable Rust compiler supporting edition 2024. The two apps have separate Cargo manifests and lockfiles. Both depend on [core](core), a local copy of [TinyASR](https://github.com/dkaraush/tinyasr/tree/39021c5372df3d311c9968583c60331e03ab097b). The Windows manifest enables the `windows-dictation` feature for a shorter silence timeout and a different preview cadence. Android keeps its original timing.

### Windows x64

With Rust and MinGW-w64 installed, run from the repository root.

```sh
rustup target add x86_64-pc-windows-gnu
cargo build --manifest-path windows/Cargo.toml --release --locked --target x86_64-pc-windows-gnu
```

The executable is `windows/target/x86_64-pc-windows-gnu/release/Goftar.exe`. For cross-compilation, set `CARGO_TARGET_X86_64_PC_WINDOWS_GNU_LINKER` to your MinGW-w64 GCC executable. The app uses Windows curl.exe for model downloads.

### Android ARM64

See [Android build requirements](android/README.md). Use Linux x86_64, JDK 21, API 35, build tools 35.0.0, NDK r27c and your own signing keystore. Keep secrets outside the repository. Set JAVA_HOME, ANDROID_HOME, NDK_HOME, KEYSTORE and KEYPASS before building.

```sh
rustup target add aarch64-linux-android
cd android
bash build.sh
```

The script writes Goftar-1.1.apk in the repository root. To also bundle Persian and English, set BUNDLED_MODEL to the absolute path of the original en-fa.tzf.gz before running the script. A build signed with a different key cannot update an existing installation in place.

### Tests

```sh
cargo test --manifest-path core/Cargo.toml --lib
cargo test --manifest-path core/Cargo.toml --lib --features windows-dictation
(cd windows && cargo test --locked)
```

For the Windows cache and fallback integration test, place en-fa.tzf.gz, fa.tzf.gz, en-ru-uk.tzf.gz and silero_vad.onnx.gz in a local mirror/ directory at the repository root. The test skips the model checks if that directory is absent.

## License and credits

Goftar and TinyASR use [GPL-3.0-or-later](LICENSE). See [TinyASR credits](core/README.md), [Silero VAD license](android/Silero-LICENSE.txt) and [third-party notices](windows/ThirdParty.txt). The small Silero VAD asset is included for the Android build. Language model weights, user audio, executables and private signing files are excluded.
