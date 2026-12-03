using System;
using System.IO;
using System.Linq;
using System.Drawing;
using System.Collections.Generic;
using System.Diagnostics;
using System.Security.AccessControl;
using System.Security.Principal;
using System.Net;
using System.Net.Sockets;
using System.Net.Security;
using System.Net.NetworkInformation;
using System.Security.Authentication;
using System.Security.Cryptography;
using System.Security.Cryptography.X509Certificates;
using System.Threading.Tasks;
using System.Windows.Forms;
using Microsoft.Win32;
using RemoteViewing.Vnc;
using RemoteViewing.Vnc.Server;
using RemoteViewing.Windows.Forms.Server;

public partial class Host : Form {
    readonly string folder;
    readonly Label info=new Label{AutoSize=true};
    readonly Label state=new Label{AutoSize=true,Text=T("Paylaşım kapalı","Sharing is off")};
    readonly ListBox devices=new ListBox{Width=550,Height=86};
    FlowLayoutPanel layout;
    readonly ComboBox resolution=new ComboBox{Width=150,DropDownStyle=ComboBoxStyle.DropDownList};
    static readonly int[] FrameRateOptions = { 20, 30, 45, 60 };
    readonly ComboBox frameLimit=new ComboBox{Width=95,DropDownStyle=ComboBoxStyle.DropDownList};
    VideoHost video;
    string activePin,encoderPath;
    int activeHeight,activeFps;
    TcpListener listener;
    readonly System.Windows.Forms.Timer networkWatch=new System.Windows.Forms.Timer{Interval=2000};
    readonly HashSet<TcpClient> connections=new HashSet<TcpClient>();
    TcpClient current;
    X509Certificate2 identity;
    DateTime pairUntil;
    internal static readonly SslProtocols AllowedTls=GetAllowedTls();
    static SslProtocols GetAllowedTls(){
        int build;
        object value=Registry.GetValue(@"HKEY_LOCAL_MACHINE\SOFTWARE\Microsoft\Windows NT\CurrentVersion","CurrentBuildNumber",null);
        return int.TryParse(value as string,out build)&&build>=20348
            ? SslProtocols.Tls12|(SslProtocols)12288 : SslProtocols.Tls12;
    }
    bool controlling;
    long pairGeneration;
    readonly AdmissionLimit admission=new AdmissionLimit();
    internal static bool CurrentCertificate(X509Certificate certificate){
        var leaf=certificate as X509Certificate2;
        if(leaf!=null)return DateTime.Now>=leaf.NotBefore && DateTime.Now<=leaf.NotAfter;
        if(certificate==null)return false;
        using(var parsed=new X509Certificate2(certificate))return CurrentCertificate(parsed);
    }
    internal sealed class AdmissionLimit {
        const int MaxTotal=30, MaxPerAddress=8;
        static readonly long Window=Stopwatch.Frequency*30;
        readonly Queue<KeyValuePair<IPAddress,long>> attempts=new Queue<KeyValuePair<IPAddress,long>>();
        public bool Allow(IPAddress address){
            long now=Stopwatch.GetTimestamp();
            while(attempts.Count>0 && now-attempts.Peek().Value>=Window)attempts.Dequeue();
            if(attempts.Count>=MaxTotal || attempts.Count(a=>a.Key.Equals(address))>=MaxPerAddress)return false;
            attempts.Enqueue(new KeyValuePair<IPAddress,long>(address,now));
            return true;
        }
    }
    void ProtectStorage(){
        Directory.CreateDirectory(folder);
        var currentUser=WindowsIdentity.GetCurrent().User;
        var system=new SecurityIdentifier(WellKnownSidType.LocalSystemSid,null);
        var security=new DirectorySecurity();
        security.SetAccessRuleProtection(true,false);
        foreach(var principal in new[]{currentUser,system})
            security.AddAccessRule(new FileSystemAccessRule(principal,FileSystemRights.FullControl,
                InheritanceFlags.ContainerInherit|InheritanceFlags.ObjectInherit,PropagationFlags.None,AccessControlType.Allow));
        Directory.SetAccessControl(folder,security);
        foreach(var name in new[]{"kimlik.bin","izinler.txt"}){
            var path=Path.Combine(folder,name);
            if(!File.Exists(path))continue;
            var fileSecurity=new FileSecurity();
            fileSecurity.SetAccessRuleProtection(true,false);
            foreach(var principal in new[]{currentUser,system})
                fileSecurity.AddAccessRule(new FileSystemAccessRule(principal,FileSystemRights.FullControl,AccessControlType.Allow));
            File.SetAccessControl(path,fileSecurity);
        }
    }
    static string Pin(X509Certificate cert){using(var sha=SHA256.Create())return BitConverter.ToString(sha.ComputeHash(cert.GetRawCertData())).Replace("-","");}
    Button Button(string name,Action action){var b=new PanelButton{Text=name,AutoSize=true};b.Click+=delegate{try{action();}catch(Exception e){MessageBox.Show(e.Message,Text);}};StyleButton(b);layout.Controls.Add(b);return b;}
    static X509Certificate2 CreateIdentity(){
        using(var rsa=new RSACng(2048)){
            var req=new CertificateRequest("CN=NEXREMOTE",rsa,HashAlgorithmName.SHA256,RSASignaturePadding.Pkcs1);
            using(var signed=req.CreateSelfSigned(DateTimeOffset.Now.AddDays(-1),DateTimeOffset.Now.AddYears(2)))
                return new X509Certificate2(signed.Export(X509ContentType.Pfx),"",X509KeyStorageFlags.Exportable);
        }
    }
    Host():this(Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),"NexRemote02B")){}
    internal Host(string storage){
        folder=storage;
        LoadPanelLanguage();
        state.Text = T("Paylaşım kapalı", "Sharing is off");
        BuildShell();
        ProtectStorage();string file=Path.Combine(folder,"kimlik.bin");
        if(!File.Exists(file))using(var cert=CreateIdentity()){
            byte[] clear=cert.Export(X509ContentType.Pfx);
            try{File.WriteAllBytes(file,ProtectedData.Protect(clear,null,DataProtectionScope.CurrentUser));}
            finally{Array.Clear(clear,0,clear.Length);}
        }
        byte[] restored=ProtectedData.Unprotect(File.ReadAllBytes(file),null,DataProtectionScope.CurrentUser);
        try{identity=new X509Certificate2(restored,"");}
        finally{Array.Clear(restored,0,restored.Length);}
        BuildDashboard();

        layout = settingsPage;
        CardTitle(T("Görüntü ve performans","Video and performance"));
        var video=new FlowLayoutPanel{AutoSize=true,WrapContents=false};
        video.Controls.Add(new Label{Text=T("Sonraki bağlantı:","Next connection:"),AutoSize=true,Margin=new Padding(0,7,6,0)});
        resolution.Items.AddRange(new object[]{T("Düşük • 480p","Low • 480p"),T("Dengeli • 720p","Balanced • 720p"),T("Yüksek • 1080p","High • 1080p"),T("Özgün boyut","Native size")});
        resolution.SelectedIndex=2;video.Controls.Add(resolution);
        frameLimit.Items.AddRange(FrameRateOptions.Select(fps => (object)(fps + " FPS")).ToArray());
        frameLimit.SelectedIndex=0;video.Controls.Add(frameLimit);layout.Controls.Add(video);
        layout.Controls.Add(rfbOnly);
        var encoderStatus = new Label { AutoSize = true, Text = T("Kodlayıcı paylaşım açılırken doğrulanır.","The encoder is verified when sharing starts.") };
        Button(T("H.264 kodlayıcı seç (FFmpeg)","Select H.264 encoder (FFmpeg)"),delegate{
            using(var picker=new OpenFileDialog{Filter="FFmpeg (ffmpeg.exe)|ffmpeg.exe",CheckFileExists=true}){
                                if(picker.ShowDialog(this)==DialogResult.OK){
                    using(EncoderLocator.OpenApproved(picker.FileName))encoderPath=picker.FileName;
                    encoderStatus.Text=T("FFmpeg doğrulandı. H.264 paylaşım açıldığında kullanılabilir.","FFmpeg verified. H.264 will be available when sharing starts.");
                }
            }
        });
        var download=new PanelButton{Text=T("Doğrulanmış FFmpeg’i edin","Get verified FFmpeg"),AutoSize=true};
        download.Click+=async delegate{
            download.Enabled=false;encoderStatus.Text=T("FFmpeg hazırlanıyor…","Preparing FFmpeg…");
            try{encoderPath=await Task.Run(()=>EncoderLocator.Download());encoderStatus.Text=T("FFmpeg doğrulandı. Paylaşımı açarak H.264 kullanabilirsiniz.","FFmpeg verified. Start sharing to use H.264.");}
            catch(Exception e){encoderStatus.Text=T("FFmpeg hazırlanamadı: ","Could not prepare FFmpeg: ")+e.Message;}
            finally{download.Enabled=true;}
        };
        StyleButton(download);layout.Controls.Add(download);layout.Controls.Add(encoderStatus);
        layout = devicePage;
        CardTitle(T("Güvenli eşleştirme","Secure pairing"));
        info.Text = T("PC doğrulama kodu: •••• •••• ••••","PC verification code: •••• •••• ••••");
        layout.Controls.Add(info);
        var showCode = new CheckBox { Text = T("PC doğrulama kodunu ve adresini göster","Show the PC code and address"), AutoSize = true };
        showCode.CheckedChanged += delegate {
            var address = showCode.Checked ? TailscaleAddresses().FirstOrDefault() : null;
            info.Text = showCode.Checked
                ? T("PC adresi: ","PC address: ") + (address == null ? T("bağlı değil","not connected") : address.ToString()) +
                  Environment.NewLine + T("Doğrulama kodu: ","Verification code: ") + Pin(identity).Substring(0,24)
                : T("PC doğrulama kodu: •••• •••• ••••","PC verification code: •••• •••• ••••");
        };
        layout.Controls.Add(showCode);
        var copyCode = Button(T("Doğrulama kodunu kopyala","Copy verification code"), delegate { Clipboard.SetText(Pin(identity).Substring(0, 24)); });
        copyCode.Enabled = false;
        showCode.CheckedChanged += delegate { copyCode.Enabled = showCode.Checked; };
        layout.Controls.Add(pairStatus);
        Button(T("İlk eşleştirmeye 60 saniye izin ver","Allow pairing for 60 seconds"),delegate{if(listener==null)Start();if(listener!=null){pairGeneration++;pairUntil=DateTime.UtcNow.AddMinutes(1);state.Text=T("Telefon isteği bekleniyor (60 sn)","Waiting for phone request (60 sec)");}});
        CardTitle(T("Yetkili telefonlar","Authorized phones"));
        layout.Controls.Add(deviceSummary);layout.Controls.Add(devices);
        string list=Path.Combine(folder,"izinler.txt");        if(File.Exists(list)){
            if(new FileInfo(list).Length>65536)throw new IOException(T("Cihaz izinleri dosyası çok büyük.","The device permissions file is too large."));
            var valid=File.ReadAllLines(list).Where(line=>line.Length==64&&line.All(c=>"0123456789ABCDEF".IndexOf(c)>=0));
            devices.Items.AddRange(valid.Distinct().ToArray());
        }
        Button(T("Seçili telefonun yetkisini kaldır","Revoke selected phone"),RevokeSelected);
        layout = settingsPage;
        CardTitle(T("Başlangıç","Startup"));
        var boot=new CheckBox{Text=T("Windows oturumu açılınca paneli göster","Show the panel when signing in to Windows"),AutoSize=true};
        using(var k=Registry.CurrentUser.OpenSubKey(@"Software\Microsoft\Windows\CurrentVersion\Run"))boot.Checked=k!=null && (string)k.GetValue("NexRemote02B")==("\""+Application.ExecutablePath+"\"");
        boot.CheckedChanged+=delegate{using(var k=Registry.CurrentUser.CreateSubKey(@"Software\Microsoft\Windows\CurrentVersion\Run")){if(boot.Checked)k.SetValue("NexRemote02B","\""+Application.ExecutablePath+"\"");else k.DeleteValue("NexRemote02B",false);}};layout.Controls.Add(boot);
        FinishShell(showCode);
        networkWatch.Tick+=delegate{
            try{
                var bound=listener==null?null:((IPEndPoint)listener.LocalEndpoint).Address;
                if(bound!=null&&!TailscaleAddresses().Contains(bound))PauseForNetwork();
                else if(waitingForNetwork && TailscaleAddresses().Any())Start();
            }catch(NetworkInformationException){if(listener!=null)PauseForNetwork();}
        };
        FormClosing+=delegate{StopSharing("panel_closed");networkWatch.Dispose();};
    }
    void RevokeSelected(){
        int index=devices.SelectedIndex;
        if(index<0)return;
        var revoked=devices.Items[index];
        StopSharing("device_revoked");
        devices.Items.RemoveAt(index);
        try{Save();}
        catch{devices.Items.Insert(index,revoked);throw;}
    }
    void Save(){
        var file=Path.Combine(folder,"izinler.txt");
        var temporary=Path.Combine(folder,Guid.NewGuid().ToString("N")+".tmp");
        File.WriteAllLines(temporary,devices.Items.Cast<string>());
        if(File.Exists(file))File.Replace(temporary,file,null);else File.Move(temporary,file);
    }
    bool waitingForNetwork;
    void PauseForNetwork()
    {
        WaitForNetwork("tailscale_address_lost");
    }

    void WaitForNetwork(string reason)
    {
        StopSharing(reason);
        waitingForNetwork = true;
        networkWatch.Start();
        state.Text = T("Tailscale yeniden bağlantısı bekleniyor. Acil Kes beklemeyi iptal eder.","Waiting for Tailscale. Emergency Stop cancels automatic recovery.");
    }

    static bool IsTransientNetworkError(SocketError error)
    {
        return error == SocketError.NetworkDown || error == SocketError.NetworkReset ||
               error == SocketError.AddressNotAvailable;
    }
    void Record(string category){
        try{
            string file=Path.Combine(folder,"session.log");
            if(File.Exists(file)&&new FileInfo(file).Length>=65536)File.Delete(file);
            File.AppendAllText(file,DateTime.UtcNow.ToString("o")+" "+category+Environment.NewLine);
        }catch(IOException){}catch(UnauthorizedAccessException){}
    }
    void Stop(){StopSharing("user_stop");}
    void StopSharing(string reason){waitingForNetwork=false;Record("sharing_stopped "+reason);networkWatch.Stop();if(video!=null){video.Dispose();video=null;}activePin=null;controlling=false;pairGeneration++;pairUntil=DateTime.MinValue;var old=listener;listener=null;if(old!=null)old.Stop();foreach(var pending in connections.ToArray())pending.Close();if(current!=null)current.Close();current=null;Input.Release();state.Text=T("Paylaşım kapalı","Sharing is off");}
    static bool Tail(IPAddress ip){var b=ip.GetAddressBytes();return b.Length==4 && b[0]==100 && b[1]>=64 && b[1]<=127;}
    static IEnumerable<IPAddress> TailscaleAddresses(){return NetworkInterface.GetAllNetworkInterfaces().Where(n=>n.OperationalStatus==OperationalStatus.Up && (n.Name+" "+n.Description).IndexOf("Tailscale",StringComparison.OrdinalIgnoreCase)>=0).SelectMany(n=>n.GetIPProperties().UnicastAddresses).Select(a=>a.Address).Where(Tail);}
    async void Start(){
        if(listener!=null)return;
        var ip=TailscaleAddresses().FirstOrDefault();
        if(ip==null){state.Text=T("Tailscale bağlı değil. Paylaşım kapalı.","Tailscale is disconnected. Sharing is off.");return;}
        var run = new TcpListener(ip, 54612);
        try { run.Start(3); }
        catch (SocketException error)
        {
            run.Stop();
            if (waitingForNetwork && IsTransientNetworkError(error.SocketErrorCode)) return;
            StopSharing("listener_bind_" + error.SocketErrorCode);
            state.Text = T("Paylaşım açılamadı: ","Could not start sharing: ") + error.SocketErrorCode;
            return;
        }
        if (waitingForNetwork) Record("sharing_resumed");
        listener = run;
        waitingForNetwork = false;
        networkWatch.Start();
        Record("listener_started");if(encoderPath==null)encoderPath=EncoderLocator.Find();
        if(!rfbOnly.Checked && encoderPath!=null)StartVideo(ip);
        try{while(listener==run){
            if(current==null)state.Text=T("Paylaşım açık","Sharing is on")+(video != null ? T(" • H.264 hazır"," • H.264 ready") : rfbOnly.Checked ? " • RFB" : encoderPath == null ? T(" • Doğrulanmış FFmpeg eksik, RFB etkin"," • Verified FFmpeg missing, RFB active") : T(" • H.264 açılamadı, RFB etkin"," • H.264 unavailable, RFB active"));var socket=await run.AcceptTcpClientAsync();
            IPEndPoint peer;
            try { peer = socket.Client.RemoteEndPoint as IPEndPoint; }
            catch (SocketException) { socket.Close(); continue; }
            if (peer == null) { socket.Close(); continue; }
            var address = peer.Address;
            if(listener!=run || !Tail(address) || !admission.Allow(address)){socket.Close();continue;}
            if(connections.Count>=4){socket.Close();continue;}connections.Add(socket);HandleAccepted(run,socket);
                }}
        catch (ObjectDisposedException)
        {
            if (listener == run) StopSharing("listener_disposed");
        }
        catch (SocketException error)
        {
            if (listener != run) return;
            if (IsTransientNetworkError(error.SocketErrorCode))
                WaitForNetwork("listener_network_" + error.SocketErrorCode);
            else
                StopSharing("listener_fault_" + error.SocketErrorCode);
        }
    }
    // All admission and ownership transitions run on the panel UI thread.
    async void HandleAccepted(TcpListener owner,TcpClient socket){
        try{ConfigureKeepAlive(socket);await Session(socket);}
        catch(Exception error){Record("control_transport_error "+error.GetType().Name);}
        finally{
            connections.Remove(socket);socket.Close();
            ReleaseControl(owner, socket);
            Record("control_ended");
        }
    }
    void ReleaseControl(TcpListener owner, TcpClient socket)
    {
        if (current != socket) return;
        // Free ownership before asynchronous cleanup so a reconnect can be admitted.
        current = null;
        activePin = null;
        controlling = false;
        try { if (video != null) video.CloseSession(); }
        finally { Input.Release(); }
        if (owner != null && listener == owner) state.Text = T("Paylaşım açık • bağlantı bekleniyor","Sharing is on • waiting for a connection");
    }
    async void StartVideo(IPAddress ip){
        try{
            var service=new VideoHost(ip,Tail);
            await ServeVideo(service);
        }catch(Exception e){state.Text=T("H.264 kullanılamadı: ","H.264 was unavailable: ")+e.Message;}
    }
    async Task ServeVideo(VideoHost service){
            video=service;
            await service.Serve(identity,
                cert=>current!=null && activePin!=null && Pin(cert)==activePin && devices.Items.Contains(activePin),
                kind => VideoHost.StartEncoder(encoderPath, Screen.PrimaryScreen.Bounds, activeHeight, activeFps, kind), Record);
    }
    internal static void ConfigureKeepAlive(TcpClient socket){
        byte[] values=new byte[12];
        BitConverter.GetBytes(1u).CopyTo(values,0);
        BitConverter.GetBytes(15000u).CopyTo(values,4);
        BitConverter.GetBytes(2000u).CopyTo(values,8);
        socket.Client.IOControl(IOControlCode.KeepAliveValues,values,null);
    }
    long lastInputRejection;

    void ApplyRemoteInput(TcpClient socket, Action dispatch)
    {
        if (!controlling || current != socket) return;
        try { dispatch(); }
        catch (Exception error)
        {
            if (error.GetType() != typeof(Exception) ||
                !error.Message.StartsWith("Some simulated input commands were not sent successfully.", StringComparison.Ordinal))
                throw;
            // Windows can refuse SendInput when the focused window has higher integrity.
            // A rejected input must not propagate into the RFB protocol loop.
            long now = Stopwatch.GetTimestamp();
            if (lastInputRejection == 0 || now - lastInputRejection >= 5 * Stopwatch.Frequency)
            {
                lastInputRejection = now;
                Record("windows_input_rejected");
            }
        }
    }
    async Task Session(TcpClient socket){
        var owner=listener;
        using(var tls=new SslStream(socket.GetStream(),false,(s,c,ch,e)=>CurrentCertificate(c))){
            var handshake=tls.AuthenticateAsServerAsync(identity,true,Host.AllowedTls,false);
            if(await Task.WhenAny(handshake,Task.Delay(10000))!=handshake){Record("control_tls_timeout");return;}await handshake;
            if(listener!=owner || !tls.IsMutuallyAuthenticated)return;
            string pin=Pin(tls.RemoteCertificate);
            if(current!=null && current!=socket && (activePin!=pin || !devices.Items.Contains(pin)))return;
            if(!devices.Items.Contains(pin)){
                                DateTime deadline=pairUntil;
                if(DateTime.UtcNow>=deadline){Record("unpaired_device_rejected");return;}
                long generation=pairGeneration;
                pairUntil=DateTime.MinValue;
                if(MessageBox.Show(T("Telefonda gösterilen cihaz kodu ","Does the phone show the device code ")+pin.Substring(0,24)+T(" ile aynı mı? Bu telefonu ileride de yetkilendir?","? Allow future connections from this phone?"),Text,MessageBoxButtons.YesNo,MessageBoxIcon.Question,MessageBoxDefaultButton.Button2)!=DialogResult.Yes || listener!=owner || (current!=null && current!=socket) || generation!=pairGeneration || DateTime.UtcNow>=deadline)return;
                devices.Items.Add(pin);try{Save();}catch{devices.Items.Remove(pin);throw;}
            }
            if(current!=null && current!=socket){
                // Only the same already authorized certificate can replace its transport.
                var previous=current;
                current=null;activePin=null;controlling=false;
                if(video!=null)video.CloseSession();
                Input.Release();previous.Close();
                Record("authorized_session_replaced");
            }
            current=socket;
            state.Text=T("BAĞLI • ","CONNECTED • ")+pin.Substring(0,24);controlling=true;Record("authorized_control_started");
            var session=new VncServerSession();var closed=new TaskCompletionSource<string>(TaskCreationOptions.RunContinuationsAsynchronously);
            session.Closed+=delegate{closed.TrySetResult("rfb_closed");};session.ConnectionFailed+=delegate{closed.TrySetResult("rfb_connection_failed");};
            int height=new[]{480,720,1080,int.MaxValue}[resolution.SelectedIndex];
            bool measure=Environment.GetEnvironmentVariable("NEXREMOTE_R9_METRICS")=="1";
            activePin=pin;activeHeight=height;activeFps=FrameRateOptions[frameLimit.SelectedIndex];
            session.MaxUpdateRate=activeFps;
            socket.NoDelay=true;
            var capture=new DesktopCapture(height,measure); session.SetFramebufferSource(capture);
            var measured=measure?new MeasuredTlsStream(tls):null;
            if(measure)
            {
                var timer=new System.Diagnostics.Stopwatch();
                int updates=0;long elapsed=0,tlsElapsed=0,byteCount=0,startedWrite=0,startedBytes=0;
                session.FramebufferCapturing+=delegate{startedWrite=measured.WriteTicks;startedBytes=measured.BytesWritten;timer.Restart();};
                session.FramebufferUpdated+=delegate{
                    elapsed+=timer.ElapsedTicks;tlsElapsed+=measured.WriteTicks-startedWrite;byteCount+=measured.BytesWritten-startedBytes;
                    if(++updates==10){
                        Console.WriteLine("R9Rfb update_write_ms={0:F2} tls_write_ms={1:F2} bytes={2:F0} samples=10",
                            elapsed*1000.0/(System.Diagnostics.Stopwatch.Frequency*updates), tlsElapsed*1000.0/(System.Diagnostics.Stopwatch.Frequency*updates), (double)byteCount/updates);
                        updates=0;elapsed=0;tlsElapsed=0;byteCount=0;
                    }
                };
            }
            session.PointerChanged += (sender, e) =>
            {
                if (!IsDisposed) Invoke((Action)(() => ApplyRemoteInput(socket, () =>
                {
                    var point = capture.ToDesktop(e.X, e.Y);
                    Input.Pointer(point.X, point.Y, e.PressedButtons);
                })));
            };
            session.KeyChanged += (sender, e) =>
            {
                if (!IsDisposed) Invoke((Action)(() => ApplyRemoteInput(socket,
                    () => Input.Key(e.Keysym, e.Pressed))));
            };
            System.Runtime.ExceptionServices.ExceptionDispatchInfo sessionFailure = null;
            try
            {
                await Task.Run(() => session.Connect((Stream)measured ?? tls,
                    new VncServerSessionOptions { AuthenticationMethod = AuthenticationMethod.None }));
                Record(await closed.Task);
            }
            catch (Exception error)
            {
                sessionFailure = System.Runtime.ExceptionServices.ExceptionDispatchInfo.Capture(error);
            }

            try
            {
                ReleaseControl(owner, socket);
            }
            catch (Exception error)
            {
                if (sessionFailure == null)
                    sessionFailure = System.Runtime.ExceptionServices.ExceptionDispatchInfo.Capture(error);
            }

            await Task.Run(() =>
            {
                try { session.Close(); }
                finally { capture.Dispose(); }
            });
            if (sessionFailure != null) sessionFailure.Throw();
        }
    }
    internal static FileStream LockStore(string folder){
        Directory.CreateDirectory(folder);
        return new FileStream(Path.Combine(folder,"panel.lock"),FileMode.OpenOrCreate,FileAccess.ReadWrite,FileShare.None);
    }
    [STAThread]public static int Main(string[] args){try{if(args.Length==1 && args[0]=="--check"){using(var c=CreateIdentity())return c.HasPrivateKey?0:1;}Application.EnableVisualStyles();string store=Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),"NexRemote02B");using(LockStore(store))using(var panel=new Host(store))Application.Run(panel);return 0;}catch(Exception e){if(args.Length==0)MessageBox.Show(e.Message,"SWOTAYLE");return 1;}}
}


















