package ir.goftar.voice;

import static android.Manifest.permission.*;

import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.res.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.util.ArrayList;
import java.util.Locale;

public final class Home extends Activity {
  SharedPreferences prefs;
  ArrayList<Engine.Lang> langs;
  Spinner picker;
  TextView status, info, headline, sub, micRow, accessRow, liveLabel, theme;
  Button download, select, browser, overlay, repair;
  Switch live;
  EditText field;
  boolean dark, resumed, embedded, askedArm, configured;
  int ink, muted, accent, card, bg, soft;
  String lastUI = "";

  int dp(int value) {
    return Math.round(value * getResources().getDisplayMetrics().density);
  }

  LinearLayout.LayoutParams row(int margin) {
    LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
    p.topMargin = dp(margin);
    return p;
  }

  GradientDrawable shape(int color, int r) {
    GradientDrawable d = new GradientDrawable();
    d.setColor(color);
    d.setCornerRadius(dp(r));
    return d;
  }

  LinearLayout panel(LinearLayout parent) {
    LinearLayout box = new LinearLayout(this);
    box.setOrientation(LinearLayout.VERTICAL);
    box.setPadding(dp(18), dp(13), dp(18), dp(17));
    box.setBackground(shape(card, 22));
    parent.addView(box, row(14));
    return box;
  }

