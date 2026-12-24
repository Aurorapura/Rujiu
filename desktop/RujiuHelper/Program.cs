using System.Text;

namespace RujiuHelper;

internal static class Program
{
    [STAThread]
    private static int Main(string[] args)
    {
        if (args.Length > 0 && args[0] == "--self-test")
        {
            return RunSelfTestAsync(args).GetAwaiter().GetResult();
        }

        ApplicationConfiguration.Initialize();
        Application.Run(new MainForm());
        return 0;
    }

    /// <summary>
    /// Headless checks used while developing the Windows helper. It never needs a browser or an Android device.
    /// </summary>
    private static async Task<int> RunSelfTestAsync(string[] args)
    {
        var logPath = args.Length > 1 ? args[1] : Path.Combine(Path.GetTempPath(), "rujiu-helper-selftest.log");
        var lines = new StringBuilder();
        try
        {
            var node = WeFlowClient.FindNode();
            var cli = WeFlowClient.FindCli();
            lines.AppendLine($"node={node}");
            lines.AppendLine($"cli={cli}");
            if (node is null || cli is null)
            {
                throw new InvalidOperationException("WeFlow CLI or node.exe was not found.");
            }

            var sessions = await WeFlowClient.ListSessionsAsync(node, cli, "", 500, CancellationToken.None);
            lines.AppendLine($"sessions={sessions.Count}");
            if (sessions.Count == 0)
            {
                throw new InvalidOperationException("No sessions were returned.");
            }

            byte[] sample = Encoding.UTF8.GetBytes("{\"schema\":\"personachat.import.v1\",\"messages\":[]}");
            await using var server = new TransferServer();
            server.SetPayload(sample, "自检对话", 1);
            var host = LocalAddresses.PrivateIPv4().FirstOrDefault()?.Ip ?? "127.0.0.1";
            var link = server.LinkFor(host);
            using var http = new HttpClient { Timeout = TimeSpan.FromSeconds(10) };
            var page = await http.GetStringAsync(link);
            lines.AppendLine($"page={page.Length}");
            if (!page.Contains("如旧", StringComparison.Ordinal))
            {
                throw new InvalidOperationException("The landing page was not returned.");
            }

            var download = await http.GetByteArrayAsync(server.DownloadUrlFor(host));
            lines.AppendLine($"download={download.Length}");
            if (!download.AsSpan().SequenceEqual(sample))
            {
                throw new InvalidOperationException("The downloaded payload did not match.");
            }

            using var second = await http.GetAsync(server.DownloadUrlFor(host));
            lines.AppendLine($"second_status={(int)second.StatusCode}");
            if ((int)second.StatusCode != 410)
            {
                throw new InvalidOperationException("The token was not one-time.");
            }

            lines.AppendLine("OK");
            File.WriteAllText(logPath, lines.ToString(), Encoding.UTF8);
            return 0;
        }
        catch (Exception ex)
        {
            lines.AppendLine("FAILED: " + ex);
            File.WriteAllText(logPath, lines.ToString(), Encoding.UTF8);
            return 1;
        }
    }
}
