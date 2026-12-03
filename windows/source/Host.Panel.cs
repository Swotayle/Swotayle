using System;
using System.Drawing;
using System.IO;
using System.Linq;
using System.Windows.Forms;

public partial class Host
{
    readonly Timer panelRefresh = new Timer { Interval = 2000 };
    readonly FlowLayoutPanel navigation = new FlowLayoutPanel();
    readonly Panel viewport = new Panel();
    readonly Label pageTitle = new Label();
    FlowLayoutPanel overview, devicePage, settingsPage, helpPage;
    CheckBox lightTheme;
    FlowLayoutPanel selectedPage;
    Color surface, foreground;
    Image brand;
    Icon brandIcon;

    void BuildShell()
    {
        Text = "SWOTAYLE";
        AutoScaleDimensions = new SizeF(96, 96);
        AutoScaleMode = AutoScaleMode.Dpi;
        Font = new Font("Segoe UI", 10);
        ClientSize = new Size(980, 650);
        MinimumSize = new Size(670, 490);
        StartPosition = FormStartPosition.CenterScreen;

        var shell = new TableLayoutPanel { Dock = DockStyle.Fill, ColumnCount = 2, RowCount = 1, Margin = Padding.Empty };
        shell.ColumnStyles.Add(new ColumnStyle(SizeType.Absolute, 205));
        shell.ColumnStyles.Add(new ColumnStyle(SizeType.Percent, 100));
        Controls.Add(shell);

        navigation.Dock = DockStyle.Fill;
        navigation.FlowDirection = FlowDirection.TopDown;
        navigation.WrapContents = false;
        navigation.AutoScroll = true;
        navigation.Padding = new Padding(12, 18, 8, 12);
        navigation.Margin = Padding.Empty;
        navigation.Tag = "surface";
        shell.Controls.Add(navigation, 0, 0);

        var logo = new PictureBox { Width = 172, Height = 58, SizeMode = PictureBoxSizeMode.Zoom, Margin = new Padding(4, 0, 0, 12) };
        using (var stream = typeof(Host).Assembly.GetManifestResourceStream("Swotayle.Logo"))
            if (stream != null)
                using (var image = Image.FromStream(stream)) brand = new Bitmap(image);
        logo.Image = brand;
        brandIcon = Icon.ExtractAssociatedIcon(Application.ExecutablePath);
        if (brandIcon != null) Icon = brandIcon;
        navigation.Controls.Add(logo);
        var main = new Panel { Dock = DockStyle.Fill, Margin = Padding.Empty, Padding = new Padding(20, 14, 20, 14) };
        shell.Controls.Add(main, 1, 0);
        pageTitle.Dock = DockStyle.Top;
        pageTitle.Height = 56;
        pageTitle.Font = new Font("Segoe UI", 22, FontStyle.Bold);
        viewport.Dock = DockStyle.Fill;
        main.Controls.Add(viewport);
        main.Controls.Add(pageTitle);
        var emergency = new PanelButton { Text = T("ACİL KES • Paylaşımı kapat","EMERGENCY STOP • Turn off sharing"), AutoSize = true, Dock = DockStyle.Bottom, Tag = "danger", Glyph = "!" };
        StyleButton(emergency);
        emergency.Click += delegate { StopSharing("emergency_stop"); RefreshIndicators(); };
        main.Controls.Add(emergency);
        overview = AddPage(T("Genel Bakış","Overview"));
        devicePage = AddPage(T("Cihazlar","Devices"));
        settingsPage = AddPage(T("Ayarlar","Settings"));
        helpPage = AddPage(T("Güvenlik ve Yardım","Security and Help"));
    }

    FlowLayoutPanel AddPage(string title)
    {
        var panel = new FlowLayoutPanel {
            Dock = DockStyle.Fill, FlowDirection = FlowDirection.TopDown, WrapContents = false,
            AutoScroll = true, Padding = new Padding(16), Visible = false, Tag = "surface"
        };
        var button = new PanelButton { Text = title, Glyph = navigation.Controls.Count.ToString(), Width = 172, TextAlign = ContentAlignment.MiddleLeft, Tag = "nav" };
        StyleButton(button);
        button.Click += delegate { ShowPage(panel, title); };
        navigation.Controls.Add(button);
        viewport.Controls.Add(panel);
        return panel;
    }

    void ShowPage(FlowLayoutPanel page, string title)
    {
        if (selectedPage != null) selectedPage.Visible = false;
        selectedPage = page;
        pageTitle.Text = title == T("Genel Bakış","Overview") ? T("Kontrol Merkezi","Control Center") : title;
        page.Visible = true;
        page.BringToFront();
        ApplyTheme();
    }

    void CardTitle(string title)
    {
        layout.Controls.Add(new Label {
            Text = title, AutoSize = true, Font = new Font("Segoe UI", 13, FontStyle.Bold),
            Margin = new Padding(4, 10, 4, 6)
        });
    }

