package tr.nexremote.desk;
import static tr.nexremote.desk.Home.T;
import android.app.Activity;
import android.os.Bundle;
import android.webkit.*;
import android.view.View;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.ViewConfiguration;
import android.view.SurfaceView;
import android.view.SurfaceHolder;
import android.view.Gravity;
import android.graphics.Point;
import android.widget.*;
import android.util.Base64;
import android.widget.Toast;
import javax.net.ssl.*;
import java.net.*;
import java.io.*;
import java.security.*;
import java.security.cert.X509Certificate;
import java.util.concurrent.*;

public class Desk extends Activity {
 final ThreadPoolExecutor writer=new ThreadPoolExecutor(1,1,0L,TimeUnit.MILLISECONDS,new ArrayBlockingQueue<Runnable>(256));
 boolean lightTheme, lockEnabled;
 private final android.os.Handler idle=new android.os.Handler(android.os.Looper.getMainLooper());
 private void lockExit(){Home.record(this,"app_lock");setResult(RESULT_CANCELED,new android.content.Intent().putExtra("message",T("Uygulama kilidi oturumu kapattı.","App lock ended the session.")));finish();}
 private void userExit(){Home.record(this,"user_stop");setResult(RESULT_OK,new android.content.Intent().putExtra("message",T("Oturumu kapattın.","You ended the session.")));finish();}
 private final Runnable idleDisconnect=()->lockExit();
 private void resetIdle(){
   idle.removeCallbacks(idleDisconnect);
   if(lockEnabled)idle.postDelayed(idleDisconnect,Home.IDLE_LOCK_MS);
 }
 @Override public void onUserInteraction(){super.onUserInteraction();resetIdle();}
 @Override protected void onStop(){super.onStop();if(lockEnabled&&!isFinishing()&&!isChangingConfigurations())lockExit();}
 WebView web;volatile SSLSocket sock;volatile boolean ending, identityRejected, desktopReady;String host,pin;
 NativeRfb.Screen nativeScreen;
 volatile NativeRfb nativeRfb;
 volatile boolean videoMode;
 TextView nativeTitle;
 String computerName;
 SurfaceView videoView;
 volatile SSLSocket videoSocket;
 final CountDownLatch surfaceReady=new CountDownLatch(1);
 public void onCreate(Bundle b){super.onCreate(b);Home.english=Home.isEnglish(this);failureMessage=T("Oturum kurulmadan bağlantı kapandı. Windows paylaşımını ve cihaz iznini kontrol et.","The connection closed before a session started. Check Windows sharing and device authorization.");host=getIntent().getStringExtra("host");pin=getIntent().getStringExtra("pin");
   android.content.SharedPreferences settings=getSharedPreferences("swotayle_ui",0);
   lockEnabled=settings.getBoolean("app_lock",false);
   if(lockEnabled&&b!=null){lockExit();return;}watchNetwork();
   if(settings.getBoolean("private_screen",false)||lockEnabled)getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
   lightTheme=settings.getInt("theme",0)==1;
   resetIdle();
   if(lightTheme){
     getWindow().setStatusBarColor(0xffedf5fc);getWindow().setNavigationBarColor(0xffedf5fc);
     if(android.os.Build.VERSION.SDK_INT>=30)getWindow().getInsetsController().setSystemBarsAppearance(24,24);
     else getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
   }
   computerName=getIntent().getStringExtra("computerName");
   if(computerName==null)computerName=T("Windows bilgisayar","Windows computer");
   videoMode=getIntent().getBooleanExtra("video",false);
   if(videoMode||getIntent().getBooleanExtra("native",false)){
     openNative();
     new Thread(new Runnable(){public void run(){connect();}},"NexRemoteNative").start();
     return;
   }
   web=new WebView(this);Home.applyInsets(web,0,0,0,0);setContentView(web);web.getSettings().setJavaScriptEnabled(true);web.getSettings().setAllowFileAccess(false);web.getSettings().setAllowContentAccess(false);
   web.setWebViewClient(new WebViewClient(){
     public boolean shouldOverrideUrlLoading(WebView w,WebResourceRequest r){return true;}
     public WebResourceResponse shouldInterceptRequest(WebView w,WebResourceRequest r){
       String p=r.getUrl().getPath();try{if(!"https".equals(r.getUrl().getScheme())||!"desk.invalid".equals(r.getUrl().getHost())||p.contains(".."))throw new IOException();
         return new WebResourceResponse(p.endsWith(".js")?"text/javascript":"text/html","UTF-8",getAssets().open(p.substring(1)));
       }catch(Exception e){return new WebResourceResponse("text/plain","UTF-8",new ByteArrayInputStream(new byte[0]));}}
   });web.addJavascriptInterface(new Bridge(),"DeskHost");web.loadUrl("https://desk.invalid/index.html?theme="+(lightTheme?"light":"dark")+"&lang="+(Home.english?"en":"tr"));
 }
 interface InputAction{void send(NativeRfb rfb)throws IOException;}
 void nativeInput(final InputAction action){
   final NativeRfb rfb=nativeRfb;
   if(!desktopReady||rfb==null||ending)return;
   try {
     writer.execute(new Runnable(){public void run(){
       try{action.send(rfb);}catch(IOException e){try{sock.close();}catch(IOException ignored){}}
     }});
   }catch(RejectedExecutionException e){try{sock.close();}catch(IOException ignored){}}
 }
 void openNative(){
   LinearLayout layout=new LinearLayout(this);layout.setOrientation(LinearLayout.VERTICAL);
   Home.applyInsets(layout,0,0,0,0);layout.setBackgroundColor(lightTheme?0xffedf5fc:0xff050b18);setContentView(layout);
   TextView title=new TextView(this);title.setText(computerName+T("\nBağlanıyor…","\nConnecting…"));
   title.setTextColor(lightTheme?0xff0b1628:0xfff1f5f9);title.setTypeface(android.graphics.Typeface.DEFAULT,1);
   title.setPadding(Home.dp(this,12),Home.dp(this,7),Home.dp(this,12),Home.dp(this,3));layout.addView(title);
   nativeTitle=title;
   HorizontalScrollView header=new HorizontalScrollView(this);layout.addView(header);
   LinearLayout bar=new LinearLayout(this);bar.setBackgroundColor(lightTheme?0xffdcebf7:0xff0b1628);header.addView(bar);
   final ToggleButton right=new ToggleButton(this);right.setTextOn(T("Sağ tık açık","Right click on"));right.setTextOff(T("Sağ tık","Right click"));right.setText(T("Sağ tık","Right click"));bar.addView(right);
   Button stop=new Button(this);stop.setText(T("Kes","Disconnect"));bar.addView(stop);stop.setOnClickListener(v->userExit());
   Button full=new Button(this);full.setText(T("Tam ekran","Fullscreen"));bar.addView(full);
   nativeScreen=new NativeRfb.Screen(this);
   if(videoMode){
     FrameLayout stage=new FrameLayout(this);layout.addView(stage,new LinearLayout.LayoutParams(-1,0,1));
     videoView=new SurfaceView(this);
     videoView.getHolder().addCallback(new SurfaceHolder.Callback(){
       public void surfaceCreated(SurfaceHolder h){surfaceReady.countDown();}
       public void surfaceChanged(SurfaceHolder h,int f,int w,int height){}
       public void surfaceDestroyed(SurfaceHolder h){try{if(videoSocket!=null)videoSocket.close();}catch(IOException ignored){}}
     });
     stage.addView(videoView,new FrameLayout.LayoutParams(-1,-1,Gravity.CENTER));
     nativeScreen.videoOnly=true;
     stage.addView(nativeScreen,new FrameLayout.LayoutParams(-1,-1));
     stage.addOnLayoutChangeListener((v,left,top,rightEdge,bottom,ol,ot,or,ob)->fitVideo());
   }else layout.addView(nativeScreen,new LinearLayout.LayoutParams(-1,0,1));
   final ScaleGestureDetector scaling=new ScaleGestureDetector(this,new ScaleGestureDetector.SimpleOnScaleGestureListener(){
     float x,y;
     @Override public boolean onScaleBegin(ScaleGestureDetector d){x=d.getFocusX();y=d.getFocusY();return true;}
     @Override public boolean onScale(ScaleGestureDetector d){
       float nextX=d.getFocusX(),nextY=d.getFocusY();
       nativeScreen.magnify(d.getScaleFactor(),nextX-x,nextY-y);
       if(videoMode)fitVideo();
       x=nextX;y=nextY;return true;
     }
   });
   final int slop=ViewConfiguration.get(this).getScaledTouchSlop();
   final Point[] cursor={null};
   nativeScreen.setOnTouchListener(new View.OnTouchListener(){
     Point first,last;int mask;float downX,downY;boolean dragging,multi;
     public boolean onTouch(View v,MotionEvent e){
       if(!desktopReady)return true;
       scaling.onTouchEvent(e);
       final Point at=nativeScreen.point(e.getX(),e.getY());
       switch(e.getActionMasked()){
         case MotionEvent.ACTION_DOWN:
           first=last=at;downX=e.getX();downY=e.getY();mask=right.isChecked()?4:1;dragging=false;multi=false;
           break;
         case MotionEvent.ACTION_POINTER_DOWN:
           if(dragging&&last!=null){final Point end=last;nativeInput(r->r.pointer(end.x,end.y,0));}
           dragging=false;multi=true;
           break;
         case MotionEvent.ACTION_MOVE:
           if(multi||first==null||at==null)break;
           if(!dragging && Math.hypot(e.getX()-downX,e.getY()-downY)>slop){
             final Point start=first;final int down=mask;
             nativeInput(r->r.pointer(start.x,start.y,down));dragging=true;
           }
           if(dragging){last=at;final int move=mask;nativeInput(r->r.pointer(at.x,at.y,move));}
           break;
         case MotionEvent.ACTION_UP:
         case MotionEvent.ACTION_CANCEL:
           final Point end=at==null?last:at;
           if(!multi&&first!=null&&end!=null){
             cursor[0]=end;
             if(dragging)nativeInput(r->r.pointer(end.x,end.y,0));
             else if(e.getActionMasked()==MotionEvent.ACTION_UP){
               final int click=(e.getEventTime()-e.getDownTime()>=500)?4:mask;
               nativeInput(r->{r.pointer(end.x,end.y,click);r.pointer(end.x,end.y,0);});
             }
           }
           first=last=null;dragging=false;right.setChecked(false);
           break;
       }
       return true;
     }
   });
   LinearLayout keys=new LinearLayout(this);layout.addView(keys);
   EditText text=new EditText(this);text.setSingleLine();text.setHint(T("PC’ye yaz","Type on PC"));
   keys.addView(text,new LinearLayout.LayoutParams(0,-2,1));
   Button send=new Button(this);send.setText(T("Gönder","Send"));keys.addView(send);
   send.setOnClickListener(v->{
     final String value=text.getText().toString();
     if(value.length()>2048){Toast.makeText(this,T("Metin en fazla 2048 karakter olabilir.","Text must be 2,048 characters or fewer."),Toast.LENGTH_SHORT).show();return;}
     nativeInput(r->{for(int i=0;i<value.length();){int cp=value.codePointAt(i);r.key(cp<=255?cp:0x1000000+cp);i+=Character.charCount(cp);}});
     text.setText("");
   });
   Button enter=new Button(this);enter.setText("Enter");keys.addView(enter);enter.setOnClickListener(v->nativeInput(r->r.key(0xff0d)));
   HorizontalScrollView overflow=new HorizontalScrollView(this);layout.addView(overflow);
   LinearLayout tools=new LinearLayout(this);overflow.addView(tools);
   String[] names={"⌫","Delete","Tab","Esc","←","↑","→","↓","Ctrl","Alt","Shift","Win"};
   int[] symbols={0xff08,0xffff,0xff09,0xff1b,0xff51,0xff52,0xff53,0xff54,0xffe3,0xffe9,0xffe1,0xffeb};
   for(int i=0;i<names.length;i++){final int symbol=symbols[i];tool(tools,names[i],()->nativeInput(r->r.key(symbol)));}
   for(char c:new char[]{'c','v','z'}){final int symbol=c;tool(tools,"Ctrl+"+Character.toUpperCase(c),()->nativeInput(r->r.chord(0xffe3,symbol)));}
   String[] arrows={T("Kaydır ↑","Scroll ↑"),T("Kaydır ↓","Scroll ↓"),T("Kaydır ←","Scroll ←"),T("Kaydır →","Scroll →")};
   for(int i=0;i<arrows.length;i++){final int wheel=8<<i;tool(tools,arrows[i],()->{
     final Point p=cursor[0];if(p!=null)nativeInput(r->{r.pointer(p.x,p.y,wheel);r.pointer(p.x,p.y,0);});
   });}
   Button panel=new Button(this);panel.setText(T("Kontroller","Controls"));bar.addView(panel);
   panel.setOnClickListener(v->{int visibility=keys.getVisibility()==View.VISIBLE?View.GONE:View.VISIBLE;keys.setVisibility(visibility);overflow.setVisibility(visibility);});
   boolean[] fullState={false,false};
   full.setOnClickListener(v->{
     fullState[0]=!fullState[0];
     if(fullState[0])fullState[1]=keys.getVisibility()==View.VISIBLE;
     getWindow().getDecorView().setSystemUiVisibility(fullState[0]?5894:0);
     title.setVisibility(fullState[0]?View.GONE:View.VISIBLE);
     right.setVisibility(fullState[0]?View.GONE:View.VISIBLE);
     panel.setVisibility(fullState[0]?View.GONE:View.VISIBLE);
     int controls=!fullState[0]&&fullState[1]?View.VISIBLE:View.GONE;
     keys.setVisibility(controls);overflow.setVisibility(controls);
     full.setText(fullState[0]?T("Tam ekrandan çık","Exit fullscreen"):T("Tam ekran","Fullscreen"));
   });
   skin(bar);skin(keys);skin(tools);
   text.setTextColor(lightTheme?0xff0b1628:0xfff1f5f9);text.setHintTextColor(lightTheme?0xff405772:0xff94a3b8);
   stop.setBackground(Home.shape(0xffa51f33,Home.dp(this,10)));
 }
 void skin(LinearLayout row){
   for(int i=0;i<row.getChildCount();i++){
     View v=row.getChildAt(i);if(!(v instanceof Button))continue;
     Button b=(Button)v;b.setAllCaps(false);b.setTextSize(13);b.setMinWidth(0);b.setMinimumWidth(0);
     b.setPadding(Home.dp(this,11),0,Home.dp(this,11),0);b.setTextColor(0xfff1f5f9);
     android.graphics.drawable.StateListDrawable colors=new android.graphics.drawable.StateListDrawable();
     colors.addState(new int[]{android.R.attr.state_checked},Home.shape(0xff0074c7,Home.dp(this,10)));
     colors.addState(new int[]{android.R.attr.state_pressed},Home.shape(0xff1764a2,Home.dp(this,10)));
     colors.addState(new int[]{},Home.shape(0xff11233b,Home.dp(this,10)));b.setBackground(colors);
     android.view.ViewGroup.MarginLayoutParams p=(android.view.ViewGroup.MarginLayoutParams)b.getLayoutParams();p.setMargins(3,3,3,3);
   }
 }
 void fitVideo(){
   NativeRfb r=nativeRfb;
   if(!videoMode||r==null||videoView==null)return;
   int w=nativeScreen.getWidth(),h=nativeScreen.getHeight();
   if(w<1||h<1)return;
   float scale=Math.min((float)w/r.width(),(float)h/r.height());
   FrameLayout.LayoutParams p=(FrameLayout.LayoutParams)videoView.getLayoutParams();
   int vw=(int)(r.width()*scale),vh=(int)(r.height()*scale);
   if(p.width!=vw||p.height!=vh){p.width=vw;p.height=vh;videoView.setLayoutParams(p);}
   android.graphics.RectF image=nativeScreen.imageBounds();
   if(vw>0&&vh>0&&image.width()>0){
     videoView.setScaleX(image.width()/vw);videoView.setScaleY(image.height()/vh);
     videoView.setTranslationX(image.centerX()-w/2f);videoView.setTranslationY(image.centerY()-h/2f);
   }
 }
 void tool(LinearLayout row,String label,final Runnable action){
   Button b=new Button(this);b.setText(label);row.addView(b);b.setOnClickListener(v->action.run());
 }
 void eval(final String js)throws Exception{final CountDownLatch done=new CountDownLatch(1);runOnUiThread(new Runnable(){public void run(){if(ending){done.countDown();return;}web.evaluateJavascript(js,new ValueCallback<String>(){public void onReceiveValue(String s){done.countDown();}});}});if(!done.await(8,TimeUnit.SECONDS))throw new IOException();}
 static final class FramePacket {
   final byte[] data;
   final long arrived=android.os.SystemClock.elapsedRealtimeNanos();
   FramePacket(byte[] data){this.data=data;}
 }
 class Bridge{
   @JavascriptInterface public void metrics(double processing,double draw,int frames,double interval){
     if(processing>=0 && draw>=0 && frames>=0 && interval>=0)
       android.util.Log.d("NexRemoteR9","js_ms="+processing+" draw_ms="+draw+" frames="+frames+" interval_ms="+interval);
   }
   boolean started;
   @JavascriptInterface public synchronized void start(){if(started)return;started=true;new Thread(new Runnable(){public void run(){connect();}}).start();}
   @JavascriptInterface public void write(final String bytes){if(bytes==null||bytes.length()>65536||ending)return;try{writer.execute(new Runnable(){public void run(){try{sock.getOutputStream().write(Base64.decode(bytes,Base64.DEFAULT));}catch(Exception e){close();}}});}catch(RejectedExecutionException e){close();}}
   @JavascriptInterface public void disconnected(){runOnUiThread(()->{if(!isFinishing()){setResult(RESULT_CANCELED,new android.content.Intent().putExtra("message",T("RFB bağlantısı kapandı.","The RFB connection closed.")).putExtra("retryNetwork",!identityRejected&&(networkLost||localOffline())));finish();}});}
   @JavascriptInterface public void close(){runOnUiThread(()->userExit());}
   @JavascriptInterface public void ready(){desktopReady=true;getSharedPreferences("pcs",0).edit().putString(host,pin).apply();}
   @JavascriptInterface public void full(){runOnUiThread(new Runnable(){public void run(){getWindow().getDecorView().setSystemUiVisibility(5894);}});}
 }
 // Preserve byte order while combining TLS records into fewer WebView calls.
 void forward(BlockingQueue<FramePacket> packets){
   try {
     long measuredAt=android.os.SystemClock.elapsedRealtime();int count=0;double queueMs=0,bridgeMs=0;
     while(!ending){
       FramePacket first=packets.take();
       if(first.data.length==0)return;
       ByteArrayOutputStream batch=new ByteArrayOutputStream(262144);
       batch.write(first.data);
       boolean eof=false;
       long until=android.os.SystemClock.elapsedRealtime()+4;
       while(batch.size()<229376){
         long remaining=until-android.os.SystemClock.elapsedRealtime();
         if(remaining<=0)break;
         FramePacket more=packets.poll(remaining,TimeUnit.MILLISECONDS);
         if(more==null)break;
         if(more.data.length==0){eof=true;break;}
         batch.write(more.data);
       }
       long before=android.os.SystemClock.elapsedRealtimeNanos();
       eval("receive('"+Base64.encodeToString(batch.toByteArray(),Base64.NO_WRAP)+"')");
       queueMs+=(before-first.arrived)/1e6;
       bridgeMs+=(android.os.SystemClock.elapsedRealtimeNanos()-before)/1e6;
       count++;
       long now=android.os.SystemClock.elapsedRealtime();
       if(now-measuredAt>=5000){
         android.util.Log.d("NexRemoteR9","queue_ms="+queueMs/count+" bridge_ms="+bridgeMs/count+" batches="+count);
         measuredAt=now;count=0;queueMs=0;bridgeMs=0;
       }
       if(eof)return;
     }
   } catch(InterruptedException e){Thread.currentThread().interrupt();}
   catch(Exception e){android.util.Log.w("NexRemoteTLS","Görüntü aktarımı kesildi");try{if(sock!=null)sock.close();}catch(IOException ignored){}}
 }
 static void verifyPc(X509Certificate certificate,String expectedPin)throws Exception{
   certificate.checkValidity();
   if(!Home.pin(certificate).equals(expectedPin))throw new java.security.cert.CertificateException(T("PC kodu uyuşmuyor","PC code does not match"));
 }
 private static void configureTls(SSLSocket socket){
   boolean modern=java.util.Arrays.asList(socket.getSupportedProtocols()).contains("TLSv1.3");
   socket.setEnabledProtocols(modern?new String[]{"TLSv1.3","TLSv1.2"}:new String[]{"TLSv1.2"});
   java.util.List<String> allowed=new java.util.ArrayList<>(java.util.Arrays.asList(
     "TLS_ECDHE_RSA_WITH_AES_128_GCM_SHA256",
     "TLS_ECDHE_RSA_WITH_AES_256_GCM_SHA384", "TLS_AES_128_GCM_SHA256","TLS_AES_256_GCM_SHA384","TLS_CHACHA20_POLY1305_SHA256"
   ));
   allowed.retainAll(java.util.Arrays.asList(socket.getSupportedCipherSuites()));
   socket.setEnabledCipherSuites(allowed.toArray(new String[0]));
 }
 private String failureMessage;
 private boolean localOffline(){
   android.net.ConnectivityManager cm=(android.net.ConnectivityManager)getSystemService(CONNECTIVITY_SERVICE);
   return cm!=null&&cm.getActiveNetwork()==null;
 }
 private android.net.ConnectivityManager networkManager;
 private android.net.ConnectivityManager.NetworkCallback networkWatch;
 private volatile boolean networkLost;
 private void watchNetwork(){
   networkManager=(android.net.ConnectivityManager)getSystemService(CONNECTIVITY_SERVICE);
   if(networkManager==null)return;
   final android.net.Network initial=networkManager.getActiveNetwork();
   if(initial==null)return;
   networkWatch=new android.net.ConnectivityManager.NetworkCallback(){
     private void endOldPath(){
       if(ending||networkLost)return;
       networkLost=true;
       try{if(sock!=null)sock.close();}catch(IOException ignored){}
       try{if(videoSocket!=null)videoSocket.close();}catch(IOException ignored){}
     }
     @Override public void onLost(android.net.Network lost){
       if(initial.equals(lost))endOldPath();
     }
     @Override public void onAvailable(android.net.Network available){
       if(!initial.equals(available))endOldPath();
     }
   };
   try{networkManager.registerDefaultNetworkCallback(networkWatch);}catch(RuntimeException unavailable){networkWatch=null;Home.record(this,"network_monitor_unavailable");}
 }
 void connect(){boolean retry=false;try{
    Home.record(this,"connect_start");
    final KeyStore ks=Home.keys();
    X509ExtendedKeyManager km=new X509ExtendedKeyManager(){
      public String[] getClientAliases(String s,Principal[] p){return new String[]{Home.KEY};}
      public String chooseClientAlias(String[] s,Principal[] p,Socket sock){return Home.KEY;}
      public String[] getServerAliases(String s,Principal[] p){return null;}
      public String chooseServerAlias(String s,Principal[] p,Socket sock){return null;}
      public PrivateKey getPrivateKey(String s){try{return (PrivateKey)ks.getKey(Home.KEY,null);}catch(Exception e){return null;}}
      public X509Certificate[] getCertificateChain(String s){try{return new X509Certificate[]{(X509Certificate)ks.getCertificate(Home.KEY)};}catch(Exception e){return null;}}
    };
    X509TrustManager tm=new X509TrustManager(){
      public X509Certificate[] getAcceptedIssuers(){return new X509Certificate[0];}
      public void checkClientTrusted(X509Certificate[] c,String a)throws java.security.cert.CertificateException{throw new java.security.cert.CertificateException();}
      public void checkServerTrusted(X509Certificate[] c,String a)throws java.security.cert.CertificateException{try{verifyPc(c[0],pin);}catch(Exception e){identityRejected=true;throw new java.security.cert.CertificateException(T("PC kodu uyuşmuyor","PC code does not match"));}}
    };
    SSLContext ctx=SSLContext.getInstance("TLS");ctx.init(new KeyManager[]{km},new TrustManager[]{tm},null);
    sock=(SSLSocket)ctx.getSocketFactory().createSocket();if(ending)return;if(networkLost)throw new SocketException();sock.setKeepAlive(true);sock.setTcpNoDelay(true);configureTls(sock);long before=android.os.SystemClock.elapsedRealtime();sock.connect(new InetSocketAddress(host,54612),8000);long tcpMs=android.os.SystemClock.elapsedRealtime()-before;sock.setSoTimeout(12000);sock.startHandshake();sock.setSoTimeout(0);
    if(nativeScreen!=null){
      NativeRfb rfb=new NativeRfb(sock,nativeScreen);
      sock.setSoTimeout(12000);rfb.handshake();sock.setSoTimeout(0);
      nativeRfb=rfb;desktopReady=true;Home.record(this,"authorized_control_ready");
      runOnUiThread(()->nativeTitle.setText(computerName+"\n"+(videoMode?T("H.264 deneniyor","Trying H.264"):T("Bağlı · RFB","Connected · RFB"))+" · "+rfb.width()+"×"+rfb.height()));
      getSharedPreferences("pcs",0).edit().putString(host,pin).apply();
      if(videoMode){
        try{
          runOnUiThread(()->fitVideo());
          if(!surfaceReady.await(8,TimeUnit.SECONDS)||ending)throw new IOException("Surface hazır değil");
          try(SSLSocket v=(SSLSocket)ctx.getSocketFactory().createSocket()){
            videoSocket=v;
            v.setTcpNoDelay(true);configureTls(v);
            v.connect(new InetSocketAddress(host,54613),4000);v.setSoTimeout(8000);v.startHandshake();
            Home.record(this,"video_tls_ready");new LiveAvc(v).run(videoView.getHolder().getSurface(),rfb.width()/2*2,rfb.height()/2*2,
              (decoded,presented,kbps)->runOnUiThread(()->{if(!ending&&videoMode)nativeTitle.setText(computerName+"\nH.264 · "+(rfb.width()/2*2)+"×"+(rfb.height()/2*2)+" · "+String.format((Home.english?java.util.Locale.ENGLISH:java.util.Locale.forLanguageTag("tr")),T("%.1f FPS sunum · %.1f FPS çözme · %.0f kb/sn","%.1f FPS presented · %.1f FPS decoded · %.0f kb/s"),presented,decoded,kbps));}));
          }finally{videoSocket=null;}
        }catch(Exception videoFailure){
          if(identityRejected||ending)throw videoFailure;
          Home.record(this,"video_fallback_rfb="+videoFailure.getClass().getSimpleName());
        }
        if(ending||identityRejected)return;
        // The original authenticated connection stays open. No credentials or input are replayed.
        videoMode=false;
        runOnUiThread(()->{
          if(ending)return;
          videoView.setVisibility(View.GONE);
          nativeScreen.videoOnly=false;
          nativeTitle.setText(computerName+T("\nYerel RFB · ","\nNative RFB · ")+rfb.width()+"×"+rfb.height());
        });
      }
      try {
        rfb.run();
        Home.record(this,"rfb_reader_returned");
      } catch (IOException error) {
        Home.record(this,"rfb_io="+rfbFailureCode(error));
        throw error;
      }
      return;
    }
    eval("connected("+tcpMs+")");
    final BlockingQueue<FramePacket> packets=new ArrayBlockingQueue<FramePacket>(32);
    Thread decoder=new Thread(new Runnable(){public void run(){forward(packets);}},"NexRemoteFrames");
    decoder.start();
    try {
      byte[] buf=new byte[32768];int n;
      while(!ending && (n=sock.getInputStream().read(buf))!=-1){
        if(!packets.offer(new FramePacket(java.util.Arrays.copyOf(buf,n)),8,TimeUnit.SECONDS))throw new IOException("Görüntü kuyruğu yanıt vermedi");
      }
      if(packets.offer(new FramePacket(new byte[0]),2,TimeUnit.SECONDS))decoder.join(2000);
    } finally {decoder.interrupt();}
 }catch(Exception e){
    if(identityRejected)failureMessage=T("Bilgisayar sertifikası doğrulanamadı. Windows panelindeki kodu karşılaştır.","The computer certificate could not be verified. Compare the code in the Windows panel.");
    else if(networkLost||localOffline()){failureMessage=T("Telefonun ağ bağlantısı kesildi.","The phone lost its network connection.");retry=true;}
    else if(e instanceof java.net.SocketTimeoutException)failureMessage=T("Bilgisayar zamanında yanıt vermedi.","The computer did not respond in time.");
    else if(e instanceof java.net.ConnectException)failureMessage=T("Bağlantı açılamadı. Bilgisayarın erişilebilirliğini ve Windows paylaşımını kontrol et.","Could not connect. Check that the computer is reachable and sharing is on.");
    else if(e instanceof javax.net.ssl.SSLException)failureMessage=T("Şifreli bağlantı kurulamadı.","Could not establish an encrypted connection.");
    else if(desktopReady)failureMessage=T("Açık uzak masaüstü bağlantısı kesildi.","The remote desktop session disconnected.");
    Home.record(this,"failure="+e.getClass().getSimpleName());
 }finally{
    try{if(sock!=null)sock.close();}catch(Exception ignored){}
    final boolean networkRetry=(retry||networkLost)&&!identityRejected;if(networkRetry)failureMessage=T("Telefonun ağ bağlantısı kesildi.","The phone lost its network connection.");Home.record(this,networkRetry?"network_lost":"control_ended");
    if(!ending)runOnUiThread(()->{
      if(isFinishing())return;
      setResult(RESULT_CANCELED,new android.content.Intent().putExtra("message",failureMessage).putExtra("retryNetwork",networkRetry));
      finish();
    });
 }}
 private static String rfbFailureCode(IOException error) {
   if(error instanceof EOFException)return "eof";
   if(error instanceof SocketTimeoutException)return "socket_timeout";
   if(error instanceof SocketException)return "socket_error";
   String message=error.getMessage();
   if(message==null)return "other_io";
   switch(message){
     case "Desteklenmeyen RFB mesajı": return "message_type";
     case "RFB veri bütçesi aşıldı": return "update_bytes";
     case "Geçersiz RFB bölgesi": return "rectangle_geometry_or_budget";
     case "Desteklenmeyen RFB kodlaması": return "encoding";
     case "Geçersiz Zlib bölge boyutu": return "zlib_size";
     case "Eksik Zlib piksel verisi": return "zlib_short";
     case "Beklenmeyen Zlib piksel verisi": return "zlib_extra";
     case "Geçersiz Zlib akışı": return "zlib_stream";
     case "Geçersiz Hextile": return "hextile_flags";
     case "Geçersiz Hextile alt bölgesi": return "hextile_geometry";
     default: return "other_io";
   }
 }
 public void onDestroy(){idle.removeCallbacks(idleDisconnect);ending=true;if(networkWatch!=null)networkManager.unregisterNetworkCallback(networkWatch);writer.shutdownNow();try{if(videoSocket!=null)videoSocket.close();}catch(IOException ignored){}try{if(sock!=null)sock.close();}catch(Exception e){}if(web!=null){web.removeJavascriptInterface("DeskHost");web.destroy();}super.onDestroy();}
}















