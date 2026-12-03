package tr.nexremote.desk;

import android.content.Context;
import android.graphics.*;
import android.os.SystemClock;
import android.view.View;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;
import javax.net.ssl.SSLSocket;

/** Bounded RFB 3.8 viewer for the existing TLS-authenticated NEXREMOTE host. */
final class NativeRfb {
  private final DataInputStream in;
  private final DataOutputStream out;
  private final CountedInput bytes;
  private final Screen view;
  private int width, height;
  int width(){return width;}
  int height(){return height;}
  private int[] pixelsBuffer;
  private final byte[] rowBytes = new byte[3840 * 4];
  private final int[] row = new int[3840];
  private final int[] dirty = new int[4096*4];
  private byte[] compressed=new byte[0];
  private Inflater inflater;

  NativeRfb(SSLSocket socket, Screen view) throws IOException {
    if (!socket.isConnected() || !java.util.Arrays.asList("TLSv1.2","TLSv1.3").contains(socket.getSession().getProtocol()))
      throw new IOException("TLS oturumu gerekli");
    this.view = view;
    bytes = new CountedInput(socket.getInputStream());
    in = new DataInputStream(new BufferedInputStream(bytes, 65536));
    out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));
  }

  void handshake() throws IOException {
    byte[] version = new byte[12];
    in.readFully(version);
    if (!"RFB 003.008\n".equals(new String(version, StandardCharsets.US_ASCII)))
      throw new IOException("RFB 3.8 gerekli");
    out.write(version); out.flush();
    int count = in.readUnsignedByte();
    boolean supported = false;
    for (int i = 0; i < count; i++) supported |= in.readUnsignedByte() == 1;
    if (!supported) throw new IOException("RFB oturumu yetkilendirilmedi");
    // Type 1 is used only INSIDE the existing certificate-authenticated TLS stream.
    out.writeByte(1); out.flush();
    if (in.readInt() != 0) throw new IOException("RFB oturumu reddedildi");
    out.writeByte(1); out.flush();
    width = in.readUnsignedShort(); height = in.readUnsignedShort();
    if (width < 1 || height < 1 || width > 3840 || height > 2160)
      throw new IOException("Prototip görüntü boyutu sınırı aşıldı");
    in.readFully(new byte[16]);
    skipBounded(in.readInt(), 65536);
    pixelsBuffer=new int[width*height];
    Arrays.fill(pixelsBuffer,0xff000000);
    synchronized (view.lock) {
      view.image = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
    }
    out.write(new byte[]{0,0,0,0,32,24,0,1,0,(byte)255,0,(byte)255,0,(byte)255,16,8,0,0,0,0});
    out.writeByte(2); out.writeByte(0); out.writeShort(3); out.writeInt(6); out.writeInt(5); out.writeInt(0);
    out.flush();
  }

  private void skipBounded(int size, int limit) throws IOException {
    if (size < 0 || size > limit) throw new IOException("RFB mesajı çok büyük");
    while (size > 0) { int n = Math.min(size, rowBytes.length); in.readFully(rowBytes, 0, n); size -= n; }
  }

  synchronized void pointer(int x, int y, int mask) throws IOException {
    if (x < 0 || y < 0 || x >= width || y >= height) return;
    out.writeByte(5); out.writeByte(mask); out.writeShort(x); out.writeShort(y); out.flush();
  }
  private void keyEvent(int symbol,boolean down)throws IOException{
    out.writeByte(4);out.writeByte(down?1:0);out.writeShort(0);out.writeInt(symbol);
  }
  synchronized void key(int symbol) throws IOException {
    keyEvent(symbol,true);keyEvent(symbol,false);
    out.flush();
  }
  synchronized void chord(int modifier,int symbol)throws IOException{
    keyEvent(modifier,true);keyEvent(symbol,true);keyEvent(symbol,false);keyEvent(modifier,false);out.flush();
  }
  private synchronized void request(boolean incremental) throws IOException {
    out.writeByte(3); out.writeByte(incremental ? 1 : 0);
    out.writeInt(0); out.writeShort(width); out.writeShort(height); out.flush();
  }
  void run() throws Exception {
    int frames = 0;
    long epoch = SystemClock.elapsedRealtime(), baseBytes = bytes.total;
    int zlibRects=0;
    boolean denseLogged=false;
    request(false);
    try { while (!Thread.currentThread().isInterrupted()) {
      int type = in.readUnsignedByte();
      if (type == 2) continue; // bell
      if (type == 3) { in.readFully(new byte[3]); skipBounded(in.readInt(), 65536); continue; }
      if (type != 0) throw new IOException("Desteklenmeyen RFB mesajı");
      in.readUnsignedByte();
      int rectangles = in.readUnsignedShort();
      // RFB encodes the rectangle count as an unsigned short. Large updates
      // reuse the full framebuffer and never allocate a larger dirty list.
      boolean copyWholeFrame = rectangles > dirty.length / 4;
      long updateStart = bytes.total;
      long byteBudget = 16L * width * height + 4L * 1024 * 1024;
      if (copyWholeFrame && !denseLogged) {
        Home.record(view.getContext(), "rfb_dense_update");
        denseLogged=true;
      }
      long pixels = 0;
      // Only the reader mutates pixels. A draw is requested after the entire update.
      for (int i = 0; i < rectangles; i++) {
          int x = in.readUnsignedShort(), y = in.readUnsignedShort();
          int w = in.readUnsignedShort(), h = in.readUnsignedShort(), encoding = in.readInt();
          pixels += (long)w * h;
          if (w == 0 || h == 0 || x+w > width || y+h > height || pixels > 4L*width*height)
            throw new IOException("Geçersiz RFB bölgesi");
          if (encoding == 0) raw(x,y,w,h);
          else if (encoding == 5) hextile(x,y,w,h);
          else if (encoding == 6) {zlib(x,y,w,h);zlibRects++;}
          else throw new IOException("Desteklenmeyen RFB kodlaması");
          if (bytes.total - updateStart > byteBudget)
            throw new IOException("RFB veri bütçesi aşıldı");
          if (!copyWholeFrame) {
            int j=i*4;dirty[j]=x;dirty[j+1]=y;dirty[j+2]=w;dirty[j+3]=h;
          }
      }
      if (rectangles > 0) {
        synchronized(view.lock){
          if (copyWholeFrame) view.image.setPixels(pixelsBuffer,0,width,0,0,width,height);
          else for(int i=0;i<rectangles*4;i+=4){
            int x=dirty[i],y=dirty[i+1];
            view.image.setPixels(pixelsBuffer,y*width+x,width,x,y,dirty[i+2],dirty[i+3]);
          }
        }
        view.present();
        frames++;
      }
      long now = SystemClock.elapsedRealtime();
      if (now-epoch >= 5000) {
        android.util.Log.d("NexRemoteR11","decoded_updates="+frames+" interval_ms="+(now-epoch)+" bytes="+(bytes.total-baseBytes)+" zlib_rects="+zlibRects);
        frames=0;zlibRects=0;epoch=now;baseBytes=bytes.total;
      }
      request(true);
    }}finally{if(inflater!=null)inflater.end();}
  }
  private int color() throws IOException {
    int b=in.readUnsignedByte(),g=in.readUnsignedByte(),r=in.readUnsignedByte();in.readUnsignedByte();
    return 0xff000000 | (r<<16) | (g<<8) | b;
  }
  private void raw(int x,int y,int w,int h) throws IOException {
    for(int j=0;j<h;j++){
      in.readFully(rowBytes,0,4*w);
      storeRow(x,y+j,w);
    }
  }
  private void storeRow(int x,int y,int w){
    for(int i=0,p=0,start=y*width+x;i<w;i++,p+=4)
      pixelsBuffer[start+i]=0xff000000 | ((rowBytes[p+2]&255)<<16) | ((rowBytes[p+1]&255)<<8) | (rowBytes[p]&255);
  }
  private void zlib(int x,int y,int w,int h)throws IOException{
    int n=in.readInt();
    if(n<=0||n>4L*w*h+65536)throw new IOException("Geçersiz Zlib bölge boyutu");
    if(compressed.length<n)compressed=new byte[n];
    in.readFully(compressed,0,n);
    if(inflater==null)inflater=new Inflater();
    else if(inflater.finished())inflater.reset();
    inflater.setInput(compressed,0,n);
    try{
      for(int j=0;j<h;j++){
        for(int i=0;i<4*w;){
          int count=inflater.inflate(rowBytes,i,4*w-i);
          if(count==0)throw new IOException("Eksik Zlib piksel verisi");
          i+=count;
        }
        storeRow(x,y+j,w);
      }
      if(inflater.inflate(rowBytes,0,1)!=0||inflater.getRemaining()!=0||inflater.needsDictionary())
        throw new IOException("Beklenmeyen Zlib piksel verisi");
    }catch(DataFormatException e){throw new IOException("Geçersiz Zlib akışı",e);}
  }
  private void fill(int x,int y,int w,int h,int color){
    Arrays.fill(row,0,w,color);
    for(int j=0;j<h;j++) System.arraycopy(row,0,pixelsBuffer,(y+j)*width+x,w);
  }
  private void hextile(int x,int y,int w,int h) throws IOException {
    int bg=0xff000000,fg=0xff000000;
    for(int ty=0;ty<h;ty+=16) for(int tx=0;tx<w;tx+=16){
      int tw=Math.min(16,w-tx),th=Math.min(16,h-ty), flags=in.readUnsignedByte();
      if((flags&~31)!=0) throw new IOException("Geçersiz Hextile");
      if((flags&1)!=0){raw(x+tx,y+ty,tw,th);continue;}
      if((flags&2)!=0)bg=color();
      if((flags&4)!=0)fg=color();
      fill(x+tx,y+ty,tw,th,bg);
      if((flags&8)==0)continue;
      int n=in.readUnsignedByte();
      for(int i=0;i<n;i++){
        int sub=(flags&16)!=0?color():fg;
        int xy=in.readUnsignedByte(),wh=in.readUnsignedByte();
        int px=xy>>4,py=xy&15,pw=(wh>>4)+1,ph=(wh&15)+1;
        if(px+pw>tw || py+ph>th)throw new IOException("Geçersiz Hextile alt bölgesi");
        fill(x+tx+px,y+ty+py,pw,ph,sub);
      }
    }
  }
  static final class Screen extends View {
    final Object lock=new Object();
    Bitmap image;
    boolean videoOnly;
    private final AtomicBoolean redrawQueued = new AtomicBoolean();
    private final Paint paint=new Paint(Paint.FILTER_BITMAP_FLAG);
    private float zoom=1,panX,panY;
    Screen(Context context){super(context);}
    void magnify(float factor,float dx,float dy){
      synchronized(lock){
        zoom=Math.max(1,Math.min(4,zoom*factor));
        panX+=dx;panY+=dy;
        if(zoom==1){panX=0;panY=0;}
      }
      postInvalidateOnAnimation();
    }
    void present() {
      // Retain only the latest bitmap. Rendering must not gate the authenticated transport.
      if (!redrawQueued.compareAndSet(false, true)) return;
      if (!post(() -> {
        redrawQueued.set(false);
        postInvalidateOnAnimation();
      })) redrawQueued.set(false);
    }
    private RectF bounds(){
      if(image==null)return new RectF();
      float scale=Math.min((float)getWidth()/image.getWidth(),(float)getHeight()/image.getHeight());
      float w=image.getWidth()*scale*zoom,h=image.getHeight()*scale*zoom;
      float limitX=Math.max(0,(w-getWidth())/2),limitY=Math.max(0,(h-getHeight())/2);
      panX=Math.max(-limitX,Math.min(limitX,panX));
      panY=Math.max(-limitY,Math.min(limitY,panY));
      float left=(getWidth()-w)/2+panX,top=(getHeight()-h)/2+panY;
      return new RectF(left,top,left+w,top+h);
    }
    RectF imageBounds(){synchronized(lock){return bounds();}}
    Point point(float x,float y){
      synchronized(lock){
        RectF r=bounds();
        if(image==null||!r.contains(x,y))return null;
        return new Point((int)((x-r.left)*image.getWidth()/r.width()),(int)((y-r.top)*image.getHeight()/r.height()));
      }
    }
    @Override protected void onDraw(Canvas canvas){
      // Do not wait on a socket read from the UI thread.
      synchronized(lock){if(image!=null&&!videoOnly)canvas.drawBitmap(image,null,bounds(),paint);}
    }
  }
  private static final class CountedInput extends FilterInputStream {
    long total;
    CountedInput(InputStream input){super(input);}
    @Override public int read() throws IOException {int b=super.read();if(b>=0)total++;return b;}
    @Override public int read(byte[] b,int off,int len)throws IOException{int n=super.read(b,off,len);if(n>0)total+=n;return n;}
  }
}

