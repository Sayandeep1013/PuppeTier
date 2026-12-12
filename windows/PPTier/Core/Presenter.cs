using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Text.Json;
using System.Threading;
using System.Threading.Tasks;

namespace PPTier.Core;

/** What the phone shows. `Slides` travels only when `SlidesKey` changes, to keep Bluetooth traffic small. */
public sealed class ViewSnapshot
{
    public required Dictionary<string, object?> Fields { get; init; }
    public required List<Dictionary<string, object?>> Slides { get; init; }
    public required string SlidesKey { get; init; }
    public required string Signature { get; init; }
}

/**
 * The brain of the laptop app: watches PowerPoint and the window in front, decides what the phone controls,
 * and runs the phone's commands.
 *  - PowerPoint or LibreOffice Impress open → full control (slides, notes, pictures, steps).
 *  - Anything else → presentation keys sent to the window in front.
 * The phone can also pin a choice ("slides app" or "keys") when both make sense.
 */
public sealed class Presenter
{
    private readonly ISlidesApp[] apps = { new PowerPointController(), new ImpressController() };
    public readonly ForegroundTracker Foreground = new();

    private ISlidesApp deck;
    private PptState state = new();
    private readonly Dictionary<ISlidesApp, (string key, List<string> titles, List<bool> hidden)> known = new();
    private List<string> titles = new();
    private List<bool> hidden = new();
    private string titlesKey = "";
    private string pin = "auto"; // "auto", "slides" or "keys": set from the phone
    private long? startedAt;
    private bool showing;       // a slideshow is on the big screen (as far as the talk timer is concerned)
    private bool endExpected;   // the phone just ended it
    private int missed;         // looks in a row without a slideshow
    private bool keysBlank;
    private readonly SemaphoreSlim refreshing = new(1, 1);

    public Presenter() { deck = apps[0]; }

    public string Source { get; private set; } = "keys";
    public ViewSnapshot? Current { get; private set; }
    /** A slideshow runs in PowerPoint or Impress right now: the audience sees this screen. */
    public bool InShow => state.InShow && !state.Ended;
    public event Action<ViewSnapshot>? Changed;

    /** A file waits behind PowerPoint's Enable Editing button, and the presenter isn't busy in a browser or PDF. */
    private bool NeedsEditing => state.ProtectedView && !Foreground.IsPresentingElsewhere;

    /** The slides program shows a pop-up and waits for a click. */
    private bool IsStuck => state.Stuck && !Foreground.IsPresentingElsewhere;

    /** For the phone: why there are no pictures and notes although a deck is open. */
    private string Note =>
        IsStuck ? $"{deck.AppName} isn't answering. Close any pop-up it shows on the laptop to see pictures and notes here."
        : Foreground.Is("LibreOffice Impress") && !apps[1].Installed
            ? "This LibreOffice is a portable or Store version, which only takes Next and Back. The normal one from libreoffice.org also sends pictures and notes."
        : NeedsEditing ? "PowerPoint opened this file in Protected View. Click Enable Editing on the laptop to see pictures and notes here."
        : "";

    /** One line for the laptop window. */
    public string StatusText
    {
        get
        {
            if (Source == "ppt")
            {
                if (!state.HasPresentation) return $"{deck.AppName} · open a presentation";
                if (!state.InShow) return $"{deck.AppName} · {state.Name} · not presenting yet";
                if (state.Ended) return $"{deck.AppName} · {state.Name} · slideshow ended";
                return $"{deck.AppName} · {state.Name} · slide {state.Slide} of {state.Total}";
            }
            if (IsStuck) return $"{deck.AppName} isn't answering: close its pop-up";
            if (NeedsEditing) return "PowerPoint · Protected View: click Enable Editing";
            return Foreground.Target == IntPtr.Zero
                ? "Waiting: click on your slides once"
                : $"Sending keys to {Foreground.App}";
        }
    }

    public void Start() => Task.Run(async () =>
    {
        TidyPictures();
        while (true)
        {
            try { await Refresh(); } catch { }
            await Task.Delay(700);
        }
    });

    /** Slide pictures nobody looked at for two weeks. */
    private static void TidyPictures()
    {
        try
        {
            var folder = new DirectoryInfo(Path.Combine(Path.GetTempPath(), "PuppeTier", "thumbs"));
            if (!folder.Exists) return;
            foreach (var deckFolder in folder.GetDirectories())
                if (deckFolder.LastWriteTimeUtc < DateTime.UtcNow.AddDays(-14)) deckFolder.Delete(true);
        }
        catch { }
    }

