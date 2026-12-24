using System.Drawing.Drawing2D;
using System.Drawing.Text;
using System.Runtime.InteropServices;

namespace RujiuHelper.Ui;

/// <summary>
/// 暖纸 / 锈橙设计令牌。色值与 Android 端 RujiuTokens.kt 的 RujiuLightColors（accent #8C3F22、
/// onAccent #FFFBF5、accentSoft #F2E0D3、surface #F4EDE1、surfaceElevated #FFFBF4 等）保持一致。
/// WinForms 不自带设计系统，所有自绘控件与 MainForm 只读这里的语义名。
/// </summary>
internal static class Theme
{
    // 纸面 / 卡片
    public static readonly Color Surface = Color.FromArgb(0xF4, 0xED, 0xE1);
    public static readonly Color SurfaceElevated = Color.FromArgb(0xFF, 0xFB, 0xF4);
    public static readonly Color Card = SurfaceElevated;

    // 墨色
    public static readonly Color Label = Color.FromArgb(0x1D, 0x1D, 0x1F);
    public static readonly Color LabelSecondary = Color.FromArgb(0x5F, 0x59, 0x52);
    public static readonly Color LabelTertiary = Color.FromArgb(0x60, 0x5A, 0x52);

    // 分隔 / 描边
    public static readonly Color Separator = Color.FromArgb(0xD6, 0xCC, 0xBF);
    public static readonly Color CardBorder = Color.FromArgb(0xDF, 0xD3, 0xC4);
    public static readonly Color Hairline = Color.FromArgb(0xEC, 0xE3, 0xD7);

    // 强调
    public static readonly Color Accent = Color.FromArgb(0x8C, 0x3F, 0x22);
    public static readonly Color AccentHover = Color.FromArgb(0x7A, 0x35, 0x1C);
    public static readonly Color AccentPressed = Color.FromArgb(0x66, 0x2B, 0x16);
    public static readonly Color OnAccent = Color.FromArgb(0xFF, 0xFB, 0xF5);
    public static readonly Color AccentSoft = Color.FromArgb(0xF2, 0xE0, 0xD3);
    public static readonly Color Fill = Color.FromArgb(0xED, 0xE4, 0xD7);
    public static readonly Color FillStrong = Color.FromArgb(0xDE, 0xD2, 0xC2);

    // 语义
    public static readonly Color Success = Color.FromArgb(0x1F, 0x6B, 0x3B);
    public static readonly Color SuccessSoft = Color.FromArgb(0xDD, 0xEB, 0xDD);
    public static readonly Color Warning = Color.FromArgb(0x8A, 0x4B, 0x08);
    public static readonly Color WarningSoft = Color.FromArgb(0xF8, 0xE7, 0xC8);
    public static readonly Color Destructive = Color.FromArgb(0xB3, 0x26, 0x1E);
    public static readonly Color DestructiveSoft = Color.FromArgb(0xF6, 0xDE, 0xD9);

    // 禁用 / 输入
    public static readonly Color DisabledFill = Color.FromArgb(0xEC, 0xE4, 0xD8);
    public static readonly Color DisabledText = Color.FromArgb(0x9C, 0x92, 0x85);
    public static readonly Color InputFill = Color.White;
    public static readonly Color InputBorder = Color.FromArgb(0xDD, 0xD1, 0xC1);

    public static readonly Color ShadowSoft = Color.FromArgb(0x12, 0x3A, 0x2A, 0x1A);

    public const string UiFamily = "Microsoft YaHei UI";
    public const string MonoFamily = "Consolas";

    /// <summary>逻辑像素 → 物理像素的倍率，来自系统 DPI（本机 125% 即 1.25）。</summary>
    public static float Scale { get; set; } = 1f;

    public static float Sf(float px) => px * Scale;
    public static int S(int px) => (int)Math.Round(px * Scale);
    public static Size Sz(int w, int h) => new(S(w), S(h));
    public static Padding Pad(int left, int top, int right, int bottom) =>
        new(S(left), S(top), S(right), S(bottom));

    private static readonly Dictionary<(int Size, FontStyle Style, bool Mono), Font> Fonts = new();

    public static Font Font(float logicalPx, FontStyle style = FontStyle.Regular, bool mono = false)
    {
        var px = Math.Max(1, (int)Math.Round(Sf(logicalPx)));
        var key = (px, style, mono);
        if (Fonts.TryGetValue(key, out var font))
        {
            return font;
        }

        font = new Font(mono ? MonoFamily : UiFamily, px, style, GraphicsUnit.Pixel);
        Fonts[key] = font;
        return font;
    }

    public static Font Title => Font(28, FontStyle.Bold);
    public static Font Section => Font(17, FontStyle.Bold);
    public static Font Body => Font(14);
    public static Font BodyBold => Font(14, FontStyle.Bold);
    public static Font Secondary => Font(13);
    public static Font SecondaryBold => Font(13, FontStyle.Bold);
    public static Font Caption => Font(12);
    public static Font CaptionBold => Font(12, FontStyle.Bold);
    public static Font PrimaryButton => Font(15, FontStyle.Bold);
    public static Font Button => Font(14, FontStyle.Bold);
    public static Font Mono => Font(13, FontStyle.Regular, mono: true);
    public static Font Avatar => Font(14, FontStyle.Bold);
    public static Font Seal => Font(26, FontStyle.Bold);
    public static Font DisplaySeal => Font(34, FontStyle.Bold);

