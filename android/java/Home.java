package ir.goftar.voice;
import android.app.*;
import android.content.*;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.content.pm.PackageManager;
import java.util.ArrayList;
import java.util.Locale;
import static android.Manifest.permission.*;

public final class Home extends Activity {
 static final int GREEN=0xff00695c,INK=0xff173733,GRAY=0xff496560;
 SharedPreferences prefs;ArrayList<Engine.Lang> langs;
 Spinner picker;TextView status,info,accessText;Button download,start,access,select,browser; boolean embedded;
 boolean resumed;
 int dp(int value){return Math.round(value*getResources().getDisplayMetrics().density);}
 LinearLayout.LayoutParams row(int margin){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(margin);return p;}
 GradientDrawable shape(int color,int r){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(r));return d;}
 LinearLayout panel(LinearLayout parent){
  LinearLayout box=new LinearLayout(this);box.setOrientation(LinearLayout.VERTICAL);box.setPadding(dp(18),dp(12),dp(18),dp(18));box.setBackground(shape(Color.WHITE,20));parent.addView(box,row(14));return box;
 }
 TextView line(LinearLayout box,String s,int size,int color){
  TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);t.setGravity(Gravity.RIGHT);t.setLineSpacing(dp(2),1.08f);
  if(size>=18)t.setTypeface(Typeface.DEFAULT_BOLD);box.addView(t,row(5));return t;
 }
 Button action(LinearLayout box,String s,View.OnClickListener click){
  Button b=new Button(this);b.setText(s);b.setTextSize(16);b.setTextColor(Color.WHITE);b.setBackground(shape(GREEN,14));b.setMinHeight(dp(50));b.setOnClickListener(click);box.addView(b,row(12));return b;
 }
 Engine.Lang chosen(){return langs.get(Math.max(0,picker.getSelectedItemPosition()));}
 void enable(Button b,boolean yes){b.setEnabled(yes);b.setAlpha(yes?1:.48f);}
 void refresh(){
  Engine.Lang l=chosen();boolean enabled=Voice.instance!=null;
  boolean ok=Engine.ready.equals(l.code)&&!Engine.busy;
  boolean local=embedded&&l.name.equals("en-fa.tzf.gz");
  boolean show=!l.cached(this)&&!local;
  select.setVisibility(show?View.VISIBLE:View.GONE); browser.setVisibility(show?View.VISIBLE:View.GONE);
  enable(select,!Engine.busy&&!enabled&&!Voice.active);enable(browser,!Engine.busy&&!enabled&&!Voice.active);
  info.setText(local?"مدل داخل برنامه است و اینترنت لازم ندارد":l.cached(this)?"ذخیره‌شده روی گوشی":String.format(Locale.US,"حجم مدل  %.1f MB",l.size/1000000.));
  picker.setEnabled(!Engine.busy&&!enabled&&!Voice.active);
  download.setText(ok?"مدل آماده است":(l.cached(this)||local)?"بارگذاری از گوشی":"دریافت و آماده‌سازی مدل");
  enable(download,!ok&&!Engine.busy&&!enabled&&!Voice.active);
  status.setText(enabled?"برای تغییر زبان، دکمهٔ شناور را خاموش کنید.":ok?"تشخیص گفتار روی گوشی انجام می‌شود.":Engine.busy||Engine.progress.startsWith("خطا")?Engine.progress:"");
  accessText.setText(Bubble.instance==null?"در تنظیمات دسترس‌پذیری، Goftar را از بخش برنامه‌های نصب‌شده فعال کنید و برگردید.":"سرویس تایپ فعال است.");
  access.setText(Bubble.instance==null?"باز کردن تنظیمات دسترس‌پذیری":"مدیریت دسترس‌پذیری");
  start.setText(enabled?"خاموش کردن دکمهٔ شناور":"روشن کردن دکمهٔ شناور");
  start.setBackground(shape(enabled?0xffa32d43:GREEN,14));
  enable(start,enabled||(ok&&Bubble.instance!=null&&!Voice.active));
 }
 final Runnable update=new Runnable(){public void run(){if(resumed){refresh();Engine.ui.postDelayed(this,450);}}};
 void launch(){
  if(Voice.instance!=null){stopService(new Intent(this,Voice.class));return;}
  if(checkSelfPermission(RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
   requestPermissions(new String[]{RECORD_AUDIO,POST_NOTIFICATIONS},10);return;
  }
  if(Bubble.instance!=null&&Engine.ready.equals(chosen().code)&&!Engine.busy){
   try{startForegroundService(new Intent(this,Voice.class));}
   catch(RuntimeException e){Toast.makeText(this,"مجوز میکروفون را بررسی کنید",1).show();}
  }
 }
 @Override public void onRequestPermissionsResult(int code,String[] p,int[] result){
  super.onRequestPermissionsResult(code,p,result);
  if(code==10&&checkSelfPermission(RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED)getWindow().getDecorView().post(this::launch);
  else Toast.makeText(this,"از تنظیمات برنامه، مجوز میکروفون را فعال کنید",1).show();
 }
 @Override protected void onResume(){super.onResume();resumed=true;update.run();}
 @Override protected void onPause(){resumed=false;Engine.ui.removeCallbacks(update);super.onPause();}
 @Override protected void onActivityResult(int request,int result,Intent data){
  super.onActivityResult(request,result,data);
  if(request==42&&result==RESULT_OK&&data!=null&&data.getData()!=null&&Voice.instance==null)
    Engine.prepare(getApplicationContext(),chosen(),data.getData());
 }
 @Override public void onCreate(Bundle b){
  super.onCreate(b);
  prefs=getSharedPreferences("prefs",0);langs=Engine.list(this);embedded=Engine.bundled(this,langs.get(0));
  ScrollView scroll=new ScrollView(this);scroll.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
  scroll.setOnApplyWindowInsetsListener((v,i)->{Insets a=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());v.setPadding(a.left,a.top,a.right,a.bottom);return i;});
  LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(dp(18),dp(14),dp(18),dp(30));scroll.addView(root);
  TextView title=line(root,"گفتار",30,GREEN);title.setCompoundDrawablesWithIntrinsicBounds(0,0,R.drawable.icon,0);title.setCompoundDrawablePadding(dp(12));title.setGravity(Gravity.RIGHT|Gravity.CENTER_VERTICAL);
  line(root,"تایپ صوتی آفلاین  •  "+langs.size()+" گزینهٔ زبان و گویش",15,GRAY);
  LinearLayout a=panel(root);line(a,"۱    زبان گفتار",19,INK);
  picker=new Spinner(this,Spinner.MODE_DIALOG);picker.setPrompt("زبان گفتار");
  ArrayAdapter<Engine.Lang> adapter=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,langs);
  adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);picker.setAdapter(adapter);
  String last=prefs.getString("lang","fa");for(int i=0;i<langs.size();i++)if(langs.get(i).code.equals(last))picker.setSelection(i);
  a.addView(picker,new LinearLayout.LayoutParams(-1,dp(54)));
  info=line(a,"",14,GRAY);download=action(a,"دریافت مدل",v->{Engine.prepare(getApplicationContext(),chosen());refresh();});
  status=line(a,"",14,GREEN);
  browser=action(a,"باز کردن لینک مدل در مرورگر",v->{
   try{startActivity(new Intent(Intent.ACTION_VIEW,android.net.Uri.parse(Engine.BASE+chosen().name)));}
   catch(ActivityNotFoundException ex){Toast.makeText(this,"مرورگر پیدا نشد",1).show();}
  });
  select=action(a,"انتخاب فایل مدل از گوشی",v->{
   try{startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE),42);}
   catch(ActivityNotFoundException ex){Toast.makeText(this,"فایل‌منیجر پیدا نشد",1).show();}
  });
  LinearLayout d=panel(root);line(d,"۲    اجازهٔ تایپ در برنامه‌ها",19,INK);
  line(d,"این سرویس دکمهٔ شناور را نمایش می‌دهد و گفتار را در کادر فعال می‌نویسد. برنامه محتوای پنجره‌ها را نمی‌خواند.",14,GRAY);
  accessText=line(d,"",14,GREEN);
  access=action(d,"تنظیمات",v->startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
  LinearLayout e=panel(root);line(e,"۳    دکمهٔ شناور",19,INK);
  CheckBox live=new CheckBox(this);live.setText("تایپ زنده در حین صحبت");live.setChecked(prefs.getBoolean("live",true));live.setOnCheckedChangeListener((v,x)->prefs.edit().putBoolean("live",x).apply());e.addView(live,row(4));
  line(e,"برای دقت بیشتر، تایپ زنده را خاموش کنید تا متن پس از مکث یا توقف ثبت شود.",14,GRAY);
  start=action(e,"روشن کردن",v->launch());
  line(e,"در کادر متن ضربه بزنید. دکمهٔ سبز را لمس کنید و حرف بزنید. برای پایان، دکمهٔ قرمز را بزنید. برای جابه‌جایی، دکمه را بکشید.",15,INK);
  EditText test=new EditText(this);test.setHint("اینجا امتحان کنید…");test.setMinLines(2);test.setGravity(Gravity.TOP|Gravity.RIGHT);e.addView(test,row(10));
  line(root,"صدا ذخیره یا ارسال نمی‌شود. اینترنت فقط برای دریافت مدل لازم است.",14,GRAY);
  line(root,"Goftar 1.1   •   TinyASR   •   GPLv3+",13,GRAY);
  setContentView(scroll);
  if(Engine.ready.isEmpty()&&!Engine.busy&&(chosen().cached(this)||Engine.bundled(this,chosen())))Engine.prepare(getApplicationContext(),chosen());
 }
}
