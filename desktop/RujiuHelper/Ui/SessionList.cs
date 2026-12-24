using System.Drawing.Drawing2D;
using System.Globalization;

namespace RujiuHelper.Ui;

internal enum EmptyActionKind
{
    None,
    ClearSearch,
    Retry,
    OpenInit,
}

/// <summary>
/// 会话列表：整块自绘（行高、头像、类型胶囊、摘要、右侧完整时间、细滚动条、空态/加载骨架、键盘选择）。
/// 行文本保持单行省略；完整时间不截断，悬停时 ToolTip 给出昵称、微信号和完整时间。
/// </summary>
internal sealed class SessionList : Control
{
    private readonly List<SessionRow> _rows = [];
    private readonly RoundedButton _emptyAction = new()
    {
        Variant = ButtonVariant.Secondary,
        Height = Theme.S(36),
        Visible = false,
        LogicalRadius = 10f,
    };
    private readonly ToolTip _tip = new()
    {
        InitialDelay = 650,
        ReshowDelay = 120,
        AutoPopDelay = 6000,
        IsBalloon = false,
    };

    private int _selected = -1;
    private int _hover = -1;
    private bool _loading;
    private int _scroll;
    private int _lastTipRow = -2;

    private bool _draggingThumb;
    private int _dragStartY;
    private int _dragStartScroll;

    private string _emptyTitle = string.Empty;
    private string _emptyDetail = string.Empty;
    private EmptyActionKind _emptyActionKind = EmptyActionKind.None;

    public event EventHandler? SelectedSessionChanged;
    public event EventHandler? ItemActivated;
    public event EventHandler? EmptyActionClicked;

    public EmptyActionKind EmptyActionKind => _emptyActionKind;
    public SessionRow? SelectedSession => _selected >= 0 && _selected < _rows.Count ? _rows[_selected] : null;
    public int RowCount => _rows.Count;

    private int HeaderH => Theme.S(30);
    private int RowH => Theme.S(56);
    private int ViewportH => Math.Max(0, Height - HeaderH);
    private int MaxScroll => Math.Max(0, _rows.Count * RowH - ViewportH);
    private int ScrollbarReserve => MaxScroll > 0 ? Theme.S(12) : 0;

    public SessionList()
    {
        SetStyle(
            ControlStyles.UserPaint | ControlStyles.AllPaintingInWmPaint |
            ControlStyles.OptimizedDoubleBuffer | ControlStyles.ResizeRedraw |
            ControlStyles.Selectable,
            true);
        BackColor = Theme.Card;
        TabStop = true;
        AccessibleName = "会话列表";
        AccessibleRole = AccessibleRole.List;
        AccessibleDescription = "用上下方向键选择会话，回车导出并生成二维码。";
        _emptyAction.Click += (_, _) => EmptyActionClicked?.Invoke(this, EventArgs.Empty);
        Controls.Add(_emptyAction);
    }

    public void SetLoading()
    {
        _loading = true;
        _rows.Clear();
        _selected = -1;
        _hover = -1;
        _scroll = 0;
        _emptyAction.Visible = false;
        _emptyTitle = string.Empty;
        _emptyDetail = string.Empty;
        _emptyActionKind = EmptyActionKind.None;
        _lastTipRow = -2;
        _tip.Hide(this);
        Invalidate();
    }

    public void SetRows(IReadOnlyList<SessionRow> rows, string? selectedUsername)
    {
        _loading = false;
        _rows.Clear();
        _rows.AddRange(rows);
        _hover = -1;
        _emptyAction.Visible = false;
        _emptyTitle = string.Empty;
        _emptyDetail = string.Empty;
        _emptyActionKind = EmptyActionKind.None;
        _selected = -1;
        if (!string.IsNullOrEmpty(selectedUsername))
        {
            _selected = _rows.FindIndex(r => string.Equals(r.Username, selectedUsername, StringComparison.Ordinal));
            if (_selected < 0)
            {
                _selected = -1;
            }
        }

        _scroll = 0;
        ClampScroll();
        _lastTipRow = -2;
        _tip.Hide(this);
        Invalidate();
    }

