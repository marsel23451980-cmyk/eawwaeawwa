package me.pafias.pffa.commands.commands;

import me.pafias.pffa.pFFA;
import me.pafias.pffa.ui.Items;
import me.pafias.pffa.ui.Menu;
import me.pafias.putils.CC;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

/** /rewards: one menu that links quests, login streak, advent, achievements, battle pass, guild wars and kill sounds. */
public class RewardsCommand implements CommandExecutor {

    private final pFFA plugin;

    public RewardsCommand(pFFA plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(CC.t("&cPlayers only."));
            return true;
        }
        final var sm = plugin.getSM();
        final Menu menu = new Menu("&8Rewards", 3);

        String questLine = "&7Daily and weekly quests.";
        if (sm.getQuestManager() != null) {
            final int claimable = sm.getQuestManager().claimableCount(player);
            if (claimable > 0) questLine = "&e" + claimable + " reward(s) to claim!";
        }
        menu.set(10, Items.of(Material.WRITABLE_BOOK, "&6&lQuests", questLine, "", "&eClick to open"), c -> run(c.player(), "quests"));

        String dailyLine = "&7Log in every day for rewards.";
        if (sm.getDailyManager() != null && !sm.getDailyManager().claimedToday(player.getUniqueId()))
            dailyLine = "&eYour daily reward is ready!";
        menu.set(11, Items.of(Material.CLOCK, "&a&lDaily rewards", dailyLine, "", "&eClick to open"), c -> run(c.player(), "daily"));

        String adventLine = "&7One door per day.";
        if (sm.getAdventManager() != null) {
            final int doors = sm.getAdventManager().openableCount(player);
            if (doors > 0) adventLine = "&e" + doors + " door(s) to open!";
        }
        menu.set(12, Items.of(Material.SPRUCE_SAPLING, "&c&lAdvent calendar", adventLine, "", "&eClick to open"), c -> run(c.player(), "advent"));

        String achLine = "&7Unlock tags and rewards.";
        if (sm.getAchievementManager() != null)
            achLine = "&7Unlocked: &f" + sm.getAchievementManager().unlockedCount(player.getUniqueId()) + "&7/&f" + sm.getAchievementManager().all().size();
        menu.set(13, Items.of(Material.NETHER_STAR, "&e&lAchievements", achLine, "", "&eClick to open"), c -> run(c.player(), "achievements"));

        menu.set(14, Items.of(Material.EXPERIENCE_BOTTLE, "&b&lBattle pass", "&7All the XP you earn goes here.", "", "&eClick to open"), c -> run(c.player(), "battlepass"));
        menu.set(15, Items.of(Material.RED_BANNER, "&c&lGuild wars", "&7Fight for your guild.", "", "&eClick to open"), c -> run(c.player(), "guildwar"));
        menu.set(16, Items.of(Material.NOTE_BLOCK, "&d&lKill sounds", "&7Choose what you hear on a kill.", "", "&eClick to open"), c -> run(c.player(), "killsounds"));
        menu.fillEmpty().open(player);
        return true;
    }

    private void run(Player player, String command) {
        player.closeInventory();
        me.pafias.putils.Tasks.runSync(() -> player.performCommand(command));
    }
}
