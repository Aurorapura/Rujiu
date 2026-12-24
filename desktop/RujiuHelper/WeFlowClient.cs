using System.Diagnostics;
using System.Globalization;
using System.Text;
using System.Text.Json;

namespace RujiuHelper;

internal sealed class WeFlowException(string message) : Exception(message);

internal sealed record SessionRow(
    string Username,
    string DisplayName,
    int Type,
    long SortTimestamp,
    string Summary)
{
    public string Display => string.IsNullOrWhiteSpace(DisplayName) ? Username : DisplayName;

    public string KindLabel => Type == 1 ? "群聊" : "私聊";

    public string LastText
    {
        get
        {
            if (SortTimestamp <= 0)
            {
                return "—";
            }

            var millis = SortTimestamp < 10_000_000_000 ? SortTimestamp * 1000 : SortTimestamp;
            return DateTimeOffset.FromUnixTimeMilliseconds(millis).LocalDateTime.ToString(
                "yyyy-MM-dd HH:mm",
                CultureInfo.InvariantCulture);
        }
    }
}

internal sealed record ExportedFile(SessionRow Session, string FilePath, int MessageCount);

internal sealed record CliResult(int ExitCode, string StdOut, string StdErr);

/// <summary>
/// Thin wrapper over the WeFlow CLI already running on this PC. The helper never reads WeChat databases itself.
/// </summary>
internal static class WeFlowClient
{
    public static string? FindNode()
    {
        var env = Environment.GetEnvironmentVariable("RUJIU_NODE_EXE");
        if (!string.IsNullOrWhiteSpace(env) && File.Exists(env))
        {
            return env;
        }

        var baseDir = AppContext.BaseDirectory;
        foreach (var candidate in new[]
                 {
                     Path.Combine(baseDir, "node", "node.exe"),
                     Path.Combine(baseDir, "node.exe"),
                 })
        {
            if (File.Exists(candidate))
            {
                return candidate;
            }
        }

        var path = Environment.GetEnvironmentVariable("PATH") ?? "";
        foreach (var part in path.Split(Path.PathSeparator))
        {
            if (string.IsNullOrWhiteSpace(part))
            {
                continue;
            }

            var candidate = Path.Combine(part.Trim().Trim('"'), "node.exe");
            if (File.Exists(candidate))
            {
                return candidate;
            }
        }

        return null;
    }

    public static string? FindCli()
    {
        var env = Environment.GetEnvironmentVariable("RUJIU_WEFLOW_CLI");
        if (!string.IsNullOrWhiteSpace(env) && File.Exists(env))
        {
            return env;
        }

        var baseDir = AppContext.BaseDirectory;
        foreach (var candidate in new[]
                 {
                     Path.Combine(baseDir, "weflow-cli", "cli.cjs"),
                     Path.Combine(baseDir, "weflow-cli", "package", "cli.cjs"),
                     Path.Combine(baseDir, "resources", "weflow-cli", "cli.cjs"),
                     Path.Combine(baseDir, "resources", "weflow-cli", "package", "cli.cjs"),
                 })
        {
            if (File.Exists(candidate))
            {
                return candidate;
            }
        }

        // Development checkout: walk up a few directories and look for the inspection copy.
        var dir = new DirectoryInfo(baseDir);
        for (var depth = 0; dir is not null && depth < 8; depth++, dir = dir.Parent)
        {
            var candidate = Path.Combine(dir.FullName, "build", "weflow-inspect", "package", "cli.cjs");
            if (File.Exists(candidate))
            {
                return candidate;
            }
        }

        return null;
    }

