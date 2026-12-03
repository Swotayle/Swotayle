using System;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.Linq;
using System.Windows.Forms;

public partial class Host
{
    readonly Label pairStatus = new Label { AutoSize = true };
    readonly Label deviceSummary = new Label { AutoSize = true };
    readonly Label authorizedSummary = new Label { AutoSize = true };
    readonly CheckBox rfbOnly = new CheckBox { AutoSize = true };
    readonly TableLayoutPanel dashboard = new TableLayoutPanel { ColumnCount = 2, RowCount = 2 };
    readonly FlowLayoutPanel shareActions = new FlowLayoutPanel { FlowDirection = FlowDirection.TopDown, WrapContents = false };
    StatusTile[] tiles;

    void BuildDashboard()
    {
        rfbOnly.Text = T("Yalnızca RFB (sonraki paylaşım)", "RFB only (next sharing session)");
        tiles = new[] {
            new StatusTile("Tailscale", "1"), new StatusTile(T("Paylaşım", "Sharing"), "2"),
            new StatusTile(T("Aktif oturum", "Active session"), "session"), new StatusTile(T("Görüntü motoru", "Video engine"), "video")
        };
        layout = overview;
        HelpText(T("Bilgisayarın, her an yanında.","Your computer, wherever you are."));
        dashboard.Margin = new Padding(0, 6, 0, 10);
        dashboard.ColumnStyles.Add(new ColumnStyle(SizeType.Percent, 50));
        dashboard.ColumnStyles.Add(new ColumnStyle(SizeType.Percent, 50));
        for (int i = 0; i < 2; i++) dashboard.RowStyles.Add(new RowStyle(SizeType.Percent, 50));
        for (int i = 0; i < tiles.Length; i++) dashboard.Controls.Add(tiles[i], i % 2, i / 2);
        layout.Controls.Add(dashboard);

        shareActions.Padding = new Padding(12, 4, 12, 10);
        shareActions.AutoSize = false;
        shareActions.Margin = new Padding(4, 0, 0, 0);
        shareActions.Tag = "card";
        layout.Controls.Add(shareActions);
        layout = shareActions;
        CardTitle(T("Uzak masaüstü paylaşımı","Remote desktop sharing"));
        layout.Controls.Add(authorizedSummary);
        layout.Controls.Add(state);
        var actions = new TableLayoutPanel {
            Width = 350, Height = 46, ColumnCount = 2, RowCount = 1, Margin = Padding.Empty
        };
        actions.ColumnStyles.Add(new ColumnStyle(SizeType.Percent, 50));
        actions.ColumnStyles.Add(new ColumnStyle(SizeType.Percent, 50));
        var start = (PanelButton)Button(T("Paylaşımı aç","Start sharing"), Start);
        var stop = (PanelButton)Button(T("Paylaşımı durdur","Stop sharing"), Stop);
        start.Glyph = "2";
        stop.Glyph = "stop";
        foreach (var button in new[] { start, stop })
        {
            button.AutoSize = false;
            button.Dock = DockStyle.Fill;
            button.Margin = new Padding(4);
        }
        actions.Controls.Add(start, 0, 0);
        actions.Controls.Add(stop, 1, 0);
        shareActions.Controls.Add(actions);
    }

    void ResizeDashboard(int width)
    {
        dashboard.Width = width;
        dashboard.Height = (int)Math.Round(200 * Font.Height / 17.0);
        shareActions.Width = Math.Max(120, width - 8);
        shareActions.Height = Math.Max(154, Font.Height * 9);
    }

