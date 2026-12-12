using System;
using System.Buffers.Binary;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Net;
using System.Net.NetworkInformation;
using System.Net.Sockets;
using System.Security.Cryptography;
using System.Text.Json;
using System.Threading;
using System.Threading.Tasks;

namespace PPTier.Core;

/**
 * The second way in: any network the phone and laptop share (the same Wi-Fi, either one's hotspot, a USB cable).
 * Windows Firewall blocks apps that listen, so this one never does: it announces the laptop, the phone asks to be
 * called, and the laptop dials the phone. See docs/specs/wifi-link.md.
 */
public sealed class LanServer
{
    private const int PhonePort = 41235;
    private const int HandshakeLimit = 8 * 1024, MessageLimit = 4 * 1024 * 1024;
    private const int MaxDials = 4, MaxLinks = 8;
    private static readonly TimeSpan Round = TimeSpan.FromSeconds(2);
    private static readonly IPAddress Everyone = IPAddress.Broadcast;

    private readonly Settings settings;
    private readonly PhoneHub hub;
    private readonly Dictionary<IPAddress, Announcer> announcers = new(); // only touched by the announce loop
    private readonly SemaphoreSlim wake = new(0);
    private readonly object gate = new();
    private readonly Queue<string> handled = new();
    private CancellationTokenSource links = new(); // cancelled when the way is switched off
    private int dials, linkCount;
    private volatile bool stopped;

    public string Status { get; private set; } = "Looking for a network…";
    public bool Ready { get; private set; }
    /** Status changed. Raised on a background thread. */
    public event Action? Changed;

    public LanServer(Settings settings, PhoneHub hub)
    {
        this.settings = settings;
        this.hub = hub;
    }

    /** One network this laptop is on. */
    private sealed record Net(IPAddress Address, int Prefix, string Label, bool Real)
    {
        private uint Mask => uint.MaxValue << (32 - Prefix);
        private static uint Number(IPAddress a) => BinaryPrimitives.ReadUInt32BigEndian(a.GetAddressBytes());
        public bool Contains(IPAddress other) => other.AddressFamily == AddressFamily.InterNetwork && (Number(other) & Mask) == (Number(Address) & Mask);
        public IPAddress Broadcast
        {
            get
            {
                var b = new byte[4];
                BinaryPrimitives.WriteUInt32BigEndian(b, Number(Address) | ~Mask);
                return new IPAddress(b);
            }
        }
    }

    private sealed class Announcer
    {
        public required Net Net { get; init; }
        public required Socket Socket { get; init; }
        public volatile bool Broken;
    }

    // ---------------------------------------------------------------- on and off

    /** Announces the laptop every 2 seconds, on every network it's on right now. Keeps going through sleep and network changes. */
    public async Task RunAsync()
    {
        while (!stopped)
        {
            try
            {
                if (settings.Lan) await AnnounceAsync();
                else
                {
                    CloseAnnouncers(_ => true);
                    SetStatus("Off. Phones can only connect over Bluetooth.", false);
                }
            }
            catch (Exception e) { Log.Write("lan: round failed: " + e.Message); SetStatus("Network problem: " + e.Message, false); }
            await wake.WaitAsync(Round);
        }
        CloseAnnouncers(_ => true);
    }

    /** The switch in the window. Off also hangs up on phones connected this way. */
    public void SetEnabled(bool on)
    {
        if (settings.Lan == on) return;
        settings.Lan = on;
        settings.Save();
        Log.Write("lan: switched " + (on ? "on" : "off"));
        if (!on) HangUp();
        wake.Release();
    }

    public void Stop()
    {
        stopped = true;
        HangUp();
        wake.Release();
    }

    private void HangUp()
    {
        CancellationTokenSource old;
        lock (gate) { old = links; links = new CancellationTokenSource(); }
        try { old.Cancel(); } catch (AggregateException e) { Log.Write("lan: hang up: " + e.Message); }
    }

    private CancellationToken LinksToken { get { lock (gate) return links.Token; } }

    private void SetStatus(string text, bool ready)
    {
        if (Status == text && Ready == ready) return;
        Log.Write("lan: " + text);
        Status = text;
        Ready = ready;
        Changed?.Invoke();
    }

    // ---------------------------------------------------------------- announcing

