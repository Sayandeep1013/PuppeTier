using System;
using System.Collections.Generic;
using System.Linq;

namespace PPTier.Core;

/** LocalSend-style names ("Blue Kiwi"). Same word lists as the phone app, so the two feel like a pair. */
public sealed record FriendlyName(string ColorWord, string Produce)
{
    public string Text => $"{ColorWord} {Produce}";
    public string Hex => Colors[ColorWord];

    private static readonly Dictionary<string, string> Colors = new()
    {
        ["Red"] = "#E5393B", ["Crimson"] = "#C2185B", ["Coral"] = "#FF7A59", ["Orange"] = "#FF8F1F",
        ["Golden"] = "#F2B51D", ["Lime"] = "#8BC34A", ["Green"] = "#2FB34A", ["Mint"] = "#3CCB9A",
        ["Teal"] = "#00A6A6", ["Sky"] = "#3BA7F5", ["Blue"] = "#3F51E6", ["Indigo"] = "#5B4BDB",
        ["Violet"] = "#8E5CF7", ["Purple"] = "#9C27B0", ["Pink"] = "#F06292", ["Ruby"] = "#D81B60",
        ["Amber"] = "#FFB300", ["Jade"] = "#00A86B",
    };

    private static readonly string[] ProduceWords =
    {
        "Tomato", "Chili", "Mango", "Kiwi", "Papaya", "Guava", "Lychee", "Cherry", "Peach", "Melon",
        "Pepper", "Radish", "Carrot", "Olive", "Fig", "Grape", "Apple", "Banana", "Coconut", "Pumpkin",
        "Pear", "Plum", "Berry", "Apricot", "Pineapple", "Avocado", "Beetroot", "Onion",
    };

    public static FriendlyName Random()
    {
        var keys = Colors.Keys.ToArray();
        return new FriendlyName(keys[System.Random.Shared.Next(keys.Length)], ProduceWords[System.Random.Shared.Next(ProduceWords.Length)]);
    }

    public static string? ColorOf(string name)
    {
        var word = name.Split(' ', 2)[0];
        return Colors.TryGetValue(word, out var hex) ? hex : null;
    }
}
