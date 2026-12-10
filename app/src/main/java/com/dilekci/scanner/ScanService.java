package com.dilekci.scanner;
import android.app.*; import android.os.*; import android.content.*; import android.net.Uri; import android.widget.*; import android.view.*; import android.text.InputType;
import androidx.media3.common.*; import androidx.media3.exoplayer.ExoPlayer;
import java.util.HashSet; import java.util.ArrayList; import java.util.Collections; import java.util.List; import android.provider.MediaStore; import java.io.*; import java.net.*; import java.nio.charset.StandardCharsets; import java.util.concurrent.*;

public class ScanService extends Service {
    // V6 TEST: archive error handling and RAR text playlist support.
    private static final String CHANNEL = "scanner_progress";
    private PowerManager.WakeLock wakeLock;

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && "STOP".equals(intent.getAction())) {
            cancelled=true; if(pending!=null)pending.countDown(); if(!busy)stopSelf();
            return START_NOT_STICKY;
        }
        NotificationManager manager = getSystemService(NotificationManager.class);
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(new NotificationChannel(CHANNEL,
                "IPTV tarama", NotificationManager.IMPORTANCE_LOW));
        }
        Intent open = new Intent(this, MainActivity.class);
        PendingIntent pending = PendingIntent.getActivity(this, 0, open,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder builder = Build.VERSION.SDK_INT >= 26
            ? new Notification.Builder(this, CHANNEL) : new Notification.Builder(this);
        startForeground(101, builder.setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle("DİLEKÇİ IPTV SCANNER PRO V10")
            .setContentText("Tarama servisi etkin")
            .setContentIntent(pending).setOngoing(true).build());
        if (wakeLock == null) {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Dilekci:Scan");
            wakeLock.setReferenceCounted(false);
        }
        if (!wakeLock.isHeld()) wakeLock.acquire(6 * 60 * 60 * 1000L);
        if(!busy && queued!=null){List<Source> input=queued;queued=null;beginSources(input);} else if(!busy)stopSelf();
        return START_NOT_STICKY;
    }


 static class Source { final String address; final Uri file; final int kind; Source(String a,Uri f,int k){address=a;file=f;kind=k;} }
 static volatile List<Source> queued; static volatile boolean busy; static volatile String latest="Hazır"; static volatile int ok;
 volatile boolean cancelled; long lastReport; File result; int total,fail,channelCount,duplicates,stalls,unopened,black;
 Handler main=new Handler(Looper.getMainLooper()); ExoPlayer player; volatile CountDownLatch pending; Player.Listener activeListener;
 android.media.ImageReader reader; boolean frameBright; long frameTime;
 static volatile android.graphics.Bitmap previewFrame;
 static int clamp(int x){return Math.max(0,Math.min(255,x));}
 long previewTime;
 private final int[] previewColors = new int[160*90];
 void notifyProgress(String message){NotificationManager nm=getSystemService(NotificationManager.class); Notification.Builder b=Build.VERSION.SDK_INT>=26?new Notification.Builder(this,CHANNEL):new Notification.Builder(this); nm.notify(101,b.setSmallIcon(android.R.drawable.stat_notify_sync).setContentTitle("IPTV Scanner V10").setContentText(message.split("\n")[0]+" "+total+" / "+channelCount).setOngoing(true).build());}
 InputStream open(String address,Uri file)throws Exception{if(file!=null)return getContentResolver().openInputStream(file);URL u=new URL(address);if(!u.getProtocol().equals("http")&&!u.getProtocol().equals("https"))throw new IOException();HttpURLConnection c=(HttpURLConnection)u.openConnection();c.setConnectTimeout(15000);c.setReadTimeout(15000);int code=c.getResponseCode();if(code<200||code>=300){c.disconnect();throw new IOException("HTTP "+code);}return new FilterInputStream(c.getInputStream()){@Override public void close()throws IOException{try{super.close();}finally{c.disconnect();}}};}

 void readPlaylist(InputStream stream,URL baseUrl,BufferedWriter q)throws IOException{
  BufferedReader in=new BufferedReader(new InputStreamReader(stream,StandardCharsets.UTF_8),65536);
     String line,meta=null;long chars=0;while(!cancelled&&(line=in.readLine())!=null){chars+=line.length()+1;if(chars>20000000)throw new IOException("Liste boyut sınırı");line=line.trim();if(line.startsWith("\uFEFF"))line=line.substring(1);if(line.startsWith("#EXTINF:")){meta=line;continue;}if(line.isEmpty()||line.startsWith("#"))continue;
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
     if(name==null||me.zhanghai.android.libarchive.ArchiveEntry.filetype(h)!=0100000||!(name.toLowerCase(java.util.Locale.ROOT).endsWith(".m3u")||name.toLowerCase(java.util.Locale.ROOT).endsWith(".m3u8")||name.toLowerCase(java.util.Locale.ROOT).endsWith(".txt"))){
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
  if(busy)return;busy=true;cancelled=false;total=ok=fail=channelCount=duplicates=stalls=unopened=black=0;lastReport=0;report("Kanal sayısı hesaplanıyor...");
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
   }else if(n>=2&&sig[0]==31&&(sig[1]&255)==139){try(InputStream gz=new java.util.zip.GZIPInputStream(in)){readPlaylist(gz,null,q);}}
   else if(n>=4&&sig[0]==80&&sig[1]==75&&sig[2]==3&&sig[3]==4){try(java.util.zip.ZipInputStream zip=new java.util.zip.ZipInputStream(in)){java.util.zip.ZipEntry entry;while(!cancelled&&(entry=zip.getNextEntry())!=null){String name=entry.getName().toLowerCase(java.util.Locale.ROOT);if(!entry.isDirectory()&&(name.endsWith(".m3u")||name.endsWith(".m3u8")||name.endsWith(".txt")))readPlaylist(zip,null,q);zip.closeEntry();}}}
   else readPlaylist(in,source.address==null?null:new URL(source.address),q);
  }catch(Exception sourceError){android.util.Log.w("DilekciScan","Kaynak okuma hatası",sourceError);report("Kaynak okunamadı ("+sourceError.getClass().getSimpleName()+"); diğer kaynaklara geçiliyor");}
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
   if(ending.equals("Tamamlandı")&&total==0)ending="Listede taranabilir kanal bulunamadı";if(cancelled)ending="Durduruldu (kısmi sonuç)";if(ok>0){try{ending+="\nİndirilenler: "+autoSave();}catch(Exception e){ending+="\nOtomatik kayıt başarısız; elle kaydetmeyi deneyin. Hata: "+e.getClass().getSimpleName()+"";}}report(ending);main.post(()->{if(player!=null){player.release();player=null;}if(reader!=null){reader.close();reader=null;}previewFrame=null;busy=false;stopSelf();});
  }).start();
 }
 String autoSave()throws IOException{
  if(Build.VERSION.SDK_INT<29)throw new IOException("Android 10 gerekli");
  String name="Dilekci_Basarili_Kanallar_V10_"+System.currentTimeMillis()+".m3u";
  ContentValues values=new ContentValues();values.put(MediaStore.MediaColumns.DISPLAY_NAME,name);values.put(MediaStore.MediaColumns.MIME_TYPE,"application/octet-stream");values.put(MediaStore.MediaColumns.RELATIVE_PATH,Environment.DIRECTORY_DOWNLOADS+"/");values.put(MediaStore.MediaColumns.IS_PENDING,1);
  ContentResolver resolver=getContentResolver();Uri dest=resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,values);if(dest==null)throw new IOException();
  try{try(InputStream in=new FileInputStream(result);OutputStream out=resolver.openOutputStream(dest)){if(out==null)throw new IOException();byte[] buf=new byte[65536];int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);}values.clear();values.put(MediaStore.MediaColumns.IS_PENDING,0);if(resolver.update(dest,values,null,null)==0)throw new IOException();return name;}catch(Exception e){resolver.delete(dest,null,null);throw new IOException(e);}
 }
 void report(String label){String s=label+"\nToplam kanal: "+channelCount+"\nTaranan: "+total+"\nBaşarılı: "+ok+"\nBaşarısız: "+fail+"\nAçılmayan: "+unopened+"\nTekrar eden: "+duplicates+"\nSiyah ekran / görüntü yok: "+black+"\nTakılan: "+stalls+"\nKalan: "+Math.max(0,channelCount-total);latest=s; main.post(()->{if(busy)notifyProgress(s);});}
 // 0: başarılı, 1: açılmadı, 2: takıldı, 3: tekrar
 int probe(String link)throws InterruptedException{
  int first=probeOnce(link,false);
  if(cancelled||first==0)return first;
  return probeOnce(link,true);
 }
 int probeOnce(String link,boolean extended)throws InterruptedException{
  CountDownLatch latch=new CountDownLatch(1);pending=latch;java.util.concurrent.atomic.AtomicInteger outcome=new java.util.concurrent.atomic.AtomicInteger(1);
  main.post(()->{if(cancelled){latch.countDown();return;}try{
   if(player==null)player=new ExoPlayer.Builder(this).build();player.setVolume(0);
   final ExoPlayer current=player;
   if(reader!=null){reader.close();reader=null;}
   reader=android.media.ImageReader.newInstance(320,180,android.graphics.ImageFormat.YUV_420_888,3);
   final int[] previous=new int[576];
   final long[] evidence={0,0,0}; // last sample, last movement, sample count
   reader.setOnImageAvailableListener(r->{
    try(android.media.Image im=r.acquireLatestImage()){
     if(im==null||r!=reader||latch.getCount()==0)return;
     android.media.Image.Plane[] planes=im.getPlanes();
     java.nio.ByteBuffer y=planes[0].getBuffer(),u=planes[1].getBuffer(),v=planes[2].getBuffer();
     final int yr=planes[0].getRowStride(), yp=planes[0].getPixelStride();
     final int ur=planes[1].getRowStride(), up=planes[1].getPixelStride();
     final int vr=planes[2].getRowStride(), vp=planes[2].getPixelStride();
     int lit=0;
     for(int yy=0;yy<180;yy+=10)for(int xx=0;xx<320;xx+=10){int i=yy*yr+xx*yp;if(i<y.limit()&&(y.get(i)&255)>32)lit++;}
     frameBright=lit>=12;frameTime=SystemClock.elapsedRealtime();
     if(frameTime-evidence[0]>=500){
      int changed=0,index=0;
      for(int yy=0;yy<180;yy+=10)for(int xx=0;xx<320;xx+=10){
       int i=yy*yr+xx*yp;int value=i<y.limit()?(y.get(i)&255):0;
       if(evidence[2]>0&&Math.abs(value-previous[index])>=6)changed++;
       previous[index++]=value;
      }
      if(frameBright&&changed>=6)evidence[1]=frameTime;
      evidence[0]=frameTime;evidence[2]++;
     }
     if(frameTime-previewTime>=500){previewTime=frameTime;int[] colors=previewColors;
      for(int yy=0;yy<90;yy++)for(int xx=0;xx<160;xx++){
       int yi=yy*2*yr+xx*2*yp;
       int ui=yy*ur+xx*up;
       int vi=yy*vr+xx*vp;
       if(yi>=y.limit()||ui>=u.limit()||vi>=v.limit()){colors[yy*160+xx]=0;continue;}
       int c=Math.max(0,(y.get(yi)&255)-16),d=(u.get(ui)&255)-128,e=(v.get(vi)&255)-128;
       colors[yy*160+xx]=android.graphics.Color.rgb(clamp((298*c+409*e+128)>>8),clamp((298*c-100*d-208*e+128)>>8),clamp((298*c+516*d+128)>>8));
      }previewFrame=android.graphics.Bitmap.createBitmap(colors,160,90,android.graphics.Bitmap.Config.ARGB_8888);
     }
    }catch(RuntimeException ex){android.util.Log.w("DilekciScan","Preview frame error",ex);}
   },main);
   frameTime=0;frameBright=false;previewFrame=null;previewTime=0;current.setVideoSurface(reader.getSurface());final boolean[] rendered={false};
   Runnable check=new Runnable(){
    long started=0,lastAdvance=0,lastPosition=-1,lastSample=0,initialPosition=0;
    int samples=0,bright=0,playing=0,motion=0;
    long lastMotion=0;
    public void run(){
     if(cancelled||latch.getCount()==0||player!=current){latch.countDown();return;}
     long now=SystemClock.elapsedRealtime(),pos=current.getCurrentPosition();
     boolean fresh=frameTime>0&&now-frameTime<2000;
     if(started==0&&fresh&&current.isPlaying()){started=now;lastAdvance=now;lastPosition=pos;initialPosition=pos;outcome.set(2);}
     if(started!=0){
      if(current.isPlaying()&&pos>lastPosition)lastAdvance=now;
      lastPosition=pos;
      if(now-lastAdvance>=(extended?12000:5000)){outcome.set(2);latch.countDown();return;}
      if(now-lastSample>=1000){
       lastSample=now;samples++;
       if(fresh&&frameBright)bright++;
       if(current.isPlaying()&&now-lastAdvance<2000)playing++;
       if(evidence[1]>lastMotion){motion++;lastMotion=evidence[1];}
      }
      if(now-started>=(extended?25000:15000)&&samples>=(extended?25:15)){
       if(bright*100>=samples*70&&playing*100>=samples*80&&motion>=2&&fresh&&current.isPlaying()&&now-lastAdvance<2000&&pos-initialPosition>=10000){outcome.set(0);latch.countDown();return;}
       outcome.set(bright*100<samples*70?4:2);
      }
     }else if(current.isPlaying()){outcome.set(4);}
     main.postDelayed(this,250);
    }
   };
   Player.Listener listener=new Player.Listener(){@Override public void onRenderedFirstFrame(){rendered[0]=true;}@Override public void onPlayerError(PlaybackException e){android.util.Log.w("DilekciScan","Playback error: "+e.errorCode);latch.countDown();}@Override public void onPlaybackStateChanged(int state){if(state==Player.STATE_ENDED)latch.countDown();}};current.addListener(listener);activeListener=listener;
   current.setMediaItem(MediaItem.fromUri(link));current.prepare();current.play();main.post(check);
  }catch(Exception e){android.util.Log.w("DilekciScan","Probe error",e);latch.countDown();}});
  latch.await(extended?80:40,TimeUnit.SECONDS);int answer=outcome.get();latch.countDown();CountDownLatch released=new CountDownLatch(1);main.post(()->{try{if(player!=null){if(activeListener!=null)player.removeListener(activeListener);activeListener=null;player.stop();player.clearMediaItems();player.clearVideoSurface();}if(reader!=null){reader.close();reader=null;}}finally{released.countDown();}});if(!released.await(10,TimeUnit.SECONDS))throw new IllegalStateException("Player cleanup timeout");pending=null;return answer;
 }
    @Override public void onDestroy() {
        cancelled=true; if(pending!=null)pending.countDown();
        if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        stopForeground(true);
        super.onDestroy();
    }
}
