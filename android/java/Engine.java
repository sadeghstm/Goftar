package ir.goftar.voice;
import android.content.*;
import android.os.*;
import java.util.*;
import java.io.*;
import java.net.*;
import java.security.*;
import java.util.concurrent.*;
import javax.net.ssl.HttpsURLConnection;
import java.nio.charset.StandardCharsets;

final class Engine {
 static {System.loadLibrary("goftar");}
 static native long load(String path);
 static native void release(long p);
 static native long begin(long model,String code,boolean live);
 static native byte[] feed(long run,short[] data,int n);
 static native void end(long run);
 static final ExecutorService worker=Executors.newSingleThreadExecutor(r->new Thread(null,r,"Goftar",8*1024*1024));
 static final Handler ui=new Handler(Looper.getMainLooper());
 static volatile long model;
 static volatile String ready="",progress="";
 static volatile boolean busy;
 static String loaded="";
 static final String BASE="https://raw.githubusercontent.com/dkaraush/tinyasr/39021c5372df3d311c9968583c60331e03ab097b/models/";
 static class Lang {
  final String code,name,sha; final long size;
  Lang(String line){String[] a=line.split("\t");code=a[0];name=a[1];size=Long.parseLong(a[2]);sha=a[3];}
  File file(Context c){return new File(c.getNoBackupFilesDir(),name);}
  boolean cached(Context c){return file(c).length()==size;}
  public String toString(){
    String base=code.split("[-_]")[0];
    String display=new Locale(base).getDisplayLanguage(new Locale("fa"));
    if(base.equals("fa"))return "فارسی";
    if(base.equals("en"))return "English  •  انگلیسی";
    return display+"   ("+code+")";
  }
 }
 static ArrayList<Lang> list(Context c){
  LinkedHashMap<String,Lang> langs=new LinkedHashMap<>();
  try(BufferedReader br=new BufferedReader(new InputStreamReader(c.getAssets().open("models.tsv"),StandardCharsets.UTF_8))){
    String row;while((row=br.readLine())!=null){Lang l=new Lang(row);langs.put(l.code,l);}
  }catch(IOException e){throw new IllegalStateException(e);}
  ArrayList<Lang> a=new ArrayList<>(langs.values());
  a.remove(langs.get("fa"));a.add(0,langs.get("fa"));return a;
 }
 static String hash(MessageDigest d){
  StringBuilder s=new StringBuilder();for(byte b:d.digest())s.append(String.format(Locale.US,"%02x",b&255));return s.toString();
 }
 static boolean bundled(Context c,Lang l){
  if(!l.name.equals("en-fa.tzf.gz"))return false;
  try(InputStream s=c.getAssets().open("bilingual.bin")){return true;}catch(IOException e){return false;}
 }
 static void prepare(Context c,Lang l){prepare(c,l,null);}
 static void prepare(Context c,Lang l,android.net.Uri uri){
  if(busy||Voice.active)return;
  busy=true;progress="در حال بررسی مدل…";
  worker.execute(()->{
   File file=l.file(c),tmp=new File(file+".part");
   try{
    if(!loaded.equals(l.name)||model==0){
     byte[] block=new byte[65536];MessageDigest d=MessageDigest.getInstance("SHA-256");
     if(l.cached(c)){
      try(InputStream in=new FileInputStream(file)){int n;while((n=in.read(block))!=-1)d.update(block,0,n);}
      if(!hash(d).equals(l.sha))file.delete();
     }
     if(!l.cached(c)){
      HttpsURLConnection http=null;
      try{
       InputStream source;
       boolean local=uri!=null||bundled(c,l);
       if(uri!=null)source=c.getContentResolver().openInputStream(uri);
       else if(local)source=c.getAssets().open("bilingual.bin");
       else{
        progress="در حال اتصال برای دانلود…";
        http=(HttpsURLConnection)new URL(BASE+l.name).openConnection();
        http.setConnectTimeout(20000);http.setReadTimeout(30000);
        http.setRequestProperty("Accept-Encoding","identity");
        if(http.getResponseCode()!=200)throw new IOException("HTTP "+http.getResponseCode());
        source=http.getInputStream();
       }
       d.reset();
       try(InputStream in=source;FileOutputStream out=new FileOutputStream(tmp)){
        long done=0;int n;while((n=in.read(block))!=-1){
         done+=n;if(done>l.size)throw new IOException("size");
         out.write(block,0,n);d.update(block,0,n);
         progress=(local?"نصب مدل  ":"دانلود مدل  ")+(done*100/l.size)+"٪";
        }
        out.getFD().sync();
       }
       if(!hash(d).equals(l.sha))throw new IOException("فایل ناقص است یا با زبان انتخابی مطابقت ندارد. "+l.name);
       if(!tmp.renameTo(file))throw new IOException("ذخیرهٔ مدل روی گوشی ناموفق بود");
      }finally{if(http!=null)http.disconnect();tmp.delete();}
     }
     progress="بارگذاری مدل در حافظه…";
     ready="";if(model!=0){release(model);model=0;}
     model=load(file.getAbsolutePath());if(model==0)throw new IOException("model");
     loaded=l.name;
    }
    long test=begin(model,l.code,false);if(test==0)throw new IOException("language");end(test);
    ready=l.code;c.getSharedPreferences("prefs",0).edit().putString("lang",l.code).apply();
    progress="مدل آماده است";
   }catch(Exception e){progress="خطا در دریافت یا بارگذاری مدل. فایل مورد نیاز "+l.name+"\n"+e.getClass().getSimpleName()+" "+e.getMessage();}
   finally{busy=false;}
  });
 }
}
