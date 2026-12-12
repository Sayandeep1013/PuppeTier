using System;
using System.Collections.Concurrent;
using System.Collections.Generic;
using System.IO;
using System.Runtime.InteropServices;
using System.Security.Cryptography;
using System.Text;
using System.Threading;
using System.Threading.Tasks;

namespace PPTier.Core;

public sealed class PptState
{
    public bool Installed;
    public bool Running;
    public bool HasPresentation;
    public bool InShow;
    public bool Ended;
    /** PowerPoint only: the file is open read-only ("Protected View"), where it can't be controlled. */
    public bool ProtectedView;
    /** It stopped answering, usually because it shows a pop-up. */
    public bool Stuck;
    public string? Name;
    public string Key = "";
    public int Total;
    public int Slide;
    public int ClickIndex;
    public int ClickCount;
    public bool Blank;
    public string Notes = "";
    /** Only filled when the deck changed since the caller's last known key. */
    public List<string>? Titles;
}

/** One STA thread with a queue: Office and LibreOffice want all their calls from the same thread. */
internal sealed class JobQueue
{
    /** Different every time PuppeTier starts. */
    public static readonly string ThisRun = Guid.NewGuid().ToString("N");

    private readonly BlockingCollection<Action>[] queues = { new(), new() };

    public JobQueue(string name)
    {
        var t = new Thread(() =>
        {
            while (true)
            {
                // Takes from the first queue that has something, so presses never wait behind a row of slide pictures.
                BlockingCollection<Action>.TakeFromAny(queues, out var job);
                job?.Invoke();
            }
        })
        {
            IsBackground = true,
            Name = name,
        };
        t.SetApartmentState(ApartmentState.STA);
        t.Start();
    }

    public void Add(Action job, bool canWait) => queues[canWait ? 1 : 0].Add(job);
}

/** A slideshow program the laptop app can drive directly: PowerPoint or LibreOffice Impress. */
public interface ISlidesApp
{
    string AppName { get; }
    bool Installed { get; }
    /** Runs `work` on the app's own thread. Things that can wait (slide pictures) let presses go first. */
    Task<T> Invoke<T>(Func<T> work, bool canWait = false);
    PptState ReadState(string knownKey);
    byte[]? Thumb(int index, string key);
    string? Command(string cmd, int? slide);
}

/**
 * Drives the PowerPoint that's already open on the laptop, through its automation interface.
 * All calls run on one STA thread, the way Office expects to be talked to.
 */
public sealed class PowerPointController : ISlidesApp
{
    public string AppName => "PowerPoint";
    private readonly JobQueue queue = new("PowerPoint");
    public bool Installed { get; }

    public PowerPointController()
    {
        Installed = CLSIDFromProgID("PowerPoint.Application", out _) == 0;
    }

    public Task<T> Invoke<T>(Func<T> work, bool canWait = false)
    {
        var tcs = new TaskCompletionSource<T>(TaskCreationOptions.RunContinuationsAsynchronously);
        queue.Add(() =>
        {
            try { tcs.SetResult(work()); }
            catch (Exception e) { tcs.SetException(e); }
            finally { LetGo(); }
        }, canWait);
        return tcs.Task;
    }

    private bool holding;       // PowerPoint's objects were used since the last tidy-up
    private Thread? tidying;

    /**
     * Lets go of PowerPoint's objects right away, so closing PowerPoint really closes it. Never waits long:
     * a LibreOffice that's stuck on a pop-up holds up every object in this app, and that isn't PowerPoint's problem.
     */
    private void LetGo()
    {
        if (!holding || tidying is { IsAlive: true }) return;
        holding = false;
        GC.Collect();
        tidying = new Thread(GC.WaitForPendingFinalizers) { IsBackground = true, Name = "PowerPoint tidy-up" };
        tidying.Start();
        tidying.Join(500); // keeps answering PowerPoint while it waits
    }

    // ---------------------------------------------------------------- reading