    public async Task Refresh()
    {
        await refreshing.WaitAsync();
        try
        {
            Foreground.Update();
            var states = await Task.WhenAll(apps.Select(ReadAsync));
            for (int i = 0; i < apps.Length; i++)
                if (states[i].Titles != null) known[apps[i]] = (states[i].Key, states[i].Titles!, states[i].Hidden ?? new());

            (Source, deck, state) = ChooseSource(states);
            (titlesKey, titles, hidden) = known.TryGetValue(deck, out var t) && t.key == state.Key ? t : ("", new List<string>(), new List<bool>());
            WatchShow();
            var snap = Build();
            if (snap.Signature != Current?.Signature)
            {
                Current = snap;
                Changed?.Invoke(snap);
            }
        }
        finally { refreshing.Release(); }
    }

    /** One look at a slides program, and what it said last time. */
    private sealed class Look
    {
        public Task<PptState?>? Asking; // null: it was busy
        public DateTime Since;
        public bool Busy; // it answered "not now" last time
        public PptState Last = new();
    }

    private readonly Dictionary<ISlidesApp, Look> looks = new();

    /**
     * Asks a slides program what it's doing, without ever waiting long for it. An open pop-up ("Recover documents?",
     * "Save changes?") makes it stop answering, and that mustn't freeze the remote: NEXT still has to work elsewhere.
     */
    private async Task<PptState> ReadAsync(ISlidesApp app)
    {
        if (!looks.TryGetValue(app, out var look)) looks[app] = look = new Look();
        bool first = look.Asking == null;
        if (look.Asking == null)
        {
            string knownKey = known.TryGetValue(app, out var k) ? k.key : "";
            if (!look.Busy) look.Since = DateTime.UtcNow;
            look.Asking = app.Invoke(() => app.ReadState(knownKey)).ContinueWith(t =>
                t.IsCompletedSuccessfully ? t.Result : t.Exception?.GetBaseException() is BusyException ? null : new PptState());
        }
        if (await Task.WhenAny(look.Asking, Task.Delay(first ? 1200 : 50)) == look.Asking)
        {
            var now = await look.Asking;
            look.Asking = null;
            look.Busy = now == null;
            if (now != null) return look.Last = now;
        }
        // Briefly busy (drawing a slide picture): nothing has changed as far as we know. Busy for long: it's stuck on something.
        if (DateTime.UtcNow - look.Since < TimeSpan.FromSeconds(8)) return look.Last;
        return look.Last = new PptState { Installed = true, Running = true, Stuck = true };
    }

    /** Runs a press in the slides program. If that can't start within 5 seconds it's dropped, so it doesn't fire much later. */
    private static async Task<string?> PressAsync(ISlidesApp app, string cmd, int? slide)
    {
        int stage = 0; // 0 waiting, 1 running, 2 given up
        var press = app.Invoke(() => Interlocked.CompareExchange(ref stage, 1, 0) == 0 ? app.Command(cmd, slide, () => Volatile.Read(ref stage) == 1) : null);
        if (await Task.WhenAny(press, Task.Delay(5000)) == press) return await press;
        // A big deck can take a while to open its slideshow; the phone sees it when it's there.
        if (cmd is "start" or "startHere" or "goto" && Volatile.Read(ref stage) == 1) return null;
        Interlocked.Exchange(ref stage, 2);
        return $"{app.AppName} isn't answering. Close any pop-up it shows on the laptop, then try again.";
    }

    /**
     * The talk timer follows the slideshow, whether it was started from the phone or on the laptop:
     * a show that begins on slide 1 is a new talk (0:00), one that begins later carries on with a running timer.
     */
    private void WatchShow()
    {
        if (state.InShow)
        {
            missed = 0;
            if (showing || state.Ended || state.Slide < 1) return;
            showing = true;
            endExpected = false;
            JobQueue.NewShow();
            if (state.Slide == 1) startedAt = Now();
            else startedAt ??= Now();
        }
        else if (showing && (endExpected || ++missed >= 3)) // once may just be PowerPoint being busy
        {
            showing = endExpected = false;
            missed = 0;
        }
    }

