package me.pafias.pffa;

import lombok.Getter;
import me.pafias.pffa.achievements.AchievementManager;
import me.pafias.pffa.boards.BoardManager;
import me.pafias.pffa.daily.AdventManager;
import me.pafias.pffa.daily.DailyManager;
import me.pafias.pffa.guilds.war.GuildWarManager;
import me.pafias.pffa.killsounds.KillSoundManager;
import me.pafias.pffa.quests.QuestManager;
import me.pafias.pffa.ui.UiManager;
import me.pafias.pffa.branding.BrandingManager;
import me.pafias.pffa.animations.AnimationManager;
import me.pafias.pffa.battlepass.BattlePassManager;
import me.pafias.pffa.cases.CaseManager;
import me.pafias.pffa.chatcolor.ChatColorManager;
import me.pafias.pffa.combatlog.CombatLogManager;
import me.pafias.pffa.cosmetics.CosmeticsManager;
import me.pafias.pffa.donate.DonateManager;
import me.pafias.pffa.duel.DuelManager;
import me.pafias.pffa.guilds.GuildManager;
import me.pafias.pffa.disguise.DisguiseManager;
import me.pafias.pffa.listeners.protocol.ProtocolListener;
import me.pafias.pffa.media.MediaArenaManager;
import me.pafias.pffa.npcs.NpcManager;
import me.pafias.pffa.npcs.citizens.CitizensNpcManager;
import me.pafias.pffa.npcs.local.LocalNpcManager;
import me.pafias.pffa.services.*;
import me.pafias.pffa.storage.FileUserDataStorage;
import me.pafias.pffa.storage.MongoUserDataStorage;
import me.pafias.pffa.storage.MysqlUserDataStorage;
import me.pafias.pffa.storage.UserDataStorage;
import me.pafias.pffa.util.PAPIExpansion;
import org.bukkit.configuration.file.FileConfiguration;

@Getter
public class ServicesManager {

    private final pFFA plugin;

    public ServicesManager(pFFA plugin) {
        this.plugin = plugin;
    }

    public void onLoad() {
        plugin.getLogger().info("Loading Config Manager...");
        configManager = new ConfigManager(plugin);
        plugin.getLogger().info("Config Manager loaded.");
    }

