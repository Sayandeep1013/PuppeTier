using System;
using System.Diagnostics;
using System.IO;
using System.Linq;
using System.Net;
using System.Net.Http;
using System.Runtime.InteropServices;
using System.Security.Cryptography.X509Certificates;
using System.Text.Json;
using System.Threading;
using System.Threading.Tasks;

namespace PPTier.Core;

public enum UpdateState { Idle, Checking, UpToDate, Available, Downloading, Installing, Failed }

/**
 * Keeps PuppeTier up to date from GitHub Releases, without leaving the app.
 * Asks GitHub for the latest release, downloads PuppeTier.exe next to the running one, checks that it's signed by
 * the same certificate as this copy, then swaps the files and restarts. Nothing about the user is sent anywhere.
 */
public sealed class Updater
{
    /** For testing the whole update on one PC, PUPPETIER_UPDATE_URL can point at a local copy of the release JSON. The signature check still applies. */
    private static readonly string LatestUrl = Environment.GetEnvironmentVariable("PUPPETIER_UPDATE_URL") is { } test && test.StartsWith("http://127.0.0.1:", StringComparison.Ordinal)
        ? test
        : "https://api.github.com/repos/Sayandeep1013/PuppeTier/releases/latest";
    private const string AssetName = "PuppeTier.exe";
    private static readonly TimeSpan FirstCheck = TimeSpan.FromSeconds(10), Every = TimeSpan.FromHours(6);

    private static readonly HttpClient Http = MakeClient();

    public UpdateState State { get; private set; } = UpdateState.Idle;
    /** A plain sentence for the window: what's going on, or what went wrong. */
    public string Message { get; private set; } = "PuppeTier checks for updates by itself.";
    public Version? Latest { get; private set; }
    public string Notes { get; private set; } = "";
    public string? ReleasePage { get; private set; }
    /** 0..1 while downloading. */
    public double Progress { get; private set; }
    public DateTime? LastChecked { get; private set; }

    /** Raised on any thread. */
    public event Action? Changed;

    public static Version Current { get; } = Trim(typeof(Updater).Assembly.GetName().Version ?? new Version(1, 0, 0));
    public static string CurrentText => Current.ToString(3);

    /** The certificate this copy is signed with. Without one (a test build) PuppeTier can't trust a download. */
    public static string? Signer { get; } = SignerOf(Environment.ProcessPath);
    public static bool CanInstall => Signer != null;

    private string? assetUrl;
    private long assetSize;
    private CancellationTokenSource? download;
    private int busy;

    // ---------------------------------------------------------------- checking

    /** Checks 10 seconds after start, then every 6 hours, quietly. */
    public void StartBackgroundChecks() => Task.Run(async () =>
    {
        await Task.Delay(FirstCheck);
        while (true)
        {
            if (State is not (UpdateState.Downloading or UpdateState.Installing or UpdateState.Available)) await CheckAsync(quiet: true);
            await Task.Delay(Every);
        }
    });

    /** Asks GitHub for the newest release. A quiet check that fails leaves the window as it was. */
    public async Task CheckAsync(bool quiet = false)
    {
        if (Interlocked.CompareExchange(ref busy, 1, 0) != 0) return;
        var before = (State, Message);
        try
        {
            if (!quiet) Set(UpdateState.Checking, "Checking for updates…");
            Log.Write("update: checking " + LatestUrl);
            using var timeout = new CancellationTokenSource(TimeSpan.FromSeconds(30));
            using var response = await Http.GetAsync(LatestUrl, timeout.Token);
            LastChecked = DateTime.Now;
            if (response.StatusCode == HttpStatusCode.NotFound)
            {
                Log.Write("update: no release published yet");
                Set(UpdateState.UpToDate, "No updates have been published yet.");
                return;
            }
            if (response.StatusCode is HttpStatusCode.Forbidden or HttpStatusCode.TooManyRequests)
                throw new UpdateException("GitHub is busy right now. Try again in a few minutes.");
            response.EnsureSuccessStatusCode();

            using var json = JsonDocument.Parse(await response.Content.ReadAsStringAsync());
            var root = json.RootElement;
            var tag = root.GetProperty("tag_name").GetString() ?? "";
            if (!Version.TryParse(tag.TrimStart('v', 'V'), out var latest)) throw new UpdateException($"The latest release has an odd version ({tag}).");
            latest = Trim(latest);
            var asset = root.TryGetProperty("assets", out var assets)
                ? assets.EnumerateArray().FirstOrDefault(a => string.Equals(a.GetProperty("name").GetString(), AssetName, StringComparison.OrdinalIgnoreCase))
                : default;
            Log.Write($"update: latest is {latest}, running {Current}");

            if (latest <= Current)
            {
                Latest = latest;
                Set(UpdateState.UpToDate, "You have the latest version.");
                return;
            }
            if (asset.ValueKind != JsonValueKind.Object) throw new UpdateException($"Version {latest.ToString(3)} has no Windows download yet.");

            Latest = latest;
            Notes = ShortNotes(root.TryGetProperty("body", out var body) ? body.GetString() : null);
            ReleasePage = root.TryGetProperty("html_url", out var page) ? page.GetString() : null;
            assetUrl = asset.GetProperty("browser_download_url").GetString();
            assetSize = asset.TryGetProperty("size", out var size) ? size.GetInt64() : 0;
            Set(UpdateState.Available, CanInstall
                ? $"Version {latest.ToString(3)} is ready to install."
                : $"Version {latest.ToString(3)} is out. Updates are only available in signed releases, so download it from the release page.");
        }
        catch (Exception e)
        {
            Log.Write("update: check failed: " + e.Message);
            if (quiet) { (State, Message) = before; Changed?.Invoke(); }
            else Set(UpdateState.Failed, e is UpdateException ? e.Message : "Couldn't reach GitHub. Check the internet connection and try again.");
        }
        finally { Interlocked.Exchange(ref busy, 0); }
    }

