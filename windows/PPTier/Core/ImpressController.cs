using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.Drawing.Imaging;
using System.IO;
using System.Linq;
using System.Reflection;
using System.Runtime.InteropServices;
using System.Security.Cryptography;
using System.Text;
using System.Threading;
using System.Threading.Tasks;

namespace PPTier.Core;

/**
 * Drives LibreOffice Impress (free, open source) the same way PowerPointController drives PowerPoint:
 * through LibreOffice's automation bridge ("com.sun.star.ServiceManager"), on one STA thread.
 * It only ever attaches to a LibreOffice that is already running; it never starts one.
 * The bridge doesn't describe its types, so C#'s `dynamic` can't call it: every call goes through
 * plain IDispatch by name (Call/Prop below).
 */
public sealed class ImpressController : ISlidesApp
{
    private readonly JobQueue queue = new("Impress");
    private object? manager;
    private bool pastEnd; // Next was pressed on the last slide: LibreOffice shows its "click to exit" screen

    public string AppName => "LibreOffice Impress";
    public bool Installed { get; }

    public ImpressController()
    {
        Installed = Type.GetTypeFromProgID("com.sun.star.ServiceManager") != null;
    }

    public Task<T> Invoke<T>(Func<T> work, bool canWait = false)
    {
        var tcs = new TaskCompletionSource<T>(TaskCreationOptions.RunContinuationsAsynchronously);
        queue.Add(() =>
        {
            try { tcs.SetResult(work()); }
            catch (Exception e) { manager = null; tcs.SetException(e); }
        }, canWait);
        return tcs.Task;
    }

    // ---------------------------------------------------------------- reading

    public PptState ReadState(string knownKey)
    {
        var s = new PptState { Installed = Installed };
        object? doc;
        try { doc = Document(); }
        catch { manager = null; return s; }
        if (doc == null) { s.Running = SlidesWindow() != IntPtr.Zero; return s; }
        s.Running = true;
        try
        {
            s.HasPresentation = true;
            object pages = Call(doc, "getDrawPages")!;
            s.Total = (int)Call(pages, "getCount")!;
            string url = (string?)Call(doc, "getURL") ?? "";
            s.Name = NameOf(doc, url);
            s.Key = KeyFor(doc, url, s.Total);

            object? ctrl = Controller(doc);
            if (ctrl != null)
            {
                s.InShow = true;
                int index = (int)Call(ctrl, "getCurrentSlideIndex")!;
                if (pastEnd && index >= 0 && !(bool)Call(ctrl, "isPaused")!) pastEnd = false; // someone went back on the laptop
                s.Ended = pastEnd || index < 0 || index >= s.Total;
                s.Slide = s.Ended ? s.Total : index + 1;
                s.Blank = !s.Ended && (bool)Call(ctrl, "isPaused")!; // the "click to exit" screen also counts as paused
                if (!s.Ended) s.Next = NextIndex(ctrl) + 1;
            }
            else
            {
                pastEnd = false;
                s.Slide = EditingSlide(doc);
            }

            if (s.Slide >= 1 && s.Slide <= s.Total) s.Notes = NotesOf(Call(pages, "getByIndex", s.Slide - 1)!);
            if (s.Key != knownKey)
            {
                s.Titles = new List<string>();
                s.Hidden = new List<bool>();
                for (int i = 0; i < s.Total; i++)
                {
                    object page = Call(pages, "getByIndex", i)!;
                    s.Titles.Add(TitleOf(page, i + 1));
                    s.Hidden.Add(IsHidden(page));
                }
            }
        }
        catch
        {
            // Impress is busy (a dialog is open, or it's loading). Report what we have, but not half a list of titles.
            s.Titles = null;
            s.Hidden = null;
        }
        return s;
    }

    private static bool IsHidden(object page)
    {
        try { return Call(page, "getPropertyValue", "Visible") is false; }
        catch { return false; }
    }

    /** The slide after this one in the show, from 0 (hidden ones are skipped); -1 when this is the last. */
    private static int NextIndex(object ctrl) => Convert.ToInt32(Call(ctrl, "getNextSlideIndex"));

