using System;
using System.Collections.Concurrent;
using System.Collections.Generic;
using System.Globalization;
using System.Linq;
using System.Security.Cryptography;
using System.Text;
using System.Text.Encodings.Web;
using System.Text.Json;
using System.Threading;
using System.Threading.Tasks;

namespace PPTier.Core;

/** One phone linked to this laptop, over Bluetooth or over a network. */
public sealed class Phone
{
    /** Names this link, not the phone: the same phone gets a new key when it connects another way. */
    public required string Key { get; init; }
    /** "Bluetooth" or "Wi-Fi" (any network: Wi-Fi, hotspot, USB cable). */
    public required string Via { get; init; }
    /** Wi-Fi only: the 4 digits both screens show while the presenter decides. */
    public string? Code { get; init; }
    public string? Id { get; set; }
    public string Name { get; set; } = "A phone";
    public string Device { get; set; } = "";
    public bool Authed { get; set; }
    public bool Pending { get; set; }
    public DateTime Since { get; } = DateTime.Now;

    /** Sends one whole message (kind, payload). False when it didn't get out. */
    internal Func<byte, byte[], Task<bool>> Send { get; init; } = (_, _) => Task.FromResult(false);
    /** Hangs up, where the link allows that. */
    internal Action Close { get; init; } = () => { };
    /** Wi-Fi only: what this connection's proofs are made of. Null over Bluetooth. */
    internal byte[]? Transcript { get; init; }
    internal string? SentSlidesKey;
    internal int Pinging;
    internal DateTime LastAsked;
}

/**
 * Every phone, however it's connected, and the conversation with it: who is allowed, commands in, slides out.
 * BleServer and LanServer only carry the messages. See docs/specs/windows-app.md and docs/specs/wifi-link.md.
 */
public sealed class PhoneHub
{
    public const byte KindJson = 1, KindPicture = 2;

    // Plain UTF-8 instead of \uXXXX: notes in Hindi, Bengali or Chinese would otherwise be several times larger.
    private static readonly JsonSerializerOptions Json = new() { Encoder = JavaScriptEncoder.UnsafeRelaxedJsonEscaping };

    private readonly Settings settings;
    private readonly Presenter presenter;
    private readonly ConcurrentDictionary<string, Phone> phones = new();
    private volatile bool stopped;

    /** The phones that have introduced themselves. */
    public IReadOnlyList<Phone> Phones => phones.Values.Where(p => p.Id != null).OrderBy(p => p.Since).ToList();

    /** The list of phones, or what one of them may do, changed. Raised on a background thread. */
    public event Action? Changed;
    /** A phone PuppeTier hasn't seen before wants to connect: ask the presenter. */
    public event Action<Phone>? ApprovalNeeded;

    public PhoneHub(Settings settings, Presenter presenter)
    {
        this.settings = settings;
        this.presenter = presenter;
        presenter.Changed += snap => _ = BroadcastAsync(snap);
    }

    /** "Still here" every few seconds: a link can look alive after PuppeTier quits, so silence is the phone's only clue. */
    public async Task RunAsync()
    {
        while (!stopped)
        {
            foreach (var p in phones.Values.Where(p => p.Id != null && (p.Authed || p.Pending))) _ = PingAsync(p);
            await Task.Delay(3000);
        }
    }

    public void Stop() => stopped = true;

    private static async Task PingAsync(Phone phone)
    {
        if (Interlocked.Exchange(ref phone.Pinging, 1) == 1) return; // the last one is still on its way
        try { await SendJsonAsync(phone, new { t = "ping" }); }
        finally { Interlocked.Exchange(ref phone.Pinging, 0); }
    }

    // ---------------------------------------------------------------- links coming and going

    public Phone GetOrAdd(string key, Func<string, Phone> create) => phones.GetOrAdd(key, create);

    public void Remove(Phone phone)
    {
        if (phones.TryRemove(new KeyValuePair<string, Phone>(phone.Key, phone)) && phone.Id != null) Changed?.Invoke();
    }

