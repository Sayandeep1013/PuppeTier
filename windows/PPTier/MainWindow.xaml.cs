using System;
using System.Collections.Generic;
using System.ComponentModel;
using System.Diagnostics;
using System.Linq;
using System.Threading.Tasks;
using System.Windows;
using System.Windows.Automation;
using System.Windows.Controls;
using System.Windows.Media;
using System.Windows.Media.Animation;
using System.Windows.Shapes;
using System.Windows.Threading;
using PPTier.Core;
using Wpf.Ui.Appearance;
using Wpf.Ui.Controls;
using Button = Wpf.Ui.Controls.Button;
using TextBlock = Wpf.Ui.Controls.TextBlock;

namespace PPTier;

public partial class MainWindow : FluentWindow
{
    private static readonly Color Good = Color.FromRgb(0x2F, 0xB3, 0x4A), Waiting = Color.FromRgb(0xF2, 0xA0, 0x1D), Idle = Color.FromRgb(0x8A, 0x8A, 0x8A);

    private readonly App app;
    private readonly Color color;
    private Phone? asking;
    private int connectedCount;
    private bool deciding;
    private bool settling;
    private readonly DispatcherTimer settleTimer = new() { Interval = TimeSpan.FromSeconds(1) };
    private string phonesSignature = "";
    private string? confirmingForget;
    private readonly DispatcherTimer confirmTimer = new() { Interval = TimeSpan.FromSeconds(8) };
    private readonly DispatcherTimer noteTimer = new() { Interval = TimeSpan.FromSeconds(8) };
    private readonly DispatcherTimer helpTimer = new() { Interval = TimeSpan.FromSeconds(6) };
    private bool openedHelp;
    private bool closingConfirmed;

    public MainWindow(App app)
    {
        this.app = app;
        InitializeComponent();
        // 1366×768 laptops, and bigger ones at 150%: keep the title bar and its close button on the screen.
        MinHeight = Math.Min(MinHeight, SystemParameters.WorkArea.Height);
        Height = Math.Min(Height, SystemParameters.WorkArea.Height - 16);
        color = (Color)ColorConverter.ConvertFromString(app.Settings.Color);

        bool watching = false;
        Loaded += (_, _) =>
        {
            if (watching) return;
            watching = true;
            // Follow Windows light/dark, but keep our own accent: the laptop's colour.
            ApplicationThemeManager.ApplySystemTheme(updateAccent: false);
            SystemThemeWatcher.Watch(this, WindowBackdropType.Mica, updateAccents: false);
            ApplyColors();
            ApplicationThemeManager.Changed += (_, _) => Dispatcher.BeginInvoke(DispatcherPriority.Loaded, new Action(ApplyColors));
        };

        NameText.Text = app.Settings.Name;
        LanStep2.Text = $"2. On the phone, open PuppeTier, tap “Wi-Fi, hotspot or USB cable”, then “{app.Settings.Name}”.";
        Step2Text.Text = $"Open it and tap “{app.Settings.Name}”";
        FooterText.Text = "Straight from phone to laptop. No account, nothing goes through the internet.";
        ApplyColors();
        BuildHero();

        StartupToggle.IsChecked = Settings.StartsWithWindows;
        StartupToggle.Checked += (_, _) => SetStartup(true);
        StartupToggle.Unchecked += (_, _) => SetStartup(false);
        TrayToggle.IsChecked = app.Settings.KeepInTray;
        TrayToggle.Checked += (_, _) => { app.Settings.KeepInTray = true; app.Settings.Save(); };
        TrayToggle.Unchecked += (_, _) => { app.Settings.KeepInTray = false; app.Settings.Save(); };
        LanToggle.IsChecked = app.Settings.Lan;
        LanToggle.Checked += (_, _) => app.Lan.SetEnabled(true);
        LanToggle.Unchecked += (_, _) => app.Lan.SetEnabled(false);

        // Without Bluetooth, the other way is the one to use: show how, without a click. Once, and only when no phone is on yet.
        helpTimer.Tick += (_, _) =>
        {
            helpTimer.Stop();
            if (!app.Ble.Ready && app.Settings.Lan && !app.Hub.Phones.Any(p => p.Authed)) LanCard.IsExpanded = openedHelp = true;
        };
        helpTimer.Start();
        LanCard.Expanded += (_, _) => LanHint.Visibility = Visibility.Collapsed;
        LanCard.Collapsed += (_, _) => LanHint.Visibility = Visibility.Visible;

        confirmTimer.Tick += (_, _) => { confirmTimer.Stop(); confirmingForget = null; phonesSignature = ""; Refresh(); };
        settleTimer.Tick += (_, _) => { settleTimer.Stop(); settling = false; Refresh(); };
        noteTimer.Tick += (_, _) => { noteTimer.Stop(); NoteBar.IsOpen = false; };

        app.Ble.Changed += () => Dispatcher.BeginInvoke(Refresh);
        app.Lan.Changed += () => Dispatcher.BeginInvoke(Refresh);
        app.Hub.Changed += () => Dispatcher.BeginInvoke(Refresh);
        app.Hub.ApprovalNeeded += _ => Dispatcher.BeginInvoke(Refresh);
        app.Presenter.Changed += _ => Dispatcher.BeginInvoke(Refresh);
        app.Updater.Changed += () => Dispatcher.BeginInvoke(RefreshUpdates);
        Refresh();
        RefreshUpdates();
    }