    void UpdateDashboard()
    {
        Color good = Color.FromArgb(28, 182, 133);
        Color warn = Color.FromArgb(219, 127, 42);
        Color idle = Color.FromArgb(120, 144, 168);
        Color error = Color.FromArgb(213, 61, 83);
        try
        {
            bool ready = TailscaleAddresses().Any();
            tiles[0].UpdateValue(ready ? T("IPv4 hazır","IPv4 ready") : T("Tailscale bağlı değil","Tailscale disconnected"), ready ? good : warn);
        }
        catch (System.Net.NetworkInformation.NetworkInformationException)
        {
            tiles[0].UpdateValue(T("Durum okunamadı","Status unavailable"), error);
        }
        bool active = controlling && current != null;
        tiles[1].UpdateValue(listener != null ? T("Açık","On") : waitingForNetwork ? T("Ağ bekleniyor","Waiting for network") : T("Kapalı","Off"),
            listener != null ? good : waitingForNetwork ? warn : idle);
        tiles[2].UpdateValue(active ? T("1 yetkili oturum","1 authorized session") : T("0 oturum","0 sessions"), active ? good : idle);
        string engine = listener != null ? (video != null ? T("H.264 hazır / RFB","H.264 ready / RFB") : "RFB") :
            rfbOnly.Checked ? "RFB" : T("Otomatik","Auto");
        string profile = active ? activeHeight + "p · " + activeFps + " FPS" :
            Convert.ToString(resolution.SelectedItem).Split('•').Last().Trim() + " · " + Convert.ToString(frameLimit.SelectedItem);
        tiles[3].UpdateValue(engine + " · " + profile + T(" sınırı"," limit"), listener != null ? good : idle);
        authorizedSummary.Text = devices.Items.Count + T(" yetkili telefon"," authorized phones");
        deviceSummary.Text = devices.Items.Count == 0
            ? T("Henüz yetkili telefon yok. Başlamak için güvenli eşleştirmeyi kullanın.","No authorized phones yet. Start with secure pairing.")
            : devices.Items.Count + T(" yetkili telefon · cihaz kimlikleri maskeli"," authorized phones · identities hidden");
        devices.Visible = devices.Items.Count > 0;
        int seconds = Math.Max(0, (int)Math.Ceiling((pairUntil - DateTime.UtcNow).TotalSeconds));
        pairStatus.Text = seconds > 0 ? T("Eşleştirme izni açık · ","Pairing enabled · ") + seconds + T(" sn"," sec") : T("Eşleştirme izni kapalı","Pairing disabled");
    }

    void AddHelp(string title, string text)
    {
        var button = new PanelButton { Text = title, AutoSize = true, Glyph = "+", Tag = "help" };
        StyleButton(button);
        var detail = new Label { Text = text, AutoSize = true, Visible = false, Margin = new Padding(12, 0, 8, 8) };
        button.Click += delegate {
            detail.Visible = !detail.Visible;
            button.Glyph = detail.Visible ? "−" : "+";
            button.Invalidate();
        };
        helpPage.Controls.Add(button);
        helpPage.Controls.Add(detail);
    }

    static Control ThemeSwatches()
    {
        var row = new FlowLayoutPanel { AutoSize = true, WrapContents = false };
        row.Controls.Add(new StatusTile(T("Koyu tema","Dark theme"), "1") { Width = 130, Height = 58, Dock = DockStyle.None, FixedTheme = true });
        row.Controls.Add(new StatusTile(T("Açık tema","Light theme"), "1") { Width = 130, Height = 58, Dock = DockStyle.None, FixedTheme = true, Light = true });
        return row;
    }
}

sealed class StatusTile : Panel
{
    readonly string title, glyph;
    string value = "";
    Color tone = Color.FromArgb(53, 158, 169);
    internal bool Light, FixedTheme;
    internal StatusTile(string title, string glyph)
    {
        this.title = title;
        this.glyph = glyph;
        Dock = DockStyle.Fill;
        Margin = new Padding(4);
        DoubleBuffered = true;
        AccessibleName = title;
    }

    internal void UpdateValue(string text, Color color)
    {
        if (value == text && tone == color) return;
        value = text;
        tone = color;
        AccessibleDescription = text;
        Invalidate();
    }

    protected override void OnPaint(PaintEventArgs e)
    {
        base.OnPaint(e);
        var g = e.Graphics;
        g.SmoothingMode = SmoothingMode.AntiAlias;
        var card = Light ? Color.FromArgb(233, 247, 251) : Color.FromArgb(20, 45, 70);
        PanelArt.Round(g, new Rectangle(1, 1, Width - 3, Height - 3), 12, card, Color.FromArgb(70, tone));
        PanelArt.Icon(g, glyph, 14, 12, tone);
        var ink = Light ? Color.FromArgb(20, 47, 69) : Color.FromArgb(225, 244, 251);
        TextRenderer.DrawText(g, title, Font, new Rectangle(41, 8, Math.Max(1, Width - 49), 28),
            ink, TextFormatFlags.EndEllipsis | TextFormatFlags.VerticalCenter);
        if (value.Length == 0) return;
        using (var strong = new Font(Font.FontFamily, Font.Size + 1, FontStyle.Bold))
            TextRenderer.DrawText(g, value, strong, new Rectangle(13, 37, Math.Max(1, Width - 24), Math.Max(1, Height - 43)),
                ink, TextFormatFlags.WordBreak | TextFormatFlags.VerticalCenter);
    }
}