    public void SetEmpty(string title, string detail, string actionText, EmptyActionKind kind)
    {
        _loading = false;
        _rows.Clear();
        _selected = -1;
        _hover = -1;
        _scroll = 0;
        _emptyTitle = title ?? string.Empty;
        _emptyDetail = detail ?? string.Empty;
        _emptyActionKind = kind;
        _lastTipRow = -2;
        _tip.Hide(this);

        if (!string.IsNullOrEmpty(actionText) && kind != EmptyActionKind.None)
        {
            _emptyAction.Text = actionText;
            _emptyAction.Variant = kind == EmptyActionKind.ClearSearch ? ButtonVariant.Secondary : ButtonVariant.Primary;
            _emptyAction.AccessibleName = actionText;
            var measured = TextRenderer.MeasureText(actionText, _emptyAction.Font, new Size(int.MaxValue, int.MaxValue), TextFormatFlags.NoPrefix | TextFormatFlags.SingleLine);
            _emptyAction.Width = Math.Max(Theme.S(108), measured.Width + Theme.S(34));
            _emptyAction.Height = Theme.S(36);
            _emptyAction.Visible = true;
            PositionEmptyAction();
        }
        else
        {
            _emptyAction.Visible = false;
        }

        Invalidate();
    }

    public void EnsureVisible(int index)
    {
        if (index < 0 || index >= _rows.Count)
        {
            return;
        }

        var top = index * RowH;
        var bottom = top + RowH;
        if (top < _scroll)
        {
            _scroll = top;
        }
        else if (bottom > _scroll + ViewportH)
        {
            _scroll = bottom - ViewportH;
        }

        ClampScroll();
    }

    private void ClampScroll()
    {
        _scroll = Math.Clamp(_scroll, 0, MaxScroll);
    }

    private void PositionEmptyAction()
    {
        if (!_emptyAction.Visible)
        {
            return;
        }

        var centerY = HeaderH + ViewportH / 2;
        var x = Math.Max(Theme.S(8), (Width - _emptyAction.Width) / 2);
        var y = Math.Min(Height - _emptyAction.Height - Theme.S(6), centerY + Theme.S(28));
        _emptyAction.Location = new Point(x, Math.Max(HeaderH + Theme.S(4), y));
        _emptyAction.BringToFront();
    }

    private void SelectIndex(int index, bool notify)
    {
        if (_rows.Count == 0)
        {
            return;
        }

        index = Math.Clamp(index, 0, _rows.Count - 1);
        if (_selected == index)
        {
            EnsureVisible(index);
            Invalidate();
            return;
        }

        _selected = index;
        EnsureVisible(index);
        Invalidate();
        if (notify)
        {
            SelectedSessionChanged?.Invoke(this, EventArgs.Empty);
        }
    }

    private int HitRow(int y)
    {
        if (y < HeaderH || _rows.Count == 0)
        {
            return -1;
        }

        var rel = y - HeaderH + _scroll;
        var idx = rel / RowH;
        return idx >= 0 && idx < _rows.Count ? idx : -1;
    }

    private Rectangle ThumbRect()
    {
        if (MaxScroll <= 0 || ViewportH <= 0)
        {
            return Rectangle.Empty;
        }

        var trackX = Width - Theme.S(9);
        var trackY = HeaderH + Theme.S(6);
        var trackW = Theme.S(5);
        var trackH = Math.Max(1, ViewportH - Theme.S(12));
        var contentH = _rows.Count * RowH;
        var thumbH = Math.Max(Theme.S(34), trackH * ViewportH / Math.Max(1, contentH));
        thumbH = Math.Min(trackH, thumbH);
        var thumbY = trackY + (trackH - thumbH) * _scroll / MaxScroll;
        return new Rectangle(trackX, thumbY, trackW, thumbH);
    }