    protected override void OnClosing(CancelEventArgs e)
    {
        if (app.Quitting) { base.OnClosing(e); return; }
        if (app.Settings.KeepInTray)
        {
            e.Cancel = true;
            app.HideToTray();
            return;
        }
        if (!closingConfirmed)
        {
            // Closing without the tray means quitting: same question as the Quit button.
            e.Cancel = true;
            app.RequestQuit();
            return;
        }
        base.OnClosing(e);
    }

    // ---------------------------------------------------------------- colours

    /** The laptop's colour everywhere it belongs, readable in the current light/dark theme. */
    private void ApplyColors()
    {
        Accent.Apply(color);
        var fill = new SolidColorBrush(Accent.Fill(color));
        var on = new SolidColorBrush(Accent.On(Accent.Fill(color)));
        NameText.Foreground = new SolidColorBrush(Accent.Text(color));
        foreach (var badge in new[] { Step1, Step2, Step3, ApprovalBadge }) badge.Background = fill;
        foreach (var number in new[] { Step1Text, Step2Number, Step3Number }) number.Foreground = on;
        ApprovalGlyph.Foreground = on;
        ApprovalCard.BorderBrush = fill;
        HeroGlyph.Foreground = new SolidColorBrush(Accent.On(color));
        phonesSignature = "";  // rebuild the phone rows with the new colours
        if (IsInitialized && app.Hub != null) Refresh();
    }

    // ---------------------------------------------------------------- state → screen

