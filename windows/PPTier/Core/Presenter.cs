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
 *  - PowerPoint open → full control (slides, notes, pictures, animation steps).
 *  - Anything else → presentation keys sent to the window in front.
 */
public sealed class Presenter
{
    public readonly PowerPointController Ppt = new();
    public readonly ForegroundTracker Foreground = new();

    private PptState state = new();
    private List<string> titles = new();
    private string titlesKey = "";
    private long? startedAt;
    private bool keysBlank;
    private readonly SemaphoreSlim refreshing = new(1, 1);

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
                if (!state.InShow) return $"PowerPoint · {state.Name} · not presenting yet";
                if (state.Ended) return $"PowerPoint · {state.Name} · slideshow ended";
                return $"PowerPoint · {state.Name} · slide {state.Slide} of {state.Total}";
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
            var s = await Ppt.Invoke(() => Ppt.ReadState(titlesKey));
            if (s.Titles != null) { titles = s.Titles; titlesKey = s.Key; }
            state = s;
            Source = ChooseSource(s);
            var snap = Build();
            if (snap.Signature != Current?.Signature)
            {
                Current = snap;
                Changed?.Invoke(snap);
            }
        }
        finally { refreshing.Release(); }
    }

    private string ChooseSource(PptState s)
    {
        if (s.InShow) return "ppt";
        if (!s.HasPresentation) return "keys";
        // PowerPoint is open but not presenting: follow what the presenter last looked at.
        return Foreground.Target == IntPtr.Zero || Foreground.IsPowerPoint ? "ppt" : "keys";
    }

    // ---------------------------------------------------------------- commands from the phone

    public async Task<string?> Run(string cmd, int? slide)
    {
        if (cmd == "timer") { startedAt = Now(); await Refresh(); return null; }
        if (cmd is "next" or "start" or "startHere" or "goto") startedAt ??= Now();

        string? error;
        if (Source == "ppt")
        {
            error = await Ppt.Invoke(() => Ppt.Command(cmd, slide));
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

    public Task<byte[]?> Thumb(int index, string key) => Ppt.Invoke(() => Ppt.Thumb(index, key));

    // ---------------------------------------------------------------- the view

    private ViewSnapshot Build()
    {
        var f = new Dictionary<string, object?>
        {
            ["source"] = Source,
            ["startedAt"] = startedAt,
            ["host"] = Environment.MachineName,
            ["poll"] = null,
            ["sources"] = new Dictionary<string, object?>
            {
                ["deck"] = new Dictionary<string, object?> { ["available"] = false, ["name"] = "" },
                ["ppt"] = new Dictionary<string, object?>
                {
                    ["available"] = state.Installed,
                    ["running"] = state.Running,
                    ["name"] = state.Name,
                    ["inShow"] = state.InShow,
                },
            },
        };
        var slides = new List<Dictionary<string, object?>>();
        string slidesKey;

        if (Source == "ppt")
        {
            int slide = state.Slide;
            string title = slide >= 1 && slide <= titles.Count ? titles[slide - 1] : "";
            f["ready"] = state.InShow && !state.Ended;
            f["hint"] = !state.Running ? "Open PowerPoint on the laptop"
                : !state.HasPresentation ? "Open your presentation in PowerPoint"
                : !state.InShow ? "Ready when you are"
                : state.Ended ? "The slideshow has ended"
                : "";
            f["canStart"] = state.HasPresentation && (!state.InShow || state.Ended);
            f["slide"] = slide;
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
