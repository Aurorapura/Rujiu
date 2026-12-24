using System.Drawing.Drawing2D;

// 这些控件只在代码里构造与设置属性，不参与 WinForms 设计器序列化；关闭对应的设计器序列化分析器。
#pragma warning disable WFO1000

namespace RujiuHelper.Ui;

/// <summary>抗锯齿圆角卡片（不用 Region，不做圆角裁切，避免旧实现的锯齿边）。</summary>
internal sealed class RoundedPanel : Panel
{
    public int CornerRadius { get; set; } = 20;
    public Color FillColor { get; set; } = Theme.Card;
    public Color BorderColor { get; set; } = Theme.CardBorder;
    public float BorderThickness { get; set; } = 1f;

    public RoundedPanel()
    {
        SetStyle(
            ControlStyles.UserPaint | ControlStyles.AllPaintingInWmPaint |
            ControlStyles.OptimizedDoubleBuffer | ControlStyles.ResizeRedraw,
            true);
        BackColor = FillColor;
    }

    protected override void OnPaintBackground(PaintEventArgs e)
    {
        var g = e.Graphics;
        g.SmoothingMode = SmoothingMode.AntiAlias;
        g.Clear(Parent?.BackColor ?? Theme.Surface);

        var rect = new RectangleF(0.5f, 0.5f, Width - 1.5f, Height - 1.5f);
        using var path = Theme.RoundedRect(rect, Theme.Sf(CornerRadius));
        using var fill = new SolidBrush(FillColor);
        g.FillPath(fill, path);

        if (BorderThickness > 0f)
        {
            using var pen = new Pen(BorderColor, Theme.Sf(BorderThickness));
            g.DrawPath(pen, path);
        }
    }
}

internal enum ButtonVariant
{
    Primary,
    Secondary,
    Ghost,
    Quiet,
}

/// <summary>完全自绘的圆角按钮：主/次/文字/幽灵四档，带 hover、按下、禁用、焦点环与忙碌转圈。</summary>
internal sealed class RoundedButton : Button
{
    private bool _hover;
    private bool _pressed;
    private bool _busy;
    private int _spin;
    private readonly System.Windows.Forms.Timer _spinTimer = new() { Interval = 70 };

    public ButtonVariant Variant { get; set; } = ButtonVariant.Secondary;
    public Glyph Glyph { get; set; } = Glyph.None;
    public Glyph TrailingGlyph { get; set; } = Glyph.None;
    public bool AlignLeft { get; set; }
    public Color Backdrop { get; set; } = Theme.Card;
    public float LogicalRadius { get; set; } = 10f;

    public bool IsBusy
    {
        get => _busy;
        set
        {
            if (_busy == value)
            {
                return;
            }

            _busy = value;
            if (_busy)
            {
                _spinTimer.Start();
            }
            else
            {
                _spinTimer.Stop();
            }

            Invalidate();
        }
    }

    public RoundedButton()
    {
        SetStyle(
            ControlStyles.UserPaint | ControlStyles.AllPaintingInWmPaint |
            ControlStyles.OptimizedDoubleBuffer | ControlStyles.ResizeRedraw,
            true);
        FlatStyle = FlatStyle.Flat;
        FlatAppearance.BorderSize = 0;
        UseVisualStyleBackColor = false;
        BackColor = Theme.Card;
        Font = Theme.Button;
        Cursor = Cursors.Hand;
        _spinTimer.Tick += (_, _) =>
        {
            _spin = (_spin + 28) % 360;
            if (_busy)
            {
                Invalidate();
            }
        };
    }

    protected override void OnEnabledChanged(EventArgs e)
    {
        if (!Enabled)
        {
            _hover = false;
            _pressed = false;
        }

        Cursor = Enabled ? Cursors.Hand : Cursors.Default;
        base.OnEnabledChanged(e);
        Invalidate();
    }

    protected override void OnMouseEnter(EventArgs e)
    {
        _hover = true;
        base.OnMouseEnter(e);
        Invalidate();
    }

    protected override void OnMouseLeave(EventArgs e)
    {
        _hover = false;
        _pressed = false;
        base.OnMouseLeave(e);
        Invalidate();
    }

