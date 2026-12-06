package com.dilekci.scanner;
import android.app.*; import android.os.*; import android.content.*; import android.net.Uri; import android.widget.*; import android.view.*; import android.text.InputType;
import androidx.media3.common.*; import androidx.media3.exoplayer.ExoPlayer;
import java.util.HashSet; import java.util.ArrayList; import java.util.Collections; import java.util.List; import android.provider.MediaStore; import java.io.*; import java.net.*; import java.nio.charset.StandardCharsets; import java.util.concurrent.*;

public class MainActivity extends Activity {
 EditText url,user,pass; TextView status; Button start,local,xt,save,stop,addUrl,addXt,addFiles,merge,clear; TextView sourcesLabel; final ArrayList<Source> sources=new ArrayList<>(); static class Source { final String address; final Uri file; final int kind; Source(String a,Uri f){this(a,f,f!=null?0:1);} Source(String a,Uri f,int k){address=a;file=f;kind=k;} }
 ImageView preview; android.graphics.Bitmap displayedFrame;
 Handler main=new Handler(Looper.getMainLooper()); File result; boolean saving; String shown="";
 final Runnable refresh=new Runnable(){public void run(){boolean running=ScanService.busy||ScanService.queued!=null; String latest=ScanService.latest; if(!latest.equals(shown)){status.setText(latest);shown=latest;} if(displayedFrame!=ScanService.previewFrame){displayedFrame=ScanService.previewFrame;preview.setImageBitmap(displayedFrame);} controls(running);main.postDelayed(this,500);}};

 @Override public void onCreate(Bundle b){super.onCreate(b); ScrollView scroll=new ScrollView(this); LinearLayout l=new LinearLayout(this); l.setOrientation(1); l.setPadding(24,24,24,24); scroll.addView(l); LinearLayout root=new LinearLayout(this);root.setOrientation(1);setContentView(root); preview=new ImageView(this);preview.setBackgroundColor(android.graphics.Color.BLACK);preview.setScaleType(ImageView.ScaleType.FIT_CENTER);root.addView(preview,new LinearLayout.LayoutParams(160,90)); TextView title=new TextView(this); title.setText("DİLEKÇİ IPTV SCANNER PRO V10"); title.setTextSize(24); l.addView(title); root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1)); url=field(l,"HTTP / HTTPS M3U adresi veya Xtream sunucusu"); user=field(l,"Xtream kullanıcı adı"); pass=field(l,"Xtream parola"); pass.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD); start=button(l,"URL tara",()->begin(url.getText().toString().trim(),null)); xt=button(l,"Xtream Codes tara",()->startXtream()); local=button(l,"Dosyadan M3U / M3U8 / RAR seç",()->{Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.setType("*/*");i.addCategory(Intent.CATEGORY_OPENABLE);startActivityForResult(i,1);}); addUrl=button(l,"URL listeye ekle",()->{String a=url.getText().toString().trim();if(a.startsWith("http://")||a.startsWith("https://"))addSource(new Source(a,null));else status.setText("Geçerli URL girin");}); addXt=button(l,"Xtream listeye ekle",()->startXtream(true)); addFiles=button(l,"M3U / RAR dosyaları ekle",()->{Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.setType("*/*");i.addCategory(Intent.CATEGORY_OPENABLE);i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true);startActivityForResult(i,3);}); sourcesLabel=new TextView(this);updateSourcesLabel();l.addView(sourcesLabel); merge=button(l,"Listeleri birleştir ve tara",()->{if(sources.isEmpty())status.setText("Önce liste ekleyin");else beginSources(new ArrayList<>(sources));}); clear=button(l,"Eklenen listeleri temizle",()->{sources.clear();updateSourcesLabel();}); stop=button(l,"Taramayı durdur",()->{Intent i=new Intent(this,ScanService.class);i.setAction("STOP");startService(i);}); save=button(l,"Başarılı kanalları M3U kaydet",()->{Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT);i.setType("audio/x-mpegurl");i.putExtra(Intent.EXTRA_TITLE,"basarili_kanallar.m3u");startActivityForResult(i,2);}); save.setEnabled(false);stop.setEnabled(false);status=new TextView(this);status.setTextSize(20);status.setText("Yalnızca erişim izniniz olan yayınları tarayın.");l.addView(status); result=new File(getCacheDir(),"successful.m3u"); }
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
 void controls(boolean running){running=running||saving;start.setEnabled(!running);xt.setEnabled(!running);local.setEnabled(!running);stop.setEnabled(running);addUrl.setEnabled(!running);addXt.setEnabled(!running);addFiles.setEnabled(!running);merge.setEnabled(!running);clear.setEnabled(!running);save.setEnabled(!running&&!saving&&ScanService.ok>0&&result.exists());}
 @Override protected void onActivityResult(int r,int c,Intent d){super.onActivityResult(r,c,d);if(c!=RESULT_OK||d==null)return;if(r==1&&d.getData()!=null){retain(d.getData(),d.getFlags());begin(null,d.getData());}if(r==3){if(d.getClipData()!=null){for(int j=0;j<d.getClipData().getItemCount();j++){Uri f=d.getClipData().getItemAt(j).getUri();retain(f,d.getFlags());addSource(new Source(null,f));}}else if(d.getData()!=null){retain(d.getData(),d.getFlags());addSource(new Source(null,d.getData()));}}if(r==2){Uri dest=d.getData();if(dest==null||ScanService.busy||ScanService.queued!=null)return;saving=true;controls(true);new Thread(()->{try(InputStream in=new FileInputStream(result);OutputStream out=getContentResolver().openOutputStream(dest)){byte[] buf=new byte[8192];int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);main.post(()->Toast.makeText(this,"Kaydedildi",Toast.LENGTH_LONG).show());}catch(Exception e){main.post(()->status.setText("Kaydetme başarısız"));}finally{main.post(()->{saving=false;controls(ScanService.busy||ScanService.queued!=null);});}}).start();}}

 void retain(Uri uri,int flags){try{getContentResolver().takePersistableUriPermission(uri,flags & Intent.FLAG_GRANT_READ_URI_PERMISSION);}catch(SecurityException ignored){}}
 void begin(String address,Uri file){beginSources(Collections.singletonList(new Source(address,file)));}
 void beginSources(List<Source> inputs){
  if(saving||ScanService.busy||ScanService.queued!=null)return;
  ArrayList<ScanService.Source> list=new ArrayList<>();
  for(Source s:inputs){if(s.file==null&&(s.address==null||!(s.address.startsWith("http://")||s.address.startsWith("https://")))){status.setText("Geçerli URL girin");return;}list.add(new ScanService.Source(s.address,s.file,s.kind));}
  if(list.isEmpty())return;
  ScanService.queued=list; ScanService.latest="Tarama başlatılıyor...";controls(true);
  try{Intent i=new Intent(this,ScanService.class);if(Build.VERSION.SDK_INT>=26)startForegroundService(i);else startService(i);}catch(RuntimeException e){ScanService.queued=null;ScanService.latest="Servis başlatılamadı";controls(false);}
 }
 @Override protected void onStart(){super.onStart();main.removeCallbacks(refresh);main.post(refresh);}
 @Override protected void onStop(){main.removeCallbacks(refresh);super.onStop();}
 @Override protected void onDestroy(){main.removeCallbacks(refresh);super.onDestroy();}
}
