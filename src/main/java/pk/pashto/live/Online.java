package pk.pashto.live;
import android.app.*;
import android.os.*;
import android.content.*;
import android.webkit.*;
import android.widget.*;
import android.media.*;
import android.util.Base64;

public class Online extends Activity {
 WebView page;
 volatile int generation;
 boolean foreground;
 protected void onCreate(Bundle b){
  super.onCreate(b);
  LinearLayout box=new LinearLayout(this);box.setOrientation(1);
  box.setOnApplyWindowInsetsListener((v,i)->{v.setPadding(0,i.getSystemWindowInsetTop(),0,i.getSystemWindowInsetBottom());return i;});
  Button back=new Button(this);back.setText("‹  Offline mode");back.setOnClickListener(v->finish());box.addView(back);
  page=new WebView(this);box.addView(page,new LinearLayout.LayoutParams(-1,0,1));setContentView(box);
  page.getSettings().setJavaScriptEnabled(true);
  page.getSettings().setAllowFileAccess(true);
  page.getSettings().setAllowContentAccess(false);
  page.setWebViewClient(new WebViewClient(){
   public boolean shouldOverrideUrlLoading(WebView w,WebResourceRequest r){return true;}
  });
  page.addJavascriptInterface(new Object(){
   @JavascriptInterface public void command(String action){runOnUiThread(()->{
    if("start".equals(action)&&foreground)start();else stop();
   });}
   @JavascriptInterface public void copy(String s){runOnUiThread(()->getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("Translation",s)));}
  },"AndroidMic");
  page.loadUrl("file:///android_asset/online/index.html");
 }
 void stop(){generation++;getWindow().clearFlags(128);}
 void start(){
  int id=++generation;getWindow().addFlags(128);
  new Thread(()->{
   AudioRecord r=null;
   try{
    r=new AudioRecord(6,16000,16,2,Math.max(32000,AudioRecord.getMinBufferSize(16000,16,2)));
    if(id!=generation)return;
    r.startRecording();byte[] buf=new byte[3200];
    while(id==generation){
     int n=r.read(buf,0,buf.length);if(n<=0)throw new IllegalStateException();
     String data=Base64.encodeToString(buf,0,n,Base64.NO_WRAP);
     runOnUiThread(()->{if(id==generation)page.evaluateJavascript("sendPCM('"+data+"')",null);});
    }
   }catch(Exception e){runOnUiThread(()->{if(id==generation){stop();page.evaluateJavascript("interrupted()",null);}});}
   finally{if(r!=null)r.release();}
  }).start();
 }
 protected void onResume(){super.onResume();foreground=true;}
 protected void onPause(){foreground=false;stop();page.evaluateJavascript("if(window.interrupted)interrupted()",null);super.onPause();}
 protected void onDestroy(){stop();page.destroy();super.onDestroy();}
}