    public static async Task<CliResult> RunAsync(
        string node,
        string cli,
        IReadOnlyList<string> args,
        CancellationToken cancellationToken,
        int timeoutSeconds = 120)
    {
        var psi = new ProcessStartInfo
        {
            FileName = node,
            UseShellExecute = false,
            CreateNoWindow = true,
            RedirectStandardOutput = true,
            RedirectStandardError = true,
            StandardOutputEncoding = Encoding.UTF8,
            StandardErrorEncoding = Encoding.UTF8,
            WorkingDirectory = Path.GetDirectoryName(cli) ?? AppContext.BaseDirectory,
        };
        psi.ArgumentList.Add(cli);
        foreach (var arg in args)
        {
            psi.ArgumentList.Add(arg);
        }

        psi.Environment["PYTHONIOENCODING"] = "utf-8";
        using var process = new Process { StartInfo = psi };
        if (!process.Start())
        {
            throw new WeFlowException("无法启动 WeFlow CLI。");
        }

        var stdoutTask = process.StandardOutput.ReadToEndAsync(CancellationToken.None);
        var stderrTask = process.StandardError.ReadToEndAsync(CancellationToken.None);
        using var timeout = CancellationTokenSource.CreateLinkedTokenSource(cancellationToken);
        timeout.CancelAfter(TimeSpan.FromSeconds(timeoutSeconds));
        try
        {
            await process.WaitForExitAsync(timeout.Token).ConfigureAwait(false);
        }
        catch (OperationCanceledException)
        {
            try
            {
                process.Kill(entireProcessTree: true);
            }
            catch
            {
                // Best effort; the original timeout/cancellation is the useful error.
            }

            if (cancellationToken.IsCancellationRequested)
            {
                throw;
            }

            throw new WeFlowException("WeFlow CLI 响应超时，请稍后重试。");
        }

        var stdout = await stdoutTask.ConfigureAwait(false);
        var stderr = await stderrTask.ConfigureAwait(false);
        return new CliResult(process.ExitCode, stdout, stderr);
    }

    public static async Task<List<SessionRow>> ListSessionsAsync(
        string node,
        string cli,
        string keyword,
        int limit,
        CancellationToken cancellationToken)
    {
        var args = new List<string> { "sessions", "--json", "-n", limit.ToString(CultureInfo.InvariantCulture) };
        if (!string.IsNullOrWhiteSpace(keyword))
        {
            args.Add("-k");
            args.Add(keyword.Trim());
        }

        var result = await RunAsync(node, cli, args, cancellationToken, 45).ConfigureAwait(false);
        if (result.ExitCode != 0)
        {
            throw new WeFlowException(PreviewError(result, "读取 WeFlow 会话失败"));
        }

        try
        {
            using var doc = JsonDocument.Parse(result.StdOut);
            var root = doc.RootElement;
            if (root.TryGetProperty("success", out var success) && success.ValueKind == JsonValueKind.False)
            {
                throw new WeFlowException(PreviewError(result, "WeFlow 尚未就绪或没有找到微信数据"));
            }

            if (!root.TryGetProperty("sessions", out var sessions) || sessions.ValueKind != JsonValueKind.Array)
            {
                throw new WeFlowException("WeFlow 返回的会话列表格式无法识别。");
            }

            var rows = new List<SessionRow>();
            foreach (var item in sessions.EnumerateArray())
            {
                var username = GetString(item, "username");
                if (string.IsNullOrWhiteSpace(username))
                {
                    continue;
                }

                rows.Add(
                    new SessionRow(
                        username,
                        GetString(item, "displayName"),
                        GetInt(item, "type"),
                        GetLong(item, "sortTimestamp") is var ts && ts > 0 ? ts : GetLong(item, "lastTimestamp"),
                        GetString(item, "summary")));
            }

            rows.Sort((a, b) => b.SortTimestamp.CompareTo(a.SortTimestamp));
            return rows;
        }
        catch (JsonException)
        {
            throw new WeFlowException("WeFlow 返回的会话列表不是有效 JSON。");
        }
    }

