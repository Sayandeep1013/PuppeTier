using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;
using Microsoft.Win32;

namespace PPTier.Core;

public sealed class PhoneRecord
{
    public string Id { get; set; } = "";
    public string Name { get; set; } = "";
    public string Device { get; set; } = "";
    public bool Allowed { get; set; }
    public bool Blocked { get; set; }
    /** Allowed over Bluetooth, which can't prove who's calling: being allowed over Wi-Fi doesn't count there. Null: from before Wi-Fi existed, so it was. */
    public bool? Bluetooth { get; set; }
    public DateTime LastSeen { get; set; }
    /** The secret this phone and laptop share for the Wi-Fi link (base64). Null until it's allowed over Wi-Fi. */
    public string? LanKey { get; set; }
}

/** Everything PuppeTier remembers, in %APPDATA%\PuppeTier\settings.json. */
public sealed class Settings
{
    public string Name { get; set; } = "";
    public string Color { get; set; } = "";
    /** How phones on the network tell this laptop apart from others. Made once. */
    public string LaptopId { get; set; } = "";
    /** Reachable over Wi-Fi, hotspot or USB cable too, not only Bluetooth. */
    public bool Lan { get; set; } = true;
    public bool KeepInTray { get; set; } = true;
    public bool TrayTipShown { get; set; }
    public List<PhoneRecord> Phones { get; set; } = new();

    private static readonly object Gate = new();
    /** For testing: PUPPETIER_DATA keeps a test copy's settings and log away from the real ones. */
    internal static readonly string? TestFolder = Environment.GetEnvironmentVariable("PUPPETIER_DATA") is { Length: > 0 } f ? f : null;
    private static string Folder => TestFolder ?? Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), "PuppeTier");
    private static string FilePath => Path.Combine(Folder, "settings.json");

    public static Settings Load()
    {
        if (TestFolder == null) { MoveFromOldName(); FollowMovedApp(); }
        var s = Read();
        if (string.IsNullOrWhiteSpace(s.Name) || FriendlyName.ColorOf(s.Name) == null)
        {
            var n = FriendlyName.Random();
            s.Name = n.Text;
            s.Color = n.Hex;
            s.Save();
        }
        s.Color = FriendlyName.ColorOf(s.Name) ?? s.Color;
        if (s.LaptopId.Length != 16)
        {
            s.LaptopId = Convert.ToHexString(RandomNumberGenerator.GetBytes(8)).ToLowerInvariant();
            s.Save();
        }
        return s;
    }

    private static Settings Read()
    {
        for (int attempt = 0; File.Exists(FilePath); attempt++)
        {
            try { return JsonSerializer.Deserialize<Settings>(File.ReadAllText(FilePath)) ?? new Settings(); }
            catch (Exception e)
            {
                // Another program (a virus scanner, a backup) may hold it for a moment.
                if (attempt < 5 && e is IOException) { System.Threading.Thread.Sleep(200); continue; }
                Log.Write("settings: couldn't read them, starting fresh: " + e.Message);
                try { File.Copy(FilePath, FilePath + ".bad", overwrite: true); } catch { }
                break;
            }
        }
        return new Settings();
    }

    /** "Start with Windows" remembers where PuppeTier.exe was. If it was moved, point to where it is now. */
    private static void FollowMovedApp()
    {
        try
        {
            using var k = Registry.CurrentUser.OpenSubKey(RunKey, true);
            if (k?.GetValue("PuppeTier") is not string run || Environment.ProcessPath == null) return;
            var registered = run.StartsWith('"') ? run.Split('"')[1] : run.Split(" --")[0];
            // Only when the old file is gone: a second copy run once from Downloads shouldn't take over.
            if (string.Equals(registered, Environment.ProcessPath, StringComparison.OrdinalIgnoreCase) || File.Exists(registered)) return;
            k.SetValue("PuppeTier", $"\"{Environment.ProcessPath}\" --tray");
            Log.Write("start with Windows: PuppeTier was moved, updated its place");
        }
        catch (Exception e) { Log.Write("start with Windows: couldn't check: " + e.Message); }
    }

    /** The app used to be called PPTier: keep its name and its allowed phones. */
    private static void MoveFromOldName()
    {
        try
        {
            var old = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), "PPTier", "settings.json");
            if (!File.Exists(FilePath) && File.Exists(old))
            {
                Directory.CreateDirectory(Folder);
                File.Copy(old, FilePath);
            }
            using var k = Registry.CurrentUser.OpenSubKey(RunKey, true);
            if (k?.GetValue("PPTier") is string)
            {
                k.DeleteValue("PPTier", false);
                k.SetValue("PuppeTier", $"\"{Environment.ProcessPath}\" --tray");
            }
        }
        catch { }
    }

    public void Save()
    {
        lock (Gate)
        {
            try
            {
                Directory.CreateDirectory(Folder);
                // Write next to it, then swap: a crash or power cut never leaves half a file (and forgotten phones).
                var draft = FilePath + ".new";
                using (var file = File.Create(draft))
                {
                    JsonSerializer.Serialize(file, this, new JsonSerializerOptions { WriteIndented = true });
                    file.Flush(flushToDisk: true);
                }
                File.Move(draft, FilePath, overwrite: true);
            }
            catch { /* settings are a convenience; never crash over them */ }
        }
    }

    /** A copy of the list, safe to walk through while phones come and go. */
    public List<PhoneRecord> KnownPhones() { lock (Gate) return Phones.ToList(); }

    public PhoneRecord? Phone(string id) { lock (Gate) return Phones.FirstOrDefault(p => p.Id == id); }

    /** What a phone calls itself over Wi-Fi: made from its real id, which only Bluetooth phones nearby get to say. */
    public string NetworkIdOf(string id) =>
        Convert.ToHexString(SHA256.HashData(Encoding.UTF8.GetBytes($"puppetier-phone|{id}|{LaptopId}")))[..32].ToLowerInvariant();

    /** A phone known only from Wi-Fi said its real id over Bluetooth: one phone, one record. */
    public bool Rename(string from, string to)
    {
        lock (Gate)
        {
            var p = Phones.FirstOrDefault(x => x.Id == from);
            if (p == null || Phones.Any(x => x.Id == to)) return false;
            p.Id = to;
            return true;
        }
    }

    public PhoneRecord Remember(string id, string name, string device)
    {
        lock (Gate)
        {
            var p = Phones.FirstOrDefault(x => x.Id == id);
            if (p == null) { p = new PhoneRecord { Id = id }; Phones.Add(p); }
            p.Name = name; p.Device = device; p.LastSeen = DateTime.Now;
            return p;
        }
    }

    public void Forget(string id) { lock (Gate) Phones.RemoveAll(p => p.Id == id); Save(); }

    // ---------------------------------------------------------------- start with Windows

    private const string RunKey = @"Software\Microsoft\Windows\CurrentVersion\Run";

    public static bool StartsWithWindows
    {
        get
        {
            using var k = Registry.CurrentUser.OpenSubKey(RunKey);
            return k?.GetValue("PuppeTier") is string;
        }
        set
        {
            using var k = Registry.CurrentUser.CreateSubKey(RunKey);
            if (value) k.SetValue("PuppeTier", $"\"{Environment.ProcessPath}\" --tray");
            else k.DeleteValue("PuppeTier", false);
        }
    }
}