    // ---------------------------------------------------------------- installing

    /** Downloads, verifies and swaps in the new version. On success it returns true and the caller restarts PuppeTier. */
    public async Task<bool> DownloadAndSwapAsync()
    {
        if (State != UpdateState.Available || assetUrl == null || Latest == null) return false;
        if (!CanInstall) { Set(UpdateState.Available, "Updates are only available in signed releases."); return false; }
        if (Interlocked.CompareExchange(ref busy, 1, 0) != 0) return false;

        var exe = Environment.ProcessPath!;
        var folder = Path.GetDirectoryName(exe)!;
        var fresh = exe + ".new";
        download = new CancellationTokenSource();
        try
        {
            if (!CanWrite(folder))
                throw new UpdateException($"PuppeTier can't update itself in “{folder}”. Move PuppeTier.exe to your Desktop or Documents folder, open it from there and try again.");

            Progress = 0;
            Set(UpdateState.Downloading, $"Downloading version {Latest.ToString(3)}…");
            Log.Write($"update: downloading {assetUrl} to {fresh}");
            TryDelete(fresh);
            using (var response = await Http.GetAsync(assetUrl, HttpCompletionOption.ResponseHeadersRead, download.Token))
            {
                response.EnsureSuccessStatusCode();
                long total = response.Content.Headers.ContentLength ?? assetSize;
                await using var from = await response.Content.ReadAsStreamAsync(download.Token);
                await using var to = new FileStream(fresh, FileMode.Create, FileAccess.Write, FileShare.None, 1 << 16, true);
                var buffer = new byte[1 << 16];
                long done = 0, lastReport = 0;
                int read;
                while ((read = await from.ReadAsync(buffer, download.Token)) > 0)
                {
                    await to.WriteAsync(buffer.AsMemory(0, read), download.Token);
                    done += read;
                    if (total > 0 && done - lastReport > total / 100)
                    {
                        lastReport = done;
                        Progress = Math.Min(1, (double)done / total);
                        Set(UpdateState.Downloading, $"Downloading version {Latest.ToString(3)}… {Progress:P0}");
                    }
                }
                if (assetSize > 0 && done != assetSize) throw new UpdateException("The download was incomplete. Try again.");
            }
            Log.Write("update: downloaded, verifying");
            Progress = 1;
            Set(UpdateState.Installing, "Checking the download…");

            var problem = Verify(fresh);
            if (problem != null) { TryDelete(fresh); throw new UpdateException(problem); }

            Set(UpdateState.Installing, $"Installing version {Latest.ToString(3)}…");
            var old = exe + ".old";
            TryDelete(old);
            File.Move(exe, old);  // Windows lets a running program be renamed, not overwritten
            try { File.Move(fresh, exe); }
            catch { File.Move(old, exe); throw; }
            Log.Write($"update: swapped in {Latest}; restarting");
            return true;
        }
        catch (OperationCanceledException) when (download?.IsCancellationRequested == true)
        {
            Log.Write("update: download cancelled");
            TryDelete(fresh);
            Set(UpdateState.Available, $"Version {Latest.ToString(3)} is ready to install.");
            return false;
        }
        catch (Exception e)
        {
            Log.Write("update: install failed: " + e);
            TryDelete(fresh);
            Set(UpdateState.Failed, e switch
            {
                UpdateException => e.Message,
                HttpRequestException or TaskCanceledException => "The download stopped. Check the internet connection and try again.",
                UnauthorizedAccessException or IOException => $"PuppeTier couldn't replace its own file in “{folder}”. Try again, or download the new version from the release page.",
                _ => "The update didn't work: " + e.Message,
            });
            return false;
        }
        finally
        {
            download?.Dispose();
            download = null;
            Interlocked.Exchange(ref busy, 0);
        }
    }

