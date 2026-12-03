using System;
using System.ComponentModel;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.Diagnostics;
using System.Runtime.InteropServices;
using System.Windows.Forms;
using RemoteViewing.Vnc;
using RemoteViewing.Windows.Forms;

internal sealed class DesktopCapture : IVncFramebufferSource, IDisposable
{
    private Bitmap bitmap;
    private Bitmap scaled;
    private VncFramebuffer framebuffer;
    private readonly int targetHeight;
    private readonly bool measure;
    private long captureTicks;
    private long copyTicks;
    private int samples;

    public DesktopCapture(int targetHeight, bool measure)
    {
        this.targetHeight = targetHeight;
        this.measure = measure;
    }

    public Point ToDesktop(int x, int y)
    {
        var area = Screen.PrimaryScreen.Bounds;
        if (framebuffer == null || x < 0 || y < 0 || x >= framebuffer.Width || y >= framebuffer.Height)
            return new Point(-1, -1);
        return new Point(
            (int)((long)x * area.Width / framebuffer.Width),
            (int)((long)y * area.Height / framebuffer.Height));
    }

    [DllImport("gdi32.dll", SetLastError = true)]
    private static extern bool BitBlt(IntPtr dest, int x, int y, int width, int height,
        IntPtr source, int sourceX, int sourceY, uint operation);

    public VncFramebuffer Capture()
    {
        long start = Stopwatch.GetTimestamp();
        var screen = Screen.PrimaryScreen;
        if (screen == null) return framebuffer;
        var bounds = screen.Bounds;
        if (bitmap == null || bitmap.Size != bounds.Size)
        {
            if (bitmap != null) bitmap.Dispose();
            bitmap = new Bitmap(bounds.Width, bounds.Height);
            int height = Math.Min(targetHeight, bounds.Height);
            int width = Math.Max(1, (int)((long)bounds.Width * height / bounds.Height));
            if (scaled != null) scaled.Dispose();
            scaled = height < bounds.Height ? new Bitmap(width, height) : null;
            framebuffer = new VncFramebuffer("NEXREMOTE", width, height);
        }

        using (var graphics = Graphics.FromImage(bitmap))
        {
            // Include layered windows when the desktop and graphics driver permit it.
            bool copied;
            using (var desktop = Graphics.FromHwnd(IntPtr.Zero))
            {
                IntPtr source = desktop.GetHdc();
                try
                {
                    IntPtr target = graphics.GetHdc();
                    try
                    {
                        copied = BitBlt(target, 0, 0, bounds.Width, bounds.Height,
                            source, bounds.X, bounds.Y, 0x40CC0020);
                    }
                    finally { graphics.ReleaseHdc(target); }
                }
                finally { desktop.ReleaseHdc(source); }
            }
            if (!copied)
            {
                graphics.CopyFromScreen(bounds.Location, Point.Empty, bounds.Size,
                    CopyPixelOperation.SourceCopy);
            }
        }

        long captured = Stopwatch.GetTimestamp();
        if (scaled != null)
        {
            using (var graphics = Graphics.FromImage(scaled))
            {
                graphics.InterpolationMode = InterpolationMode.Bilinear;
                graphics.DrawImage(bitmap, 0, 0, scaled.Width, scaled.Height);
            }
        }
        lock (framebuffer.SyncRoot)
        {
            VncBitmap.CopyToFramebuffer(scaled ?? bitmap,
                new VncRectangle(0, 0, framebuffer.Width, framebuffer.Height), framebuffer, 0, 0);
        }
        if (measure)
        {
            captureTicks += captured - start;
            copyTicks += Stopwatch.GetTimestamp() - captured;
            if (++samples == 30)
            {
                Console.WriteLine("R9Capture capture_ms={0:F2} resize_copy_ms={1:F2} samples=30",
                    captureTicks * 1000.0 / (Stopwatch.Frequency * samples),
                    copyTicks * 1000.0 / (Stopwatch.Frequency * samples));
                samples = 0; captureTicks = copyTicks = 0;
            }
        }
        return framebuffer;
    }

    public void Dispose()
    {
        if (bitmap != null) bitmap.Dispose();
        if (scaled != null) scaled.Dispose();
        bitmap = null;
    }
}