    protected override void OnMouseDown(MouseEventArgs mevent)
    {
        if (mevent.Button == MouseButtons.Left && Enabled)
        {
            _pressed = true;
            Invalidate();
        }

        base.OnMouseDown(mevent);
    }

    protected override void OnMouseUp(MouseEventArgs mevent)
    {
        _pressed = false;
        base.OnMouseUp(mevent);
        Invalidate();
    }

    protected override void OnGotFocus(EventArgs e)
    {
        base.OnGotFocus(e);
        Invalidate();
    }

    protected override void OnLostFocus(EventArgs e)
    {
        base.OnLostFocus(e);
        Invalidate();
    }

    protected override void OnTextChanged(EventArgs e)
    {
        base.OnTextChanged(e);
        Invalidate();
    }

    protected override void OnPaint(PaintEventArgs e)
    {
        var g = e.Graphics;
        g.Clear(Backdrop);
        g.SmoothingMode = SmoothingMode.AntiAlias;

        Color back;
        Color fore;
        Color border = Color.Transparent;
        var drawBorder = false;

        if (!Enabled)
        {
            back = Theme.DisabledFill;
            fore = Theme.DisabledText;
            drawBorder = Variant is ButtonVariant.Secondary;
            border = Theme.Hairline;
        }
        else
        {
            switch (Variant)
            {
                case ButtonVariant.Primary:
                    back = _pressed ? Theme.AccentPressed : _hover ? Theme.AccentHover : Theme.Accent;
                    fore = Theme.OnAccent;
                    break;
                case ButtonVariant.Secondary:
                    back = _pressed ? Theme.FillStrong : _hover ? Theme.Blend(Theme.Fill, Theme.AccentSoft, 0.55f) : Theme.Fill;
                    fore = Theme.Label;
                    drawBorder = true;
                    border = Theme.CardBorder;
                    break;
                case ButtonVariant.Ghost:
                    back = _pressed ? Theme.AccentSoft : _hover ? Theme.Blend(Theme.Card, Theme.AccentSoft, 0.55f) : Color.Empty;
                    fore = Theme.Accent;
                    break;
                default:
                    back = _pressed ? Theme.FillStrong : _hover ? Theme.Fill : Color.Empty;
                    fore = Theme.LabelSecondary;
                    break;
            }
        }

        var rect = new RectangleF(0.5f, 0.5f, Width - 1.5f, Height - 1.5f);
        var radius = Theme.Sf(LogicalRadius);
        using (var path = Theme.RoundedRect(rect, radius))
        {
            if (back != Color.Empty)
            {
                using var fill = new SolidBrush(back);
                g.FillPath(fill, path);
            }

            if (drawBorder)
            {
                using var pen = new Pen(border, Theme.Sf(1f));
                g.DrawPath(pen, path);
            }
        }

        if (Focused && ShowFocusCues)
        {
            var ringRect = new RectangleF(Theme.Sf(2f), Theme.Sf(2f), Width - Theme.Sf(4f) - 1f, Height - Theme.Sf(4f) - 1f);
            using var ringPath = Theme.RoundedRect(ringRect, Math.Max(2f, radius - Theme.Sf(1.5f)));
            using var ringPen = new Pen(Variant == ButtonVariant.Primary && Enabled ? Theme.OnAccent : Theme.Accent, Theme.Sf(2f));
            g.DrawPath(ringPen, ringPath);
        }

        var text = Text ?? string.Empty;
        var textSize = string.IsNullOrEmpty(text)
            ? Size.Empty
            : TextRenderer.MeasureText(text, Font, new Size(int.MaxValue, int.MaxValue), TextFormatFlags.NoPrefix | TextFormatFlags.SingleLine);

        var spin = _busy;
        var iconW = Glyph != Glyph.None || spin ? Theme.Sf(16f) : 0f;
        var trailW = TrailingGlyph != Glyph.None ? Theme.Sf(14f) : 0f;
        var gap = iconW > 0f && textSize.Width > 0 ? Theme.Sf(7f) : 0f;
        var trailGap = trailW > 0f && textSize.Width > 0 ? Theme.Sf(8f) : 0f;
        var total = iconW + gap + textSize.Width + trailGap + trailW;

        float startX;
        if (AlignLeft)
        {
            startX = Padding.Left;
        }
        else
        {
            startX = (Width - total) / 2f;
        }

        var iconCy = Height / 2f;
        if (spin)
        {
            var d = Theme.Sf(14f);
            var arcRect = new RectangleF(startX, iconCy - d / 2f, d, d);
            using var spinPen = new Pen(fore, Theme.Sf(1.9f)) { StartCap = LineCap.Round, EndCap = LineCap.Round };
            g.DrawArc(spinPen, arcRect, _spin, 250);
        }
        else if (Glyph != Glyph.None)
        {
            Glyphs.Draw(g, Glyph, new RectangleF(startX, iconCy - Theme.Sf(8f), Theme.Sf(16f), Theme.Sf(16f)), fore);
        }

        var textX = startX + iconW + gap;
        var trailReserve = trailW > 0f ? trailW + trailGap : 0f;
        var textRect = new RectangleF(
            (float)Math.Floor(textX),
            0f,
            Math.Max(1f, Width - textX - trailReserve - (AlignLeft ? Padding.Right : Theme.Sf(2f))),
            Height);

        if (!string.IsNullOrEmpty(text))
        {
            TextRenderer.DrawText(
                g,
                text,
                Font,
                Rectangle.Round(textRect),
                fore,
                TextFormatFlags.Left | TextFormatFlags.VerticalCenter | TextFormatFlags.SingleLine |
                TextFormatFlags.EndEllipsis | TextFormatFlags.NoPrefix);
            // 单行文本始终垂直居中；TextRenderer 的 EndEllipsis 不会影响水平居中（在 AlignLeft 时左对齐；
            // 居中按钮的 textX 是按测量宽度算出来的，所以视觉上仍然是居中）。
        }

        if (TrailingGlyph != Glyph.None)
        {
            var tx = Width - Padding.Right - trailW;
            Glyphs.Draw(g, TrailingGlyph, new RectangleF(tx, iconCy - Theme.Sf(7f), Theme.Sf(14f), Theme.Sf(14f)), fore);
        }
    }

