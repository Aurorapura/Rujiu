using System.Net;
using System.Net.Sockets;
using System.Security.Cryptography;
using System.Text;

namespace RujiuHelper;

/// <summary>
/// One-time, tokenised local HTTP transfer. Bound to all interfaces because the Android phone reaches it over the
/// local network. Only the random token path is served; the payload is sent once and the token then becomes invalid.
/// </summary>
internal sealed class TransferServer : IAsyncDisposable
{
    private const int TokenBytes = 24;
    private const int LinkMinutes = 15;

    private readonly TcpListener _listener;
    private readonly CancellationTokenSource _cts = new();
    private readonly Task _acceptLoop;
    private readonly object _gate = new();
    private byte[] _payload = [];
    private string _displayName = "";
    private int _messageCount;
    private string? _token;
    private DateTimeOffset _expiresAt = DateTimeOffset.MinValue;
    private bool _delivered;

    public TransferServer()
    {
        _listener = new TcpListener(IPAddress.Any, 0);
        _listener.Start();
        Port = ((IPEndPoint)_listener.LocalEndpoint).Port;
        _acceptLoop = Task.Run(AcceptLoopAsync);
    }

    public event Action? Delivered;

    public int Port { get; }

    public bool HasPayload
    {
        get
        {
            lock (_gate)
            {
                return _payload.Length > 0 && _token is not null;
            }
        }
    }

    public bool IsDelivered
    {
        get
        {
            lock (_gate)
            {
                return _delivered;
            }
        }
    }

    public TimeSpan Remaining
    {
        get
        {
            lock (_gate)
            {
                var remaining = _expiresAt - DateTimeOffset.UtcNow;
                return remaining > TimeSpan.Zero ? remaining : TimeSpan.Zero;
            }
        }
    }

    public void SetPayload(byte[] payload, string displayName, int messageCount)
    {
        lock (_gate)
        {
            _payload = payload.ToArray();
            _displayName = displayName;
            _messageCount = messageCount;
            _delivered = false;
            _token = CreateToken();
            _expiresAt = DateTimeOffset.UtcNow.AddMinutes(LinkMinutes);
        }
    }

    public string RotateToken()
    {
        lock (_gate)
        {
            _token = CreateToken();
            _expiresAt = DateTimeOffset.UtcNow.AddMinutes(LinkMinutes);
            _delivered = false;
            return _token;
        }
    }

    public string LinkFor(string host)
    {
        lock (_gate)
        {
            if (_token is null)
            {
                throw new InvalidOperationException("No payload has been prepared.");
            }

            return $"http://{host}:{Port}/import/{_token}";
        }
    }

    public string DownloadUrlFor(string host) => LinkFor(host) + "?dl=1";

    public async ValueTask DisposeAsync()
    {
        _cts.Cancel();
        try
        {
            _listener.Stop();
        }
        catch
        {
            // Listener may already be stopped.
        }

        try
        {
            await _acceptLoop.ConfigureAwait(false);
        }
        catch
        {
            // Shutdown races are expected.
        }

        _cts.Dispose();
    }

    private async Task AcceptLoopAsync()
    {
        while (!_cts.IsCancellationRequested)
        {
            TcpClient client;
            try
            {
                client = await _listener.AcceptTcpClientAsync(_cts.Token).ConfigureAwait(false);
            }
            catch (OperationCanceledException)
            {
                break;
            }
            catch (ObjectDisposedException)
            {
                break;
            }
            catch (SocketException)
            {
                break;
            }

            _ = HandleClientAsync(client);
        }
    }

