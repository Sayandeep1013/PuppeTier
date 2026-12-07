using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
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
    public DateTime LastSeen { get; set; }
}

/** Everything PuppeTier remembers, in %APPDATA%\PuppeTier\settings.json. */
public sealed class Settings
{
    public string Name { get; set; } = "";
    public string Color { get; set; } = "";
    public bool KeepInTray { get; set; } = true;
    public bool TrayTipShown { get; set; }
    public List<PhoneRecord> Phones { get; set; } = new();

    private static readonly object Gate = new();
    private static string Folder => Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), "PuppeTier");
    private static string FilePath => Path.Combine(Folder, "settings.json");

    public static Settings Load()
    {
        MoveFromOldName();
        Settings s;
        try { s = JsonSerializer.Deserialize<Settings>(File.ReadAllText(FilePath)) ?? new Settings(); }
        catch { s = new Settings(); }
        if (string.IsNullOrWhiteSpace(s.Name) || FriendlyName.ColorOf(s.Name) == null)
        {
            var n = FriendlyName.Random();
            s.Name = n.Text;
            s.Color = n.Hex;
            s.Save();
        }
        s.Color = FriendlyName.ColorOf(s.Name) ?? s.Color;
        return s;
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
                File.WriteAllText(FilePath, JsonSerializer.Serialize(this, new JsonSerializerOptions { WriteIndented = true }));
            }
            catch { /* settings are a convenience; never crash over them */ }
        }
    }

    public PhoneRecord? Phone(string id) { lock (Gate) return Phones.FirstOrDefault(p => p.Id == id); }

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
