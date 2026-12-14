package app.reelbox;
import android.app.Activity;import android.content.*;import android.database.Cursor;import android.net.Uri;import android.content.pm.PackageInstaller;import android.os.*;import android.provider.MediaStore.Video.Media;import android.webkit.*;
import org.json.*;
public class MainActivity extends Activity{
  static final String HOST="app.reelbox";WebView web;ValueCallback<Uri[]> chooser;
  String perm(){return Build.VERSION.SDK_INT>=33?"android.permission.READ_MEDIA_VIDEO":"android.permission.READ_EXTERNAL_STORAGE";}
  public void onCreate(Bundle b){super.onCreate(b);web=new WebView(this);web.setBackgroundColor(0xff000000);setContentView(web);
    WebSettings s=web.getSettings();s.setJavaScriptEnabled(true);s.setDomStorageEnabled(true);s.setMediaPlaybackRequiresUserGesture(false);
    web.addJavascriptInterface(this,"Phone");
    web.setWebViewClient(new WebViewClient(){
      public WebResourceResponse shouldInterceptRequest(WebView v,WebResourceRequest r){Uri u=r.getUrl();if(!HOST.equals(u.getHost()))return null;
        try{String p=u.getPath().substring(1);if(p.isEmpty())p="index.html";
          if(p.startsWith("thumb/")){java.io.ByteArrayOutputStream o=new java.io.ByteArrayOutputStream();getContentResolver().loadThumbnail(item(p.substring(6)),new android.util.Size(240,320),null).compress(android.graphics.Bitmap.CompressFormat.JPEG,75,o);return new WebResourceResponse("image/jpeg",null,new java.io.ByteArrayInputStream(o.toByteArray()));}
          if(p.startsWith("media/"))return new WebResourceResponse("video/mp4",null,getContentResolver().openInputStream(item(p.substring(6))));
          String m=p.endsWith(".js")?"text/javascript":p.endsWith(".css")?"text/css":p.endsWith(".html")?"text/html":p.endsWith(".woff2")?"font/woff2":p.endsWith(".svg")?"image/svg+xml":"application/octet-stream";
          return new WebResourceResponse(m,"utf-8",getAssets().open(p));}catch(Exception e){return new WebResourceResponse("text/plain","utf-8",null);}}
      public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest r){if(HOST.equals(r.getUrl().getHost()))return false;startActivity(new Intent(Intent.ACTION_VIEW,r.getUrl()));return true;}});
    web.setWebChromeClient(new WebChromeClient(){
      public android.graphics.Bitmap getDefaultVideoPoster(){return android.graphics.Bitmap.createBitmap(1,1,android.graphics.Bitmap.Config.ARGB_8888);}
      public boolean onShowFileChooser(WebView v,ValueCallback<Uri[]> cb,FileChooserParams p){chooser=cb;
        startActivityForResult(new Intent(Intent.ACTION_GET_CONTENT).setType("*/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true),1);return true;}
      public boolean onJsPrompt(WebView v,String u,String m,String d,JsPromptResult r){return false;}});
    web.loadUrl("https://"+HOST+"/index.html");}
  protected void onActivityResult(int q,int code,Intent d){if(chooser==null)return;Uri[] out=null;
    if(code==RESULT_OK&&d!=null){ClipData c=d.getClipData();if(c!=null){out=new Uri[c.getItemCount()];for(int i=0;i<out.length;i++)out[i]=c.getItemAt(i).getUri();}else out=new Uri[]{d.getData()};}
    chooser.onReceiveValue(out);chooser=null;}
  public void onRequestPermissionsResult(int q,String[] p,int[] r){if(q==2&&!list().equals("denied"))web.evaluateJavascript("window.onAccess&&onAccess()",null);}
  public void onBackPressed(){web.evaluateJavascript("window.back&&back()",null);}
  @JavascriptInterface public void exit(){runOnUiThread(()->finish());}
  @JavascriptInterface public int accent(){return Build.VERSION.SDK_INT>=31?getColor(android.R.color.system_accent1_500):0;}
  @JavascriptInterface public String kind(String id){try(android.os.ParcelFileDescriptor f=getContentResolver().openFileDescriptor(item(id),"r");java.io.FileInputStream in=new java.io.FileInputStream(f.getFileDescriptor())){
    java.nio.channels.FileChannel c=in.getChannel();long size=c.size();StringBuilder s=new StringBuilder();
    for(long at:new long[]{0,Math.max(0,size-524288)}){java.nio.ByteBuffer b=java.nio.ByteBuffer.allocate((int)Math.min(524288,size));c.read(b,at);s.append(new String(b.array(),"ISO-8859-1"));}
    return s.indexOf("vid:v")>=0||s.indexOf("aigc_info")>=0?"tiktok":"";}catch(Exception e){return "";}}
  Uri item(String id){return ContentUris.withAppendedId(Media.EXTERNAL_CONTENT_URI,Long.parseLong(id));}
  @JavascriptInterface public void ask(){requestPermissions(Build.VERSION.SDK_INT>=33?new String[]{perm(),"android.permission.READ_MEDIA_VISUAL_USER_SELECTED"}:new String[]{perm()},2);}
  @JavascriptInterface public String list(){if(checkSelfPermission(perm())!=0&&(Build.VERSION.SDK_INT<34||checkSelfPermission("android.permission.READ_MEDIA_VISUAL_USER_SELECTED")!=0))return "denied";JSONArray a=new JSONArray();
    try(Cursor c=getContentResolver().query(Media.EXTERNAL_CONTENT_URI,new String[]{"_id","_display_name","relative_path","date_modified","_size"},null,null,"date_added DESC")){
      while(c!=null&&c.moveToNext())a.put(new JSONObject().put("id",c.getString(0)).put("name",c.getString(1)).put("path",c.getString(2)).put("date",c.getLong(3)*1000).put("size",c.getLong(4)));}catch(Exception e){}
    return a.toString();}
  @JavascriptInterface public void share(String id){startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("video/*").putExtra(Intent.EXTRA_STREAM,item(id)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),"Share"));}
  void say(String m){runOnUiThread(()->android.widget.Toast.makeText(this,m,android.widget.Toast.LENGTH_LONG).show());}
  java.net.HttpURLConnection open(String url,String token,String accept)throws Exception{java.net.HttpURLConnection c=(java.net.HttpURLConnection)new java.net.URL(url).openConnection();
    c.setRequestProperty("Accept",accept);if(!token.isEmpty())c.setRequestProperty("Authorization","Bearer "+token);c.setInstanceFollowRedirects(false);return c;}
  @JavascriptInterface public void update(String token,boolean quiet){new Thread(()->{try{
    java.net.HttpURLConnection c=open("https://api.github.com/repos/a2z05/reelbox/releases/latest",token,"application/vnd.github+json");
    if(c.getResponseCode()!=200){if(!quiet)say("Update check failed. Check your GitHub token.");return;}
    JSONObject j=new JSONObject(new java.util.Scanner(c.getInputStream(),"UTF-8").useDelimiter("\\A").next());
    if(j.getString("tag_name").equals("v"+getPackageManager().getPackageInfo(getPackageName(),0).versionName)){if(!quiet)say("You have the latest version");return;}
    say("Downloading update");c=open(j.getJSONArray("assets").getJSONObject(0).getString("url"),token,"application/octet-stream");
    if(c.getResponseCode()==302)c=(java.net.HttpURLConnection)new java.net.URL(c.getHeaderField("Location")).openConnection();
    PackageInstaller p=getPackageManager().getPackageInstaller();PackageInstaller.SessionParams sp=new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);if(Build.VERSION.SDK_INT>=31)sp.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);int id=p.createSession(sp);
    try(PackageInstaller.Session s=p.openSession(id)){try(java.io.InputStream in=c.getInputStream();java.io.OutputStream out=s.openWrite("apk",0,-1)){byte[] b=new byte[65536];for(int n;(n=in.read(b))>0;)out.write(b,0,n);s.fsync(out);}
      s.commit(android.app.PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class),android.app.PendingIntent.FLAG_UPDATE_CURRENT|android.app.PendingIntent.FLAG_MUTABLE).getIntentSender());}
  }catch(Exception e){if(!quiet)say("Update failed");}}).start();}
  protected void onNewIntent(Intent i){super.onNewIntent(i);if(i.getIntExtra(PackageInstaller.EXTRA_STATUS,1)==PackageInstaller.STATUS_PENDING_USER_ACTION)startActivity((Intent)i.getParcelableExtra(Intent.EXTRA_INTENT));}
}