    public void onEnable() {
        FileConfiguration config = plugin.getConfig();

        // Database initialization
        try {
            String preferredDbType = config.getString("database.type").toLowerCase();
            if (preferredDbType.contains("mongo")) {
                fileManager = null;
                mysqlManager = null;
                plugin.getLogger().info("Loading MongoDB Manager...");
                mongoManager = new MongoManager(
                        config.getString("database.mongo.host"),
                        config.getInt("database.mongo.port"),
                        config.getString("database.mongo.username"),
                        config.getString("database.mongo.password"),
                        config.getString("database.mongo.database"),
                        config.getString("database.mongo.options")
                );
                userDataStorage = new MongoUserDataStorage(mongoManager.getDatabase().getCollection("ffa"));
                plugin.getLogger().info("MongoDB Manager loaded.");
            } else if (preferredDbType.contains("sql")) {
                fileManager = null;
                mongoManager = null;
                plugin.getLogger().info("Loading MySQL Manager...");
                mysqlManager = new MysqlManager(
                        config.getString("database.mysql.host"),
                        config.getInt("database.mysql.port"),
                        config.getString("database.mysql.username"),
                        config.getString("database.mysql.password"),
                        config.getString("database.mysql.database"),
                        config.getBoolean("database.mysql.ssl")
                );
                userDataStorage = new MysqlUserDataStorage(mysqlManager.getDataSource());
                plugin.getLogger().info("MySQL Manager loaded.");
            } else {
                mongoManager = null;
                mysqlManager = null;
                plugin.getLogger().info("Loading File Manager...");
                fileManager = new FileManager(plugin);
                userDataStorage = new FileUserDataStorage(fileManager);
                plugin.getLogger().info("File Manager loaded.");
            }
        } catch (Exception ex) {
            plugin.getLogger().severe("Failed to initialize the database/storage. Disabling plugin.");
            me.pafias.pffa.pFFA.get().getLogger().log(java.util.logging.Level.SEVERE, "Unexpected error", ex);
            plugin.getServer().getPluginManager().disablePlugin(plugin);
            return;
        }

        // User Manager initialization
        try {
            plugin.getLogger().info("Loading User Manager...");
            userManager = new UserManager(
                    plugin,
                    userDataStorage,
                    config.getInt("data_save_interval_minutes", 5)
            );
            plugin.getLogger().info("User Manager loaded.");
        } catch (Exception ex) {
            plugin.getLogger().severe("Failed to initialize the UserManager. Disabling plugin.");
            me.pafias.pffa.pFFA.get().getLogger().log(java.util.logging.Level.SEVERE, "Unexpected error", ex);
            plugin.getServer().getPluginManager().disablePlugin(plugin);
            return;
        }

        // Lobby Manager initialization
        try{
            plugin.getLogger().info("Loading Lobby Manager...");
            lobbyManager = new LobbyManager(config);
            plugin.getLogger().info("Lobby Manager loaded.");
        }catch(Exception ex){
            plugin.getLogger().severe("Failed to initialize the LobbyManager. Disabling plugin.");
            me.pafias.pffa.pFFA.get().getLogger().log(java.util.logging.Level.SEVERE, "Unexpected error", ex);
            plugin.getServer().getPluginManager().disablePlugin(plugin);
            return;
        }

        // Kit and Spawn manager initialization
        try {
            plugin.getLogger().info("Loading Kits Manager...");
            kitManager = new KitManager(plugin);
            plugin.getLogger().info("Kits Manager loaded.");

            plugin.getLogger().info("Loading Spawns Manager...");
            spawnManager = new SpawnManager(plugin);
            plugin.getLogger().info("Spawns Manager loaded.");
        } catch (Exception ex) {
            plugin.getLogger().severe("Failed to initialize the KitManager or SpawnManager. Disabling plugin.");
            me.pafias.pffa.pFFA.get().getLogger().log(java.util.logging.Level.SEVERE, "Unexpected error", ex);
            plugin.getServer().getPluginManager().disablePlugin(plugin);
            return;
        }

        // Gui manager initialization
        try {
            plugin.getLogger().info("Loading GUI Manager...");
            guiManager = new GuiManager(plugin, kitManager, spawnManager);
            plugin.getLogger().info("GUI Manager loaded.");
        } catch (Exception ex) {
            plugin.getLogger().severe("Failed to initialize the GuiManager. Disabling plugin.");
            me.pafias.pffa.pFFA.get().getLogger().log(java.util.logging.Level.SEVERE, "Unexpected error", ex);
            plugin.getServer().getPluginManager().disablePlugin(plugin);
            return;
        }

        // Armorstand manager initialization; simple constructor, should never fail
        plugin.getLogger().info("Loading Armorstand Manager...");
        armorstandManager = new ArmorstandManager(plugin, guiManager);
        plugin.getLogger().info("Armorstand Manager loaded.");

        // Portals (NPCs that teleport to another world); loaded before the NPCs so that a click can never miss them
        try {
            plugin.getLogger().info("Loading Portal Manager...");
            portalManager = new me.pafias.pffa.portals.PortalManager(plugin);
            plugin.getLogger().info("Portal Manager loaded.");
        } catch (Exception ex) {
            portalManager = null;
            plugin.getLogger().severe("Failed to initialize the Portal Manager. Portal NPCs will be unavailable.");
            me.pafias.pffa.pFFA.get().getLogger().log(java.util.logging.Level.SEVERE, "Unexpected error", ex);
        }

        // NPC Manager initialization
        try {
            if (plugin.getServer().getPluginManager().isPluginEnabled("Citizens")) {
                plugin.getLogger().info("Loading Citizens NPC Manager...");
                npcManager = new CitizensNpcManager(plugin, kitManager, spawnManager, guiManager);
                plugin.getLogger().info("Citizens NPC Manager loaded.");
            } else if (plugin.getServer().getPluginManager().isPluginEnabled("packetevents")) {
                plugin.getLogger().info("Loading Local NPC Manager...");
                npcManager = new LocalNpcManager(plugin, kitManager, spawnManager, guiManager);
                plugin.getLogger().info("Local NPC Manager loaded.");
            } else {
                npcManager = null;
                plugin.getLogger().info("No NPC Manager loaded: Neither Citizens nor PacketEvents is present.");
            }
        } catch (Exception ex) {
            plugin.getLogger().severe("Failed to initialize the NPC Manager.");
            me.pafias.pffa.pFFA.get().getLogger().log(java.util.logging.Level.SEVERE, "Unexpected error", ex);
        }

        // Branding (eu.ffa.gg in the action bar of everyone, all the time)
        try {
            plugin.getLogger().info("Loading Branding Manager...");
            brandingManager = new BrandingManager(plugin);
            plugin.getLogger().info("Branding Manager loaded.");
        } catch (Exception ex) {
            brandingManager = null;
            plugin.getLogger().severe("Failed to initialize the Branding Manager.");
            me.pafias.pffa.pFFA.get().getLogger().log(java.util.logging.Level.SEVERE, "Unexpected error", ex);
        }

        // Player settings (settings book, /settings, /settingsadmin)
        try {
            plugin.getLogger().info("Loading Settings Manager...");
            settingsManager = new me.pafias.pffa.settings.SettingsManager(plugin);
            plugin.getLogger().info("Settings Manager loaded.");
        } catch (Exception ex) {
            settingsManager = null;
            plugin.getLogger().severe("Failed to initialize the Settings Manager. /settings will be unavailable.");
            me.pafias.pffa.pFFA.get().getLogger().log(java.util.logging.Level.SEVERE, "Unexpected error", ex);
        }

        // Combat log manager initialization; simple constructor, should not fail
        plugin.getLogger().info("Loading Combatlog Manager...");
        combatLogManager = new CombatLogManager(plugin);
        plugin.getLogger().info("Combatlog Manager loaded.");

        // Cosmetics (/trims, /tags) initialization
        try {
            plugin.getLogger().info("Loading Cosmetics Manager...");
            cosmeticsManager = new CosmeticsManager(plugin);
            plugin.getLogger().info("Cosmetics Manager loaded.");
        } catch (Exception ex) {
            cosmeticsManager = null;
            plugin.getLogger().severe("Failed to initialize the Cosmetics Manager. /trims and /tags will be unavailable.");
            me.pafias.pffa.pFFA.get().getLogger().log(java.util.logging.Level.SEVERE, "Unexpected error", ex);
        }

        // Chat colour (/chatcolor) initialization. Registered before the guilds so guild chat also gets the colour.
        try {
            plugin.getLogger().info("Loading Chat Colour Manager...");
            chatColorManager = new ChatColorManager(plugin);
            plugin.getLogger().info("Chat Colour Manager loaded.");
        } catch (Exception ex) {
            chatColorManager = null;
            plugin.getLogger().severe("Failed to initialize the Chat Colour Manager. /chatcolor will be unavailable.");
            me.pafias.pffa.pFFA.get().getLogger().log(java.util.logging.Level.SEVERE, "Unexpected error", ex);
        }

        // Kill animations (/animations) initialization
        try {
            plugin.getLogger().info("Loading Animation Manager...");
            animationManager = new AnimationManager(plugin);
            plugin.getLogger().info("Animation Manager loaded.");
        } catch (Exception ex) {
            animationManager = null;
            plugin.getLogger().severe("Failed to initialize the Animation Manager. /animations will be unavailable.");
            me.pafias.pffa.pFFA.get().getLogger().log(java.util.logging.Level.SEVERE, "Unexpected error", ex);
        }

        // Cosmetic cases (/cases): trims, tags, chat colours and animations as rewards. After the managers they give.
        try {
            plugin.getLogger().info("Loading Case Manager...");
            caseManager = new CaseManager(plugin);
            plugin.getLogger().info("Case Manager loaded (" + caseManager.getCases().size() + " cases).");
        } catch (Exception ex) {
            caseManager = null;
            plugin.getLogger().severe("Failed to initialize the Case Manager. /cases will be unavailable.");
            me.pafias.pffa.pFFA.get().getLogger().log(java.util.logging.Level.SEVERE, "Unexpected error", ex);
        }

        // Donates (/rank, /donate) initialization
        try {
            plugin.getLogger().info("Loading Donate Manager...");
            donateManager = new DonateManager(plugin);
            plugin.getLogger().info("Donate Manager loaded.");
        } catch (Exception ex) {
            donateManager = null;
            plugin.getLogger().severe("Failed to initialize the Donate Manager. /rank will be unavailable.");
            me.pafias.pffa.pFFA.get().getLogger().log(java.util.logging.Level.SEVERE, "Unexpected error", ex);
        }

        // Battle pass (/bp, /battlepass, /free) initialization
        try {
            plugin.getLogger().info("Loading Battle Pass Manager...");
            battlePassManager = new BattlePassManager(plugin);
            plugin.getLogger().info("Battle Pass Manager loaded.");
        } catch (Exception ex) {
            battlePassManager = null;
            plugin.getLogger().severe("Failed to initialize the Battle Pass Manager. /bp will be unavailable.");
            me.pafias.pffa.pFFA.get().getLogger().log(java.util.logging.Level.SEVERE, "Unexpected error", ex);
        }

        // Guilds (/guilds) initialization
        if (config.getBoolean("guilds.enabled", true)) {
            try {
                plugin.getLogger().info("Loading Guild Manager...");
                guildManager = new GuildManager(plugin);
                plugin.getLogger().info("Guild Manager loaded (" + guildManager.getGuilds().size() + " guilds).");
            } catch (Exception ex) {
                guildManager = null;
                plugin.getLogger().severe("Failed to initialize the Guild Manager. /guilds will be unavailable.");
                me.pafias.pffa.pFFA.get().getLogger().log(java.util.logging.Level.SEVERE, "Unexpected error", ex);
            }
        } else {
            guildManager = null;
            plugin.getLogger().info("Guilds are disabled in the config.");
        }

        // Progression: quests, login streak, advent, achievements, kill sounds, guild wars, spawn leaderboards
        try {
            uiManager = new UiManager(plugin);
        } catch (Exception ex) {
            uiManager = null;
            plugin.getLogger().log(java.util.logging.Level.SEVERE, "Failed to initialize the menu manager", ex);
        }
        try {
            plugin.getLogger().info("Loading Kill Sound Manager...");
            killSoundManager = new KillSoundManager(plugin);
        } catch (Exception ex) {
            killSoundManager = null;
            plugin.getLogger().log(java.util.logging.Level.SEVERE, "Failed to initialize the Kill Sound Manager. /killsounds will be unavailable.", ex);
        }
        try {
            achievementManager = new AchievementManager(plugin);
        } catch (Exception ex) {
            achievementManager = null;
            plugin.getLogger().log(java.util.logging.Level.SEVERE, "Failed to initialize the Achievement Manager. /achievements will be unavailable.", ex);
        }
        try {
            questManager = new QuestManager(plugin);
        } catch (Exception ex) {
            questManager = null;
            plugin.getLogger().log(java.util.logging.Level.SEVERE, "Failed to initialize the Quest Manager. /quests will be unavailable.", ex);
        }
        try {
            dailyManager = new DailyManager(plugin);
            adventManager = new AdventManager(plugin);
        } catch (Exception ex) {
            plugin.getLogger().log(java.util.logging.Level.SEVERE, "Failed to initialize the daily rewards / advent calendar.", ex);
        }
        if (guildManager != null) {
            try {
                guildWarManager = new GuildWarManager(plugin);
            } catch (Exception ex) {
                guildWarManager = null;
                plugin.getLogger().log(java.util.logging.Level.SEVERE, "Failed to initialize the Guild War Manager. /guildwar will be unavailable.", ex);
            }
        }
        try {
            boardManager = new BoardManager(plugin);
        } catch (Exception ex) {
            boardManager = null;
            plugin.getLogger().log(java.util.logging.Level.SEVERE, "Failed to initialize the leaderboard holograms.", ex);
        }

        // Media arena (/ma) initialization
        try {
            mediaArenaManager = new MediaArenaManager(plugin);
        } catch (Exception ex) {
            mediaArenaManager = null;
            plugin.getLogger().severe("Failed to initialize the Media Arena Manager. /ma will be unavailable.");
            me.pafias.pffa.pFFA.get().getLogger().log(java.util.logging.Level.SEVERE, "Unexpected error", ex);
        }

        // Donator arena (/ca) initialization: same as the media arena, but for donators
        try {
            donatorArenaManager = new MediaArenaManager(plugin, "donatorarena.yml", "donator_arena");
        } catch (Exception ex) {
            donatorArenaManager = null;
            plugin.getLogger().severe("Failed to initialize the Donator Arena Manager. /ca will be unavailable.");
            me.pafias.pffa.pFFA.get().getLogger().log(java.util.logging.Level.SEVERE, "Unexpected error", ex);
        }

        // Duel (/ft10) manager initialization
        try {
            plugin.getLogger().info("Loading Duel Manager...");
            duelManager = new DuelManager(plugin);
            plugin.getLogger().info("Duel Manager loaded.");
        } catch (Exception ex) {
            duelManager = null;
            plugin.getLogger().severe("Failed to initialize the Duel Manager. /ft10 will be unavailable.");
            me.pafias.pffa.pFFA.get().getLogger().log(java.util.logging.Level.SEVERE, "Unexpected error", ex);
        }

        // PlaceholderAPI expansion registration
        if (plugin.getServer().getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            plugin.getLogger().info("Registering PlaceholderAPI Expansion...");
            papiExpansion = new PAPIExpansion(plugin);
            papiExpansion.register();
            plugin.getLogger().info("PlaceholderAPI Expansion registered.");
        } else {
            papiExpansion = null;
            plugin.getLogger().info("PlaceholderAPI not found, skipping expansion registration.");
        }

        // /disguise (needs packetevents to hide the real name; checked inside)
        try {
            disguiseManager = new DisguiseManager(plugin);
        } catch (Throwable ex) {
            disguiseManager = null;
            plugin.getLogger().severe("Failed to initialize the Disguise Manager. /disguise will be unavailable.");
            me.pafias.pffa.pFFA.get().getLogger().log(java.util.logging.Level.SEVERE, "Unexpected error", ex);
        }

        // Protocol listener initialization
        if (plugin.getServer().getPluginManager().isPluginEnabled("packetevents")) {
            plugin.getLogger().info("packetevents found, registering packet listeners...");
            protocolListener = new ProtocolListener(duelManager);
            plugin.getLogger().info("Packet listeners registered.");
        } else {
            protocolListener = null;
            plugin.getLogger().info("packetevents not found, skipping packet listener registration.");
        }
    }