    private void Refresh()
    {
        bool bluetoothReady = app.Ble.Ready, lanReady = app.Lan.Ready, reachable = bluetoothReady || lanReady;
        BluetoothText.Text = app.Ble.Status;
        BluetoothDot.Fill = new SolidColorBrush(bluetoothReady ? Good : app.Ble.Unusable ? Idle : Waiting);
        BluetoothButton.Visibility = app.Ble.Off ? Visibility.Visible : Visibility.Collapsed;
        LanText.Text = app.Lan.Status;
        LanDot.Fill = new SolidColorBrush(lanReady ? Good : Idle);
        LanIcon.Symbol = app.Settings.Lan ? SymbolRegular.Wifi124 : SymbolRegular.WifiOff24;
        SlidesText.Text = app.Presenter.StatusText;
        var view = app.Presenter.Current?.Fields;
        bool slidesReady = view != null && view.TryGetValue("ready", out var r) && r is true;
        bool keys = view != null && view.TryGetValue("source", out var s) && s as string == "keys";
        SlidesDot.Fill = new SolidColorBrush(slidesReady ? Good : Idle);
        SlidesIcon.Symbol = keys ? SymbolRegular.Keyboard24 : SymbolRegular.SlideMultiple24;
        ShowRings(reachable);

        var phones = app.Hub.Phones;
        var before = asking;
        // The question on screen stays until it's answered or its phone is gone, even when another phone asks.
        asking = phones.FirstOrDefault(p => p.Pending && p == before) ?? phones.FirstOrDefault(p => p.Pending);
        if (asking != null)
        {
            if (before != null && before != asking)
            {
                // A different phone than a moment ago: don't let a click meant for the other one through.
                settling = true;
                settleTimer.Stop();
                settleTimer.Start();
            }
            ApprovalTitle.Text = $"{asking.Name} wants to control your slides";
            string device = string.IsNullOrWhiteSpace(asking.Device) ? "A phone" : asking.Device;
            bool wifi = asking.Code != null;
            ApprovalCode.Text = $"Check that both screens show {asking.Code}";
            ApprovalCode.Visibility = wifi ? Visibility.Visible : Visibility.Collapsed;
            var record = asking.Id == null ? null : app.Settings.Phone(asking.Id);
            string known = record?.Allowed != true ? ""
                : wifi && record.LanKey != null ? " A phone by this name was allowed before, but this one couldn't prove it's the same. Only allow it if the code matches."
                : wifi ? " You already allowed it over Bluetooth; Wi-Fi asks once too."
                : " You already allowed it over Wi-Fi; Bluetooth asks once too.";
            ApprovalBody.Text = $"{device} {(wifi ? "on the same network" : "nearby")}. Allow it if it's yours: it will be able to move your slides and see your notes.{known}";
            AllowButton.IsEnabled = BlockButton.IsEnabled = !deciding && !settling;
            if (ApprovalCard.Visibility != Visibility.Visible)
            {
                ApprovalCard.Visibility = Visibility.Visible;
                Pop(ApprovalCard);
                Scroller.ScrollToTop();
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
            0 when bluetoothReady && lanReady => ("Ready · connect over Bluetooth or Wi-Fi", (Brush)new SolidColorBrush(Good)),
            0 when bluetoothReady => ("Ready · phones nearby can see this laptop", new SolidColorBrush(Good)),
            0 when lanReady => ("Ready over Wi-Fi · phones on the same network can see this laptop", new SolidColorBrush(Good)),
            0 => ("Not visible to phones yet", new SolidColorBrush(Waiting)),
            1 => ($"Connected to {live!.Name}", new SolidColorBrush(Good)),
            _ => ($"{connected} phones connected", new SolidColorBrush(Good)),
        };
        BluetoothIcon.Symbol = !bluetoothReady ? SymbolRegular.BluetoothDisabled24 : phones.Any(p => p.Authed && p.Via == "Bluetooth") ? SymbolRegular.BluetoothConnected24 : SymbolRegular.Bluetooth24;
        // The how-to steps are for the first time; once a phone is allowed they only take up room.
        StepsSection.Visibility = app.Settings.KnownPhones().Any(p => p.Allowed) ? Visibility.Collapsed : Visibility.Visible;
        LanGetApp.Visibility = StepsSection.Visibility;
        if (connected > connectedCount)
        {
            Celebrate();
            if (openedHelp) LanCard.IsExpanded = openedHelp = false; // it did its job
        }
        connectedCount = connected;
        HeroGlyph.Symbol = connected > 0 ? SymbolRegular.PhoneLaptop24 : SymbolRegular.Laptop24;

        BuildPhones(phones);
    }

    // ---------------------------------------------------------------- phones

    private sealed record Row(string Name, string Device, string Status, string? Id, bool Connected, bool Blocked, bool Remembered);

    private void BuildPhones(IReadOnlyList<Phone> live)
    {
        var remembered = app.Settings.KnownPhones().Where(p => p.Allowed || p.Blocked).ToList();
        var known = remembered.Select(p => p.Id).ToHashSet();
        var ids = live.Where(p => p.Id != null).Select(p => p.Id!).ToHashSet();
        var rows = new List<Row>();
        foreach (var p in live)
        {
            var record = remembered.FirstOrDefault(r => r.Id == p.Id);
            string status = p.Authed ? $"Connected · {p.Via}" : p.Pending ? "Waiting for you to allow it" : "Blocked";
            rows.Add(new Row(p.Name, p.Device, status, p.Id, p.Authed, record?.Blocked == true, p.Id != null && known.Contains(p.Id)));
        }
        foreach (var r in remembered.Where(r => !ids.Contains(r.Id)))
            rows.Add(new Row(r.Name, r.Device, r.Allowed ? $"Allowed · last seen {r.LastSeen:d MMM, HH:mm}" : "Blocked", r.Id, false, r.Blocked, true));

        // Rebuild only when something changed, so hover, focus and a pending "Forget?" survive slide changes.
        var signature = string.Join("|", rows.Select(r => $"{r.Id}:{r.Name}:{r.Device}:{r.Status}:{r.Blocked}:{r.Remembered}")) + "#" + confirmingForget;
        if (signature == phonesSignature) return;
        phonesSignature = signature;

        bool hadFocus = PhonesPanel.IsKeyboardFocusWithin;
        PhonesPanel.Children.Clear();
        foreach (var row in rows) PhonesPanel.Children.Add(PhoneCard(row));
        if (rows.Count == 0)
        {
            var empty = new Card { Style = (Style)FindResource("RowCard") };
            empty.Content = new TextBlock
            {
                Text = "No phones yet. Open PuppeTier on your phone and tap this laptop's name.",
                FontTypography = FontTypography.Body, TextWrapping = TextWrapping.Wrap,
                Foreground = (Brush)FindResource("TextFillColorSecondaryBrush"), VerticalAlignment = VerticalAlignment.Center,
            };
            PhonesPanel.Children.Add(empty);
        }
        // Keep keyboard users in the list after it's rebuilt (e.g. on the Cancel button of "Forget?").
        if (hadFocus)
            Dispatcher.BeginInvoke(DispatcherPriority.Input, new Action(() =>
                PhonesPanel.Children.OfType<Card>().SelectMany(c => FindButtons(c)).FirstOrDefault()?.Focus()));
    }

    private Card PhoneCard(Row row)
    {
        var grid = new Grid();
        grid.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
        grid.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
        grid.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });

