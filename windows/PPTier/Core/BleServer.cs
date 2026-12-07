using System;
using System.Collections.Concurrent;
using System.Collections.Generic;
using System.Linq;
using System.Text;
using System.Text.Json;
using System.Threading;
using System.Threading.Tasks;
using Windows.Devices.Bluetooth;
using Windows.Devices.Bluetooth.GenericAttributeProfile;
using Windows.Devices.Radios;
using Windows.Storage.Streams;

namespace PPTier.Core;

/** One phone connected over Bluetooth. */
public sealed class Phone
{
    public required string Key { get; init; }
    public string? Id { get; set; }
    public string Name { get; set; } = "A phone";
    public string Device { get; set; } = "";
    public bool Authed { get; set; }
    public bool Pending { get; set; }
    public DateTime Since { get; } = DateTime.Now;
    internal string? SentSlidesKey;
    internal readonly SemaphoreSlim SendLock = new(1, 1);
}

/**
 * The laptop side of the phone link: a Bluetooth Low Energy service that phones connect to directly.
 * No Windows pairing, no Wi-Fi. See docs/specs/windows-app.md for the protocol.
 */
public sealed class BleServer
{
    public static readonly Guid ServiceUuid = new("6b1f0001-5d2a-4a5e-9e3c-707074696572");
    private static readonly Guid InfoUuid = new("6b1f0002-5d2a-4a5e-9e3c-707074696572");
    private static readonly Guid CommandUuid = new("6b1f0003-5d2a-4a5e-9e3c-707074696572");
    private static readonly Guid EventsUuid = new("6b1f0004-5d2a-4a5e-9e3c-707074696572");

    private const byte KindJson = 1, KindPicture = 2;

    private readonly Settings settings;
    private readonly Presenter presenter;
    private GattServiceProvider? provider;
    private GattLocalCharacteristic? events;
    private readonly ConcurrentDictionary<string, Phone> phones = new();

    public string Status { get; private set; } = "Starting Bluetooth…";
    public bool Ready { get; private set; }
    public IReadOnlyList<Phone> Phones => phones.Values.Where(p => p.Id != null).OrderBy(p => p.Since).ToList();

    /** Bluetooth status or the list of phones changed. Raised on a background thread. */
    public event Action? Changed;
    /** A phone PuppeTier hasn't seen before wants to connect: ask the presenter. */
    public event Action<Phone>? ApprovalNeeded;

    public BleServer(Settings settings, Presenter presenter)
    {
        this.settings = settings;
        this.presenter = presenter;
        presenter.Changed += snap => _ = BroadcastAsync(snap);
    }

    /** Keeps the service up: starts it, and restarts it after Bluetooth is turned off and on. */
    public async Task RunAsync()
    {
        while (!stopped)
        {
            try { await CheckAsync(); await HeartbeatAsync(); }
            catch (Exception e) { Log.Write("check failed: " + e); SetStatus("Bluetooth problem: " + e.Message, false); }
            await Task.Delay(3000);
        }
    }

    private async Task CheckAsync()
    {
        var adapter = await BluetoothAdapter.GetDefaultAsync();
        if (stopped) return;
        if (adapter == null) { Teardown(); SetStatus("This laptop has no Bluetooth.", false); return; }
        if (!adapter.IsLowEnergySupported || !adapter.IsPeripheralRoleSupported)
        {
            Teardown();
            SetStatus("This laptop's Bluetooth can't host PuppeTier.", false);
            return;
        }
        var radio = await adapter.GetRadioAsync();
        if (radio != null && radio.State != RadioState.On)
        {
            Teardown();
            SetStatus("Bluetooth is off. Turn it on in the Windows quick settings.", false);
            return;
        }
        if (provider == null) { Log.Write("starting GATT service"); await StartAsync(); return; }
        // Windows stops advertising now and then (Bluetooth toggled, sleep). Advertise the same service again:
        // creating a second one would leave phones talking to the old copy.
        if (!IsAdvertising(provider.AdvertisementStatus))
        {
            Log.Write($"advertising is {provider.AdvertisementStatus}; restarting it");
            try { provider.StartAdvertising(Advertising); } catch (Exception e) { Log.Write("restart failed: " + e.Message); }
        }
    }