    /** The open Impress presentation: the one in front if there is one, else the first. */
    private object? Document()
    {
        if (!Installed || !LibreOfficeRunning()) { manager = null; return null; }
        if (manager == null && !ReadyToAnswer()) return null;
        manager ??= Activator.CreateInstance(Type.GetTypeFromProgID("com.sun.star.ServiceManager")!);
        object desktop = Call(manager!, "createInstance", "com.sun.star.frame.Desktop")!;
        object? current = Call(desktop, "getCurrentComponent");
        if (IsImpress(current)) return current;
        object e = Call(Call(desktop, "getComponents")!, "createEnumeration")!;
        while ((bool)Call(e, "hasMoreElements")!)
        {
            object? c = Call(e, "nextElement");
            if (IsImpress(c)) return c;
        }
        return null;
    }

    private static bool IsImpress(object? c)
    {
        if (c == null) return false;
        try { return (bool)Call(c, "supportsService", "com.sun.star.presentation.PresentationDocument")!; }
        catch { return false; }
    }

    /** The running slideshow's controller, or null when it isn't presenting. */
    private static object? Controller(object doc)
    {
        object pres = Call(doc, "getPresentation")!;
        try { if (!(bool)Call(pres, "isRunning")!) return null; } catch { }
        return Call(pres, "getController");
    }

    private static bool LibreOfficeRunning()
    {
        foreach (var name in new[] { "soffice.bin", "soffice" })
        {
            var ps = Process.GetProcessesByName(name);
            bool any = ps.Length > 0;
            foreach (var p in ps) p.Dispose();
            if (any) return true;
        }
        return false;
    }

    private IntPtr readyWindow;
    private DateTime readySince;

    /**
     * Asked too early, Windows starts a second, invisible LibreOffice that stays in memory: while it's starting, closing,
     * or showing "Document Recovery". Its window opens just before it can answer, so that window has to have been there,
     * and not busy, for two seconds.
     */
    private bool ReadyToAnswer()
    {
        var window = SlidesWindow();
        if (window == IntPtr.Zero || SendMessageTimeout(window, 0, IntPtr.Zero, IntPtr.Zero, 2, 300, out _) == IntPtr.Zero)
        {
            readyWindow = IntPtr.Zero;
            return false;
        }
        if (window != readyWindow) (readyWindow, readySince) = (window, DateTime.UtcNow);
        return DateTime.UtcNow - readySince >= TimeSpan.FromSeconds(2);
    }

    /** An open Impress window ("Talk.pptx — LibreOffice Impress"), or zero. Pop-ups and the start-up picture don't count. */
    private static IntPtr SlidesWindow()
    {
        var found = IntPtr.Zero;
        var text = new StringBuilder(512);
        EnumWindows((h, _) =>
        {
            if (!IsWindowVisible(h) || GetClassName(h, text, text.Capacity) == 0 || text.ToString() != "SALFRAME") return true;
            if (GetWindowText(h, text, text.Capacity) == 0 || !text.ToString().Contains("Impress", StringComparison.OrdinalIgnoreCase)) return true;
            found = h;
            return false;
        }, IntPtr.Zero);
        return found;
    }

    private delegate bool WindowSeen(IntPtr window, IntPtr extra);
    [DllImport("user32.dll")] private static extern bool EnumWindows(WindowSeen seen, IntPtr extra);
    [DllImport("user32.dll")] private static extern bool IsWindowVisible(IntPtr window);
    [DllImport("user32.dll", CharSet = CharSet.Unicode)] private static extern int GetClassName(IntPtr window, StringBuilder text, int max);
    [DllImport("user32.dll", CharSet = CharSet.Unicode)] private static extern int GetWindowText(IntPtr window, StringBuilder text, int max);
    [DllImport("user32.dll")] private static extern IntPtr SendMessageTimeout(IntPtr window, uint msg, IntPtr a, IntPtr b, uint flags, uint ms, out IntPtr result);

    private static int EditingSlide(object doc)
    {
        try { return Convert.ToInt32(Call(Call(Call(doc, "getCurrentController")!, "getCurrentPage")!, "getPropertyValue", "Number")); }
        catch { return 1; }
    }

    private static string NameOf(object doc, string url)
    {
        try
        {
            if (!string.IsNullOrEmpty(url)) return Path.GetFileName(new Uri(url).LocalPath);
            string? title = (string?)Call(doc, "getTitle");
            if (!string.IsNullOrWhiteSpace(title)) return title;
        }
        catch { }
        return "Untitled presentation";
    }

