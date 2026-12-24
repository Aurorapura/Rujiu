using System.Drawing.Drawing2D;
using QRCoder;

namespace RujiuHelper.Ui;

internal enum StagePhase
{
    Idle,
    Waiting,
    Delivered,
    Expired,
    Unavailable,
}

/// <summary>
/// 二维码舞台：Idle 空态引导 / Waiting 白底整数模块二维码 / Delivered、Expired 覆盖层。
/// 只在 Waiting 且拿到链接时画二维码；送达或过期后不残留旧二维码。链接有效期仍由 TransferServer 决定。
/// </summary>
internal sealed class QrStage : Control
{
    private readonly RoundedButton _action = new()
    {
        Variant = ButtonVariant.Secondary,
        Text = "重新生成二维码",
        Glyph = Glyph.Refresh,
        Visible = false,
        Width = Theme.S(196),
        Height = Theme.S(42),
        LogicalRadius = 10f,
        Backdrop = Theme.SuccessSoft,
    };

    private StagePhase _phase = StagePhase.Idle;
    private string? _link;
    private Image? _qrImage;
    private string? _qrKey;

    public event EventHandler? RegenerateClicked;

    public QrStage()
    {
        SetStyle(
            ControlStyles.UserPaint | ControlStyles.AllPaintingInWmPaint |
            ControlStyles.OptimizedDoubleBuffer | ControlStyles.ResizeRedraw,
            true);
        BackColor = Theme.Card;
        TabStop = false;
        AccessibleRole = AccessibleRole.Graphic;
        AccessibleName = "二维码区域";
        _action.Click += (_, _) => RegenerateClicked?.Invoke(this, EventArgs.Empty);
        Controls.Add(_action);
    }

    public StagePhase Phase => _phase;

    public void SetPhase(StagePhase phase, string? link = null)
    {
        if (_phase == phase && string.Equals(_link, link, StringComparison.Ordinal))
        {
            Invalidate();
            return;
        }

        _phase = phase;
        _link = link;

        if (phase != StagePhase.Waiting)
        {
            ClearQr();
        }

        AccessibleName = phase switch
        {
            StagePhase.Waiting => "一次性二维码已就绪，请用手机如旧扫描",
            StagePhase.Delivered => "手机已收到，请回到如旧完成导入",
            StagePhase.Expired => "二维码已过期，请重新生成",
            StagePhase.Unavailable => "未找到可用的局域网地址，请重新检测",
            _ => "二维码区域，等待导出",
        };

        _action.Visible = phase is StagePhase.Delivered or StagePhase.Expired or StagePhase.Unavailable;
        if (_action.Visible)
        {
            _action.Variant = phase == StagePhase.Delivered ? ButtonVariant.Secondary : ButtonVariant.Primary;
            _action.Backdrop = phase == StagePhase.Delivered ? Theme.SuccessSoft : Theme.WarningSoft;
            _action.Text = phase == StagePhase.Unavailable ? "重新检测网络" : "重新生成二维码";
            _action.Glyph = Glyph.Refresh;
            _action.Width = Theme.S(196);
            _action.Height = Theme.S(42);
            _action.AccessibleName = "重新生成二维码";
            PositionAction();
            _action.BringToFront();
        }

        Invalidate();
    }

    private void ClearQr()
    {
        _qrImage?.Dispose();
        _qrImage = null;
        _qrKey = null;
    }

    private void PositionAction()
    {
        if (Width <= 0 || Height <= 0)
        {
            return;
        }

        var centerY = Height / 2;
        _action.Location = new Point(
            Math.Max(Theme.S(8), (Width - _action.Width) / 2),
            Math.Min(Height - _action.Height - Theme.S(8), centerY + Theme.S(40)));
    }

    protected override void OnResize(EventArgs e)
    {
        base.OnResize(e);
        PositionAction();
        Invalidate();
    }

    protected override void OnPaint(PaintEventArgs e)
    {
        var g = e.Graphics;
        g.Clear(Theme.Card);
        g.SmoothingMode = SmoothingMode.AntiAlias;

        switch (_phase)
        {
            case StagePhase.Waiting:
                DrawWaiting(g);
                break;
            case StagePhase.Delivered:
            case StagePhase.Expired:
            case StagePhase.Unavailable:
                DrawOverlay(g, _phase);
                break;
            default:
                DrawIdle(g);
                break;
        }
    }

