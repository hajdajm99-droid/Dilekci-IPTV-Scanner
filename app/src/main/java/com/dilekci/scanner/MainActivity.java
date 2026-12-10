package com.dilekci.scanner;
import android.app.*; import android.os.*; import android.content.*; import android.net.Uri; import android.widget.*; import android.view.*; import android.text.InputType;
import androidx.media3.common.*; import androidx.media3.exoplayer.ExoPlayer;
import java.util.HashSet; import java.util.ArrayList; import java.util.Collections; import java.util.List; import android.provider.MediaStore; import java.io.*; import java.net.*; import java.nio.charset.StandardCharsets; import java.util.concurrent.*;

public class MainActivity extends Activity {
 EditText url,user,pass; TextView status; Button discovery,autoSearch,start,local,xt,save,stop,addUrl,addXt,addFiles,merge,clear; TextView sourcesLabel; final ArrayList<Source> sources=new ArrayList<>(); static class Source { final String address; final Uri file; final int kind; Source(String a,Uri f){this(a,f,f!=null?0:1);} Source(String a,Uri f,int k){address=a;file=f;kind=k;} }
 ImageView preview; android.graphics.Bitmap displayedFrame; ProgressBar progress; TextView percent;
 Handler main=new Handler(Looper.getMainLooper()); File result; boolean saving, discovering; String shown="";
 final Runnable refresh=new Runnable(){public void run(){boolean running=ScanService.busy||ScanService.queued!=null; String latest=ScanService.latest; if(!latest.equals(shown)){status.setText(latest);updateProgress(latest);shown=latest;} if(displayedFrame!=ScanService.previewFrame){displayedFrame=ScanService.previewFrame;preview.setImageBitmap(displayedFrame);} controls(running);main.postDelayed(this,500);}};

