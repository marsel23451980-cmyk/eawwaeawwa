package me.pafias.putils;

import org.bukkit.plugin.Plugin;

public final class pUtils {

    private static Plugin plugin;

    private pUtils() {
    }

    public static void setPlugin(Plugin plugin) {
        pUtils.plugin = plugin;
    }

    public static Plugin getPlugin() {
        return plugin;
    }
}
