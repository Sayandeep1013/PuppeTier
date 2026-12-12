using System;
using System.IO;

namespace PPTier.Core;

/** A small rolling log in %LOCALAPPDATA%\PuppeTier\pptier.log, for "it didn't connect" support questions. */
public static class Log
{
    private static readonly object Gate = new();
    private static readonly string Folder = Settings.TestFolder ?? Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "PuppeTier");
    public static readonly string FilePath = Path.Combine(Folder, "pptier.log");

    public static void Write(string message)
    {
        lock (Gate)
        {
            try
            {
                Directory.CreateDirectory(Folder);
                if (File.Exists(FilePath) && new FileInfo(FilePath).Length > 1_000_000) File.Delete(FilePath);
                File.AppendAllText(FilePath, $"{DateTime.Now:HH:mm:ss.fff} {message}{Environment.NewLine}");
            }
            catch { }
        }
    }
}
