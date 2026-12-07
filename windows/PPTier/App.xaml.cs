using System;
using System.Drawing;
using System.Linq;
using System.Threading;
using System.Windows;
using PPTier.Core;
using Forms = System.Windows.Forms;

namespace PPTier;

public partial class App : System.Windows.Application
{
    public Settings Settings { get; private set; } = null!;
    public Presenter Presenter { get; private set; } = null!;
    public BleServer Ble { get; private set; } = null!;

    private Mutex? single;
    private EventWaitHandle? showSignal;
    private Forms.NotifyIcon? tray;
    private MainWindow? window;

    protected override void OnStartup(StartupEventArgs e)
    {
        base.OnStartup(e);

        // Only one PuppeTier at a time: a second double-click just brings the window back.
        single = new Mutex(true, "PPTier.Windows.SingleInstance", out bool first);
        showSignal = new EventWaitHandle(false, EventResetMode.AutoReset, "PPTier.Windows.Show");
        if (!first)
        {
            showSignal.Set();
            Shutdown();
            return;
        }
        new Thread(() => { while (showSignal.WaitOne()) Dispatcher.Invoke(ShowWindow); }) { IsBackground = true }.Start();
        // For testing and support: another process can ask for a picture of the window (rendered off-screen).
        var snapSignal = new EventWaitHandle(false, EventResetMode.AutoReset, "PPTier.Windows.Snapshot");
        new Thread(() => { while (snapSignal.WaitOne()) Dispatcher.Invoke(() => window?.SaveSnapshot()); }) { IsBackground = true }.Start();

        Settings = Settings.Load();
        Presenter = new Presenter();
        Ble = new BleServer(Settings, Presenter);

        tray = new Forms.NotifyIcon
        {
            Icon = Icon.ExtractAssociatedIcon(Environment.ProcessPath!) ?? SystemIcons.Application,
            Text = $"PuppeTier · {Settings.Name}",
            Visible = true,
            ContextMenuStrip = new Forms.ContextMenuStrip(),
        };
        tray.ContextMenuStrip.Items.Add("Open PuppeTier", null, (_, _) => ShowWindow());
        tray.ContextMenuStrip.Items.Add("Quit", null, (_, _) => Quit());
        tray.MouseClick += (_, a) => { if (a.Button == Forms.MouseButtons.Left) ShowWindow(); };

        Ble.ApprovalNeeded += phone => Dispatcher.Invoke(() =>
        {
            ShowWindow();
            tray.ShowBalloonTip(5000, "PuppeTier", $"{phone.Name} wants to control your slides.", Forms.ToolTipIcon.Info);
        });

        window = new MainWindow(this);
        if (!e.Args.Contains("--tray")) window.Show();

        Presenter.Start();
        _ = Ble.RunAsync();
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

    public void Quit()
    {
        if (tray != null) { tray.Visible = false; tray.Dispose(); }
        Shutdown();
    }
}
