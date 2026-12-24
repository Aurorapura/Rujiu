using System.Drawing.Drawing2D;

// 代码内构造的自绘控件，不参与 WinForms 设计器序列化。
#pragma warning disable WFO1000

namespace RujiuHelper.Ui;

/// <summary>
/// 自绘圆角下拉框（地址选择）。保留键盘上下选择与无障碍 role，弹出层为暖纸卡片而不是系统 ComboBox。
/// </summary>
internal sealed class RoundedDropdown : Control
{
    private readonly List<string> _items = [];
    private int _selected = -1;
    private bool _hover;
    private bool _focused;
    private string _placeholder = string.Empty;
    private DropdownPopup? _popup;

    public event EventHandler? SelectedIndexChanged;

    public RoundedDropdown()
    {
        SetStyle(
            ControlStyles.UserPaint | ControlStyles.AllPaintingInWmPaint |
            ControlStyles.OptimizedDoubleBuffer | ControlStyles.ResizeRedraw |
            ControlStyles.Selectable,
            true);
        BackColor = Theme.Card;
        TabStop = true;
        AccessibleRole = AccessibleRole.ComboBox;
        Cursor = Cursors.Hand;
    }

    public string PlaceholderText
    {
        get => _placeholder;
        set
        {
            _placeholder = value ?? string.Empty;
            Invalidate();
        }
    }

    public string InputAccessibleName
    {
        set => AccessibleName = value;
    }

    public int SelectedIndex => _selected;

    public string? SelectedItem => _selected >= 0 && _selected < _items.Count ? _items[_selected] : null;

    public IReadOnlyList<string> Items => _items;

    /// <summary>整体替换选项；只有选中项变化时才触发 SelectedIndexChanged。</summary>
    public void SetItems(IReadOnlyList<string> items, int selectedIndex, string? placeholder = null)
    {
        _popup?.Close();
        _items.Clear();
        _items.AddRange(items);
        if (placeholder is not null)
        {
            _placeholder = placeholder;
        }

        var next = selectedIndex >= 0 && selectedIndex < _items.Count ? selectedIndex : -1;
        var changed = next != _selected;
        _selected = next;
        Invalidate();
        if (changed)
        {
            SelectedIndexChanged?.Invoke(this, EventArgs.Empty);
        }
    }

    protected override void OnEnabledChanged(EventArgs e)
    {
        if (!Enabled)
        {
            _hover = false;
            _popup?.Close();
        }

        Cursor = Enabled ? Cursors.Hand : Cursors.Default;
        base.OnEnabledChanged(e);
        Invalidate();
    }

    protected override void OnGotFocus(EventArgs e)
    {
        _focused = true;
        base.OnGotFocus(e);
        Invalidate();
    }

    protected override void OnLostFocus(EventArgs e)
    {
        _focused = false;
        base.OnLostFocus(e);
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
        base.OnMouseLeave(e);
        Invalidate();
    }

    protected override bool IsInputKey(Keys keyData)
    {
        var code = keyData & Keys.KeyCode;
        return code is Keys.Up or Keys.Down || base.IsInputKey(keyData);
    }

    protected override void OnKeyDown(KeyEventArgs e)
    {
        if (e.KeyCode == Keys.Up || e.KeyCode == Keys.Down)
        {
            if (Enabled && _items.Count > 0)
            {
                var delta = e.KeyCode == Keys.Down ? 1 : -1;
                var next = _selected < 0
                    ? (delta > 0 ? 0 : _items.Count - 1)
                    : Math.Clamp(_selected + delta, 0, _items.Count - 1);
                Select(next);
            }

            e.Handled = true;
            e.SuppressKeyPress = true;
            return;
        }

        if (e.KeyCode is Keys.Enter or Keys.Space)
        {
            if (Enabled)
            {
                TogglePopup();
            }

            e.Handled = true;
            e.SuppressKeyPress = true;
            return;
        }

        if (e.KeyCode == Keys.Escape)
        {
            _popup?.Close();
            e.Handled = true;
            e.SuppressKeyPress = true;
            return;
        }

        base.OnKeyDown(e);
    }

    protected override void OnMouseDown(MouseEventArgs e)
    {
        if (e.Button == MouseButtons.Left && Enabled)
        {
            Focus();
            TogglePopup();
        }

        base.OnMouseDown(e);
    }

    private void Select(int index)
    {
        if (index < 0 || index >= _items.Count || index == _selected)
        {
            return;
        }

        _selected = index;
        Invalidate();
        SelectedIndexChanged?.Invoke(this, EventArgs.Empty);
    }

