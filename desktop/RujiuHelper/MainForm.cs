using System.Diagnostics;
using System.Drawing.Drawing2D;
using RujiuHelper.Ui;

namespace RujiuHelper;

/// <summary>
/// 「如旧 · 导出助手」主窗口。
/// 只负责界面与窗口内状态编排：WeFlow 会话读取/导出（WeFlowClient）、一次性传输（TransferServer）、
/// 自检（Program.cs --self-test）与二维码内容均沿用原逻辑；界面层换成暖纸/锈橙的自绘控件。
/// </summary>
internal sealed class MainForm : Form
{
    private const int MaxSessions = 500;
    private const long ImportLimitBytes = 150L * 1024 * 1024;

    static MainForm()
    {
        // 必须在实例字段初始化之前设定 DPI 倍率：Theme.S(...) 在字段初始化阶段就会被调用。
        Theme.Scale = Theme.DetectDpiScale();
    }

    private readonly CancellationTokenSource _lifetime = new();
    private readonly System.Windows.Forms.Timer _tickTimer = new() { Interval = 1000 };
    private readonly ToolTip _tip = new()
    {
        InitialDelay = 600,
        ReshowDelay = 120,
        AutoPopDelay = 7000,
        IsBalloon = false,
    };

    // ── 外壳 ────────────────────────────────────────────────────────────
    private readonly HeaderBand _header = new();
    private readonly Panel _body = new() { BackColor = Theme.Surface, Padding = Padding.Empty };
    private readonly StatusBar _statusBar = new();

    // ── 左卡：选择聊天 ───────────────────────────────────────────────────
    private readonly RoundedPanel _listCard = new() { CornerRadius = 20, FillColor = Theme.Card, BorderColor = Theme.CardBorder };
    private readonly StepHeader _listStep = new();
    private readonly Label _listNote = new();
    private readonly RoundedTextBox _searchBox = new(search: true);
    private readonly RoundedButton _refreshButton = new();
    private readonly SessionList _sessionList = new();
    private readonly RoundedButton _exportButton = new();
    private readonly RoundedButton _initButton = new();
    private readonly Label _listHelp = new();

    // ── 右卡：用手机接收 ─────────────────────────────────────────────────
    private readonly RoundedPanel _resultCard = new() { CornerRadius = 20, FillColor = Theme.Card, BorderColor = Theme.CardBorder };
    private readonly StepHeader _resultStep = new();
    private readonly Label _resultNote = new();
    private readonly NoticeBar _resultNotice = new() { Visible = false };
    private readonly QrStage _qrStage = new();
    private readonly RoundedDropdown _addressCombo = new();
    private readonly RoundedButton _rotateButton = new();
    private readonly RoundedTextBox _linkBox = new(readOnly: true);
    private readonly RoundedButton _copyButton = new();
    private readonly RoundedButton _saveButton = new();
    private readonly Label _countdownLabel = new();
    private readonly Label _resultFooter = new();

    // ── 数据与状态 ──────────────────────────────────────────────────────
    private readonly List<SessionRow> _sessions = [];
    private TransferServer? _server;
    private List<LocalAddress>? _addresses;
    private int _addressIndex = -1;
    private string? _nodePath;
    private string? _cliPath;
    private byte[]? _lastExportBytes;
    private string? _lastExportPath;
    private string _lastExportName = string.Empty;

    private bool _busy;
    private bool _loading = true;
    private bool _exporting;
    private bool _loadFailed;
    private bool _syncingAddress;
    private bool _layingOut;
    private bool _stacked;
    private int _visibleCount;
    private string? _currentLink;
    private string? _linkTipShown;
    private UiPhase _uiPhase = UiPhase.Idle;

    private enum UiPhase
    {
        Idle,
        Preparing,
        Waiting,
        Delivered,
        Expired,
        Unavailable,
    }

    public MainForm()
    {
        SuspendLayout();
        AutoScaleMode = AutoScaleMode.None;
        Font = Theme.Body;
        BackColor = Theme.Surface;
        ForeColor = Theme.Label;
        Text = "如旧 · 导出助手";
        Icon = Theme.CreateAppIcon();
        StartPosition = FormStartPosition.CenterScreen;
        DoubleBuffered = true;
        KeyPreview = true;
        AllowDrop = false;

        BuildLayout();
        WireEvents();

        var work = Screen.PrimaryScreen?.WorkingArea ?? new Rectangle(0, 0, 1366, 768);
        var minW = Math.Min(Theme.S(760), work.Width);
        var minH = Math.Min(Theme.S(700), work.Height);
        MinimumSize = new Size(minW, minH);
        var w = Math.Min(Theme.S(1120), work.Width - Theme.S(24));
        var h = Math.Min(Theme.S(800), work.Height - Theme.S(64));
        ClientSize = new Size(Math.Max(Theme.S(640), w), Math.Max(Theme.S(560), h));

        _sessionList.SetLoading();
        _statusBar.SetPersistent("准备就绪 · 聊天内容留在本机，只有点下导出后才开始传输。", StatusTone.Neutral);
        LayoutAll();
        UpdateUi();
        ResumeLayout(false);
    }

    // ─────────────────────────────────────────────────────────────────────
    // 构建
    // ─────────────────────────────────────────────────────────────────────

