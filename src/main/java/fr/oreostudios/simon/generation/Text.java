package fr.oreostudios.simon.generation;

import java.util.*;
import java.util.regex.Pattern;

/** Chest menus only understand & codes, hex, gradients and rainbow. Models and people often write MiniMessage. */
final class Text {
    private static final Map<String, String> CODES = Map.ofEntries(
            Map.entry("black", "&0"), Map.entry("dark_blue", "&1"), Map.entry("dark_green", "&2"), Map.entry("dark_aqua", "&3"),
            Map.entry("dark_red", "&4"), Map.entry("dark_purple", "&5"), Map.entry("gold", "&6"), Map.entry("gray", "&7"), Map.entry("grey", "&7"),
            Map.entry("dark_gray", "&8"), Map.entry("dark_grey", "&8"), Map.entry("blue", "&9"), Map.entry("green", "&a"), Map.entry("aqua", "&b"),
            Map.entry("red", "&c"), Map.entry("light_purple", "&d"), Map.entry("yellow", "&e"), Map.entry("white", "&f"),
            Map.entry("bold", "&l"), Map.entry("b", "&l"), Map.entry("italic", "&o"), Map.entry("i", "&o"), Map.entry("underlined", "&n"),
            Map.entry("u", "&n"), Map.entry("strikethrough", "&m"), Map.entry("st", "&m"), Map.entry("obfuscated", "&k"), Map.entry("reset", "&r"));
    private static final Pattern TAG = Pattern.compile("<(/?)(#[0-9a-fA-F]{6}|(?i:" + String.join("|", CODES.keySet()) + "))>");

    static boolean hasTags(String text) {
        return TAG.matcher(text).find();
    }

    static String legacy(String text) {
        if (text == null) return "";
        return TAG.matcher(text.replace('§', '&')).replaceAll(m -> !m.group(1).isEmpty() ? "" : m.group(2).startsWith("#") ? "&" + m.group(2)
                : CODES.get(m.group(2).toLowerCase(Locale.ROOT))).replaceAll("[\\r\\n]+", " ").strip();
    }

    /** Without a colour Minecraft shows names and lore in italics. */
    static String legacy(String text, String colour) {
        String result = legacy(text);
        return result.isEmpty() || result.startsWith("&") || result.startsWith("<") ? result : colour + result;
    }

    private Text() {}
}
