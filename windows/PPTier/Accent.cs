using System;
using System.Windows;
using System.Windows.Media;
using Wpf.Ui.Appearance;

namespace PPTier;

/**
 * The laptop's own colour as the window's accent: switches, primary buttons, progress bars.
 *
 * WPF-UI's theme dictionaries build their accent brushes once, from the Windows accent colour, so changing the accent
 * colours alone leaves the switches cyan. We set the accent colours *and* put our own brushes straight into the
 * application's resources, which win over the theme dictionaries and survive a light/dark switch.
 */
public static class Accent
{
    private static readonly Color DarkBackground = Color.FromRgb(0x20, 0x20, 0x20), LightBackground = Color.FromRgb(0xF3, 0xF3, 0xF3);

    public static bool IsDark => ApplicationThemeManager.GetAppTheme() != ApplicationTheme.Light;

    /** The laptop colour, nudged lighter (dark theme) or darker (light theme) until it stands out from the window. */
    public static Color Fill(Color c) => Readable(c, 3.0);

    /** For text in the laptop colour: a stronger nudge, so it's comfortable to read. */
    public static Color Text(Color c) => Readable(c, 4.5);

    /** Black or white, whichever reads better on the colour. */
    public static Color On(Color c) => Contrast(c, Colors.Black) >= Contrast(c, Colors.White) ? Color.FromRgb(0x10, 0x10, 0x10) : Colors.White;

    public static void Apply(Color laptop)
    {
        var app = Application.Current;
        if (app == null || ApplicationThemeManager.GetAppTheme() == ApplicationTheme.HighContrast) return;
        bool dark = IsDark;
        var fill = Fill(laptop);
        var on = On(fill);
        var text = Text(laptop);

        if (dark) ApplicationAccentColorManager.Apply(laptop, fill, fill, Mix(fill, Colors.White, 0.2));
        else ApplicationAccentColorManager.Apply(laptop, fill, Mix(fill, Colors.Black, 0.15), Mix(fill, Colors.Black, 0.3));

        var r = app.Resources;
        void Brush(string key, Color c, double opacity = 1) => r[key] = Frozen(c, opacity);

        r["TextOnAccentFillColorPrimary"] = on;
        r["TextOnAccentFillColorSecondary"] = WithAlpha(on, 0xB3);
        Brush("TextOnAccentFillColorPrimaryBrush", on);
        Brush("TextOnAccentFillColorSecondaryBrush", on, 0.7);

        foreach (var key in new[] { "ToggleSwitchFillOn", "ToggleSwitchStrokeOn", "AccentButtonBackground", "ProgressBarForeground",
                                    "ProgressRingForegroundThemeBrush", "CheckBoxCheckBackgroundFillChecked", "TextControlFocusedBorderBrush",
                                    "InfoBarInformationalSeverityIconBackground", "BadgeBackground", "SliderThumbBackground" })
            Brush(key, fill);
        foreach (var key in new[] { "ToggleSwitchFillOnPointerOver", "ToggleSwitchStrokeOnPointerOver", "AccentButtonBackgroundPointerOver",
                                    "CheckBoxCheckBackgroundFillCheckedPointerOver" })
            Brush(key, fill, 0.9);
        foreach (var key in new[] { "ToggleSwitchFillOnPressed", "ToggleSwitchStrokeOnPressed", "AccentButtonBackgroundPressed",
                                    "CheckBoxCheckBackgroundFillCheckedPressed" })
            Brush(key, fill, 0.8);
        foreach (var key in new[] { "ToggleSwitchKnobFillOn", "ToggleSwitchKnobFillOnPointerOver", "ToggleSwitchKnobFillOnPressed",
                                    "AccentButtonForeground", "AccentButtonForegroundPointerOver", "CheckBoxCheckGlyphForeground" })
            Brush(key, on);
        Brush("AccentButtonForegroundPressed", on, 0.8);
        foreach (var key in new[] { "HyperlinkButtonForeground", "AccentTextFillColorPrimaryBrush" }) Brush(key, text);
        foreach (var key in new[] { "HyperlinkButtonForegroundPointerOver", "AccentTextFillColorSecondaryBrush" }) Brush(key, text, 0.85);
        Brush("HyperlinkButtonForegroundPressed", text, 0.7);
    }

    // ---------------------------------------------------------------- colour maths

    private static Color Readable(Color c, double ratio)
    {
        bool dark = IsDark;
        var bg = dark ? DarkBackground : LightBackground;
        var toward = dark ? Colors.White : Colors.Black;
        for (double t = 0; t <= 1.0; t += 0.04)
        {
            var m = Mix(c, toward, t);
            if (Contrast(m, bg) >= ratio) return m;
        }
        return toward;
    }

    public static Color Mix(Color a, Color b, double t) => Color.FromRgb(
        (byte)Math.Round(a.R + (b.R - a.R) * t), (byte)Math.Round(a.G + (b.G - a.G) * t), (byte)Math.Round(a.B + (b.B - a.B) * t));

    private static Color WithAlpha(Color c, byte a) => Color.FromArgb(a, c.R, c.G, c.B);

    private static SolidColorBrush Frozen(Color c, double opacity)
    {
        var b = new SolidColorBrush(c) { Opacity = opacity };
        b.Freeze();
        return b;
    }

    private static double Contrast(Color a, Color b)
    {
        double la = Luminance(a), lb = Luminance(b);
        return (Math.Max(la, lb) + 0.05) / (Math.Min(la, lb) + 0.05);
    }

    private static double Luminance(Color c)
    {
        static double Channel(byte v)
        {
            double s = v / 255.0;
            return s <= 0.03928 ? s / 12.92 : Math.Pow((s + 0.055) / 1.055, 2.4);
        }
        return 0.2126 * Channel(c.R) + 0.7152 * Channel(c.G) + 0.0722 * Channel(c.B);
    }
}