    protected override void Dispose(bool disposing)
    {
        if (disposing)
        {
            _spinTimer.Stop();
            _spinTimer.Dispose();
        }

        base.Dispose(disposing);
    }
}

/// <summary>圆角输入框：外部自绘，内部仍是原生 borderless TextBox（保留 IME、选区、复制粘贴与无障碍）。</summary>
internal sealed class RoundedTextBox : Control
{
    private readonly TextBox _box = new();
    private readonly bool _search;
    private bool _hover;
    private bool _overClear;

    public new event EventHandler? TextChanged;

    public TextBox InnerBox => _box;
    public bool IsSearch => _search;

    public new string Text
    {
        get => _box.Text;
        set => _box.Text = value ?? string.Empty;
    }

    public string PlaceholderText
    {
        get => _box.PlaceholderText;
        set => _box.PlaceholderText = value ?? string.Empty;
    }

    public string InputAccessibleName
    {
        set
        {
            _box.AccessibleName = value;
            AccessibleName = value;
        }
    }

    public RoundedTextBox(bool search = false, bool readOnly = false, bool mono = false)
    {
        SetStyle(
            ControlStyles.UserPaint | ControlStyles.AllPaintingInWmPaint |
            ControlStyles.OptimizedDoubleBuffer | ControlStyles.ResizeRedraw,
            true);
        BackColor = Theme.Card;
        TabStop = false;
        _search = search;

        _box.BorderStyle = BorderStyle.None;
        _box.BackColor = Theme.InputFill;
        _box.ForeColor = Theme.Label;
        _box.Font = mono ? Theme.Mono : Theme.Body;
        _box.ReadOnly = readOnly;
        _box.ShortcutsEnabled = true;
        _box.MaxLength = search ? 80 : 0;
        _box.TextChanged += (_, _) =>
        {
            Invalidate();
            TextChanged?.Invoke(this, EventArgs.Empty);
        };
        _box.Enter += (_, _) => Invalidate();
        _box.Leave += (_, _) => Invalidate();
        Controls.Add(_box);
    }