    private void TogglePopup()
    {
        if (_popup is not null)
        {
            _popup.Close();
            return;
        }

        if (!Enabled || _items.Count == 0)
        {
            return;
        }

        var owner = FindForm();
        if (owner is null || !owner.IsHandleCreated)
        {
            return;
        }

        var popup = new DropdownPopup(_items, _selected, Width, Theme.S(38), Theme.S(6));
        var below = PointToScreen(new Point(0, Height + Theme.S(4)));
        var work = Screen.FromControl(this).WorkingArea;
        var y = below.Y;
        if (y + popup.Height > work.Bottom)
        {
            var above = PointToScreen(new Point(0, 0)).Y - popup.Height - Theme.S(4);
            if (above >= work.Top)
            {
                y = above;
            }
        }

        var x = Math.Max(work.Left + Theme.S(4), Math.Min(below.X, work.Right - popup.Width - Theme.S(4)));
        popup.Location = new Point(x, y);
        popup.Picked = index =>
        {
            if (!IsHandleCreated || IsDisposed)
            {
                return;
            }

            BeginInvoke((Action)(() =>
            {
                if (IsDisposed)
                {
                    return;
                }

                Select(index);
                if (IsHandleCreated && Visible && Enabled)
                {
                    Focus();
                }
            }));
        };
        popup.FormClosed += (_, _) =>
        {
            if (ReferenceEquals(_popup, popup))
            {
                _popup = null;
            }

            if (!IsDisposed)
            {
                Invalidate();
            }
        };
        _popup = popup;
        popup.Show(owner);
    }

    protected override void OnPaint(PaintEventArgs e)
    {
        var g = e.Graphics;
        g.Clear(Theme.Card);
        g.SmoothingMode = SmoothingMode.AntiAlias;

        var rect = new RectangleF(0.5f, 0.5f, Width - 1.5f, Height - 1.5f);
        var radius = Theme.Sf(10f);
        using (var path = Theme.RoundedRect(rect, radius))
        {
            using (var fill = new SolidBrush(Enabled ? Theme.InputFill : Theme.DisabledFill))
            {
                g.FillPath(fill, path);
            }

            var border = !Enabled ? Theme.Hairline
                : _focused ? Theme.Accent
                : _hover ? Theme.Blend(Theme.InputBorder, Theme.Accent, 0.35f)
                : Theme.InputBorder;
            using var pen = new Pen(border, Theme.Sf(_focused ? 2f : 1f));
            g.DrawPath(pen, path);
        }

        var text = SelectedItem ?? _placeholder;
        var hasItem = SelectedItem is not null;
        var textColor = !Enabled ? Theme.DisabledText : hasItem ? Theme.Label : Theme.LabelSecondary;
        var textRect = new Rectangle(Theme.S(14), 0, Math.Max(1, Width - Theme.S(14) - Theme.S(34)), Height);
        TextRenderer.DrawText(
            g,
            text,
            Theme.Body,
            textRect,
            textColor,
            TextFormatFlags.Left | TextFormatFlags.VerticalCenter | TextFormatFlags.SingleLine |
            TextFormatFlags.EndEllipsis | TextFormatFlags.NoPrefix);

        Glyphs.Draw(
            g,
            Glyph.ChevronDown,
            new RectangleF(Width - Theme.Sf(29f), (Height - Theme.Sf(14f)) / 2f, Theme.Sf(14f), Theme.Sf(14f)),
            Enabled ? Theme.LabelSecondary : Theme.DisabledText);
    }

    private sealed class DropdownPopup : Form
    {
        private readonly IReadOnlyList<string> _items;
        private readonly int _selected;
        private readonly int _itemH;
        private readonly int _pad;
        private int _hover;

        public Action<int>? Picked;

        public DropdownPopup(IReadOnlyList<string> items, int selected, int width, int itemHeight, int pad)
        {
            _items = items;
            _selected = selected;
            _itemH = itemHeight;
            _pad = pad;
            _hover = selected;

            AutoScaleMode = AutoScaleMode.None;
            FormBorderStyle = FormBorderStyle.None;
            ShowInTaskbar = false;
            StartPosition = FormStartPosition.Manual;
            BackColor = Theme.Card;
            DoubleBuffered = true;
            KeyPreview = true;
            TabStop = false;
            AccessibleRole = AccessibleRole.List;
            AccessibleName = "选择本机地址";
            SetStyle(
                ControlStyles.UserPaint | ControlStyles.AllPaintingInWmPaint |
                ControlStyles.OptimizedDoubleBuffer | ControlStyles.ResizeRedraw,
                true);
            ClientSize = new Size(width, itemHeight * items.Count + pad * 2);
        }

