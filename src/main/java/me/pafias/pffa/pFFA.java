package me.pafias.pffa;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.manager.server.ServerVersion;
import com.viaversion.viaversion.api.Via;
import com.viaversion.viaversion.api.protocol.version.ProtocolVersion;
import lombok.Getter;
import me.pafias.pffa.commands.commands.*;
import me.pafias.pffa.listeners.*;
import me.pafias.pffa.tasks.ArmorstandBlockingTask;
import me.pafias.pffa.util.Serializer;
import me.pafias.putils.CC;
import me.pafias.putils.pUtils;
import org.bukkit.Location;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

public final class pFFA extends JavaPlugin {

    private static pFFA plugin;

    public static pFFA get() {
        return plugin;
    }

    private ServicesManager servicesManager;

    public ServicesManager getSM() {
        return servicesManager;
    }

    @Override
    public void onLoad() {
        plugin = this;
        pUtils.setPlugin(plugin);

        // Services Manager
        servicesManager = new ServicesManager(plugin);
        servicesManager.onLoad();
    }

    @Override
    public void onEnable() {
        // Auto-update was removed on purpose: it replaced the jar and shut the server down.
        ffaWorlds = getConfig().getStringList("ffa_worlds");
        lobbySpawn = Serializer.parseConfigLocation("lobby.spawn");

        servicesManager.onEnable();
        register();

        getServer().getOnlinePlayers()
                .stream()
                .filter(p -> !p.hasMetadata("NPC"))
                .forEach(p -> {
                    try {
                        servicesManager.getUserManager().loadUser(p.getUniqueId());
                        servicesManager.getUserManager().addUser(p);
                    } catch (Exception ex) {
                        me.pafias.pffa.pFFA.get().getLogger().log(java.util.logging.Level.SEVERE, "Unexpected error", ex);
                        p.kickPlayer(CC.t("&cFailed to load your data."));
                    }
                });
    }

    private ArmorstandBlockingTask armorstandBlockingTask;
    private BattlePassItemListener battlePassItemListener;

    public BattlePassItemListener getBattlePassItemListener() {
        return battlePassItemListener;
    }