    private void BuildLayout()
    {
        _header.BackColor = Theme.Surface;
        _header.AccessibleRole = AccessibleRole.TitleBar;
        _header.AccessibleName = "如旧 · 导出助手";

        _body.AutoScroll = false;

        // 左卡
        _listStep.Configure(1, "选择聊天");
        _listStep.AccessibleName = "步骤 1：选择聊天";
        _listNote.Text = "选择要交给手机的聊天；二维码只在本机生成。";
        StyleLabel(_listNote, Theme.Secondary, Theme.LabelSecondary);
        _listNote.AutoEllipsis = true;

        _searchBox.PlaceholderText = "搜索昵称或微信号";
        _searchBox.InputAccessibleName = "搜索会话";
        _searchBox.Height = Theme.S(42);
        _searchBox.BackColor = Theme.Card;

        _refreshButton.Variant = ButtonVariant.Secondary;
        _refreshButton.Glyph = Glyph.Refresh;
        _refreshButton.Text = "刷新";
        _refreshButton.Font = Theme.SecondaryBold;
        _refreshButton.LogicalRadius = 10f;
        _refreshButton.Backdrop = Theme.Card;
        _refreshButton.AccessibleName = "刷新会话列表";

        _exportButton.Variant = ButtonVariant.Primary;
        _exportButton.Glyph = Glyph.ArrowRight;
        _exportButton.Text = "导出并生成二维码";
        _exportButton.Font = Theme.PrimaryButton;
        _exportButton.LogicalRadius = 12f;
        _exportButton.Backdrop = Theme.Card;
        _exportButton.AccessibleDescription = "导出选中的会话，并生成仅供一台手机下载一次的一次性二维码。";

        _initButton.Variant = ButtonVariant.Ghost;
        _initButton.Glyph = Glyph.None;
        _initButton.TrailingGlyph = Glyph.ArrowRight;
        _initButton.Text = "WeFlow 初始化向导";
        _initButton.Font = Theme.Font(13f, FontStyle.Bold);
        _initButton.AlignLeft = true;
        _initButton.LogicalRadius = 8f;
        _initButton.Backdrop = Theme.Card;
        _initButton.Padding = new Padding(Theme.S(8), 0, Theme.S(8), 0);
        _initButton.AccessibleName = "打开 WeFlow 初始化向导";
        _initButton.AccessibleDescription = "打开终端，按 WeFlow 提示完成初始化；完成后回到本窗口点刷新。";

        _listHelp.Text = "双击或 Enter 导出";
        StyleLabel(_listHelp, Theme.Caption, Theme.LabelTertiary);
        _listHelp.TextAlign = ContentAlignment.MiddleRight;
        _listHelp.AutoEllipsis = true;

        _listCard.Controls.AddRange([_listStep, _listNote, _searchBox, _refreshButton, _sessionList, _exportButton, _initButton, _listHelp]);

        // 右卡
        _resultStep.Configure(2, "用手机接收");
        _resultStep.AccessibleName = "步骤 2：用手机接收";
        _resultNote.Text = "用手机「如旧」扫描二维码；电脑与手机需在同一 Wi-Fi 下。";
        StyleLabel(_resultNote, Theme.Secondary, Theme.LabelSecondary);
        _resultNote.AutoEllipsis = true;
        _resultNotice.AccessibleName = "导出错误提示";
        _resultNotice.BackColor = Theme.Card;

        _addressCombo.InputAccessibleName = "本机局域网地址";
        _addressCombo.PlaceholderText = "导出后可选择局域网地址";
        _addressCombo.BackColor = Theme.Card;

        _rotateButton.Variant = ButtonVariant.Secondary;
        _rotateButton.Glyph = Glyph.Refresh;
        _rotateButton.Text = "重新生成";
        _rotateButton.Font = Theme.SecondaryBold;
        _rotateButton.LogicalRadius = 10f;
        _rotateButton.Backdrop = Theme.Card;
        _rotateButton.AccessibleName = "重新生成二维码";

        _linkBox.PlaceholderText = "导出后在这里显示一次性链接";
        _linkBox.InputAccessibleName = "一次性下载链接";
        _linkBox.InnerBox.BackColor = Theme.InputFill;
        _linkBox.InnerBox.ForeColor = Theme.Label;
        _linkBox.BackColor = Theme.Card;

        _copyButton.Variant = ButtonVariant.Secondary;
        _copyButton.Glyph = Glyph.Copy;
        _copyButton.Text = "复制链接";
        _copyButton.Font = Theme.SecondaryBold;
        _copyButton.LogicalRadius = 10f;
        _copyButton.Backdrop = Theme.Card;
        _copyButton.AccessibleName = "复制一次性链接";

        _saveButton.Variant = ButtonVariant.Secondary;
        _saveButton.Glyph = Glyph.Download;
        _saveButton.Text = "保存到电脑";
        _saveButton.Font = Theme.SecondaryBold;
        _saveButton.LogicalRadius = 10f;
        _saveButton.Backdrop = Theme.Card;
        _saveButton.AccessibleName = "保存导出文件到电脑";

        _countdownLabel.Text = "尚未生成链接";
        _countdownLabel.BackColor = Theme.Card;
        _countdownLabel.ForeColor = Theme.LabelTertiary;
        _countdownLabel.Font = Theme.CaptionBold;
        _countdownLabel.TextAlign = ContentAlignment.MiddleRight;
        _countdownLabel.AutoEllipsis = true;

        _resultFooter.Text = "一次性链接 · 15 分钟内有效 · 首次成功下载后失效 · 不经过云端";
        StyleLabel(_resultFooter, Theme.Caption, Theme.LabelTertiary);
        _resultFooter.TextAlign = ContentAlignment.MiddleCenter;
        _resultFooter.AutoEllipsis = true;

        _resultCard.Controls.AddRange([
            _resultStep, _resultNote, _resultNotice, _qrStage, _addressCombo, _rotateButton,
            _linkBox, _copyButton, _saveButton, _countdownLabel, _resultFooter,
        ]);

        _body.Controls.AddRange([_listCard, _resultCard]);
        _statusBar.AccessibleRole = AccessibleRole.StatusBar;
        _statusBar.AccessibleName = "状态栏";

        Controls.AddRange([_header, _body, _statusBar]);

        // Tab 顺序：搜索 → 刷新 → 会话列表 → 导出 → 初始化向导 → 二维码覆盖按钮 → 地址 → 链接 → 复制 → 重新生成 → 保存。
        _listCard.TabIndex = 0;
        _resultCard.TabIndex = 1;
        _statusBar.TabStop = false;
        _body.TabStop = false;
        _header.TabStop = false;

        _searchBox.TabIndex = 0;
        _refreshButton.TabIndex = 1;
        _sessionList.TabIndex = 2;
        _exportButton.TabIndex = 3;
        _initButton.TabIndex = 4;

        _qrStage.TabIndex = 0;
        _addressCombo.TabIndex = 1;
        _linkBox.TabIndex = 2;
        _copyButton.TabIndex = 3;
        _rotateButton.TabIndex = 4;
        _saveButton.TabIndex = 5;

        _searchBox.InnerBox.TabIndex = 0;
        _linkBox.InnerBox.TabIndex = 0;

        // ToolTip：关键操作都有解释，且不依赖 hover 才能理解按钮。
        _tip.SetToolTip(_searchBox.InnerBox, "按昵称或微信号搜索（Ctrl+F）");
        _tip.SetToolTip(_refreshButton, "重新读取 WeFlow 会话列表（F5）");
        _tip.SetToolTip(_sessionList, "单击选中；双击或按 Enter 导出并生成一次性二维码。");
        _tip.SetToolTip(_exportButton, "导出选中的会话并生成一次性二维码（Ctrl+E）");
        _tip.SetToolTip(_initButton, "打开终端，按 WeFlow 的提示完成初始化；完成后回到这里点「刷新」。");
        _tip.SetToolTip(_addressCombo, "选择手机也能访问到的本机局域网地址。");
        _tip.SetToolTip(_linkBox.InnerBox, "导出后这里会出现一次性链接");
        _tip.SetToolTip(_rotateButton, "重新生成后，旧二维码与旧链接立即失效，有效期重新计时。");
        _tip.SetToolTip(_copyButton, "复制一次性下载链接，可在手机浏览器中打开。");
        _tip.SetToolTip(_saveButton, "把这次导出的文件另存一份到电脑，不经过二维码。");
    }