        protected override void OnResize(EventArgs e)
        {
            base.OnResize(e);
            if (Width <= 0 || Height <= 0)
            {
                return;
            }

            using var path = Theme.RoundedRect(new RectangleF(0, 0, Width, Height), Theme.Sf(10f));
            var old = Region;
            Region = new Region(path);
            old?.Dispose();
        }

        protected override void OnShown(EventArgs e)
        {
            base.OnShown(e);
            Activate();
        }

        protected override void OnDeactivate(EventArgs e)
        {
            base.OnDeactivate(e);
            Close();
        }

        protected override void OnPaint(PaintEventArgs e)
        {
            var g = e.Graphics;
            g.Clear(Theme.Card);
            g.SmoothingMode = SmoothingMode.AntiAlias;

            using (var borderPath = Theme.RoundedRect(new RectangleF(0.5f, 0.5f, Width - 1.5f, Height - 1.5f), Theme.Sf(10f)))
            using (var pen = new Pen(Theme.CardBorder, 1f))
            {
                g.DrawPath(pen, borderPath);
            }

            for (var i = 0; i < _items.Count; i++)
            {
                var row = new RectangleF(_pad, _pad + i * _itemH, Width - _pad * 2, _itemH);
                var isHover = i == _hover;
                if (isHover)
                {
                    using var path = Theme.RoundedRect(row, Theme.Sf(8f));
                    using var fill = new SolidBrush(i == _selected ? Theme.AccentSoft : Theme.Fill);
                    g.FillPath(fill, path);
                }

                var text = _items[i];
                var textRect = new Rectangle(
                    (int)row.X + Theme.S(12),
                    (int)row.Y,
                    Math.Max(1, (int)row.Width - Theme.S(12) - Theme.S(30)),
                    _itemH);
                TextRenderer.DrawText(
                    g,
                    text,
                    Theme.Body,
                    textRect,
                    Theme.Label,
                    TextFormatFlags.Left | TextFormatFlags.VerticalCenter | TextFormatFlags.SingleLine |
                    TextFormatFlags.EndEllipsis | TextFormatFlags.NoPrefix);
                if (i == _selected)
                {
                    Glyphs.Draw(
                        g,
                        Glyph.Check,
                        new RectangleF(row.Right - Theme.Sf(28f), row.Y + (_itemH - Theme.Sf(14f)) / 2f, Theme.Sf(14f), Theme.Sf(14f)),
                        Theme.Accent);
                }
            }
        }

        protected override void OnMouseMove(MouseEventArgs e)
        {
            var index = IndexAt(e.Y);
            if (index != _hover)
            {
                _hover = index;
                Invalidate();
            }

            base.OnMouseMove(e);
        }

        protected override void OnMouseLeave(EventArgs e)
        {
            _hover = -1;
            Invalidate();
            base.OnMouseLeave(e);
        }

        protected override void OnMouseDown(MouseEventArgs e)
        {
            if (e.Button == MouseButtons.Left)
            {
                var index = IndexAt(e.Y);
                if (index >= 0)
                {
                    var callback = Picked;
                    Close();
                    // 关闭弹层后再回写主窗体，避免在 Form 关闭过程中修改宿主控件。
                    callback?.Invoke(index);
                }
            }

            base.OnMouseDown(e);
        }

        protected override void OnKeyDown(KeyEventArgs e)
        {
            if (e.KeyCode == Keys.Escape)
            {
                Close();
                e.Handled = true;
                return;
            }

            if (e.KeyCode == Keys.Enter)
            {
                if (_hover >= 0)
                {
                    Picked?.Invoke(_hover);
                }

                Close();
                e.Handled = true;
                return;
            }

            if (e.KeyCode == Keys.Up || e.KeyCode == Keys.Down)
            {
                var delta = e.KeyCode == Keys.Down ? 1 : -1;
                _hover = Math.Clamp((_hover < 0 ? 0 : _hover) + delta, 0, _items.Count - 1);
                Invalidate();
                e.Handled = true;
            }

            base.OnKeyDown(e);
        }

        private int IndexAt(int y)
        {
            var local = y - _pad;
            if (local < 0)
            {
                return -1;
            }

            var index = local / _itemH;
            return index >= 0 && index < _items.Count ? index : -1;
        }
    }
}