    public PptState ReadState(string knownKey)
    {
        var s = new PptState { Installed = Installed };
        dynamic? app = Use();
        if (app == null) return s;
        s.Running = true;
        try
        {
            if ((int)app.Presentations.Count == 0)
            {
                // Files from email or the web open in Protected View first. They don't count as open presentations.
                s.ProtectedView = (int)app.ProtectedViewWindows.Count > 0;
                return s;
            }
            s.HasPresentation = true;
            dynamic pres;
            dynamic? view = null;
            if ((int)app.SlideShowWindows.Count > 0)
            {
                dynamic win = app.SlideShowWindows.Item(1);
                view = win.View;
                pres = win.Presentation;
                s.InShow = true;
            }
            else
            {
                pres = app.ActivePresentation;
            }
            string fullName = pres.FullName;
            s.Name = pres.Name;
            s.Total = pres.Slides.Count;
            s.Key = KeyFor(fullName, s.Total);

            if (view != null)
            {
                int state = view.State;
                s.Blank = state == 3 || state == 4; // black or white screen
                s.Ended = state == 5;
                if (s.Ended) s.Slide = s.Total;
                else
                {
                    s.Slide = view.Slide.SlideIndex;
                    s.ClickIndex = view.GetClickIndex();
                    s.ClickCount = view.GetClickCount();
                }
            }
            else
            {
                s.Slide = EditingSlide(app);
            }

            if (s.Slide >= 1 && s.Slide <= s.Total) s.Notes = NotesOf(pres.Slides.Item(s.Slide));
            if (s.Key != knownKey)
            {
                s.Titles = new List<string>();
                for (int i = 1; i <= s.Total; i++) s.Titles.Add(TitleOf(pres.Slides.Item(i), i));
            }
        }
        catch
        {
            // PowerPoint is busy (a dialog is open, or it's mid-edit). Report what we have.
        }
        return s;
    }

    private static int EditingSlide(dynamic app)
    {
        try { return (int)app.ActiveWindow.View.Slide.SlideIndex; }
        catch { return 1; }
    }

    private static string TitleOf(dynamic slide, int index)
    {
        try
        {
            dynamic shapes = slide.Shapes;
            if ((int)shapes.HasTitle != 0)
            {
                string t = shapes.Title.TextFrame.TextRange.Text;
                if (!string.IsNullOrWhiteSpace(t)) return Clean(t);
            }
            int n = shapes.Count;
            for (int i = 1; i <= n; i++)
            {
                dynamic sh = shapes.Item(i);
                if ((int)sh.HasTextFrame == 0) continue;
                string t = sh.TextFrame.TextRange.Text;
                if (!string.IsNullOrWhiteSpace(t)) return Clean(t);
            }
        }
        catch { }
        return $"Slide {index}";
    }

    private static string NotesOf(dynamic slide)
    {
        try
        {
            dynamic shapes = slide.NotesPage.Shapes;
            int n = shapes.Count;
            for (int i = 1; i <= n; i++)
            {
                dynamic sh = shapes.Item(i);
                if ((int)sh.Type != 14) continue;                    // msoPlaceholder
                if ((int)sh.PlaceholderFormat.Type != 2) continue;   // ppPlaceholderBody: the notes text
                if ((int)sh.HasTextFrame == 0) continue;
                string t = sh.TextFrame.TextRange.Text;
                return t.Replace("\r", "\n").Trim();
            }
        }
        catch { }
        return "";
    }

    private static string Clean(string s)
    {
        s = s.Replace('\r', ' ').Replace('\n', ' ').Replace('\v', ' ').Trim();
        return s.Length > 80 ? s[..80] + "…" : s;
    }

    private static string KeyFor(string fullName, int total)
    {
        // Unsaved and OneDrive decks have no file time. "Presentation1" today isn't last week's "Presentation1",
        // so their pictures are only reused while PuppeTier keeps running.
        string stamp = JobQueue.ThisRun;
        try { if (File.Exists(fullName)) stamp = File.GetLastWriteTimeUtc(fullName).Ticks.ToString(); } catch { }
        var hash = MD5.HashData(Encoding.UTF8.GetBytes($"{fullName}|{total}|{stamp}"));
        return Convert.ToHexString(hash)[..12].ToLowerInvariant();
    }

    // ---------------------------------------------------------------- slide pictures