    private static void StyleLabel(Label label, Font font, Color color)
    {
        label.AutoSize = false;
        label.BackColor = Theme.Card;
        label.ForeColor = color;
        label.Font = font;
        label.UseMnemonic = false;
        label.TabStop = false;
    }

    private void WireEvents()
    {
        _searchBox.TextChanged += (_, _) =>
        {
            if (_busy || _loading)
            {
                return;
            }

            ApplyFilter();
        };
        _searchBox.InnerBox.KeyDown += (_, e) =>
        {
            if (e.KeyCode == Keys.Enter)
            {
                e.SuppressKeyPress = true;
                e.Handled = true;
                if (!_busy && !_loading)
                {
                    if (_sessionList.SelectedSession is not null)
                    {
                        _ = ExportSelectedAsync();
                    }
                    else
                    {
                        _sessionList.Focus();
                    }
                }
            }
            else if (e.KeyCode == Keys.Escape && _searchBox.Text.Length > 0)
            {
                e.SuppressKeyPress = true;
                e.Handled = true;
                _searchBox.Text = string.Empty;
            }
        };

        _refreshButton.Click += async (_, _) => await LoadSessionsAsync();
        _sessionList.SelectedSessionChanged += (_, _) => UpdateUi();
        _sessionList.ItemActivated += (_, _) =>
        {
            if (!_busy && !_loading)
            {
                _ = ExportSelectedAsync();
            }
        };
        _sessionList.EmptyActionClicked += (_, _) => OnEmptyAction();
        _exportButton.Click += async (_, _) => await ExportSelectedAsync();
        _initButton.Click += (_, _) => OpenInitGuide();

        _qrStage.RegenerateClicked += (_, _) => RotateLink();
        _addressCombo.SelectedIndexChanged += (_, _) =>
        {
            if (_syncingAddress)
            {
                return;
            }

            _addressIndex = _addressCombo.SelectedIndex;
            UpdateUi();
        };
        _rotateButton.Click += (_, _) => RotateLink();
        _linkBox.InnerBox.KeyDown += (_, e) =>
        {
            if (e.Control && e.KeyCode == Keys.C)
            {
                // 让原生 TextBox 处理复制；这里只负责在链接为空时不显示误导性提示。
            }
        };
        _copyButton.Click += (_, _) => CopyLink();
        _saveButton.Click += (_, _) => SaveLocalCopy();

        _resultNotice.ActionClicked += (_, _) =>
        {
            HideResultNotice();
            if (!_busy && !_loading)
            {
                _ = ExportSelectedAsync();
            }
        };

        _tickTimer.Tick += (_, _) =>
        {
            if (IsDisposed)
            {
                return;
            }

            if (_server?.HasPayload == true || _exporting || _uiPhase == UiPhase.Preparing)
            {
                UpdateUi();
            }
        };

        _listCard.Resize += (_, _) => LayoutLeftCard();
        _resultCard.Resize += (_, _) => LayoutResultCard();
    }

    // ─────────────────────────────────────────────────────────────────────
    // 布局：两个卡片随窗口宽度在双栏 / 单列堆叠间切换；高度不足时单列滚动
    // ─────────────────────────────────────────────────────────────────────

    protected override void OnLayout(LayoutEventArgs levent)
    {
        base.OnLayout(levent);
        LayoutAll();
    }

    private void LayoutAll()
    {
        if (_layingOut || !IsHandleCreated)
        {
            return;
        }

        _layingOut = true;
        try
        {
            var w = ClientSize.Width;
            var h = ClientSize.Height;
            var headerH = Theme.S(86);
            var statusH = Theme.S(42);
            _header.SetBounds(0, 0, Math.Max(1, w), headerH);
            _statusBar.SetBounds(0, Math.Max(0, h - statusH), Math.Max(1, w), statusH);
            _body.SetBounds(0, headerH, Math.Max(1, w), Math.Max(1, h - headerH - statusH));

            var stacked = w < Theme.S(1000);
            if (stacked != _stacked || _body.AutoScroll != stacked)
            {
                _stacked = stacked;
                _body.AutoScroll = stacked;
                _body.AutoScrollPosition = Point.Empty;
                _body.AutoScrollMinSize = stacked ? new Size(0, Theme.S(560) + Theme.S(16) + Theme.S(620) + Theme.S(24)) : Size.Empty;
            }

            var padX = Theme.S(26);
            var padTop = Theme.S(4);
            var padBottom = Theme.S(12);
            var gap = Theme.S(18);

            if (stacked)
            {
                var scrollW = SystemInformation.VerticalScrollBarWidth;
                var cardW = Math.Max(Theme.S(320), _body.ClientSize.Width - padX * 2 - scrollW);
                var listH = Theme.S(560);
                var resultH = Theme.S(620);
                _listCard.SetBounds(padX, padTop, cardW, listH);
                _resultCard.SetBounds(padX, padTop + listH + gap, cardW, resultH);
            }
            else
            {
                var contentW = Math.Max(0, _body.ClientSize.Width - padX * 2);
                var cardH = Math.Max(Theme.S(500), _body.ClientSize.Height - padTop - padBottom);
                var listW = (int)Math.Round((contentW - gap) * 0.46f);
                var resultW = Math.Max(Theme.S(360), contentW - gap - listW);
                _listCard.SetBounds(padX, padTop, listW, cardH);
                _resultCard.SetBounds(padX + listW + gap, padTop, resultW, cardH);
            }
        }
        finally
        {
            _layingOut = false;
        }
    }