  TextView line(LinearLayout box, String s, int size, int color) {
    TextView t = new TextView(this);
    t.setText(s);
    t.setTextSize(size);
    t.setTextColor(color);
    t.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
    t.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG_RTL);
    t.setLineSpacing(dp(2), 1.08f);
    if (size >= 18) t.setTypeface(Typeface.DEFAULT_BOLD);
    box.addView(t, row(4));
    return t;
  }

  Button action(LinearLayout box, String s, View.OnClickListener click) {
    Button b = new Button(this);
    b.setText(s);
    b.setTextSize(15);
    b.setTextColor(accent);
    b.setBackground(shape(soft, 14));
    b.setMinHeight(dp(48));
    b.setPadding(dp(8), dp(6), dp(8), dp(6));
    b.setOnClickListener(click);
    box.addView(b, row(9));
    return b;
  }

  TextView option(LinearLayout box, View.OnClickListener click) {
    TextView t = line(box, "", 15, ink);
    t.setMinHeight(dp(50));
    t.setOnClickListener(click);
    t.setPadding(dp(12), 0, dp(12), 0);
    t.setBackground(shape(bg, 12));
    return t;
  }

  Engine.Lang chosen() {
    return langs.get(Math.max(0, picker.getSelectedItemPosition()));
  }

  void update() {
    if (!resumed) return;
    Engine.Lang l = chosen();
    boolean enabled = Access.enabled(this), mic = Access.mic(this);
    Bubble b = Bubble.instance;
    boolean connected = b != null;
    boolean visible = connected && b.button != null && b.button.isAttachedToWindow();
    boolean local = embedded && l.name.equals("en-fa.tzf.gz");
    boolean ok = Engine.ready.equals(l.code) && !Engine.busy;
    boolean freeze = Engine.busy || Voice.active;
    boolean cached = l.cached(this);
    if (enabled
        && connected
        && mic
        && !askedArm
        && Voice.instance == null
        && hasWindowFocus()
        && ok) {
      askedArm = true;
      Voice.arm(this);
    }
    String key =
        l.code
            + "|"
            + Engine.ready
            + "|"
            + Engine.progress
            + "|"
            + enabled
            + mic
            + connected
            + configured
            + visible
            + freeze
            + cached
            + ok
            + Voice.active
            + live.isChecked();
    if (key.equals(lastUI)) return;
    lastUI = key;
    headline.setText(
        Voice.active
            ? "در حال شنیدن"
            : !enabled
                ? "دکمهٔ شناور خاموش است"
                : !mic
                    ? "اجازهٔ میکروفون لازم است"
                    : !connected
                        ? (configured ? "سرویس متصل نیست" : "تایپ را فعال کنید")
                        : !visible
                            ? "در انتظار نمایش دکمه"
                            : !ok ? "مدل را آماده کنید" : "آمادهٔ شنیدن");
    sub.setText(
        Voice.active
            ? "برای پایان ضبط، دکمهٔ قرمز را بزنید."
            : !enabled
                ? "برای نمایش روی برنامه‌های دیگر، دکمه را روشن کنید."
                : !mic
                    ? "در بخش دسترسی‌ها روی میکروفون بزنید."
                    : !connected
                        ? (configured
                            ? "کمی صبر کنید. اگر وصل نشد، از بخش دسترسی‌ها وضعیت سرویس را در"
                                  + " تنظیمات بررسی کنید."
                            : "از بخش دسترسی‌ها، سرویس گفتار را فعال کنید.")
                        : !ok
                            ? "زبان را انتخاب و مدل را آماده کنید."
                            : "در کادر متن ضربه بزنید و دکمهٔ سبز را لمس کنید.");
    overlay.setText(enabled ? "پنهان کردن دکمه" : "نمایش دکمهٔ شناور");
    micRow.setText(mic ? "●   میکروفون     ·     مجاز" : "○   میکروفون     ·     درخواست مجوز");
    accessRow.setText(
        connected
            ? "●   دسترس‌پذیری     ·     متصل"
            : configured
                ? "◌   دسترس‌پذیری     ·     بررسی اتصال"
                : "○   دسترس‌پذیری     ·     فعال‌سازی");
    micRow.setTextColor(mic ? accent : ink);
    accessRow.setTextColor(connected ? accent : ink);
    repair.setVisibility(enabled && connected ? View.VISIBLE : View.GONE);
    repair.setEnabled(!Voice.active);
    picker.setEnabled(!freeze);
    live.setEnabled(!Voice.active);
    liveLabel.setText(
        live.isChecked()
            ? "کلمه‌ها حین صحبت نوشته می‌شوند و ممکن است خطا داشته باشند."
            : "متن با پایان جمله یا توقف ضبط وارد می‌شود.");
    info.setText(
        local
            ? "مدل داخل برنامه است"
            : cached
                ? "مدل روی گوشی ذخیره شده"
                : String.format(Locale.US, "حجم دانلود   %.1f MB", l.size / 1000000.));
    download.setVisibility(ok ? View.GONE : View.VISIBLE);
    download.setEnabled(!freeze);
    download.setText(
        Engine.busy
            ? "در حال آماده‌سازی…"
            : local || cached ? "فعال کردن زبان" : "دانلود و فعال‌سازی");
    select.setVisibility(!ok && !local && !freeze ? View.VISIBLE : View.GONE);
    browser.setVisibility(select.getVisibility());
    status.setText(
        ok
            ? "مدل فعال است"
            : Engine.busy || Engine.progress.startsWith("خطا") ? Engine.progress : "");
    status.setVisibility(status.length() > 0 ? View.VISIBLE : View.GONE);
  }

  final Runnable tick =
      new Runnable() {
        public void run() {
          if (resumed) {
            update();
            Engine.ui.postDelayed(this, 650);
          }
        }
      };

  void toggle() {
    if (Access.enabled(this)) Voice.switchOff(this);
    else {
      prefs.edit().putBoolean("overlay", true).apply();
      askedArm = false;
      if (Bubble.instance != null) Bubble.instance.sync();
      if (!Access.mic(this)) Access.request(this);
      else if (Bubble.instance == null) openAccess();
    }
    update();
  }

  void openAccess() {
    try {
      startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
    } catch (ActivityNotFoundException ex) {
      startActivity(new Intent(Settings.ACTION_SETTINGS));
    }
  }

  @Override
  public void onRequestPermissionsResult(int code, String[] p, int[] result) {
    super.onRequestPermissionsResult(code, p, result);
    if (code == 71 && !Access.mic(this)) Access.denied(this, () -> {});
    askedArm = false;
    update();
  }

  @Override
  protected void onResume() {
    super.onResume();
    resumed = true;
    askedArm = false;
    configured = Access.configured(this);
    if (Bubble.instance != null) Bubble.instance.sync();
    tick.run();
    if (!Access.mic(this) && !prefs.getBoolean("askedMic", false)) Access.request(this);
  }

  @Override
  protected void onPause() {
    resumed = false;
    Engine.ui.removeCallbacks(tick);
    super.onPause();
  }

  @Override
  protected void onActivityResult(int request, int result, Intent data) {
    super.onActivityResult(request, result, data);
    if (request == 42
        && result == RESULT_OK
        && data != null
        && data.getData() != null
        && !Voice.active) Engine.prepare(getApplicationContext(), chosen(), data.getData());
  }

  @Override
  protected void onSaveInstanceState(Bundle out) {
    out.putString("selected", chosen().code);
    super.onSaveInstanceState(out);
  }

  @Override
  public void onCreate(Bundle b) {
    prefs = Access.prefs(this);
    dark =
        prefs.getBoolean(
            "dark",
            (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES);
    setTheme(dark ? R.style.DarkTheme : R.style.AppTheme);
    super.onCreate(b);
    ink = dark ? 0xffebf6f5 : 0xff152f36;
    muted = dark ? 0xffacc3c6 : 0xff49626b;
    accent = dark ? 0xff70e8c6 : 0xff006857;
    card = dark ? 0xff1a292f : Color.WHITE;
    bg = dark ? 0xff10191e : 0xfff0f5f6;
    soft = dark ? 0xff1a403d : 0xffdef5ed;
    langs = Engine.list(this);
    embedded = Engine.bundled(this, langs.get(0));
    ScrollView scroll = new ScrollView(this);
    scroll.setBackgroundColor(bg);
    scroll.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
    scroll.setOnApplyWindowInsetsListener(
        (v, i) -> {
          Insets a =
              i.getInsets(
                  WindowInsets.Type.systemBars()
                      | WindowInsets.Type.displayCutout()
                      | WindowInsets.Type.ime());
          v.setPadding(a.left, a.top, a.right, a.bottom);
          return i;
        });
    LinearLayout root = new LinearLayout(this);
    root.setOrientation(LinearLayout.VERTICAL);
    root.setPadding(dp(17), dp(10), dp(17), dp(32));
    scroll.addView(root);
    LinearLayout header = new LinearLayout(this);
    header.setGravity(Gravity.CENTER_VERTICAL);
    root.addView(header, row(0));
    TextView title = line(header, "گفتار", 29, ink);
    title.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
    theme = line(header, dark ? "☀   تم روشن" : "☾   تم تیره", 15, accent);
    theme.setLayoutParams(new LinearLayout.LayoutParams(-2, dp(48)));
    theme.setPadding(dp(15), 0, dp(15), 0);
    theme.setBackground(shape(card, 18));
    theme.setOnClickListener(
        v -> {
          if (Voice.active) return;
          prefs.edit().putBoolean("dark", !dark).apply();
          recreate();
        });
    LinearLayout hero = panel(root);
    GradientDrawable gradient =
        new GradientDrawable(
            GradientDrawable.Orientation.TL_BR, new int[] {0xff124c4a, 0xff0a3540, 0xff102934});
    gradient.setCornerRadius(dp(24));
    hero.setBackground(gradient);
    line(hero, "تایپ صوتی   /   آفلاین", 13, 0xff83e6ce);
    headline = line(hero, "گفتار", 22, Color.WHITE);
    sub = line(hero, "", 15, 0xffd5eae8);
    overlay = action(hero, "", v -> toggle());
    overlay.setBackground(shape(0xff95efd4, 15));
    overlay.setTextColor(0xff123c37);
    LinearLayout d = panel(root);
    line(d, "دسترسی‌ها", 18, ink);
    micRow =
        option(
            d,
            v -> {
              if (Access.mic(this)) Access.settings(this);
              else Access.request(this);
            });
    accessRow = option(d, v -> openAccess());
    line(
        d,
        "فقط سرویس Goftar را روشن کنید. برای حذف دکمهٔ اضافی، میان‌بر دسترس‌پذیری آن را خاموش"
            + " بگذارید.",
        14,
        muted);
    repair =
        action(
            d,
            "بازسازی دکمه و بازگرداندن جای آن",
            v -> {
              prefs.edit().remove("x").remove("y").apply();
              if (Bubble.instance != null) Bubble.instance.repair();
              askedArm = false;
              update();
            });
    action(
        d,
        "تنظیمات اعلان ضبط",
        v -> {
          if (checkSelfPermission(POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[] {POST_NOTIFICATIONS}, 72);
          else
            startActivity(
                new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
        });
    LinearLayout a = panel(root);
    line(a, "زبان و مدل", 18, ink);
    picker = new Spinner(this, Spinner.MODE_DIALOG);
    picker.setPrompt("زبان گفتار");
    ArrayAdapter<Engine.Lang> adapter =
        new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, langs);
    adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
    picker.setAdapter(adapter);
    String last = prefs.getString("lang", "fa");
    if (b != null) last = b.getString("selected", last);
    for (int i = 0; i < langs.size(); i++)
      if (langs.get(i).code.equals(last)) picker.setSelection(i);
    a.addView(picker, new LinearLayout.LayoutParams(-1, dp(54)));
    info = line(a, "", 14, muted);
    status = line(a, "", 14, accent);
    download =
        action(
            a,
            "دریافت مدل",
            v -> {
              Engine.prepare(getApplicationContext(), chosen());
              update();
            });
    browser =
        action(
            a,
            "باز کردن لینک در مرورگر",
            v -> {
              try {
                startActivity(
                    new Intent(Intent.ACTION_VIEW, Uri.parse(Engine.BASE + chosen().name)));
              } catch (ActivityNotFoundException ex) {
                Toast.makeText(this, "مرورگر پیدا نشد", 1).show();
              }
            });
    select =
        action(
            a,
            "انتخاب فایل از گوشی",
            v -> {
              try {
                startActivityForResult(
                    new Intent(Intent.ACTION_OPEN_DOCUMENT)
                        .setType("*/*")
                        .addCategory(Intent.CATEGORY_OPENABLE),
                    42);
              } catch (ActivityNotFoundException ex) {
                Toast.makeText(this, "فایل‌منیجر پیدا نشد", 1).show();
              }
            });
    LinearLayout e = panel(root);
    live = new Switch(this);
    live.setText("تایپ زنده");
    live.setTextSize(18);
    live.setTextColor(ink);
    live.setMinHeight(dp(46));
    live.setChecked(prefs.getBoolean("live", true));
    live.setOnCheckedChangeListener(
        (v, x) -> {
          prefs.edit().putBoolean("live", x).apply();
          update();
        });
    e.addView(live, row(0));
    liveLabel = line(e, "", 14, muted);
    field = new EditText(this);
    field.setId(0x41023);
    field.setHint("اینجا امتحان کنید…");
    field.setMinLines(3);
    field.setGravity(Gravity.TOP | Gravity.RIGHT);
    field.setPadding(dp(14), dp(12), dp(14), dp(12));
    field.setBackground(shape(bg, 14));
    field.setTextColor(ink);
    field.setHintTextColor(muted);
    e.addView(field, row(12));
    line(root, "گفتار   ۱٫۲     •     پردازش صدا روی دستگاه", 14, muted);
    setContentView(scroll);
    picker.setOnItemSelectedListener(
        new AdapterView.OnItemSelectedListener() {
          public void onNothingSelected(AdapterView<?> v) {}

          public void onItemSelected(AdapterView<?> v, View child, int i, long id) {
            update();
          }
        });
    if (Engine.ready.isEmpty()
        && !Engine.busy
        && (chosen().cached(this) || Engine.bundled(this, chosen())))
      Engine.prepare(getApplicationContext(), chosen());
  }
}