sealed class PanelButton : Button
{
    internal string Glyph;
    bool hovering;
    protected override void OnMouseEnter(EventArgs e) { base.OnMouseEnter(e); hovering = true; Invalidate(); }
    protected override void OnMouseLeave(EventArgs e) { base.OnMouseLeave(e); hovering = false; Invalidate(); }
    protected override void OnPaint(PaintEventArgs e)
    {
        var g = e.Graphics;
        g.Clear(Parent == null ? BackColor : Parent.BackColor);
        g.SmoothingMode = SmoothingMode.AntiAlias;
        var fill = hovering && Enabled ? ControlPaint.Light(BackColor, .16f) : BackColor;
        PanelArt.Round(g, new Rectangle(1, 1, Width - 3, Height - 3), 9, fill, FlatAppearance.BorderColor);
        int left = 8;
        if (!String.IsNullOrEmpty(Glyph)) { PanelArt.Icon(g, Glyph, left, (Height - 18) / 2, ForeColor); left += 24; }
        TextRenderer.DrawText(g, Text, Font, new Rectangle(left, 0, Math.Max(1, Width - left - 7), Height),
            Enabled ? ForeColor : SystemColors.GrayText, TextFormatFlags.VerticalCenter | TextFormatFlags.EndEllipsis |
            (Equals(Tag, "nav") || Equals(Tag, "help") ? TextFormatFlags.Left : TextFormatFlags.HorizontalCenter));
        if (Focused && ShowFocusCues) ControlPaint.DrawFocusRectangle(g, Rectangle.Inflate(ClientRectangle, -4, -4));
    }

    public override Size GetPreferredSize(Size proposedSize)
    {
        var size = base.GetPreferredSize(proposedSize);
        if (!String.IsNullOrEmpty(Glyph)) size.Width += 21;
        return size;
    }
}

static class PanelArt
{
    internal static void Round(Graphics g, Rectangle r, int radius, Color fill, Color border)
    {
        if (r.Width < radius * 2 || r.Height < radius * 2) return;
        int d = radius * 2;
        using (var path = new GraphicsPath())
        using (var brush = new SolidBrush(fill))
        using (var pen = new Pen(border))
        {
            path.AddArc(r.Left, r.Top, d, d, 180, 90);
            path.AddArc(r.Right - d, r.Top, d, d, 270, 90);
            path.AddArc(r.Right - d, r.Bottom - d, d, d, 0, 90);
            path.AddArc(r.Left, r.Bottom - d, d, d, 90, 90);
            path.CloseFigure();
            g.FillPath(brush, path);
            g.DrawPath(pen, path);
        }
    }

    internal static void Icon(Graphics g, string key, int x, int y, Color color)
    {
        using (var pen = new Pen(color, 1.7f))
        {
            pen.StartCap = pen.EndCap = LineCap.Round;
            if (key == "+" || key == "−" || key == "!")
            {
                if (key == "!") { g.DrawLine(pen, x+8, y+2, x+8, y+11); g.DrawEllipse(pen, x+7, y+14, 2, 2); }
                else { g.DrawLine(pen, x+3, y+8, x+13, y+8); if (key == "+") g.DrawLine(pen, x+8, y+3, x+8, y+13); }
            }
            else if (key == "1")
            {
                for (int i = 0; i < 4; i++) g.DrawRectangle(pen, x+1+8*(i%2), y+1+8*(i/2), 5, 5);
            }
            else if (key == "2")
            {
                g.DrawRectangle(pen, x+2, y+1, 13, 10);
                g.DrawLine(pen, x+8, y+11, x+8, y+16);
                g.DrawLine(pen, x+4, y+16, x+12, y+16);
            }
            else if (key == "session")
            {
                g.DrawEllipse(pen, x + 5, y + 1, 7, 7);
                g.DrawArc(pen, x + 2, y + 9, 13, 10, 180, 180);
            }
            else if (key == "video")
            {
                g.DrawRectangle(pen, x + 1, y + 2, 12, 12);
                g.DrawPolygon(pen, new[] { new Point(x + 13, y + 6), new Point(x + 17, y + 3),
                    new Point(x + 17, y + 13), new Point(x + 13, y + 10) });
            }
            else if (key == "stop")
            {
                g.DrawRectangle(pen, x + 4, y + 4, 9, 9);
            }
            else if (key == "3")
            {
                g.DrawLine(pen, x+2, y+4, x+15, y+4);
                g.DrawLine(pen, x+2, y+12, x+15, y+12);
                g.DrawEllipse(pen, x+5, y+2, 4, 4);
                g.DrawEllipse(pen, x+9, y+10, 4, 4);
            }
            else
            {
                g.DrawPolygon(pen, new[] {new Point(x+8,y+1),new Point(x+15,y+4),new Point(x+13,y+12),
                    new Point(x+8,y+16),new Point(x+3,y+12),new Point(x+1,y+4)});
                g.DrawLines(pen, new[] {new Point(x+5,y+8),new Point(x+7,y+10),new Point(x+11,y+6)});
            }
        }
    }
}