    private void LayoutLeftCard()
    {
        if (_listCard.Width <= 0 || _listCard.Height <= 0)
        {
            return;
        }

        var w = _listCard.Width;
        var h = _listCard.Height;
        var padX = Theme.S(22);
        var padTop = Theme.S(18);
        var padBottom = Theme.S(16);
        var innerW = Math.Max(1, w - padX * 2);

        var stepH = Theme.S(32);
        var noteH = Theme.S(22);
        var searchH = Theme.S(42);
        var exportH = Theme.S(46);
        var initRowH = Theme.S(32);

        var y = padTop;
        _listStep.SetBounds(padX, y, innerW, stepH);
        y += stepH + Theme.S(2);
        _listNote.SetBounds(padX, y, innerW, noteH);
        y += noteH + Theme.S(8);

        var refreshW = Theme.S(92);
        var searchW = Math.Max(Theme.S(120), innerW - refreshW - Theme.S(8));
        _searchBox.SetBounds(padX, y, searchW, searchH);
        _refreshButton.SetBounds(padX + innerW - refreshW, y, refreshW, searchH);
        y += searchH + Theme.S(10);

        var initY = h - padBottom - initRowH;
        var exportY = initY - Theme.S(8) - exportH;
        _exportButton.SetBounds(padX, exportY, innerW, exportH);

        var listH = Math.Max(Theme.S(80), exportY - Theme.S(10) - y);
        _sessionList.SetBounds(padX, y, innerW, listH);

        var initTextW = TextRenderer.MeasureText(
            _initButton.Text,
            _initButton.Font,
            new Size(int.MaxValue, int.MaxValue),
            TextFormatFlags.NoPrefix | TextFormatFlags.SingleLine).Width;
        var initW = Math.Min(innerW, initTextW + Theme.S(8) + Theme.S(8) + Theme.S(14) + Theme.S(8));
        _initButton.SetBounds(padX, initY, initW, initRowH);

        var helpW = Math.Min(
            Math.Max(0, innerW - initW - Theme.S(8)),
            TextRenderer.MeasureText(_listHelp.Text, _listHelp.Font, new Size(int.MaxValue, int.MaxValue), TextFormatFlags.NoPrefix | TextFormatFlags.SingleLine).Width + Theme.S(2));
        _listHelp.SetBounds(padX + innerW - helpW, initY, helpW, initRowH);
    }

    private void LayoutResultCard()
    {
        if (_resultCard.Width <= 0 || _resultCard.Height <= 0)
        {
            return;
        }

        var w = _resultCard.Width;
        var h = _resultCard.Height;
        var padX = Theme.S(22);
        var padTop = Theme.S(18);
        var padBottom = Theme.S(16);
        var innerW = Math.Max(1, w - padX * 2);

        var stepH = Theme.S(32);
        var noteH = Theme.S(22);
        var addrH = Theme.S(42);
        var linkH = Theme.S(42);
        var bottomH = Theme.S(40);
        var footerH = Theme.S(18);
        var gapS = Theme.S(8);
        var rotateW = Theme.S(112);
        var copyW = Theme.S(112);
        var saveW = Theme.S(146);

        var yFooter = h - padBottom - footerH;
        var yBottom = yFooter - gapS - bottomH;
        var yLink = yBottom - gapS - linkH;
        var yAddr = yLink - gapS - addrH;

        var y = padTop;
        _resultStep.SetBounds(padX, y, innerW, stepH);
        y += stepH + Theme.S(2);
        _resultNote.SetBounds(padX, y, innerW, noteH);
        y += noteH + Theme.S(10);
        if (_resultNotice.Visible)
        {
            _resultNotice.SetBounds(padX, y, innerW, Theme.S(34));
            y += Theme.S(34) + gapS;
        }

        var stageY = y;
        var stageH = Math.Max(Theme.S(190), yAddr - Theme.S(10) - stageY);
        _qrStage.SetBounds(padX, stageY, innerW, stageH);

        _addressCombo.SetBounds(padX, yAddr, Math.Max(Theme.S(120), innerW - rotateW - gapS), addrH);
        _rotateButton.SetBounds(padX + innerW - rotateW, yAddr, rotateW, addrH);

        _linkBox.SetBounds(padX, yLink, Math.Max(Theme.S(120), innerW - copyW - gapS), linkH);
        _copyButton.SetBounds(padX + innerW - copyW, yLink, copyW, linkH);

        _saveButton.SetBounds(padX, yBottom, Math.Min(saveW, innerW), bottomH);
        var countdownX = _saveButton.Right + gapS;
        _countdownLabel.SetBounds(countdownX, yBottom, Math.Max(1, padX + innerW - countdownX), bottomH);

        _resultFooter.SetBounds(padX, yFooter, innerW, footerH);
    }

    // ─────────────────────────────────────────────────────────────────────
    // 状态同步（一个入口，避免按钮可用性与视觉状态各说各话）
    // ─────────────────────────────────────────────────────────────────────