    public void onDisable() {
        shutdownQuietly("Leaderboard holograms", () -> { if (boardManager != null) boardManager.shutdown(); });
        shutdownQuietly("Guild Wars", () -> { if (guildWarManager != null) guildWarManager.shutdown(); });
        shutdownQuietly("Advent calendar", () -> { if (adventManager != null) adventManager.shutdown(); });
        shutdownQuietly("Daily rewards", () -> { if (dailyManager != null) dailyManager.shutdown(); });
        shutdownQuietly("Quests", () -> { if (questManager != null) questManager.shutdown(); });
        shutdownQuietly("Achievements", () -> { if (achievementManager != null) achievementManager.shutdown(); });
        shutdownQuietly("Kill sounds", () -> { if (killSoundManager != null) killSoundManager.shutdown(); });
        shutdownQuietly("Menus", () -> { if (uiManager != null) uiManager.shutdown(); });
        if (settingsManager != null) {
            try {
                settingsManager.shutdown();
            } catch (Exception e) {
                plugin.getLogger().severe("Failed to shutdown Settings Manager:");
                me.pafias.pffa.pFFA.get().getLogger().log(java.util.logging.Level.SEVERE, "Unexpected error", e);
            }
        }
        if (disguiseManager != null) {
            try {
                disguiseManager.shutdown();
            } catch (Throwable ignored) {
            }
        }
        if (battlePassManager != null) {
            try {
                battlePassManager.shutdown();
            } catch (Exception e) {
                plugin.getLogger().severe("Failed to shutdown Battle Pass Manager:");
                me.pafias.pffa.pFFA.get().getLogger().log(java.util.logging.Level.SEVERE, "Unexpected error", e);
            }
        }
        if (brandingManager != null) {
            try {
                brandingManager.shutdown();
            } catch (Exception e) {
                plugin.getLogger().severe("Failed to shutdown Branding Manager:");
                me.pafias.pffa.pFFA.get().getLogger().log(java.util.logging.Level.SEVERE, "Unexpected error", e);
            }
        }
        if (guildManager != null) {
            try {
                guildManager.shutdown();
            } catch (Exception e) {
                plugin.getLogger().severe("Failed to shutdown Guild Manager:");
                me.pafias.pffa.pFFA.get().getLogger().log(java.util.logging.Level.SEVERE, "Unexpected error", e);
            }
        }
        if (caseManager != null) {
            try {
                caseManager.shutdown();
            } catch (Exception e) {
                plugin.getLogger().severe("Failed to shutdown Case Manager:");
                me.pafias.pffa.pFFA.get().getLogger().log(java.util.logging.Level.SEVERE, "Unexpected error", e);
            }
        }
        if (animationManager != null) {
            try {
                animationManager.shutdown();
            } catch (Exception e) {
                plugin.getLogger().severe("Failed to shutdown Animation Manager:");
                me.pafias.pffa.pFFA.get().getLogger().log(java.util.logging.Level.SEVERE, "Unexpected error", e);
            }
        }
        if (chatColorManager != null) {
            try {
                chatColorManager.shutdown();
            } catch (Exception e) {
                plugin.getLogger().severe("Failed to shutdown Chat Colour Manager:");
                me.pafias.pffa.pFFA.get().getLogger().log(java.util.logging.Level.SEVERE, "Unexpected error", e);
            }
        }
        if (cosmeticsManager != null) {
            try {
                cosmeticsManager.shutdown();
            } catch (Exception e) {
                plugin.getLogger().severe("Failed to shutdown Cosmetics Manager:");
                me.pafias.pffa.pFFA.get().getLogger().log(java.util.logging.Level.SEVERE, "Unexpected error", e);
            }
        }
        if (duelManager != null) {
            plugin.getLogger().info("Ending running duels...");
            try {
                duelManager.shutdown();
            } catch (Exception e) {
                plugin.getLogger().severe("Failed to shutdown Duel Manager:");
                me.pafias.pffa.pFFA.get().getLogger().log(java.util.logging.Level.SEVERE, "Unexpected error", e);
            }
        }
        if (userManager != null) {
            plugin.getLogger().info("Shutting down UserManager...");
            try {
                userManager.shutdown();
            } catch (Exception e) {
                plugin.getLogger().severe("Failed to shutdown User Manager:");
                me.pafias.pffa.pFFA.get().getLogger().log(java.util.logging.Level.SEVERE, "Unexpected error", e);
            }
        }
        if (guiManager != null) {
            plugin.getLogger().info("Shutting down GUI Manager...");
            try {
                guiManager.shutdown();
            } catch (Exception e) {
                plugin.getLogger().severe("Failed to shutdown GUI Manager:");
                me.pafias.pffa.pFFA.get().getLogger().log(java.util.logging.Level.SEVERE, "Unexpected error", e);
            }
        }
        if (papiExpansion != null) {
            plugin.getLogger().info("Unregistering PlaceholderAPI Expansion...");
            try {
                papiExpansion.unregister();
            } catch (Exception e) {
                plugin.getLogger().severe("Failed to unregister PlaceholderAPI Expansion:");
                me.pafias.pffa.pFFA.get().getLogger().log(java.util.logging.Level.SEVERE, "Unexpected error", e);
            }
        }
        if (protocolListener != null) {
            plugin.getLogger().info("Shutting down protocol listeners...");
            try {
                protocolListener.shutdown();
            } catch (Exception e) {
                plugin.getLogger().severe("Failed to shutdown protocol listeners:");
                me.pafias.pffa.pFFA.get().getLogger().log(java.util.logging.Level.SEVERE, "Unexpected error", e);
            }
        }
        if (npcManager != null) {
            plugin.getLogger().info("Shutting down NPC Manager...");
            try {
                npcManager.shutdown();
            } catch (Exception e) {
                plugin.getLogger().severe("Failed to shutdown NPC Manager:");
                me.pafias.pffa.pFFA.get().getLogger().log(java.util.logging.Level.SEVERE, "Unexpected error", e);
            }
        }
        if (mongoManager != null) {
            plugin.getLogger().info("Shutting down Mongo Manager...");
            try {
                mongoManager.shutdown();
            } catch (Exception e) {
                plugin.getLogger().severe("Failed to shutdown Mongo Manager:");
                me.pafias.pffa.pFFA.get().getLogger().log(java.util.logging.Level.SEVERE, "Unexpected error", e);
            }
        }
        if (mysqlManager != null) {
            plugin.getLogger().info("Shutting down MySQL Manager...");
            try {
                mysqlManager.closePool();
            } catch (Exception e) {
                plugin.getLogger().severe("Failed to shutdown MySQL Manager:");
                me.pafias.pffa.pFFA.get().getLogger().log(java.util.logging.Level.SEVERE, "Unexpected error", e);
            }
        }
    }

