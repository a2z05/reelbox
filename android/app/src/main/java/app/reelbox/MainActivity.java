package app.reelbox;
import android.app.Activity;import android.content.*;import android.database.Cursor;import android.net.Uri;import android.os.*;import android.provider.MediaStore.Video.Media;import android.webkit.*;
import org.json.*;
public class MainActivity extends Activity{
  static final String HOST="app.reelbox";WebView web;ValueCallback<Uri[]> chooser;
  String perm(){return Build.VERSION.SDK_INT>=33?"android.permission.READ_MEDIA_VIDEO":"android.permission.READ_EXTERNAL_STORAGE";}
  public void onCreate(Bundle b){super.onCreate(b);web=new WebView(this);setContentView(web);
    WebSettings s=web.getSettings();s.setJavaScriptEnabled(true);s.setDomStorageEnabled(true);s.setMediaPlaybackRequiresUserGesture(false);
    web.addJavascriptInterface(this,"Phone");
    web.setWebViewClient(new WebViewClient(){
      public WebResourceResponse shouldInterceptRequest(WebView v,WebResourceRequest r){Uri u=r.getUrl();if(!HOST.equals(u.getHost()))return null;
        try{String p=u.getPath().substring(1);if(p.isEmpty())p="index.html";
          if(p.startsWith("media/"))return new WebResourceResponse("video/mp4",null,getContentResolver().openInputStream(item(p.substring(6))));
          String m=p.endsWith(".js")?"text/javascript":p.endsWith(".css")?"text/css":p.endsWith(".html")?"text/html":p.endsWith(".woff2")?"font/woff2":p.endsWith(".svg")?"image/svg+xml":"application/octet-stream";
          return new WebResourceResponse(m,"utf-8",getAssets().open(p));}catch(Exception e){return new WebResourceResponse("text/plain","utf-8",null);}}
      public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest r){if(HOST.equals(r.getUrl().getHost()))return false;startActivity(new Intent(Intent.ACTION_VIEW,r.getUrl()));return true;}});
    web.setWebChromeClient(new WebChromeClient(){
      public boolean onShowFileChooser(WebView v,ValueCallback<Uri[]> cb,FileChooserParams p){chooser=cb;
        startActivityForResult(new Intent(Intent.ACTION_GET_CONTENT).setType("*/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true),1);return true;}
      public boolean onJsPrompt(WebView v,String u,String m,String d,JsPromptResult r){return false;}});
    web.loadUrl("https://"+HOST+"/index.html");}
  protected void onActivityResult(int q,int code,Intent d){if(chooser==null)return;Uri[] out=null;
    if(code==RESULT_OK&&d!=null){ClipData c=d.getClipData();if(c!=null){out=new Uri[c.getItemCount()];for(int i=0;i<out.length;i++)out[i]=c.getItemAt(i).getUri();}else out=new Uri[]{d.getData()};}
    chooser.onReceiveValue(out);chooser=null;}
  Uri item(String id){return ContentUris.withAppendedId(Media.EXTERNAL_CONTENT_URI,Long.parseLong(id));}
  @JavascriptInterface public void ask(){requestPermissions(new String[]{perm()},2);}
  @JavascriptInterface public String list(){if(checkSelfPermission(perm())!=0)return "denied";JSONArray a=new JSONArray();
    try(Cursor c=getContentResolver().query(Media.EXTERNAL_CONTENT_URI,new String[]{"_id","_display_name","relative_path","date_modified","_size"},null,null,"date_added DESC")){
      while(c!=null&&c.moveToNext())a.put(new JSONObject().put("id",c.getString(0)).put("name",c.getString(1)).put("path",c.getString(2)).put("date",c.getLong(3)*1000).put("size",c.getLong(4)));}catch(Exception e){}
    return a.toString();}
  @JavascriptInterface public void share(String id){startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("video/*").putExtra(Intent.EXTRA_STREAM,item(id)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),"Share"));}
}