    private void UpdateUi()
    {
        if (IsDisposed)
        {
            return;
        }

        var selected = _sessionList.SelectedSession;
        var hasPayload = _server?.HasPayload == true;
        var delivered = hasPayload && _server!.IsDelivered;
        var remaining = hasPayload ? _server!.Remaining : TimeSpan.Zero;
        var addresses = _addresses;
        var hasAddress = addresses is not null && _addressIndex >= 0 && _addressIndex < addresses.Count;
        var exporting = _exporting;
        var expired = hasPayload && !delivered && !exporting && remaining <= TimeSpan.Zero;
        var unavailable = hasPayload && !delivered && !exporting && !expired && !hasAddress;
        var waiting = hasPayload && !delivered && !exporting && !expired && hasAddress;

        UiPhase phase;
        if (exporting)
        {
            phase = UiPhase.Preparing;
        }
        else if (!hasPayload)
        {
            phase = UiPhase.Idle;
        }
        else if (delivered)
        {
            phase = UiPhase.Delivered;
        }
        else if (expired)
        {
            phase = UiPhase.Expired;
        }
        else if (unavailable)
        {
            phase = UiPhase.Unavailable;
        }
        else
        {
            phase = UiPhase.Waiting;
        }

        var link = waiting ? _server!.LinkFor(addresses![_addressIndex].Ip) : null;
        _currentLink = link;
        if (!string.Equals(link, _linkTipShown, StringComparison.Ordinal))
        {
            _linkTipShown = link;
            _tip.SetToolTip(_linkBox.InnerBox, string.IsNullOrEmpty(link) ? "导出后这里会出现一次性链接" : link);
        }

        // ── 步骤 1 ──
        _listStep.SetState(hasPayload || exporting ? StepState.Done : StepState.Active);
        if (_loading)
        {
            _listStep.SetPill("读取中…", Theme.AccentSoft, Theme.Accent);
        }
        else if (_loadFailed)
        {
            _listStep.SetPill("读取失败", Theme.DestructiveSoft, Theme.Destructive);
        }
        else if (_nodePath is null || _cliPath is null)
        {
            _listStep.SetPill("需要 WeFlow", Theme.WarningSoft, Theme.Warning);
        }
        else if (_sessions.Count == 0)
        {
            _listStep.SetPill("暂无会话", Theme.Fill, Theme.LabelSecondary);
        }
        else if (_visibleCount != _sessions.Count)
        {
            _listStep.SetPill($"{_visibleCount} / {_sessions.Count} 个", Theme.Fill, Theme.LabelSecondary);
        }
        else
        {
            _listStep.SetPill($"{_sessions.Count} 个会话", Theme.Fill, Theme.LabelSecondary);
        }

        // ── 步骤 2 ──
        _resultStep.SetState(phase switch
        {
            UiPhase.Idle => StepState.Pending,
            UiPhase.Delivered => StepState.Done,
            _ => StepState.Active,
        });
        switch (phase)
        {
            case UiPhase.Preparing:
                _resultStep.SetPill("准备中…", Theme.AccentSoft, Theme.Accent);
                break;
            case UiPhase.Waiting:
                _resultStep.SetPill("等待扫码", Theme.AccentSoft, Theme.Accent);
                break;
            case UiPhase.Delivered:
                _resultStep.SetPill("已送达", Theme.SuccessSoft, Theme.Success);
                break;
            case UiPhase.Expired:
                _resultStep.SetPill("已过期", Theme.WarningSoft, Theme.Warning);
                break;
            case UiPhase.Unavailable:
                _resultStep.SetPill("网络未连接", Theme.WarningSoft, Theme.Warning);
                break;
            default:
                _resultStep.SetPill("等待导出", Theme.Fill, Theme.LabelSecondary);
                break;
        }

        // ── 左侧控件可用性 ──
        var idleForInput = !_busy && !_loading;
        _searchBox.Enabled = idleForInput;
        _refreshButton.Enabled = idleForInput;
        _refreshButton.IsBusy = _loading;
        _sessionList.Enabled = idleForInput;
        var canExport = idleForInput && selected is not null && _nodePath is not null && _cliPath is not null;
        _exportButton.Enabled = canExport;
        _exportButton.IsBusy = exporting;
        _exportButton.Text = exporting ? "正在导出…" : "导出并生成二维码";
        _initButton.Enabled = idleForInput;

        // ── 二维码舞台 ──
        _qrStage.SetPhase(
            phase switch
            {
                UiPhase.Preparing => StagePhase.Waiting,
                UiPhase.Waiting => StagePhase.Waiting,
                UiPhase.Delivered => StagePhase.Delivered,
                UiPhase.Expired => StagePhase.Expired,
                UiPhase.Unavailable => StagePhase.Unavailable,
                _ => StagePhase.Idle,
            },
            phase == UiPhase.Waiting ? link : null);

        // ── 地址下拉 ──
        _addressCombo.Enabled = hasPayload && hasAddress && !_busy;
        var addressPlaceholder = exporting
            ? "正在检测网络地址…"
            : !hasPayload
                ? "导出后可选择局域网地址"
                : addresses is { Count: > 0 }
                    ? "选择局域网地址"
                    : "未检测到局域网地址";
        if (_addressCombo.PlaceholderText != addressPlaceholder)
        {
            _addressCombo.PlaceholderText = addressPlaceholder;
        }

        // ── 链接、复制、重新生成、保存 ──
        if (waiting && link is not null)
        {
            if (_linkBox.Text != link)
            {
                _linkBox.Text = link;
            }

            if (_linkBox.PlaceholderText.Length > 0)
            {
                _linkBox.PlaceholderText = string.Empty;
            }
        }
        else
        {
            if (_linkBox.Text.Length > 0)
            {
                _linkBox.Text = string.Empty;
            }

            var placeholder = phase switch
            {
                UiPhase.Preparing => "正在生成一次性链接…",
                UiPhase.Delivered => "已送达 · 链接已失效",
                UiPhase.Expired => "已过期 · 请重新生成二维码",
                UiPhase.Unavailable => "未找到可用的局域网地址",
                _ => "导出后在这里显示一次性链接",
            };
            if (_linkBox.PlaceholderText != placeholder)
            {
                _linkBox.PlaceholderText = placeholder;
            }
        }

        _linkBox.Enabled = waiting && link is not null && !_busy;
        _copyButton.Enabled = waiting && link is not null && !_busy;
        _rotateButton.Enabled = hasPayload && !_busy && !_loading;
        _saveButton.Enabled = _lastExportBytes is not null && !exporting;

        // ── 倒计时 ──
        string countdownText;
        Color countdownColor;
        if (exporting)
        {
            countdownText = "正在准备一次性链接…";
            countdownColor = Theme.LabelSecondary;
        }
        else if (!hasPayload)
        {
            countdownText = "尚未生成链接";
            countdownColor = Theme.LabelTertiary;
        }
        else if (delivered)
        {
            countdownText = "已送达 · 链接已失效";
            countdownColor = Theme.Success;
        }
        else if (expired)
        {
            countdownText = "链接已过期";
            countdownColor = Theme.Warning;
        }
        else if (!hasAddress)
        {
            countdownText = "等待网络地址";
            countdownColor = Theme.Warning;
        }
        else
        {
            var seconds = Math.Max(0, (int)Math.Ceiling(remaining.TotalSeconds));
            countdownText = $"{seconds / 60:00}:{seconds % 60:00} 后失效";
            countdownColor = seconds <= 60 ? Theme.Warning : Theme.Accent;
        }

        if (_countdownLabel.Text != countdownText)
        {
            _countdownLabel.Text = countdownText;
        }

        _countdownLabel.ForeColor = countdownColor;

        // ── 状态条只在跨入终态时更新；导出/复制等动作在 UpdateUi 之后自行写状态 ──
        if (phase == UiPhase.Expired && _uiPhase != UiPhase.Expired)
        {
            _statusBar.SetPersistent("二维码已过期。点击「重新生成二维码」可再次获取。", StatusTone.Warning);
        }
        else if (phase == UiPhase.Delivered && _uiPhase != UiPhase.Delivered)
        {
            _statusBar.SetPersistent("手机已成功下载，请回到「如旧」完成导入。", StatusTone.Success);
        }

        _uiPhase = phase;
    }

    // ─────────────────────────────────────────────────────────────────────
    // 读取会话
    // ─────────────────────────────────────────────────────────────────────