        var hex = FriendlyName.ColorOf(row.Name);
        var phoneColor = hex != null ? (Color)ColorConverter.ConvertFromString(hex) : Idle;
        var badge = new Grid { Width = 32, Height = 32, Margin = new Thickness(0, 0, 16, 0), VerticalAlignment = VerticalAlignment.Center };
        badge.Children.Add(new Ellipse { Fill = new SolidColorBrush(row.Blocked ? Idle : phoneColor) });
        badge.Children.Add(new SymbolIcon
        {
            Symbol = row.Blocked ? SymbolRegular.PhoneDismiss24 : SymbolRegular.Phone24, Filled = true, FontSize = 16,
            Foreground = new SolidColorBrush(Accent.On(row.Blocked ? Idle : phoneColor)),
            HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center,
        });
        if (row.Connected)
            badge.Children.Add(new Ellipse
            {
                Width = 12, Height = 12, Fill = new SolidColorBrush(Good), HorizontalAlignment = HorizontalAlignment.Right, VerticalAlignment = VerticalAlignment.Bottom,
                Stroke = (Brush)FindResource("CardBackgroundFillColorDefaultBrush"), StrokeThickness = 2, Margin = new Thickness(0, 0, -2, -2),
            });
        grid.Children.Add(badge);

        bool confirming = row.Id != null && row.Id == confirmingForget;
        var text = new StackPanel { VerticalAlignment = VerticalAlignment.Center };
        text.Children.Add(new TextBlock { Text = row.Name, Style = (Style)FindResource("RowTitle") });
        string caption = confirming
            ? row.Blocked ? $"Unblock {row.Name}? It will be able to ask again." : $"Forget {row.Name}? It will have to ask again{(row.Connected ? " and is disconnected now" : "")}."
            : string.IsNullOrWhiteSpace(row.Device) ? row.Status : $"{row.Device} · {row.Status}";
        text.Children.Add(new TextBlock { Text = caption, Style = (Style)FindResource("RowCaption") });
        Grid.SetColumn(text, 1);
        grid.Children.Add(text);

        // Only phones PuppeTier remembers can be forgotten; one that's still asking is answered in the card above.
        if (row.Id != null && row.Remembered)
        {
            var actions = new StackPanel { Orientation = Orientation.Horizontal, VerticalAlignment = VerticalAlignment.Center, Margin = new Thickness(16, 0, 0, 0) };
            string verb = row.Blocked ? "Unblock" : "Forget";
            if (confirming)
            {
                var cancel = new Button { Content = "Cancel", Margin = new Thickness(0, 0, 8, 0) };
                cancel.Click += (_, _) => { confirmTimer.Stop(); confirmingForget = null; Refresh(); };
                var yes = new Button { Content = verb, Appearance = row.Blocked ? ControlAppearance.Primary : ControlAppearance.Danger };
                AutomationProperties.SetName(yes, $"{verb} {row.Name} now");
                string id = row.Id, name = row.Name;
                yes.Click += async (_, _) =>
                {
                    confirmTimer.Stop();
                    confirmingForget = null;
                    yes.IsEnabled = cancel.IsEnabled = false;
                    await app.Hub.ForgetAsync(id);
                    ShowNote(row.Blocked ? $"{name} is unblocked" : $"Forgot {name}",
                        row.Blocked ? "It can ask to connect again." : "If it tries to connect again, you'll be asked to allow it.", InfoBarSeverity.Informational);
                    Refresh();
                };
                actions.Children.Add(cancel);
                actions.Children.Add(yes);
            }
            else
            {
                var ask = new Button { Content = verb };
                AutomationProperties.SetName(ask, $"{verb} {row.Name}");
                string id = row.Id;
                ask.Click += (_, _) => { confirmingForget = id; confirmTimer.Stop(); confirmTimer.Start(); Refresh(); };
                actions.Children.Add(ask);
            }
            Grid.SetColumn(actions, 2);
            grid.Children.Add(actions);
        }

