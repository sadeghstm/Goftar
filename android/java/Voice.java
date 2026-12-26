package ir.goftar.voice;
import android.app.*;
import android.os.*;
import android.media.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import java.nio.charset.StandardCharsets;

public final class Voice extends Service {
 static Voice instance;
 static volatile boolean active;
 volatile boolean stopping,cancelled;
 boolean wrote;
 public IBinder onBind(Intent intent){return null;}
 final BroadcastReceiver screen=new BroadcastReceiver(){public void onReceive(Context c,Intent i){cancel();}};
 @Override public void onCreate(){
  super.onCreate();getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel("voice","گفتار",NotificationManager.IMPORTANCE_LOW));
  registerReceiver(screen,new IntentFilter(Intent.ACTION_SCREEN_OFF),RECEIVER_NOT_EXPORTED);
 }
 Notification notice(boolean on){
  PendingIntent home=PendingIntent.getActivity(this,0,new Intent(this,Home.class),PendingIntent.FLAG_IMMUTABLE);
  PendingIntent quit=PendingIntent.getService(this,1,new Intent(this,Voice.class).setAction("quit"),PendingIntent.FLAG_IMMUTABLE);
  return new Notification.Builder(this,"voice").setSmallIcon(R.drawable.mic).setContentTitle(on?"گفتار در حال شنیدن است":"گفتار آماده است • "+Engine.ready)
   .setContentText(on?"برای پایان، دکمهٔ قرمز را بزنید":"میکروفون خاموش است").setOngoing(true).setOnlyAlertOnce(true)
   .setContentIntent(home).addAction(new Notification.Action.Builder(null,"بستن گفتار",quit).build()).build();
 }
 @Override public int onStartCommand(Intent intent,int flags,int id){
  if(intent==null||"quit".equals(intent.getAction())){stopSelf();return START_NOT_STICKY;}
  try{
   startForeground(29,notice(false),ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
   if(Bubble.instance==null||Engine.ready.isEmpty()){stopSelf();return START_NOT_STICKY;}
   instance=this;Bubble.instance.show();
  }catch(RuntimeException ex){android.widget.Toast.makeText(this,"مجوز میکروفون و دسترس‌پذیری را بررسی کنید",1).show();stopSelf();}
  return START_NOT_STICKY;
 }
 void cancel(){if(active){cancelled=true;stopping=true;}}
 void stopListening(){stopping=true;if(Bubble.instance!=null)Bubble.instance.style(2);}
 void deliver(Bubble b,int id,byte[] data){
  if(data==null||cancelled)return;
  String text=new String(data,StandardCharsets.UTF_8);
  Engine.ui.post(()->{if(!cancelled&&instance==this){
   if(b.write(id,text))wrote=true;else cancel();
  }});
 }
 void listen(Bubble b,int id){
  if(active||Engine.busy||Engine.model==0)return;
  active=true;stopping=false;cancelled=false;wrote=false;
  boolean fast=getSharedPreferences("prefs",0).getBoolean("live",true);
  b.style(1);getSystemService(NotificationManager.class).notify(29,notice(true));
  Engine.worker.execute(()->{
   AudioRecord mic=null;long run=0;boolean failed=false;
   try{
    run=Engine.begin(Engine.model,Engine.ready,fast);
    if(run==0)throw new IllegalStateException();
    int min=AudioRecord.getMinBufferSize(16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT);
    if(min<0)throw new IllegalStateException();
    mic=new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION,16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT,Math.max(min*2,96000));
    mic.startRecording();
    if(mic.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING)throw new IllegalStateException();
    short[] a=new short[800];
    while(!stopping){
     int n=mic.read(a,0,a.length);
     if(n<0)throw new IllegalStateException();
     if(n>0)deliver(b,id,Engine.feed(run,a,n));
    }
    mic.stop();mic.release();mic=null;
    if(!cancelled)deliver(b,id,Engine.feed(run,null,-1));
   }catch(RuntimeException e){failed=true;}
   finally{
    if(mic!=null)mic.release();if(run!=0)Engine.end(run);
    final boolean error=failed;
    Engine.ui.post(()->{
     active=false;
     if(instance==this){
      b.style(0);getSystemService(NotificationManager.class).notify(29,notice(false));
      if(error)b.toast("میکروفون در دسترس نیست");
      else if(!cancelled&&!wrote)b.toast("گفتاری تشخیص داده نشد");
     }
    });
   }
  });
 }
 @Override public void onDestroy(){
  cancel();instance=null;if(Bubble.instance!=null)Bubble.instance.hide();
  unregisterReceiver(screen);stopForeground(STOP_FOREGROUND_REMOVE);super.onDestroy();
 }
}