    /** Drops the links of one kind that don't pass `keep` (all of them without it). */
    public void RemoveWhere(string via, Func<Phone, bool>? keep = null)
    {
        foreach (var p in phones.Values.Where(p => p.Via == via && keep?.Invoke(p) != true).ToList()) Remove(p);
    }

    /** The same phone is here on a newer link: let go of the older ones. */
    private void Replace(Phone current)
    {
        foreach (var old in phones.Values.Where(p => p != current && p.Id == current.Id).ToList())
        {
            Remove(old);
            old.Close();
        }
    }

    // ---------------------------------------------------------------- phones talking to us

    /** One JSON message from a phone. Never throws. */
    public async Task HandleAsync(Phone phone, byte[] bytes)
    {
        try
        {
            JsonElement msg;
            try
            {
                using var doc = JsonDocument.Parse(bytes);
                msg = doc.RootElement.Clone();
            }
            catch (JsonException) { return; }
            var type = Str(msg, "t");
            if (type != "ping") Log.Write($"<- {Short(phone)} {type}");
            switch (type)
            {
                case "hello": await HelloAsync(phone, msg); break;
                case "cmd": await CommandAsync(phone, msg); break;
                case "thumb": await ThumbAsync(phone, msg); break;
            }
        }
        catch (Exception e) { Log.Write($"message from {Short(phone)} failed: {e}"); }
    }

    private async Task HelloAsync(Phone phone, JsonElement msg)
    {
        var given = Str(msg, "id");
        if (string.IsNullOrWhiteSpace(given) || given.Length > 64) return;
        var id = Identify(phone, given);
        phone.Id = id;
        phone.Name = Tidy(Str(msg, "name")) is { Length: > 0 } name ? name : "A phone";
        phone.Device = Tidy(Str(msg, "device"));
        phone.SentSlidesKey = null; // a phone that says hello starts empty: send it the slide list again

        var record = settings.Phone(id);
        // Anyone on a shared network can claim a phone's id, so over Wi-Fi the phone has to prove it holds the link key.
        byte[]? linkKey = phone.Transcript == null ? null : LanCrypto.Decode(record?.LanKey);
        // Bluetooth has no such proof, so there only phones allowed over Bluetooth itself get in.
        bool trusted = phone.Transcript == null ? record?.Bluetooth != false : LanCrypto.ProofMatches(linkKey, "phone", phone.Transcript, Str(msg, "proof"));

        if (record?.Blocked == true)
        {
            phone.Authed = phone.Pending = false;
            await SendAuthAsync(phone, "denied");
        }
        else if (record?.Allowed == true && trusted)
        {
            settings.Remember(id, phone.Name, phone.Device);
            settings.Save();
            phone.Authed = true;
            phone.Pending = false;
            Replace(phone);
            string? proof = phone.Transcript == null || linkKey == null ? null : LanCrypto.Proof(linkKey, "laptop", phone.Transcript);
            await SendAuthAsync(phone, "ok", proof: proof);
            phone.SentSlidesKey = null; // an update that slipped out before "ok" was ignored by the phone
            if (presenter.Current != null) await SendViewAsync(phone, presenter.Current);
        }
        else
        {
            phone.Authed = false;
            phone.Pending = true;
            // An unproven phone may replace its own earlier question, but never an allowed link.
            foreach (var old in phones.Values.Where(p => p != phone && p.Id == id && !p.Authed).ToList()) { Remove(old); old.Close(); }
            await SendAuthAsync(phone, "pending");
            if (DateTime.UtcNow - phone.LastAsked > TimeSpan.FromSeconds(5)) // one tap, one question
            {
                phone.LastAsked = DateTime.UtcNow;
                ApprovalNeeded?.Invoke(phone);
            }
        }
        Changed?.Invoke();
    }