    public void FocusInput()
    {
        _box.Focus();
        _box.SelectAll();
    }

    public void FocusQuietly()
    {
        _box.Focus();
    }

    protected override void OnEnabledChanged(EventArgs e)
    {
        _box.Enabled = Enabled;
        base.OnEnabledChanged(e);
        Invalidate();
    }

    protected override void OnLayout(LayoutEventArgs levent)
    {
        base.OnLayout(levent);
        LayoutBox();
    }

    protected override void OnFontChanged(EventArgs e)
    {
        base.OnFontChanged(e);
        LayoutBox();
    }

    private void LayoutBox()
    {
        var left = Theme.S(_search ? 36 : 14);
        var right = Theme.S(_search ? 34 : 12);
        var w = Math.Max(Theme.S(20), Width - left - right);
        var h = _box.PreferredHeight;
        var y = Math.Max(Theme.S(2), (Height - h) / 2);
        _box.SetBounds(left, y, w, h);
    }

    private Rectangle ClearRect()
    {
        var side = Theme.S(22);
        return new Rectangle(Width - Theme.S(8) - side, (Height - side) / 2, side, side);
    }

    private bool ShowClear => _search && Enabled && _box.TextLength > 0;

    protected override void OnPaint(PaintEventArgs e)
    {
        var g = e.Graphics;
        g.Clear(Theme.Card);
        g.SmoothingMode = SmoothingMode.AntiAlias;

        var focused = _box.Focused;
        var rect = new RectangleF(0.5f, 0.5f, Width - 1.5f, Height - 1.5f);
        var radius = Theme.Sf(10f);
        var fill = Enabled ? Theme.InputFill : Theme.DisabledFill;
        using (var path = Theme.RoundedRect(rect, radius))
        {
            using (var brush = new SolidBrush(fill))
            {
                g.FillPath(brush, path);
            }

            var borderColor = !Enabled ? Theme.Hairline : focused ? Theme.Accent : _hover ? Theme.Blend(Theme.InputBorder, Theme.Accent, 0.35f) : Theme.InputBorder;
            using var pen = new Pen(borderColor, Theme.Sf(focused ? 2f : 1f));
            g.DrawPath(pen, path);
        }

        if (_search)
        {
            var glyphColor = focused ? Theme.Accent : Theme.LabelSecondary;
            Glyphs.Draw(g, Glyph.Search, new RectangleF(Theme.Sf(13f), (Height - Theme.Sf(16f)) / 2f, Theme.Sf(16f), Theme.Sf(16f)), glyphColor);
        }

        if (ShowClear)
        {
            var cr = ClearRect();
            var circle = new RectangleF(cr.X + Theme.Sf(3f), cr.Y + Theme.Sf(3f), cr.Width - Theme.Sf(6f), cr.Height - Theme.Sf(6f));
            using var fillBrush = new SolidBrush(_overClear ? Theme.FillStrong : Theme.Fill);
            g.FillEllipse(fillBrush, circle);
            Glyphs.Draw(g, Glyph.Close, new RectangleF(circle.X + Theme.Sf(5f), circle.Y + Theme.Sf(5f), circle.Width - Theme.Sf(10f), circle.Height - Theme.Sf(10f)), Theme.LabelSecondary);
        }
    }

    protected override void OnMouseEnter(EventArgs e)
    {
        _hover = true;
        base.OnMouseEnter(e);
        Invalidate();
    }

    protected override void OnMouseLeave(EventArgs e)
    {
        _hover = false;
        _overClear = false;
        Cursor = Cursors.Default;
        base.OnMouseLeave(e);
        Invalidate();
    }

    protected override void OnMouseMove(MouseEventArgs e)
    {
        var over = ShowClear && ClearRect().Contains(e.Location);
        if (over != _overClear)
        {
            _overClear = over;
            Invalidate();
        }

        if (ShowClear)
        {
            Cursor = over ? Cursors.Hand : Cursors.Default;
        }

        base.OnMouseMove(e);
    }

    protected override void OnMouseDown(MouseEventArgs e)
    {
        if (e.Button == MouseButtons.Left)
        {
            if (ShowClear && ClearRect().Contains(e.Location))
            {
                _box.Text = string.Empty;
                _box.Focus();
            }
            else
            {
                _box.Focus();
            }
        }

        base.OnMouseDown(e);
    }
}