    private async Task LoadSessionsAsync()
    {
        if (_busy)
        {
            return;
        }

        _busy = true;
        _loading = true;
        _loadFailed = false;
        _sessionList.SetLoading();
        ResetListPills();
        UpdateUi();
        _statusBar.SetPersistent("正在读取 WeFlow 的会话列表…", StatusTone.Busy);

        try
        {
            _nodePath = WeFlowClient.FindNode();
            _cliPath = WeFlowClient.FindCli();
            if (_nodePath is null || _cliPath is null)
            {
                _sessions.Clear();
                _visibleCount = 0;
                _sessionList.SetEmpty(
                    "还没有找到 WeFlow",
                    "请使用完整发行包，或设置 RUJIU_NODE_EXE / RUJIU_WEFLOW_CLI。",
                    string.Empty,
                    EmptyActionKind.None);
                _statusBar.SetPersistent("没有找到 WeFlow CLI 或 Node.js。请使用完整发行包，或设置 RUJIU_NODE_EXE / RUJIU_WEFLOW_CLI。", StatusTone.Warning);
                return;
            }

            var rows = await WeFlowClient.ListSessionsAsync(_nodePath, _cliPath, string.Empty, MaxSessions, _lifetime.Token);
            _sessions.Clear();
            _sessions.AddRange(rows);
            _loadFailed = false;
            ApplyFilter(selectedUsername: null);

            if (rows.Count == 0)
            {
                _statusBar.SetPersistent("WeFlow 没有返回会话。若第一次使用，请点「WeFlow 初始化向导…」。", StatusTone.Neutral);
            }
            else
            {
                _statusBar.SetPersistent(
                    $"已读取 {rows.Count} 个会话 · 聊天内容留在本机，只有点下导出后才开始传输。",
                    StatusTone.Neutral);
            }
        }
        catch (OperationCanceledException)
        {
            // 关闭窗口时取消：安静退出。
        }
        catch (Exception ex)
        {
            LogError(ex);
            _loadFailed = true;
            _sessions.Clear();
            _visibleCount = 0;
            var friendly = Friendly(ex);
            _sessionList.SetEmpty("读取会话失败", friendly, "重试", EmptyActionKind.Retry);
            _statusBar.SetPersistent($"读取会话失败：{friendly}", StatusTone.Error);
        }
        finally
        {
            _busy = false;
            _loading = false;
            UpdateUi();
        }
    }

    private void ResetListPills()
    {
        // UpdateUi 会按 _loading / _loadFailed 等重新计算胶囊，这里无需额外状态。
    }

    private void ApplyFilter(string? selectedUsername = null)
    {
        if (_loadFailed)
        {
            UpdateUi();
            return;
        }

        var keyword = _searchBox.Text.Trim();
        var previous = selectedUsername ?? _sessionList.SelectedSession?.Username;

        if (_sessions.Count == 0)
        {
            _visibleCount = 0;
            if (_nodePath is null || _cliPath is null)
            {
                _sessionList.SetEmpty(
                    "还没有找到 WeFlow",
                    "请使用完整发行包，或设置 RUJIU_NODE_EXE / RUJIU_WEFLOW_CLI。",
                    string.Empty,
                    EmptyActionKind.None);
            }
            else
            {
                _sessionList.SetEmpty(
                    "还没有可导出的聊天",
                    "完成 WeFlow 初始化后，点「刷新」；电脑上的会话会出现在这里。",
                    "打开初始化向导",
                    EmptyActionKind.OpenInit);
            }

            UpdateUi();
            return;
        }

        List<SessionRow> filtered;
        if (keyword.Length == 0)
        {
            filtered = _sessions;
        }
        else
        {
            filtered = _sessions
                .Where(r => r.Display.Contains(keyword, StringComparison.OrdinalIgnoreCase) ||
                            r.Username.Contains(keyword, StringComparison.OrdinalIgnoreCase))
                .ToList();
        }

        _visibleCount = filtered.Count;
        if (filtered.Count == 0)
        {
            _sessionList.SetEmpty(
                "没有找到匹配的会话",
                $"没有昵称或微信号包含「{keyword}」的聊天。试试更短的关键词。",
                "清除搜索",
                EmptyActionKind.ClearSearch);
        }
        else
        {
            _sessionList.SetRows(filtered, previous);
        }

        UpdateUi();
    }

    private void OnEmptyAction()
    {
        switch (_sessionList.EmptyActionKind)
        {
            case EmptyActionKind.ClearSearch:
                _searchBox.Text = string.Empty;
                _searchBox.FocusInput();
                break;
            case EmptyActionKind.Retry:
                _ = LoadSessionsAsync();
                break;
            case EmptyActionKind.OpenInit:
                OpenInitGuide();
                break;
        }
    }

    // ─────────────────────────────────────────────────────────────────────
    // 导出 → 生成一次性链接 / 二维码
    // ─────────────────────────────────────────────────────────────────────

    private async Task ExportSelectedAsync()
    {
        if (_busy || _loading)
        {
            return;
        }

        var session = _sessionList.SelectedSession;
        if (session is null)
        {
            return;
        }

        if (_nodePath is null || _cliPath is null)
        {
            _statusBar.SetPersistent("还没有找到 WeFlow。请先完成 WeFlow 初始化向导，再点「刷新」。", StatusTone.Warning);
            return;
        }

        _busy = true;
        _exporting = true;
        HideResultNotice();
        UpdateUi();
        _statusBar.SetPersistent($"正在导出「{session.Display}」…", StatusTone.Busy);

        try
        {
            var result = await WeFlowClient.ExportAsync(_nodePath, _cliPath, session, _lifetime.Token);
            var bytes = await File.ReadAllBytesAsync(result.FilePath, _lifetime.Token);
            if (bytes.Length == 0 || bytes.Length > ImportLimitBytes)
            {
                throw new WeFlowException("导出文件大小不在 1 字节到 150 MiB 的可导入范围内。");
            }

            _lastExportPath = result.FilePath;
            _lastExportBytes = bytes;
            _lastExportName = session.Display;

            _server ??= new TransferServer();
            _server.Delivered -= OnDelivered;
            _server.Delivered += OnDelivered;
            _server.SetPayload(bytes, session.Display, result.MessageCount);

            var addresses = LocalAddresses.PrivateIPv4();
            _addresses = addresses;
            _addressIndex = addresses.Count > 0 ? 0 : -1;
            _syncingAddress = true;
            try
            {
                _addressCombo.SetItems(
                    addresses.Select(a => a.ToString()).ToList(),
                    _addressIndex,
                    addresses.Count > 0 ? "选择局域网地址" : "未检测到局域网地址");
            }
            finally
            {
                _syncingAddress = false;
            }

            HideResultNotice();
            UpdateUi();

            if (addresses.Count == 0)
            {
                _statusBar.SetPersistent(
                    "导出完成，但没有找到可用的局域网地址。请把电脑接入 Wi-Fi 或有线网络，再重新检测。",
                    StatusTone.Warning);
            }
            else
            {
                _statusBar.SetPersistent(
                    $"已为「{session.Display}」生成一次性二维码 · {result.MessageCount} 条消息 · 15 分钟内有效。",
                    StatusTone.Success);
            }
        }
        catch (OperationCanceledException)
        {
            // 窗口关闭时取消。
        }
        catch (Exception ex)
        {
            LogError(ex);
            var friendly = Friendly(ex);
            ShowResultNotice($"导出未完成：{friendly}");
            UpdateUi();
            _statusBar.SetPersistent($"导出失败：{friendly}", StatusTone.Error);
        }
        finally
        {
            _busy = false;
            _exporting = false;
            _exportButton.IsBusy = false;
            UpdateUi();
        }
    }

    private void ShowResultNotice(string message)
    {
        var wasVisible = _resultNotice.Visible;
        _resultNotice.Show(message, "重试");
        _resultNotice.Visible = true;
        if (!wasVisible && _resultCard.Width > 0)
        {
            LayoutAll();
        }
        else if (_resultCard.Width > 0)
        {
            LayoutResultCard();
        }
    }