    private async Task AnnounceAsync()
    {
        var nets = Networks();
        CloseAnnouncers(a => a.Broken || !nets.Contains(a.Net));
        foreach (var net in nets)
            if (!announcers.ContainsKey(net.Address) && Open(net) is { } opened) announcers[net.Address] = opened;

        var message = JsonSerializer.SerializeToUtf8Bytes(new
        {
            app = "pptier", v = 1, t = "here", id = settings.LaptopId, name = settings.Name, color = settings.Color, pc = Environment.MachineName,
        });
        var reached = new List<Net>();
        foreach (var a in announcers.Values)
        {
            bool sent = false;
            foreach (var to in new[] { a.Net.Broadcast, Everyone })
            {
                try { await a.Socket.SendToAsync(new ReadOnlyMemory<byte>(message), SocketFlags.None, new IPEndPoint(to, PhonePort)); sent = true; }
                catch (Exception e) when (e is SocketException or ObjectDisposedException) { }
            }
            if (sent) reached.Add(a.Net);
            else a.Broken = true; // the network went away under it: a fresh socket next round
        }

        var real = reached.Where(n => n.Real).Select(n => $"{n.Label} ({n.Address})").ToList();
        if (real.Count > 0) SetStatus("Ready on " + string.Join(", ", real), true);
        else SetStatus("Not on a network. Join a Wi-Fi or the phone's hotspot, or plug the phone in with USB tethering on.", false);
    }

    private void CloseAnnouncers(Func<Announcer, bool> which)
    {
        foreach (var a in announcers.Values.Where(which).ToList())
        {
            announcers.Remove(a.Net.Address);
            a.Socket.Dispose();
        }
    }

    /** Every IPv4 network that could have a phone on it. */
    private static List<Net> Networks()
    {
        var found = new List<Net>();
        foreach (var nic in NetworkInterface.GetAllNetworkInterfaces())
        {
            try
            {
                if (nic.OperationalStatus != OperationalStatus.Up) continue;
                if (nic.NetworkInterfaceType is NetworkInterfaceType.Loopback or NetworkInterfaceType.Tunnel or NetworkInterfaceType.Ppp) continue;
                foreach (var a in nic.GetIPProperties().UnicastAddresses)
                {
                    if (a.Address.AddressFamily != AddressFamily.InterNetwork) continue;
                    var b = a.Address.GetAddressBytes();
                    if (b[0] == 127 || (b[0] == 169 && b[1] == 254) || a.PrefixLength is < 1 or > 30) continue;
                    var (label, real) = Describe(nic, b);
                    if (!found.Any(n => n.Address.Equals(a.Address))) found.Add(new Net(a.Address, a.PrefixLength, label, real));
                }
            }
            catch (NetworkInformationException) { /* it vanished while we looked */ }
        }
        return found;
    }

    /** A plain name for the status line. Not real: networks inside this laptop (virtual machines, VPNs), which no phone is on. */
    private static (string, bool) Describe(NetworkInterface nic, byte[] address)
    {
        bool Has(string word) => nic.Description.Contains(word, StringComparison.OrdinalIgnoreCase);
        if (Has("Wi-Fi Direct") || (address[0] == 192 && address[1] == 168 && address[2] == 137 && address[3] == 1)) return ("this laptop's hotspot", true);
        if (Has("NDIS") && Has("Remote") || Has("UsbNcm") || Has("USB NCM") || Has("Android")) return ("USB cable", true);
        if (Has("Bluetooth")) return ("Bluetooth tethering", true);
        if (Has("TAP-") || Has("WireGuard") || Has("Wintun") || Has("VPN")) return (nic.Name, false);
        if (Has("Hyper-V") || Has("Virtual") || Has("VMware"))
            // With Hyper-V's "external" switch the real network hides behind a virtual adapter: that one has a router.
            return (nic.Name, nic.GetIPProperties().GatewayAddresses.Any(g => g.Address.AddressFamily == AddressFamily.InterNetwork && !g.Address.Equals(IPAddress.Any)));
        return nic.NetworkInterfaceType switch
        {
            NetworkInterfaceType.Wireless80211 => ("Wi-Fi", true),
            NetworkInterfaceType.Ethernet or NetworkInterfaceType.GigabitEthernet => ("network cable", true),
            _ => (nic.Name, false),
        };
    }

