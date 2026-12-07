using System;
using System.ComponentModel;
using System.Linq;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Media;
using System.Windows.Media.Animation;
using PPTier.Core;
using Button = Wpf.Ui.Controls.Button;
using ControlAppearance = Wpf.Ui.Controls.ControlAppearance;
using FluentWindow = Wpf.Ui.Controls.FluentWindow;

namespace PPTier;

public partial class MainWindow : FluentWindow
{
    private readonly App app;
    private readonly Color color;
    private Phone? asking;
    private int connectedCount;

    public MainWindow(App app)
    {
        this.app = app;
        InitializeComponent();
        Loaded += (_, _) =>
        {
            Wpf.Ui.Appearance.ApplicationThemeManager.ApplySystemTheme();
            Wpf.Ui.Appearance.SystemThemeWatcher.Watch(this);
            // Buttons and switches in the laptop's own colour, so the window matches its name. WPF-UI re-applies the
            // Windows accent while it sets the theme up, so ours goes on once that's settled, and after every theme change.
            void Accent() => Wpf.Ui.Appearance.ApplicationAccentColorManager.Apply(color, Wpf.Ui.Appearance.ApplicationThemeManager.GetAppTheme());
            Dispatcher.BeginInvoke(System.Windows.Threading.DispatcherPriority.ApplicationIdle, new Action(Accent));
            Wpf.Ui.Appearance.ApplicationThemeManager.Changed += (_, _) => Dispatcher.BeginInvoke(System.Windows.Threading.DispatcherPriority.ApplicationIdle, new Action(Accent));
        };

        color = (Color)ColorConverter.ConvertFromString(app.Settings.Color);
        NameText.Text = app.Settings.Name;
        NameText.Foreground = new SolidColorBrush(color);
        Step2Text.Text = $"Open it and tap “{app.Settings.Name}”";
        var accent = new SolidColorBrush(color);
        foreach (var badge in new[] { Step1, Step2, Step3, ApprovalBadge }) badge.Background = accent;
        ApprovalCard.BorderBrush = accent;
        var version = typeof(MainWindow).Assembly.GetName().Version;
        FooterText.Text = $"Version {version?.ToString(3)} · Bluetooth, no Wi-Fi needed";
        BuildHero();

        StartupToggle.IsChecked = Settings.StartsWithWindows;
        StartupToggle.Checked += (_, _) => Settings.StartsWithWindows = true;
        StartupToggle.Unchecked += (_, _) => Settings.StartsWithWindows = false;
        TrayToggle.IsChecked = app.Settings.KeepInTray;
        TrayToggle.Checked += (_, _) => { app.Settings.KeepInTray = true; app.Settings.Save(); };
        TrayToggle.Unchecked += (_, _) => { app.Settings.KeepInTray = false; app.Settings.Save(); };

        app.Ble.Changed += () => Dispatcher.BeginInvoke(Refresh);
        app.Ble.ApprovalNeeded += _ => Dispatcher.BeginInvoke(Refresh);
        app.Presenter.Changed += _ => Dispatcher.BeginInvoke(Refresh);
        Refresh();
    }

    protected override void OnClosing(CancelEventArgs e)
    {
        if (app.Settings.KeepInTray)
        {
            e.Cancel = true;
            app.HideToTray();
            return;
        }
        base.OnClosing(e);
        app.Quit();
    }

    // ---------------------------------------------------------------- state → screen

