# Goftar Android 1.1

Android 13+ (API 33), arm64-v8a. GPL-3.0-or-later. See ../core/LICENSE and ../core/README.md for license and model attribution. Silero VAD is covered by Silero-LICENSE.txt. No warranty.

## نصب و استفاده

یکی از دو APK را نصب کنید. مدل فارسی و انگلیسی به صورت مشترک در نسخهٔ FA-EN وجود دارد. نسخهٔ کوچک آن را در اولین استفاده دانلود می‌کند. پس از انتخاب زبان، دکمهٔ دریافت مدل را بزنید و تا پیام آماده شدن صبر کنید. هنگام دریافت، برنامه را باز نگه دارید. دانلود از raw.githubusercontent.com است و هش فایل با فهرست داخلی تطبیق داده می‌شود. مدل‌ها در فضای خصوصی برنامه ذخیره می‌شوند. پاک کردن داده‌های برنامه مدل‌ها را حذف می‌کند.

از داخل برنامه، تنظیمات دسترس‌پذیری را باز کنید و سرویس Goftar را فعال کنید. این مجوز حساس است. برنامه با این سرویس یک دکمهٔ شناور ایجاد می‌کند و از اتصال ورود متن اندروید برای نوشتن در کادر فعال استفاده می‌کند. برنامه درخت پنجره‌ها را نمی‌خواند، از صفحه تصویر نمی‌گیرد و صدای شما را در فایل ذخیره نمی‌کند. برای لغو مجوز، همین سرویس را در تنظیمات غیرفعال کنید.

به گفتار برگردید، گزینهٔ روشن کردن دکمهٔ شناور را بزنید و مجوز میکروفون را بدهید. برای دسترسی به گزینهٔ بستن از نوار اعلان، اجازهٔ نمایش اعلان بدهید. در کادر آزمایشی داخل برنامه بزنید تا صفحه‌کلید باز شود. دکمهٔ سبز را لمس کنید، پس از قرمز شدن صحبت کنید و دوباره بزنید تا ضبط متوقف شود. تا سبز شدن دکمه در همان کادر بمانید. برای جابه‌جایی، دکمه را بکشید. خروج با دکمهٔ خانه مانع ادامهٔ کار نیست. در صورت توقف سرویس توسط سیستم، برنامه را دوباره باز کنید و دکمهٔ شناور را روشن کنید.

در کادرهای رمز، قفل صفحه و برخی ویرایشگرهای اختصاصی امکان تایپ وجود ندارد. حین ضبط محل نشانگر را عوض نکنید. اگر متنی انتخاب شده باشد، متن جدید می‌تواند جای آن را بگیرد. در حالت زنده کلمه‌هایی که زودتر درج شده‌اند اصلاح نمی‌شوند. برای دقت بیشتر حالت زنده را خاموش کنید. برای تعویض زبان ابتدا دکمهٔ شناور را خاموش کنید.

## Building the app

Run in this directory on Linux x86_64 with Rust stable (edition 2024 support), aarch64-linux-android Rust target, JDK 21, Android SDK platform 35, build tools 35.0.0, NDK r27c and zip. Set JAVA_HOME, ANDROID_HOME, NDK_HOME. Set KEYSTORE to an absolute path for your own Android signing keystore and KEYPASS to its password (same key and store password). No signing key is included. Run bash build.sh. Set BUNDLED_MODEL to an absolute path for the verified en-fa.tzf.gz to build the optional second APK.

The model catalog uses https://github.com/dkaraush/tinyasr at 39021c5372df3d311c9968583c60331e03ab097b. To regenerate, place that checkout in ../tinyasr-main and run python3 catalog.py. Keep assets/models.tsv in sync with Engine.BASE. For a host smoke test, place raw signed mono 16 kHz 16-bit little-endian PCM samples at ../fa.pcm and ../en.pcm, then run cargo run --release --bin check with the same checkout present. This tests each session and two examples, not the Android UI or microphone.

## نسخهٔ ۱٫۱
در نسخهٔ همراه مدل، فارسی و انگلیسی از فایل داخلی بارگذاری می‌شوند. برای زبان‌های دیگر در صورت مشکل دانلود، ابتدا دکمهٔ شناور را خاموش کنید، زبان را انتخاب کنید و از «باز کردن لینک مدل در مرورگر» استفاده کنید. سپس «انتخاب فایل مدل از گوشی» را بزنید و فایل اصلی با پسوند tzf.gz را بدون استخراج انتخاب کنید. فقط فایل دارای هش مطابق با فهرست مدل‌ها پذیرفته می‌شود.