    void StyleButton(Button button)
    {
        button.FlatStyle = FlatStyle.Flat;
        button.FlatAppearance.BorderSize = 1;
        button.MinimumSize = new Size(0, 35);
        button.Padding = new Padding(9, 0, 9, 0);
        button.Margin = new Padding(4, 4, 4, 4);
        button.Cursor = Cursors.Hand;
    }

    void FinishShell(CheckBox reveal)
    {
        devices.DrawMode = DrawMode.OwnerDrawFixed;
        devices.ItemHeight = Font.Height + 12;
        devices.DrawItem += delegate(object sender, DrawItemEventArgs args) {
            if (args.Index < 0) return;
            args.DrawBackground();
            var caption = T("Telefon ","Phone ") + (args.Index + 1) + "   •••• •••• ••••";
            TextRenderer.DrawText(args.Graphics, caption, devices.Font, args.Bounds,
                (args.State & DrawItemState.Selected) != 0 ? SystemColors.HighlightText : foreground,
                TextFormatFlags.VerticalCenter | TextFormatFlags.Left);
            args.DrawFocusRectangle();
        };

        lightTheme = new CheckBox { AutoSize = true, Text = T("Açık tema","Light theme") };
        var preference = Path.Combine(folder, "panel-theme.txt");
        try { lightTheme.Checked = File.Exists(preference) && File.ReadAllText(preference) == "light"; }
        catch (IOException) { }
        catch (UnauthorizedAccessException) { }
        lightTheme.CheckedChanged += delegate {
            ApplyTheme();
            try { File.WriteAllText(preference, lightTheme.Checked ? "light" : "dark"); }
            catch (IOException) { MessageBox.Show(this, T("Tema tercihi kaydedilemedi.","Could not save the theme preference."), Text); }
            catch (UnauthorizedAccessException) { MessageBox.Show(this, T("Tema tercihi kaydedilemedi.","Could not save the theme preference."), Text); }
        };
        layout = settingsPage; CardTitle(T("Görünüm","Appearance")); settingsPage.Controls.Add(lightTheme);
        settingsPage.Controls.Add(ThemeSwatches());

        AddHelp(T("Güvenli cihaz eşleştirme","Secure device pairing"), T("Windows panelinden 60 saniyelik izin verin. Telefon kodunu karşılaştırın ve isteği panelde onaylayın.","Allow pairing for 60 seconds in the Windows panel. Compare the phone code and approve the request there."));
        AddHelp(T("Şifreli bağlantı","Encrypted connection"), T("Kontrol ve görüntü bağlantıları karşılıklı TLS ile korunur. Cihaz kimliği eşleştirme sırasında doğrulanır.","Control and video connections use mutual TLS. Device identity is verified during pairing."));
        AddHelp(T("Tailscale bağlantısı","Tailscale connection"), T("Telefon ve bilgisayar birbirine erişebilen yetkili Tailscale cihazları olmalıdır.","The phone and PC must be authorized Tailscale devices that can reach each other."));
        AddHelp(T("Kişisel veri ve gizlilik","Personal data and privacy"), T("Doğrulama kodunu yalnızca eşleştirme sırasında gösterin. Paylaşım açıkken yetkili telefon masaüstünü görebilir.","Reveal the verification code only while pairing. An authorized phone can see the desktop while sharing is on."));
        AddHelp(T("Acil Kes","Emergency Stop"), T("Açık oturumu ve paylaşımı hemen kapatır. Ağ geri geldiğinde paylaşımı kendiliğinden açmaz.","Closes the current session and stops sharing immediately. Sharing does not resume when the network returns."));
        AddHelp(T("Cihaz yetkisini iptal etme","Revoking device access"), T("Cihazlar bölümünden yetkiyi kaldırabilirsiniz. Açık paylaşım da durdurulur.","Revoke authorization from Devices. Active sharing also stops."));
        AddHelp(T("Sık karşılaşılan bağlantı sorunları","Common connection issues"), T("Tailscale IPv4 hazır değilse Tailscale oturumunu ve özel ağ erişimini kontrol edin.","If Tailscale IPv4 is unavailable, check Tailscale sign-in and private network access."));
        AddLanguageSelector();
        layout = helpPage;
        HelpText(T("Destek: serdarbbl53@gmail.com","Support: serdarbbl53@gmail.com"));
        devicePage.VisibleChanged += delegate { if (!devicePage.Visible) reveal.Checked = false; };
        viewport.Resize += delegate { ResizeRows(); };
        panelRefresh.Tick += delegate { RefreshIndicators(); };
        FormClosed += delegate {
            panelRefresh.Dispose();
            if (brand != null) brand.Dispose();
            if (brandIcon != null) brandIcon.Dispose();
        };
        ShowPage(overview, T("Genel Bakış","Overview"));
        ResizeRows();
        RefreshIndicators();
        panelRefresh.Start();
    }

    void HelpText(string text)
    {
        layout.Controls.Add(new Label { Text = text, AutoSize = true, Tag = "wrap", Margin = new Padding(4, 4, 4, 10) });
    }