    private async Task HandleClientAsync(TcpClient client)
    {
        using (client)
        {
            try
            {
                client.NoDelay = true;
                using var timeout = CancellationTokenSource.CreateLinkedTokenSource(_cts.Token);
                timeout.CancelAfter(TimeSpan.FromSeconds(20));
                var token = timeout.Token;
                var stream = client.GetStream();
                using var reader = new StreamReader(stream, new UTF8Encoding(false), false, 4096, leaveOpen: true);

                var requestLine = await reader.ReadLineAsync(token).ConfigureAwait(false);
                if (string.IsNullOrWhiteSpace(requestLine))
                {
                    return;
                }

                var parts = requestLine.Split(' ', 3, StringSplitOptions.RemoveEmptyEntries);
                if (parts.Length < 2)
                {
                    await WritePlainAsync(stream, 400, "Bad request", token, headOnly: false).ConfigureAwait(false);
                    return;
                }

                var method = parts[0];
                var target = parts[1];
                var accept = "";
                while (true)
                {
                    var line = await reader.ReadLineAsync(token).ConfigureAwait(false);
                    if (string.IsNullOrEmpty(line))
                    {
                        break;
                    }

                    if (line.StartsWith("Accept:", StringComparison.OrdinalIgnoreCase))
                    {
                        accept = line["Accept:".Length..].Trim();
                    }
                }

                if (method is not ("GET" or "HEAD"))
                {
                    await WritePlainAsync(stream, 405, "Method not allowed", token, headOnly: false).ConfigureAwait(false);
                    return;
                }

                if (target == "/favicon.ico" || target == "/favicon.svg")
                {
                    await WriteResponseAsync(stream, 204, "No Content", "text/plain; charset=utf-8", [], token, method == "HEAD")
                        .ConfigureAwait(false);
                    return;
                }

                var separator = target.IndexOf('?');
                var path = separator < 0 ? target : target[..separator];
                var query = separator < 0 ? "" : target[(separator + 1)..];
                if (!path.StartsWith("/import/", StringComparison.Ordinal))
                {
                    await WriteHtmlAsync(stream, 404, "Nothing here", "此地址只是如旧电脑助手的临时传输入口。", token, method == "HEAD")
                        .ConfigureAwait(false);
                    return;
                }

                var gotToken = path["/import/".Length..];
                var download = query.Split('&', StringSplitOptions.RemoveEmptyEntries).Contains("dl=1", StringComparer.Ordinal);
                var acceptJson = accept.Contains("application/json", StringComparison.OrdinalIgnoreCase);
                if (acceptJson && !download && !accept.Contains("text/html", StringComparison.OrdinalIgnoreCase))
                {
                    // An API client pasted only the scanner URL. Be forgiving, but never auto-download from a browser visit.
                    download = true;
                }

                byte[]? payload = null;
                string? displayName = null;
                var messageCount = 0;
                var failure = "";
                lock (_gate)
                {
                    if (_token is null || !FixedTimeEquals(gotToken, _token))
                    {
                        failure = "链接无效。可能是扫描到了旧二维码，请在电脑助手重新生成。";
                    }
                    else if (_delivered)
                    {
                        failure = "这个链接已经使用过一次。请在电脑助手点「重新生成二维码」。";
                    }
                    else if (DateTimeOffset.UtcNow > _expiresAt)
                    {
                        failure = "这个链接已经过期。请在电脑助手点「重新生成二维码」。";
                    }
                    else if (download)
                    {
                        // Consume before writing; a lost connection should require a fresh token, not allow replay.
                        _delivered = true;
                        payload = _payload;
                        displayName = _displayName;
                        messageCount = _messageCount;
                    }
                }

                if (!download)
                {
                    if (!string.IsNullOrEmpty(failure))
                    {
                        await WriteHtmlAsync(stream, 410, "This link is no longer available", failure, token, method == "HEAD")
                            .ConfigureAwait(false);
                        return;
                    }

                    await WritePageAsync(stream, path, method == "HEAD", token).ConfigureAwait(false);
                    return;
                }

                if (payload is null)
                {
                    await WriteHtmlAsync(stream, 410, "This link is no longer available", failure, token, method == "HEAD")
                        .ConfigureAwait(false);
                    return;
                }

                using var payloadOwner = new MemoryStream(payload, writable: false);
                await WriteResponseAsync(
                        stream,
                        200,
                        "OK",
                        "application/json; charset=utf-8",
                        payload,
                        token,
                        method == "HEAD",
                        "Content-Disposition: attachment; filename=\"rujiu-export.json\"\r\n")
                    .ConfigureAwait(false);

                // Do not leak the display name to an observer: only count the delivery on this machine.
                _ = displayName;
                _ = messageCount;
                Delivered?.Invoke();
            }
            catch (OperationCanceledException)
            {
                // Client disappeared or the helper is closing.
            }
            catch (IOException)
            {
                // Client disconnected mid-transfer; token stays consumed so the UI can ask for a fresh QR.
            }
            catch
            {
                // Never let a malformed request take down the WinForms message loop.
            }
        }
    }