    /** The same phone has one id here, though over Wi-Fi it only says a disguised one (see Settings.NetworkIdOf). */
    private string Identify(Phone phone, string given)
    {
        if (phone.Transcript != null)
            return settings.KnownPhones().Select(r => r.Id).Concat(phones.Values.Where(p => p != phone && p.Id != null).Select(p => p.Id!))
                .FirstOrDefault(id => id == given || settings.NetworkIdOf(id) == given) ?? given;
        var disguised = settings.NetworkIdOf(given);
        settings.Rename(disguised, given);
        foreach (var p in phones.Values.Where(p => p.Id == disguised)) p.Id = given;
        return given;
    }

    /** Names come from strangers too: one short line, so nobody writes their own sentences into the question. */
    private static string Tidy(string? text)
    {
        var s = new string((text ?? "").Where(c => !char.IsControl(c) && char.GetUnicodeCategory(c) is not (UnicodeCategory.Format or UnicodeCategory.LineSeparator or UnicodeCategory.ParagraphSeparator)).Take(40).ToArray()).Trim();
        return s.Length > 0 && char.IsHighSurrogate(s[^1]) ? s[..^1] : s;
    }

    /** Makes room on the network link: the one that's been here longest without being allowed has to go. */
    public bool DropStranger(string via)
    {
        var stranger = phones.Values.Where(p => p.Via == via && !p.Authed).OrderBy(p => p.Since).FirstOrDefault();
        if (stranger == null) return false;
        Remove(stranger);
        stranger.Close();
        return true;
    }

    private async Task CommandAsync(Phone phone, JsonElement msg)
    {
        int rid = Int(msg, "rid") ?? 0;
        if (!phone.Authed) { await SendJsonAsync(phone, new { t = "res", rid, error = "Click Allow on the laptop first." }); return; }
        string? error;
        try { error = await presenter.Run(Str(msg, "cmd") ?? "", Int(msg, "slide"), Str(msg, "source")); }
        catch (Exception e) { Log.Write("command failed: " + e); error = "That didn't work. Check the laptop's screen and try again."; }
        await SendJsonAsync(phone, new { t = "res", rid, error });
    }

    private async Task ThumbAsync(Phone phone, JsonElement msg)
    {
        if (!phone.Authed) return;
        int index = Int(msg, "slide") ?? -1;
        var key = Str(msg, "key") ?? "";
        var keyBytes = Encoding.UTF8.GetBytes(key);
        if (index < 0 || index > 0xFFFF || keyBytes.Length > 255) return;
        byte[]? jpeg = null;
        try { jpeg = await presenter.Thumb(index, key); }
        catch (Exception e) { Log.Write("slide picture failed: " + e.Message); }
        // No picture: answer with an empty one, so the phone shows the title instead of waiting.
        jpeg ??= Array.Empty<byte>();
        var payload = new byte[3 + keyBytes.Length + jpeg.Length];
        payload[0] = (byte)(index >> 8);
        payload[1] = (byte)index;
        payload[2] = (byte)keyBytes.Length;
        keyBytes.CopyTo(payload, 3);
        jpeg.CopyTo(payload, 3 + keyBytes.Length);
        await SendAsync(phone, KindPicture, payload);
    }

    // ---------------------------------------------------------------- the presenter decides

    /** The presenter clicked Allow or Block for a new phone. False when the phone was gone before it heard the answer. */
    public async Task<bool> DecideAsync(Phone phone, bool allow)
    {
        if (phone.Id == null) return false;
        var record = settings.Remember(phone.Id, phone.Name, phone.Device);
        bool before = record.Allowed;
        record.Bluetooth = !allow ? null : phone.Transcript == null ? true : record.Bluetooth ?? before;
        record.Allowed = allow;
        record.Blocked = !allow;
        string? key = null;
        if (!allow) record.LanKey = null;
        else if (phone.Transcript != null) record.LanKey = key = Convert.ToBase64String(RandomNumberGenerator.GetBytes(32));
        settings.Save();

        phone.Pending = false;
        phone.Authed = allow;
        phone.SentSlidesKey = null;
        if (allow) Replace(phone);
        else
            foreach (var other in phones.Values.Where(p => p != phone && p.Id == phone.Id).ToList())
            {
                // Blocked is blocked, whichever way the phone is connected.
                other.Authed = other.Pending = false;
                await SendAuthAsync(other, "denied");
            }
        Changed?.Invoke();
        bool heard = await SendAuthAsync(phone, allow ? "ok" : "denied", key: key);
        if (!heard && key != null)
        {
            // It never got its key, so it couldn't prove itself next time: as if it hadn't been answered.
            record.LanKey = null;
            record.Allowed = before;
            settings.Save();
        }
        phone.SentSlidesKey = null;
        if (allow && heard && presenter.Current != null) await SendViewAsync(phone, presenter.Current);
        return heard;
    }