 @Override public void onCreate(Bundle b){super.onCreate(b); ScrollView scroll=new ScrollView(this); LinearLayout l=new LinearLayout(this); l.setOrientation(1); l.setPadding(24,24,24,24); scroll.addView(l); LinearLayout root=new LinearLayout(this);root.setOrientation(1);setContentView(root); preview=new ImageView(this);preview.setBackgroundColor(android.graphics.Color.BLACK);preview.setScaleType(ImageView.ScaleType.FIT_CENTER); TextView title=new TextView(this); title.setText("DİLEKÇİ IPTV SCANNER PRO V10"); title.setTextSize(24); l.addView(title); root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1)); url=field(l,"HTTP / HTTPS M3U adresi veya Xtream sunucusu"); user=field(l,"Xtream kullanıcı adı"); pass=field(l,"Xtream parola"); pass.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD); start=button(l,"URL tara",()->begin(url.getText().toString().trim(),null)); autoSearch=button(l,"OTOMATİK M3U BUL VE TARA",()->automaticSources()); discovery=button(l,"BANA M3U BUL",()->discoveryDialog()); xt=button(l,"Xtream Codes tara",()->startXtream()); local=button(l,"Dosyadan M3U / M3U8 / RAR seç",()->{Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.setType("*/*");i.addCategory(Intent.CATEGORY_OPENABLE);startActivityForResult(i,1);}); addUrl=button(l,"URL listeye ekle",()->{String a=url.getText().toString().trim();if(a.startsWith("http://")||a.startsWith("https://"))addSource(new Source(a,null));else status.setText("Geçerli URL girin");}); addXt=button(l,"Xtream listeye ekle",()->startXtream(true)); addFiles=button(l,"M3U / RAR dosyaları ekle",()->{Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.setType("*/*");i.addCategory(Intent.CATEGORY_OPENABLE);i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true);startActivityForResult(i,3);}); sourcesLabel=new TextView(this);updateSourcesLabel();l.addView(sourcesLabel); merge=button(l,"Listeleri birleştir ve tara",()->{if(sources.isEmpty())status.setText("Önce liste ekleyin");else beginSources(new ArrayList<>(sources));}); clear=button(l,"Eklenen listeleri temizle",()->{sources.clear();updateSourcesLabel();}); stop=button(l,"Taramayı durdur",()->{Intent i=new Intent(this,ScanService.class);i.setAction("STOP");startService(i);}); save=button(l,"Başarılı kanalları M3U kaydet",()->{Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT);i.setType("audio/x-mpegurl");i.putExtra(Intent.EXTRA_TITLE,"basarili_kanallar.m3u");startActivityForResult(i,2);}); save.setEnabled(false);stop.setEnabled(false);status=new TextView(this);status.setTextSize(20);status.setText("Yalnızca erişim izniniz olan yayınları tarayın.");addDashboard(l); result=new File(getCacheDir(),"successful.m3u"); }
 int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
 void addDashboard(LinearLayout parent){
  LinearLayout row=new LinearLayout(this);row.setOrientation(LinearLayout.HORIZONTAL);row.setGravity(Gravity.TOP);
  status.setTextSize(16);row.addView(status,new LinearLayout.LayoutParams(0,-2,1f));
  LinearLayout screen=new LinearLayout(this);screen.setOrientation(LinearLayout.VERTICAL);
  LinearLayout.LayoutParams right=new LinearLayout.LayoutParams(0,-2,1.35f);right.leftMargin=dp(8);row.addView(screen,right);
  TextView label=new TextView(this);label.setText("CANLI TV GÖRÜNTÜSÜ");label.setGravity(Gravity.CENTER);screen.addView(label,new LinearLayout.LayoutParams(-1,-2));
  screen.addView(preview,new LinearLayout.LayoutParams(-1,dp(120)));
  screen.addOnLayoutChangeListener((v,a,b,c,d,e,f,g,h)->{int w=c-a;if(w>0){int height=Math.round(w*9f/16f);if(preview.getLayoutParams().height!=height){preview.getLayoutParams().height=height;preview.requestLayout();}}});
  parent.addView(row,new LinearLayout.LayoutParams(-1,-2));
  progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);progress.setMax(100);parent.addView(progress,new LinearLayout.LayoutParams(-1,dp(12)));
  percent=new TextView(this);percent.setGravity(Gravity.CENTER);percent.setText("%0 tamamlandı");parent.addView(percent,new LinearLayout.LayoutParams(-1,-2));
 }
 void updateProgress(String message){
  long total=0,scanned=0;
  for(String line:message.split("\\n")){try{if(line.startsWith("Toplam kanal:"))total=Long.parseLong(line.substring(line.indexOf(':')+1).trim());else if(line.startsWith("Taranan:"))scanned=Long.parseLong(line.substring(line.indexOf(':')+1).trim());}catch(NumberFormatException ignored){}}
  int value=total>0?(int)Math.max(0,Math.min(100,scanned*100.0/total)):0;
  progress.setProgress(value);percent.setText("%"+value+" tamamlandı");
 }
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
 void controls(boolean running){running=running||saving||discovering;autoSearch.setEnabled(!running);discovery.setEnabled(!running);start.setEnabled(!running);xt.setEnabled(!running);local.setEnabled(!running);stop.setEnabled(running&&!discovering);addUrl.setEnabled(!running);addXt.setEnabled(!running);addFiles.setEnabled(!running);merge.setEnabled(!running);clear.setEnabled(!running);save.setEnabled(!running&&!saving&&ScanService.ok>0&&result.exists());}
 @Override protected void onActivityResult(int r,int c,Intent d){super.onActivityResult(r,c,d);if(c!=RESULT_OK||d==null)return;if(r==1&&d.getData()!=null){retain(d.getData(),d.getFlags());begin(null,d.getData());}if(r==3){if(d.getClipData()!=null){for(int j=0;j<d.getClipData().getItemCount();j++){Uri f=d.getClipData().getItemAt(j).getUri();retain(f,d.getFlags());addSource(new Source(null,f));}}else if(d.getData()!=null){retain(d.getData(),d.getFlags());addSource(new Source(null,d.getData()));}}if(r==2){Uri dest=d.getData();if(dest==null||ScanService.busy||ScanService.queued!=null)return;saving=true;controls(true);new Thread(()->{try(InputStream in=new FileInputStream(result);OutputStream out=getContentResolver().openOutputStream(dest)){byte[] buf=new byte[8192];int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);main.post(()->Toast.makeText(this,"Kaydedildi",Toast.LENGTH_LONG).show());}catch(Exception e){main.post(()->status.setText("Kaydetme başarısız"));}finally{main.post(()->{saving=false;controls(ScanService.busy||ScanService.queued!=null);});}}).start();}}

 void discoveryDialog(){
  if(discovering||saving||ScanService.busy||ScanService.queued!=null)return;
  EditText command=new EditText(this);command.setSingleLine(true);command.setText("Bana M3U bul");
  new AlertDialog.Builder(this).setTitle("M3U arama komutu").setMessage("Bana dünya geneli M3U listesi bul veya Bana Türkiye M3U listesi bul yazın.").setView(command).setNegativeButton("İptal",null).setPositiveButton("Ara ve tara",(d,w)->{
   String q=command.getText().toString().trim().replaceAll("\\s+"," ").toLowerCase(new java.util.Locale("tr","TR"));
   String scope;
   if(q.equals("bana m3u bul")||q.equals("bana m3u listesi bul")||q.equals("bana dünyadan m3u listesi bul")||q.equals("bana dünya geneli m3u listesi bul")||q.equals("bana dünya genelinde m3u listesi bul")||q.equals("bana tüm dünyadan m3u listesi bul")||q.equals("bana dünya çapında m3u listesi bul"))scope="Dünya geneli";
   else if(q.startsWith("bana ")&&q.endsWith(" m3u listesi bul")&&q.length()>"bana  m3u listesi bul".length())scope=q.substring(5,q.length()-" m3u listesi bul".length()).trim();
   else {new AlertDialog.Builder(this).setMessage("Komut tanınmadı.").setPositiveButton("Tamam",null).show();return;}
   final String country=scope.equals("Dünya geneli")?"":countryCode(scope);
   if(country==null){Toast.makeText(this,"Ülke tanınmadı",Toast.LENGTH_LONG).show();return;}
   new AlertDialog.Builder(this).setTitle("M3U arama: "+scope).setMessage("Birden fazla açık yayın kataloğu kullanılacak. Yalnızca erişim izniniz olan yayınları tarayın. Ülke bilgisi olmayan kanallar ülke aramasına alınmaz.").setNegativeButton("İptal",null).setPositiveButton("İzinli taramayı başlat",(dialog,which)->{discoverCountry(country);}).show();
  }).show();
 }
 String normalizedCountry(String value){return java.text.Normalizer.normalize(value.toLowerCase(java.util.Locale.ROOT).replace('ı','i'),java.text.Normalizer.Form.NFD).replaceAll("\\p{M}+","").trim();}
 String countryCode(String value){
  String key=normalizedCountry(value);
  for(String code:java.util.Locale.getISOCountries()){
   java.util.Locale loc=new java.util.Locale("",code);
   if(key.equals(normalizedCountry(code))||key.equals(normalizedCountry(loc.getDisplayCountry(new java.util.Locale("tr","TR"))))||key.equals(normalizedCountry(loc.getDisplayCountry(java.util.Locale.ENGLISH))))return code;
  }return null;
 }
 boolean matchesCountry(String meta,String code){
  java.util.regex.Matcher m=java.util.regex.Pattern.compile("(?:^|\\s)(?:tvg-country|country|country-code|tvg-country-code|group-title)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s,]+))",java.util.regex.Pattern.CASE_INSENSITIVE).matcher(meta);
  while(m.find()){
   String value=m.group(1)!=null?m.group(1):m.group(2)!=null?m.group(2):m.group(3);
   for(String part:value.split("[,;|/»>]+"))if(code.equals(countryCode(part.trim())))return true;
  }
  java.util.regex.Matcher id=java.util.regex.Pattern.compile("(?:^|\\s)tvg-id\\s*=\\s*\"([^\"]+)\"",java.util.regex.Pattern.CASE_INSENSITIVE).matcher(meta);
  if(id.find()){
   String value=id.group(1); int dot=value.lastIndexOf('.');
   if(dot>=0 && code.equalsIgnoreCase(value.substring(dot+1)))return true;
  }
  return false;
 }
 void discoverCountry(String code){
  if(discovering||saving||ScanService.busy||ScanService.queued!=null)return;
  if(code.isEmpty()){chooseWorldCatalog();return;}
  discovering=true;controls(false);stop.setEnabled(false);status.setText("Ülke listesi alınıyor...");
  new Thread(()->{
   File output=null;int count=0, successful=0;
   String[] catalogs={"https://broadcastatlas.com/official.m3u",code.isEmpty()?"https://iptv-org.github.io/iptv/index.m3u":"https://iptv-org.github.io/iptv/countries/"+code.toLowerCase(java.util.Locale.ROOT)+".m3u"};
   HashSet<String> seen=new HashSet<>();
   try{
    output=File.createTempFile("catalog_",".m3u",getCacheDir());
    try(BufferedWriter writer=new BufferedWriter(new OutputStreamWriter(new FileOutputStream(output),StandardCharsets.UTF_8))){
     writer.write("#EXTM3U\n");
     for(int i=0;i<catalogs.length;i++){
      HttpURLConnection connection=null;
      try{
       URL base=new URL(catalogs[i]);connection=(HttpURLConnection)base.openConnection();connection.setConnectTimeout(10000);connection.setReadTimeout(10000);
       if(connection.getResponseCode()!=200)continue;
       try(BufferedReader reader=new BufferedReader(new InputStreamReader(connection.getInputStream(),StandardCharsets.UTF_8))){
        String line,meta=null;long size=0;
        while((line=reader.readLine())!=null){size+=line.length()+1;if(size>20000000)throw new IOException("Katalog boyut sınırı");line=line.trim();if(line.startsWith("#EXTINF:")){meta=line;continue;}if(line.isEmpty()||line.startsWith("#"))continue;
         if(meta!=null&&(code.isEmpty()||i==1||matchesCountry(meta,code))){URL link=new URL(base,line);String address=link.toString();if((link.getProtocol().equals("https")||link.getProtocol().equals("http"))&&seen.add(address)){writer.write(meta+"\n"+address+"\n");count++;}}meta=null;
        }
       }successful++;
      }catch(IOException ignored){}finally{if(connection!=null)connection.disconnect();}
     }
    }
    if(count==0)throw new IOException("Uygun kanal bulunamadı; erişilen katalog: "+successful);
    final File ready=output;final int found=count;final int loaded=successful;main.post(()->{discovering=false;if(isFinishing()||isDestroyed()){ready.delete();return;}Toast.makeText(this,loaded+" katalog, "+found+" benzersiz kanal",Toast.LENGTH_LONG).show();begin(null,Uri.fromFile(ready));});
   }catch(Exception e){if(output!=null)output.delete();final String message=e.getMessage();main.post(()->{discovering=false;controls(false);status.setText("Katalog araması: "+message);});}

  }).start();
 }
 void chooseWorldCatalog(){
  final String[] names={"Broadcast Atlas", "IPTV-org", "İki kataloğu birleştir"};
  final String[] addresses={"https://broadcastatlas.com/official.m3u", "https://iptv-org.github.io/iptv/index.m3u"};
  new AlertDialog.Builder(this).setTitle("Dünya yayın kaynakları").setItems(names,(dialog,which)->{
   ArrayList<Source> selected=new ArrayList<>();
   if(which==2){for(String address:addresses)selected.add(new Source(address,null));}
   else selected.add(new Source(addresses[which],null));
   new AlertDialog.Builder(this).setTitle(names[which]).setMessage("Yalnızca erişim izniniz olan yayınları tarayın.").setNegativeButton("İptal",null).setPositiveButton("Tara",(d,w)->beginSources(selected)).show();
  }).setNegativeButton("İptal",null).show();
 }
 void automaticSources(){
  if(discovering||saving||ScanService.busy||ScanService.queued!=null)return;
  EditText entry=new EditText(this);entry.setHint("https://.../liste.m3u");entry.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE);entry.setMinLines(3);
  new AlertDialog.Builder(this).setTitle("İzinli M3U kaynakları").setMessage("Yayıncının izin verdiği liste adreslerini, her satıra bir adres olacak şekilde girin. Listeler internetten otomatik alınarak taranır.").setView(entry).setNegativeButton("İptal",null).setPositiveButton("Bul ve tara",(d,w)->{
   ArrayList<Source> found=new ArrayList<>();HashSet<String> seen=new HashSet<>();
   for(String line:entry.getText().toString().split("\\r?\\n")){
    String address=line.trim();if(address.isEmpty())continue;
    try{URL u=new URL(address);if(!u.getProtocol().equals("https")||u.getHost().isEmpty()||u.getUserInfo()!=null)throw new IOException();if(seen.add(address))found.add(new Source(address,null));}catch(Exception e){status.setText("Geçerli HTTPS liste adresi gerekli.");return;}
   }
   if(found.isEmpty()){status.setText("İzinli kaynak adresi girin.");return;}beginSources(found);
  }).show();
 }
 void retain(Uri uri,int flags){try{getContentResolver().takePersistableUriPermission(uri,flags & Intent.FLAG_GRANT_READ_URI_PERMISSION);}catch(SecurityException ignored){}}
 void begin(String address,Uri file){beginSources(Collections.singletonList(new Source(address,file)));}
 void beginSources(List<Source> inputs){
  if(discovering||saving||ScanService.busy||ScanService.queued!=null)return;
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