    private static string TitleOf(object page, int index)
    {
        try
        {
            int n = (int)Call(page, "getCount")!;
            string? firstText = null;
            for (int i = 0; i < n; i++)
            {
                object sh = Call(page, "getByIndex", i)!;
                string type = (string?)Call(sh, "getShapeType") ?? "";
                string text = TextOf(sh);
                if (string.IsNullOrWhiteSpace(text)) continue;
                if (type == "com.sun.star.presentation.TitleTextShape") return Clean(text);
                firstText ??= text;
            }
            if (firstText != null) return Clean(firstText);
        }
        catch { }
        return $"Slide {index}";
    }

    private static string NotesOf(object page)
    {
        try
        {
            object notes = Call(page, "getNotesPage")!;
            int n = (int)Call(notes, "getCount")!;
            for (int i = 0; i < n; i++)
            {
                object sh = Call(notes, "getByIndex", i)!;
                if ((string?)Call(sh, "getShapeType") != "com.sun.star.presentation.NotesShape") continue;
                return TextOf(sh).Replace("\r\n", "\n").Replace('\r', '\n').Trim();
            }
        }
        catch { }
        return "";
    }

    private static string TextOf(object shape)
    {
        try { return (string?)Call(shape, "getString") ?? ""; }
        catch { return ""; } // pictures and slide previews have no text
    }

    private static string Clean(string s)
    {
        s = s.Replace('\r', ' ').Replace('\n', ' ').Replace('\v', ' ').Trim();
        return s.Length > 80 ? s[..80] + "…" : s;
    }

    private static string KeyFor(object doc, string url, int total)
    {
        string stamp = JobQueue.Stamp; // an unsaved deck, or unsaved changes: see PowerPointController.KeyFor
        try
        {
            if (!string.IsNullOrEmpty(url) && Call(doc, "isModified") is not true)
            {
                var path = new Uri(url).LocalPath;
                if (File.Exists(path)) stamp = File.GetLastWriteTimeUtc(path).Ticks.ToString();
            }
        }
        catch { }
        var hash = MD5.HashData(Encoding.UTF8.GetBytes($"impress|{url}|{total}|{stamp}"));
        return Convert.ToHexString(hash)[..12].ToLowerInvariant();
    }

    // ---------------------------------------------------------------- slide pictures

    public byte[]? Thumb(int index, string key)
    {
        if (!JobQueue.IsKey(key)) return null;
        var folder = Path.Combine(Path.GetTempPath(), "PuppeTier", "thumbs", key);
        var file = Path.Combine(folder, $"{index + 1}.jpg");
        if (File.Exists(file)) return File.ReadAllBytes(file);
        try
        {
            object? doc = Document();
            if (doc == null) return null;
            object pages = Call(doc, "getDrawPages")!;
            int total = (int)Call(pages, "getCount")!;
            if (KeyFor(doc, (string?)Call(doc, "getURL") ?? "", total) != key || index < 0 || index >= total) return null;

            Directory.CreateDirectory(folder);
            var full = Path.Combine(folder, $"{index + 1}.full.jpg");
            File.Delete(full);
            object filter = Call(manager!, "createInstance", "com.sun.star.drawing.GraphicExportFilter")!;
            Call(filter, "setSourceDocument", Call(pages, "getByIndex", index));
            Call(filter, "filter", (object)new object[] { Prop("URL", new Uri(full).AbsoluteUri), Prop("MediaType", "image/jpeg") });
            // While a slideshow runs, LibreOffice finishes writing the picture a moment after the call returns.
            if (!WaitForFile(full)) return null;
            Shrink(full, file, 320);
            File.Delete(full);
            return File.Exists(file) ? File.ReadAllBytes(file) : null;
        }
        catch { return null; }
    }

    private object Prop(string name, object value)
    {
        object p = Call(manager!, "Bridge_GetStruct", "com.sun.star.beans.PropertyValue")!;
        Set(p, "Name", name);
        Set(p, "Value", value);
        return p;
    }

    private static bool WaitForFile(string path)
    {
        long last = -1;
        for (int i = 0; i < 40; i++)
        {
            if (File.Exists(path))
            {
                long size = new FileInfo(path).Length;
                if (size > 0 && size == last) return true;
                last = size;
            }
            Thread.Sleep(100);
        }
        return File.Exists(path) && new FileInfo(path).Length > 0;
    }