    private static readonly GattServiceProviderAdvertisingParameters Advertising = new() { IsConnectable = true, IsDiscoverable = true };

    private static bool IsAdvertising(GattServiceProviderAdvertisementStatus s) => s.ToString().StartsWith("Started", StringComparison.Ordinal);

    private async Task StartAsync()
    {
        var created = await GattServiceProvider.CreateAsync(ServiceUuid);
        if (created.Error != BluetoothError.Success) { SetStatus($"Couldn't start Bluetooth ({created.Error}).", false); return; }
        var p = created.ServiceProvider;

        var info = JsonSerializer.SerializeToUtf8Bytes(new Dictionary<string, object>
        {
            ["app"] = "pptier", ["v"] = 1, ["name"] = settings.Name, ["color"] = settings.Color, ["pc"] = Environment.MachineName,
        });
        var infoResult = await p.Service.CreateCharacteristicAsync(InfoUuid, new GattLocalCharacteristicParameters
        {
            CharacteristicProperties = GattCharacteristicProperties.Read,
            ReadProtectionLevel = GattProtectionLevel.Plain,
            StaticValue = Buffer(info),
        });
        var commandResult = await p.Service.CreateCharacteristicAsync(CommandUuid, new GattLocalCharacteristicParameters
        {
            CharacteristicProperties = GattCharacteristicProperties.Write | GattCharacteristicProperties.WriteWithoutResponse,
            WriteProtectionLevel = GattProtectionLevel.Plain,
        });
        var eventsResult = await p.Service.CreateCharacteristicAsync(EventsUuid, new GattLocalCharacteristicParameters
        {
            CharacteristicProperties = GattCharacteristicProperties.Notify,
            ReadProtectionLevel = GattProtectionLevel.Plain,
        });
        if (infoResult.Error != BluetoothError.Success || commandResult.Error != BluetoothError.Success || eventsResult.Error != BluetoothError.Success)
        {
            SetStatus("Couldn't start Bluetooth (characteristics).", false);
            return;
        }

        commandResult.Characteristic.WriteRequested += OnWrite;
        events = eventsResult.Characteristic;
        events.SubscribedClientsChanged += OnSubscribersChanged;
        p.AdvertisementStatusChanged += (_, e) =>
        {
            Log.Write($"advertising: {e.Status} ({e.Error})");
            if (IsAdvertising(e.Status)) SetStatus("Ready. Phones nearby can find this laptop.", true);
            else SetStatus("Bluetooth paused. Restarting…", false);
        };
        provider = p;
        p.StartAdvertising(Advertising);
        if (IsAdvertising(p.AdvertisementStatus)) SetStatus("Ready. Phones nearby can find this laptop.", true);
    }

    /** PuppeTier is quitting or restarting for an update: stop advertising so phones notice straight away. */
    public void Stop()
    {
        stopped = true;
        try { provider?.StopAdvertising(); } catch (Exception e) { Log.Write("stop advertising failed: " + e.Message); }
        provider = null;
    }

    private volatile bool stopped;

    /** Bluetooth went away: every phone is disconnected. The service itself is kept and re-advertised later. */
    private void Teardown()
    {
        if (!phones.IsEmpty) { phones.Clear(); Changed?.Invoke(); }
    }

    private void SetStatus(string text, bool ready)
    {
        if (Status == text && Ready == ready) return;
        Status = text;
        Ready = ready;
        Changed?.Invoke();
    }

    // ---------------------------------------------------------------- phones talking to us

    private async void OnWrite(GattLocalCharacteristic sender, GattWriteRequestedEventArgs args)
    {
        var deferral = args.GetDeferral();
        try
        {
            var request = await args.GetRequestAsync();
            if (request == null) return;
            var bytes = Bytes(request.Value);
            if (request.Option == GattWriteOption.WriteWithResponse) request.Respond();
            var phone = PhoneFor(args.Session);
            _ = Task.Run(() => HandleAsync(phone, bytes));
        }
        catch { }
        finally { deferral.Complete(); }
    }

