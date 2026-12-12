using System;
using System.Collections.Concurrent;
using System.Collections.Generic;
using System.Linq;
using System.Text.Json;
using System.Threading;
using System.Threading.Tasks;
using Windows.Devices.Bluetooth;
using Windows.Devices.Bluetooth.GenericAttributeProfile;
using Windows.Devices.Radios;
using Windows.Storage.Streams;

namespace PPTier.Core;

/**
 * The laptop side of the phone link: a Bluetooth Low Energy service that phones connect to directly.
 * No Windows pairing, no Wi-Fi. It only carries messages; PhoneHub does the talking. See docs/specs/windows-app.md.
 */
public sealed class BleServer
{
    public static readonly Guid ServiceUuid = new("6b1f0001-5d2a-4a5e-9e3c-707074696572");
    private static readonly Guid InfoUuid = new("6b1f0002-5d2a-4a5e-9e3c-707074696572");
    private static readonly Guid CommandUuid = new("6b1f0003-5d2a-4a5e-9e3c-707074696572");
    private static readonly Guid EventsUuid = new("6b1f0004-5d2a-4a5e-9e3c-707074696572");

    private const string Via = "Bluetooth";

    private readonly Settings settings;
    private readonly PhoneHub hub;
    private GattServiceProvider? provider;
    private GattLocalCharacteristic? events;

    public string Status { get; private set; } = "Starting Bluetooth…";
    public bool Ready { get; private set; }
    /** This laptop has no Bluetooth that PuppeTier can use (not just switched off). */
    public bool Unusable { get; private set; }

    /** This laptop has Bluetooth, but it's switched off. */
    public bool Off { get; private set; }

    /** Bluetooth status changed. Raised on a background thread. */
    public event Action? Changed;

    public BleServer(Settings settings, PhoneHub hub)
    {
        this.settings = settings;
        this.hub = hub;
    }

    /** Keeps the service up: starts it, and restarts it after Bluetooth is turned off and on. */
    public async Task RunAsync()
    {
        while (!stopped)
        {
            try { await CheckAsync(); }
            catch (Exception e) { Log.Write("check failed: " + e); SetStatus("Bluetooth isn't answering. Trying again… If this stays, turn Bluetooth off and on.", false); }
            await Task.Delay(3000);
        }
    }

    private async Task CheckAsync()
    {
        var adapter = await BluetoothAdapter.GetDefaultAsync();
        if (stopped) return;
        if (adapter == null) { Teardown(); SetStatus("No Bluetooth found on this laptop. Use Wi-Fi, hotspot or USB cable below.", false, unusable: true); return; }
        if (!adapter.IsLowEnergySupported || !adapter.IsPeripheralRoleSupported)
        {
            Teardown();
            SetStatus("This laptop's Bluetooth can't host PuppeTier. Use Wi-Fi, hotspot or USB cable below.", false, unusable: true);
            return;
        }
        var radio = await adapter.GetRadioAsync();
        if (radio != null && radio.State != RadioState.On)
        {
            Teardown();
            SetStatus("Bluetooth is off. Turn it on in the Windows quick settings, or use the way below.", false, off: true);
            return;
        }
        if (provider == null) { Log.Write("starting GATT service"); await StartAsync(); return; }
        // Windows stops advertising now and then (Bluetooth toggled, sleep). Advertise the same service again:
        // creating a second one would leave phones talking to the old copy.
        if (!IsAdvertising(provider.AdvertisementStatus))
        {
            // Some Bluetooth chips and company rules never let it through: don't keep promising.
            if (++restarts >= 5) SetStatus("Bluetooth doesn't let PuppeTier be seen on this laptop. Use Wi-Fi, hotspot or USB cable below.", false);
            Log.Write($"advertising is {provider.AdvertisementStatus}; restarting it");
            try { provider.StartAdvertising(Advertising); } catch (Exception e) { Log.Write("restart failed: " + e.Message); }
        }
        else { restarts = 0; SetStatus("Ready. Phones nearby can find this laptop.", true); } // clears a problem that's over
    }

    private static readonly GattServiceProviderAdvertisingParameters Advertising = new() { IsConnectable = true, IsDiscoverable = true };

    private static bool IsAdvertising(GattServiceProviderAdvertisementStatus s) => s.ToString().StartsWith("Started", StringComparison.Ordinal);

    private const string CantStart = "Windows couldn't start Bluetooth for PuppeTier. Trying again… Turn Bluetooth off and on, or use Wi-Fi, hotspot or USB cable below.";
    private int restarts;