    private static void Shrink(string from, string to, int width)
    {
        using var src = Image.FromFile(from);
        int height = Math.Max(1, (int)Math.Round((double)width * src.Height / src.Width));
        using var bmp = new Bitmap(width, height);
        using (var g = Graphics.FromImage(bmp))
        {
            g.Clear(Color.White);
            g.InterpolationMode = InterpolationMode.HighQualityBicubic;
            g.SmoothingMode = SmoothingMode.HighQuality;
            g.DrawImage(src, 0, 0, width, height);
        }
        var jpeg = ImageCodecInfo.GetImageEncoders().First(c => c.FormatID == ImageFormat.Jpeg.Guid);
        using var ps = new EncoderParameters(1);
        ps.Param[0] = new EncoderParameter(System.Drawing.Imaging.Encoder.Quality, 78L);
        bmp.Save(to, jpeg, ps);
    }

    // ---------------------------------------------------------------- commands

    public string? Command(string cmd, int? slide, Func<bool> wanted)
    {
        object? doc;
        try { doc = Document(); }
        catch { manager = null; return "LibreOffice isn't answering. Try again in a moment."; }
        if (doc == null) return "Open your presentation in LibreOffice Impress first.";
        try
        {
            object pres = Call(doc, "getPresentation")!;
            object? ctrl = Controller(doc);
            int total = (int)Call(Call(doc, "getDrawPages")!, "getCount")!;
            if (!wanted()) return null;
            bool wasPastEnd = pastEnd;
            pastEnd = false;

            switch (cmd)
            {
                case "start":
                    if (ctrl != null) { Call(ctrl, "gotoSlideIndex", 0); return null; }
                    StartAt(doc, pres, 1);
                    return null;
                case "startHere":
                    if (ctrl != null) return null;
                    StartAt(doc, pres, EditingSlide(doc));
                    return null;
                case "goto":
                    if (slide == null) return null;
                    if (ctrl == null) { StartAt(doc, pres, slide.Value + 1); return null; }
                    Call(ctrl, "gotoSlideIndex", Math.Clamp(slide.Value, 0, total - 1));
                    return null;
            }

            if (ctrl == null) return "Start the slideshow first (tap Start on the phone).";
            switch (cmd)
            {
                case "next":
                    if (wasPastEnd) { Call(pres, "end"); break; }
                    bool last = NextIndex(ctrl) < 0, wasPaused = (bool)Call(ctrl, "isPaused")!;
                    Call(ctrl, "gotoNextEffect");
                    // The last slide may still have animations to play. Only the "click to exit" screen counts as paused.
                    for (int i = 0; last && !wasPaused && !pastEnd && i < 6; i++)
                    {
                        Thread.Sleep(50);
                        pastEnd = (bool)Call(ctrl, "isPaused")!;
                    }
                    break;
                case "back": Call(ctrl, "gotoPreviousEffect"); break;
                case "reset": Call(ctrl, "gotoFirstSlide"); break;
                case "stop": Call(pres, "end"); break;
                case "blank":
                    if ((bool)Call(ctrl, "isPaused")!) Call(ctrl, "resume");
                    else Call(ctrl, "blankScreen", 0); // black
                    break;
            }
            return null;
        }
        catch
        {
            manager = null;
            return "LibreOffice is busy. Close any open dialog on the laptop and try again.";
        }
    }

    /** Starts the slideshow on a given slide (1-based), then puts the "start from" setting back. */
    private static void StartAt(object doc, object pres, int slide)
    {
        object pages = Call(doc, "getDrawPages")!;
        int total = (int)Call(pages, "getCount")!;
        slide = Math.Clamp(slide, 1, Math.Max(1, total));
        string first = slide <= 1 ? "" : (string?)Call(Call(pages, "getByIndex", slide - 1)!, "getName") ?? "";
        Call(pres, "setPropertyValue", "FirstPage", first);
        Call(pres, "start");
        if (first.Length > 0)
        {
            // The show reads FirstPage as it opens; give it a moment before clearing it again.
            for (int i = 0; i < 30 && Call(pres, "getController") == null; i++) Thread.Sleep(100);
            Call(pres, "setPropertyValue", "FirstPage", "");
        }
    }

    // ---------------------------------------------------------------- IDispatch by name

    private static object? Call(object target, string method, params object?[] args) =>
        target.GetType().InvokeMember(method, BindingFlags.InvokeMethod, null, target, args);

    private static void Set(object target, string property, object? value) =>
        target.GetType().InvokeMember(property, BindingFlags.SetProperty, null, target, new[] { value });
}
