using System;
using System.Drawing;
using System.Linq;
using System.Threading;
using System.Threading.Tasks;
using System.Windows;
using System.Windows.Threading;
using PPTier.Core;
using Forms = System.Windows.Forms;

namespace PPTier;

public partial class App : System.Windows.Application
{
    public Settings Settings { get; private set; } = null!;
    public Presenter Presenter { get; private set; } = null!;
    /** Every phone, and who may control the slides. */
    public PhoneHub Hub { get; private set; } = null!;
    /** The two ways in: Bluetooth, and any network the phone and laptop share. */
    public BleServer Ble { get; private set; } = null!;
    public LanServer Lan { get; private set; } = null!;
    public Updater Updater { get; } = new();

    private Mutex? single;
    private EventWaitHandle? showSignal;
    private Forms.NotifyIcon? tray;
    private Forms.ToolStripMenuItem? updateItem;
    private MainWindow? window;
    private bool quitting;
    private bool askLater; // a phone asked during a show: bring the question up when the show ends
    private DispatcherTimer? askTimer;
    private DateTime askedOverShow;
    public bool Quitting => quitting;

    protected override void OnStartup(StartupEventArgs e)
    {
        base.OnStartup(e);

        // Just updated: the old copy is still quitting. Let it go first, then tidy up its file.
        bool updated = e.Args.Contains("--updated");
        if (updated) Updater.FinishUpdate(e.Args);

        // Only one PuppeTier at a time: a second double-click just brings the window back.
        single = new Mutex(true, "PPTier.Windows.SingleInstance", out bool first);
        showSignal = new EventWaitHandle(false, EventResetMode.AutoReset, "PPTier.Windows.Show");
        if (!first)
        {
            showSignal.Set();
            Shutdown();
            return;
        }
        if (!updated) Updater.FinishUpdate(Array.Empty<string>());  // a leftover PuppeTier.exe.old from an earlier update
        new Thread(() => { while (showSignal.WaitOne()) Dispatcher.Invoke(ShowWindow); }) { IsBackground = true }.Start();
        // For testing and support: another process can ask for a picture of the window (rendered off-screen).
        var snapSignal = new EventWaitHandle(false, EventResetMode.AutoReset, "PPTier.Windows.Snapshot");
        new Thread(() => { while (snapSignal.WaitOne()) Dispatcher.Invoke(() => window?.SaveSnapshot()); }) { IsBackground = true }.Start();

        Settings = Settings.Load();
        Presenter = new Presenter();
        Hub = new PhoneHub(Settings, Presenter);
        Ble = new BleServer(Settings, Hub);
        Lan = new LanServer(Settings, Hub);
        Log.Write($"PuppeTier {Updater.CurrentText} starting{(updated ? " (just updated)" : "")}; signed: {Updater.CanInstall}");

        tray = new Forms.NotifyIcon
        {
            Icon = Icon.ExtractAssociatedIcon(Environment.ProcessPath!) ?? SystemIcons.Application,
            Text = $"PuppeTier · {Settings.Name}",
            Visible = true,
            ContextMenuStrip = new Forms.ContextMenuStrip(),
        };
        var open = new Forms.ToolStripMenuItem("Open PuppeTier", null, (_, _) => ShowWindow()) { Font = new Font(Forms.Control.DefaultFont, System.Drawing.FontStyle.Bold) };
        updateItem = new Forms.ToolStripMenuItem("Check for updates", null, (_, _) => ShowUpdates());
        tray.ContextMenuStrip.Items.Add(open);
        tray.ContextMenuStrip.Items.Add(updateItem);
        tray.ContextMenuStrip.Items.Add(new Forms.ToolStripSeparator());
        tray.ContextMenuStrip.Items.Add("Quit PuppeTier", null, (_, _) => RequestQuit());
        tray.MouseClick += (_, a) => { if (a.Button == Forms.MouseButtons.Left) ShowWindow(); };
        tray.BalloonTipClicked += (_, _) => ShowWindow();

        Hub.ApprovalNeeded += phone => Dispatcher.BeginInvoke(() => AskAbout(phone));
        Hub.Changed += () => Dispatcher.BeginInvoke(() => { UpdateTray(); Screens.KeepAwake(Hub.Phones.Any(p => p.Authed)); });
        Presenter.Changed += _ => Dispatcher.BeginInvoke(AskNow);
        Updater.Changed += () => Dispatcher.BeginInvoke(UpdateTray);

        window = new MainWindow(this);
        bool hidden = e.Args.Contains("--tray");
        if (!hidden) window.Show();
        if (updated)
        {
            window.ShowUpdated();
            if (hidden) tray.ShowBalloonTip(4000, "PuppeTier is up to date", $"Now on version {Updater.CurrentText}.", Forms.ToolTipIcon.Info);
        }

        Presenter.Start();
        _ = Task.Run(Hub.RunAsync);
        _ = Ble.RunAsync();
        _ = Task.Run(Lan.RunAsync);
        Updater.StartBackgroundChecks();
    }