    void ResizeRows()
    {
        int width = Math.Max(120, viewport.ClientSize.Width - 65);
        devices.Width = Math.Min(width, 550);
        state.MaximumSize = new Size(width, 0);
        foreach (var page in new[] { devicePage, settingsPage, helpPage })
            foreach (Control item in page.Controls)
                if (item is Label || item is Button) item.MaximumSize = new Size(width, 0);
        ResizeDashboard(width);
    }

    void RefreshIndicators()
    {
        UpdateDashboard();
    }

    void ApplyTheme()
    {
        bool light = lightTheme != null && lightTheme.Checked;
        surface = light ? Color.White : Color.FromArgb(22, 39, 59);
        foreground = light ? Color.FromArgb(17, 41, 62) : Color.FromArgb(230, 244, 247);
        UpdateCaptionTheme(light);
        PaintControl(this, light ? Color.FromArgb(232, 242, 246) : Color.FromArgb(12, 25, 42), light);
    }

    void PaintControl(Control control, Color background, bool light)
    {
        if (Equals(control.Tag, "surface")) background = surface;
        if (Equals(control.Tag, "card"))
            background = light ? Color.FromArgb(233, 247, 251) : Color.FromArgb(20, 45, 70);
        control.BackColor = background;
        control.ForeColor = foreground;
        var tile = control as StatusTile; if (tile != null && !tile.FixedTheme) tile.Light = light;
        var button = control as Button;
        if (button != null)
        {
            bool danger = Equals(button.Tag, "danger");
            bool nav = Equals(button.Tag, "nav");
            bool selected = nav && button.Text == (selectedPage == overview ? T("Genel Bakış","Overview") : pageTitle.Text);
            button.BackColor = danger ? Color.FromArgb(172, 32, 58) :
                selected ? Color.FromArgb(16, 112, 114) :
                nav ? surface : light ? Color.FromArgb(211, 244, 240) : Color.FromArgb(23, 75, 83);
            button.ForeColor = danger || selected ? Color.White : foreground;
            button.FlatAppearance.BorderColor = danger ? Color.FromArgb(226, 88, 106) : Color.FromArgb(49, 137, 137);
        }
        else if (control is ComboBox || control is ListBox) control.BackColor = surface;
        foreach (Control child in control.Controls) PaintControl(child, background, light);
        control.Invalidate();
    }

    [System.Runtime.InteropServices.DllImport("dwmapi.dll")]
    static extern int DwmSetWindowAttribute(IntPtr window, int attribute, ref int value, int size);

    void UpdateCaptionTheme(bool light)
    {
        if (!IsHandleCreated) return;
        int dark = light ? 0 : 1;
        if (DwmSetWindowAttribute(Handle, 20, ref dark, sizeof(int)) != 0)
            DwmSetWindowAttribute(Handle, 19, ref dark, sizeof(int));
    }

    protected override void OnHandleCreated(EventArgs e)
    {
        base.OnHandleCreated(e);
        UpdateCaptionTheme(lightTheme != null && lightTheme.Checked);
    }

    static bool english;
    internal static string T(string tr, string en) { return english ? en : tr; }

    void LoadPanelLanguage()
    {
        try { english = File.ReadAllText(Path.Combine(folder, "panel-language.txt")) == "en"; }
        catch (IOException) { english = false; }
        catch (UnauthorizedAccessException) { english = false; }
    }

    void AddLanguageSelector()
    {
        layout = settingsPage;
        CardTitle(T("Dil", "Language"));
        var picker = new ComboBox { Width = 180, DropDownStyle = ComboBoxStyle.DropDownList };
        picker.Items.AddRange(new object[] { "Türkçe", "English" });
        var path = Path.Combine(folder, "panel-language.txt");
        int initial = english ? 1 : 0;
        try { initial = File.ReadAllText(path) == "en" ? 1 : 0; }
        catch (IOException) { }
        catch (UnauthorizedAccessException) { }
        picker.SelectedIndex = initial;
        var notice = new Label { AutoSize = true };
        if (initial != (english ? 1 : 0))
            notice.Text = T("Dil panel yeniden açıldığında değişir.", "Language changes when the panel is reopened.");
        picker.SelectionChangeCommitted += delegate {
            try
            {
                File.WriteAllText(path, picker.SelectedIndex == 1 ? "en" : "tr");
                notice.Text = picker.SelectedIndex == (english ? 1 : 0) ? "" :
                    T("Dil panel yeniden açıldığında değişir.", "Language changes when the panel is reopened.");
            }
            catch (IOException) { notice.Text = T("Dil tercihi kaydedilemedi.", "Could not save the language preference."); }
            catch (UnauthorizedAccessException) { notice.Text = T("Dil tercihi kaydedilemedi.", "Could not save the language preference."); }
        };
        settingsPage.Controls.Add(picker);
        settingsPage.Controls.Add(notice);
    }
}
