package com.dilekci.scanner;
import android.app.*; import android.os.*; import android.content.*; import android.net.Uri; import android.widget.*; import android.view.*; import android.text.InputType;
import androidx.media3.common.*; import androidx.media3.exoplayer.ExoPlayer;
import java.util.HashSet; import java.io.*; import java.net.*; import java.nio.charset.StandardCharsets; import java.util.concurrent.*;

public class MainActivity extends Activity {
 EditText url,user,pass; TextView status; Button start,local,xt,save,stop; volatile boolean cancelled; volatile boolean busy; File result; int total,ok,fail,channelCount,duplicates,stalls,unopened; Handler main=new Handler(Looper.getMainLooper()); ExoPlayer player; volatile CountDownLatch pending; volatile boolean playable;
 @Override public void onCreate(Bundle b){super.onCreate(b); ScrollView scroll=new ScrollView(this); LinearLayout l=new LinearLayout(this); l.setOrientation(1); l.setPadding(24,24,24,24); scroll.addView(l); setContentView(scroll); TextView title=new TextView(this); title.setText("DİLEKÇİ IPTV SCANNER PRO"); title.setTextSize(24); l.addView(title); url=field(l,"HTTP / HTTPS M3U adresi veya Xtream sunucusu"); user=field(l,"Xtream kullanıcı adı"); pass=field(l,"Xtream parola"); pass.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD); start=button(l,"URL tara",()->begin(url.getText().toString().trim(),null)); xt=button(l,"Xtream Codes tara",()->startXtream()); local=button(l,"Dosyadan M3U / M3U8 seç",()->{Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.setType("*/*");i.addCategory(Intent.CATEGORY_OPENABLE);startActivityForResult(i,1);}); stop=button(l,"Taramayı durdur",()->{cancelled=true; if(pending!=null)pending.countDown();}); save=button(l,"Başarılı kanalları M3U kaydet",()->{Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT);i.setType("audio/x-mpegurl");i.putExtra(Intent.EXTRA_TITLE,"basarili_kanallar.m3u");startActivityForResult(i,2);}); save.setEnabled(false);stop.setEnabled(false);status=new TextView(this);status.setTextSize(20);status.setText("Yalnızca erişim izniniz olan yayınları tarayın.");l.addView(status); }
 void startXtream(){
  String base=url.getText().toString().trim(), username=user.getText().toString().trim(), password=pass.getText().toString();
  if(base.isEmpty()||username.isEmpty()||password.isEmpty()){status.setText("Sunucu, kullanıcı adı ve parola gerekli.");return;}
  try{
   URL server=new URL(base);
   if((!server.getProtocol().equals("http")&&!server.getProtocol().equals("https"))||server.getHost().isEmpty()||server.getUserInfo()!=null)throw new IOException();
   String path=server.getPath().replaceAll("/+$", "").replaceFirst("/(get|player_api)\\.php$", "");
   String endpoint=server.getProtocol()+"://"+server.getAuthority()+path+"/get.php";
   begin(endpoint+"?username="+URLEncoder.encode(username,"UTF-8")+"&password="+URLEncoder.encode(password,"UTF-8")+"&type=m3u_plus&output=ts",null);
  }catch(Exception e){status.setText("Geçersiz sunucu adresi. http:// veya https:// ile başlayın.");}
 }
 EditText field(LinearLayout l,String hint){EditText e=new EditText(this);e.setSingleLine(true);e.setHint(hint);l.addView(e);return e;} Button button(LinearLayout l,String s,Runnable r){Button b=new Button(this);b.setText(s);b.setOnClickListener(v->r.run());l.addView(b);return b;}
 void controls(boolean running){start.setEnabled(!running);xt.setEnabled(!running);local.setEnabled(!running);stop.setEnabled(running);save.setEnabled(!running&&ok>0);}
 @Override protected void onActivityResult(int r,int c,Intent d){super.onActivityResult(r,c,d);if(c!=RESULT_OK||d==null)return;if(r==1)begin(null,d.getData());if(r==2){Uri dest=d.getData();new Thread(()->{try(InputStream in=new FileInputStream(result);OutputStream out=getContentResolver().openOutputStream(dest)){byte[] buf=new byte[8192];int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);main.post(()->Toast.makeText(this,"Kaydedildi",Toast.LENGTH_LONG).show());}catch(Exception e){main.post(()->status.setText("Kaydetme başarısız"));}}).start();}}
 InputStream open(String address,Uri file)throws Exception{if(file!=null)return getContentResolver().openInputStream(file);URL u=new URL(address);if(!u.getProtocol().equals("http")&&!u.getProtocol().equals("https"))throw new IOException();HttpURLConnection c=(HttpURLConnection)u.openConnection();c.setConnectTimeout(15000);c.setReadTimeout(15000);int code=c.getResponseCode();if(code<200||code>=300){c.disconnect();throw new IOException("HTTP "+code);}return c.getInputStream();}
 void begin(String address,Uri file){
  if(busy)return;busy=true;cancelled=false;total=ok=fail=channelCount=duplicates=stalls=unopened=0;controls(true);status.setText("Kanal sayısı hesaplanıyor...");
  new Thread(()->{String ending="Tamamlandı";File queue=new File(getCacheDir(),"scan_queue.tmp");
   try{
    result=new File(getCacheDir(),"successful.m3u");
    try(BufferedReader in=new BufferedReader(new InputStreamReader(open(address,file),StandardCharsets.UTF_8));BufferedWriter q=new BufferedWriter(new OutputStreamWriter(new FileOutputStream(queue),StandardCharsets.UTF_8))){
     String line,meta=null;while(!cancelled&&(line=in.readLine())!=null){line=line.trim();if(line.startsWith("\uFEFF"))line=line.substring(1);if(line.startsWith("#EXTINF:")){meta=line;continue;}if(line.isEmpty()||line.startsWith("#"))continue;
      String link=line;if(address!=null)try{link=new URL(new URL(address),line).toString();}catch(Exception ignored){}
      if(!link.startsWith("http://")&&!link.startsWith("https://")){meta=null;continue;}
      channelCount++;q.write((meta==null?"#EXTINF:-1,Kanal "+channelCount:meta)+"\n"+link+"\n");meta=null;
     }
    }
    report("Kanal sayımı tamamlandı");HashSet<String> seen=new HashSet<>();
    try(BufferedReader q=new BufferedReader(new InputStreamReader(new FileInputStream(queue),StandardCharsets.UTF_8));BufferedWriter out=new BufferedWriter(new OutputStreamWriter(new FileOutputStream(result),StandardCharsets.UTF_8))){
     out.write("#EXTM3U\n");String meta,link;while(!cancelled&&(meta=q.readLine())!=null&&(link=q.readLine())!=null){
      int outcome=seen.add(link)?probe(link):3;if(cancelled)break;
      if(outcome==0){out.write(meta+"\n"+link+"\n");ok++;}else{fail++;if(outcome==3)duplicates++;else if(outcome==2)stalls++;else unopened++;}total++;report("Taranıyor");
     }
    }
   }catch(Exception e){if(e instanceof SocketTimeoutException)ending="Bağlantı zaman aşımı";else if(e instanceof UnknownHostException)ending="Sunucu bulunamadı";else if(e instanceof javax.net.ssl.SSLException)ending="HTTPS güvenli bağlantı hatası";else if(e.getMessage()!=null&&e.getMessage().matches("HTTP [0-9]{3}"))ending="Sunucu hatası: "+e.getMessage();else ending="Liste okunamadı veya yazılamadı";}
   finally{queue.delete();}
   if(ending.equals("Tamamlandı")&&total==0)ending="Listede taranabilir kanal bulunamadı";if(cancelled)ending="Durduruldu (kısmi sonuç)";report(ending);main.post(()->{busy=false;controls(false);});
  }).start();
 }
 void report(String label){String s=label+"\nToplam kanal: "+channelCount+"\nTaranan: "+total+"\nBaşarılı: "+ok+"\nBaşarısız: "+fail+"\nAçılmayan: "+unopened+"\nTekrar eden: "+duplicates+"\nTakılan: "+stalls+"\nKalan: "+Math.max(0,channelCount-total);main.post(()->status.setText(s));}
 // 0: başarılı, 1: açılmadı, 2: takıldı, 3: tekrar
 int probe(String link)throws InterruptedException{
  CountDownLatch latch=new CountDownLatch(1);pending=latch;java.util.concurrent.atomic.AtomicInteger outcome=new java.util.concurrent.atomic.AtomicInteger(1);
  main.post(()->{if(cancelled){latch.countDown();return;}try{
   player=new ExoPlayer.Builder(this).build();player.setVolume(0);
   final ExoPlayer current=player;
   Runnable check=new Runnable(){long started=0,lastAdvance=0,lastPosition=-1;public void run(){
    if(cancelled||latch.getCount()==0||player!=current){latch.countDown();return;}
    long now=SystemClock.elapsedRealtime();long pos=current.getCurrentPosition();
    if(started==0&&current.isPlaying()){started=now;lastAdvance=now;lastPosition=pos;outcome.set(2);}
    if(started!=0){if(current.isPlaying()&&pos>lastPosition){lastAdvance=now;lastPosition=pos;}if(now-lastAdvance>=3000){latch.countDown();return;}if(now-started>=10000&&current.isPlaying()&&now-lastAdvance<1000){outcome.set(0);latch.countDown();return;}}
    main.postDelayed(this,500);
   }};
   current.addListener(new Player.Listener(){@Override public void onPlayerError(PlaybackException e){latch.countDown();}@Override public void onPlaybackStateChanged(int state){if(state==Player.STATE_ENDED)latch.countDown();}});
   current.setMediaItem(MediaItem.fromUri(link));current.prepare();current.play();main.post(check);
  }catch(Exception e){latch.countDown();}});
  latch.await(25,TimeUnit.SECONDS);int answer=outcome.get();latch.countDown();CountDownLatch released=new CountDownLatch(1);main.post(()->{try{if(player!=null){player.release();player=null;}}finally{released.countDown();}});released.await();pending=null;return answer;
 }
 @Override protected void onDestroy(){cancelled=true;if(pending!=null)pending.countDown();super.onDestroy();}
}