    private void HideResultNotice()
    {
        if (!_resultNotice.Visible)
        {
            return;
        }

        _resultNotice.Visible = false;
        if (_resultCard.Width > 0)
        {
            LayoutAll();
        }
    }

    private void OnDelivered()
    {
        if (IsDisposed || !IsHandleCreated)
        {
            return;
        }

        try
        {
            BeginInvoke((Action)(() =>
            {
                if (IsDisposed)
                {
                    return;
                }

                UpdateUi();
                _statusBar.Flash("已送达手机。", StatusTone.Success);
            }));
        }
        catch (InvalidOperationException)
        {
            // 窗口正在销毁（ObjectDisposedException 也属于此类型）。
        }
    }

    private void RotateLink()
    {
        if (_busy || _loading || _server is null || !_server.HasPayload)
        {
            return;
        }

        try
        {
            var addresses = LocalAddresses.PrivateIPv4();
            var next = addresses.Count == 0
                ? -1
                : _addressIndex >= 0 && _addressIndex < addresses.Count
                    ? _addressIndex
                    : 0;

            _server.RotateToken();
            _addresses = addresses;
            _addressIndex = next;
            _syncingAddress = true;
            try
            {
                _addressCombo.SetItems(
                    addresses.Select(a => a.ToString()).ToList(),
                    next,
                    addresses.Count > 0 ? "选择局域网地址" : "未检测到局域网地址");
            }
            finally
            {
                _syncingAddress = false;
            }

            UpdateUi();
            _statusBar.Flash(
                addresses.Count > 0 ? "已重新生成二维码，旧链接立即失效。" : "没有找到可用的局域网地址，请检查网络。",
                addresses.Count > 0 ? StatusTone.Neutral : StatusTone.Warning);
        }
        catch (Exception ex)
        {
            LogError(ex);
            _statusBar.SetPersistent($"重新生成失败：{Friendly(ex)}", StatusTone.Error);
        }
    }

    private void CopyLink()
    {
        var link = _currentLink;
        if (string.IsNullOrEmpty(link) || _busy || _exporting)
        {
            return;
        }

        try
        {
            Clipboard.SetDataObject(link, true, 5, 80);
            _statusBar.Flash("链接已复制。可在手机的「从电脑导入」页面粘贴。", StatusTone.Success);
        }
        catch (Exception ex)
        {
            LogError(ex);
            _statusBar.SetPersistent($"复制失败：{Friendly(ex)}", StatusTone.Error);
        }
    }

    private void SaveLocalCopy()
    {
        if (_lastExportBytes is null || _exporting)
        {
            return;
        }

        var bytes = _lastExportBytes;
        try
        {
            using var dialog = new SaveFileDialog
            {
                Title = "保存一份导出文件",
                FileName = $"rujiu-export-{_lastExportName}.json",
                Filter = "WeFlow JSON 导出 (*.json)|*.json|所有文件 (*.*)|*.*",
                AddExtension = true,
                OverwritePrompt = true,
                CheckPathExists = true,
                RestoreDirectory = true,
            };
            if (dialog.ShowDialog(this) != DialogResult.OK)
            {
                return;
            }

            File.WriteAllBytes(dialog.FileName, bytes);
            _statusBar.SetPersistent($"已保存一份到：{dialog.FileName}", StatusTone.Success);
            _statusBar.Flash("已保存到电脑。", StatusTone.Success);
        }
        catch (Exception ex)
        {
            LogError(ex);
            _statusBar.SetPersistent($"保存失败：{Friendly(ex)}", StatusTone.Error);
        }
    }

    private void OpenInitGuide()
    {
        if (_busy || _loading)
        {
            return;
        }

        if (_nodePath is null || _cliPath is null)
        {
            _statusBar.SetPersistent("没有找到 WeFlow CLI 或 Node.js，无法打开初始化向导。请使用完整发行包，或设置 RUJIU_NODE_EXE / RUJIU_WEFLOW_CLI。", StatusTone.Warning);
            return;
        }

        const string notice =
            "会打开一个终端窗口，按 WeFlow 的提示授权读取微信数据。完成或关闭终端后，回到本窗口点「刷新」。\r\n\r\n" +
            "请只在自己的电脑上使用，并保护好导出的聊天文件。";

        if (MessageBox.Show(this, notice, "WeFlow 初始化向导", MessageBoxButtons.OKCancel, MessageBoxIcon.Information) != DialogResult.OK)
        {
            return;
        }

        try
        {
            var start = new ProcessStartInfo
            {
                FileName = "cmd.exe",
                Arguments = $"/k \"\"{_nodePath}\" \"{_cliPath}\" init\"",
                WorkingDirectory = Path.GetDirectoryName(_cliPath) ?? AppContext.BaseDirectory,
                UseShellExecute = true,
            };
            Process.Start(start);
            _statusBar.SetPersistent("已打开 WeFlow 初始化终端；完成后回到本窗口点「刷新」。", StatusTone.Neutral);
        }
        catch (Exception ex)
        {
            LogError(ex);
            var friendly = Friendly(ex);
            _statusBar.SetPersistent($"无法打开初始化向导：{friendly}", StatusTone.Error);
            MessageBox.Show(this, friendly, "WeFlow 初始化向导", MessageBoxButtons.OK, MessageBoxIcon.Warning);
        }
    }

    // ─────────────────────────────────────────────────────────────────────
    // 生命周期、快捷键与错误处理
    // ─────────────────────────────────────────────────────────────────────

    protected override async void OnShown(EventArgs e)
    {
        base.OnShown(e);
        LayoutAll();
        _tickTimer.Start();
        await LoadSessionsAsync();
        if (!IsDisposed && ActiveControl is null)
        {
            _searchBox.FocusInput();
        }
    }

    protected override bool ProcessCmdKey(ref Message msg, Keys keyData)
    {
        if (keyData == (Keys.Control | Keys.F))
        {
            _searchBox.FocusInput();
            return true;
        }

        if (keyData == Keys.F5)
        {
            if (!_busy && !_loading)
            {
                _ = LoadSessionsAsync();
            }

            return true;
        }

        if (keyData == (Keys.Control | Keys.E))
        {
            if (!_busy && !_loading)
            {
                _ = ExportSelectedAsync();
            }

            return true;
        }

        return base.ProcessCmdKey(ref msg, keyData);
    }

    protected override void OnFormClosing(FormClosingEventArgs e)
    {
        _lifetime.Cancel();
        _tickTimer.Stop();
        _tickTimer.Dispose();
        if (_server is not null)
        {
            _server.Delivered -= OnDelivered;
            try
            {
                _server.DisposeAsync().AsTask().GetAwaiter().GetResult();
            }
            catch
            {
                // 关闭时不再打扰用户。
            }
        }

        base.OnFormClosing(e);
    }