    private void Refresh()
    {
        BluetoothText.Text = app.Ble.Status;
        BluetoothDot.Fill = new SolidColorBrush(app.Ble.Ready ? Color.FromRgb(0x2F, 0xB3, 0x4A) : Color.FromRgb(0xF2, 0xA0, 0x1D));
        SlidesText.Text = app.Presenter.StatusText;
        var view = app.Presenter.Current?.Fields;
        bool slidesReady = view != null && view.TryGetValue("ready", out var r) && r is true;
        SlidesDot.Fill = new SolidColorBrush(slidesReady ? Color.FromRgb(0x2F, 0xB3, 0x4A) : Color.FromRgb(0x8A, 0x8A, 0x8A));
        Ripple.Visibility = Ripple2.Visibility = app.Ble.Ready ? Visibility.Visible : Visibility.Hidden;

        var phones = app.Ble.Phones;
        asking = phones.FirstOrDefault(p => p.Pending);
        if (asking != null)
        {
            ApprovalTitle.Text = $"{asking.Name} wants to control your slides";
            ApprovalBody.Text = $"{(string.IsNullOrWhiteSpace(asking.Device) ? "A phone" : asking.Device)} nearby. Allow it if it's yours: it will be able to move your slides and see your notes.";
            if (ApprovalCard.Visibility != Visibility.Visible)
            {
                ApprovalCard.Visibility = Visibility.Visible;
                Pop(ApprovalCard);
            }
        }
        else
        {
            ApprovalCard.Visibility = Visibility.Collapsed;
        }

        int connected = phones.Count(p => p.Authed);
        var live = phones.FirstOrDefault(p => p.Authed);
        (ReadyText.Text, ReadyDot.Fill) = connected switch
        {
            _ when !app.Ble.Ready => ("Not visible to phones yet", (Brush)new SolidColorBrush(Color.FromRgb(0xF2, 0xA0, 0x1D))),
            0 => ("Ready · phones nearby can see this laptop", new SolidColorBrush(Color.FromRgb(0x2F, 0xB3, 0x4A))),
            1 => ($"Connected to {live!.Name}", new SolidColorBrush(Color.FromRgb(0x2F, 0xB3, 0x4A))),
            _ => ($"{connected} phones connected", new SolidColorBrush(Color.FromRgb(0x2F, 0xB3, 0x4A))),
        };
        // The how-to steps are for the first time; once a phone is allowed they only take up room.
        var steps = app.Settings.Phones.Any(p => p.Allowed) ? Visibility.Collapsed : Visibility.Visible;
        ConnectHeader.Visibility = StepsCard.Visibility = steps;
        if (connected > connectedCount) Celebrate();
        connectedCount = connected;
        HeroGlyph.Text = connected > 0 ? "" : ""; // phone + laptop when linked, laptop alone otherwise

        BuildPhones(phones);
    }

    private void BuildPhones(System.Collections.Generic.IReadOnlyList<Phone> live)
    {
        PhonesPanel.Children.Clear();
        var remembered = app.Settings.Phones.Where(p => p.Allowed || p.Blocked).ToList();
        var ids = live.Where(p => p.Id != null).Select(p => p.Id!).ToHashSet();

        foreach (var p in live) AddPhoneRow(p.Name, p.Device, p.Authed ? "Connected" : p.Pending ? "Waiting for you to allow it" : "Blocked", p.Id, p.Authed);
        foreach (var r in remembered.Where(r => !ids.Contains(r.Id)))
            AddPhoneRow(r.Name, r.Device, r.Allowed ? $"Allowed · last seen {r.LastSeen:d MMM, HH:mm}" : "Blocked", r.Id, false);

        if (PhonesPanel.Children.Count == 0)
            PhonesPanel.Children.Add(new TextBlock { Text = "No phones yet. Open PuppeTier on your phone to connect.", Style = (Style)FindResource("Secondary") });
    }