    public void CancelDownload() => download?.Cancel();

    /** Starts the new copy. It waits for this process to end before it takes over Bluetooth. */
    public static void Relaunch(bool tray)
    {
        var args = $"--updated --wait-pid {Environment.ProcessId}" + (tray ? " --tray" : "");
        Process.Start(new ProcessStartInfo(Environment.ProcessPath!, args) { UseShellExecute = false });
    }

    /** After an update: wait for the old copy to quit, then tidy up its file. */
    public static void FinishUpdate(string[] args)
    {
        int i = Array.IndexOf(args, "--wait-pid");
        if (i >= 0 && i + 1 < args.Length && int.TryParse(args[i + 1], out var pid))
        {
            try { using var p = Process.GetProcessById(pid); p.WaitForExit(15000); }
            catch (ArgumentException) { /* already gone */ }
            catch (Exception e) { Log.Write("update: waiting for the old copy: " + e.Message); }
        }
        var old = Environment.ProcessPath + ".old";
        for (int attempt = 0; attempt < 10 && File.Exists(old); attempt++)
        {
            if (TryDelete(old)) break;
            Thread.Sleep(300);
        }
        TryDelete(Environment.ProcessPath + ".new");
    }

    /** null when the file is intact and signed by the same certificate as this copy; otherwise why not. */
    public static string? Verify(string path)
    {
        using (var head = File.OpenRead(path))
            if (head.Length < 2 || head.ReadByte() != 'M' || head.ReadByte() != 'Z') return "The download isn't a Windows program.";

        uint trust = WinTrust.Check(path);
        Log.Write($"update: WinVerifyTrust = 0x{trust:X8}");
        // Our free certificate isn't from a public authority, so Windows can't vouch for whose it is ("untrusted root"),
        // but it has already checked that the file wasn't changed since it was signed. Whose it is, we check ourselves below.
        if (trust is not (0 or WinTrust.CertUntrustedRoot or WinTrust.CertChaining))
            return trust switch
            {
                WinTrust.NoSignature => "The download isn't signed, so PuppeTier didn't install it.",
                WinTrust.BadDigest => "The download was changed or damaged, so PuppeTier didn't install it.",
                _ => $"Windows couldn't check the download's signature (0x{trust:X8}), so PuppeTier didn't install it.",
            };
        var signer = SignerOf(path);
        Log.Write($"update: signer {signer ?? "none"}, ours {Signer ?? "none"}");
        if (signer == null || !string.Equals(signer, Signer, StringComparison.OrdinalIgnoreCase))
            return "The download is signed by someone else, so PuppeTier didn't install it.";
        return null;
    }

    // ---------------------------------------------------------------- helpers

    private void Set(UpdateState state, string message)
    {
        State = state;
        Message = message;
        Changed?.Invoke();
    }

    private static string? SignerOf(string? path)
    {
        if (string.IsNullOrEmpty(path) || !File.Exists(path)) return null;
        try
        {
#pragma warning disable SYSLIB0057
            using var cert = new X509Certificate2(X509Certificate.CreateFromSignedFile(path));
#pragma warning restore SYSLIB0057
            return cert.Thumbprint;
        }
        catch { return null; }  // not signed
    }

    private static bool CanWrite(string folder)
    {
        var probe = Path.Combine(folder, $".puppetier-{Guid.NewGuid():N}.tmp");
        try { File.WriteAllBytes(probe, Array.Empty<byte>()); File.Delete(probe); return true; }
        catch { return false; }
    }

    private static bool TryDelete(string path)
    {
        try { if (File.Exists(path)) File.Delete(path); return true; }
        catch { return false; }
    }

    private static Version Trim(Version v) => new(v.Major, Math.Max(0, v.Minor), Math.Max(0, v.Build));