    private Announcer? Open(Net net)
    {
        var socket = new Socket(AddressFamily.InterNetwork, SocketType.Dgram, ProtocolType.Udp);
        try
        {
            socket.EnableBroadcast = true;
            // Windows otherwise reports "nobody there" answers as errors on the next read.
            const int SIO_UDP_CONNRESET = unchecked((int)0x9800000C);
            socket.IOControl(SIO_UDP_CONNRESET, new byte[] { 0, 0, 0, 0 }, null);
            socket.Bind(new IPEndPoint(net.Address, 0));
        }
        catch (SocketException e)
        {
            Log.Write($"lan: can't use {net.Label}: {e.SocketErrorCode}");
            socket.Dispose();
            return null;
        }
        var announcer = new Announcer { Net = net, Socket = socket };
        _ = ListenAsync(announcer);
        return announcer;
    }

    // ---------------------------------------------------------------- "call me"

    /** Answers to our announcements. Windows lets them in because they come back to the socket that asked. */
    private async Task ListenAsync(Announcer a)
    {
        var buffer = new byte[2048];
        while (!stopped)
        {
            try
            {
                var got = await a.Socket.ReceiveFromAsync(buffer.AsMemory(), SocketFlags.None, new IPEndPoint(IPAddress.Any, 0));
                OnCall(a.Net, (IPEndPoint)got.RemoteEndPoint, buffer.AsSpan(0, got.ReceivedBytes).ToArray());
            }
            catch (SocketException e) when (e.SocketErrorCode == SocketError.MessageSize) { /* not ours */ }
            catch (ObjectDisposedException) { return; }
            catch (SocketException) { a.Broken = true; return; }
            catch (Exception e) { Log.Write("lan: bad packet: " + e.Message); }
        }
    }

    private void OnCall(Net net, IPEndPoint phone, byte[] bytes)
    {
        string? n;
        int port;
        try
        {
            using var doc = JsonDocument.Parse(bytes);
            var o = doc.RootElement;
            if (Str(o, "app") != "pptier" || Str(o, "t") != "call" || Str(o, "id") != settings.LaptopId) return;
            n = Str(o, "n");
            if (string.IsNullOrEmpty(n) || n.Length > 64) return;
            if (!o.TryGetProperty("port", out var p) || p.ValueKind != JsonValueKind.Number || !p.TryGetInt32(out port) || port is < 1 or > 65535) return;
        }
        catch (JsonException) { return; }
        if (!settings.Lan || !net.Contains(phone.Address)) return;

        lock (gate)
        {
            if (dials >= MaxDials || handled.Contains(n) || !HasRoom()) return;
            handled.Enqueue(n);
            if (handled.Count > 64) handled.Dequeue();
            dials++;
        }
        _ = AnswerAsync(net, new IPEndPoint(phone.Address, port), n);
    }

    /** Strangers waiting for an answer never keep the presenter's own phone out. */
    private bool HasRoom() => linkCount < MaxLinks || hub.DropStranger("Wi-Fi");

    private async Task AnswerAsync(Net net, IPEndPoint phone, string n)
    {
        Socket? socket = null;
        try { socket = await DialAsync(phone, net.Address); }
        catch (Exception e)
        {
            Log.Write($"lan: couldn't call a phone: {Reason(e)}");
            // Nobody picked up. Let the phone's next "call me" with the same number try again.
            lock (gate)
            {
                var others = handled.Where(x => x != n).ToList();
                handled.Clear();
                foreach (var x in others) handled.Enqueue(x);
            }
        }
        finally { lock (gate) dials--; }
        if (socket != null) await TalkAsync(socket, n, null);
    }

    private async Task<Socket> DialAsync(IPEndPoint phone, IPAddress? local)
    {
        var socket = new Socket(AddressFamily.InterNetwork, SocketType.Stream, ProtocolType.Tcp) { NoDelay = true };
        try
        {
            if (local != null) socket.Bind(new IPEndPoint(local, 0));
            using var limit = CancellationTokenSource.CreateLinkedTokenSource(LinksToken);
            limit.CancelAfter(TimeSpan.FromSeconds(4));
            await socket.ConnectAsync(phone, limit.Token);
            return socket;
        }
        catch { socket.Dispose(); throw; }
    }

    // ---------------------------------------------------------------- by address