    private Rectangle TrackRect()
    {
        if (MaxScroll <= 0 || ViewportH <= 0)
        {
            return Rectangle.Empty;
        }

        return new Rectangle(Width - Theme.S(10), HeaderH + Theme.S(4), Theme.S(7), Math.Max(1, ViewportH - Theme.S(8)));
    }

    protected override void OnResize(EventArgs e)
    {
        base.OnResize(e);
        ClampScroll();
        PositionEmptyAction();
        Invalidate();
    }

    protected override void OnEnabledChanged(EventArgs e)
    {
        base.OnEnabledChanged(e);
        if (!Enabled)
        {
            _hover = -1;
            _draggingThumb = false;
            _tip.Hide(this);
            Cursor = Cursors.Default;
        }

        _emptyAction.Enabled = Enabled;
        Invalidate();
    }

    protected override void OnPaint(PaintEventArgs e)
    {
        var g = e.Graphics;
        g.Clear(Theme.Card);

        if (_loading)
        {
            DrawSkeleton(g);
            return;
        }

        if (_rows.Count == 0)
        {
            DrawEmpty(g);
            DrawFocusRing(g);
            return;
        }

        DrawHeader(g);

        var listRect = new Rectangle(0, HeaderH, Width, ViewportH);
        g.SetClip(listRect);
        if (ViewportH > 0)
        {
            var first = Math.Max(0, _scroll / RowH);
            var last = Math.Min(_rows.Count - 1, (_scroll + ViewportH) / RowH);
            for (var i = first; i <= last; i++)
            {
                DrawRow(g, i, HeaderH + i * RowH - _scroll);
            }
        }

        g.ResetClip();
        DrawScrollbar(g);
        DrawFocusRing(g);
    }

    private void DrawFocusRing(Graphics g)
    {
        if (!Focused || !ShowFocusCues)
        {
            return;
        }

        g.SmoothingMode = SmoothingMode.AntiAlias;
        var rect = new RectangleF(Theme.Sf(1.5f), Theme.Sf(1.5f), Width - Theme.Sf(3f) - 1f, Height - Theme.Sf(3f) - 1f);
        using var path = Theme.RoundedRect(rect, Theme.Sf(12f));
        using var pen = new Pen(Theme.Accent, Theme.Sf(2f));
        g.DrawPath(pen, path);
    }

    private void DrawHeader(Graphics g)
    {
        var headerRect = new Rectangle(Theme.S(14), 0, Width - Theme.S(28), HeaderH);
        TextRenderer.DrawText(
            g,
            "会话",
            Theme.Caption,
            new Rectangle(Theme.S(18), 0, Width / 2, HeaderH),
            Theme.LabelSecondary,
            TextFormatFlags.Left | TextFormatFlags.VerticalCenter | TextFormatFlags.NoPrefix | TextFormatFlags.SingleLine);
        TextRenderer.DrawText(
            g,
            "最近活动",
            Theme.Caption,
            new Rectangle(Width / 2, 0, Width - Width / 2 - Theme.S(16), HeaderH),
            Theme.LabelSecondary,
            TextFormatFlags.Right | TextFormatFlags.VerticalCenter | TextFormatFlags.NoPrefix | TextFormatFlags.SingleLine);
        _ = headerRect;

        using var pen = new Pen(Theme.Hairline, Math.Max(1f, Theme.Sf(1f)));
        g.DrawLine(pen, Theme.S(2), HeaderH - 1, Width - Theme.S(2), HeaderH - 1);
    }

    private static string FormatDate(long timestamp)
    {
        if (timestamp <= 0)
        {
            return "—";
        }

        try
        {
            if (timestamp < 100_000_000_000L)
            {
                timestamp *= 1000L;
            }

            var time = DateTimeOffset.FromUnixTimeMilliseconds(timestamp).ToLocalTime();
            var now = DateTimeOffset.Now;
            return time.Year == now.Year
                ? time.ToString("MM-dd HH:mm", CultureInfo.InvariantCulture)
                : time.ToString("yyyy-MM-dd", CultureInfo.InvariantCulture);
        }
        catch (ArgumentOutOfRangeException)
        {
            return "—";
        }
    }