    /**
     * A new phone wants to connect. Normally the window pops up to ask. During a live show that someone is already
     * steering, it doesn't: the audience would see it. The question waits in the window, and the tray icon says so.
     */
    private void AskAbout(Phone phone)
    {
        if (quitting) return;
        bool steered = Hub.Phones.Any(p => p.Authed), showing = Presenter.InShow || Screens.FullScreen;
        // Without a connected phone this may well be the presenter's own, so the window does come up then,
        // but a stranger who keeps asking can't make it jump up again and again.
        if (showing && (steered || DateTime.UtcNow - askedOverShow < TimeSpan.FromMinutes(2)))
        {
            askLater = true;
            askTimer ??= new DispatcherTimer(TimeSpan.FromSeconds(3), DispatcherPriority.Background, (_, _) => AskNow(), Dispatcher);
            askTimer.Start();
            UpdateTray();
            return;
        }
        if (showing) askedOverShow = DateTime.UtcNow;
        ShowWindow();
        tray?.ShowBalloonTip(5000, "PuppeTier", $"{phone.Name} wants to control your slides.", Forms.ToolTipIcon.Info);
    }

    /** The show is over: bring up the question that waited, if that phone is still there. */
    private void AskNow()
    {
        if (!askLater || Presenter.InShow || Screens.FullScreen) return;
        askLater = false;
        askTimer?.Stop();
        if (Hub.Phones.FirstOrDefault(p => p.Pending) is { } phone) AskAbout(phone);
    }

    public void ShowWindow()
    {
        if (window == null) return;
        window.Show();
        if (window.WindowState == WindowState.Minimized) window.WindowState = WindowState.Normal;
        window.Activate();
        window.Topmost = true;  // pop above PowerPoint once, then behave normally
        window.Topmost = false;
        window.Focus();
    }

    /** From the tray: open the window at the Updates card and check (or show the update that's waiting). */
    private void ShowUpdates()
    {
        ShowWindow();
        window?.ShowUpdates();
        if (Updater.State is not (UpdateState.Available or UpdateState.Downloading or UpdateState.Installing)) _ = Updater.CheckAsync();
    }

    private void UpdateTray()
    {
        if (updateItem == null || tray == null) return;
        bool waiting = Updater.State == UpdateState.Available && Updater.Latest != null;
        updateItem.Text = waiting ? $"Install update {Updater.Latest!.ToString(3)}…" : Updater.State == UpdateState.Downloading ? "Downloading update…" : "Check for updates";
        var asking = Hub.Phones.FirstOrDefault(p => p.Pending);
        var name = asking?.Name is { Length: > 30 } longName ? longName[..30] + "…" : asking?.Name; // Windows limits this text
        tray.Text = asking != null ? $"PuppeTier · {name} wants to connect"
            : waiting ? $"PuppeTier · {Settings.Name} · update ready" : $"PuppeTier · {Settings.Name}";
    }

    /** Closing the window keeps PuppeTier in the tray, so the phone stays connected. */
    public void HideToTray()
    {
        window?.Hide();
        if (!Settings.TrayTipShown && tray != null)
        {
            tray.ShowBalloonTip(4000, "PuppeTier is still running", "Your phone stays connected. Find PuppeTier here in the tray.", Forms.ToolTipIcon.Info);
            Settings.TrayTipShown = true;
            Settings.Save();
        }
    }

    /** Quit, but ask first while a phone is connected: quitting takes the remote away mid-talk. */
    public async void RequestQuit()
    {
        if (quitting || window == null) return;
        var connected = Hub.Phones.Where(p => p.Authed).Select(p => p.Name).ToList();
        if (connected.Count > 0)
        {
            ShowWindow();
            if (!await window.ConfirmQuitAsync(connected)) return;
        }
        Quit();
    }

    public void Quit()
    {
        if (quitting) return;
        quitting = true;
        Log.Write("quitting");
        Hub?.Stop();
        Ble?.Stop();
        Lan?.Stop();
        if (tray != null) { tray.Visible = false; tray.Dispose(); tray = null; }
        Shutdown();
    }

    /** Downloads and checks the update, then hands over to the new copy. */
    public async Task InstallUpdateAsync()
    {
        if (!await Updater.DownloadAndSwapAsync()) return;
        bool hidden = window?.IsVisible != true;
        try
        {
            // The new copy waits for this one to end before it starts Bluetooth, so starting it first is safe.
            Updater.Relaunch(hidden);
        }
        catch (Exception e)
        {
            // The new version is already in place; it just didn't start. The next start runs it.
            Log.Write("update: relaunch failed: " + e.Message);
            window?.ShowNote("Update installed", "Quit PuppeTier and open it again to finish.", Wpf.Ui.Controls.InfoBarSeverity.Warning);
            return;
        }
        Quit();
    }
}