        return new Card { Style = (Style)FindResource("RowCard"), Content = grid };
    }

    private static IEnumerable<Button> FindButtons(DependencyObject root)
    {
        for (int i = 0; i < VisualTreeHelper.GetChildrenCount(root); i++)
        {
            var child = VisualTreeHelper.GetChild(root, i);
            if (child is Button b) yield return b;
            foreach (var inner in FindButtons(child)) yield return inner;
        }
    }

    private async void Allow_Click(object sender, RoutedEventArgs e) => await Decide(true);

    private async void Block_Click(object sender, RoutedEventArgs e) => await Decide(false);

    private async Task Decide(bool allow)
    {
        var phone = asking;
        if (phone == null || deciding) return;
        deciding = true;
        AllowButton.IsEnabled = BlockButton.IsEnabled = false;
        try
        {
            bool heard = await app.Hub.DecideAsync(phone, allow);
            if (allow && !heard) ShowNote($"{phone.Name} is gone", "It left before it could connect. Tap this laptop on the phone again.", InfoBarSeverity.Warning);
            else if (allow) ShowNote($"{phone.Name} is connected", "It can now control your slides. Next time it connects by itself.", InfoBarSeverity.Success);
            else ShowNote($"{phone.Name} is blocked", "It can't connect. To change your mind, choose Unblock under Phones.", InfoBarSeverity.Warning);
        }
        catch (Exception ex)
        {
            Log.Write("decide failed: " + ex);
            ShowNote("That didn't work", "Ask the phone to connect again.", InfoBarSeverity.Error);
        }
        finally
        {
            deciding = false;
            Refresh();
        }
    }

    // ---------------------------------------------------------------- getting connected

    /** The newest phone app, straight from the release page (the QR code holds the same address). */
    private const string PhoneAppLink = "https://github.com/Sayandeep1013/PuppeTier/releases/latest/download/PuppeTier-Android.apk";

    private void CopyLink_Click(object sender, RoutedEventArgs e)
    {
        try
        {
            System.Windows.Clipboard.SetDataObject(PhoneAppLink, true);
            ShowNote("Link copied", "Send it to your phone and open it there to download PuppeTier.", InfoBarSeverity.Success);
            Scroller.ScrollToTop();
        }
        catch (Exception ex)
        {
            // Another app is holding the clipboard.
            Log.Write("copy link failed: " + ex.Message);
            ShowNote("Couldn't copy the link", "Try again, or type github.com/Sayandeep1013/PuppeTier on the phone.", InfoBarSeverity.Warning);
        }
    }

    /** Opens the page of Windows Settings named in the button's Tag. */
    private void WindowsSettings_Click(object sender, RoutedEventArgs e)
    {
        if ((sender as FrameworkElement)?.Tag is not string page || !page.StartsWith("ms-settings:", StringComparison.Ordinal)) return;
        try { Process.Start(new ProcessStartInfo(page) { UseShellExecute = true }); }
        catch (Exception ex)
        {
            Log.Write("open Windows Settings failed: " + ex.Message);
            ShowNote("Couldn't open Windows Settings", "Open Settings yourself and choose “Bluetooth & devices” or “Network & internet”.", InfoBarSeverity.Warning);
            Scroller.ScrollToTop();
        }
    }

    private void AddressBox_KeyDown(object sender, System.Windows.Input.KeyEventArgs e)
    {
        if (e.Key != System.Windows.Input.Key.Enter || !AddressButton.IsEnabled) return;
        e.Handled = true;
        Address_Click(sender, e);
    }

    private async void Address_Click(object sender, RoutedEventArgs e)
    {
        void Say(string text) { AddressResult.Text = text; AddressResult.Visibility = Visibility.Visible; }
        AddressButton.IsEnabled = false;
        Say("Calling the phone…");
        try
        {
            string? problem = await app.Lan.DialAddressAsync(AddressBox.Text, text => Dispatcher.BeginInvoke(() => Say(text)));
            // A phone that's new here now shows its Allow card at the top of the window.
            Say(problem ?? "The phone answered.");
        }
        catch (Exception ex)
        {
            Log.Write("connect by address failed: " + ex.Message);
            Say("That didn't work. Try again.");
        }
        finally { AddressButton.IsEnabled = true; }
    }

    private void SetStartup(bool on)
    {
        try { Settings.StartsWithWindows = on; }
        catch (Exception e)
        {
            Log.Write("start with Windows failed: " + e.Message);
            ShowNote("Couldn't change that", "Windows didn't let PuppeTier change its start-up setting.", InfoBarSeverity.Error);
            StartupToggle.IsChecked = Settings.StartsWithWindows;
        }
    }

    /** A click anywhere on a settings card flips its switch (the switch handles clicks on itself). */
    private void SettingCard_Click(object sender, RoutedEventArgs e)
    {
        if (e.OriginalSource != sender) return;
        var toggle = sender == StartupCard ? StartupToggle : TrayToggle;
        toggle.IsChecked = toggle.IsChecked != true;
        toggle.Focus();
    }

    private void Quit_Click(object sender, RoutedEventArgs e) => app.RequestQuit();

    /** "Quit while Jade Peach is connected?" True when the user really wants to quit. */
    public async Task<bool> ConfirmQuitAsync(IReadOnlyList<string> connected)
    {
        var who = connected.Count == 1 ? connected[0] : $"{connected.Count} phones";
        var dialog = new ContentDialog(DialogHost)
        {
            Title = "Quit PuppeTier?",
            Content = new TextBlock
            {
                Text = $"{who} {(connected.Count == 1 ? "is" : "are")} connected. After you quit, {(connected.Count == 1 ? "it" : "they")} can't control your slides until you open PuppeTier again.",
                TextWrapping = TextWrapping.Wrap, FontTypography = FontTypography.Body,
            },
            PrimaryButtonText = "Quit",
            PrimaryButtonAppearance = ControlAppearance.Danger,
            CloseButtonText = app.Settings.KeepInTray ? "Keep running" : "Cancel",
            DefaultButton = ContentDialogButton.Close,
            DialogMaxWidth = 420,
        };
        var result = await dialog.ShowAsync();
        if (result == ContentDialogResult.Primary) { closingConfirmed = true; return true; }
        return false;
    }

    // ---------------------------------------------------------------- notes

    /** Short news at the top. It fades after 8 seconds unless it's an error or `stay` is set; the X closes it. */
    public void ShowNote(string title, string message, InfoBarSeverity severity, bool stay = false)
    {
        NoteBar.Title = title;
        NoteBar.Message = message;
        NoteBar.Severity = severity;
        NoteBar.IsOpen = true;
        noteTimer.Stop();
        if (severity != InfoBarSeverity.Error && !stay) noteTimer.Start();
    }

    /** After an update the window may open much later (from the tray), so this note stays until it's closed. */
    public void ShowUpdated() => ShowNote($"Updated to version {Updater.CurrentText}", "PuppeTier restarted by itself. Your phones reconnect on their own.", InfoBarSeverity.Success, stay: true);

    // ---------------------------------------------------------------- updates

    /** Scroll to the Updates card (from the tray's "Check for updates" or the banner at the top). */
    public void ShowUpdates() => Dispatcher.BeginInvoke(DispatcherPriority.Loaded, new Action(() =>
    {
        // The "Updates" title at the top of the view, so the whole card (and its notes) is in sight.
        var top = UpdatesHeader.TransformToAncestor(Page).Transform(new Point(0, 0)).Y + Page.Margin.Top;
        Scroller.ScrollToVerticalOffset(Math.Max(0, top - 8));
        if (UpdateButton.IsVisible && UpdateButton.IsEnabled) UpdateButton.Focus();
    }));

    private void UpdateBanner_Click(object sender, RoutedEventArgs e) => ShowUpdates();

    private void RefreshUpdates()
    {
        var u = app.Updater;
        string latest = u.Latest?.ToString(3) ?? "";
        UpdateBanner.Visibility = u.State is UpdateState.Available or UpdateState.Downloading ? Visibility.Visible : Visibility.Collapsed;
        UpdateBannerTitle.Text = u.State == UpdateState.Downloading ? $"Downloading version {latest}… {u.Progress:P0}" : $"Version {latest} is ready";
        UpdateRing.Visibility = u.State is UpdateState.Checking or UpdateState.Installing ? Visibility.Visible : Visibility.Collapsed;
        UpdateIcon.Visibility = UpdateRing.Visibility == Visibility.Visible ? Visibility.Collapsed : Visibility.Visible;
        UpdateProgress.Visibility = u.State == UpdateState.Downloading ? Visibility.Visible : Visibility.Collapsed;
        UpdateProgress.Value = u.Progress;
        UpdateNotes.Text = u.Notes;
        UpdateNotes.Visibility = u.State is UpdateState.Available or UpdateState.Downloading && u.Notes.Length > 0 ? Visibility.Visible : Visibility.Collapsed;
        UpdateSecondary.Visibility = Visibility.Collapsed;
        UpdateButton.Visibility = Visibility.Visible;
        UpdateButton.IsEnabled = true;
        UpdateButton.Appearance = ControlAppearance.Secondary;
        UpdateButton.Icon = null;
        UpdateText.Text = u.Message;

        switch (u.State)
        {
            case UpdateState.Idle:
                UpdateIcon.Symbol = SymbolRegular.ArrowSync24;
                UpdateTitle.Text = $"PuppeTier {Updater.CurrentText}";
                UpdateButton.Content = "Check for updates";
                break;
            case UpdateState.Checking:
                UpdateTitle.Text = $"PuppeTier {Updater.CurrentText}";
                UpdateButton.Content = "Checking…";
                UpdateButton.IsEnabled = false;
                break;
            case UpdateState.UpToDate:
                UpdateIcon.Symbol = SymbolRegular.CheckmarkCircle24;
                UpdateTitle.Text = $"PuppeTier {Updater.CurrentText}";
                UpdateText.Text = u.Message + (u.LastChecked is { } when ? $" Checked at {when:HH:mm}." : "");
                UpdateButton.Content = "Check again";
                break;
            case UpdateState.Available:
                UpdateIcon.Symbol = SymbolRegular.ArrowCircleDown24;
                UpdateTitle.Text = $"Version {latest} is available";
                UpdateText.Text = Updater.CanInstall
                    ? $"You have {Updater.CurrentText}. Installing takes a few seconds; PuppeTier restarts and your phones reconnect by themselves."
                    : $"You have {Updater.CurrentText}. Updates are only available in signed releases, so get this one from the release page.";
                if (Updater.CanInstall)
                {
                    UpdateButton.Content = "Install update";
                    UpdateButton.Appearance = ControlAppearance.Primary;
                    UpdateButton.Icon = new SymbolIcon { Symbol = SymbolRegular.ArrowDownload24 };
                }
                else
                {
                    UpdateButton.Content = "Open release page";
                    UpdateButton.Icon = new SymbolIcon { Symbol = SymbolRegular.Open24 };
                    UpdateButton.IsEnabled = u.ReleasePage != null;
                }
                break;
            case UpdateState.Downloading:
                UpdateIcon.Symbol = SymbolRegular.ArrowDownload24;
                UpdateTitle.Text = $"Downloading version {latest}";
                UpdateButton.Content = "Cancel";
                break;
            case UpdateState.Installing:
                UpdateTitle.Text = $"Installing version {latest}";
                UpdateButton.Visibility = Visibility.Collapsed;
                break;
            case UpdateState.Failed:
                UpdateIcon.Symbol = SymbolRegular.ErrorCircle24;
                UpdateTitle.Text = "The update didn't work";
                UpdateButton.Content = "Try again";
                if (u.ReleasePage != null)
                {
                    UpdateSecondary.Content = "Release page";
                    UpdateSecondary.Visibility = Visibility.Visible;
                }
                break;
        }
        AutomationProperties.SetName(UpdateButton, UpdateButton.Content as string ?? "Updates");
    }

    private async void UpdateButton_Click(object sender, RoutedEventArgs e)
    {
        var u = app.Updater;
        switch (u.State)
        {
            case UpdateState.Available when Updater.CanInstall:
                await app.InstallUpdateAsync();
                break;
            case UpdateState.Available:
                OpenReleasePage();
                break;
            case UpdateState.Downloading:
                u.CancelDownload();
                break;
            case UpdateState.Failed when u.Latest != null && u.Latest > Updater.Current && Updater.CanInstall:
                // The check worked, the install didn't: try the install again.
                await u.CheckAsync();
                if (u.State == UpdateState.Available) await app.InstallUpdateAsync();
                break;
            default:
                await u.CheckAsync();
                break;
        }
    }

    private void UpdateSecondary_Click(object sender, RoutedEventArgs e) => OpenReleasePage();

    private void OpenReleasePage()
    {
        var page = app.Updater.ReleasePage;
        if (page == null || !page.StartsWith("https://github.com/", StringComparison.OrdinalIgnoreCase)) return;
        try { Process.Start(new ProcessStartInfo(page) { UseShellExecute = true }); }
        catch (Exception ex) { Log.Write("open release page failed: " + ex.Message); }
    }

    // ---------------------------------------------------------------- snapshot (testing and support)

    /**
     * Renders the window to %TEMP%\PuppeTier\window.png without needing it on screen,
     * and the whole scrolling page, top to bottom at the window's width, to window-full.png.
     */
    public void SaveSnapshot()
    {
        try
        {
            if (Content is not FrameworkElement root || root.ActualWidth < 1) return;
            var folder = System.IO.Path.Combine(System.IO.Path.GetTempPath(), "PuppeTier");
            System.IO.Directory.CreateDirectory(folder);
            Render(root, root.ActualWidth, root.ActualHeight, new Point(0, 0), System.IO.Path.Combine(folder, "window.png"));
            var m = Page.Margin;
            Render(Page, root.ActualWidth, Page.ActualHeight + m.Top + m.Bottom + 48,
                new Point((root.ActualWidth - Page.ActualWidth) / 2, m.Top + 48), System.IO.Path.Combine(folder, "window-full.png"));
        }
        catch (Exception e) { Log.Write($"snapshot failed: {e.Message}"); }
    }

    private static void Render(FrameworkElement element, double width, double height, Point at, string file)
    {
        int w = (int)Math.Ceiling(width), h = (int)Math.Ceiling(height);
        var visual = new DrawingVisual();
        using (var dc = visual.RenderOpen())
        {
            dc.DrawRectangle(new SolidColorBrush(Accent.IsDark ? Color.FromRgb(0x20, 0x20, 0x20) : Color.FromRgb(0xF3, 0xF3, 0xF3)), null, new Rect(0, 0, w, h));
            dc.DrawRectangle(new VisualBrush(element), null, new Rect(at.X, at.Y, element.ActualWidth, element.ActualHeight));
        }
        var bmp = new System.Windows.Media.Imaging.RenderTargetBitmap(w, h, 96, 96, PixelFormats.Pbgra32);
        bmp.Render(visual);
        var png = new System.Windows.Media.Imaging.PngBitmapEncoder();
        png.Frames.Add(System.Windows.Media.Imaging.BitmapFrame.Create(bmp));
        using var stream = System.IO.File.Create(file);
        png.Save(stream);
    }

    // ---------------------------------------------------------------- the hero shape

    private static bool Motion => SystemParameters.ClientAreaAnimation;

    private void BuildHero()
    {
        BackShape.Data = Cookie(12, 0.045);
        BackShape.Fill = new SolidColorBrush(Color.FromArgb(0x38, color.R, color.G, color.B));
        FrontShape.Data = Cookie(9, 0.065);
        FrontShape.Fill = new LinearGradientBrush(Accent.Mix(color, Colors.White, 0.18), color, new Point(0.2, 0), new Point(0.8, 1));
        Ripple.Data = Ripple2.Data = BackShape.Data;
        Ripple.Stroke = Ripple2.Stroke = new SolidColorBrush(Color.FromArgb(0xB0, color.R, color.G, color.B));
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

        // Rings that drift outwards, half a beat apart: "phones nearby can see me".
        Ring(RippleScale, Ripple, TimeSpan.Zero);
        Ring(RippleScale2, Ripple2, TimeSpan.FromSeconds(RingSeconds / 2));
    }

    private const double RingSeconds = 3.6;

    /**
     * One ring: an outline of the back shape that starts exactly on its edge, grows outwards and fades.
     * It fades in over the first moment and out slowly, so it never pops in or cuts across the shapes.
     */
    private static void Ring(ScaleTransform scale, UIElement ring, TimeSpan delay)
    {
        var length = TimeSpan.FromSeconds(RingSeconds);
        var grow = new DoubleAnimation(1.0, 1.22, length)
        {
            BeginTime = delay, RepeatBehavior = RepeatBehavior.Forever, EasingFunction = new QuadraticEase { EasingMode = EasingMode.EaseOut },
        };
        scale.BeginAnimation(ScaleTransform.ScaleXProperty, grow);
        scale.BeginAnimation(ScaleTransform.ScaleYProperty, grow);

        var fade = new DoubleAnimationUsingKeyFrames { BeginTime = delay, RepeatBehavior = RepeatBehavior.Forever, Duration = length };
        fade.KeyFrames.Add(new LinearDoubleKeyFrame(0, KeyTime.FromTimeSpan(TimeSpan.Zero)));
        fade.KeyFrames.Add(new SplineDoubleKeyFrame(0.7, KeyTime.FromTimeSpan(TimeSpan.FromSeconds(RingSeconds * 0.2)), new KeySpline(0.3, 0, 0.4, 1)));
        fade.KeyFrames.Add(new SplineDoubleKeyFrame(0, KeyTime.FromTimeSpan(length), new KeySpline(0.2, 0, 0.6, 1)));
        ring.BeginAnimation(OpacityProperty, fade);
    }

    private bool? ringsOn;

    /** The rings mean "phones nearby can see this laptop": they ease in and out with that, never switch abruptly. */
    private void ShowRings(bool on)
    {
        if (ringsOn == on) return;
        ringsOn = on;
        double target = on && Motion ? 1 : 0;
        Rings.BeginAnimation(OpacityProperty, new DoubleAnimation(target, TimeSpan.FromMilliseconds(700))
        {
            EasingFunction = new SineEase { EasingMode = EasingMode.EaseInOut },
        });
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
        var a = new DoubleAnimation(0.96, 1, TimeSpan.FromMilliseconds(360)) { EasingFunction = new BackEase { Amplitude = 0.4, EasingMode = EasingMode.EaseOut } };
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
}
