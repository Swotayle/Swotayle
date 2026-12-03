using System;
using System.Diagnostics;
using System.IO;
using System.Threading;

internal sealed class MeasuredTlsStream : Stream
{
    private readonly Stream inner;
    private long ticks;
    private long bytes;

    public MeasuredTlsStream(Stream inner) { this.inner = inner; }
    public long WriteTicks { get { return Interlocked.Read(ref ticks); } }
    public long BytesWritten { get { return Interlocked.Read(ref bytes); } }
    public override bool CanRead { get { return inner.CanRead; } }
    public override bool CanWrite { get { return inner.CanWrite; } }
    public override bool CanSeek { get { return false; } }
    public override long Length { get { throw new NotSupportedException(); } }
    public override long Position { get { throw new NotSupportedException(); } set { throw new NotSupportedException(); } }
    public override void Flush() { inner.Flush(); }
    public override int Read(byte[] buffer, int offset, int count) { return inner.Read(buffer, offset, count); }
    public override long Seek(long offset, SeekOrigin origin) { throw new NotSupportedException(); }
    public override void SetLength(long value) { throw new NotSupportedException(); }

    public override void Write(byte[] buffer, int offset, int count)
    {
        long start = Stopwatch.GetTimestamp();
        inner.Write(buffer, offset, count);
        Interlocked.Add(ref ticks, Stopwatch.GetTimestamp() - start);
        Interlocked.Add(ref bytes, count);
    }

    protected override void Dispose(bool disposing)
    {
        if (disposing) inner.Dispose();
        base.Dispose(disposing);
    }
}