    private Phone PhoneFor(GattSession session)
    {
        var key = session.DeviceId.Id;
        return phones.GetOrAdd(key, k =>
        {
            session.SessionStatusChanged += (s, e) =>
            {
                if (e.Status == GattSessionStatus.Closed && phones.TryRemove(k, out _)) Changed?.Invoke();
            };
            return new Phone { Key = k };
        });
    }

    private void OnSubscribersChanged(GattLocalCharacteristic sender, object args)
    {
        var live = sender.SubscribedClients.Select(c => c.Session.DeviceId.Id).ToHashSet();
        bool removed = false;
        foreach (var key in phones.Keys)
            if (!live.Contains(key) && phones.TryRemove(key, out _)) removed = true;
        if (removed) Changed?.Invoke();
    }

    private async Task HandleAsync(Phone phone, byte[] bytes)
    {
        JsonElement msg;
        try { msg = JsonDocument.Parse(bytes).RootElement; } catch { return; }
        var type = Str(msg, "t");
        Log.Write($"<- {phone.Key[^17..]} {type}");
        switch (type)
        {
            case "hello":
                await HelloAsync(phone, msg);
                break;
            case "cmd":
            {
                int rid = msg.TryGetProperty("rid", out var r) && r.TryGetInt32(out var ri) ? ri : 0;
                if (!phone.Authed) { await SendJsonAsync(phone, new { t = "res", rid, error = "Click Allow on the laptop first." }); return; }
                int? slide = msg.TryGetProperty("slide", out var sl) && sl.TryGetInt32(out var si) ? si : null;
                string? error;
                try { error = await presenter.Run(Str(msg, "cmd") ?? "", slide, Str(msg, "source")); }
                catch (Exception e) { error = "That didn't work: " + e.Message; }
                await SendJsonAsync(phone, new { t = "res", rid, error });
                break;
            }
            case "thumb":
            {
                if (!phone.Authed) return;
                int index = msg.TryGetProperty("slide", out var sl) && sl.TryGetInt32(out var si) ? si : -1;
                var key = Str(msg, "key") ?? "";
                var jpeg = await presenter.Thumb(index, key);
                if (jpeg == null) return;
                var keyBytes = Encoding.UTF8.GetBytes(key);
                var payload = new byte[3 + keyBytes.Length + jpeg.Length];
                payload[0] = (byte)(index >> 8);
                payload[1] = (byte)index;
                payload[2] = (byte)keyBytes.Length;
                keyBytes.CopyTo(payload, 3);
                jpeg.CopyTo(payload, 3 + keyBytes.Length);
                await SendAsync(phone, KindPicture, payload);
                break;
            }
        }
    }

    private async Task HelloAsync(Phone phone, JsonElement msg)
    {
        var id = Str(msg, "id");
        if (string.IsNullOrWhiteSpace(id)) return;
        phone.Id = id;
        phone.Name = Str(msg, "name") ?? "A phone";
        phone.Device = Str(msg, "device") ?? "";
        var record = settings.Remember(id, phone.Name, phone.Device);
        settings.Save();

        if (record.Allowed)
        {
            phone.Authed = true;
            phone.Pending = false;
            await SendAuthAsync(phone, "ok");
            if (presenter.Current != null) await SendViewAsync(phone, presenter.Current);
        }
        else if (record.Blocked)
        {
            await SendAuthAsync(phone, "denied");
        }
        else
        {
            phone.Pending = true;
            await SendAuthAsync(phone, "pending");
            ApprovalNeeded?.Invoke(phone);
        }
        Changed?.Invoke();
    }

    /** The presenter clicked Allow or Block for a new phone. */
    public async Task DecideAsync(Phone phone, bool allow)
    {
        if (phone.Id == null) return;
        var record = settings.Remember(phone.Id, phone.Name, phone.Device);
        record.Allowed = allow;
        record.Blocked = !allow;
        settings.Save();
        phone.Pending = false;
        phone.Authed = allow;
        Changed?.Invoke();
        await SendAuthAsync(phone, allow ? "ok" : "denied");
        if (allow && presenter.Current != null) await SendViewAsync(phone, presenter.Current);
    }