    private (string, ISlidesApp, PptState) ChooseSource(PptState[] states)
    {
        // The slides program to drive: one that's presenting, else one the presenter is looking at, else any with a deck open.
        int pick = Array.FindIndex(states, s => s.InShow);
        for (int i = 0; pick < 0 && i < states.Length; i++)
            if (states[i].HasPresentation && Foreground.Is(apps[i].AppName)) pick = i;
        if (pick < 0) pick = Array.FindIndex(states, s => s.HasPresentation);
        if (pick < 0) pick = Array.FindIndex(states, s => s.Stuck);
        if (pick < 0) pick = Array.FindIndex(states, s => s.Running);
        var app = pick >= 0 ? apps[pick] : apps[0];
        var s = pick >= 0 ? states[pick] : new PptState { Installed = apps.Any(a => a.Installed) };

        if (!s.HasPresentation) return ("keys", app, s);
        if (pin == "slides") return ("ppt", app, s);
        if (pin == "keys" && Foreground.Target != IntPtr.Zero) return ("keys", app, s);
        if (s.InShow) return ("ppt", app, s);
        // A deck is open but not presenting. If the presenter is in a browser or PDF viewer, they're probably
        // presenting from there (Google Slides, Canva, a PDF): send keys. Anywhere else, drive the deck.
        return Foreground.IsPresentingElsewhere ? ("keys", app, s) : ("ppt", app, s);
    }

    // ---------------------------------------------------------------- commands from the phone

    public async Task<string?> Run(string cmd, int? slide, string? choice = null)
    {
        if (cmd == "timer") { startedAt = Now(); await Refresh(); return null; }
        if (cmd == "source")
        {
            pin = choice is "slides" or "ppt" ? "slides" : choice == "keys" ? "keys" : "auto";
            await Refresh();
            return null;
        }

        string? error;
        if (Source == "ppt")
        {
            var app = deck;
            bool ended = state.Ended;
            error = await PressAsync(app, cmd, slide);
            if (error == null && (cmd == "stop" || (cmd == "next" && ended))) endExpected = showing;
            if (error == null && cmd == "start" && ended) startedAt = Now(); // "Start" on the end screen: the talk again
        }
        else
        {
            error = await Task.Run(() => Keys(cmd, slide));
            // Nothing tells us when a browser or PDF show begins, so the first press starts the timer.
            if (error == null && cmd == "start") startedAt = Now();
            else if (error == null && (cmd is "next" or "startHere" or "goto")) startedAt ??= Now();
        }
        await Refresh();
        return error;
    }

    private string? Keys(string cmd, int? slide)
    {
        if (Foreground.Target == IntPtr.Zero) return "Click on your slides on the laptop once, then try again.";
        // Its pop-up is in front: keys would answer the pop-up, not move the slides.
        if (state.Stuck && Foreground.Is(deck.AppName)) return $"{deck.AppName} isn't answering. Close any pop-up it shows on the laptop, then try again.";
        // In a browser F5 reloads the page (and loses the presenter's place) instead of starting a show.
        if (cmd is "start" or "startHere" && Foreground.IsBrowser)
            return $"In {Foreground.App}, start the slideshow on the laptop once. Then Next and Back work from here.";
        Foreground.FocusTarget();
        if (cmd != "blank") keysBlank = false; // any other key brings the slides back
        switch (cmd)
        {
            case "next": KeyPresser.Tap(KeyPresser.Right); break;
            case "back": KeyPresser.Tap(KeyPresser.Left); break;
            case "start": KeyPresser.Tap(KeyPresser.F5); break;
            case "startHere": KeyPresser.Tap(KeyPresser.F5, shift: true); break;
            case "stop": KeyPresser.Tap(KeyPresser.Esc); break;
            case "reset": KeyPresser.Tap(KeyPresser.Home); break;
            case "blank": KeyPresser.Tap(KeyPresser.B); keysBlank = !keysBlank; break;
            case "goto": if (slide != null) KeyPresser.Digits(slide.Value + 1); break;
            default: return null;
        }
        return null;
    }

    public Task<byte[]?> Thumb(int index, string key)
    {
        var app = deck;
        return app.Invoke(() => app.Thumb(index, key), canWait: true);
    }

    // ---------------------------------------------------------------- the view