    /** Forget a phone: it will have to be allowed again, over Bluetooth and over Wi-Fi. */
    public async Task ForgetAsync(string id)
    {
        settings.Forget(id); // the link key goes with the record
        foreach (var p in phones.Values.Where(p => p.Id == id).ToList())
        {
            p.Authed = false;
            p.Pending = true;
            await SendAuthAsync(p, "pending");
            ApprovalNeeded?.Invoke(p);
        }
        Changed?.Invoke();
    }

    // ---------------------------------------------------------------- talking to phones

    private Task<bool> SendAuthAsync(Phone phone, string state, string? key = null, string? proof = null)
    {
        var m = new Dictionary<string, object?>
        {
            ["t"] = "auth", ["state"] = state, ["laptop"] = settings.Name, ["color"] = settings.Color, ["pc"] = Environment.MachineName,
        };
        // Is it allowed the other way as well? Then the phone may switch to that by itself when this one drops.
        // Over Wi-Fi only after it has proved itself ("ok").
        var record = phone.Id == null ? null : settings.Phone(phone.Id);
        if (phone.Transcript == null) m["other"] = record is { Allowed: true, LanKey: not null };
        else if (state == "ok") m["other"] = record is { Allowed: true } && record.Bluetooth != false;
        if (key != null) m["key"] = key;
        if (proof != null) m["proof"] = proof;
        return SendJsonAsync(phone, m);
    }

    private Task BroadcastAsync(ViewSnapshot snap) =>
        Task.WhenAll(phones.Values.Where(p => p.Authed).Select(p => SendViewAsync(p, snap)).ToList());

    private static async Task SendViewAsync(Phone phone, ViewSnapshot snap)
    {
        var fields = new Dictionary<string, object?>(snap.Fields) { ["t"] = "view", ["now"] = Presenter.Now(), ["slidesKey"] = snap.SlidesKey };
        bool withSlides = phone.SentSlidesKey != snap.SlidesKey;
        if (withSlides)
        {
            fields["slides"] = snap.Slides;
            phone.SentSlidesKey = snap.SlidesKey;
        }
        bool sent = await SendAsync(phone, KindJson, JsonSerializer.SerializeToUtf8Bytes(fields, Json));
        if (!sent && withSlides) phone.SentSlidesKey = null; // it never got the slide list: send it next time
    }

    private static Task<bool> SendJsonAsync(Phone phone, object message) =>
        SendAsync(phone, KindJson, JsonSerializer.SerializeToUtf8Bytes(message, message.GetType(), Json));

    private static async Task<bool> SendAsync(Phone phone, byte kind, byte[] payload)
    {
        try { return await phone.Send(kind, payload); }
        catch (Exception e) { Log.Write($"-> {Short(phone)} send error: {e.Message}"); return false; }
    }

    // ---------------------------------------------------------------- helpers

    private static string Short(Phone phone) => $"{phone.Via} {(phone.Key.Length > 8 ? phone.Key[^8..] : phone.Key)}";

    private static string? Str(JsonElement o, string name) =>
        o.ValueKind == JsonValueKind.Object && o.TryGetProperty(name, out var v) && v.ValueKind == JsonValueKind.String ? v.GetString() : null;

    private static int? Int(JsonElement o, string name) =>
        o.ValueKind == JsonValueKind.Object && o.TryGetProperty(name, out var v) && v.ValueKind == JsonValueKind.Number && v.TryGetInt32(out var i) ? i : null;
}