    /**
     * Calls a phone whose address the presenter typed in. Null when it answered; otherwise what to tell the presenter.
     * `progress` gets a line to show while it waits.
     */
    public async Task<string?> DialAddressAsync(string text, Action<string>? progress = null)
    {
        if (!settings.Lan) return "Switch on Wi-Fi, hotspot or USB cable first.";
        var address = ParseAddress(text);
        if (address == null) return "That doesn't look like a phone's address. It's four numbers with dots, like 192.168.1.23.";
        lock (gate)
        {
            if (dials >= MaxDials || !HasRoom()) return "Too many phones at once. Try again in a moment.";
            dials++;
        }
        Socket socket;
        try { socket = await DialAsync(new IPEndPoint(address, PhonePort), null); }
        catch (Exception e)
        {
            Log.Write($"lan: call by address failed: {Reason(e)}");
            return $"No answer from {address}. Open “Wi-Fi, hotspot or USB cable” on the phone, keep it on screen, and check both are on the same network.";
        }
        finally { lock (gate) dials--; }

        progress?.Invoke("Found the phone. Tap Connect on it.");
        var answered = new TaskCompletionSource<string?>(TaskCreationOptions.RunContinuationsAsynchronously);
        _ = Task.Run(() => TalkAsync(socket, null, answered)); // off the window's thread
        return await answered.Task;
    }

    /** "192.168.1.23", also pasted with http:// or a port. Exactly four numbers: .NET would read "192" as an address too. */
    private static IPAddress? ParseAddress(string text)
    {
        var s = text.Trim();
        int scheme = s.IndexOf("://", StringComparison.Ordinal);
        if (scheme >= 0) s = s[(scheme + 3)..];
        s = s.Split('/', ':')[0].Replace(',', '.').Trim();
        var parts = s.Split('.');
        if (parts.Length != 4) return null;
        var bytes = new byte[4];
        for (int i = 0; i < 4; i++)
            if (!byte.TryParse(parts[i].Trim(), System.Globalization.NumberStyles.None, System.Globalization.CultureInfo.InvariantCulture, out bytes[i])) return null;
        return (bytes[0] is 0 or 127 or >= 224) ? null : new IPAddress(bytes);
    }

    // ---------------------------------------------------------------- one phone

    /** The whole life of one connection. `answered` hears how the start went (null: fine). Never throws. */
    private async Task TalkAsync(Socket socket, string? n, TaskCompletionSource<string?>? answered)
    {
        lock (gate) linkCount++;
        Phone? phone = null;
        using var stop = CancellationTokenSource.CreateLinkedTokenSource(LinksToken);
        string why = "closed";
        try
        {
            using var stream = new NetworkStream(socket, ownsSocket: true);
            var keys = await HandshakeAsync(stream, n, stop.Token);
            using var sendKey = new AesGcm(keys.LaptopToPhone, LanCrypto.TagSize);
            using var readKey = new AesGcm(keys.PhoneToLaptop, LanCrypto.TagSize);
            var sending = new SemaphoreSlim(1, 1);
            ulong sent = 0, received = 0;

            async Task<bool> Send(byte kind, byte[] payload)
            {
                await sending.WaitAsync();
                try
                {
                    if (stop.IsCancellationRequested) return false;
                    var plain = new byte[payload.Length + 1];
                    plain[0] = kind;
                    payload.CopyTo(plain, 1);
                    using var limit = CancellationTokenSource.CreateLinkedTokenSource(stop.Token);
                    limit.CancelAfter(TimeSpan.FromSeconds(10));
                    await WriteFrameAsync(stream, LanCrypto.Seal(sendKey, sent++, plain), limit.Token);
                    return true;
                }
                catch (Exception e)
                {
                    // Half a message may be out: this connection can't be used any more.
                    Log.Write($"lan: send failed: {Reason(e)}");
                    Cancel(stop);
                    return false;
                }
                finally { sending.Release(); }
            }

            phone = new Phone
            {
                Key = "lan-" + Guid.NewGuid().ToString("N"), Via = "Wi-Fi", Code = keys.Code, Transcript = keys.Transcript,
                Send = Send, Close = () => Cancel(stop),
            };
            hub.GetOrAdd(phone.Key, _ => phone);
            Log.Write("lan: connected to a phone");

            while (true)
            {
                // A phone says something every 5 seconds. 20 seconds of silence means it's gone.
                var body = await ReadFrameAsync(stream, MessageLimit, TimeSpan.FromSeconds(phone.Id == null ? 10 : 20), stop.Token);
                var plain = LanCrypto.Open(readKey, received++, body);
                if (plain.Length < 1 || plain[0] != PhoneHub.KindJson) continue;
                var message = plain.AsSpan(1).ToArray();
                if (phone.Id == null)
                {
                    await hub.HandleAsync(phone, message);
                    if (phone.Id != null) answered?.TrySetResult(phone.Authed || phone.Pending ? null : "That phone is blocked. Choose Unblock under Phones first.");
                }
                else _ = hub.HandleAsync(phone, message); // a slow slide picture mustn't hold up NEXT
            }
        }
        catch (Exception e) { why = Reason(e); }
        finally
        {
            Cancel(stop);
            socket.Dispose();
            if (phone != null) hub.Remove(phone);
            lock (gate) linkCount--;
            Log.Write($"lan: phone gone ({why})");
            answered?.TrySetResult("The phone didn't connect. Keep PuppeTier open on it, and tap Connect when it asks.");
        }
    }