internal enum StepState
{
    Pending,
    Active,
    Done,
}

/// <summary>步骤标题：小圆徽章（数字 / ✓）+ 标题 + 右侧状态胶囊。</summary>
internal sealed class StepHeader : Control
{
    private int _step = 1;
    private string _title = string.Empty;
    private StepState _state = StepState.Pending;
    private string? _pillText;
    private Color _pillBack = Theme.Fill;
    private Color _pillFore = Theme.LabelSecondary;

    public StepHeader()
    {
        SetStyle(
            ControlStyles.UserPaint | ControlStyles.AllPaintingInWmPaint |
            ControlStyles.OptimizedDoubleBuffer | ControlStyles.ResizeRedraw,
            true);
        BackColor = Theme.Card;
        TabStop = false;
    }

    public void Configure(int step, string title)
    {
        _step = step;
        _title = title;
        Invalidate();
    }

    public void SetState(StepState state)
    {
        if (_state == state)
        {
            return;
        }

        _state = state;
        Invalidate();
    }

    public void SetPill(string? text, Color back, Color fore)
    {
        _pillText = text;
        _pillBack = back;
        _pillFore = fore;
        Invalidate();
    }

    protected override void OnPaint(PaintEventArgs e)
    {
        var g = e.Graphics;
        g.Clear(Theme.Card);
        g.SmoothingMode = SmoothingMode.AntiAlias;

        var d = Theme.Sf(26f);
        var badge = new RectangleF(0f, (Height - d) / 2f - 0.5f, d, d);
        var badgeFill = _state switch
        {
            StepState.Active => Theme.Accent,
            StepState.Done => Theme.AccentSoft,
            _ => Theme.Fill,
        };
        using (var brush = new SolidBrush(badgeFill))
        {
            g.FillEllipse(brush, badge);
        }

        if (_state == StepState.Done)
        {
            Glyphs.Draw(g, Glyph.Check, new RectangleF(badge.X + d * 0.26f, badge.Y + d * 0.26f, d * 0.48f, d * 0.48f), Theme.Accent);
        }
        else
        {
            var digit = _step.ToString();
            var digitColor = _state == StepState.Active ? Theme.OnAccent : Theme.LabelSecondary;
            TextRenderer.DrawText(
                g,
                digit,
                Theme.CaptionBold,
                Rectangle.Round(badge),
                digitColor,
                TextFormatFlags.HorizontalCenter | TextFormatFlags.VerticalCenter | TextFormatFlags.NoPrefix | TextFormatFlags.SingleLine);
        }

        var titleX = (int)Math.Ceiling(d + Theme.Sf(9f));
        var pillW = 0f;
        if (!string.IsNullOrEmpty(_pillText))
        {
            var pillTextSize = TextRenderer.MeasureText(
                _pillText,
                Theme.CaptionBold,
                new Size(int.MaxValue, int.MaxValue),
                TextFormatFlags.NoPrefix | TextFormatFlags.SingleLine);
            pillW = pillTextSize.Width + Theme.Sf(20f);
            var pillH = Theme.Sf(24f);
            var pillRect = new RectangleF(Width - pillW, (Height - pillH) / 2f, pillW, pillH);
            using (var path = Theme.RoundedRect(pillRect, pillH / 2f))
            using (var brush = new SolidBrush(_pillBack))
            {
                g.FillPath(brush, path);
            }

            TextRenderer.DrawText(
                g,
                _pillText,
                Theme.CaptionBold,
                Rectangle.Round(pillRect),
                _pillFore,
                TextFormatFlags.HorizontalCenter | TextFormatFlags.VerticalCenter | TextFormatFlags.NoPrefix | TextFormatFlags.SingleLine);
        }

        var titleRect = new Rectangle(
            titleX,
            0,
            Math.Max(1, (int)(Width - titleX - pillW - Theme.Sf(8f))),
            Height);
        TextRenderer.DrawText(
            g,
            _title,
            Theme.Section,
            titleRect,
            _state == StepState.Pending ? Theme.LabelSecondary : Theme.Label,
            TextFormatFlags.Left | TextFormatFlags.VerticalCenter | TextFormatFlags.SingleLine |
            TextFormatFlags.EndEllipsis | TextFormatFlags.NoPrefix);
    }
}