    private void DrawRow(Graphics g, int index, int y)
    {
        var row = _rows[index];
        var selected = index == _selected;
        var hovered = index == _hover && !selected;
        var reserve = ScrollbarReserve;
        var w = Math.Max(1, Width - reserve);
        var h = RowH;

        g.SmoothingMode = SmoothingMode.AntiAlias;

        if (selected || hovered)
        {
            var backRect = new RectangleF(Theme.Sf(2f), y + Theme.Sf(2f), w - Theme.Sf(4f), h - Theme.Sf(4f));
            using var path = Theme.RoundedRect(backRect, Theme.Sf(10f));
            using var brush = new SolidBrush(selected ? Theme.AccentSoft : Theme.Fill);
            g.FillPath(brush, path);
        }

        if (selected)
        {
            var bar = new RectangleF(Theme.Sf(8f), y + Theme.Sf(16f), Theme.Sf(3f), h - Theme.Sf(32f));
            using var barPath = Theme.RoundedRect(bar, Theme.Sf(1.5f));
            using var barBrush = new SolidBrush(Theme.Accent);
            g.FillPath(barBrush, barPath);
        }

        // 头像：首个字符（正确处理 emoji / 组合字符）
        var avatarD = Theme.S(34);
        var avatarX = Theme.S(18);
        var avatarY = y + (h - avatarD) / 2;
        var avatarRect = new RectangleF(avatarX, avatarY, avatarD, avatarD);
        using (var avatarBrush = new SolidBrush(row.Type == 1 ? Theme.Fill : Theme.AccentSoft))
        {
            g.FillEllipse(avatarBrush, avatarRect);
        }

        var initial = "?";
        if (!string.IsNullOrEmpty(row.Display))
        {
            try
            {
                initial = StringInfo.GetNextTextElement(row.Display);
            }
            catch (ArgumentException)
            {
                initial = row.Display[..1];
            }
        }

        TextRenderer.DrawText(
            g,
            initial,
            Theme.Avatar,
            Rectangle.Round(avatarRect),
            row.Type == 1 ? Theme.LabelSecondary : Theme.Accent,
            TextFormatFlags.HorizontalCenter | TextFormatFlags.VerticalCenter | TextFormatFlags.NoPrefix | TextFormatFlags.SingleLine);

        // 右侧完整时间（不截断，右对齐）
        var dateText = FormatDate(row.SortTimestamp);
        var dateFont = Theme.Caption;
        var dateSize = TextRenderer.MeasureText(dateText, dateFont, new Size(int.MaxValue, int.MaxValue), TextFormatFlags.NoPrefix | TextFormatFlags.SingleLine);
        var dateX = w - Theme.S(14) - dateSize.Width;
        var dateY = y + Theme.S(10);
        TextRenderer.DrawText(
            g,
            dateText,
            dateFont,
            new Rectangle(dateX, dateY, dateSize.Width + 2, Theme.S(18)),
            Theme.LabelSecondary,
            TextFormatFlags.Left | TextFormatFlags.VerticalCenter | TextFormatFlags.NoPrefix | TextFormatFlags.SingleLine);

        var textX = avatarX + avatarD + Theme.S(10);
        var nameRight = Math.Min(w - Theme.S(14), dateX - Theme.S(8));
        var nameRect = new Rectangle(textX, y + Theme.S(6), Math.Max(1, nameRight - textX), Theme.S(26));
        TextRenderer.DrawText(
            g,
            row.Display,
            Theme.BodyBold,
            nameRect,
            Theme.Label,
            TextFormatFlags.Left | TextFormatFlags.VerticalCenter | TextFormatFlags.NoPrefix |
            TextFormatFlags.SingleLine | TextFormatFlags.EndEllipsis);

        // 第二行：类型胶囊 + 摘要（或微信号兜底）
        var pillText = row.KindLabel;
        var pillFont = Theme.Font(11f, FontStyle.Bold);
        var pillTextSize = TextRenderer.MeasureText(pillText, pillFont, new Size(int.MaxValue, int.MaxValue), TextFormatFlags.NoPrefix | TextFormatFlags.SingleLine);
        var pillW = pillTextSize.Width + Theme.S(12);
        var pillH = Theme.S(18);
        var pillRect = new RectangleF(textX, y + Theme.S(31), pillW, pillH);
        using (var pillPath = Theme.RoundedRect(pillRect, pillH / 2f))
        using (var pillBrush = new SolidBrush(row.Type == 1 ? Theme.Fill : Theme.AccentSoft))
        {
            g.FillPath(pillBrush, pillPath);
        }

        TextRenderer.DrawText(
            g,
            pillText,
            pillFont,
            Rectangle.Round(pillRect),
            row.Type == 1 ? Theme.LabelSecondary : Theme.Accent,
            TextFormatFlags.HorizontalCenter | TextFormatFlags.VerticalCenter | TextFormatFlags.NoPrefix | TextFormatFlags.SingleLine);

        var summary = string.IsNullOrWhiteSpace(row.Summary) ? row.Username : row.Summary.Trim();
        summary = summary.Replace('\r', ' ').Replace('\n', ' ');
        var summaryX = textX + (int)Math.Ceiling((double)pillW) + Theme.S(6);
        var summaryRect = new Rectangle(summaryX, y + Theme.S(30), Math.Max(1, w - summaryX - Theme.S(12)), Theme.S(22));
        TextRenderer.DrawText(
            g,
            summary,
            Theme.Secondary,
            summaryRect,
            Theme.LabelSecondary,
            TextFormatFlags.Left | TextFormatFlags.VerticalCenter | TextFormatFlags.NoPrefix |
            TextFormatFlags.SingleLine | TextFormatFlags.EndEllipsis);
    }

