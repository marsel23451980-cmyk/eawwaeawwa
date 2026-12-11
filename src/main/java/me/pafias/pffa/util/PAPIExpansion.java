package me.pafias.pffa.util;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import me.pafias.pffa.objects.User;
import me.pafias.pffa.pFFA;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

public class PAPIExpansion extends PlaceholderExpansion {

    private final pFFA plugin;

    public PAPIExpansion(pFFA plugin) {
        this.plugin = plugin;
    }

    @Override
    public @NotNull String getIdentifier() {
        return "ffa";
    }

    @Override
    public @NotNull String getAuthor() {
        return "Pafias";
    }

    @Override
    public @NotNull String getVersion() {
        return "1.0.0";
    }

    @Override
    public String onPlaceholderRequest(Player player, @NotNull String params) {
        if (player == null) return "";
        if (params.equals("tag") || params.equals("tag_id")) {
            final me.pafias.pffa.cosmetics.CosmeticsManager cosmetics = plugin.getSM().getCosmeticsManager();
            if (cosmetics == null) return "";
            final me.pafias.pffa.cosmetics.CosmeticsManager.Tag tag = cosmetics.getEquippedTag(player);
            if (tag == null) return "";
            return params.equals("tag") ? me.pafias.pffa.cosmetics.CosmeticsManager.color(tag.display()) : tag.id();
        }
        if (params.startsWith("guild")) {
            final me.pafias.pffa.guilds.GuildManager guilds = plugin.getSM().getGuildManager();
            final String noGuild = params.equals("guild_display") ? "\u00a77None" : "";
            if (guilds == null) return noGuild;
            final me.pafias.pffa.guilds.Guild guild = guilds.getGuildOf(player);
            if (guild == null) return noGuild;
            return switch (params) {
                case "guild", "guild_name" -> guild.getName();
                // Guild name in the colour the guild has chosen (/guilds color)
                case "guild_display" -> "\u00a7" + guild.getColor() + guild.getName();
                // Just the colour code, e.g. "§b" (use it in front of any text)
                case "guild_color" -> "\u00a7" + guild.getColor();
                case "guild_tag" -> guilds.formatTag(guild);
                case "guild_tag_raw" -> guild.getTag();
                case "guild_role" -> me.pafias.pffa.guilds.GuildManager.color(guild.getRole(player.getUniqueId()).getDisplay());
                case "guild_members" -> String.valueOf(guild.size());
                case "guild_kills" -> String.valueOf(guild.getKills());
                case "guild_deaths" -> String.valueOf(guild.getDeaths());
                case "guild_kdr" -> String.format(java.util.Locale.ROOT, "%.2f", guild.getKdr());
                default -> null;
            };
        }
        if (params.equals("animation")) {
            final me.pafias.pffa.animations.AnimationManager animations = plugin.getSM().getAnimationManager();
            return animations == null ? "" : me.pafias.pffa.animations.AnimationManager.plain(animations.describe(player));
        }
        if (params.equals("chatcolor")) {
            final me.pafias.pffa.chatcolor.ChatColorManager chatColors = plugin.getSM().getChatColorManager();
            return chatColors == null ? "" : chatColors.getPrefix(player);
        }
        if (params.equals("killsound")) {
            final var ks = plugin.getSM().getKillSoundManager();
            return ks == null ? "" : me.pafias.pffa.guilds.GuildManager.color(ks.describe(player));
        }
        if (params.equals("quests_claimable")) {
            final var quests = plugin.getSM().getQuestManager();
            return quests == null ? "0" : String.valueOf(quests.claimableCount(player));
        }
        if (params.equals("daily_streak") || params.equals("daily_ready")) {
            final var daily = plugin.getSM().getDailyManager();
            if (daily == null) return "";
            return params.equals("daily_streak") ? String.valueOf(daily.currentStreak(player.getUniqueId()))
                    : String.valueOf(!daily.claimedToday(player.getUniqueId()));
        }
        if (params.equals("achievements_unlocked")) {
            final var achievements = plugin.getSM().getAchievementManager();
            return achievements == null ? "0" : String.valueOf(achievements.unlockedCount(player.getUniqueId()));
        }
        if (params.equals("guildwar_wins")) {
            final var wars = plugin.getSM().getGuildWarManager();
            final var guilds = plugin.getSM().getGuildManager();
            final var guild = guilds == null ? null : guilds.getGuildOf(player);
            return wars == null || guild == null ? "0" : String.valueOf(wars.stat(guild.getId(), "wins"));
        }
        if (params.startsWith("setting_")) {
            final me.pafias.pffa.settings.SettingsManager settings = plugin.getSM().getSettingsManager();
            return settings == null ? "" : settings.getValue(player, params.substring("setting_".length()));
        }
        User user = plugin.getSM().getUserManager().getUser(player);
        if (user == null) return "";
        return switch (params) {
            case "name" -> user.getName();
            // The REAL name even while disguised: only for staff-only displays, never for public ones
            case "realname" -> player.getName();
            case "disguised" -> String.valueOf(me.pafias.pffa.disguise.DisguiseManager.disguiseOf(player) != null);
            case "kills" -> String.valueOf(user.getKills());
            case "deaths" -> String.valueOf(user.getDeaths());
            case "killstreak", "currentkillstreak" -> String.valueOf(user.getCurrentKillstreak());
            case "bestkillstreak" -> String.valueOf(user.getBestKillstreak());
            case "xp" -> String.valueOf(user.getXp());
            case "xp_needed" -> String.valueOf(Math.max(0, plugin.getConfig().getInt("guilds.create_min_xp", 1000) - user.getXp()));
            case "kdr" -> String.format(java.util.Locale.ROOT, "%.2f", user.getKDR());
            case "health" -> String.format(java.util.Locale.ROOT, "%.2f", user.getPlayer().getHealth());
            case "level" -> String.valueOf(levelOf(user.getKills()));
            case "level_progress" -> String.format(java.util.Locale.ROOT, "%.2f", levelProgress(user.getKills()));
            case "level_next_kills" -> String.valueOf(killsForLevel(levelOf(user.getKills()) + 1));
            default -> null;
        };
    }

    // Level system: level = floor(sqrt(kills / factor)) + 1, factor is levels.kills-factor in config.yml
    private int factor() {
        return Math.max(1, plugin.getConfig().getInt("levels.kills-factor", 25));
    }

    private int levelOf(int kills) {
        return (int) Math.floor(Math.sqrt(Math.max(0, kills) / (double) factor())) + 1;
    }

    private long killsForLevel(int level) {
        final long l = Math.max(0, level - 1);
        return (long) factor() * l * l;
    }

    private double levelProgress(int kills) {
        final int level = levelOf(kills);
        final long from = killsForLevel(level);
        final long to = killsForLevel(level + 1);
        return to <= from ? 0 : (Math.max(0, kills) - from) * 100.0 / (to - from);
    }

}