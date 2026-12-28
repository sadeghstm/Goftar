package ir.goftar.voice;

import android.accessibilityservice.*;
import android.app.KeyguardManager;
import android.content.*;
import android.content.res.Configuration;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.text.InputType;
import android.view.*;
import android.view.accessibility.AccessibilityEvent;
import android.view.inputmethod.EditorInfo;
import android.widget.*;

public final class Bubble extends AccessibilityService {
  static Bubble instance;
  WindowManager wm;
  WindowManager.LayoutParams lp;
  ImageView button;
  int generation, requestId, retries;
  boolean pending;
  String targetApp;
  int targetField;
  final BroadcastReceiver unlock =
      new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent intent) {
          if (instance == Bubble.this) {
            retries = 0;
            sync();
          }
        }
      };

  @Override
  public void onCreate() {
    super.onCreate();
    registerReceiver(unlock, new IntentFilter(Intent.ACTION_USER_PRESENT), RECEIVER_NOT_EXPORTED);
  }

  final Handler main = new Handler(Looper.getMainLooper());

  @Override
  public InputMethod onCreateInputMethod() {
    return new InputMethod(this) {
      @Override
      public void onStartInput(EditorInfo info, boolean restart) {
        super.onStartInput(info, restart);
        if (!restart) invalidateTarget();
      }

      @Override
      public void onFinishInput() {
        invalidateTarget();
        super.onFinishInput();
      }
    };
  }

  void invalidateTarget() {
    generation++;
    if (instance == this && Voice.instance != null) Voice.instance.cancel();
  }

  @Override
  public void onAccessibilityEvent(AccessibilityEvent event) {}

  @Override
  public void onInterrupt() {
    invalidateTarget();
  }

  @Override
  protected void onServiceConnected() {
    super.onServiceConnected();
    if (instance != null && instance != this) instance.detach();
    if (instance == this) removeButton();
    instance = this;
    wm = getSystemService(WindowManager.class);
    retries = 0;
    sync();
  }

  @Override
  public void onConfigurationChanged(Configuration c) {
    super.onConfigurationChanged(c);
    if (button != null) {
      clamp();
      updatePosition();
    }
  }

  @Override
  public boolean onUnbind(Intent i) {
    detach();
    return super.onUnbind(i);
  }

  @Override
  public void onDestroy() {
    detach();
    unregisterReceiver(unlock);
    super.onDestroy();
  }

  void detach() {
    main.removeCallbacksAndMessages(null);
    pending = false;
    if (instance == this) {
      invalidateTarget();
      instance = null;
      stopService(new Intent(this, Voice.class));
    }
    removeButton();
  }

  void sync() {
    if (instance != this) return;
    if (!Access.enabled(this)) {
      pending = false;
      removeButton();
      return;
    }
    if (button == null || !button.isAttachedToWindow()) {
      removeButton();
      show();
    }
    if (Engine.ready.isEmpty() && !Engine.busy && Engine.progress.isEmpty()) {
      String last = Access.prefs(this).getString("lang", "fa");
      for (Engine.Lang l : Engine.list(this))
        if (l.code.equals(last) && (l.cached(this) || Engine.bundled(this, l))) {
          Engine.prepare(getApplicationContext(), l);
          break;
        }
    }
  }

  void toast(String msg) {
    Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
  }

  EditorInfo editor() {
    if (getSystemService(KeyguardManager.class).isKeyguardLocked()) return null;
    InputMethod im = getInputMethod();
    if (im == null || !im.getCurrentInputStarted() || im.getCurrentInputConnection() == null)
      return null;
    EditorInfo e = im.getCurrentInputEditorInfo();
    if (e == null || e.inputType == 0) return null;
    int cls = e.inputType & InputType.TYPE_MASK_CLASS,
        v = e.inputType & InputType.TYPE_MASK_VARIATION;
    if (cls == InputType.TYPE_CLASS_TEXT && (v == 128 || v == 144 || v == 224)) return null;
    return cls == InputType.TYPE_CLASS_NUMBER && v == 16 ? null : e;
  }

  boolean same(EditorInfo e) {
    return e != null
        && e.fieldId == targetField
        && java.util.Objects.equals(e.packageName, targetApp);
  }

  boolean write(int id, String text) {
    if (instance != this || generation != id || !same(editor()) || !Access.enabled(this))
      return false;
    try {
      getInputMethod().getCurrentInputConnection().commitText(text, 1, null);
      return true;
    } catch (RuntimeException e) {
      return false;
    }
  }

  void tap() {
    if (Voice.active) {
      if (Voice.instance != null) Voice.instance.stopListening();
      return;
    }
    if (pending) {
      pending = false;
      style(0);
      return;
    }
    if (getSystemService(KeyguardManager.class).isKeyguardLocked()) return;
    if (Access.mic(this)) {
      if (Engine.busy) {
        toast("مدل در حال آماده‌سازی است");
        return;
      }
      if (Engine.ready.isEmpty()) {
        toast("ابتدا یک مدل انتخاب کنید");
        Access.openHome(this);
        return;
      }
      EditorInfo e = editor();
      if (e == null) {
        toast("داخل یک کادر متنی عادی بزنید تا صفحه‌کلید باز شود");
        return;
      }
      targetApp = e.packageName;
      targetField = e.fieldId;
      if (Voice.instance != null) {
        Voice.instance.listen(this, generation);
        return;
      }
    }
    pending = true;
    int id = ++requestId;
    try {
      startActivity(
          new Intent(this, Start.class)
              .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION));
    } catch (RuntimeException ex) {
      pending = false;
      Access.openHome(this);
    }
    main.postDelayed(
        () -> {
          if (pending && requestId == id) {
            pending = false;
            toast("برای بررسی مجوز میکروفون، گفتار را باز کنید");
          }
        },
        5500);
  }

  void resumeTap() {
    pending = false;
    if (Access.enabled(this)
        && Access.mic(this)
        && same(editor())
        && Voice.instance != null
        && !Engine.busy
        && !Engine.ready.isEmpty()) Voice.instance.listen(this, generation);
    else toast("روی کادر تایپ و سپس دکمهٔ گفتار بزنید");
  }

  void clamp() {
    Rect r = wm.getCurrentWindowMetrics().getBounds();
    lp.x = Math.max(0, Math.min(lp.x, r.width() - lp.width));
    lp.y = Math.max(0, Math.min(lp.y, r.height() - lp.height));
  }

  void updatePosition() {
    try {
      if (button != null && button.isAttachedToWindow()) wm.updateViewLayout(button, lp);
    } catch (RuntimeException e) {
      repair();
    }
  }

  void repair() {
    removeButton();
    retries = 0;
    sync();
  }

  void show() {
    if (button != null || wm == null) return;
    int size = (int) (56 * getResources().getDisplayMetrics().density);
    lp =
        new WindowManager.LayoutParams(
            size,
            size,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT);
    lp.gravity = Gravity.LEFT | Gravity.TOP;
    lp.x = Access.prefs(this).getInt("x", 14);
    lp.y = Access.prefs(this).getInt("y", 360);
    clamp();
    button = new ImageView(this);
    button.setScaleType(ImageView.ScaleType.CENTER);
    button.setOnClickListener(v -> tap());
    button.setOnTouchListener(
        new View.OnTouchListener() {
          int x, y;
          float a, b;
          boolean drag;

          public boolean onTouch(View v, MotionEvent e) {
            int dx = (int) (e.getRawX() - a), dy = (int) (e.getRawY() - b);
            switch (e.getActionMasked()) {
              case MotionEvent.ACTION_DOWN:
                a = e.getRawX();
                b = e.getRawY();
                x = lp.x;
                y = lp.y;
                drag = false;
                break;
              case MotionEvent.ACTION_MOVE:
                if (Math.hypot(dx, dy) > ViewConfiguration.get(Bubble.this).getScaledTouchSlop())
                  drag = true;
                if (drag) {
                  lp.x = x + dx;
                  lp.y = y + dy;
                  clamp();
                  updatePosition();
                }
                break;
              case MotionEvent.ACTION_UP:
                if (!drag) v.performClick();
                else Access.prefs(Bubble.this).edit().putInt("x", lp.x).putInt("y", lp.y).apply();
                break;
            }
            return true;
          }
        });
    button.addOnAttachStateChangeListener(
        new View.OnAttachStateChangeListener() {
          public void onViewAttachedToWindow(View v) {
            retries = 0;
          }

          public void onViewDetachedFromWindow(View v) {
            if (v == button && instance == Bubble.this) {
              button = null;
              main.postDelayed(Bubble.this::sync, 350);
            }
          }
        });
    style(Voice.active ? 1 : 0);
    try {
      wm.addView(button, lp);
    } catch (RuntimeException e) {
      button = null;
      if (retries++ < 3) main.postDelayed(this::sync, 700L * retries);
      else toast("در گفتار، بازسازی دکمه را بزنید");
    }
  }

  void style(int state) {
    if (button == null) return;
    GradientDrawable d = new GradientDrawable();
    d.setShape(GradientDrawable.OVAL);
    d.setColor(state == 1 ? 0xffcd3452 : state == 2 ? 0xff565f70 : 0xff007665);
    d.setStroke(4, Color.WHITE);
    button.setBackground(d);
    button.setImageResource(
        state == 0
            ? R.drawable.mic
            : state == 1 ? android.R.drawable.ic_media_pause : android.R.drawable.ic_popup_sync);
    button.setContentDescription(
        state == 0 ? "شروع گفتار" : state == 1 ? "پایان گفتار" : "در حال پردازش");
  }

  void removeButton() {
    ImageView old = button;
    button = null;
    if (old != null)
      try {
        wm.removeViewImmediate(old);
      } catch (RuntimeException ignored) {
      }
  }
}
