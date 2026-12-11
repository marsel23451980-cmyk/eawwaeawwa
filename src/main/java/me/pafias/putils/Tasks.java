package me.pafias.putils;

import org.bukkit.Bukkit;
import org.bukkit.scheduler.BukkitTask;

public final class Tasks {

    private Tasks() {
    }

    public static BukkitTask runSync(Runnable runnable) {
        return Bukkit.getScheduler().runTask(pUtils.getPlugin(), runnable);
    }

    public static BukkitTask runAsync(Runnable runnable) {
        return Bukkit.getScheduler().runTaskAsynchronously(pUtils.getPlugin(), runnable);
    }

    public static BukkitTask runLaterSync(long delayTicks, Runnable runnable) {
        return Bukkit.getScheduler().runTaskLater(pUtils.getPlugin(), runnable, delayTicks);
    }

    public static BukkitTask runLaterAsync(long delayTicks, Runnable runnable) {
        return Bukkit.getScheduler().runTaskLaterAsynchronously(pUtils.getPlugin(), runnable, delayTicks);
    }

    public static BukkitTask runRepeatingSync(long delayTicks, long periodTicks, Runnable runnable) {
        return Bukkit.getScheduler().runTaskTimer(pUtils.getPlugin(), runnable, delayTicks, periodTicks);
    }

    public static BukkitTask runRepeatingAsync(long delayTicks, long periodTicks, Runnable runnable) {
        return Bukkit.getScheduler().runTaskTimerAsynchronously(pUtils.getPlugin(), runnable, delayTicks, periodTicks);
    }
}
