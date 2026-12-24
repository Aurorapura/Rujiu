using System.Net;
using System.Net.NetworkInformation;
using System.Net.Sockets;

namespace RujiuHelper;

internal sealed record LocalAddress(string Ip, string Name)
{
    public override string ToString() => $"{Ip}  ·  {Name}";
}

internal static class LocalAddresses
{
    public static List<LocalAddress> PrivateIPv4()
    {
        var found = new List<(int Score, LocalAddress Address)>();
        foreach (var nic in NetworkInterface.GetAllNetworkInterfaces())
        {
            if (nic.OperationalStatus != OperationalStatus.Up ||
                nic.NetworkInterfaceType is NetworkInterfaceType.Loopback or NetworkInterfaceType.Tunnel)
            {
                continue;
            }

            var id = $"{nic.Name} {nic.Description}".ToLowerInvariant();
            var virtualNic =
                id.Contains("vethernet") || id.Contains("virtual") || id.Contains("vmware") ||
                id.Contains("hyper-v") || id.Contains("wsl") || id.Contains("tailscale") ||
                id.Contains("zerotier") || id.Contains("loopback");
            var preferredName = id.Contains("wi-fi") || id.Contains("wifi") || id.Contains("wlan") ||
                                id.Contains("wireless") || id.Contains("以太网") || id.Contains("ethernet");

            foreach (var unicast in nic.GetIPProperties().UnicastAddresses)
            {
                if (unicast.Address.AddressFamily != AddressFamily.InterNetwork)
                {
                    continue;
                }

                var bytes = unicast.Address.GetAddressBytes();
                if (!IsPrivate(bytes))
                {
                    continue;
                }

                var score = (preferredName ? 20 : 0) - (virtualNic ? 30 : 0);
                found.Add((score, new LocalAddress(unicast.Address.ToString(), nic.Name)));
            }
        }

        return found
            .OrderByDescending(x => x.Score)
            .Select(x => x.Address)
            .DistinctBy(x => x.Ip)
            .ToList();
    }

    private static bool IsPrivate(byte[] bytes)
    {
        // RFC 1918 only; 169.254.* and public addresses are deliberately rejected.
        return bytes.Length == 4 &&
               (bytes[0] == 10 ||
                (bytes[0] == 172 && bytes[1] >= 16 && bytes[1] <= 31) ||
                (bytes[0] == 192 && bytes[1] == 168));
    }
}