    private async Task WritePageAsync(NetworkStream stream, string importPath, bool headOnly, CancellationToken token)
    {
        string? displayName;
        int messageCount;
        lock (_gate)
        {
            displayName = _displayName;
            messageCount = _messageCount;
        }

        var safeName = WebUtility.HtmlEncode(displayName);
        var safeCount = messageCount.ToString(System.Globalization.CultureInfo.InvariantCulture);
        var downloadPath = WebUtility.HtmlEncode(importPath + "?dl=1");
        var html = $$"""
            <!doctype html>
            <html lang="zh-CN">
            <head>
            <meta charset="utf-8">
            <meta name="viewport" content="width=device-width,initial-scale=1">
            <title>如旧 · 电脑导入</title>
            <style>
            :root { color-scheme: dark; }
            body { margin:0; min-height:100vh; background:#141211; color:#f5f0e8;
              font-family:-apple-system,BlinkMacSystemFont,"Segoe UI","Microsoft YaHei",sans-serif; display:grid; place-items:center; }
            main { max-width: 32rem; padding:2.5rem 1.5rem; }
            .eyebrow { color:#f1a27d; letter-spacing:.08em; font-size:.8rem; }
            h1 { font-size:2rem; margin:.6rem 0 1rem; }
            p { color:#b9b1a6; line-height:1.75; }
            .card { border:1px solid #3a352f; border-radius:20px; padding:1.25rem 1.4rem; margin:1.5rem 0; background:#211d19; }
            .btn { display:inline-block; background:#f1a27d; color:#20140e; text-decoration:none; font-weight:650;
              padding:.85rem 1.3rem; border-radius:999px; }
            .hint { font-size:.9rem; }
            </style>
            </head>
            <body><main>
            <div class="eyebrow">RUJIU · LOCAL TRANSFER</div>
            <h1>如旧 · 电脑导入</h1>
            <p>请回到手机上的「如旧」App，在「从电脑导入」里点“扫描二维码”。聊天记录会只在这台电脑和你的手机之间传输。</p>
            <div class="card"><strong>{{safeName}}</strong><br><span class="hint">已准备 {{safeCount}} 条聊天消息 · 一次性链接，15 分钟内有效</span></div>
            <p><a class="btn" href="{{downloadPath}}">下载聊天记录</a></p>
            <p class="hint">如果正在用手机浏览器看这页：下载 JSON 后，可在「如旧」的导入页用文件选择器打开。这个按钮只能用一次。</p>
            </main></body></html>
            """;
        await WriteResponseAsync(stream, 200, "OK", "text/html; charset=utf-8", Encoding.UTF8.GetBytes(html), token, headOnly)
            .ConfigureAwait(false);
    }

    private static async Task WriteHtmlAsync(
        NetworkStream stream,
        int status,
        string heading,
        string message,
        CancellationToken token,
        bool headOnly)
    {
        var html = $$"""
            <!doctype html><html lang="zh-CN"><meta charset="utf-8">
            <meta name="viewport" content="width=device-width,initial-scale=1">
            <title>如旧 · 电脑导入</title>
            <body style="font-family:system-ui,sans-serif;max-width:32rem;margin:3rem auto;padding:0 1rem;line-height:1.7">
            <h1>{{WebUtility.HtmlEncode(heading)}}</h1><p>{{WebUtility.HtmlEncode(message)}}</p></body></html>
            """;
        await WriteResponseAsync(stream, status, Reason(status), "text/html; charset=utf-8", Encoding.UTF8.GetBytes(html), token, headOnly)
            .ConfigureAwait(false);
    }

    private static async Task WritePlainAsync(NetworkStream stream, int status, string text, CancellationToken token, bool headOnly)
    {
        await WriteResponseAsync(stream, status, Reason(status), "text/plain; charset=utf-8", Encoding.UTF8.GetBytes(text), token, headOnly)
            .ConfigureAwait(false);
    }

    private static async Task WriteResponseAsync(
        NetworkStream stream,
        int status,
        string reason,
        string contentType,
        byte[] body,
        CancellationToken cancellationToken,
        bool headOnly,
        string extraHeaders = "")
    {
        var head = new StringBuilder();
        head.Append("HTTP/1.1 ").Append(status).Append(' ').Append(reason).Append("\r\n");
        head.Append("Content-Type: ").Append(contentType).Append("\r\n");
        head.Append("Content-Length: ").Append(body.Length).Append("\r\n");
        head.Append("Cache-Control: no-store\r\n");
        head.Append("X-Content-Type-Options: nosniff\r\n");
        head.Append("Referrer-Policy: no-referrer\r\n");
        head.Append("Connection: close\r\n");
        head.Append(extraHeaders);
        head.Append("\r\n");
        await stream.WriteAsync(Encoding.ASCII.GetBytes(head.ToString()), cancellationToken).ConfigureAwait(false);
        if (!headOnly && body.Length > 0)
        {
            await stream.WriteAsync(body, cancellationToken).ConfigureAwait(false);
        }

        await stream.FlushAsync(cancellationToken).ConfigureAwait(false);
    }

    private static string CreateToken()
    {
        return Convert.ToBase64String(RandomNumberGenerator.GetBytes(TokenBytes))
            .TrimEnd('=')
            .Replace('+', '-')
            .Replace('/', '_');
    }

    private static bool FixedTimeEquals(string got, string expected)
    {
        var a = Encoding.UTF8.GetBytes(got);
        var b = Encoding.UTF8.GetBytes(expected);
        return a.Length == b.Length && CryptographicOperations.FixedTimeEquals(a, b);
    }

    private static string Reason(int status) => status switch
    {
        200 => "OK",
        204 => "No Content",
        400 => "Bad Request",
        404 => "Not Found",
        405 => "Method Not Allowed",
        410 => "Gone",
        _ => "Error",
    };
}
