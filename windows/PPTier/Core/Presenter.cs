using System;
using System.Collections.Generic;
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
    private readonly Dictionary<ISlidesApp, (string key, List<string> titles)> known = new();
    private List<string> titles = new();
    private string titlesKey = "";
    private string pin = "auto"; // "auto", "slides" or "keys": set from the phone
    private long? startedAt;
    private bool keysBlank;
    private readonly SemaphoreSlim refreshing = new(1, 1);

    public Presenter() { deck = apps[0]; }

    public string Source { get; private set; } = "keys";
    public ViewSnapshot? Current { get; private set; }
    public event Action<ViewSnapshot>? Changed;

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
            return Foreground.Target == IntPtr.Zero
                ? "Waiting: click on your slides once"
                : $"Sending keys to {Foreground.App}";
        }
    }

    public void Start() => Task.Run(async () =>
    {
        while (true)
        {
            try { await Refresh(); } catch { }
            await Task.Delay(700);
        }
    });

    public async Task Refresh()
    {
        await refreshing.WaitAsync();
        try
        {
            Foreground.Update();
            var reads = apps.Select(a =>
            {
                string knownKey = known.TryGetValue(a, out var k) ? k.key : "";
                return a.Invoke(() => a.ReadState(knownKey)).ContinueWith(t => t.IsCompletedSuccessfully ? t.Result : new PptState());
            }).ToArray();
            var states = await Task.WhenAll(reads);
            for (int i = 0; i < apps.Length; i++)
                if (states[i].Titles != null) known[apps[i]] = (states[i].Key, states[i].Titles!);

            (Source, deck, state) = ChooseSource(states);
            (titlesKey, titles) = known.TryGetValue(deck, out var t) && t.key == state.Key ? t : ("", new List<string>());
            var snap = Build();
            if (snap.Signature != Current?.Signature)
            {
                Current = snap;
                Changed?.Invoke(snap);
            }
        }
        finally { refreshing.Release(); }
    }

    private (string, ISlidesApp, PptState) ChooseSource(PptState[] states)
    {
        // The slides program to drive: one that's presenting, else one the presenter is looking at, else any with a deck open.
        int pick = Array.FindIndex(states, s => s.InShow);
        for (int i = 0; pick < 0 && i < states.Length; i++)
            if (states[i].HasPresentation && Foreground.Is(apps[i].AppName)) pick = i;
        if (pick < 0) pick = Array.FindIndex(states, s => s.HasPresentation);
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
        if (cmd is "next" or "start" or "startHere" or "goto") startedAt ??= Now();

        string? error;
        if (Source == "ppt")
        {
            var app = deck;
            error = await app.Invoke(() => app.Command(cmd, slide));
        }
        else
        {
            error = await Task.Run(() => Keys(cmd, slide));
        }
        await Refresh();
        return error;
    }

    private string? Keys(string cmd, int? slide)
    {
        if (Foreground.Target == IntPtr.Zero) return "Click on your slides on the laptop once, then try again.";
        // In a browser F5 reloads the page (and loses the presenter's place) instead of starting a show.
        if (cmd is "start" or "startHere" && Foreground.IsBrowser)
            return $"In {Foreground.App}, start the slideshow on the laptop once. Then Next and Back work from here.";
        Foreground.FocusTarget();
        switch (cmd)
        {
            case "next": KeyPresser.Tap(KeyPresser.Right); break;
            case "back": KeyPresser.Tap(KeyPresser.Left); break;
            case "start": KeyPresser.Tap(KeyPresser.F5); break;
            case "startHere": KeyPresser.Tap(KeyPresser.F5, shift: true); break;
            case "stop": KeyPresser.Tap(KeyPresser.Esc); keysBlank = false; break;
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
        return app.Invoke(() => app.Thumb(index, key));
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
            f["notes"] = state.Notes;
            f["blank"] = state.Blank;
            f["thumbs"] = true;
            slidesKey = titlesKey;
            slides.AddRange(titles.Select(t => new Dictionary<string, object?> { ["title"] = t, ["kind"] = "ppt" }));
        }
        else
        {
            bool target = Foreground.Target != IntPtr.Zero;
            f["ready"] = target;
            f["hint"] = target ? "" : "Click on your slides on the laptop once";
            f["canStart"] = target;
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
        if (slide < state.Total) return $"Slide {slide + 1}: {(slide < titles.Count ? titles[slide] : "")}";
        return "End of the slideshow";
    }

    public static long Now() => DateTimeOffset.UtcNow.ToUnixTimeMilliseconds();
}
