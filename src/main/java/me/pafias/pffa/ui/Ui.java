package me.pafias.pffa.ui;

import me.pafias.putils.CC;
import me.pafias.putils.Tasks;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/** Chat prompts and the confirm menu used by all the admin panels. */
public final class Ui {

    private Ui() {
    }

    record Prompt(Consumer<String> done, Runnable cancel) {
    }

    static final Map<UUID, Prompt> PROMPTS = new ConcurrentHashMap<>();

    public static void click(Player player) {
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.2f);
    }

    /** Closes the menu, asks a question in chat and gives the next chat message to {@code done} (on the main thread). */
    public static void prompt(Player player, String question, Consumer<String> done, Runnable cancel) {
        player.closeInventory();
        PROMPTS.put(player.getUniqueId(), new Prompt(done, cancel));
        player.sendMessage(CC.t("&6[Setup] &e" + question));
        player.sendMessage(CC.t("&7Type &ccancel &7to abort."));
    }

    /** Asks for a whole number. {@code done} gets the number; a wrong input asks the player to try again later. */
    public static void promptInt(Player player, String question, int min, int max, Consumer<Integer> done, Runnable cancel) {
        prompt(player, question, text -> {
            try {
                final int value = Integer.parseInt(text.trim());
                if (value < min || value > max) {
                    player.sendMessage(CC.t("&cThe number must be between " + min + " and " + max + "."));
                    if (cancel != null) cancel.run();
                    return;
                }
                done.accept(value);
            } catch (NumberFormatException ex) {
                player.sendMessage(CC.t("&c\"" + text + "\" is not a number."));
                if (cancel != null) cancel.run();
            }
        }, cancel);
    }

    public static void confirm(Player player, String title, String what, Runnable yes, Runnable no) {
        final Menu menu = new Menu(title, 3);
        menu.set(13, Items.of(Material.PAPER, "&e" + what, "&7This cannot be undone."));
        menu.set(11, Items.of(Material.LIME_CONCRETE, "&a&lConfirm"), c -> {
            click(c.player());
            yes.run();
        });
        menu.set(15, Items.of(Material.RED_CONCRETE, "&c&lCancel"), c -> {
            click(c.player());
            no.run();
        });
        menu.fillEmpty().open(player);
    }

    /** Paged slots helper: items 0..44 of a 6-row menu. */
    public static int pageCount(int total, int perPage) {
        return Math.max(1, (total + perPage - 1) / perPage);
    }
}
