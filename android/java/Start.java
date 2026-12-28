package ir.goftar.voice;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.widget.*;

// Only opened by a deliberate tap after a cold start or loss of microphone permission.
// Keep the original editor focused while starting the microphone foreground service.
public final class Start extends Activity {
  boolean started;

  @Override
  protected void onCreate(Bundle state) {
    super.onCreate(state);
    if (state != null) {
      finish();
      return;
    }
    if (Access.mic(this)) {
      getWindow()
          .addFlags(
              WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                  | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL);
      getWindow().setGravity(Gravity.TOP | Gravity.CENTER_HORIZONTAL);
      TextView t = new TextView(this);
      t.setText("گفتار  •  آماده‌سازی میکروفون");
      t.setPadding(34, 24, 34, 24);
      t.setTextColor(Color.WHITE);
      t.setBackgroundColor(0xff12594f);
      setContentView(t);
      getWindow().setLayout(-2, -2);
    }
  }

  @Override
  protected void onResume() {
    super.onResume();
    if (started || isFinishing()) return;
    started = true;
    if (!Access.mic(this)) {
      Access.request(this);
      return;
    }
    getWindow()
        .getDecorView()
        .post(
            () -> {
              Bubble b = Bubble.instance;
              if (isFinishing()
                  || isDestroyed()
                  || b == null
                  || !Access.enabled(this)
                  || !b.pending) {
                finish();
                return;
              }
              if (!Voice.arm(this)) {
                b.toast("برای آماده‌سازی، گفتار را باز کنید");
                b.pending = false;
              }
              waitReady(0);
            });
  }

  void waitReady(int n) {
    if (isFinishing() || isDestroyed()) return;
    Bubble b = Bubble.instance;
    if (b == null || !b.pending) {
      finish();
      return;
    }
    if (Voice.instance != null) {
      int id = b.requestId;
      finish();
      Engine.ui.postDelayed(
          () -> {
            if (b == Bubble.instance && b.pending && id == b.requestId) b.resumeTap();
          },
          180);
    } else if (n >= 45) {
      b.pending = false;
      b.toast("اتصال به سرویس صدا برقرار نشد");
      finish();
    } else Engine.ui.postDelayed(() -> waitReady(n + 1), 60);
  }

  @Override
  public void onRequestPermissionsResult(int code, String[] p, int[] result) {
    super.onRequestPermissionsResult(code, p, result);
    if (code != 71) return;
    if (Bubble.instance != null) Bubble.instance.pending = false;
    if (Access.mic(this)) {
      Toast.makeText(this, "میکروفون مجاز شد. دوباره روی دکمهٔ گفتار بزنید.", 1).show();
      finish();
    } else Access.denied(this, this::finish);
  }
}