    private async Task StartAsync()
    {
        var created = await GattServiceProvider.CreateAsync(ServiceUuid);
        if (created.Error != BluetoothError.Success) { Log.Write($"GATT service: {created.Error}"); SetStatus(CantStart, false); return; }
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
            Log.Write($"characteristics: {infoResult.Error}, {commandResult.Error}, {eventsResult.Error}");
            SetStatus(CantStart, false);
            return;
        }

        commandResult.Characteristic.WriteRequested += OnWrite;
        events = eventsResult.Characteristic;
        events.SubscribedClientsChanged += OnSubscribersChanged;
        p.AdvertisementStatusChanged += (_, e) =>
        {
            Log.Write($"advertising: {e.Status} ({e.Error})");
            if (IsAdvertising(e.Status)) SetStatus("Ready. Phones nearby can find this laptop.", true);
            else if (restarts < 5) SetStatus("Bluetooth paused. Restarting…", false);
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
        hub.RemoveWhere(Via);
    }

    private void SetStatus(string text, bool ready, bool unusable = false, bool off = false)
    {
        if (Status == text && Ready == ready) return;
        Log.Write("Bluetooth: " + text);
        Status = text;
        Ready = ready;
        Unusable = unusable;
        Off = off;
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
            // A phone with small Bluetooth packets sends a longer message in parts, each with its place in the whole.
            if (request.Offset > 0)
            {
                if (!parts.TryGetValue(phone.Key, out var start) || start.Length != request.Offset) return;
                bytes = start.Concat(bytes).ToArray();
            }
            if (!IsWhole(bytes)) { if (bytes.Length < 8192) parts[phone.Key] = bytes; return; }
            parts.TryRemove(phone.Key, out _);
            _ = Task.Run(() => hub.HandleAsync(phone, bytes));
        }
        catch { }
        finally { deferral.Complete(); }
    }

    private readonly ConcurrentDictionary<string, byte[]> parts = new();

    private static bool IsWhole(byte[] json)
    {
        try { using var _ = JsonDocument.Parse(json); return true; }
        catch (JsonException) { return false; }
    }

    private Phone PhoneFor(GattSession session)
    {
        var key = session.DeviceId.Id;
        return hub.GetOrAdd(key, k =>
        {
            var sending = new SemaphoreSlim(1, 1);
            var phone = new Phone { Key = k, Via = Via, Send = (kind, payload) => SendAsync(k, sending, kind, payload) };
            session.SessionStatusChanged += (_, e) => { if (e.Status == GattSessionStatus.Closed) hub.Remove(phone); };
            return phone;
        });
    }

    private void OnSubscribersChanged(GattLocalCharacteristic sender, object args)
    {
        var live = sender.SubscribedClients.Select(c => c.Session.DeviceId.Id).ToHashSet();
        hub.RemoveWhere(Via, p => live.Contains(p.Key));
    }

    /**
     * Splits a message into notifications: [kind][flags: 1 = last][piece number] + payload.
     * Piece 0 is always the start of a message: after 255 the number goes back to 1, so long messages survive.
     * Pieces stay small: some phones silently drop notifications near the negotiated maximum.
     */
    private async Task<bool> SendAsync(string key, SemaphoreSlim sending, byte kind, byte[] payload)
    {
        await sending.WaitAsync();
        try
        {
            var ev = events;
            var client = ev?.SubscribedClients.FirstOrDefault(c => c.Session.DeviceId.Id == key);
            if (ev == null || client == null) { Log.Write($"-> kind {kind}: the phone isn't listening"); return false; }
            int max = Math.Clamp((int)client.MaxNotificationSize, 20, 182) - 3;
            if (payload.Length > 100) Log.Write($"-> kind {kind}, {payload.Length} bytes, chunk {max}");
            int piece = 0;
            for (int offset = 0; ; offset += max)
            {
                int n = Math.Min(max, payload.Length - offset);
                bool last = offset + n >= payload.Length;
                var frame = new byte[n + 3];
                frame[0] = kind;
                frame[1] = (byte)(last ? 1 : 0);
                frame[2] = (byte)piece;
                piece = piece == 255 ? 1 : piece + 1;
                Array.Copy(payload, offset, frame, 3, n);
                var result = await ev.NotifyValueAsync(Buffer(frame), client);
                if (result.Status != GattCommunicationStatus.Success)
                {
                    // One missing piece spoils the message, so don't bother with the rest.
                    Log.Write($"   notify failed: {result.Status} {result.ProtocolError}");
                    return false;
                }
                if (last) return true;
            }
        }
        catch (Exception e) { Log.Write("   send error: " + e.Message); return false; /* out of range; it will reconnect */ }
        finally { sending.Release(); }
    }

    // ---------------------------------------------------------------- helpers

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
