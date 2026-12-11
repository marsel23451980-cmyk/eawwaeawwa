package me.pafias.pffa.branding;

import me.pafias.pffa.pFFA;
import me.pafias.putils.Tasks;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Shows the server address (eu.ffa.gg) in the action bar of every player, all the time:
 * lobby, FFA arenas, duels, combat, spectating... in every world.
 * <p>
 * The text has an animated, moving gradient and (optionally) a fancy "small caps" font.
 * Everything is configurable in the "branding" section of config.yml, and all keys have
 * built-in defaults so it also works with an old config.yml that does not have the section yet.
 */
public class BrandingManager {

    private static final String SMALL_CAPS_SOURCE = "abcdefghijklmnopqrstuvwxyz";
    private static final String SMALL_CAPS_TARGET = "ᴀʙᴄᴅᴇꜰɢʜɪᴊᴋʟᴍɴᴏᴘǫʀꜱᴛᴜᴠᴡxʏᴢ";

    private final pFFA plugin;

    private boolean enabled;
    private String prefix;
    private String suffix;
    private String displayText;
    private boolean bold;
    private Key font;
    private List<TextColor> palette;
    private double speed;
    private Set<String> worlds;

    private BukkitTask task;
    private double offset = 0.0;

    public BrandingManager(pFFA plugin) {
        this.plugin = plugin;
        load();
        if (!enabled) {
            plugin.getLogger().info("Branding is disabled in the config.");
            return;
        }
        final int interval = Math.max(1, plugin.getConfig().getInt("branding.interval_ticks", 2));
        task = Tasks.runRepeatingSync(1, interval, this::tick);
    }

    private void load() {
        final ConfigurationSection section = plugin.getConfig().getConfigurationSection("branding");

        enabled = section == null || section.getBoolean("enabled", true);

        final String text = section != null ? section.getString("text", "eu.ffa.gg") : "eu.ffa.gg";
        final boolean smallCaps = section == null || section.getBoolean("small_caps", true);
        displayText = smallCaps ? toSmallCaps(text) : text;

        prefix = section != null ? section.getString("prefix", "✦ ") : "✦ ";
        suffix = section != null ? section.getString("suffix", " ✦") : " ✦";
        bold = section == null || section.getBoolean("bold", true);
        speed = section != null ? section.getDouble("speed", 0.06) : 0.06;

        // Optional font: a vanilla one ("minecraft:uniform", "minecraft:alt", ...) or one from a resource pack
        font = null;
        final String fontName = section != null ? section.getString("font", "") : "";
        if (fontName != null && !fontName.isBlank()) {
            try {
                font = Key.key(fontName.trim().toLowerCase(Locale.ROOT));
            } catch (Exception ex) {
                plugin.getLogger().warning("Invalid branding.font '" + fontName + "', using the default font.");
            }
        }

        // Gradient colors (hex). The gradient loops, so the first color is repeated at the end.
        palette = new ArrayList<>();
        final List<String> colors = section != null ? section.getStringList("colors") : List.of();
        for (final String hex : colors) {
            final TextColor color = TextColor.fromHexString(hex.startsWith("#") ? hex : "#" + hex);
            if (color != null) palette.add(color);
        }
        if (palette.size() < 2) {
            palette = new ArrayList<>(List.of(
                    TextColor.color(0x00C6FF),
                    TextColor.color(0x7F5AF0),
                    TextColor.color(0xFF4FD8),
                    TextColor.color(0x00FFA3)
            ));
        }

        // Empty list = every world
        worlds = new HashSet<>();
        if (section != null) worlds.addAll(section.getStringList("worlds"));
    }

    private void tick() {
        offset += speed;
        if (offset > 1.0) offset -= 1.0;

        final Component bar = buildFrame();
        for (final Player player : plugin.getServer().getOnlinePlayers()) {
            if (player.hasMetadata("NPC")) continue;
            if (!worlds.isEmpty() && !worlds.contains(player.getWorld().getName())) continue;
            player.sendActionBar(bar);
        }
    }

    /**
     * One frame of the animation: prefix + text + suffix, each character with its own gradient color.
     */
    private Component buildFrame() {
        final String full = prefix + displayText + suffix;
        final int length = full.codePointCount(0, full.length());

        Component result = Component.empty();
        int index = 0;
        for (int i = 0; i < full.length(); ) {
            final int codePoint = full.codePointAt(i);
            i += Character.charCount(codePoint);

            final double position = ((double) index / Math.max(1, length)) + offset;
            Component part = Component.text(new String(Character.toChars(codePoint)))
                    .color(colorAt(position));
            if (bold) part = part.decoration(TextDecoration.BOLD, true);
            if (font != null) part = part.font(font);
            result = result.append(part);
            index++;
        }
        return result;
    }

    /**
     * Color on the looping gradient. position is any number; only its fractional part matters.
     */
    private TextColor colorAt(double position) {
        final double wrapped = position - Math.floor(position);
        final double scaled = wrapped * palette.size();
        final int from = (int) Math.floor(scaled) % palette.size();
        final int to = (from + 1) % palette.size();
        final float t = (float) (scaled - Math.floor(scaled));
        return TextColor.lerp(t, palette.get(from), palette.get(to));
    }

    private static String toSmallCaps(String text) {
        if (text == null) return "";
        final StringBuilder builder = new StringBuilder(text.length());
        for (final char c : text.toCharArray()) {
            final int idx = SMALL_CAPS_SOURCE.indexOf(Character.toLowerCase(c));
            builder.append(idx >= 0 ? SMALL_CAPS_TARGET.charAt(idx) : c);
        }
        return builder.toString();
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void shutdown() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        if (enabled) {
            for (final Player player : plugin.getServer().getOnlinePlayers())
                player.sendActionBar(Component.empty());
        }
    }

}