    private void DrawIdle(Graphics g)
    {
        var rect = new RectangleF(Theme.Sf(1.5f), Theme.Sf(1.5f), Width - Theme.Sf(3f), Height - Theme.Sf(3f));
        using (var path = Theme.RoundedRect(rect, Theme.Sf(16f)))
        {
            using var fill = new SolidBrush(Theme.Blend(Theme.Card, Theme.Fill, 0.32f));
            g.FillPath(fill, path);
            using var border = new Pen(Theme.CardBorder, Theme.Sf(1.4f)) { DashStyle = DashStyle.Custom, DashPattern = new[] { 4f, 3f } };
            g.DrawPath(border, path);
        }

        var hasChips = Height >= Theme.S(220);
        var blockH = hasChips ? Theme.S(136) : Theme.S(108);
        var top = Math.Max(Theme.S(8), (Height - blockH) / 2);
        var sealD = Theme.S(52);
        var sealRect = new RectangleF((Width - sealD) / 2f, top, sealD, sealD);
        using (var sealPath = Theme.RoundedRect(sealRect, Theme.Sf(15f)))
        using (var sealBrush = new SolidBrush(Theme.AccentSoft))
        {
            g.FillPath(sealBrush, sealPath);
        }

        TextRenderer.DrawText(
            g,
            "旧",
            Theme.Seal,
            Rectangle.Round(sealRect),
            Theme.Accent,
            TextFormatFlags.HorizontalCenter | TextFormatFlags.VerticalCenter | TextFormatFlags.NoPrefix | TextFormatFlags.SingleLine);

        var titleRect = new Rectangle(Theme.S(16), top + Theme.S(61), Math.Max(1, Width - Theme.S(32)), Theme.S(24));
        TextRenderer.DrawText(
            g,
            "在左侧选择一个会话",
            Theme.Font(15f, FontStyle.Bold),
            titleRect,
            Theme.Label,
            TextFormatFlags.HorizontalCenter | TextFormatFlags.VerticalCenter | TextFormatFlags.NoPrefix | TextFormatFlags.SingleLine | TextFormatFlags.EndEllipsis);

        var detailRect = new Rectangle(Theme.S(16), top + Theme.S(87), Math.Max(1, Width - Theme.S(32)), Theme.S(20));
        TextRenderer.DrawText(
            g,
            "导出后，这里会出现一次性二维码",
            Theme.Secondary,
            detailRect,
            Theme.LabelSecondary,
            TextFormatFlags.HorizontalCenter | TextFormatFlags.VerticalCenter | TextFormatFlags.NoPrefix | TextFormatFlags.SingleLine | TextFormatFlags.EndEllipsis);

        if (!hasChips)
        {
            return;
        }

        var chips = new[] { "1 选会话", "2 导出", "3 手机扫码" };
        var chipFont = Theme.Caption;
        var gap = Theme.S(8);
        var widths = new int[chips.Length];
        var total = 0;
        for (var i = 0; i < chips.Length; i++)
        {
            var size = TextRenderer.MeasureText(chips[i], chipFont, new Size(int.MaxValue, int.MaxValue), TextFormatFlags.NoPrefix | TextFormatFlags.SingleLine);
            widths[i] = size.Width + Theme.S(18);
            total += widths[i] + (i > 0 ? gap : 0);
        }

        var x = Math.Max(Theme.S(8), (Width - total) / 2);
        var y = top + Theme.S(114);
        var h = Theme.S(24);
        for (var i = 0; i < chips.Length; i++)
        {
            var r = new RectangleF(x, y, widths[i], h);
            using (var path = Theme.RoundedRect(r, h / 2f))
            using (var brush = new SolidBrush(Theme.Fill))
            {
                g.FillPath(brush, path);
            }

            TextRenderer.DrawText(
                g,
                chips[i],
                chipFont,
                Rectangle.Round(r),
                Theme.LabelSecondary,
                TextFormatFlags.HorizontalCenter | TextFormatFlags.VerticalCenter | TextFormatFlags.NoPrefix | TextFormatFlags.SingleLine);
            x += widths[i] + gap;
        }
    }

    private void DrawWaiting(Graphics g)
    {
        var plate = Math.Max(1, Math.Min(Width, Height) - Theme.S(4));
        var plateRect = new RectangleF((Width - plate) / 2f, (Height - plate) / 2f, plate, plate);
        using (var path = Theme.RoundedRect(plateRect, Theme.Sf(16f)))
        {
            using var fill = new SolidBrush(Color.White);
            g.FillPath(fill, path);
            using var border = new Pen(Theme.CardBorder, Theme.Sf(1f));
            g.DrawPath(border, path);
        }

        var maxSide = plate - Theme.S(28);
        if (string.IsNullOrEmpty(_link))
        {
            TextRenderer.DrawText(
                g,
                "正在准备二维码…",
                Theme.Secondary,
                Rectangle.Round(plateRect),
                Theme.LabelSecondary,
                TextFormatFlags.HorizontalCenter | TextFormatFlags.VerticalCenter | TextFormatFlags.NoPrefix);
            return;
        }

        Image? image;
        try
        {
            image = GetQrImage(_link, maxSide);
        }
        catch
        {
            image = null;
        }

        if (image is null)
        {
            TextRenderer.DrawText(
                g,
                "二维码生成失败，请重新生成",
                Theme.Secondary,
                Rectangle.Round(plateRect),
                Theme.Destructive,
                TextFormatFlags.HorizontalCenter | TextFormatFlags.VerticalCenter | TextFormatFlags.NoPrefix);
            return;
        }

        g.InterpolationMode = InterpolationMode.NearestNeighbor;
        g.PixelOffsetMode = PixelOffsetMode.Half;
        g.DrawImageUnscaled(image, (Width - image.Width) / 2, (Height - image.Height) / 2);
    }

