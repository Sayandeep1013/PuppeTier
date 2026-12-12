using System;
using System.Collections.Concurrent;
using System.Diagnostics;
using System.Runtime.InteropServices;
using System.Text;
using System.Threading;

namespace PPTier.Core;

/** The window the presenter is working in (their slides), ignoring PuppeTier's own window. */
public sealed class ForegroundTracker
{
    public IntPtr Target { get; private set; }
    public string? App { get; private set; }
    public string? Title { get; private set; }
    public string? Process { get; private set; }
    public bool IsPowerPoint => string.Equals(Process, "POWERPNT", StringComparison.OrdinalIgnoreCase);

    private static readonly string[] Browsers = { "chrome", "msedge", "firefox", "zen", "brave", "opera", "vivaldi", "arc", "librewolf", "waterfox", "iexplore" };
    public bool IsBrowser => Process != null && Array.Exists(Browsers, b => string.Equals(b, Process, StringComparison.OrdinalIgnoreCase));

    // PDF viewers and slide apps that take the usual presentation keys.
    private static readonly string[] Viewers = { "Acrobat", "AcroRd32", "SumatraPDF", "FoxitPDFReader", "FoxitPhantomPDF", "PDFXEdit", "Canva", "Prezi", "Pitch" };
    /** The presenter is in a browser or PDF viewer, so they're probably presenting from there. */
    public bool IsPresentingElsewhere => IsBrowser || (Process != null && Array.Exists(Viewers, v => string.Equals(v, Process, StringComparison.OrdinalIgnoreCase)));

    /** Is the window in front this slides program? */
    public bool Is(string appName) => appName switch
    {
        "PowerPoint" => IsPowerPoint,
        "LibreOffice Impress" => string.Equals(Process, "soffice.bin", StringComparison.OrdinalIgnoreCase) || string.Equals(Process, "soffice", StringComparison.OrdinalIgnoreCase),
        _ => false,
    };

    private readonly ConcurrentDictionary<uint, (string process, string app)> names = new();
    private static readonly string[] ShellClasses = { "Shell_TrayWnd", "Shell_SecondaryTrayWnd", "Progman", "WorkerW", "NotifyIconOverflowWindow", "XamlExplorerHostIslandWindow" };

    public void Update()
    {
        if (Target != IntPtr.Zero && !IsWindow(Target)) { Target = IntPtr.Zero; App = Title = Process = null; }
        var h = GetForegroundWindow();
        if (h == IntPtr.Zero) return;
        GetWindowThreadProcessId(h, out uint pid);
        if (pid == (uint)Environment.ProcessId) { RefreshTitle(); return; }
        var cls = new StringBuilder(256);
        GetClassName(h, cls, cls.Capacity);
        if (Array.IndexOf(ShellClasses, cls.ToString()) >= 0) { RefreshTitle(); return; }

        var (process, app) = names.GetOrAdd(pid, Describe);
        Target = h;
        Process = process;
        App = app;
        Title = TextOf(h);
    }

    private void RefreshTitle() { if (Target != IntPtr.Zero) Title = TextOf(Target); }

    /** Before pressing keys: if PuppeTier's own window is in front, hand the focus back to the slides. */
    public void FocusTarget()
    {
        var h = GetForegroundWindow();
        GetWindowThreadProcessId(h, out uint pid);
        if (pid != (uint)Environment.ProcessId || Target == IntPtr.Zero || !IsWindow(Target)) return;
        if (IsIconic(Target)) ShowWindow(Target, 9); // SW_RESTORE
        SetForegroundWindow(Target);
        Thread.Sleep(90);
    }

    private static (string, string) Describe(uint pid)
    {
        try
        {
            using var p = System.Diagnostics.Process.GetProcessById((int)pid);
            string name = p.ProcessName;
            string app = name;
            try
            {
                var d = p.MainModule?.FileVersionInfo.FileDescription;
                if (!string.IsNullOrWhiteSpace(d)) app = d!;
            }
            catch { }
            return (name, app);
        }
        catch { return ("", "an app"); }
    }

    private static string TextOf(IntPtr h)
    {
        var sb = new StringBuilder(512);
        GetWindowText(h, sb, sb.Capacity);
        return sb.ToString();
    }

    [DllImport("user32.dll")] private static extern IntPtr GetForegroundWindow();
    [DllImport("user32.dll")] private static extern uint GetWindowThreadProcessId(IntPtr hWnd, out uint pid);
    [DllImport("user32.dll", CharSet = CharSet.Unicode)] private static extern int GetWindowText(IntPtr hWnd, StringBuilder text, int max);
    [DllImport("user32.dll", CharSet = CharSet.Unicode)] private static extern int GetClassName(IntPtr hWnd, StringBuilder text, int max);
    [DllImport("user32.dll")] private static extern bool IsWindow(IntPtr hWnd);
    [DllImport("user32.dll")] private static extern bool IsIconic(IntPtr hWnd);
    [DllImport("user32.dll")] private static extern bool ShowWindow(IntPtr hWnd, int cmd);
    [DllImport("user32.dll")] private static extern bool SetForegroundWindow(IntPtr hWnd);
}

/** The laptop's screen as a whole. */
internal static class Screens
{
    /** Something fills a screen: a slideshow in a browser or PDF viewer, most likely. */
    public static bool FullScreen => SHQueryUserNotificationState(out int state) == 0 && state is (2 or 3 or 4); // busy, Direct3D, presentation mode

    /** While a phone is connected the laptop doesn't doze off mid-talk. Call it from the window's thread: Windows ties it to that. */
    public static void KeepAwake(bool on)
    {
        if (on == awake) return;
        awake = on;
        SetThreadExecutionState(0x80000000u | (on ? 0x3u : 0u)); // until changed: system and display
    }

    private static bool awake;

    [DllImport("shell32.dll")] private static extern int SHQueryUserNotificationState(out int state);
    [DllImport("kernel32.dll")] private static extern uint SetThreadExecutionState(uint flags);
}

/** Presses keys in whatever window is in front: works for Google Slides, PDFs, Canva, Keynote on the web… */
public static class KeyPresser
{
    public const byte Right = 0x27, Left = 0x25, Home = 0x24, B = 0x42, F5 = 0x74, Esc = 0x1B, Enter = 0x0D, Shift = 0x10;

    public static void Tap(byte vk, bool shift = false)
    {
        bool extended = vk is Right or Left or Home;
        if (shift) Key(Shift, false, false);
        Key(vk, extended, false);
        Thread.Sleep(12);
        Key(vk, extended, true);
        if (shift) Key(Shift, false, true);
    }

    public static void Digits(int number)
    {
        foreach (var c in number.ToString()) { Tap((byte)c); Thread.Sleep(8); }
        Tap(Enter);
    }

    private static void Key(byte vk, bool extended, bool up)
    {
        uint flags = (extended ? 1u : 0u) | (up ? 2u : 0u);
        keybd_event(vk, (byte)MapVirtualKey(vk, 0), flags, UIntPtr.Zero);
    }

    [DllImport("user32.dll")] private static extern void keybd_event(byte vk, byte scan, uint flags, UIntPtr extra);
    [DllImport("user32.dll")] private static extern uint MapVirtualKey(uint code, uint mapType);
}
