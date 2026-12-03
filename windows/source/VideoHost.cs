using System;
using System.Diagnostics;
using System.Globalization;
using System.IO;
using System.Net;
using System.Net.Security;
using System.Net.Sockets;
using System.Security.Authentication;
using System.Security.Cryptography.X509Certificates;
using System.Threading.Tasks;

// Annex B over a second TLS stream. The host authorizes it against the active input session.
internal sealed class VideoHost : IDisposable
{
    private readonly TcpListener listener;
    private TcpClient client;
    private Process encoder;
    private bool stopping;

    private readonly Func<IPAddress,bool> allowAddress;
    private readonly Host.AdmissionLimit admission=new Host.AdmissionLimit();
    public VideoHost(IPAddress address,Func<IPAddress,bool> allowAddress) {
        this.allowAddress=allowAddress;
        listener=new TcpListener(address,54613);
        listener.Start(1);
    }

    internal enum EncoderKind { DxgiNvenc, Nvenc, MediaFoundation, Software }

    public async Task Serve(X509Certificate2 identity, Func<X509Certificate,bool> validate, Func<EncoderKind,Process> startEncoder, Action<string> record)
    {
        while (!stopping)
        {
            TcpClient peer;
            try { peer=await listener.AcceptTcpClientAsync(); }
            catch (ObjectDisposedException) { return; }
            catch (SocketException) { if(stopping)return;throw; }
            var address=((IPEndPoint)peer.Client.RemoteEndPoint).Address;
            if(!allowAddress(address)||!admission.Allow(address)){peer.Close();continue;}
            client=peer;
            try
            {
                peer.NoDelay=true;
                using (var tls=new SslStream(peer.GetStream(),false,(s,c,ch,e)=>Host.CurrentCertificate(c)))
                {
                    var handshake=tls.AuthenticateAsServerAsync(identity,true,Host.AllowedTls,false);
                    if(await Task.WhenAny(handshake,Task.Delay(8000))!=handshake) continue;
                    await handshake;
                    if(stopping||!tls.IsMutuallyAuthenticated||!validate(tls.RemoteCertificate))continue;
                    byte[] first=new byte[16384];
                    int count=0;
                    // Fall back only before sending any bytes, so two streams are never concatenated.
                    foreach (var kind in new[] { EncoderKind.DxgiNvenc, EncoderKind.Nvenc, EncoderKind.MediaFoundation, EncoderKind.Software })
                    {
                        if(stopping||client!=peer||!validate(tls.RemoteCertificate))break;
                        encoder = startEncoder(kind);
                        if (encoder == null) continue;
                        var read=encoder.StandardOutput.BaseStream.ReadAsync(first,0,first.Length);
                        int budget = kind == EncoderKind.DxgiNvenc ? 1300 :
                            kind == EncoderKind.Nvenc ? 1500 : 2200;
                        if (await Task.WhenAny(read, Task.Delay(budget)) == read) count = await read;
                        if (count > 0) { record("video_encoder_ready_" + kind); break; }
                        record("video_encoder_no_data_" + kind);
                        StopEncoder();
                    }
                    if(count<=0||stopping||client!=peer||!validate(tls.RemoteCertificate))continue;
                    await tls.WriteAsync(first,0,count);
                    await encoder.StandardOutput.BaseStream.CopyToAsync(tls,16384);
                }
            }
            catch (Exception) { if(!stopping)Debug.WriteLine("Görüntü oturumu kapandı."); }
            finally { CloseSession(); }
        }
    }

    public static Process StartEncoder(string executable, System.Drawing.Rectangle bounds, int height, int fps, EncoderKind kind)
    {
        if (!File.Exists(executable)) throw new FileNotFoundException(Host.T("FFmpeg bulunamadı.","FFmpeg was not found."));
        height=Math.Min(height,bounds.Height)/2*2;
        int width=Math.Max(2,(int)((long)bounds.Width*height/bounds.Height)/2*2);
        bool useDxgi = kind == EncoderKind.DxgiNvenc;
        // The capture output index is unambiguous only with one display.
        if (useDxgi && (System.Windows.Forms.Screen.AllScreens.Length != 1 ||
            !bounds.Location.IsEmpty))
            return null;
        int baseRate = height <= 480 ? 900 : height <= 720 ? 1600 : 2600;
        int bitrate = baseRate * Math.Max(30, fps) / 30;
        string rateControl = kind == EncoderKind.MediaFoundation ? "" : string.Format(CultureInfo.InvariantCulture,
            " -maxrate {0}k -bufsize {1}k", bitrate * 3 / 2, bitrate);
        string codec;
        switch (kind)
        {
            case EncoderKind.DxgiNvenc:
            case EncoderKind.Nvenc:
                codec = (useDxgi ? "" : "-pix_fmt nv12 ") + "-c:v h264_nvenc -preset p2 -tune ull -zerolatency 1 -rc-lookahead 0";
                break;
            case EncoderKind.MediaFoundation:
                codec = "-pix_fmt nv12 -c:v h264_mf -hw_encoding 1 -scenario display_remoting";
                break;
            default:
                codec = "-pix_fmt yuv420p -c:v libx264 -preset ultrafast -tune zerolatency";
                break;
        }
        string capture = useDxgi
            ? string.Format(CultureInfo.InvariantCulture, "-f lavfi -i ddagrab=framerate={0}:draw_mouse=1", fps)
            : string.Format(CultureInfo.InvariantCulture,
                "-f gdigrab -draw_mouse 1 -framerate {0} -offset_x {1} -offset_y {2} -video_size {3}x{4} -i desktop -vf scale={5}:{6}:flags=fast_bilinear",
                fps, bounds.X, bounds.Y, bounds.Width, bounds.Height, width, height);
        if (useDxgi && (width != bounds.Width || height != bounds.Height))
            capture += string.Format(CultureInfo.InvariantCulture,
                " -vf hwdownload,format=bgra,scale={0}:{1}:flags=fast_bilinear,format=nv12", width, height);
        string args = string.Format(CultureInfo.InvariantCulture,
            "-hide_banner -loglevel error {0} -an {1} -b:v {2}k{3} -g {4} -bf 0 -bsf:v h264_metadata=aud=insert -flush_packets 1 -f h264 pipe:1",
            capture, codec, bitrate, rateControl, fps);
        var info=new ProcessStartInfo(executable,args){UseShellExecute=false,CreateNoWindow=true,
            RedirectStandardOutput=true,RedirectStandardError=true};
        Process process;
        using(EncoderLocator.OpenApproved(executable))process=Process.Start(info);
        process.ErrorDataReceived+=(s,e)=>{if(e.Data!=null)Debug.WriteLine(e.Data);};
        process.BeginErrorReadLine();
        return process;
    }

    public void CloseSession()
    {
        var peer=client;client=null;if(peer!=null)peer.Close();
        StopEncoder();
    }

    private void StopEncoder()
    {
        var process=encoder;encoder=null;
        if(process!=null){try{if(!process.HasExited)process.Kill();}catch(InvalidOperationException){}finally{process.Dispose();}}
    }
    public void Dispose(){stopping=true;listener.Stop();CloseSession();}
}