/// <summary>卡内错误条：轻量警示底 + 说明 + 右侧可点“重试”。</summary>
internal sealed class NoticeBar : Control
{
    private bool _actionHover;
    private Rectangle _actionRect;

    public string Message { get; set; } = string.Empty;
    public string ActionText { get; set; } = "重试";
    public event EventHandler? ActionClicked;

    public NoticeBar()
    {
        SetStyle(
            ControlStyles.UserPaint | ControlStyles.AllPaintingInWmPaint |
            ControlStyles.OptimizedDoubleBuffer | ControlStyles.ResizeRedraw,
            true);
        BackColor = Theme.Card;
        TabStop = false;
        AccessibleRole = AccessibleRole.Alert;
    }

    public void Show(string message, string actionText = "重试")
    {
        Message = message ?? string.Empty;
        ActionText = actionText ?? string.Empty;
        AccessibleName = Message;
        _actionHover = false;
        Invalidate();
    }

    protected override void OnPaint(PaintEventArgs e)
    {
        var g = e.Graphics;
        g.Clear(Theme.Card);
        g.SmoothingMode = SmoothingMode.AntiAlias;

        var rect = new RectangleF(0.5f, 0.5f, Width - 1.5f, Height - 1.5f);
        using (var path = Theme.RoundedRect(rect, Theme.Sf(10f)))
        using (var brush = new SolidBrush(Theme.WarningSoft))
        {
            g.FillPath(brush, path);
        }

        Glyphs.Draw(g, Glyph.Alert, new RectangleF(Theme.Sf(12f), (Height - Theme.Sf(16f)) / 2f, Theme.Sf(16f), Theme.Sf(16f)), Theme.Warning);

        var actionW = 0f;
        if (!string.IsNullOrEmpty(ActionText))
        {
            var size = TextRenderer.MeasureText(ActionText, Theme.SecondaryBold, new Size(int.MaxValue, int.MaxValue), TextFormatFlags.NoPrefix | TextFormatFlags.SingleLine);
            actionW = size.Width;
            _actionRect = new Rectangle((int)(Width - Theme.Sf(14f) - actionW - Theme.Sf(6f)), 0, (int)actionW + Theme.S(12), Height);
            TextRenderer.DrawText(
                g,
                ActionText,
                Theme.SecondaryBold,
                new Rectangle(Width - Theme.S(14) - size.Width, 0, size.Width, Height),
                _actionHover ? Theme.AccentHover : Theme.Accent,
                TextFormatFlags.Right | TextFormatFlags.VerticalCenter | TextFormatFlags.NoPrefix | TextFormatFlags.SingleLine);
        }
        else
        {
            _actionRect = Rectangle.Empty;
        }

        var textLeft = Theme.S(36);
        var textRight = Width - Theme.S(14) - (int)actionW - (actionW > 0 ? Theme.S(14) : 0);
        var textRect = new Rectangle(textLeft, 0, Math.Max(1, textRight - textLeft), Height);
        TextRenderer.DrawText(
            g,
            Message,
            Theme.Secondary,
            textRect,
            Theme.Label,
            TextFormatFlags.Left | TextFormatFlags.VerticalCenter | TextFormatFlags.SingleLine |
            TextFormatFlags.EndEllipsis | TextFormatFlags.NoPrefix);
    }

    protected override void OnMouseMove(MouseEventArgs e)
    {
        var over = !_actionRect.IsEmpty && _actionRect.Contains(e.Location);
        if (over != _actionHover)
        {
            _actionHover = over;
            Cursor = over ? Cursors.Hand : Cursors.Default;
            Invalidate();
        }

        base.OnMouseMove(e);
    }

    protected override void OnMouseLeave(EventArgs e)
    {
        _actionHover = false;
        Cursor = Cursors.Default;
        base.OnMouseLeave(e);
        Invalidate();
    }