    private void DrawScrollbar(Graphics g)
    {
        if (MaxScroll <= 0)
        {
            return;
        }

        var thumb = ThumbRect();
        if (thumb.IsEmpty)
        {
            return;
        }

        g.SmoothingMode = SmoothingMode.AntiAlias;
        using var path = Theme.RoundedRect(new RectangleF(thumb.X, thumb.Y, thumb.Width, thumb.Height), thumb.Width / 2f);
        using var brush = new SolidBrush(_draggingThumb ? Theme.Blend(Theme.FillStrong, Theme.LabelSecondary, 0.35f) : Theme.FillStrong);
        g.FillPath(brush, path);
    }

    private void DrawEmpty(Graphics g)
    {
        var width = Math.Max(1, Width - Theme.S(48));
        var centerY = HeaderH + ViewportH / 2;
        var hasAction = _emptyActionKind != EmptyActionKind.None;
        var titleY = centerY - (hasAction ? Theme.S(52) : Theme.S(34));
        var titleRect = new Rectangle(Theme.S(24), titleY - Theme.S(14), width, Theme.S(28));
        TextRenderer.DrawText(
            g,
            _emptyTitle,
            Theme.Font(15f, FontStyle.Bold),
            titleRect,
            Theme.Label,
            TextFormatFlags.HorizontalCenter | TextFormatFlags.VerticalCenter | TextFormatFlags.NoPrefix | TextFormatFlags.SingleLine | TextFormatFlags.EndEllipsis);

        var detailTop = titleY + Theme.S(18);
        var detailRect = new Rectangle(Theme.S(24), detailTop, width, Theme.S(58));
        TextRenderer.DrawText(
            g,
            _emptyDetail,
            Theme.Secondary,
            detailRect,
            Theme.LabelSecondary,
            TextFormatFlags.HorizontalCenter | TextFormatFlags.Top | TextFormatFlags.WordBreak | TextFormatFlags.NoPrefix);
    }