    [DllImport("user32.dll")]
    private static extern uint GetDpiForSystem();

    [DllImport("user32.dll", SetLastError = true)]
    private static extern bool DestroyIcon(IntPtr hIcon);

    public static float DetectDpiScale()
    {
        try
        {
            var dpi = GetDpiForSystem();
            if (dpi >= 96)
            {
                return dpi / 96f;
            }
        }
        catch
        {
            // Older Windows builds: fall through to the GDI screen DC.
        }

        try
        {
            using var g = Graphics.FromHwnd(IntPtr.Zero);
            return Math.Max(1f, g.DpiX / 96f);
        }
        catch
        {
            return 1f;
        }
    }

    public static GraphicsPath RoundedRect(RectangleF bounds, float radius)
    {
        var path = new GraphicsPath();
        var diameter = Math.Min(radius * 2f, Math.Min(bounds.Width, bounds.Height));
        if (diameter <= 1f)
        {
            path.AddRectangle(bounds);
            return path;
        }

        var arc = new RectangleF(bounds.X, bounds.Y, diameter, diameter);
        path.AddArc(arc, 180, 90);
        arc.X = bounds.Right - diameter;
        path.AddArc(arc, 270, 90);
        arc.Y = bounds.Bottom - diameter;
        path.AddArc(arc, 0, 90);
        arc.X = bounds.X;
        path.AddArc(arc, 90, 90);
        path.CloseFigure();
        return path;
    }

    public static Color Blend(Color a, Color b, float amountB)
    {
        amountB = Math.Clamp(amountB, 0f, 1f);
        return Color.FromArgb(
            (int)Math.Round(a.R + (b.R - a.R) * amountB),
            (int)Math.Round(a.G + (b.G - a.G) * amountB),
            (int)Math.Round(a.B + (b.B - a.B) * amountB));
    }

    /// <summary>小尺寸的“旧”字印章图标：暖橙底 + 奶白字，作为窗口/任务栏与空态的同一符号。</summary>
    public static Icon? CreateAppIcon()
    {
        try
        {
            const int size = 64;
            using var bmp = new Bitmap(size, size);
            using (var g = Graphics.FromImage(bmp))
            {
                g.SmoothingMode = SmoothingMode.AntiAlias;
                g.TextRenderingHint = TextRenderingHint.AntiAliasGridFit;
                g.Clear(Color.Transparent);
                using var path = RoundedRect(new RectangleF(4, 4, 56, 56), 16);
                using var brush = new SolidBrush(Accent);
                g.FillPath(brush, path);
                using var font = new Font(UiFamily, 34f, FontStyle.Bold, GraphicsUnit.Pixel);
                using var format = new StringFormat { Alignment = StringAlignment.Center, LineAlignment = StringAlignment.Center };
                g.DrawString("旧", font, new SolidBrush(OnAccent), new RectangleF(4, 1, 56, 60), format);
            }

            var handle = bmp.GetHicon();
            try
            {
                using var temp = Icon.FromHandle(handle);
                return (Icon)temp.Clone();
            }
            finally
            {
                DestroyIcon(handle);
            }
        }
        catch
        {
            return null;
        }
    }
}

/// <summary>GDI+ 小图标，全部矢量绘制，避免把系统 emoji 字体混进暖纸界面。</summary>
internal enum Glyph
{
    None,
    Search,
    Refresh,
    Copy,
    Check,
    Download,
    ArrowRight,
    Close,
    ChevronDown,
    Alert,
    Qr,
}

