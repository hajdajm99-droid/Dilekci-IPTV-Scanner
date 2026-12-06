package com.dilekci.scanner;
import android.app.*; import android.os.*; import android.content.*; import android.net.Uri; import android.widget.*; import android.view.*; import android.text.InputType;
import androidx.media3.common.*; import androidx.media3.exoplayer.ExoPlayer;
import java.util.HashSet; import java.util.ArrayList; import java.util.Collections; import java.util.List; import android.provider.MediaStore; import java.io.*; import java.net.*; import java.nio.charset.StandardCharsets; import java.util.concurrent.*;

public class MainActivity extends Activity {
 EditText url,user,pass; TextView status; Button start,local,xt,save,stop,addUrl,addXt,addFiles,merge,clear; TextView sourcesLabel; final ArrayList<Source> sources=new ArrayList<>(); long lastReport; static class Source { final String address; final Uri file; final int kind; Source(String a,Uri f){this(a,f,f!=null?0:1);} Source(String a,Uri f,int k){address=a;file=f;kind=k;} } volatile boolean cancelled; volatile boolean busy; File result; int total,ok,fail,channelCount,duplicates,stalls,unopened,black; TextureView preview; final int[] pixels=new int[576]; final android.graphics.Bitmap sample=android.graphics.Bitmap.createBitmap(32,18,android.graphics.Bitmap.Config.ARGB_8888); Handler main=new Handler(Looper.getMainLooper()); ExoPlayer player; volatile CountDownLatch pending; volatile boolean playable; Player.Listener activeListener;
 @Override public void onCreate(Bundle b){super.onCreate(b); ScrollView scroll=new ScrollView(this); LinearLayout l=new LinearLayout(this); l.setOrientation(1); l.setPadding(24,24,24,24); scroll.addView(l); LinearLayout root=new LinearLayout(this);root.setOrientation(1);setContentView(root); TextView title=new TextView(this); title.setText("DİLEKÇİ IPTV SCANNER PRO V9"); title.setTextSize(24); l.addView(title); preview=new TextureView(this); root.addView(preview,new LinearLayout.LayoutParams(160,90));root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1)); url=field(l,"HTTP / HTTPS M3U adresi veya Xtream sunucusu"); user=field(l,"Xtream kullanıcı adı"); pass=field(l,"Xtream parola"); pass.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD); start=button(l,"URL tara",()->begin(url.getText().toString().trim(),null)); xt=button(l,"Xtream Codes tara",()->startXtream()); local=button(l,"Dosyadan M3U / M3U8 / RAR seç",()->{Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.setType("*/*");i.addCategory(Intent.CATEGORY_OPENABLE);startActivityForResult(i,1);}); addUrl=button(l,"URL listeye ekle",()->{String a=url.getText().toString().trim();if(a.startsWith("http://")||a.startsWith("https://"))addSource(new Source(a,null));else status.setText("Geçerli URL girin");}); addXt=button(l,"Xtream listeye ekle",()->startXtream(true)); addFiles=button(l,"M3U / RAR dosyaları ekle",()->{Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.setType("*/*");i.addCategory(Intent.CATEGORY_OPENABLE);i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true);startActivityForResult(i,3);}); sourcesLabel=new TextView(this);updateSourcesLabel();l.addView(sourcesLabel); merge=button(l,"Listeleri birleştir ve tara",()->{if(sources.isEmpty())status.setText("Önce liste ekleyin");else beginSources(new ArrayList<>(sources));}); clear=button(l,"Eklenen listeleri temizle",()->{sources.clear();updateSourcesLabel();}); stop=button(l,"Taramayı durdur",()->{cancelled=true; if(pending!=null)pending.countDown();}); save=button(l,"Başarılı kanalları M3U kaydet",()->{Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT);i.setType("audio/x-mpegurl");i.putExtra(Intent.EXTRA_TITLE,"basarili_kanallar.m3u");startActivityForResult(i,2);}); save.setEnabled(false);stop.setEnabled(false);status=new TextView(this);status.setTextSize(20);status.setText("Yalnızca erişim izniniz olan yayınları tarayın.");l.addView(status); }
 void updateSourcesLabel(){int files=0,urls=0,xtream=0;for(Source s:sources){if(s.kind==0)files++;else if(s.kind==1)urls++;else xtream++;}sourcesLabel.setText("M3U dosyası: "+files+"\nM3U URL: "+urls+"\nXtream Codes: "+xtream+"\nToplam eklenen liste: "+sources.size());}
 void addSource(Source source){sources.add(source);updateSourcesLabel();}
 void startXtream(){startXtream(false);}
 void startXtream(boolean add){
  String base=url.getText().toString().trim(), username=user.getText().toString().trim(), password=pass.getText().toString();
  if(base.isEmpty()||username.isEmpty()||password.isEmpty()){status.setText("Sunucu, kullanıcı adı ve parola gerekli.");return;}
  try{
   URL server=new URL(base);
   if((!server.getProtocol().equals("http")&&!server.getProtocol().equals("https"))||server.getHost().isEmpty()||server.getUserInfo()!=null)throw new IOException();
   String path=server.getPath().replaceAll("/+$", "").replaceFirst("/(get|player_api)\\.php$", "");
   String endpoint=server.getProtocol()+"://"+server.getAuthority()+path+"/get.php";
   String address=endpoint+"?username="+URLEncoder.encode(username,"UTF-8")+"&password="+URLEncoder.encode(password,"UTF-8")+"&type=m3u_plus&output=ts"; if(add)addSource(new Source(address,null,2));else beginSources(Collections.singletonList(new Source(address,null,2)));
  }catch(Exception e){status.setText("Geçersiz sunucu adresi. http:// veya https:// ile başlayın.");}
 }
 EditText field(LinearLayout l,String hint){EditText e=new EditText(this);e.setSingleLine(true);e.setHint(hint);l.addView(e);return e;} Button button(LinearLayout l,String s,Runnable r){Button b=new Button(this);b.setText(s);b.setOnClickListener(v->r.run());l.addView(b);return b;}
 void controls(boolean running){start.setEnabled(!running);xt.setEnabled(!running);local.setEnabled(!running);stop.setEnabled(running);addUrl.setEnabled(!running);addXt.setEnabled(!running);addFiles.setEnabled(!running);merge.setEnabled(!running);clear.setEnabled(!running);save.setEnabled(!running&&ok>0);}
 @Override protected void onActivityResult(int r,int c,Intent d){super.onActivityResult(r,c,d);if(c!=RESULT_OK||d==null)return;if(r==1)begin(null,d.getData());if(r==3){if(d.getClipData()!=null){for(int j=0;j<d.getClipData().getItemCount();j++)addSource(new Source(null,d.getClipData().getItemAt(j).getUri()));}else if(d.getData()!=null)addSource(new Source(null,d.getData()));}if(r==2){Uri dest=d.getData();new Thread(()->{try(InputStream in=new FileInputStream(result);OutputStream out=getContentResolver().openOutputStream(dest)){byte[] buf=new byte[8192];int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);main.post(()->Toast.makeText(this,"Kaydedildi",Toast.LENGTH_LONG).show());}catch(Exception e){main.post(()->status.setText("Kaydetme başarısız"));}}).start();}}
 InputStream open(String address,Uri file)throws Exception{if(file!=null)return getContentResolver().openInputStream(file);URL u=new URL(address);if(!u.getProtocol().equals("http")&&!u.getProtocol().equals("https"))throw new IOException();HttpURLConnection c=(HttpURLConnection)u.openConnection();c.setConnectTimeout(15000);c.setReadTimeout(15000);int code=c.getResponseCode();if(code<200||code>=300){c.disconnect();throw new IOException("HTTP "+code);}return new FilterInputStream(c.getInputStream()){@Override public void close()throws IOException{try{super.close();}finally{c.disconnect();}}};}
 void begin(String address,Uri file){beginSources(Collections.singletonList(new Source(address,file)));}
 void readPlaylist(InputStream stream,URL baseUrl,BufferedWriter q)throws IOException{
  BufferedReader in=new BufferedReader(new InputStreamReader(stream,StandardCharsets.UTF_8),65536);
     String line,meta=null;while(!cancelled&&(line=in.readLine())!=null){line=line.trim();if(line.startsWith("\uFEFF"))line=line.substring(1);if(line.startsWith("#EXTINF:")){meta=line;continue;}if(line.isEmpty()||line.startsWith("#"))continue;
      String link=line;if(baseUrl!=null)try{link=new URL(baseUrl,line).toString();}catch(Exception ignored){}
      if(!link.startsWith("http://")&&!link.startsWith("https://")){meta=null;continue;}
      channelCount++;q.write((meta==null?"#EXTINF:-1,Kanal "+channelCount:meta)+"\n"+link+"\n");meta=null;
     }
 }
 void readRar(InputStream in,BufferedWriter q)throws Exception{
  File archive=File.createTempFile("rar_input_",".rar",getCacheDir());
  try{
   try(OutputStream out=new BufferedOutputStream(new FileOutputStream(archive),65536)){
    byte[] buf=new byte[65536]; int n; long size=0;
    while(!cancelled&&(n=in.read(buf))!=-1){size+=n;if(size>536870912L)throw new IOException("RAR boyut sınırı");out.write(buf,0,n);}
   }
   if(cancelled)return;
   long expanded=0;
   long rar=me.zhanghai.android.libarchive.Archive.readNew();
   try {
    me.zhanghai.android.libarchive.Archive.readSupportFormatRar(rar);
    me.zhanghai.android.libarchive.Archive.readSupportFormatRar5(rar);
    me.zhanghai.android.libarchive.Archive.readOpenFileName(rar,archive.getAbsolutePath().getBytes(StandardCharsets.UTF_8),65536);
    java.nio.ByteBuffer buffer=java.nio.ByteBuffer.allocateDirect(65536);
    byte[] bytes=new byte[65536];
    long h;
    while(!cancelled&&(h=me.zhanghai.android.libarchive.Archive.readNextHeader(rar))!=0){
     String name=me.zhanghai.android.libarchive.ArchiveEntry.pathnameUtf8(h);
     if(name==null||me.zhanghai.android.libarchive.ArchiveEntry.filetype(h)!=0100000||!(name.toLowerCase(java.util.Locale.ROOT).endsWith(".m3u")||name.toLowerCase(java.util.Locale.ROOT).endsWith(".m3u8"))){
      me.zhanghai.android.libarchive.Archive.readDataSkip(rar);continue;
     }
     File entry=File.createTempFile("rar_list_",".m3u",getCacheDir());
     try {
      try(OutputStream disk=new BufferedOutputStream(new FileOutputStream(entry),65536)){
       while(!cancelled){
        buffer.clear();
        me.zhanghai.android.libarchive.Archive.readData(rar,buffer);
        int count=buffer.position();if(count==0)break;
        expanded+=count;if(expanded>1073741824L)throw new IOException("RAR acilmis boyut siniri");
        buffer.flip();buffer.get(bytes,0,count);disk.write(bytes,0,count);
       }
      }
      if(!cancelled)try(InputStream list=new FileInputStream(entry)){readPlaylist(list,null,q);}
     }finally{entry.delete();}
    }
   }finally{me.zhanghai.android.libarchive.Archive.readFree(rar);}
  }finally{archive.delete();}
 }
 void beginSources(List<Source> inputs){
  if(busy)return;busy=true;cancelled=false;total=ok=fail=channelCount=duplicates=stalls=unopened=black=0;lastReport=0;controls(true);status.setText("Kanal sayısı hesaplanıyor...");
  new Thread(()->{String ending="Tamamlandı";File queue=new File(getCacheDir(),"scan_queue.tmp");
   try{
    result=new File(getCacheDir(),"successful.m3u");
    try(BufferedWriter q=new BufferedWriter(new OutputStreamWriter(new FileOutputStream(queue),StandardCharsets.UTF_8),65536)){
 for(Source source:inputs){if(cancelled)break;
  try(BufferedInputStream in=new BufferedInputStream(open(source.address,source.file),65536)){
   in.mark(8); byte[] sig=new byte[7]; int n=0,k; while(n<7&&(k=in.read(sig,n,7-n))>0)n+=k; in.reset();
   if(n==7&&sig[0]==82&&sig[1]==97&&sig[2]==114&&sig[3]==33&&sig[4]==26&&sig[5]==7){
    if(sig[6]!=0&&sig[6]!=1)throw new IOException("Bilinmeyen RAR formati");
    readRar(in,q);
   }else readPlaylist(in,source.address==null?null:new URL(source.address),q);
  }
 }
 }
 report("Kanal sayımı tamamlandı");HashSet<java.util.UUID> seen=new HashSet<>();
    try(BufferedReader q=new BufferedReader(new InputStreamReader(new FileInputStream(queue),StandardCharsets.UTF_8),65536);BufferedWriter out=new BufferedWriter(new OutputStreamWriter(new FileOutputStream(result),StandardCharsets.UTF_8),65536)){
     out.write("#EXTM3U\n");String meta,link;while(!cancelled&&(meta=q.readLine())!=null&&(link=q.readLine())!=null){
      int outcome=seen.add(java.util.UUID.nameUUIDFromBytes(link.getBytes(StandardCharsets.UTF_8)))?probe(link):3;if(cancelled)break;
      if(outcome==0){out.write(meta+"\n"+link+"\n");ok++;}else{fail++;if(outcome==3)duplicates++;else if(outcome==2)stalls++;else if(outcome==4)black++;else unopened++;}total++;long now=SystemClock.elapsedRealtime();if(now-lastReport>=500){lastReport=now;report("Taranıyor");}
     }
    }
    }catch(LinkageError e){ending="RAR kutuphanesi cihazda yuklenemedi";}catch(Exception e){if(e instanceof SocketTimeoutException)ending="Bağlantı zaman aşımı";else if(e instanceof UnknownHostException)ending="Sunucu bulunamadı";else if(e instanceof javax.net.ssl.SSLException)ending="HTTPS güvenli bağlantı hatası";else if(e.getMessage()!=null&&e.getMessage().matches("HTTP [0-9]{3}"))ending="Sunucu hatası: "+e.getMessage();else ending="Liste okunamadı veya yazılamadı ("+e.getClass().getSimpleName()+")";}
   finally{queue.delete();}
   if(ending.equals("Tamamlandı")&&total==0)ending="Listede taranabilir kanal bulunamadı";if(cancelled)ending="Durduruldu (kısmi sonuç)";if(ok>0){try{ending+="\nİndirilenler: "+autoSave();}catch(Exception e){ending+="\nOtomatik kayıt başarısız; elle kaydetmeyi deneyin. Hata: "+e.getClass().getSimpleName()+"";}}report(ending);main.post(()->{if(player!=null){player.release();player=null;}busy=false;controls(false);});
  }).start();
 }
 String autoSave()throws IOException{
  if(Build.VERSION.SDK_INT<29)throw new IOException("Android 10 gerekli");
  String name="Dilekci_Basarili_Kanallar_V9_"+System.currentTimeMillis()+".m3u";
  ContentValues values=new ContentValues();values.put(MediaStore.MediaColumns.DISPLAY_NAME,name);values.put(MediaStore.MediaColumns.MIME_TYPE,"application/octet-stream");values.put(MediaStore.MediaColumns.RELATIVE_PATH,Environment.DIRECTORY_DOWNLOADS+"/");values.put(MediaStore.MediaColumns.IS_PENDING,1);
  ContentResolver resolver=getContentResolver();Uri dest=resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,values);if(dest==null)throw new IOException();
  try{try(InputStream in=new FileInputStream(result);OutputStream out=resolver.openOutputStream(dest)){if(out==null)throw new IOException();byte[] buf=new byte[65536];int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);}values.clear();values.put(MediaStore.MediaColumns.IS_PENDING,0);if(resolver.update(dest,values,null,null)==0)throw new IOException();return name;}catch(Exception e){resolver.delete(dest,null,null);throw new IOException(e);}
 }
 void report(String label){String s=label+"\nToplam kanal: "+channelCount+"\nTaranan: "+total+"\nBaşarılı: "+ok+"\nBaşarısız: "+fail+"\nAçılmayan: "+unopened+"\nTekrar eden: "+duplicates+"\nSiyah ekran / görüntü yok: "+black+"\nTakılan: "+stalls+"\nKalan: "+Math.max(0,channelCount-total);main.post(()->status.setText(s));}
 // 0: başarılı, 1: açılmadı, 2: takıldı, 3: tekrar
 int probe(String link)throws InterruptedException{
  CountDownLatch latch=new CountDownLatch(1);pending=latch;java.util.concurrent.atomic.AtomicInteger outcome=new java.util.concurrent.atomic.AtomicInteger(1);
  main.post(()->{if(cancelled){latch.countDown();return;}try{
   if(player==null)player=new ExoPlayer.Builder(this).build();player.setVolume(0);
   final ExoPlayer current=player; if(!preview.isAvailable()){outcome.set(4);latch.countDown();return;} current.setVideoTextureView(preview); final boolean[] rendered={false};
   Runnable check=new Runnable(){long started=0,lastAdvance=0,lastPosition=-1,lastSample=0; int bright=0;public void run(){
    if(cancelled||latch.getCount()==0||player!=current){latch.countDown();return;}
    long now=SystemClock.elapsedRealtime();long pos=current.getCurrentPosition();
    if(started==0&&current.isPlaying()){started=now;lastAdvance=now;lastPosition=pos;outcome.set(2);}
    if(started!=0){if(rendered[0]&&now-lastSample>=1000){lastSample=now;try{if(preview.getBitmap(sample)!=null){int lit=0;sample.getPixels(pixels,0,32,0,0,32,18);for(int c:pixels){if(Math.max(android.graphics.Color.red(c),Math.max(android.graphics.Color.green(c),android.graphics.Color.blue(c)))>24)lit++;}if(lit>=12)bright++;}}catch(RuntimeException ignored){}}if(current.isPlaying()&&pos>lastPosition){lastAdvance=now;lastPosition=pos;}if(now-lastAdvance>=3000){latch.countDown();return;}if(now-started>=10000&&current.isPlaying()&&now-lastAdvance<1000){outcome.set(bright>=2?0:4);latch.countDown();return;}}
    main.postDelayed(this,250);
   }};
   Player.Listener listener=new Player.Listener(){@Override public void onRenderedFirstFrame(){rendered[0]=true;}@Override public void onPlayerError(PlaybackException e){latch.countDown();}@Override public void onPlaybackStateChanged(int state){if(state==Player.STATE_ENDED)latch.countDown();}};current.addListener(listener);activeListener=listener;
   current.setMediaItem(MediaItem.fromUri(link));current.prepare();current.play();main.post(check);
  }catch(Exception e){latch.countDown();}});
  latch.await(25,TimeUnit.SECONDS);int answer=outcome.get();latch.countDown();CountDownLatch released=new CountDownLatch(1);main.post(()->{try{if(player!=null){if(activeListener!=null)player.removeListener(activeListener);activeListener=null;player.stop();player.clearMediaItems();player.clearVideoTextureView(preview);}}finally{released.countDown();}});if(!released.await(10,TimeUnit.SECONDS))throw new IllegalStateException("Player cleanup timeout");pending=null;return answer;
 }
 @Override protected void onDestroy(){cancelled=true;if(pending!=null)pending.countDown();super.onDestroy();}
}
