package tr.nexremote.desk;
import android.app.*;
import android.content.*;
import android.os.Bundle;
import android.security.keystore.*;
import android.view.View;
import android.widget.*;
import java.security.*;
import java.security.cert.Certificate;
import java.util.*;

public class Home extends Activity {
 static final String KEY="NexRemotePhoneEC";
 static KeyStore keys() throws Exception {
    KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);
    if(!ks.containsAlias(KEY)){
       KeyPairGenerator gen=KeyPairGenerator.getInstance("EC","AndroidKeyStore");
       gen.initialize(new KeyGenParameterSpec.Builder(KEY,KeyProperties.PURPOSE_SIGN|KeyProperties.PURPOSE_VERIFY)
        .setAlgorithmParameterSpec(new java.security.spec.ECGenParameterSpec("secp256r1")).setDigests(KeyProperties.DIGEST_NONE,"SHA-256","SHA-384","SHA-512").build());
       gen.generateKeyPair();ks.load(null);
    }
    Key deviceKey=ks.getKey(KEY,null);
    if(!(deviceKey instanceof PrivateKey)||deviceKey.getFormat()!=null)
       throw new KeyStoreException("Telefon anahtarı güvenli depoda kullanılamıyor.");
    return ks;
 }
 static synchronized void record(Context context,String category){
   android.util.Log.i("SwotayleSession",category);
   java.io.File file=new java.io.File(context.getFilesDir(),"session.log");
   try(java.io.FileOutputStream out=new java.io.FileOutputStream(file,file.length()<65536)){
     out.write((System.currentTimeMillis()+" "+category+"\n").getBytes(java.nio.charset.StandardCharsets.UTF_8));
   }catch(java.io.IOException ignored){}
 }
 static String pin(Certificate c)throws Exception{StringBuilder s=new StringBuilder();for(byte b:MessageDigest.getInstance("SHA-256").digest(c.getEncoded()))s.append(String.format(Locale.ROOT,"%02X",b));return s.substring(0,24);}
 static void applyInsets(View view,final int left,final int top,final int right,final int bottom){
   if(android.os.Build.VERSION.SDK_INT<35)return;
   view.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener(){
     public android.view.WindowInsets onApplyWindowInsets(View v,android.view.WindowInsets insets){
       android.graphics.Insets margins=insets.getInsets(android.view.WindowInsets.Type.systemBars()|android.view.WindowInsets.Type.displayCutout()|android.view.WindowInsets.Type.ime());
       v.setPadding(left+margins.left,top+margins.top,right+margins.right,bottom+margins.bottom);
       return insets;
     }
   });
 }
 private LinearLayout content, tabs;
 private android.content.SharedPreferences settings, computers;
 private TextView notice;
 private int tab;
 private String message="", pendingName="";
 private String pendingHost="";
 private boolean connecting, unlocked, authenticating;
 static final long IDLE_LOCK_MS=5*60*1000L;
 private final android.os.Handler idle=new android.os.Handler(android.os.Looper.getMainLooper());
 private final Runnable lock=()->{unlocked=false;render();};
 private android.os.CancellationSignal prompt;
 boolean requiresAuth(){return settings.getBoolean("app_lock",false)&&!unlocked;}
 @Override protected void onResume(){super.onResume();if(requiresAuth())render();else resetIdle();}
 @Override protected void onStop(){super.onStop();idle.removeCallbacks(networkRetry);idle.removeCallbacks(lock);unlocked=false;}
 @Override protected void onDestroy(){idle.removeCallbacks(lock);if(prompt!=null)prompt.cancel();super.onDestroy();}
 @Override public void onUserInteraction(){super.onUserInteraction();resetIdle();}
 private void resetIdle(){
   idle.removeCallbacks(lock);
   if(unlocked&&settings.getBoolean("app_lock",false))idle.postDelayed(lock,IDLE_LOCK_MS);
 }
 private void unlock(){
   if(authenticating)return;
   KeyguardManager guard=(KeyguardManager)getSystemService(KEYGUARD_SERVICE);
   if(!guard.isDeviceSecure()){
     Toast.makeText(this,T("Android ayarlarından güvenli ekran kilidi oluştur.","Set a secure screen lock in Android settings."),Toast.LENGTH_LONG).show();
     return;
   }
   authenticating=true;
   if(android.os.Build.VERSION.SDK_INT>=30){
     prompt=new android.os.CancellationSignal();
     new android.hardware.biometrics.BiometricPrompt.Builder(this)
       .setTitle(T("Swotayle kilidini aç","Unlock Swotayle"))
       .setAllowedAuthenticators(android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_STRONG
           |android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL)
       .build().authenticate(prompt,getMainExecutor(),new android.hardware.biometrics.BiometricPrompt.AuthenticationCallback(){
         @Override public void onAuthenticationSucceeded(android.hardware.biometrics.BiometricPrompt.AuthenticationResult result){finishUnlock(true);}
         @Override public void onAuthenticationError(int error,CharSequence message){finishUnlock(false);}
       });
   }else{
     Intent confirmation=guard.createConfirmDeviceCredentialIntent(T("Swotayle kilidini aç","Unlock Swotayle"),T("Telefonunun ekran kilidini doğrula.","Verify your phone's screen lock."));
     if(confirmation!=null)startActivityForResult(confirmation,72);
     else finishUnlock(false);
   }
 }
 private void finishUnlock(boolean success){
   authenticating=false;prompt=null;
   if(isFinishing()||isDestroyed())return;
   unlocked=success;resetIdle();render();
 }
 private int base, text, muted, card;
 static final int BLUE=0xff008cff, CYAN=0xff00d9ff;
 static int dp(Context c,int value){return Math.round(c.getResources().getDisplayMetrics().density*value);}
 int dp(int value){return dp(this,value);}
 static android.graphics.drawable.GradientDrawable shape(int color,int radius){
   android.graphics.drawable.GradientDrawable d=new android.graphics.drawable.GradientDrawable();d.setColor(color);d.setCornerRadius(radius);return d;
 }
 LinearLayout column(){LinearLayout v=new LinearLayout(this);v.setOrientation(1);return v;}
 TextView label(LinearLayout parent,String value,int size,int color){
   TextView v=new TextView(this);v.setText(value);v.setTextColor(color);v.setTextSize(size);v.setPadding(0,dp(5),0,dp(7));parent.addView(v);return v;
 }
 TextView title(LinearLayout parent,String value,int size){TextView v=label(parent,value,size,text);v.setTypeface(android.graphics.Typeface.DEFAULT,1);return v;}
 TextView action(LinearLayout parent,String value,boolean primary,Runnable click){
   TextView v=new TextView(this);v.setText(value);v.setTextSize(15);v.setTypeface(android.graphics.Typeface.DEFAULT,1);
   v.setTextColor(primary?0xff00162c:text);v.setGravity(17);v.setPadding(dp(14),dp(11),dp(14),dp(11));
   v.setBackground(shape(primary?0xff43bdff:card,dp(13)));v.setMinHeight(dp(44));v.setFocusable(true);v.setOnClickListener(w->click.run());
   LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(9);parent.addView(v,p);return v;
 }
 LinearLayout panel(){
   LinearLayout v=column();v.setPadding(dp(16),dp(14),dp(16),dp(16));v.setBackground(shape(card,dp(20)));
   LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(14);content.addView(v,p);return v;
 }
 EditText field(LinearLayout parent,String hint){
   EditText v=new EditText(this);v.setTextColor(text);v.setHintTextColor(muted);v.setSingleLine();v.setHint(hint);v.setTextSize(16);
   v.setPadding(dp(12),dp(10),dp(12),dp(10));v.setBackground(shape(base,dp(12)));
   LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(10);parent.addView(v,p);return v;
 }
 void show(int page){tab=page;render();}
 static boolean english;
 static String T(String tr, String en){return english ? en : tr;}
 static boolean isEnglish(android.content.Context context){
   return context.getSharedPreferences("swotayle_ui",0).getBoolean("english",false);
 }
 @Override public void onCreate(Bundle b){
   super.onCreate(b);english=isEnglish(this);settings=getSharedPreferences("swotayle_ui",0);computers=getSharedPreferences("pcs",0);
   if(b!=null){tab=b.getInt("tab");pendingHost=b.getString("host","");connecting=b.getBoolean("connecting");}
   render();
 }
 @Override protected void onSaveInstanceState(Bundle out){super.onSaveInstanceState(out);out.putInt("tab",tab);out.putString("host",pendingHost);out.putBoolean("connecting",connecting);}
 void setLanguage(boolean selected){
   settings.edit().putBoolean("english",selected).apply();
   english=selected;
   message="";
   render();
 }
 void render(){
   if(settings.getBoolean("private_screen",false)||settings.getBoolean("app_lock",false))getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
   else getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
   int theme=settings.getInt("theme",0);
   boolean dark=theme!=1;
   base=dark?0xff050b18:0xffedf5fc;card=dark?0xff11233b:0xffffffff;text=dark?0xfff1f5f9:0xff0b1628;muted=dark?0xff94a3b8:0xff405772;
   getWindow().setStatusBarColor(base);getWindow().setNavigationBarColor(base);
   if(android.os.Build.VERSION.SDK_INT<35)getWindow().getDecorView().setSystemUiVisibility(dark?0:View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
   LinearLayout root=column();root.setBackgroundColor(base);applyInsets(root,0,0,0,0);
   ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
   content=column();content.setPadding(dp(22),dp(20),dp(22),dp(20));scroll.addView(content);
   brand(content);
   if(requiresAuth()){
     title(content,T("Uygulama kilitli","App locked"),30);
     action(content,T("Kimliğimi doğrula","Verify identity"),true,()->unlock());
     setContentView(root);return;
   }
   if(tab==0)computers();
   else if(tab==1)pair();
   else if(tab==2)preferences();
   else help();
   if(connecting){ProgressBar progress=new ProgressBar(this);content.addView(progress,new LinearLayout.LayoutParams(dp(24),dp(24)));label(content,T("Güvenli oturum açılıyor…","Opening a secure session…"),14,muted);}
   if(!message.isEmpty())notice=label(content,message,14,text);
   if(offerRetry&&computers.contains(pendingHost))action(content,T("Yeniden Dene","Retry"),true,()->launch(pendingHost,computers.getString(pendingHost,"")));
   tabs=new LinearLayout(this);tabs.setPadding(dp(9),dp(6),dp(9),dp(9));tabs.setBackgroundColor(dark?0xff0b1628:0xffdcebf7);root.addView(tabs);
   String[] names={T("▣  Bilgisayarlarım","▣  My Computers"),T("⊕  Eşleştir","⊕  Pair"),T("⚙  Ayarlar","⚙  Settings")};
   for(int i=0;i<3;i++){
     final int current=i;TextView item=new TextView(this);item.setText(names[i]);item.setTextColor(i==Math.min(tab,2)?(dark?CYAN:0xff07518e):muted);item.setTextSize(12);
     item.setGravity(17);item.setMinHeight(dp(49));item.setPadding(dp(3),0,dp(3),0);item.setFocusable(true);
     if(i==Math.min(tab,2))item.setBackground(shape(card,dp(12)));
     item.setContentDescription(names[i]+(i==Math.min(tab,2)?T(", seçili",", selected"):""));item.setOnClickListener(v->{message="";show(current);});tabs.addView(item,new LinearLayout.LayoutParams(0,-2,1));
   }
   setContentView(root);
   if(android.os.Build.VERSION.SDK_INT>=30)getWindow().getInsetsController().setSystemBarsAppearance(dark?0:24,24);
 }
 void brand(LinearLayout parent){
   LinearLayout row=new LinearLayout(this);row.setGravity(android.view.Gravity.CENTER_VERTICAL);parent.addView(row);
   ImageView logo=new ImageView(this);int id=getResources().getIdentifier("swotayle_mark","drawable",getPackageName());if(id!=0)logo.setImageResource(id);row.addView(logo,new LinearLayout.LayoutParams(dp(39),dp(39)));
   TextView name=title(row,"SWOTAYLE",17);name.setLetterSpacing(.17f);name.setPadding(dp(12),0,0,0);
 }
 String vpnStatus(){
   try{
     android.net.ConnectivityManager manager=(android.net.ConnectivityManager)getSystemService(CONNECTIVITY_SERVICE);
     for(android.net.Network n:manager.getAllNetworks()){
       android.net.NetworkCapabilities c=manager.getNetworkCapabilities(n);
       if(c!=null&&c.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN))return T("VPN etkin · Tailscale doğrulanmadı","VPN active · Tailscale not verified");
     }
     return T("Bu uygulama için görünür VPN yok","No VPN visible to this app");
   }catch(Exception e){return T("VPN durumu bilinmiyor","VPN status unknown");}
 }
 String name(String host){return settings.getString("name_"+host,T("Windows bilgisayar","Windows computer"));}
 void computers(){
   title(content,T("Bilgisayarlarım","My Computers"),32);label(content,T("Bilgisayarın, her an yanında.","Your computer, wherever you are."),16,muted);
   LinearLayout network=panel();title(network,T("Özel ağ","Private network"),16);label(network,vpnStatus(),14,muted);
   Map<String,?> entries=computers.getAll();
   if(entries.isEmpty()){LinearLayout empty=panel();title(empty,T("İlk bilgisayarını ekle","Add your first computer"),20);label(empty,T("Eşleştirme kodunu Windows panelinden al.","Get the pairing code from the Windows panel."),14,muted);}
   for(String host:new java.util.TreeSet<>(entries.keySet())){
     LinearLayout box=panel();title(box,"▣  "+name(host),21);label(box,host+T("  ·  Durum bilinmiyor","  ·  Status unknown"),14,muted);
     action(box,T("Bağlan  ↗","Connect  ↗"),true,()->launch(host,computers.getString(host,"")));
     action(box,T("Ayrıntılar ve düzenleme","Details and editing"),false,()->details(host));
   }
   action(content,T("+  Bilgisayar ekle","+  Add computer"),false,()->show(1));
 }
 void details(final String host){
   final EditText value=new EditText(this);value.setSingleLine();value.setText(name(host));
   new AlertDialog.Builder(this).setTitle(T("Bilgisayar ayrıntıları","Computer details")).setMessage(host).setView(value)
     .setPositiveButton(T("Kaydet","Save"),(d,w)->{String name=value.getText().toString().trim();if(!name.isEmpty())settings.edit().putString("name_"+host,name.substring(0,Math.min(40,name.length()))).apply();render();})
     .setNeutralButton(T("Kaldır","Remove"),(d,w)->new AlertDialog.Builder(this).setTitle(T("Bu telefondan kaldır?","Remove from this phone?"))
       .setMessage(T("Windows üzerindeki cihaz iznini Windows panelinden kaldırabilirsin.","To revoke this phone's access, use the Windows panel."))
       .setPositiveButton(T("Kaldır","Remove"),(dialog,which)->{computers.edit().remove(host).apply();settings.edit().remove("name_"+host).apply();render();})
       .setNegativeButton(T("Vazgeç","Cancel"),null).show()).setNegativeButton(T("Kapat","Close"),null).show();
 }
 void pair(){
   title(content,T("Bilgisayar eşleştir","Pair a computer"),30);label(content,T("İlk bağlantıyı Windows panelinde onayla.","Approve the first connection on Windows."),14,muted);
   LinearLayout guide=panel();title(guide,T("Üç adımda bağlan","Connect in three steps"),19);
   label(guide,T("1. Telefon ve bilgisayarı aynı Tailscale ağına bağla.","1. Connect both devices to the same Tailscale network."),14,muted);
   label(guide,T("2. Windows’ta paylaşımı ve ilk eşleştirmeyi aç.","2. Enable sharing and first-time pairing on Windows."),14,muted);
   label(guide,T("3. İki ekrandaki telefon kodunu karşılaştırıp PC’de onayla.","3. Compare the phone code on both screens and approve it on the PC."),14,muted);
   LinearLayout form=panel();
   EditText host=field(form,T("Tailscale IPv4 adresi","Tailscale IPv4 address"));host.setText(pendingHost);
   EditText pc=field(form,T("PC doğrulama kodu · 24 karakter","PC verification code · 24 characters"));pc.setInputType(0x91);
   action(form,T("PC kodunu yapıştır","Paste PC code"),false,()->{ClipboardManager pm=(ClipboardManager)getSystemService(CLIPBOARD_SERVICE);ClipData clip=pm.getPrimaryClip();if(clip!=null&&clip.getItemCount()>0)pc.setText(clip.getItemAt(0).coerceToText(this));});
   String phone;try{phone=pin(keys().getCertificate(KEY));}catch(Exception e){phone="";}
   final String code=phone;label(form,phone.isEmpty()?T("Telefon kimliği oluşturulamadı.","Could not create the phone identity."):T("Telefon kodu  ","Phone code  ")+phone,14,muted);
   if(!phone.isEmpty())action(form,T("Telefon kodunu kopyala","Copy phone code"),false,()->{((ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText(T("Swotayle telefon kodu","Swotayle phone code"),code));Toast.makeText(this,T("Telefon kodu kopyalandı.","Phone code copied."),Toast.LENGTH_SHORT).show();});
   action(form,T("Eşleştir ve bağlan  ↗","Pair and connect  ↗"),true,()->launch(host.getText().toString().trim(),pc.getText().toString().trim().toUpperCase(Locale.ROOT)));
 }
 void preferences(){
   title(content,T("Ayarlar","Settings"),32);
   LinearLayout language=panel();title(language,T("Dil","Language"),19);
   action(language,(english?"":"✓  ")+"Türkçe",false,()->setLanguage(false));
   action(language,(english?"✓  ":"")+"English",false,()->setLanguage(true));
   LinearLayout p=panel();title(p,T("Görünüm","Appearance"),19);
   String[] themes={T("Koyu tema","Dark theme"),T("Açık tema","Light theme")};
   for(int i=0;i<themes.length;i++){final int value=i;action(p,((settings.getInt("theme",0)==1?1:0)==i?"✓  ":"")+themes[i],false,()->{settings.edit().putInt("theme",value).apply();render();});}
   LinearLayout e=panel();title(e,T("Görüntü ve kontrol","Video and controls"),19);
   String[] modes={T("Otomatik · H.264 / yerel RFB","Auto · H.264 / native RFB"),T("Yerel RFB","Native RFB"),T("WebView · gelişmiş kontroller","WebView · advanced controls")};
   for(int i=0;i<modes.length;i++){final int value=i;action(e,(settings.getInt("engine",0)==i?"✓  ":"")+modes[i],false,()->{settings.edit().putInt("engine",value).apply();render();});}
   label(e,T("480p, 720p, 1080p ve FPS üst sınırını Windows panelinden seç.","Set 480p, 720p, 1080p and the FPS limit in the Windows panel."),14,muted);
   LinearLayout security=panel();title(security,T("Gizlilik","Privacy"),19);
   action(security,settings.getBoolean("app_lock",false)?T("Uygulama kilidini kapat","Disable app lock"):T("Uygulama kilidini aç","Enable app lock"),false,()->{
     boolean enable=!settings.getBoolean("app_lock",false);
     KeyguardManager guard=(KeyguardManager)getSystemService(KEYGUARD_SERVICE);
     if(enable&&!guard.isDeviceSecure()){
       Toast.makeText(this,T("Önce Android ekran kilidini etkinleştir.","Enable Android screen lock first."),Toast.LENGTH_LONG).show();return;
     }
     settings.edit().putBoolean("app_lock",enable).apply();
     unlocked=false;render();
   });
   action(security,settings.getBoolean("private_screen",false)?T("Ekran korumasını kapat","Disable screen protection"):T("Ekran korumasını aç","Enable screen protection"),false,()->{
     settings.edit().putBoolean("private_screen",!settings.getBoolean("private_screen",false)).apply();render();
   });
   action(content,T("Güvenlik ve Yardım  ›","Security and Help  ›"),true,()->show(3));
   label(content,"Swotayle FIX-01",13,muted);
 }
 void helpCard(String heading,String body){
   LinearLayout box=panel();
   TextView detail=new TextView(this);
   detail.setText(body);detail.setTextSize(15);detail.setTextColor(muted);
   detail.setPadding(0,dp(10),0,0);detail.setVisibility(View.GONE);
   TextView toggle=action(box,"⊕  "+heading,false,()->{
     boolean open=detail.getVisibility()!=View.VISIBLE;
     detail.setVisibility(open?View.VISIBLE:View.GONE);
   });
   toggle.setAccessibilityDelegate(new View.AccessibilityDelegate(){
     @Override public void onInitializeAccessibilityNodeInfo(View view,android.view.accessibility.AccessibilityNodeInfo info){
       super.onInitializeAccessibilityNodeInfo(view,info);
       if(android.os.Build.VERSION.SDK_INT>=30)info.setStateDescription(detail.getVisibility()==View.VISIBLE?T("Açık","On"):T("Kapalı","Off"));
     }
   });
   box.addView(detail);
 }
 void help(){
   title(content,T("Güvenlik ve Yardım","Security and Help"),30);
   action(content,T("‹  Ayarlara dön","‹  Back to settings"),false,()->show(2));
   helpCard(T("Swotayle nedir?","What is Swotayle?"),T("Android telefonundan, yetkilendirdiğin Windows bilgisayarının ekranını görüp fare ve klavyeyle kontrol edebilirsin.","View your authorized Windows computer on Android and control it with the mouse and keyboard."));
   helpCard(T("Nasıl çalışır?","How does it work?"),T("Telefon ve bilgisayar aynı yetkili Tailscale ağı üzerinden bağlantı kurar. Desteklenen koşullarda görüntü H.264 ile aktarılır. RFB seçeneği de vardır. Girdiler yetkili oturum üzerinden iletilir.","The phone and PC connect over the same authorized Tailscale network. Video uses H.264 where supported, with RFB as an alternative. Input is sent through the authorized session."));
   helpCard(T("Nasıl bağlanılır?","How do I connect?"),T("1. Windows uygulamasını çalıştır.\n2. Tailscale’i telefona ve bilgisayara yükle.\n3. İkisini aynı yetkili Tailscale ağına bağla.\n4. Windows panelinde paylaşımı ve ilk eşleştirmeyi aç.\n5. Telefona PC’nin Tailscale IPv4 adresini ve Windows panelindeki PC kodunu gir.\n6. Telefon kodunu Windows’ta gösterilen kodla karşılaştır.\n7. Eşleşiyorsa Windows panelinden izin ver.","1. Open the Windows app.\n2. Install Tailscale on both devices.\n3. Join the same authorized Tailscale network.\n4. Enable sharing and pairing on Windows.\n5. On the phone, enter the PC's Tailscale IPv4 address and PC code.\n6. Compare the phone code with the code on Windows.\n7. Approve on Windows if they match."));
   helpCard(T("Bağlantı güvenliği","Connection security"),T("Oturum karşılıklı TLS kullanır. Telefon PC sertifikasını doğrular, Windows da telefon kimliğini kontrol eder. İlk bağlantıda PC sahibinin onayı gerekir. Windows panelinden yetkiyi kaldırabilir veya acil kesme ile paylaşımı durdurabilirsin. Modemde port açman gerekmez.","Sessions use mutual TLS. The phone verifies the PC certificate, and Windows checks the phone identity. The PC owner approves the first connection. Revoke access or use Emergency Stop in the Windows panel. No router port forwarding is required."));
   helpCard(T("Kişisel veriler ve gizlilik","Personal data and privacy"),T("Yeni kurulumda bilgisayar listesi boştur. Telefonun özel anahtarı Android Keystore’da oluşturulur. PC adresi, doğrulama izi ve verdiğin ad telefondaki uygulama verilerinde saklanır. Windows kimliği Windows kullanıcı hesabına bağlı korumayla şifrelenir. Yetki listesi aynı hesabın yerel uygulama verilerinde tutulur. Swotayle ayrı bir hesap veya görüntü sunucusu kullanmaz. Tailscale ağ koordinasyonunda ve gerektiğinde şifreli trafiğin aktarımında kendi altyapısını kullanabilir.","New installations start with an empty computer list. Android Keystore creates the phone's private key. The phone stores the PC address, verification fingerprint and chosen name in private app data. Windows encrypts its identity using account-bound protection and stores approvals locally. Swotayle uses no separate account or video server. Tailscale may use its infrastructure for network coordination and encrypted relaying."));
   helpCard(T("Telefon gizliliği","Phone privacy"),T("Ayarlar bölümünden uygulama kilidini veya ekran korumasını açabilirsin. Kilit açıkken arka plana geçiş veya beş dakika işlem yapılmaması oturumu kapatır. Kimlik doğrulamayı Android yapar.","Enable app lock or screen protection in Settings. With app lock on, switching to the background or five minutes of inactivity ends the session. Android handles authentication."));
   helpCard(T("Kimler bağlanabilir?","Who can connect?"),T("Gerekli ağ erişimine ve Windows panelinde izin verilmiş geçerli cihaz kimliğine sahip telefonlar bağlanabilir. Windows panelinden bir cihazın yetkisini kaldırabilir veya paylaşımı kapatabilirsin.","Phones need network access and a valid device identity approved on Windows. Use the Windows panel to revoke access or stop sharing."));
   helpCard(T("Ev dışından erişim","Access away from home"),T("Telefon mobil internetteyken bilgisayar farklı bir ağa bağlı olabilir. Bilgisayar açık, uyanık ve internete bağlı olmalı. Windows paylaşımı etkin olmalı ve Tailscale ağı iki cihaz arasında erişime izin vermeli.","The phone may use mobile data while the PC is on another network. The PC must be on, awake and online. Windows sharing must be enabled and Tailscale must allow access between the devices."));
   helpCard(T("Bağlantı sorunları","Connection issues"),T("Tailscale bağlantısını, bilgisayarın açık olduğunu, paylaşımı, PC adresini ve doğrulama kodunu kontrol et. Güvenlik duvarını ve antivirüsü açık tut. Gerekirse Windows panelinden onay vererek yeniden eşleştir.","Check Tailscale, PC power, sharing, the PC address and verification code. Keep the firewall and antivirus enabled. If necessary, pair again with approval in the Windows panel."));
   LinearLayout contact=panel();title(contact,T("Destek ve iletişim","Support and contact"),19);
   action(contact,"✉  serdarbbl53@gmail.com",true,()->{
     Intent email=new Intent(Intent.ACTION_SENDTO,android.net.Uri.parse("mailto:serdarbbl53@gmail.com"));
     try{startActivity(email);}catch(ActivityNotFoundException e){
       Toast.makeText(this,T("Telefonda e-posta uygulaması bulunamadı.","No email app is available."),Toast.LENGTH_LONG).show();
     }
   });
 }
 private int retryAttempt;
 private boolean offerRetry;
 private final Runnable networkRetry=()->{
   if(isFinishing()||!hasWindowFocus()||requiresAuth()||!computers.contains(pendingHost))return;
   record(this,"retry_attempt");
   openSession(pendingHost,computers.getString(pendingHost,""));
 };
 void launch(String host,String p){idle.removeCallbacks(networkRetry);retryAttempt=0;openSession(host,p);}
 void openSession(String host,String p){
   if(connecting||requiresAuth())return;
   try{String[] address=host.split("\\.");if(address.length!=4||!address[0].equals("100")||Integer.parseInt(address[1])<64||Integer.parseInt(address[1])>127)throw new Exception();
   for(String n:address)if(!n.matches("[0-9]{1,3}")||Integer.parseInt(n)>255)throw new Exception();
   if(!p.matches("[A-F0-9]{24}"))throw new Exception();
   }catch(Exception e){Toast.makeText(this,T("Tailscale IPv4 adresini ve 24 karakterli PC kodunu kontrol et.","Check the Tailscale IPv4 address and 24-character PC code."),Toast.LENGTH_LONG).show();return;}
   int mode=settings.getInt("engine",0);pendingHost=host;offerRetry=false;connecting=true;message="";
   startActivityForResult(new Intent(this,Desk.class).putExtra("host",host).putExtra("pin",p).putExtra("computerName",name(host)).putExtra("native",mode==1).putExtra("video",mode==0),1);
 }
 @Override protected void onActivityResult(int request,int result,Intent data){
   super.onActivityResult(request,result,data);
   if(request==72){finishUnlock(result==RESULT_OK);return;}
   if(request==1){connecting=false;message=data==null?T("Oturum kapandı.","Session ended."):data.getStringExtra("message");if(message==null)message="";offerRetry=data!=null;
     if(data!=null&&data.getBooleanExtra("retryNetwork",false)&&retryAttempt<3&&!requiresAuth()&&computers.contains(pendingHost)){message=T("Bağlantı kesildi, yeniden bağlanılıyor.","Connection lost. Reconnecting…");idle.postDelayed(networkRetry,2000L<<retryAttempt++);}render();}
 }
}