    private void AddPhoneRow(string name, string device, string status, string? id, bool live)
    {
        var grid = new Grid { Margin = new Thickness(0, PhonesPanel.Children.Count == 0 ? 0 : 12, 0, 0) };
        grid.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
        grid.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
        grid.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });

        var hex = FriendlyName.ColorOf(name);
        var dot = new Border
        {
            Width = 34, Height = 34, CornerRadius = new CornerRadius(17), Margin = new Thickness(0, 0, 14, 0),
            Background = new SolidColorBrush(hex != null ? (Color)ColorConverter.ConvertFromString(hex) : Colors.Gray),
            Child = new TextBlock
            {
                Text = "", FontFamily = new FontFamily("Segoe Fluent Icons, Segoe MDL2 Assets"), FontSize = 16,
                Foreground = Brushes.White, HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center,
            },
        };
        grid.Children.Add(dot);

        var text = new StackPanel { VerticalAlignment = VerticalAlignment.Center };
        text.Children.Add(new TextBlock { Text = name, Style = (Style)FindResource("Primary"), FontWeight = FontWeights.SemiBold });
        text.Children.Add(new TextBlock { Text = string.IsNullOrWhiteSpace(device) ? status : $"{device} · {status}", Style = (Style)FindResource("Secondary") });
        Grid.SetColumn(text, 1);
        grid.Children.Add(text);

        if (id != null)
        {
            var forget = new Button { Content = "Forget", Appearance = ControlAppearance.Transparent, VerticalAlignment = VerticalAlignment.Center };
            forget.Click += async (_, _) => await app.Ble.ForgetAsync(id);
            Grid.SetColumn(forget, 2);
            grid.Children.Add(forget);
        }
        PhonesPanel.Children.Add(grid);
    }

    private async void Allow_Click(object sender, RoutedEventArgs e)
    {
        if (asking != null) await app.Ble.DecideAsync(asking, true);
    }

    private async void Block_Click(object sender, RoutedEventArgs e)
    {
        if (asking != null) await app.Ble.DecideAsync(asking, false);
    }

    private void Quit_Click(object sender, RoutedEventArgs e) => app.Quit();

    /** Renders the window to %TEMP%\PuppeTier\window.png without needing it on screen. */
    public void SaveSnapshot()
    {
        try
        {
            if (Content is not FrameworkElement root || root.ActualWidth < 1) return;
            int w = (int)Math.Ceiling(root.ActualWidth), h = (int)Math.Ceiling(root.ActualHeight);
            var visual = new DrawingVisual();
            using (var dc = visual.RenderOpen())
            {
                var dark = Wpf.Ui.Appearance.ApplicationThemeManager.GetAppTheme() == Wpf.Ui.Appearance.ApplicationTheme.Dark;
                dc.DrawRectangle(new SolidColorBrush(dark ? Color.FromRgb(0x20, 0x20, 0x20) : Color.FromRgb(0xF3, 0xF3, 0xF3)), null, new Rect(0, 0, w, h));
                dc.DrawRectangle(new VisualBrush(root), null, new Rect(0, 0, w, h));
            }
            var bmp = new System.Windows.Media.Imaging.RenderTargetBitmap(w, h, 96, 96, PixelFormats.Pbgra32);
            bmp.Render(visual);
            var png = new System.Windows.Media.Imaging.PngBitmapEncoder();
            png.Frames.Add(System.Windows.Media.Imaging.BitmapFrame.Create(bmp));
            var folder = System.IO.Path.Combine(System.IO.Path.GetTempPath(), "PuppeTier");
            System.IO.Directory.CreateDirectory(folder);
            using var file = System.IO.File.Create(System.IO.Path.Combine(folder, "window.png"));
            png.Save(file);
        }
        catch (Exception e) { Log.Write($"snapshot failed: {e.Message}"); }
    }

    // ---------------------------------------------------------------- the hero shape

    private static bool Motion => SystemParameters.ClientAreaAnimation;

    private void BuildHero()
    {
        BackShape.Data = Cookie(12, 0.045);
        BackShape.Fill = new SolidColorBrush(Color.FromArgb(0x38, color.R, color.G, color.B));
        FrontShape.Data = Cookie(9, 0.065);
        FrontShape.Fill = new LinearGradientBrush(Lighten(color, 0.18), color, new Point(0.2, 0), new Point(0.8, 1));
        Ripple.Stroke = Ripple2.Stroke = new SolidColorBrush(Color.FromArgb(0x90, color.R, color.G, color.B));
        if (!Motion) return;

        // Slow, quiet motion: the shapes turn against each other and the front one breathes.
        BackSpin.BeginAnimation(RotateTransform.AngleProperty, new DoubleAnimation(0, 360, TimeSpan.FromSeconds(60)) { RepeatBehavior = RepeatBehavior.Forever });
        FrontSpin.BeginAnimation(RotateTransform.AngleProperty, new DoubleAnimation(0, -360, TimeSpan.FromSeconds(90)) { RepeatBehavior = RepeatBehavior.Forever });
        var breathe = new DoubleAnimation(0.97, 1.03, TimeSpan.FromSeconds(3.2))
        {
            AutoReverse = true, RepeatBehavior = RepeatBehavior.Forever, EasingFunction = new SineEase { EasingMode = EasingMode.EaseInOut },
        };
        FrontBreath.BeginAnimation(ScaleTransform.ScaleXProperty, breathe);
        FrontBreath.BeginAnimation(ScaleTransform.ScaleYProperty, breathe);

        // A ring that drifts outwards: "phones nearby can see me".
        var grow = new DoubleAnimation(0.55, 1.0, TimeSpan.FromSeconds(2.8)) { RepeatBehavior = RepeatBehavior.Forever, EasingFunction = new CubicEase { EasingMode = EasingMode.EaseOut } };
        RippleScale.BeginAnimation(ScaleTransform.ScaleXProperty, grow);
        RippleScale.BeginAnimation(ScaleTransform.ScaleYProperty, grow);
        Ripple.BeginAnimation(OpacityProperty, new DoubleAnimation(0.8, 0, TimeSpan.FromSeconds(2.8)) { RepeatBehavior = RepeatBehavior.Forever });
        // A second ring, half a beat behind, so the signal reads as continuous.
        var late = TimeSpan.FromSeconds(1.4);
        RippleScale2.BeginAnimation(ScaleTransform.ScaleXProperty, new DoubleAnimation(0.55, 1.0, TimeSpan.FromSeconds(2.8)) { BeginTime = late, RepeatBehavior = RepeatBehavior.Forever, EasingFunction = new CubicEase { EasingMode = EasingMode.EaseOut } });
        RippleScale2.BeginAnimation(ScaleTransform.ScaleYProperty, new DoubleAnimation(0.55, 1.0, TimeSpan.FromSeconds(2.8)) { BeginTime = late, RepeatBehavior = RepeatBehavior.Forever, EasingFunction = new CubicEase { EasingMode = EasingMode.EaseOut } });
        Ripple2.BeginAnimation(OpacityProperty, new DoubleAnimation(0.8, 0, TimeSpan.FromSeconds(2.8)) { BeginTime = late, RepeatBehavior = RepeatBehavior.Forever });
    }

    /** A phone just connected: a springy little bounce. */
    private void Celebrate()
    {
        if (!Motion) return;
        var pop = new DoubleAnimation(1.14, 1, TimeSpan.FromMilliseconds(900)) { EasingFunction = new ElasticEase { Oscillations = 2, Springiness = 6 } };
        HeroScale.BeginAnimation(ScaleTransform.ScaleXProperty, pop);
        HeroScale.BeginAnimation(ScaleTransform.ScaleYProperty, pop);
    }

    private static void Pop(FrameworkElement el)
    {
        if (!Motion) return;
        el.RenderTransformOrigin = new Point(0.5, 0.5);
        var scale = new ScaleTransform();
        el.RenderTransform = scale;
        var a = new DoubleAnimation(0.92, 1, TimeSpan.FromMilliseconds(420)) { EasingFunction = new BackEase { Amplitude = 0.4, EasingMode = EasingMode.EaseOut } };
        scale.BeginAnimation(ScaleTransform.ScaleXProperty, a);
        scale.BeginAnimation(ScaleTransform.ScaleYProperty, a);
        el.BeginAnimation(OpacityProperty, new DoubleAnimation(0, 1, TimeSpan.FromMilliseconds(220)));
    }

    /** A "cookie" outline: a circle with soft scallops, like Material's expressive shapes. */
    private static Geometry Cookie(int lobes, double depth)
    {
        const int steps = 360;
        var fig = new PathFigure { IsClosed = true, IsFilled = true };
        var pts = new PointCollection(steps);
        for (int i = 0; i <= steps; i++)
        {
            double t = 2 * Math.PI * i / steps;
            double r = 100 * (1 + depth * Math.Cos(lobes * t));
            var p = new Point(100 + r * Math.Cos(t - Math.PI / 2), 100 + r * Math.Sin(t - Math.PI / 2));
            if (i == 0) fig.StartPoint = p; else pts.Add(p);
        }
        fig.Segments.Add(new PolyLineSegment(pts, true));
        var g = new PathGeometry(new[] { fig });
        g.Freeze();
        return g;
    }

    private static Color Lighten(Color c, double amount) => Color.FromRgb(
        (byte)(c.R + (255 - c.R) * amount), (byte)(c.G + (255 - c.G) * amount), (byte)(c.B + (255 - c.B) * amount));
}