    private ViewSnapshot Build()
    {
        var f = new Dictionary<string, object?>
        {
            ["source"] = Source,
            ["pin"] = pin,
            ["startedAt"] = startedAt,
            ["host"] = Environment.MachineName,
            ["poll"] = null,
            ["note"] = Note,
            ["sources"] = new Dictionary<string, object?>
            {
                ["deck"] = new Dictionary<string, object?> { ["available"] = false, ["name"] = "" },
                ["ppt"] = new Dictionary<string, object?>
                {
                    ["available"] = apps.Any(a => a.Installed),
                    ["running"] = state.Running,
                    ["open"] = state.HasPresentation,
                    ["app"] = deck.AppName,
                    ["name"] = state.Name,
                    ["inShow"] = state.InShow,
                },
                ["keys"] = new Dictionary<string, object?> { ["app"] = Foreground.App },
            },
        };
        var slides = new List<Dictionary<string, object?>>();
        string slidesKey;

        if (Source == "ppt")
        {
            int slide = state.Slide;
            string title = slide >= 1 && slide <= titles.Count ? titles[slide - 1] : "";
            f["ready"] = state.InShow && !state.Ended;
            f["app"] = deck.AppName;
            f["deckName"] = state.Name;
            f["hint"] = !state.Running ? $"Open {deck.AppName} on the laptop"
                : !state.HasPresentation ? $"Open your presentation in {deck.AppName}"
                : state.ProtectedView ? "Just opened another file? Click Enable Editing in PowerPoint to use it here"
                : !state.InShow ? "Ready when you are"
                : state.Ended ? "The slideshow has ended"
                : "";
            f["canStart"] = state.HasPresentation && (!state.InShow || state.Ended);
            f["slide"] = Math.Max(0, slide - 1); // the phone counts slides from 0
            f["total"] = state.Total;
            f["title"] = title;
            f["onScreen"] = title;
            f["step"] = state.ClickIndex;
            f["steps"] = state.ClickCount;
            f["nextLabel"] = NextLabel(slide);
            f["nextSlide"] = state.Ended ? -1 : NextSlide(slide) - 1; // from 0; -1 after the last one
            f["notes"] = state.Notes;
            f["blank"] = state.Blank;
            f["thumbs"] = true;
            slidesKey = titlesKey;
            slides.AddRange(titles.Select((t, i) => new Dictionary<string, object?> { ["title"] = t, ["kind"] = "ppt", ["hidden"] = i < hidden.Count && hidden[i] }));
        }
        else
        {
            bool target = Foreground.Target != IntPtr.Zero;
            f["ready"] = target;
            f["hint"] = target ? "" : Note != "" ? Note : "Click on your slides on the laptop once";
            f["canStart"] = target && !Foreground.IsBrowser; // F5 would reload the page: see Keys()
            f["slide"] = 0;
            f["total"] = 0;
            f["title"] = ""; // never window titles: they can be anything the presenter has open
            f["onScreen"] = Foreground.App ?? "";
            f["step"] = 0;
            f["steps"] = 0;
            f["nextLabel"] = "";
            f["notes"] = "";
            f["blank"] = keysBlank;
            f["thumbs"] = false;
            f["keys"] = new Dictionary<string, object?> { ["app"] = Foreground.App };
            slidesKey = "keys";
        }

        var signature = JsonSerializer.Serialize(f) + slidesKey;
        f["now"] = Now();
        return new ViewSnapshot { Fields = f, Slides = slides, SlidesKey = slidesKey, Signature = signature };
    }

    private string NextLabel(int slide)
    {
        if (!state.InShow) return "";
        if (state.Ended) return "Nothing: the slideshow has ended";
        if (state.ClickIndex < state.ClickCount) return $"Next animation on this slide ({state.ClickIndex + 1} of {state.ClickCount})";
        int next = NextSlide(slide);
        if (next > 0) return $"Slide {next}: {(next <= titles.Count ? titles[next - 1] : "")}";
        return "End of the slideshow";
    }

    /** The slide after this one, from 1, skipping the hidden ones like the show does. 0 when there is none. */
    private int NextSlide(int slide)
    {
        if (state.InShow && state.Next is { } said) return said;
        for (int n = slide + 1; n <= state.Total; n++)
            if (n > hidden.Count || !hidden[n - 1]) return n;
        return 0;
    }

    public static long Now() => DateTimeOffset.UtcNow.ToUnixTimeMilliseconds();
}