    public static async Task<ExportedFile> ExportAsync(
        string node,
        string cli,
        SessionRow session,
        CancellationToken cancellationToken)
    {
        var stamp = DateTime.Now.ToString("yyyyMMdd-HHmmss", CultureInfo.InvariantCulture);
        var outDir = Path.Combine(ResolveExportRoot(), $"{stamp}-{Guid.NewGuid():N}");
        Directory.CreateDirectory(outDir);

        var args = new List<string>
        {
            "export",
            session.Username,
            "json",
            "-o",
            outDir,
            "--contract",
            "weflow-v1",
            "--non-interactive",
            "--limit",
            "0",
        };

        var result = await RunAsync(node, cli, args, cancellationToken, 300).ConfigureAwait(false);
        if (result.ExitCode != 0)
        {
            throw new WeFlowException(PreviewError(result, "WeFlow 导出失败"));
        }

        string? bestPath = null;
        var bestCount = 0;
        foreach (var file in Directory.GetFiles(outDir, "*.json", SearchOption.TopDirectoryOnly))
        {
            try
            {
                using var doc = JsonDocument.Parse(File.ReadAllBytes(file));
                if (doc.RootElement.ValueKind != JsonValueKind.Object ||
                    !doc.RootElement.TryGetProperty("messages", out var messages) ||
                    messages.ValueKind != JsonValueKind.Array)
                {
                    continue;
                }

                var count = messages.GetArrayLength();
                if (count > bestCount)
                {
                    bestCount = count;
                    bestPath = file;
                }
            }
            catch (JsonException)
            {
                // WeFlow may leave metadata files in the export directory; the largest valid conversation wins.
            }
        }

        if (bestPath is null || bestCount == 0)
        {
            throw new WeFlowException("WeFlow 没有导出可用的聊天消息，请确认这个会话仍然存在。");
        }

        return new ExportedFile(session, bestPath, bestCount);
    }

    private static string ResolveExportRoot()
    {
        var candidates = new List<string>
        {
            Path.Combine(Path.GetTempPath(), "RujiuHelper", "exports"),
        };
        var localAppData = Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData);
        if (!string.IsNullOrWhiteSpace(localAppData))
        {
            candidates.Add(Path.Combine(localAppData, "RujiuHelper", "exports"));
        }

        candidates.Add(Path.Combine(AppContext.BaseDirectory, "exports"));

        foreach (var candidate in candidates)
        {
            try
            {
                Directory.CreateDirectory(candidate);
                var probe = Path.Combine(candidate, $".write-probe-{Guid.NewGuid():N}");
                File.Create(probe).Dispose();
                File.Delete(probe);
                return candidate;
            }
            catch (Exception ex) when (ex is UnauthorizedAccessException or IOException or NotSupportedException or ArgumentException)
            {
                // Some locked-down Windows profiles deny TEMP/AppData writes; use the helper folder as a fallback.
            }
        }

        throw new IOException("无法创建本机导出缓存目录。请检查助手所在目录的写入权限后重试。");
    }

    private static string PreviewError(CliResult result, string prefix)
    {
        var text = string.IsNullOrWhiteSpace(result.StdErr) ? result.StdOut : result.StdErr;
        text = text.Trim();
        if (text.Length > 280)
        {
            text = text[..280] + "…";
        }

        return string.IsNullOrWhiteSpace(text) ? $"{prefix}（退出码 {result.ExitCode}）" : $"{prefix}：{text}";
    }

    private static string GetString(JsonElement element, string name)
    {
        return element.TryGetProperty(name, out var value) && value.ValueKind == JsonValueKind.String
            ? value.GetString() ?? ""
            : "";
    }

    private static int GetInt(JsonElement element, string name)
    {
        if (!element.TryGetProperty(name, out var value))
        {
            return 0;
        }

        if (value.ValueKind == JsonValueKind.Number && value.TryGetInt32(out var number))
        {
            return number;
        }

        return value.ValueKind == JsonValueKind.String && int.TryParse(value.GetString(), out number) ? number : 0;
    }

    private static long GetLong(JsonElement element, string name)
    {
        if (!element.TryGetProperty(name, out var value))
        {
            return 0;
        }

        if (value.ValueKind == JsonValueKind.Number && value.TryGetInt64(out var number))
        {
            return number;
        }

        return value.ValueKind == JsonValueKind.String && long.TryParse(value.GetString(), out number) ? number : 0;
    }
}