    private async Task<LanCrypto.Session> HandshakeAsync(Stream stream, string? n, CancellationToken stop)
    {
        using var mine = ECDiffieHellman.Create(ECCurve.NamedCurves.nistP256);
        byte[] publicKey = mine.ExportSubjectPublicKeyInfo();
        var ten = TimeSpan.FromSeconds(10);

        // The promise ("commit") comes first, so nobody in between can pick a key that makes the codes match.
        var body1 = JsonSerializer.SerializeToUtf8Bytes(new
        {
            app = "pptier", v = 1, t = "lan1", id = settings.LaptopId, name = settings.Name, color = settings.Color, pc = Environment.MachineName,
            n, commit = Convert.ToBase64String(LanCrypto.Hash(publicKey)),
        });
        await WriteFrameAsync(stream, body1, ten, stop);

        // Called by address: someone still has to tap Connect on the phone.
        var body2 = await ReadFrameAsync(stream, HandshakeLimit, n == null ? TimeSpan.FromSeconds(60) : ten, stop);
        byte[]? theirs;
        using (var doc = JsonDocument.Parse(body2))
            theirs = Str(doc.RootElement, "t") == "lan2" ? LanCrypto.Decode(Str(doc.RootElement, "pub")) : null;
        if (theirs == null) throw new InvalidDataException("unexpected answer");

        var body3 = JsonSerializer.SerializeToUtf8Bytes(new { t = "lan3", pub = Convert.ToBase64String(publicKey) });
        await WriteFrameAsync(stream, body3, ten, stop);
        return LanCrypto.Derive(mine, theirs, body1, body2, body3);
    }

    // ---------------------------------------------------------------- frames: length (4 bytes, big-endian) + body

    private static async Task WriteFrameAsync(Stream stream, byte[] body, CancellationToken cancel)
    {
        var frame = new byte[4 + body.Length];
        BinaryPrimitives.WriteInt32BigEndian(frame, body.Length);
        body.CopyTo(frame, 4);
        await stream.WriteAsync(frame, cancel);
    }

    private static async Task WriteFrameAsync(Stream stream, byte[] body, TimeSpan limit, CancellationToken stop)
    {
        using var cancel = CancellationTokenSource.CreateLinkedTokenSource(stop);
        cancel.CancelAfter(limit);
        await WriteFrameAsync(stream, body, cancel.Token);
    }

    private static async Task<byte[]> ReadFrameAsync(Stream stream, int max, TimeSpan limit, CancellationToken stop)
    {
        using var cancel = CancellationTokenSource.CreateLinkedTokenSource(stop);
        cancel.CancelAfter(limit);
        var head = new byte[4];
        await stream.ReadExactlyAsync(head, cancel.Token);
        uint length = BinaryPrimitives.ReadUInt32BigEndian(head);
        if (length == 0 || length > max) throw new InvalidDataException("bad message length");
        var body = new byte[length];
        await stream.ReadExactlyAsync(body, cancel.Token);
        return body;
    }

    // ---------------------------------------------------------------- helpers

    private static void Cancel(CancellationTokenSource source)
    {
        try { source.Cancel(); } catch (ObjectDisposedException) { }
    }

    /** For the log: what went wrong, without addresses or contents. */
    private static string Reason(Exception e) => e switch
    {
        OperationCanceledException => "no answer in time, or hung up",
        EndOfStreamException => "the phone hung up",
        CryptographicException => "a message couldn't be decrypted",
        SocketException s => s.SocketErrorCode.ToString(),
        IOException { InnerException: SocketException s } => s.SocketErrorCode.ToString(),
        _ => e.GetType().Name,
    };

    private static string? Str(JsonElement o, string name) =>
        o.ValueKind == JsonValueKind.Object && o.TryGetProperty(name, out var v) && v.ValueKind == JsonValueKind.String ? v.GetString() : null;
}