    protected override void OnMouseDown(MouseEventArgs e)
    {
        if (e.Button == MouseButtons.Left && !_actionRect.IsEmpty && _actionRect.Contains(e.Location))
        {
            ActionClicked?.Invoke(this, EventArgs.Empty);
        }

        base.OnMouseDown(e);
    }
}

internal enum StatusTone
{
    Neutral,
    Busy,
    Success,
    Warning,
    Error,
}

/// <summary>底部状态条：左侧常驻状态（带语义圆点），右侧临时操作反馈（自动消失）。</summary>
internal sealed class StatusBar : Control
{
    private readonly System.Windows.Forms.Timer _timer = new();
    private string _persistent = string.Empty;
    private StatusTone _persistentTone = StatusTone.Neutral;
    private string? _toast;
    private StatusTone _toastTone = StatusTone.Neutral;

    public StatusBar()
    {
        SetStyle(
            ControlStyles.UserPaint | ControlStyles.AllPaintingInWmPaint |
            ControlStyles.OptimizedDoubleBuffer | ControlStyles.ResizeRedraw,
            true);
        BackColor = Theme.Surface;
        TabStop = false;
        _timer.Tick += (_, _) =>
        {
            _timer.Stop();
            _toast = null;
            Invalidate();
        };
    }

    public void SetPersistent(string text, StatusTone tone = StatusTone.Neutral)
    {
        _persistent = text ?? string.Empty;
        _persistentTone = tone;
        Invalidate();
    }

    public void Flash(string text, StatusTone tone = StatusTone.Neutral, int milliseconds = 2800)
    {
        _toast = text ?? string.Empty;
        _toastTone = tone;
        _timer.Stop();
        _timer.Interval = Math.Max(600, milliseconds);
        _timer.Start();
        Invalidate();
    }

    private static Color ToneColor(StatusTone tone) => tone switch
    {
        StatusTone.Busy => Theme.Accent,
        StatusTone.Success => Theme.Success,
        StatusTone.Warning => Theme.Warning,
        StatusTone.Error => Theme.Destructive,
        _ => Theme.LabelSecondary,
    };

    protected override void OnPaint(PaintEventArgs e)
    {
        var g = e.Graphics;
        g.Clear(Theme.Surface);
        g.SmoothingMode = SmoothingMode.AntiAlias;

        var font = Theme.Font(12.5f);
        var dotSize = Theme.Sf(6f);
        var dotColor = ToneColor(_persistentTone);
        using (var dot = new SolidBrush(dotColor))
        {
            g.FillEllipse(dot, Theme.Sf(2f), (Height - dotSize) / 2f, dotSize, dotSize);
        }

        var persistentColor = _persistentTone is StatusTone.Error or StatusTone.Warning ? ToneColor(_persistentTone) : Theme.LabelSecondary;

        var toastW = 0;
        if (!string.IsNullOrEmpty(_toast))
        {
            var ts = TextRenderer.MeasureText(_toast, font, new Size(int.MaxValue, int.MaxValue), TextFormatFlags.NoPrefix | TextFormatFlags.SingleLine);
            toastW = ts.Width + Theme.S(18);
            TextRenderer.DrawText(
                g,
                _toast,
                font,
                new Rectangle(Width - ts.Width - Theme.S(2), 0, ts.Width + Theme.S(2), Height),
                ToneColor(_toastTone),
                TextFormatFlags.Right | TextFormatFlags.VerticalCenter | TextFormatFlags.NoPrefix | TextFormatFlags.SingleLine | TextFormatFlags.EndEllipsis);
        }

        var left = Theme.S(14);
        var right = Width - toastW - Theme.S(8);
        if (right > left)
        {
            TextRenderer.DrawText(
                g,
                _persistent,
                font,
                new Rectangle(left, 0, right - left, Height),
                persistentColor,
                TextFormatFlags.Left | TextFormatFlags.VerticalCenter | TextFormatFlags.NoPrefix |
                TextFormatFlags.SingleLine | TextFormatFlags.EndEllipsis);
        }
    }

    protected override void Dispose(bool disposing)
    {
        if (disposing)
        {
            _timer.Stop();
            _timer.Dispose();
        }

        base.Dispose(disposing);
    }
}