    public byte[]? Thumb(int index, string key)
    {
        var folder = Path.Combine(Path.GetTempPath(), "PuppeTier", "thumbs", key);
        var file = Path.Combine(folder, $"{index + 1}.jpg");
        if (File.Exists(file)) return File.ReadAllBytes(file);
        dynamic? app = Use();
        if (app == null) return null;
        try
        {
            if ((int)app.Presentations.Count == 0) return null;
            dynamic pres = (int)app.SlideShowWindows.Count > 0 ? app.SlideShowWindows.Item(1).Presentation : app.ActivePresentation;
            int total = pres.Slides.Count;
            if (KeyFor((string)pres.FullName, total) != key || index < 0 || index >= total) return null;
            double w = pres.PageSetup.SlideWidth, h = pres.PageSetup.SlideHeight;
            Directory.CreateDirectory(folder);
            pres.Slides.Item(index + 1).Export(file, "JPG", 320, (int)Math.Round(320 * h / w));
            return File.Exists(file) ? File.ReadAllBytes(file) : null;
        }
        catch { return null; }
    }

    // ---------------------------------------------------------------- commands

    /** Runs one presenter command. Returns null on success, or a short message for the phone. */
    public string? Command(string cmd, int? slide)
    {
        dynamic? app = Use();
        if (app == null) return "Open PowerPoint and your presentation on the laptop first.";
        try
        {
            if ((int)app.Presentations.Count == 0)
                return (int)app.ProtectedViewWindows.Count > 0 ? "Click Enable Editing in PowerPoint on the laptop first." : "Open your presentation in PowerPoint first.";
            bool inShow = (int)app.SlideShowWindows.Count > 0;
            dynamic? view = inShow ? app.SlideShowWindows.Item(1).View : null;

            switch (cmd)
            {
                case "start":
                    if (view != null) { view.GotoSlide(1); return null; }
                    RunShow(app, 1);
                    return null;
                case "startHere":
                    if (view != null) return null;
                    RunShow(app, EditingSlide(app));
                    return null;
                case "goto":
                    if (slide == null) return null;
                    if (view == null) { RunShow(app, slide.Value + 1); return null; }
                    view.GotoSlide(slide.Value + 1);
                    return null;
            }

            if (view == null) return "Start the slideshow first (tap Start on the phone).";
            switch (cmd)
            {
                case "next": view.Next(); break;
                case "back": view.Previous(); break;
                case "reset": view.GotoSlide(1); break;
                case "stop": view.Exit(); break;
                case "blank":
                    int state = view.State;
                    view.State = state == 3 ? 1 : 3;
                    break;
            }
            return null;
        }
        catch (COMException)
        {
            return "PowerPoint is busy. Close any open dialog on the laptop and try again.";
        }
    }

    /**
     * Starts the whole show, then goes to `fromSlide`. (A show limited to "from slide 5" couldn't go back to slide 4.)
     * The deck's own slide show settings are put back, so F5 on the laptop and "Save changes?" behave as before.
     */
    private static void RunShow(dynamic app, int fromSlide)
    {
        dynamic pres = app.ActivePresentation;
        dynamic settings = pres.SlideShowSettings;
        int total = pres.Slides.Count;
        int range = settings.RangeType;
        int saved = (int)pres.Saved;
        dynamic window;
        try
        {
            if (range != 1) settings.RangeType = 1; // ppShowAll
            window = settings.Run();
        }
        finally
        {
            try
            {
                if (range != 1) settings.RangeType = range;
                pres.Saved = saved;
            }
            catch { }
        }
        if (fromSlide <= 1) return;
        for (int attempt = 0; ; attempt++)
        {
            try { window.View.GotoSlide(Math.Clamp(fromSlide, 1, total)); return; }
            catch (COMException) when (attempt < 10) { Thread.Sleep(100); } // the show is still opening
        }
    }

    // ---------------------------------------------------------------- COM plumbing

    private object? Use()
    {
        var app = Active();
        if (app != null) holding = true;
        return app;
    }

    private static object? Active()
    {
        if (CLSIDFromProgID("PowerPoint.Application", out var clsid) != 0) return null;
        return GetActiveObject(ref clsid, IntPtr.Zero, out var obj) == 0 ? obj : null;
    }

    [DllImport("ole32.dll", CharSet = CharSet.Unicode)]
    private static extern int CLSIDFromProgID(string progId, out Guid clsid);

    [DllImport("oleaut32.dll")]
    private static extern int GetActiveObject(ref Guid rclsid, IntPtr reserved, [MarshalAs(UnmanagedType.IUnknown)] out object? ppunk);
}
