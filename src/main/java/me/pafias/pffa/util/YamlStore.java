package me.pafias.pffa.util;

import me.pafias.pffa.pFFA;
import me.pafias.putils.Tasks;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.logging.Level;

/**
 * A yml file that lives in memory as a {@link YamlConfiguration}. Changes are marked with {@link #markDirty()} and
 * written by an autosave task (async), on {@link #flush()} and on {@link #shutdown()}.
 */
public final class YamlStore {

    private final pFFA plugin;
    private final File file;
    private final YamlConfiguration config;
    private final boolean fresh;
    private volatile boolean dirty;
    private BukkitTask task;

    public YamlStore(pFFA plugin, String fileName, long autosaveSeconds) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), fileName);
        this.fresh = !file.exists();
        this.config = fresh ? new YamlConfiguration() : YamlConfiguration.loadConfiguration(file);
        if (autosaveSeconds > 0) {
            final long ticks = autosaveSeconds * 20L;
            task = plugin.getServer().getScheduler().runTaskTimer(plugin, this::autosave, ticks, ticks);
        }
    }

    /** @return true when the file did not exist yet (first start): the owner should write its defaults */
    public boolean isFresh() {
        return fresh;
    }

    public YamlConfiguration cfg() {
        return config;
    }

    public void markDirty() {
        dirty = true;
    }

    private void autosave() {
        if (!dirty) return;
        dirty = false;
        final String data = config.saveToString();
        Tasks.runAsync(() -> write(data));
    }

    /** Writes the file now, on the calling thread. */
    public void flush() {
        dirty = false;
        write(config.saveToString());
    }

    public void shutdown() {
        if (task != null) task.cancel();
        task = null;
        if (dirty || fresh) flush();
    }

    private synchronized void write(String data) {
        try {
            if (file.getParentFile() != null) file.getParentFile().mkdirs();
            final Path tmp = new File(file.getParentFile(), file.getName() + ".tmp").toPath();
            Files.writeString(tmp, data, StandardCharsets.UTF_8);
            Files.move(tmp, file.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ex) {
            plugin.getLogger().log(Level.SEVERE, "Failed to save " + file.getName(), ex);
        }
    }
}
