package pk.pashto.live;
import android.app.*;
import java.io.*;
import android.os.*;
import android.content.*;
import android.media.*;
import android.view.*;
import android.widget.*;
import android.graphics.drawable.*;
import java.util.*;
import java.util.concurrent.*;
import com.k2fsa.sherpa.onnx.*;
import com.google.mlkit.nl.translate.*;
import com.google.mlkit.common.model.*;
import com.google.android.gms.tasks.Tasks;

public class Main extends Activity {
 final ExecutorService worker=Executors.newSingleThreadExecutor();
 OfflineRecognizer asr;
 Translator ur;
 TextView status,output;
 Button mic,download;
 RadioGroup languages;
 ProgressBar volume;
 volatile boolean live;
 boolean ready,urdu,visible;
 int mode;volatile int epoch;
 ArrayList<String[]> lines=new ArrayList<>();
 int dp(int v){return Math.round(v*getResources().getDisplayMetrics().density);}
 TextView label(LinearLayout p,String s,int n){
 TextView t=new TextView(this);t.setTextSize(n);t.setTextColor(0xff153c37);t.setText(s);t.setPadding(0,dp(7),0,dp(7));p.addView(t);return t;}
 Button btn(LinearLayout p,String s,Runnable r){
 Button b=new Button(this);b.setText(s);b.setAllCaps(false);b.setTextColor(-1);b.setTextSize(16);
 GradientDrawable g=new GradientDrawable();g.setCornerRadius(dp(14));g.setColor(0xff00695c);b.setBackground(g);
 b.setOnClickListener(v->r.run());LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(50));lp.setMargins(dp(2),dp(5),dp(2),dp(5));if(p.getOrientation()==0){lp.width=0;lp.weight=1;}p.addView(b,lp);return b;}
 public void onCreate(Bundle b){
 super.onCreate(b);
 LinearLayout p=new LinearLayout(this);p.setOrientation(1);p.setBackgroundColor(0xffedf6f3);
 p.setOnApplyWindowInsetsListener((v,i)->{v.setPadding(dp(18),i.getSystemWindowInsetTop()+dp(6),dp(18),i.getSystemWindowInsetBottom()+dp(6));return i;});
 setContentView(p);
 label(p,"Pashto Live    •    پښتو",25).setTypeface(null,1);
 btn(p,"Online live translation  •  v0.2.0",()->{if(live)return;if(checkSelfPermission("android.permission.RECORD_AUDIO")!=0)requestPermissions(new String[]{"android.permission.RECORD_AUDIO"},8);else startActivity(new Intent(this,Online.class));});
 languages=new RadioGroup(this);languages.setOrientation(0);p.addView(languages);
 for(String s:new String[]{"English","اردو","Both"}){RadioButton a=new RadioButton(this);a.setId(View.generateViewId());a.setText(s);languages.addView(a,new RadioGroup.LayoutParams(0,-2,1));}
 languages.check(languages.getChildAt(0).getId());
 languages.setOnCheckedChangeListener((g,id)->{mode=g.indexOfChild(findViewById(id));showLines();});
 download=btn(p,"Download Urdu for offline use",this::download);
 status=label(p,"Loading speech model…",15);
 volume=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);p.addView(volume);
 mic=btn(p,"Start listening",()->{if(live)stopMic();else if(ready)startMic();});
 mic.setEnabled(false);
 ScrollView scroll=new ScrollView(this);p.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
 output=new TextView(this);output.setTextSize(21);output.setTextColor(0xff163c35);output.setTextIsSelectable(true);output.setPadding(dp(14),dp(12),dp(14),dp(12));output.setBackgroundColor(-1);scroll.addView(output);
 LinearLayout actions=new LinearLayout(this);p.addView(actions);
 btn(actions,"Copy",()->{if(!lines.isEmpty())getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("Translation",text(false)));});
 btn(actions,"Clear",()->{epoch++;lines.clear();showLines();});
 showLines();
 ur=Translation.getClient(new TranslatorOptions.Builder().setSourceLanguage("en").setTargetLanguage("ur").build());
 RemoteModelManager.getInstance().isModelDownloaded(new TranslateRemoteModel.Builder("ur").build()).addOnSuccessListener(this,ok->{if(ok)enabled();});
 if(new File(getFilesDir(),"large-v3-decoder.int8.onnx").exists()&&new File(getFilesDir(),"large-v3-encoder.int8.onnx").exists())prepare();
 else setupPrompt("First use • Allow 2 GB free space. Use Wi-Fi and keep this page open.");
 }
 volatile boolean cancelled;
 void setupPrompt(String message){
 getWindow().clearFlags(128);
 mic.setText("Download speech model • 1.78 GB");mic.setEnabled(true);mic.setOnClickListener(v->prepare());status.setText(message);
 }
 void prepare(){
 cancelled=false;getWindow().addFlags(128);mic.setText("Pause download");mic.setOnClickListener(v->cancelled=true);status.setText("Preparing model…");
 worker.execute(()->{try{
 fetch("large-v3-encoder.int8.onnx",766671985L,"d531cf17248acc43e8c09b472a0877055e770877857a5332fc1304b36534ec85");
 fetch("large-v3-decoder.int8.onnx",1008265203L,"ebc6bfd88e162a46cb3edee8a7e727e1dcbc65cabecb19e2573695e4d495e1af");
 String base=getFilesDir().getAbsolutePath()+"/large-v3-";
 try(InputStream in=getAssets().open("large-v3-tokens.txt");OutputStream out=new FileOutputStream(base+"tokens.txt")){
 byte[] buffer=new byte[65536];int n;while((n=in.read(buffer))>0)out.write(buffer,0,n);}
 if(cancelled)throw new IOException();
 runOnUiThread(()->{mic.setEnabled(false);mic.setText("Loading…");status.setText("Opening offline model…");});
 OfflineRecognizerConfig c=new OfflineRecognizerConfig();OfflineWhisperModelConfig w=new OfflineWhisperModelConfig();
 w.setLanguage("ps");w.setTask("translate");w.setEncoder(base+"encoder.int8.onnx");w.setDecoder(base+"decoder.int8.onnx");w.setTailPaddings(400);
 c.getFeatConfig().setFeatureDim(128);c.getModelConfig().setWhisper(w);c.getModelConfig().setTokens(base+"tokens.txt");c.getModelConfig().setNumThreads(3);
 asr=new OfflineRecognizer(null,c);
 runOnUiThread(()->{ready=true;getWindow().clearFlags(128);mic.setText("Start listening");mic.setOnClickListener(v->{if(live)stopMic();else startMic();});mic.setEnabled(true);status.setText("Ready • Speak in short phrases");});
 }catch(Throwable e){runOnUiThread(()->setupPrompt(cancelled?"Paused. Tap download to resume.":"Setup failed. Check Wi-Fi, storage and free memory. Tap to retry."));}});
 }
 void fetch(String name,long size,String hash)throws Exception{
 File f=new File(getFilesDir(),name),tmp=new File(getFilesDir(),name+".part");
 if(f.length()==size)return;
 byte[] buf=new byte[131072];long start=tmp.length();
 if(start<size){
 java.net.HttpURLConnection h=(java.net.HttpURLConnection)new java.net.URL("https://huggingface.co/csukuangfj/sherpa-onnx-whisper-large-v3/resolve/main/"+name).openConnection();
 h.setConnectTimeout(30000);h.setReadTimeout(60000);if(start>0)h.setRequestProperty("Range","bytes="+start+"-");
 int code=h.getResponseCode();if(code!=200&&code!=206)throw new IOException();
 if(code==200)start=0;
 try(InputStream in=h.getInputStream();FileOutputStream out=new FileOutputStream(tmp,start>0)){
 int n,last=-1;while((n=in.read(buf))>0){
 if(cancelled)throw new IOException();
 out.write(buf,0,n);start+=n;int percent=(int)(start*100/size);
 if(percent!=last){last=percent;runOnUiThread(()->status.setText((size<900000000?"Speech 1/2 • ":"Speech 2/2 • ")+percent+"%"));}}
 }finally{h.disconnect();}
 }
 java.security.MessageDigest digest=java.security.MessageDigest.getInstance("SHA-256");
 try(InputStream in=new FileInputStream(tmp)){int n;while((n=in.read(buf))>0)digest.update(buf,0,n);}
 if(!hash.equals(String.format("%064x",new java.math.BigInteger(1,digest.digest())))){tmp.delete();throw new IOException();}
 if(!tmp.renameTo(f))throw new IOException();
 }
 void enabled(){urdu=true;download.setVisibility(View.GONE);for(String[] a:lines)translate(a);}
 void download(){download.setEnabled(false);download.setText("Downloading Urdu…");
 ur.downloadModelIfNeeded(new DownloadConditions.Builder().build()).addOnSuccessListener(this,x->enabled()).addOnFailureListener(this,x->{download.setEnabled(true);download.setText("Check internet • Retry Urdu download");});}
 void translate(String[] a){if(!urdu||a[1]!=null)return;a[1]="…";ur.translate(a[0]).addOnSuccessListener(this,t->{a[1]=t;showLines();}).addOnFailureListener(this,e->{a[1]=null;urdu=false;download.setVisibility(View.VISIBLE);download.setEnabled(true);download.setText("Retry Urdu setup");showLines();});}
 String text(boolean reverse){StringBuilder s=new StringBuilder();for(int j=0;j<lines.size();j++){String[] a=lines.get(reverse?lines.size()-1-j:j);if(mode!=1)s.append(a[0]).append("\n");if(mode!=0&&a[1]!=null)s.append("\u200f").append(a[1]).append("\n");s.append("\n");}return s.toString().trim();}
 void showLines(){String s=text(true);output.setText(mode!=0&&!urdu?"Download Urdu once to enable Urdu captions.\n\n"+s:lines.isEmpty()?"Experimental captions appear after a pause. Check important details with the speaker.":s);}
 void stopMic(){live=false;mic.setEnabled(false);mic.setText("Finishing…");getWindow().clearFlags(128);}
 void startMic(){
 if(checkSelfPermission("android.permission.RECORD_AUDIO")!=0){requestPermissions(new String[]{"android.permission.RECORD_AUDIO"},7);return;}
 live=true;getWindow().addFlags(128);mic.setText("Stop listening");status.setText("Listening • Pashto");
 new Thread(this::capture).start();}
 public void onRequestPermissionsResult(int i,String[] p,int[] g){super.onRequestPermissionsResult(i,p,g);if(i==8){if(g.length>0&&g[0]==0)startActivity(new Intent(this,Online.class));else Toast.makeText(this,"Microphone permission required",Toast.LENGTH_SHORT).show();return;}if(g.length>0&&g[0]==0)mic.post(()->{if(visible&&!live)startMic();});else status.setText("Allow microphone access, then tap Start.");}
 final java.util.concurrent.atomic.AtomicInteger pending=new java.util.concurrent.atomic.AtomicInteger();
 void capture(){
 AudioRecord r=null;boolean error=false;
 try{
 r=new AudioRecord(6,16000,16,2,Math.max(32000,AudioRecord.getMinBufferSize(16000,16,2)));r.startRecording();
 short[] b=new short[800];float[] samples=new float[160000];int n=0,silent=0,voice=0,tick=0;
 while(live){
 int m=r.read(b,0,b.length);if(m<=0)throw new IllegalStateException();
 double power=0;for(int i=0;i<m;i++){power+=b[i]*b[i];samples[n++]=b[i]/32768f;}
 int level=(int)Math.sqrt(power/m);
 if(++tick%4==0)runOnUiThread(()->volume.setProgress(Math.min(100,level/20)));
 if(level>140){voice++;silent=0;}else silent++;
 if(voice==0&&n>=4800){System.arraycopy(samples,n-3200,samples,0,3200);n=3200;}
 if(n>=159200||voice>0&&silent>=14){if(voice>=5)submit(Arrays.copyOf(samples,n));n=voice=silent=0;}
 }
 if(voice>=5&&!worker.isShutdown())submit(Arrays.copyOf(samples,n));
 }catch(Exception e){error=true;}finally{if(r!=null)r.release();live=false;
 boolean failed=error;
 if(!worker.isShutdown())try{worker.execute(()->runOnUiThread(()->{mic.setEnabled(true);mic.setText("Start listening");volume.setProgress(0);getWindow().clearFlags(128);status.setText(failed?"Microphone unavailable":"Stopped");}));}catch(RejectedExecutionException ignored){}
 }}
 void submit(float[] data){
 if(pending.get()>=3){live=false;runOnUiThread(()->Toast.makeText(this,"Phone is catching up. Repeat the last phrase.",Toast.LENGTH_LONG).show());return;}
 int id=epoch;pending.incrementAndGet();runOnUiThread(()->status.setText("Translating…"));
 worker.execute(()->{try{
 float peak=0;for(float x:data)peak=Math.max(peak,Math.abs(x));
 float gain=Math.min(24,0.85f/Math.max(peak,0.001f));
 for(int i=0;i<data.length;i++)data[i]*=gain;
 OfflineStream s=asr.createStream();String result;
 try{s.acceptWaveform(data,16000);asr.decode(s);result=asr.getResult(s).getText().trim();}finally{s.release();}
 runOnUiThread(()->{if(id!=epoch||isDestroyed())return;if(unreliable(result)){status.setText("Unclear speech • Please repeat more slowly");return;}if(!result.isEmpty()){String[] a={result,null};lines.add(a);translate(a);showLines();}if(live)status.setText(result.isEmpty()?"Please repeat":"Listening • Pashto");});
 }catch(Throwable e){runOnUiThread(()->status.setText("Cannot translate this phrase."));}finally{pending.decrementAndGet();}});
 }
 static boolean unreliable(String text){
 String normalized=text.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9 ]"," ").trim();
 if(normalized.isEmpty()||normalized.equals("the"))return true;
 String[] words=normalized.split(" +");
 for(int width=1;width<=10;width++)for(int i=0;i+3*width<=words.length;i++){
 boolean match=true;
 for(int j=0;j<2*width;j++)if(!words[i+j].equals(words[i+j+width])){match=false;break;}
 if(match)return true;
 }
 return false;
 }
 protected void onResume(){super.onResume();visible=true;}
 protected void onPause(){visible=false;if(live)stopMic();super.onPause();}
 protected void onDestroy(){cancelled=true;live=false;worker.execute(()->{if(asr!=null)asr.release();});worker.shutdown();ur.close();super.onDestroy();}
}
