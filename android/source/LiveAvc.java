package tr.nexremote.desk;

import android.media.MediaCodec;
import android.media.MediaFormat;
import android.os.SystemClock;
import android.view.Surface;
import java.io.*;
import java.nio.ByteBuffer;
import javax.net.ssl.SSLSocket;

/** Reads access units from an authenticated Annex B byte stream. */
final class LiveAvc {
  private static final int LIMIT=4*1024*1024;
  private final BufferedInputStream input;
  private byte[] pending;
  private boolean started;
  private long inputBytes;
  LiveAvc(SSLSocket socket)throws IOException{
    this(verifiedInput(socket));
  }
  private static InputStream verifiedInput(SSLSocket socket)throws IOException{
    if(!java.util.Arrays.asList("TLSv1.2","TLSv1.3").contains(socket.getSession().getProtocol()))throw new IOException("TLS gerekli");
    return socket.getInputStream();
  }
  LiveAvc(InputStream stream){
    input=new BufferedInputStream(stream,65536);
  }
  private int read()throws IOException{
    int value=input.read();if(value>=0)inputBytes++;return value;
  }
  private byte[] nal()throws IOException{
    int zeros=0,b;
    if(!started){
      for(int i=0;i<65536;i++){
        b=read();if(b<0)return null;
        if(b==1&&zeros>=2){started=true;break;}
        zeros=b==0?zeros+1:0;
      }
      if(!started)throw new IOException("Annex B başlangıcı geçersiz");
    }
    zeros=0;
    ByteArrayOutputStream n=new ByteArrayOutputStream();
    while((b=read())>=0){
      if(b==0){if(++zeros>LIMIT)throw new IOException("NAL sınırı");continue;}
      if(b==1&&zeros>=2)return n.toByteArray();
      if(n.size()+zeros+1>LIMIT)throw new IOException("NAL sınırı");
      while(zeros-->0)n.write(0);
      zeros=0;n.write(b);
    }
    return n.size()==0?null:n.toByteArray();
  }
  byte[] unit()throws IOException{
    byte[] n=pending;pending=null;
    if(n==null)n=nal();
    if(n==null)return null;
    ByteArrayOutputStream out=new ByteArrayOutputStream();
    boolean slice=false;
    int nalCount=0;
    while(n!=null){
      if(++nalCount>4096)throw new IOException("H.264 kare birimi sayısı aşıldı");
      if(n.length==0){n=nal();continue;}
      int type=n[0]&31;
      if(type==9&&slice){pending=n;break;}
      if(out.size()+n.length+4>LIMIT)throw new IOException("H.264 kare sınırı");
      out.write(new byte[]{0,0,0,1});out.write(n);
      if(type==1||type==5)slice=true;
      n=nal();
    }
    return slice?out.toByteArray():null;
  }
  private int drain(MediaCodec codec, MediaCodec.BufferInfo info,long wait){
    int count=0;
    for(;;){
      int result=codec.dequeueOutputBuffer(info,wait);wait=0;
      if(result==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED||result==MediaCodec.INFO_OUTPUT_BUFFERS_CHANGED)continue;
      if(result<0)return count;
      boolean render = info.size > 0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0;
      codec.releaseOutputBuffer(result,render);
      if(render)count++;
    }
  }
  private static final class Presentation {
    private long last, maxGap;
    private int frames, slowGaps;
    synchronized void rendered(long timestamp) {
      if (last > 0 && timestamp > last) {
        long gap = timestamp - last;
        maxGap = Math.max(maxGap, gap);
        if (gap >= 33_333_333L) slowGaps++;
      }
      last = timestamp;
      frames++;
    }
    synchronized long[] sample() {
      long[] values = { frames, maxGap, slowGaps };
      frames = slowGaps = 0;
      maxGap = 0;
      return values;
    }
  }
  interface FrameStatus {void report(double decodedFps,double presentedFps,double kbps);}
  void run(Surface surface,int width,int height,FrameStatus status)throws Exception{
    if(!surface.isValid()||width<2||height<2||width>3840||height>2160)throw new IOException("Surface veya boyut geçersiz");
    MediaCodec codec=MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_VIDEO_AVC);
    boolean running=false;
    try{
      MediaFormat format=MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC,width,height);
      format.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE,LIMIT);
      if(android.os.Build.VERSION.SDK_INT>=30)format.setInteger(MediaFormat.KEY_LOW_LATENCY,1);
      codec.configure(format,surface,null,0);
      Presentation presentation = new Presentation();
      codec.setOnFrameRenderedListener((decoder, pts, nanoTime) -> presentation.rendered(nanoTime),
          new android.os.Handler(android.os.Looper.getMainLooper()));
      codec.start();running=true;
      android.util.Log.d("NexRemoteR12","decoder="+codec.getName());
      MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
      long clock=SystemClock.elapsedRealtime(),previousBytes=0;
      int frames=0;
      for(byte[] data;(data=unit())!=null;){
        int i=codec.dequeueInputBuffer(10000);
        for(int waits=0;i<0&&waits<150;waits++){
          frames+=drain(codec,info,1000);i=codec.dequeueInputBuffer(10000);
        }
        if(i<0)throw new IOException("Kod çözücü yanıt vermiyor");
        ByteBuffer buffer=codec.getInputBuffer(i);
        if(buffer==null||data.length>buffer.capacity())throw new IOException("H.264 giriş sınırı");
        buffer.clear();buffer.put(data);
        codec.queueInputBuffer(i,0,data.length,SystemClock.elapsedRealtimeNanos()/1000,0);
        frames+=drain(codec,info,1000);
        long now=SystemClock.elapsedRealtime();
        if(now-clock>=5000){
          android.util.Log.d("NexRemoteR12","frames="+frames+" interval_ms="+(now-clock)+" bytes="+(inputBytes-previousBytes));
          long[] pacing = presentation.sample();
          android.util.Log.d("SwotaylePacing", "decoded="+frames+" presented="+pacing[0]+
              " interval_ms="+(now-clock)+" max_gap_ms="+(pacing[1]/1_000_000L)+" gaps_over_33ms="+pacing[2]);
          status.report(1000.0*frames/(now-clock),1000.0*pacing[0]/(now-clock),
              8.0*(inputBytes-previousBytes)/(now-clock));
          clock=now;frames=0;previousBytes=inputBytes;
        }
      }
    }finally{try{if(running)codec.stop();}finally{codec.release();}}
  }
}



