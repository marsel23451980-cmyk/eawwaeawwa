package me.pafias.pffa.commands.subcommands;

import lombok.AllArgsConstructor;
import lombok.Getter;
import me.pafias.pffa.commands.BaseFFACommand;
import me.pafias.pffa.objects.UserData;
import me.pafias.pffa.storage.UserDataStorage;
import me.pafias.putils.*;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;

import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.CompletableFuture;

public class LeaderboardCommand extends BaseFFACommand {

    private final UserDataStorage userDataStorage;

    public LeaderboardCommand() {
        super("leaderboard", "ffa.leaderboard", "lb");
        this.userDataStorage = plugin.getSM().getUserDataStorage();
    }

    @Override
    public String getArgs() {
        return "[kills/deaths/killstreak]";
    }

    @Override
    public String getDescription() {
        return "Statistics leaderboard";
    }

    private final Map<Statistic, Instant> lastFetches = new EnumMap<>(Statistic.class);

    /** The cache keeps UUID + real name: the name shown depends on /disguise at the moment of the command, not of the fetch. */
    private record Row(UUID uuid, String realName, int value) {
    }

    private final Map<Statistic, List<Row>> cachedLeaderboards = new EnumMap<>(Statistic.class);

    @Override
    public void execute(String mainCommand, CommandSender sender, String[] args) {
        final Statistic statistic;
        if (args.length >= 2) {
            statistic = Statistic.parse(args[1]);
        } else {
            statistic = Statistic.KILLS;
        }
        if (statistic == null) {
            sender.sendMessage(CC.t("&cInvalid statistic type. Use: kills, deaths, or killstreak."));
            return;
        }
        sender.sendMessage(CC.t("&6Fetching data..."));
        final CompletableFuture<List<Row>> future = new CompletableFuture<>();
        Tasks.runAsync(() -> {
            if (cachedLeaderboards.containsKey(statistic)) { // Already cached
                final Instant lastFetch = lastFetches.get(statistic);
                if (Duration.between(lastFetch, Instant.now()).toSeconds() < 30) { // Too little time has passed, use cache
                    final List<Row> cachedLeaderboard = cachedLeaderboards.get(statistic);
                    future.complete(cachedLeaderboard);
                    return;
                }
            }
            final List<UserData> userDataList = userDataStorage.getTopStatistic(statistic, 10);
            final List<Row> rows = new ArrayList<>(userDataList.size());
            for (UserData userData : userDataList) {
                final int value = switch (statistic) {
                    case KILLS -> userData.getFfaData().getKills();
                    case DEATHS -> userData.getFfaData().getDeaths();
                    case KILLSTREAK -> userData.getFfaData().getKillstreak();
                };
                String name = "&cUnknown";
                final OfflinePlayer offlinePlayer = BukkitPlayerManager.getOfflinePlayerByUUID(userData.getUniqueId(), false);
                if (offlinePlayer != null && offlinePlayer.getName() != null) {
                    name = offlinePlayer.getName();
                } else {
                    final MojangPlayer mojangPlayer = MojangUtils.getMojangPlayer(userData.getUniqueId());
                    if (mojangPlayer != null) {
                        name = mojangPlayer.getName();
                    }
                }
                rows.add(new Row(userData.getUniqueId(), name, value));
            }
            lastFetches.put(statistic, Instant.now());
            cachedLeaderboards.put(statistic, rows);
            future.complete(rows);
        });
        final boolean hideDisguised = plugin.getConfig().getBoolean("disguise.hide_from_leaderboard", false);
        future.thenAccept(rows -> {
            sender.sendMessage(CC.t("&7--------------- &3Top 10 " + statistic.getDisplayName() + " &7---------------"));
            int nr = 1;
            for (Row row : rows) {
                final String shown = me.pafias.pffa.disguise.DisguiseManager.nameOf(row.uuid(), row.realName());
                if (hideDisguised && !shown.equals(row.realName())) continue; // disguised: not listed
                sender.sendMessage(CC.tf("&7[&e#%d&7] &b%s &7with &d%d &7%s", nr, shown, row.value(), statistic.getDisplayName()));
                nr++;
            }
        });
    }

    @Override
    public List<String> tabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 2) {
            final List<String> list = new ArrayList<>();
            for (Statistic statistic : Statistic.values()) {
                if (statistic.name().startsWith(args[1].toUpperCase())) {
                    list.add(statistic.name());
                }
            }
            return list;
        }
        return Collections.emptyList();
    }

    @Getter
    @AllArgsConstructor
    public enum Statistic {
        KILLS("kills", "kills"),
        DEATHS("deaths", "deaths"),
        KILLSTREAK("killstreak", "kill streak");

        private final String dbColumnName, displayName;

        public static Statistic parse(String input) {
            try {
                return valueOf(input);
            } catch (IllegalArgumentException e) {
                try {
                    return valueOf(input.toUpperCase());
                } catch (IllegalArgumentException ex) {
                    for (Statistic statistic : Statistic.values()) {
                        if (statistic.name().equalsIgnoreCase(input)) {
                            return statistic;
                        }
                    }
                }
            }
            return null;
        }
    }

}