    protected override void Dispose(bool disposing)
    {
        if (disposing)
        {
            _tip.Dispose();
            _lifetime.Dispose();
        }

        base.Dispose(disposing);
    }

    private static string Friendly(Exception ex) =>
        ex is WeFlowException or InvalidOperationException or IOException
            ? ex.Message
            : "没有完成任务，请稍后重试。";

    private static void LogError(Exception ex)
    {
        try
        {
            var line =
                $"[{DateTimeOffset.Now:yyyy-MM-dd HH:mm:ss zzz}] {ex.GetType().Name}: {ex.Message}{Environment.NewLine}" +
                $"{ex.StackTrace}{Environment.NewLine}{Environment.NewLine}";
            var dir = Path.Combine(Path.GetTempPath(), "RujiuHelper");
            Directory.CreateDirectory(dir);
            File.AppendAllText(Path.Combine(dir, "errors.log"), line);
            File.WriteAllText(Path.Combine(AppContext.BaseDirectory, "last-error.log"), line);
        }
        catch
        {
            // 日志失败不应阻断导出或界面。
        }
    }

    // ─────────────────────────────────────────────────────────────────────
    // 顶部信笺头：印章 + 字标 + 副标题 + “仅本机传输”胶囊
    // ─────────────────────────────────────────────────────────────────────

    private sealed class HeaderBand : Control
    {
        public HeaderBand()
        {
            SetStyle(
                ControlStyles.UserPaint | ControlStyles.AllPaintingInWmPaint |
                ControlStyles.OptimizedDoubleBuffer | ControlStyles.ResizeRedraw,
                true);
            BackColor = Theme.Surface;
            TabStop = false;
        }

        protected override void OnPaint(PaintEventArgs e)
        {
            var g = e.Graphics;
            g.Clear(Theme.Surface);
            g.SmoothingMode = SmoothingMode.AntiAlias;

            var padX = Theme.S(30);
            var logoD = Theme.S(40);
            var logoY = (Height - logoD) / 2f;
            var logoRect = new RectangleF(padX, logoY, logoD, logoD);
            using (var path = Theme.RoundedRect(logoRect, Theme.Sf(12f)))
            using (var brush = new LinearGradientBrush(logoRect, Theme.AccentHover, Theme.Accent, 90f))
            {
                g.FillPath(brush, path);
            }

            TextRenderer.DrawText(
                g,
                "旧",
                Theme.Font(22f, FontStyle.Bold),
                Rectangle.Round(logoRect),
                Theme.OnAccent,
                TextFormatFlags.HorizontalCenter | TextFormatFlags.VerticalCenter | TextFormatFlags.NoPrefix | TextFormatFlags.SingleLine);

            var titleX = padX + logoD + Theme.S(13);
            var titleRect = new Rectangle(titleX, (int)Math.Round(logoY - Theme.S(8)), Theme.S(100), Theme.S(40));
            var titleW = TextRenderer.MeasureText("如旧", Theme.Title, new Size(int.MaxValue, int.MaxValue), TextFormatFlags.NoPrefix | TextFormatFlags.SingleLine).Width;
            TextRenderer.DrawText(
                g,
                "如旧",
                Theme.Title,
                titleRect,
                Theme.Label,
                TextFormatFlags.Left | TextFormatFlags.VerticalCenter | TextFormatFlags.NoPrefix | TextFormatFlags.SingleLine);

            TextRenderer.DrawText(
                g,
                "导出助手",
                Theme.Section,
                new Rectangle(titleX + titleW + Theme.S(9), titleRect.Y + Theme.S(9), Theme.S(90), Theme.S(26)),
                Theme.LabelSecondary,
                TextFormatFlags.Left | TextFormatFlags.VerticalCenter | TextFormatFlags.NoPrefix | TextFormatFlags.SingleLine);

            const string subtitle = "把电脑里的微信聊天，安全地交到手机上的如旧。";
            var subtitleRect = new Rectangle(titleX, (int)Math.Round(logoY + Theme.S(37)), Theme.S(460), Theme.S(22));
            TextRenderer.DrawText(
                g,
                subtitle,
                Theme.Secondary,
                subtitleRect,
                Theme.LabelSecondary,
                TextFormatFlags.Left | TextFormatFlags.VerticalCenter | TextFormatFlags.NoPrefix | TextFormatFlags.SingleLine | TextFormatFlags.EndEllipsis);

            const string pillText = "仅本机传输 · 不经过云端";
            var pillFont = Theme.Font(12.5f, FontStyle.Bold);
            var pillTextW = TextRenderer.MeasureText(pillText, pillFont, new Size(int.MaxValue, int.MaxValue), TextFormatFlags.NoPrefix | TextFormatFlags.SingleLine).Width;
            var subtitleW = TextRenderer.MeasureText(subtitle, Theme.Secondary, new Size(int.MaxValue, int.MaxValue), TextFormatFlags.NoPrefix | TextFormatFlags.SingleLine).Width;
            var pillW = pillTextW + Theme.S(34);
            var pillH = Theme.S(30);
            var pillX = Width - padX - pillW;
            if (titleX + Math.Max(subtitleW, titleW + Theme.S(90)) + Theme.S(20) <= pillX)
            {
                var pillRect = new RectangleF(pillX, (Height - pillH) / 2f - Theme.S(1), pillW, pillH);
                using (var path = Theme.RoundedRect(pillRect, pillH / 2f))
                {
                    using (var fill = new SolidBrush(Theme.Card))
                    {
                        g.FillPath(fill, path);
                    }

                    using var pen = new Pen(Theme.CardBorder, Theme.Sf(1f));
                    g.DrawPath(pen, path);
                }

                var dot = Theme.Sf(6f);
                using (var dotBrush = new SolidBrush(Theme.Success))
                {
                    g.FillEllipse(dotBrush, pillRect.X + Theme.Sf(13f), pillRect.Y + (pillH - dot) / 2f, dot, dot);
                }

                TextRenderer.DrawText(
                    g,
                    pillText,
                    pillFont,
                    new Rectangle((int)pillRect.X + Theme.S(25), (int)pillRect.Y, pillTextW + Theme.S(6), pillH),
                    Theme.LabelSecondary,
                    TextFormatFlags.Left | TextFormatFlags.VerticalCenter | TextFormatFlags.NoPrefix | TextFormatFlags.SingleLine);
            }

            using var hairline = new Pen(Theme.Hairline, 1f);
            g.DrawLine(hairline, padX, Height - 1, Width - padX, Height - 1);
        }
    }
}
