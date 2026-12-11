package me.pafias.putils;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.ChatColor;

import java.util.ArrayList;
import java.util.List;

public final class CC {

    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacyAmpersand();
    /** Like LEGACY, but understands/produces hex colors (&x&r&r&g&g&b&b) so custom colors survive a restart. */
    private static final LegacyComponentSerializer LEGACY_HEX = LegacyComponentSerializer.builder()
            .character('&')
            .hexColors()
            .useUnusualXRepeatedCharacterHexFormat()
            .build();

    private CC() {
    }

    /** Translates &-codes to section-sign color codes. */
    public static String t(String text) {
        return text == null ? null : ChatColor.translateAlternateColorCodes('&', text);
    }

    /** Formats the text with String.format, then translates &-codes. */
    public static String tf(String text, Object... args) {
        return t(String.format(text, args));
    }

    /** Parses &-codes into an Adventure Component (non-italic by default). */
    public static Component a(String text) {
        if (text == null) return Component.empty();
        return LEGACY.deserialize(text).decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }

    public static Component af(String text, Object... args) {
        return a(args == null || args.length == 0 ? text : String.format(text, args));
    }

    public static List<Component> af(List<String> lines) {
        final List<Component> result = new ArrayList<>();
        if (lines != null) {
            for (String line : lines) result.add(a(line));
        }
        return result;
    }

    /** Joins lines (Strings or Components) with newlines. */
    public static Component multiLine(Object... lines) {
        final List<Component> components = new ArrayList<>();
        for (Object line : lines) {
            if (line instanceof Component component) components.add(component);
            else components.add(a(line == null ? "" : line.toString()));
        }
        return Component.join(JoinConfiguration.newlines(), components);
    }

    /** Serializes a Component back to &-code text. */
    public static String serialize(Component component) {
        return component == null ? "" : LEGACY.serialize(component);
    }

    /** Same as {@link #a(String)}, but also parses hex colors written as &x&r&r&g&g&b&b or &#rrggbb. */
    public static Component aHex(String text) {
        if (text == null) return Component.empty();
        return LEGACY_HEX.deserialize(text).decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }

    /** Same as {@link #serialize(Component)}, but keeps hex colors. */
    public static String serializeHex(Component component) {
        return component == null ? "" : LEGACY_HEX.serialize(component);
    }
}