    private void DrawSkeleton(Graphics g)
    {
        g.SmoothingMode = SmoothingMode.AntiAlias;
        var rows = Math.Min(6, Math.Max(3, ViewportH / RowH + 1));
        for (var i = 0; i < rows; i++)
        {
            var y = HeaderH + i * RowH - _scroll;
            if (y > Height)
            {
                break;
            }

            var d = Theme.S(34);
            using (var avatar = new SolidBrush(Theme.Fill))
            {
                g.FillEllipse(avatar, Theme.S(18), y + (RowH - d) / 2, d, d);
            }

            using var bar = new SolidBrush(Theme.Hairline);
            var barX = Theme.S(18) + d + Theme.S(10);
            var line1W = Math.Min(Math.Max(Theme.S(90), Width - barX - Theme.S(130)), Theme.S(150) + (i % 3) * Theme.S(28));
            var line2W = Math.Min(Math.Max(Theme.S(120), Width - barX - Theme.S(70)), Theme.S(230) + (i % 2) * Theme.S(40));
            using var barPath1 = Theme.RoundedRect(new RectangleF(barX, y + Theme.S(14), line1W, Theme.S(11)), Theme.Sf(5.5f));
            using var barPath2 = Theme.RoundedRect(new RectangleF(barX, y + Theme.S(33), line2W, Theme.S(9)), Theme.Sf(4.5f));
            g.FillPath(bar, barPath1);
            g.FillPath(bar, barPath2);
        }

        TextRenderer.DrawText(
            g,
            "正在读取会话…",
            Theme.Caption,
            new Rectangle(0, Height - Theme.S(22), Width, Theme.S(18)),
            Theme.LabelSecondary,
            TextFormatFlags.HorizontalCenter | TextFormatFlags.VerticalCenter | TextFormatFlags.NoPrefix | TextFormatFlags.SingleLine);
    }

    private void UpdateHover(int y)
    {
        if (!Enabled || _draggingThumb)
        {
            return;
        }

        var row = HitRow(y);
        if (row != _hover)
        {
            _hover = row;
            Invalidate();
        }

        var overScrollbar = !ThumbRect().IsEmpty && TrackRect().Contains(new Point(Width - Theme.S(8), y));
        Cursor = row >= 0 ? Cursors.Hand : overScrollbar ? Cursors.Default : Cursors.Default;

        if (row >= 0 && row != _lastTipRow)
        {
            _lastTipRow = row;
            var r = _rows[row];
            var tip = $"{r.Display}\n微信号：{r.Username}";
            if (r.SortTimestamp > 0)
            {
                tip += $"\n最近活动：{FormatFullDate(r.SortTimestamp)}";
            }

            _tip.Show(tip, this, Math.Min(Width - Theme.S(20), Math.Max(Theme.S(20), _lastMouseX + Theme.S(14))), _lastMouseY + Theme.S(22), 6000);
        }
        else if (row < 0 && _lastTipRow != -2)
        {
            _lastTipRow = -2;
            _tip.Hide(this);
        }
    }

    private static string FormatFullDate(long timestamp)
    {
        try
        {
            if (timestamp < 100_000_000_000L)
            {
                timestamp *= 1000L;
            }

            return DateTimeOffset.FromUnixTimeMilliseconds(timestamp).ToLocalTime().ToString("yyyy-MM-dd HH:mm", CultureInfo.InvariantCulture);
        }
        catch (ArgumentOutOfRangeException)
        {
            return "—";
        }
    }

    private int _lastMouseX;
    private int _lastMouseY;

    protected override void OnMouseMove(MouseEventArgs e)
    {
        _lastMouseX = e.X;
        _lastMouseY = e.Y;

        if (_draggingThumb)
        {
            var track = TrackRect();
            var thumb = ThumbRect();
            var range = Math.Max(1, track.Height - thumb.Height);
            var delta = e.Y - _dragStartY;
            var max = MaxScroll;
            _scroll = Math.Clamp(_dragStartScroll + (int)Math.Round((double)delta * max / range), 0, max);
            Invalidate();
            return;
        }

        UpdateHover(e.Y);
        base.OnMouseMove(e);
    }

