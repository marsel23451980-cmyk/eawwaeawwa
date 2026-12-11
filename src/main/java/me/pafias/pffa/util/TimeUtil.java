package me.pafias.pffa.util;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.IsoFields;
import java.time.temporal.TemporalAdjusters;

public final class TimeUtil {

    private TimeUtil() {
    }

    public static ZoneId zone(String id) {
        if (id == null || id.isBlank()) return ZoneId.systemDefault();
        try {
            return ZoneId.of(id.trim());
        } catch (Exception ex) {
            return ZoneId.systemDefault();
        }
    }

    public static LocalDate today(ZoneId zone) {
        return LocalDate.now(zone);
    }

    public static String weekKey(LocalDate date) {
        return date.get(IsoFields.WEEK_BASED_YEAR) + "-W" + date.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR);
    }

    public static long secondsUntilTomorrow(ZoneId zone) {
        final ZonedDateTime now = ZonedDateTime.now(zone);
        final ZonedDateTime next = now.toLocalDate().plusDays(1).atStartOfDay(zone);
        return Math.max(0, next.toEpochSecond() - now.toEpochSecond());
    }

    public static long secondsUntilNextWeek(ZoneId zone) {
        final ZonedDateTime now = ZonedDateTime.now(zone);
        final ZonedDateTime next = now.toLocalDate().with(TemporalAdjusters.next(DayOfWeek.MONDAY)).atStartOfDay(zone);
        return Math.max(0, next.toEpochSecond() - now.toEpochSecond());
    }

    /** 93784 -> "1d 2h", 3700 -> "1h 1m", 59 -> "59s" */
    public static String duration(long seconds) {
        seconds = Math.max(0, seconds);
        final long d = seconds / 86400, h = (seconds % 86400) / 3600, m = (seconds % 3600) / 60, s = seconds % 60;
        if (d > 0) return d + "d " + h + "h";
        if (h > 0) return h + "h " + m + "m";
        if (m > 0) return m + "m " + (s > 0 ? s + "s" : "").trim();
        return s + "s";
    }

    /** 125 -> "2:05" */
    public static String clock(long seconds) {
        seconds = Math.max(0, seconds);
        return (seconds / 60) + ":" + String.format("%02d", seconds % 60);
    }
}
