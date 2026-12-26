package ir.goftar.voice;
import android.accessibilityservice.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.*;
import android.view.accessibility.AccessibilityEvent;
import android.view.inputmethod.EditorInfo;
import android.text.InputType;
import android.widget.*;
import android.app.KeyguardManager;

public final class Bubble extends AccessibilityService {
 static Bubble instance;
 WindowManager wm;WindowManager.LayoutParams lp;ImageView button;int generation;
 @Override public InputMethod onCreateInputMethod(){
  return new InputMethod(this){
   @Override public void onStartInput(EditorInfo info,boolean restart){
    super.onStartInput(info,restart);if(!restart)invalidateTarget();
   }
   @Override public void onFinishInput(){invalidateTarget();super.onFinishInput();}
  };
 }
 void invalidateTarget(){generation++;if(Voice.instance!=null)Voice.instance.cancel();}
 @Override public void onAccessibilityEvent(AccessibilityEvent event){}
 @Override public void onInterrupt(){invalidateTarget();}
 @Override protected void onServiceConnected(){
  super.onServiceConnected();instance=this;wm=getSystemService(WindowManager.class);
  if(Voice.instance!=null)show();
 }
 @Override public void onDestroy(){
  hide();if(instance==this)instance=null;
  stopService(new Intent(this,Voice.class));super.onDestroy();
 }
 void toast(String msg){Toast.makeText(this,msg,Toast.LENGTH_SHORT).show();}
 boolean editor(){
  if(getSystemService(KeyguardManager.class).isKeyguardLocked())return false;
  InputMethod im=getInputMethod();
  if(im==null||!im.getCurrentInputStarted()||im.getCurrentInputConnection()==null)return false;
  EditorInfo e=im.getCurrentInputEditorInfo();if(e==null||e.inputType==0)return false;
  int cls=e.inputType&InputType.TYPE_MASK_CLASS,v=e.inputType&InputType.TYPE_MASK_VARIATION;
  if(cls==InputType.TYPE_CLASS_TEXT&&(v==128||v==144||v==224))return false;
  return !(cls==InputType.TYPE_CLASS_NUMBER&&v==16);
 }
 boolean write(int id,String text){
  if(generation!=id||!editor())return false;
  try{getInputMethod().getCurrentInputConnection().commitText(text,1,null);return true;}
  catch(RuntimeException e){return false;}
 }
 void show(){
  if(button!=null)return;
  int size=(int)(58*getResources().getDisplayMetrics().density);
  lp=new WindowManager.LayoutParams(size,size,WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,PixelFormat.TRANSLUCENT);
  lp.gravity=Gravity.LEFT|Gravity.TOP;
  lp.x=getSharedPreferences("prefs",0).getInt("x",14);lp.y=getSharedPreferences("prefs",0).getInt("y",360);
  button=new ImageView(this);button.setScaleType(ImageView.ScaleType.CENTER);
  button.setOnClickListener(v->{
   if(Voice.instance==null)return;
   if(Voice.active){Voice.instance.stopListening();return;}
   if(!editor()){toast("ابتدا در یک کادر متنی معمولی بزنید");return;}
   Voice.instance.listen(this,generation);
  });
  button.setOnTouchListener(new View.OnTouchListener(){
   int x,y;float a,b;boolean drag;
   public boolean onTouch(View v,MotionEvent e){
    int dx=(int)(e.getRawX()-a),dy=(int)(e.getRawY()-b);
    switch(e.getActionMasked()){
     case MotionEvent.ACTION_DOWN:a=e.getRawX();b=e.getRawY();x=lp.x;y=lp.y;drag=false;break;
     case MotionEvent.ACTION_MOVE:
      if(Math.hypot(dx,dy)>ViewConfiguration.get(Bubble.this).getScaledTouchSlop())drag=true;
      if(drag){Rect r=wm.getCurrentWindowMetrics().getBounds();lp.x=Math.max(0,Math.min(x+dx,r.width()-size));lp.y=Math.max(0,Math.min(y+dy,r.height()-size));wm.updateViewLayout(v,lp);}break;
     case MotionEvent.ACTION_UP:
      if(!drag)v.performClick();else getSharedPreferences("prefs",0).edit().putInt("x",lp.x).putInt("y",lp.y).apply();break;
    }return true;
   }
  });
  style(0);
  try{wm.addView(button,lp);}catch(RuntimeException e){button=null;toast("نمایش دکمه ممکن نشد");stopService(new Intent(this,Voice.class));}
 }
 void style(int state){
  if(button==null)return;
  GradientDrawable d=new GradientDrawable();d.setShape(GradientDrawable.OVAL);
  d.setColor(state==1?0xffbd3145:state==2?0xff565f70:0xff00695c);d.setStroke(4,Color.WHITE);
  button.setBackground(d);button.setImageResource(state==0?R.drawable.mic:state==1?android.R.drawable.ic_media_pause:android.R.drawable.ic_popup_sync);
  button.setContentDescription(state==0?"شروع گفتار":state==1?"پایان گفتار":"در حال پردازش");
 }
 void hide(){invalidateTarget();if(button!=null){wm.removeView(button);button=null;}}
}