    protected override void OnMouseLeave(EventArgs e)
    {
        _hover = -1;
        _lastTipRow = -2;
        _tip.Hide(this);
        Cursor = Cursors.Default;
        Invalidate();
        base.OnMouseLeave(e);
    }

    protected override void OnMouseDown(MouseEventArgs e)
    {
        Focus();
        if (e.Button == MouseButtons.Left)
        {
            var thumb = ThumbRect();
            if (!thumb.IsEmpty && thumb.Contains(e.Location))
            {
                _draggingThumb = true;
                _dragStartY = e.Y;
                _dragStartScroll = _scroll;
                Capture = true;
                _tip.Hide(this);
                return;
            }

            if (MaxScroll > 0 && TrackRect().Contains(e.Location))
            {
                var dir = e.Y < thumb.Y ? -1 : 1;
                _scroll = Math.Clamp(_scroll + dir * Math.Max(RowH, ViewportH - RowH), 0, MaxScroll);
                Invalidate();
                return;
            }

            var row = HitRow(e.Y);
            if (row >= 0)
            {
                SelectIndex(row, notify: true);
            }
        }

        base.OnMouseDown(e);
    }

    protected override void OnMouseUp(MouseEventArgs e)
    {
        if (_draggingThumb)
        {
            _draggingThumb = false;
            Capture = false;
        }

        base.OnMouseUp(e);
    }

    protected override void OnMouseDoubleClick(MouseEventArgs e)
    {
        if (e.Button == MouseButtons.Left)
        {
            var row = HitRow(e.Y);
            if (row >= 0)
            {
                SelectIndex(row, notify: true);
                ItemActivated?.Invoke(this, EventArgs.Empty);
            }
        }

        base.OnMouseDoubleClick(e);
    }

    protected override void OnMouseWheel(MouseEventArgs e)
    {
        if (_rows.Count > 0 && MaxScroll > 0)
        {
            var steps = Math.Max(1, Math.Abs(e.Delta) / 120);
            _scroll = Math.Clamp(_scroll - Math.Sign(e.Delta) * steps * RowH * 3, 0, MaxScroll);
            _tip.Hide(this);
            _lastTipRow = -2;
            Invalidate();
        }

        base.OnMouseWheel(e);
    }

    protected override bool IsInputKey(Keys keyData)
    {
        var key = keyData & Keys.KeyCode;
        return key is Keys.Up or Keys.Down or Keys.PageUp or Keys.PageDown or Keys.Home or Keys.End or Keys.Enter
            || base.IsInputKey(keyData);
    }

    protected override void OnKeyDown(KeyEventArgs e)
    {
        if (_rows.Count > 0 && Enabled)
        {
            var page = Math.Max(1, ViewportH / RowH - 1);
            switch (e.KeyCode)
            {
                case Keys.Down:
                    SelectIndex(_selected < 0 ? 0 : _selected + 1, notify: true);
                    e.Handled = true;
                    return;
                case Keys.Up:
                    SelectIndex(_selected < 0 ? _rows.Count - 1 : _selected - 1, notify: true);
                    e.Handled = true;
                    return;
                case Keys.PageDown:
                    SelectIndex(_selected < 0 ? 0 : _selected + page, notify: true);
                    e.Handled = true;
                    return;
                case Keys.PageUp:
                    SelectIndex(_selected < 0 ? 0 : _selected - page, notify: true);
                    e.Handled = true;
                    return;
                case Keys.Home:
                    SelectIndex(0, notify: true);
                    e.Handled = true;
                    return;
                case Keys.End:
                    SelectIndex(_rows.Count - 1, notify: true);
                    e.Handled = true;
                    return;
                case Keys.Enter:
                    if (SelectedSession is not null)
                    {
                        ItemActivated?.Invoke(this, EventArgs.Empty);
                    }

                    e.Handled = true;
                    e.SuppressKeyPress = true;
                    return;
            }
        }

        base.OnKeyDown(e);
    }

    protected override void Dispose(bool disposing)
    {
        if (disposing)
        {
            _tip.Dispose();
        }

        base.Dispose(disposing);
    }
}