    public void register() {
        // Refresh the cached config values (also needed after /ffa reload)
        ffaWorlds = getConfig().getStringList("ffa_worlds");
        lobbySpawn = Serializer.parseConfigLocation("lobby.spawn");

        if (armorstandBlockingTask != null)
            armorstandBlockingTask.cancel();
        armorstandBlockingTask = new ArmorstandBlockingTask(plugin);
        armorstandBlockingTask.runTaskTimer(plugin, 100, 3 * 20L);

        // Listeners
        PluginManager pm = getServer().getPluginManager();
        pm.registerEvents(new JoinQuitListener(plugin), plugin);

        try {
            // HOW IS THERE NO (NATIVE) WAY TO GET THE SERVER'S PROTOCOL VERSION NUMBER... SMH
            if (getServer().getPluginManager().isPluginEnabled("packetevents")) {
                final ServerVersion version = PacketEvents.getAPI().getServerManager().getVersion();
                if (version.isNewerThanOrEquals(ServerVersion.V_1_21_9))
                    pm.registerEvents(new SpawnListener(plugin), plugin);
                else
                    pm.registerEvents(new SpawnListenerPre1_21_9(plugin), plugin);
            } else if (getServer().getPluginManager().isPluginEnabled("ViaVersion")) {
                final ProtocolVersion version = Via.getAPI().getServerVersion().highestSupportedProtocolVersion();
                if (version.newerThanOrEqualTo(ProtocolVersion.v1_21_9))
                    pm.registerEvents(new SpawnListener(plugin), plugin);
                else
                    pm.registerEvents(new SpawnListenerPre1_21_9(plugin), plugin);
            }
        } catch (Throwable t) {
            // Fallback, just in case any of that shit above hits the fan :sob:
            pm.registerEvents(new SpawnListenerPre1_21_9(plugin), plugin);
        }

        pm.registerEvents(new ProtectionListener(plugin), plugin);
        pm.registerEvents(new DeathListener(plugin), plugin);
        pm.registerEvents(new MiscListener(plugin), plugin);

        // Totem of Undying in the 5th hotbar slot while standing in the spawn: opens the Battle Pass
        if (battlePassItemListener != null)
            battlePassItemListener.stop();
        battlePassItemListener = new BattlePassItemListener(plugin);
        pm.registerEvents(battlePassItemListener, plugin);
        battlePassItemListener.start();
        pm.registerEvents(new DeathMessagesHandler(plugin), plugin);

        // Commands
        FFACommand ffaCommand = new FFACommand();
        getCommand("ffa").setExecutor(ffaCommand);
        getCommand("ffa").setTabCompleter(ffaCommand);

        // First-to-N duels: /ft3 /ft5 /ft10 /ft15 /ft20 /ft50 (/ft10 keeps its configurable ft10.rounds_to_win)
        final int[] duelModes = {3, 5, 10, 15, 20, 50};
        for (int rounds : duelModes) {
            final String cmdName = "ft" + rounds;
            final int target = rounds == 10 ? Math.max(1, getConfig().getInt("ft10.rounds_to_win", 10)) : rounds;
            final FtCommand ftCommand = new FtCommand(plugin, cmdName, target);
            getCommand(cmdName).setExecutor(ftCommand);
            getCommand(cmdName).setTabCompleter(ftCommand);
        }

        final TrimsCommand trimsCommand = new TrimsCommand(plugin);
        getCommand("trims").setExecutor(trimsCommand);
        getCommand("trims").setTabCompleter(trimsCommand);
        final TagsCommand tagsCommand = new TagsCommand(plugin);
        getCommand("tags").setExecutor(tagsCommand);
        getCommand("tags").setTabCompleter(tagsCommand);

        final ChatColorCommand chatColorCommand = new ChatColorCommand(plugin);
        getCommand("chatcolor").setExecutor(chatColorCommand);
        getCommand("chatcolor").setTabCompleter(chatColorCommand);

        final AnimationsCommand animationsCommand = new AnimationsCommand(plugin);
        getCommand("animations").setExecutor(animationsCommand);
        getCommand("animations").setTabCompleter(animationsCommand);

        final CasesCommand casesCommand = new CasesCommand(plugin);
        getCommand("cases").setExecutor(casesCommand);
        getCommand("cases").setTabCompleter(casesCommand);

        final BattlePassCommand battlePassCommand = new BattlePassCommand(plugin);
        getCommand("battlepass").setExecutor(battlePassCommand);
        getCommand("battlepass").setTabCompleter(battlePassCommand);

        final RankCommand rankCommand = new RankCommand(plugin);
        getCommand("rank").setExecutor(rankCommand);
        getCommand("rank").setTabCompleter(rankCommand);

        final MediaArenaCommand mediaArenaCommand = new MediaArenaCommand(plugin);
        getCommand("ma").setExecutor(mediaArenaCommand);
        getCommand("ma").setTabCompleter(mediaArenaCommand);

        final MediaArenaCommand donatorArenaCommand = new MediaArenaCommand(plugin, "ca", "Donator arena", "ffa.ca",
                "&6[DonatorArena] &f", () -> plugin.getSM().getDonatorArenaManager());
        getCommand("ca").setExecutor(donatorArenaCommand);
        getCommand("ca").setTabCompleter(donatorArenaCommand);

        final DisguiseCommand disguiseCommand = new DisguiseCommand(plugin);
        getCommand("disguise").setExecutor(disguiseCommand);
        getCommand("undisguise").setExecutor(disguiseCommand);

        final SettingsCommand settingsCommand = new SettingsCommand(plugin);
        getCommand("settings").setExecutor(settingsCommand);
        getCommand("settings").setTabCompleter(settingsCommand);
        getCommand("settingsadmin").setExecutor(settingsCommand);
        getCommand("settingsadmin").setTabCompleter(settingsCommand);
        getCommand("cosmetic").setExecutor(settingsCommand);
        getCommand("cosmetic").setTabCompleter(settingsCommand);

        final GuildsCommand guildsCommand = new GuildsCommand(plugin);
        getCommand("guilds").setExecutor(guildsCommand);
        getCommand("guilds").setTabCompleter(guildsCommand);
        getCommand("gc").setExecutor(guildsCommand);
        getCommand("gc").setTabCompleter(guildsCommand);

        // Progression commands
        bind("killsounds", new KillSoundsCommand(this));
        bind("achievements", new AchievementsCommand(this));
        bind("quests", new QuestsCommand(this));
        final DailyCommand dailyCommand = new DailyCommand(this);
        bind("daily", dailyCommand);
        bind("advent", dailyCommand);
        bind("guildwar", new GuildWarCommand(this));
        bind("boards", new BoardsCommand(this));
        bind("rewards", new RewardsCommand(this));

        if (getConfig().getBoolean("commands.override_kill_command"))
            getCommand("kill").setExecutor(new KillCommand(plugin));
        if (getConfig().getBoolean("commands.override_stats_command"))
            getCommand("stats").setExecutor(new StatsCommand(plugin));
        if (getConfig().getBoolean("commands.override_spawn_command"))
            getCommand("spawn").setExecutor(new SpawnCommand(plugin));
        if (getConfig().getBoolean("commands.override_spectate_command"))
            getCommand("spectate").setExecutor(new SpectateCommand(plugin));
        if (getConfig().getBoolean("commands.override_leaderboard_command"))
            getCommand("leaderboard").setExecutor(new LeaderboardCommand(plugin));
        if (getConfig().getBoolean("commands.override_compare_command"))
            getCommand("compare").setExecutor(new CompareCommand(plugin));
    }

    private void bind(String name, org.bukkit.command.CommandExecutor executor) {
        final org.bukkit.command.PluginCommand cmd = getCommand(name);
        if (cmd == null) {
            getLogger().warning("Command /" + name + " is missing in plugin.yml");
            return;
        }
        cmd.setExecutor(executor);
        if (executor instanceof org.bukkit.command.TabCompleter completer) cmd.setTabCompleter(completer);
    }

    /**
     * Re-reads the lobby spawn from the config (used after /ffa setlobby).
     */
    public void updateLobbySpawn() {
        lobbySpawn = Serializer.parseConfigLocation("lobby.spawn");
        if (servicesManager != null && servicesManager.getLobbyManager() != null)
            servicesManager.getLobbyManager().setLobbySpawn(lobbySpawn);
    }

    @Override
    public void onDisable() {
        servicesManager.onDisable();
    }

    @Getter
    private List<String> ffaWorlds;
    @Getter
    private Location lobbySpawn;

}