    /** Forget a phone: it will have to be allowed again. */
    public async Task ForgetAsync(string id)
    {
        settings.Forget(id);
        foreach (var p in phones.Values.Where(p => p.Id == id))
        {
            p.Authed = false;
            p.Pending = true;
            await SendAuthAsync(p, "pending");
            ApprovalNeeded?.Invoke(p);
        }
        Changed?.Invoke();
    }

    // ---------------------------------------------------------------- talking to phones

    /** "Still here" every few seconds: Windows keeps the Bluetooth link up even if PuppeTier quits, so silence is the phone's only clue. */
    private async Task HeartbeatAsync()
    {
        foreach (var p in phones.Values.Where(p => p.Authed).ToList()) await SendJsonAsync(p, new { t = "ping" });
    }

    private Task SendAuthAsync(Phone phone, string state) =>
        SendJsonAsync(phone, new { t = "auth", state, laptop = settings.Name, color = settings.Color, pc = Environment.MachineName });

    private async Task BroadcastAsync(ViewSnapshot snap)
    {
        foreach (var p in phones.Values.Where(p => p.Authed).ToList()) await SendViewAsync(p, snap);
    }

    private Task SendViewAsync(Phone phone, ViewSnapshot snap)
    {
        var fields = new Dictionary<string, object?>(snap.Fields) { ["t"] = "view", ["now"] = Presenter.Now(), ["slidesKey"] = snap.SlidesKey };
        if (phone.SentSlidesKey != snap.SlidesKey)
        {
            fields["slides"] = snap.Slides;
            phone.SentSlidesKey = snap.SlidesKey;
        }
        return SendAsync(phone, KindJson, JsonSerializer.SerializeToUtf8Bytes(fields));
    }

    private Task SendJsonAsync(Phone phone, object message) =>
        SendAsync(phone, KindJson, JsonSerializer.SerializeToUtf8Bytes(message));

    /**
     * Splits a message into notifications: [kind][flags: 1 = last][piece number] + payload.
     * Pieces stay small: some phones silently drop notifications near the negotiated maximum.
     */
    private async Task SendAsync(Phone phone, byte kind, byte[] payload)
    {
        await phone.SendLock.WaitAsync();
        try
        {
            var ev = events;
            var subscribed = ev?.SubscribedClients.ToList() ?? new();
            var client = subscribed.FirstOrDefault(c => c.Session.DeviceId.Id == phone.Key);
            if (ev == null || client == null)
            {
                Log.Write($"-> kind {kind}: no subscriber for {phone.Key} (subscribed: {string.Join(", ", subscribed.Select(c => c.Session.DeviceId.Id))})");
                return;
            }
            int max = Math.Clamp((int)client.MaxNotificationSize, 20, 182) - 3;
            Log.Write($"-> kind {kind}, {payload.Length} bytes, chunk {max}");
            int piece = 0;
            for (int offset = 0; ; offset += max)
            {
                int n = Math.Min(max, payload.Length - offset);
                bool last = offset + n >= payload.Length;
                var frame = new byte[n + 3];
                frame[0] = kind;
                frame[1] = (byte)(last ? 1 : 0);
                frame[2] = (byte)piece++;
                Array.Copy(payload, offset, frame, 3, n);
                var result = await ev.NotifyValueAsync(Buffer(frame), client);
                if (result.Status != GattCommunicationStatus.Success) Log.Write($"   notify failed: {result.Status} {result.ProtocolError}");
                if (last) break;
            }
        }
        catch (Exception e) { Log.Write("   send error: " + e.Message); /* out of range; it will reconnect */ }
        finally { phone.SendLock.Release(); }
    }

    // ---------------------------------------------------------------- helpers

    private static string? Str(JsonElement o, string name) =>
        o.ValueKind == JsonValueKind.Object && o.TryGetProperty(name, out var v) && v.ValueKind == JsonValueKind.String ? v.GetString() : null;

    private static IBuffer Buffer(byte[] bytes)
    {
        var w = new DataWriter();
        w.WriteBytes(bytes);
        return w.DetachBuffer();
    }

    private static byte[] Bytes(IBuffer buffer)
    {
        var bytes = new byte[buffer.Length];
        using var r = DataReader.FromBuffer(buffer);
        r.ReadBytes(bytes);
        return bytes;
    }
}