    /// <summary>
    /// 以整数像素/模块渲染（ECC M，含 4 模块静区、纯黑纯白），原样 1:1 绘制，不做 Zoom 缩放。
    /// 可用面积变化时按新模块尺寸重新生成。二维码内容就是 TransferServer.LinkFor 给出的原样链接。
    /// </summary>
    private Image? GetQrImage(string link, int maxSide)
    {
        if (maxSide < 21)
        {
            return null;
        }

        var key = link + "|" + maxSide;
        if (string.Equals(_qrKey, key, StringComparison.Ordinal) && _qrImage is not null)
        {
            return _qrImage;
        }

        using var generator = new QRCodeGenerator();
        using var data = generator.CreateQrCode(link, QRCodeGenerator.ECCLevel.M);
        var modules = Math.Max(21, data.ModuleMatrix.Count);
        var modulePx = Math.Max(2, maxSide / Math.Max(25, modules + 1));

        Bitmap? best = null;
        for (; modulePx >= 2; modulePx--)
        {
            var png = new PngByteQRCode(data);
            var bytes = png.GetGraphic(modulePx);
            using var ms = new MemoryStream(bytes);
            using var temp = Image.FromStream(ms);
            if (temp.Width > maxSide || temp.Height > maxSide)
            {
                continue;
            }

            best = new Bitmap(temp);
            break;
        }

        if (best is null)
        {
            return null;
        }

        _qrImage?.Dispose();
        _qrImage = best;
        _qrKey = key;
        return _qrImage;
    }

    private void DrawOverlay(Graphics g, StagePhase phase)
    {
        var delivered = phase == StagePhase.Delivered;
        var back = delivered ? Theme.SuccessSoft : Theme.WarningSoft;
        var accent = delivered ? Theme.Success : Theme.Warning;
        var rect = new RectangleF(Theme.Sf(1.5f), Theme.Sf(1.5f), Width - Theme.Sf(3f), Height - Theme.Sf(3f));
        using (var path = Theme.RoundedRect(rect, Theme.Sf(16f)))
        {
            using var fill = new SolidBrush(back);
            g.FillPath(fill, path);
            using var border = new Pen(Theme.Blend(back, accent, 0.28f), Theme.Sf(1f));
            g.DrawPath(border, path);
        }

        var centerY = Height / 2;
        var iconD = Theme.S(46);
        var iconRect = new RectangleF((Width - iconD) / 2f, centerY - Theme.S(73), iconD, iconD);
        using (var brush = new SolidBrush(accent))
        {
            g.FillEllipse(brush, iconRect);
        }

        Glyphs.Draw(
            g,
            delivered ? Glyph.Check : Glyph.Alert,
            new RectangleF(iconRect.X + iconD * 0.28f, iconRect.Y + iconD * 0.28f, iconD * 0.44f, iconD * 0.44f),
            Theme.OnAccent);

        var title = phase switch
        {
            StagePhase.Delivered => "手机已收到",
            StagePhase.Unavailable => "未找到可用的局域网地址",
            _ => "二维码已过期",
        };
        var detail = phase switch
        {
            StagePhase.Delivered => "请回到「如旧」完成导入；若导入失败，可重新生成二维码。",
            StagePhase.Unavailable => "请先把电脑接入 Wi-Fi 或有线网络，再重新检测。",
            _ => "链接已失效，旧二维码无法再使用。",
        };

        TextRenderer.DrawText(
            g,
            title,
            Theme.Font(18f, FontStyle.Bold),
            new Rectangle(0, centerY - Theme.S(22), Width, Theme.S(28)),
            accent,
            TextFormatFlags.HorizontalCenter | TextFormatFlags.VerticalCenter | TextFormatFlags.NoPrefix | TextFormatFlags.SingleLine);

        TextRenderer.DrawText(
            g,
            detail,
            Theme.Secondary,
            new Rectangle(Theme.S(14), centerY + Theme.S(10), Math.Max(1, Width - Theme.S(28)), Theme.S(22)),
            Theme.LabelSecondary,
            TextFormatFlags.HorizontalCenter | TextFormatFlags.VerticalCenter | TextFormatFlags.NoPrefix | TextFormatFlags.SingleLine | TextFormatFlags.EndEllipsis);

        // 过期覆盖层在按钮下方补一行小字；舞台很矮时让位给按钮，不叠字。
        if (phase == StagePhase.Expired && centerY + Theme.S(106) <= Height - Theme.S(2))
        {
            TextRenderer.DrawText(
                g,
                "重新生成后，旧链接立即作废",
                Theme.Caption,
                new Rectangle(0, centerY + Theme.S(88), Width, Theme.S(18)),
                Theme.LabelSecondary,
                TextFormatFlags.HorizontalCenter | TextFormatFlags.VerticalCenter | TextFormatFlags.NoPrefix | TextFormatFlags.SingleLine);
        }
    }

    protected override void Dispose(bool disposing)
    {
        if (disposing)
        {
            ClearQr();
        }

        base.Dispose(disposing);
    }
}
