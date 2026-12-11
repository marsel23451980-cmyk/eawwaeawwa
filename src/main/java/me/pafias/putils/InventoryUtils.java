package me.pafias.putils;

public final class InventoryUtils {

    private InventoryUtils() {
    }

    /** Rounds an item count up to a valid chest inventory size (9-54, multiple of 9). */
    public static int parseSizeToInvSize(int amount) {
        final int rows = (int) Math.ceil(Math.max(amount, 1) / 9.0);
        return Math.min(Math.max(rows, 1), 6) * 9;
    }
}