    private void shutdownQuietly(String name, Runnable action) {
        try {
            action.run();
        } catch (Exception e) {
            plugin.getLogger().severe("Failed to shutdown " + name + ":");
            plugin.getLogger().log(java.util.logging.Level.SEVERE, "Unexpected error", e);
        }
    }

    private ConfigManager configManager;

    private MongoManager mongoManager;
    private MysqlManager mysqlManager;
    private FileManager fileManager;

    private UserDataStorage userDataStorage;

    private UserManager userManager;
    private LobbyManager lobbyManager;
    private KitManager kitManager;
    private SpawnManager spawnManager;
    private GuiManager guiManager;
    private ArmorstandManager armorstandManager;
    private NpcManager npcManager;
    private me.pafias.pffa.portals.PortalManager portalManager;
    private CombatLogManager combatLogManager;
    private BrandingManager brandingManager;
    private DuelManager duelManager;
    private CosmeticsManager cosmeticsManager;
    private ChatColorManager chatColorManager;
    private AnimationManager animationManager;
    private CaseManager caseManager;
    private DonateManager donateManager;
    private BattlePassManager battlePassManager;
    private GuildManager guildManager;
    private MediaArenaManager mediaArenaManager;
    private MediaArenaManager donatorArenaManager;
    private me.pafias.pffa.settings.SettingsManager settingsManager;

    private UiManager uiManager;
    private KillSoundManager killSoundManager;
    private AchievementManager achievementManager;
    private QuestManager questManager;
    private DailyManager dailyManager;
    private AdventManager adventManager;
    private GuildWarManager guildWarManager;
    private BoardManager boardManager;

    private DisguiseManager disguiseManager;
    private PAPIExpansion papiExpansion;
    private ProtocolListener protocolListener;

}
