using System;
using System.IO;
using System.IO.Compression;
using System.Net;
using System.Security.Cryptography;

internal static class EncoderLocator
{
    // FFmpeg 9.1 essentials build verified against the upstream archive digest.
    private const string ApprovedSha256="ED8F66CB877087A96F5BBB40A2944F0E764F2AD8870D5CB647360D912E62BC07";
    private const string ArchiveSha256="B9BBBB3ACECE000CBEEC994F856649354E52C773807841E78908374B24D658FD";
    private const string ArchiveUrl="https://www.gyan.dev/ffmpeg/builds/packages/ffmpeg-9.1-essentials_build.zip";
    private const long ArchiveLength=119467219;
    private static string Folder { get { return Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),"NexRemote02B","Encoder"); } }
    private static string Hash(string path)
    {
        using(var file=File.OpenRead(path))
        using(var sha=SHA256.Create())
            return BitConverter.ToString(sha.ComputeHash(file)).Replace("-","");
    }
    internal static FileStream OpenApproved(string path)
    {
        if(!Path.IsPathRooted(path))throw new IOException(Host.T("FFmpeg için tam dosya yolu gerekli.","FFmpeg requires an absolute file path."));
        var file=new FileStream(path,FileMode.Open,FileAccess.Read,FileShare.Read);
        try
        {
            using(var sha=SHA256.Create()){
                string hash=BitConverter.ToString(sha.ComputeHash(file)).Replace("-","");
                if(hash!=ApprovedSha256)throw new CryptographicException(Host.T("FFmpeg dosyası doğrulanamadı.","The FFmpeg file could not be verified."));
            }
            return file;
        }
        catch{file.Dispose();throw;}
    }
    internal static string Find()
    {
        var candidates=new[]{
            Path.Combine(Folder,"ffmpeg.exe"),
            Path.Combine(AppDomain.CurrentDomain.BaseDirectory,"tools","ffmpeg.exe"),
            @"C:\tools\ffmpeg\ffmpeg-9.1-essentials_build\bin\ffmpeg.exe"
        };
        foreach(string path in candidates)
        {
            try
            {
                if(!File.Exists(path))continue;
                using(OpenApproved(path))return path;
            }
            catch(IOException){}
            catch(CryptographicException){}
            catch(UnauthorizedAccessException){}
        }
        return null;
    }
    internal static string Download()
    {
        string existing=Find();
        if(existing!=null)return existing;
        Directory.CreateDirectory(Folder);
        string prefix=Path.Combine(Folder,Guid.NewGuid().ToString("N"));
        string zip=prefix+".zip", exe=prefix+".exe";
        try
        {
            // The legacy framework compiler may default HTTPS requests to TLS 1.0.
            ServicePointManager.SecurityProtocol = SecurityProtocolType.Tls12;
            var request=(HttpWebRequest)WebRequest.Create(ArchiveUrl);
            request.AllowAutoRedirect=false;
            request.Timeout=30000;request.ReadWriteTimeout=30000;
            using(var response=(HttpWebResponse)request.GetResponse())
            using(var input=response.GetResponseStream())
            using(var output=File.Create(zip))
            {
                if(response.StatusCode!=HttpStatusCode.OK||response.ContentLength!=ArchiveLength)
                    throw new IOException(Host.T("Sağlayıcı arşiv boyutu doğrulanamadı.","The provider archive size could not be verified."));
                long total=0;var bytes=new byte[65536];
                for(int n;(n=input.Read(bytes,0,bytes.Length))>0;)
                {
                    total+=n;if(total>ArchiveLength)throw new IOException(Host.T("Arşiv sınırı aşıldı.","The archive exceeds the size limit."));
                    output.Write(bytes,0,n);
                }
                if(total!=ArchiveLength)throw new IOException(Host.T("İndirme eksik.","The download is incomplete."));
            }
            if(Hash(zip)!=ArchiveSha256)throw new CryptographicException(Host.T("FFmpeg arşiv özeti uyuşmuyor.","The FFmpeg archive checksum does not match."));
            using(var stream=File.OpenRead(zip))
            using(var archive=new ZipArchive(stream,ZipArchiveMode.Read))
            {
                var entry=archive.GetEntry("ffmpeg-9.1-essentials_build/bin/ffmpeg.exe");
                if(entry==null||entry.Length<1||entry.Length>128L*1024*1024)throw new IOException(Host.T("FFmpeg arşiv girdisi geçersiz.","The FFmpeg archive entry is invalid."));
                using(var input=entry.Open())
                using(var output=File.Create(exe))input.CopyTo(output);
            }
            if(Hash(exe)!=ApprovedSha256)throw new CryptographicException(Host.T("FFmpeg dosya özeti uyuşmuyor.","The FFmpeg file checksum does not match."));
            string destination=Path.Combine(Folder,"ffmpeg.exe");
            if(File.Exists(destination))File.Replace(exe,destination,null);else File.Move(exe,destination);
            return destination;
        }
        finally
        {
            if(File.Exists(zip))File.Delete(zip);
            if(File.Exists(exe))File.Delete(exe);
        }
    }
}