internal static class Glyphs
{
    public static void Draw(Graphics g, Glyph glyph, RectangleF r, Color color)
    {
        if (glyph == Glyph.None)
        {
            return;
        }

        var previous = g.SmoothingMode;
        g.SmoothingMode = SmoothingMode.AntiAlias;
        using var pen = new Pen(color, Math.Max(1.4f, Theme.Sf(1.7f)))
        {
            StartCap = LineCap.Round,
            EndCap = LineCap.Round,
            LineJoin = LineJoin.Round,
        };

        var cx = r.X + r.Width / 2f;
        var cy = r.Y + r.Height / 2f;
        var s = Math.Min(r.Width, r.Height);

        switch (glyph)
        {
            case Glyph.Search:
            {
                var circle = new RectangleF(cx - s * 0.34f, cy - s * 0.36f, s * 0.48f, s * 0.48f);
                g.DrawEllipse(pen, circle);
                g.DrawLine(pen, cx + s * 0.06f, cy + s * 0.08f, cx + s * 0.34f, cy + s * 0.36f);
                break;
            }
            case Glyph.Refresh:
            {
                var rr = s * 0.33f;
                var arc = new RectangleF(cx - rr, cy - rr, rr * 2, rr * 2);
                g.DrawArc(pen, arc, -52, 292);
                var a = -52 * Math.PI / 180;
                var px = cx + rr * (float)Math.Cos(a);
                var py = cy + rr * (float)Math.Sin(a);
                var tx = -(float)Math.Sin(a);
                var ty = (float)Math.Cos(a);
                var nx = (float)Math.Cos(a);
                var ny = (float)Math.Sin(a);
                const float length = 0.24f;
                const float wing = 0.17f;
                g.DrawLine(pen, px, py, px - tx * s * length + nx * s * wing, py - ty * s * length + ny * s * wing);
                g.DrawLine(pen, px, py, px - tx * s * length - nx * s * wing, py - ty * s * length - ny * s * wing);
                break;
            }
            case Glyph.Copy:
            {
                using var back = Theme.RoundedRect(new RectangleF(cx - s * 0.34f, cy - s * 0.36f, s * 0.48f, s * 0.54f), s * 0.09f);
                using var front = Theme.RoundedRect(new RectangleF(cx - s * 0.12f, cy - s * 0.16f, s * 0.48f, s * 0.54f), s * 0.09f);
                g.DrawPath(pen, back);
                g.FillPath(new SolidBrush(color), front);
                g.DrawPath(pen, front);
                break;
            }
            case Glyph.Check:
            {
                g.DrawLines(pen, new[]
                {
                    new PointF(cx - s * 0.34f, cy + s * 0.02f),
                    new PointF(cx - s * 0.08f, cy + s * 0.28f),
                    new PointF(cx + s * 0.36f, cy - s * 0.25f),
                });
                break;
            }
            case Glyph.Download:
            {
                g.DrawLine(pen, cx, cy - s * 0.34f, cx, cy + s * 0.14f);
                g.DrawLines(pen, new[]
                {
                    new PointF(cx - s * 0.2f, cy - s * 0.04f),
                    new PointF(cx, cy + s * 0.16f),
                    new PointF(cx + s * 0.2f, cy - s * 0.04f),
                });
                g.DrawLines(pen, new[]
                {
                    new PointF(cx - s * 0.34f, cy + s * 0.22f),
                    new PointF(cx - s * 0.34f, cy + s * 0.36f),
                    new PointF(cx + s * 0.34f, cy + s * 0.36f),
                    new PointF(cx + s * 0.34f, cy + s * 0.22f),
                });
                break;
            }
            case Glyph.ArrowRight:
            {
                g.DrawLine(pen, cx - s * 0.32f, cy, cx + s * 0.28f, cy);
                g.DrawLines(pen, new[]
                {
                    new PointF(cx + s * 0.06f, cy - s * 0.22f),
                    new PointF(cx + s * 0.3f, cy),
                    new PointF(cx + s * 0.06f, cy + s * 0.22f),
                });
                break;
            }
            case Glyph.Close:
            {
                g.DrawLine(pen, cx - s * 0.26f, cy - s * 0.26f, cx + s * 0.26f, cy + s * 0.26f);
                g.DrawLine(pen, cx + s * 0.26f, cy - s * 0.26f, cx - s * 0.26f, cy + s * 0.26f);
                break;
            }
            case Glyph.ChevronDown:
            {
                g.DrawLines(pen, new[]
                {
                    new PointF(cx - s * 0.28f, cy - s * 0.14f),
                    new PointF(cx, cy + s * 0.16f),
                    new PointF(cx + s * 0.28f, cy - s * 0.14f),
                });
                break;
            }
            case Glyph.Alert:
            {
                var rr = s * 0.36f;
                g.DrawEllipse(pen, cx - rr, cy - rr, rr * 2, rr * 2);
                g.DrawLine(pen, cx, cy - s * 0.17f, cx, cy + s * 0.05f);
                g.FillEllipse(new SolidBrush(color), cx - s * 0.06f, cy + s * 0.14f, s * 0.12f, s * 0.12f);
                break;
            }
            case Glyph.Qr:
            {
                using var b = new SolidBrush(color);
                float q = s * 0.11f;
                void Square(float x, float y)
                {
                    g.FillRectangle(b, x, y, q * 2.2f, q * 2.2f);
                    using var hole = new SolidBrush(Color.White);
                    g.FillRectangle(hole, x + q * 0.65f, y + q * 0.65f, q * 0.9f, q * 0.9f);
                }

                Square(cx - s * 0.36f, cy - s * 0.36f);
                Square(cx + s * 0.12f, cy - s * 0.36f);
                Square(cx - s * 0.36f, cy + s * 0.12f);
                g.FillRectangle(b, cx + s * 0.14f, cy + s * 0.14f, s * 0.07f, s * 0.07f);
                g.FillRectangle(b, cx + s * 0.26f, cy + s * 0.26f, s * 0.1f, s * 0.1f);
                g.FillRectangle(b, cx + s * 0.26f, cy + s * 0.08f, s * 0.08f, s * 0.08f);
                g.FillRectangle(b, cx + s * 0.06f, cy + s * 0.26f, s * 0.07f, s * 0.07f);
                break;
            }
        }

        g.SmoothingMode = previous;
    }
}
