package ir.goftar.voice;

import static android.Manifest.permission.RECORD_AUDIO;

import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.provider.Settings;
import android.widget.Toast;

final class Access {
  static SharedPreferences prefs(Context c) {
    return c.getSharedPreferences("prefs", 0);
  }

  static boolean enabled(Context c) {
    return prefs(c).getBoolean("overlay", true);
  }

  static boolean mic(Context c) {
    return c.checkSelfPermission(RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
  }

  static boolean configured(Context c) {
    String list =
        Settings.Secure.getString(
            c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
    if (list != null)
      for (String id : list.split(":"))
        if (new ComponentName(c, Bubble.class).equals(ComponentName.unflattenFromString(id)))
          return true;
    return false;
  }

  static void settings(Activity a) {
    a.startActivity(
        new Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:" + a.getPackageName())));
  }

  static void request(Activity a) {
    if (mic(a)) return;
    prefs(a).edit().putBoolean("askedMic", true).apply();
    a.requestPermissions(new String[] {RECORD_AUDIO}, 71);
  }

  static void denied(Activity a, Runnable close) {
    boolean retry = a.shouldShowRequestPermissionRationale(RECORD_AUDIO);
    AlertDialog dialog =
        new AlertDialog.Builder(a)
            .setTitle("اجازهٔ میکروفون")
            .setMessage(
                retry
                    ? "برای تبدیل صدا به متن به میکروفون نیاز داریم. ضبط فقط با لمس دکمه شروع"
                          + " می‌شود."
                    : "اندروید ممکن است دوباره پنجرهٔ اجازه را نشان ندهد. در اطلاعات برنامه، از بخش"
                          + " مجوزها، میکروفون را هنگام استفاده مجاز کنید.")
            .setNegativeButton("فعلاً نه", (d, i) -> close.run())
            .setPositiveButton(
                retry ? "درخواست دوباره" : "اطلاعات برنامه",
                (d, i) -> {
                  if (retry) request(a);
                  else {
                    settings(a);
                    close.run();
                  }
                })
            .setOnCancelListener(d -> close.run())
            .create();
    dialog.show();
  }

  static void openHome(Context c) {
    try {
      c.startActivity(
          new Intent(c, Home.class)
              .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP));
    } catch (RuntimeException e) {
      Toast.makeText(c, "گفتار را باز کنید و مجوزها را بررسی کنید", 1).show();
    }
  }
}