    /**
     * The release notes' opening summary for the update card: the lines before the first heading, as plain text.
     * Markdown tables, HTML, links and emphasis are dropped, so the card never shows raw Markdown.
     */
    private static string ShortNotes(string? body)
    {
        if (string.IsNullOrWhiteSpace(body)) return "";
        var all = body.Replace("\r", "").Split('\n').Select(l => l.Trim()).ToList();
        var heading = all.FindIndex(l => l.StartsWith('#'));
        if (heading > 0) all = all.Take(heading).ToList();
        var lines = all
            .Where(l => l.Length > 0 && !l.StartsWith('#') && !l.StartsWith('|') && !l.StartsWith('<') && !l.StartsWith("```") && !l.StartsWith("**Full Changelog"))
            .Select(l => System.Text.RegularExpressions.Regex.Replace(l, @"\[([^\]]+)\]\([^)]*\)", "$1").Replace("**", "").Replace("`", ""))
            .Select(l => l.StartsWith("- ") || l.StartsWith("* ") ? "• " + l[2..] : l)
            .Take(4);
        var text = string.Join("\n", lines);
        return text.Length > 320 ? text[..317].TrimEnd() + "…" : text;
    }

    private static HttpClient MakeClient()
    {
        var c = new HttpClient { Timeout = TimeSpan.FromMinutes(10) };
        c.DefaultRequestHeaders.UserAgent.ParseAdd("PuppeTier-Updater");
        c.DefaultRequestHeaders.Accept.ParseAdd("application/vnd.github+json");
        return c;
    }

    private sealed class UpdateException(string message) : Exception(message);

    /** Authenticode check of a file, with no UI and no network revocation lookups. */
    private static class WinTrust
    {
        public const uint NoSignature = 0x800B0100, BadDigest = 0x80096010, CertUntrustedRoot = 0x800B0109, CertChaining = 0x800B010A;

        private static readonly Guid GenericVerifyV2 = new("00AAC56B-CD44-11d0-8CC2-00C04FC295EE");

        [StructLayout(LayoutKind.Sequential, CharSet = CharSet.Unicode)]
        private struct FileInfo
        {
            public uint cbStruct;
            public string pcwszFilePath;
            public IntPtr hFile;
            public IntPtr pgKnownSubject;
        }

        [StructLayout(LayoutKind.Sequential)]
        private struct Data
        {
            public uint cbStruct;
            public IntPtr pPolicyCallbackData;
            public IntPtr pSIPClientData;
            public uint dwUIChoice;
            public uint fdwRevocationChecks;
            public uint dwUnionChoice;
            public IntPtr pFile;
            public uint dwStateAction;
            public IntPtr hWVTStateData;
            public IntPtr pwszURLReference;
            public uint dwProvFlags;
            public uint dwUIContext;
            public IntPtr pSignatureSettings;
        }

        [DllImport("wintrust.dll", ExactSpelling = true, SetLastError = false)]
        private static extern uint WinVerifyTrust(IntPtr hwnd, [MarshalAs(UnmanagedType.LPStruct)] Guid action, ref Data data);

        public static uint Check(string path)
        {
            var file = new FileInfo { cbStruct = (uint)Marshal.SizeOf<FileInfo>(), pcwszFilePath = path };
            IntPtr pFile = Marshal.AllocHGlobal(Marshal.SizeOf<FileInfo>());
            try
            {
                Marshal.StructureToPtr(file, pFile, false);
                var data = new Data
                {
                    cbStruct = (uint)Marshal.SizeOf<Data>(),
                    dwUIChoice = 2,            // WTD_UI_NONE
                    fdwRevocationChecks = 0,   // WTD_REVOKE_NONE
                    dwUnionChoice = 1,         // WTD_CHOICE_FILE
                    pFile = pFile,
                    dwStateAction = 1,         // WTD_STATEACTION_VERIFY
                    dwProvFlags = 0x80 | 0x1000, // WTD_REVOCATION_CHECK_NONE | WTD_CACHE_ONLY_URL_RETRIEVAL
                };
                uint result = WinVerifyTrust(new IntPtr(-1), GenericVerifyV2, ref data);
                data.dwStateAction = 2;        // WTD_STATEACTION_CLOSE
                WinVerifyTrust(new IntPtr(-1), GenericVerifyV2, ref data);
                return result;
            }
            finally
            {
                Marshal.DestroyStructure<FileInfo>(pFile);
                Marshal.FreeHGlobal(pFile);
            }
        }
    }
}
