package me.pafias.pffa.commands.commands;

import me.pafias.pffa.guilds.Guild;
import me.pafias.pffa.guilds.GuildManager;
import me.pafias.pffa.guilds.GuildRole;
import me.pafias.pffa.pFFA;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * /guilds (aliases: /guild, /clan, /clans) and /gc (guild chat).
 */
public class GuildsCommand implements CommandExecutor, TabExecutor {

    private static final String ADMIN = "ffa.guilds.admin";
    private static final String PREFIX = "&6[Guilds] &f";

    private final pFFA plugin;

    public GuildsCommand(pFFA plugin) {
        this.plugin = plugin;
    }

    // ------------------------------------------------------------------ helpers

    private static String c(String s) {
        return ChatColor.translateAlternateColorCodes('&', s);
    }

    private static void msg(CommandSender sender, String text) {
        sender.sendMessage(c(PREFIX + text));
    }

    private static void err(CommandSender sender, String text) {
        sender.sendMessage(c("&c" + text));
    }

    private static void help(CommandSender sender) {
        sender.sendMessage(c("&f-------------------- &bGuilds &f--------------------"));
        sender.sendMessage(c("&3/guilds create <name> <tag> &9- Create a guild"));
        sender.sendMessage(c("&3/guilds info [guild|player] &9- Guild information"));
        sender.sendMessage(c("&3/guilds members [guild] &9- List the members"));
        sender.sendMessage(c("&3/guilds list [page] &9- All guilds"));
        sender.sendMessage(c("&3/guilds top &9- Top guilds by kills"));
        sender.sendMessage(c("&3/guilds invite <player> &9- Invite a player (officer+)"));
        sender.sendMessage(c("&3/guilds accept [guild] &9/ &3deny [guild] &9- Answer an invite"));
        sender.sendMessage(c("&3/guilds leave &9- Leave your guild"));
        sender.sendMessage(c("&3/guilds kick <player> &9- Kick a member (officer+)"));
        sender.sendMessage(c("&3/guilds promote|demote <player> &9- Change a role (leader)"));
        sender.sendMessage(c("&3/guilds transfer <player> &9- Give the leadership away (leader)"));
        sender.sendMessage(c("&3/guilds color <color> &9- Change the tag colour (leader)"));
        sender.sendMessage(c("&3/guilds desc <text> &9- Change the description (leader)"));
        sender.sendMessage(c("&3/guilds chat &9- Toggle guild chat (or use &3/gc <message>&9)"));
        sender.sendMessage(c("&3/guilds disband confirm &9- Delete the guild (leader)"));
        if (sender.hasPermission(ADMIN))
            sender.sendMessage(c("&3/guilds admin disband <guild> | kick <player> &9- Admin tools"));
    }

    private static String roleOf(Guild guild, UUID uuid) {
        final GuildRole role = guild.getRole(uuid);
        return role == null ? "&7?" : role.getDisplay();
    }

    // ------------------------------------------------------------------ command

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        final GuildManager gm = plugin.getSM().getGuildManager();
        if (gm == null) {
            err(sender, "Guilds are not available right now.");
            return true;
        }

        // /gc <message>
        if (command.getName().equalsIgnoreCase("gc")) {
            guildChat(sender, gm, args);
            return true;
        }

        if (args.length == 0) {
            if (sender instanceof Player player && gm.getGuildOf(player) != null)
                info(sender, gm, gm.getGuildOf(player));
            else
                help(sender);
            return true;
        }

        final String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "help", "?" -> help(sender);
            case "create" -> create(sender, gm, args);
            case "disband", "delete" -> disband(sender, gm, args);
            case "invite", "add" -> invite(sender, gm, args);
            case "accept", "join" -> accept(sender, gm, args);
            case "deny", "decline" -> deny(sender, gm, args);
            case "leave", "quit" -> leave(sender, gm);
            case "kick", "remove" -> kick(sender, gm, args);
            case "promote" -> promote(sender, gm, args, true);
            case "demote" -> promote(sender, gm, args, false);
            case "transfer", "leader" -> transfer(sender, gm, args);
            case "color", "colour" -> color(sender, gm, args);
            case "desc", "description" -> desc(sender, gm, args);
            case "chat", "c" -> guildChat(sender, gm, Arrays.copyOfRange(args, 1, args.length));
            case "info", "i" -> infoCommand(sender, gm, args);
            case "members", "who" -> members(sender, gm, args);
            case "list" -> list(sender, gm, args);
            case "top", "leaderboard", "lb" -> top(sender, gm);
            case "admin" -> admin(sender, gm, args);
            default -> help(sender);
        }
        return true;
    }

    private boolean requirePlayer(CommandSender sender) {
        if (sender instanceof Player) return true;
        err(sender, "Only players can use this.");
        return false;
    }

    // ------------------------------------------------------------------ create / disband

    private void create(CommandSender sender, GuildManager gm, String[] args) {
        if (!requirePlayer(sender)) return;
        final Player player = (Player) sender;
        if (!player.hasPermission("ffa.guilds.create")) {
            err(sender, "You don't have permission to create a guild.");
            return;
        }
        if (args.length < 3) {
            err(sender, "Usage: /guilds create <name> <tag>");
            return;
        }
        final int requiredXp = plugin.getConfig().getInt("guilds.create_min_xp", 1000);
        final me.pafias.pffa.objects.User creator = plugin.getSM().getUserManager().getUser(player);
        final int xp = creator == null ? 0 : creator.getXp();
        if (xp < requiredXp) {
            err(sender, "You need at least " + requiredXp + " XP to create a guild (you have " + xp + " XP).");
            return;
        }
        if (gm.getGuildOf(player) != null) {
            err(sender, "You are already in a guild. Leave it first with /guilds leave.");
            return;
        }
        final String nameError = gm.validateName(args[1]);
        if (nameError != null) {
            err(sender, nameError);
            return;
        }
        final String tagError = gm.validateTag(args[2]);
        if (tagError != null) {
            err(sender, tagError);
            return;
        }
        final Guild guild = gm.createGuild(player, args[1], args[2]);
        msg(sender, "Guild &b" + guild.getName() + " &f" + gm.formatTag(guild) + " &fcreated! Invite players with &b/guilds invite <player>&f.");
    }

    private void disband(CommandSender sender, GuildManager gm, String[] args) {
        if (!requirePlayer(sender)) return;
        final Player player = (Player) sender;
        final Guild guild = gm.getGuildOf(player);
        if (guild == null) {
            err(sender, "You are not in a guild.");
            return;
        }
        if (guild.getRole(player.getUniqueId()) != GuildRole.LEADER) {
            err(sender, "Only the guild leader can disband the guild.");
            return;
        }
        if (args.length < 2 || !args[1].equalsIgnoreCase("confirm")) {
            msg(sender, "&cThis deletes the guild &b" + guild.getName() + "&c for good. Type &f/guilds disband confirm &cto continue.");
            return;
        }
        gm.broadcast(guild, "&cThe guild has been disbanded by &f" + me.pafias.pffa.disguise.DisguiseManager.nameOf(player) + "&c.");
        gm.deleteGuild(guild);
    }

    // ------------------------------------------------------------------ invites

    private void invite(CommandSender sender, GuildManager gm, String[] args) {
        if (!requirePlayer(sender)) return;
        final Player player = (Player) sender;
        final Guild guild = gm.getGuildOf(player);
        if (guild == null) {
            err(sender, "You are not in a guild.");
            return;
        }
        if (!guild.getRole(player.getUniqueId()).atLeast(GuildRole.OFFICER)) {
            err(sender, "Only officers and the leader can invite players.");
            return;
        }
        if (args.length < 2) {
            err(sender, "Usage: /guilds invite <player>");
            return;
        }
        final Player target = Bukkit.getPlayerExact(args[1]);
        if (target == null) {
            err(sender, "That player is not online.");
            return;
        }
        if (target.equals(player)) {
            err(sender, "You cannot invite yourself.");
            return;
        }
        if (gm.getGuildOf(target) != null) {
            err(sender, me.pafias.pffa.disguise.DisguiseManager.nameOf(target) + " is already in a guild.");
            return;
        }
        if (guild.size() >= gm.getMaxMembers()) {
            err(sender, "Your guild is full (" + gm.getMaxMembers() + " members).");
            return;
        }
        if (gm.hasInvite(target.getUniqueId(), guild)) {
            err(sender, me.pafias.pffa.disguise.DisguiseManager.nameOf(target) + " already has an invite from your guild.");
            return;
        }
        gm.addInvite(target.getUniqueId(), guild, player.getUniqueId());
        gm.broadcast(guild, "&b" + me.pafias.pffa.disguise.DisguiseManager.nameOf(player) + " &finvited &b" + me.pafias.pffa.disguise.DisguiseManager.nameOf(target) + " &fto the guild.");

        // formatTag() already returns section-sign colours, so everything is converted first and read as legacy section text
        final LegacyComponentSerializer legacy = LegacyComponentSerializer.legacySection();
        final Component text = legacy
                .deserialize(c(PREFIX + "&b" + me.pafias.pffa.disguise.DisguiseManager.nameOf(player) + " &finvited you to the guild &b" + guild.getName() + " &f" + gm.formatTag(guild) + "&f. "))
                .append(legacy.deserialize(c("&a&l[ACCEPT]"))
                        .clickEvent(ClickEvent.runCommand("/guilds accept " + guild.getName())))
                .append(Component.text(" "))
                .append(legacy.deserialize(c("&c&l[DENY]"))
                        .clickEvent(ClickEvent.runCommand("/guilds deny " + guild.getName())));
        target.sendMessage(text);
    }

    @Nullable
    private GuildManager.Invite pickInvite(CommandSender sender, GuildManager gm, Player player, String[] args) {
        final List<GuildManager.Invite> invites = gm.getInvites(player.getUniqueId());
        if (invites.isEmpty()) {
            err(sender, "You have no pending guild invites.");
            return null;
        }
        if (args.length >= 2) {
            final Guild wanted = gm.getGuild(args[1]);
            if (wanted != null)
                for (GuildManager.Invite invite : invites)
                    if (invite.guildId().equals(wanted.getId()))
                        return invite;
            err(sender, "You have no invite from this guild.");
            return null;
        }
        if (invites.size() == 1) return invites.get(0);
        final StringBuilder names = new StringBuilder();
        for (GuildManager.Invite invite : invites) {
            final Guild guild = gm.getGuildById(invite.guildId());
            if (guild == null) continue;
            if (names.length() > 0) names.append("&f, ");
            names.append("&b").append(guild.getName());
        }
        err(sender, "You have several invites. Specify the guild:");
        sender.sendMessage(c(PREFIX + names));
        return null;
    }

    private void accept(CommandSender sender, GuildManager gm, String[] args) {
        if (!requirePlayer(sender)) return;
        final Player player = (Player) sender;
        if (gm.getGuildOf(player) != null) {
            err(sender, "You are already in a guild.");
            return;
        }
        final GuildManager.Invite invite = pickInvite(sender, gm, player, args);
        if (invite == null) return;
        final Guild guild = gm.getGuildById(invite.guildId());
        if (guild == null) {
            err(sender, "This guild no longer exists.");
            return;
        }
        if (guild.size() >= gm.getMaxMembers()) {
            err(sender, "This guild is full.");
            return;
        }
        gm.addMember(guild, player);
        gm.broadcast(guild, "&a" + me.pafias.pffa.disguise.DisguiseManager.nameOf(player) + " &fjoined the guild!");
    }

    private void deny(CommandSender sender, GuildManager gm, String[] args) {
        if (!requirePlayer(sender)) return;
        final Player player = (Player) sender;
        final GuildManager.Invite invite = pickInvite(sender, gm, player, args);
        if (invite == null) return;
        final Guild guild = gm.getGuildById(invite.guildId());
        gm.removeInvite(player.getUniqueId(), invite.guildId());
        msg(sender, "Invite declined.");
        if (guild != null)
            gm.broadcast(guild, "&c" + me.pafias.pffa.disguise.DisguiseManager.nameOf(player) + " &fdeclined the invite.");
    }

    // ------------------------------------------------------------------ membership

    private void leave(CommandSender sender, GuildManager gm) {
        if (!requirePlayer(sender)) return;
        final Player player = (Player) sender;
        final Guild guild = gm.getGuildOf(player);
        if (guild == null) {
            err(sender, "You are not in a guild.");
            return;
        }
        if (guild.getRole(player.getUniqueId()) == GuildRole.LEADER) {
            if (guild.size() == 1) {
                err(sender, "You are the only member. Use /guilds disband confirm to delete the guild.");
            } else {
                err(sender, "You are the leader. Use /guilds transfer <player> first, or /guilds disband confirm.");
            }
            return;
        }
        gm.removeMember(guild, player.getUniqueId());
        msg(sender, "You left the guild &b" + guild.getName() + "&f.");
        gm.broadcast(guild, "&c" + me.pafias.pffa.disguise.DisguiseManager.nameOf(player) + " &fleft the guild.");
    }

    private void kick(CommandSender sender, GuildManager gm, String[] args) {
        if (!requirePlayer(sender)) return;
        final Player player = (Player) sender;
        final Guild guild = gm.getGuildOf(player);
        if (guild == null) {
            err(sender, "You are not in a guild.");
            return;
        }
        final GuildRole myRole = guild.getRole(player.getUniqueId());
        if (!myRole.atLeast(GuildRole.OFFICER)) {
            err(sender, "Only officers and the leader can kick members.");
            return;
        }
        if (args.length < 2) {
            err(sender, "Usage: /guilds kick <player>");
            return;
        }
        final UUID target = guild.findMember(args[1]);
        if (target == null) {
            err(sender, "That player is not in your guild.");
            return;
        }
        if (target.equals(player.getUniqueId())) {
            err(sender, "You cannot kick yourself. Use /guilds leave.");
            return;
        }
        final GuildRole targetRole = guild.getRole(target);
        if (targetRole.getLevel() >= myRole.getLevel()) {
            err(sender, "You can only kick players with a lower role than yours.");
            return;
        }
        final String targetName = guild.getMemberName(target);
        gm.removeMember(guild, target);
        gm.broadcast(guild, "&c" + targetName + " &fwas kicked by &b" + me.pafias.pffa.disguise.DisguiseManager.nameOf(player) + "&f.");
        final Player online = Bukkit.getPlayer(target);
        if (online != null)
            msg(online, "&cYou were kicked from the guild &b" + guild.getName() + "&c.");
    }

    private void promote(CommandSender sender, GuildManager gm, String[] args, boolean up) {
        if (!requirePlayer(sender)) return;
        final Player player = (Player) sender;
        final Guild guild = gm.getGuildOf(player);
        if (guild == null) {
            err(sender, "You are not in a guild.");
            return;
        }
        if (guild.getRole(player.getUniqueId()) != GuildRole.LEADER) {
            err(sender, "Only the guild leader can change roles.");
            return;
        }
        if (args.length < 2) {
            err(sender, "Usage: /guilds " + (up ? "promote" : "demote") + " <player>");
            return;
        }
        final UUID target = guild.findMember(args[1]);
        if (target == null) {
            err(sender, "That player is not in your guild.");
            return;
        }
        final GuildRole current = guild.getRole(target);
        if (current == GuildRole.LEADER) {
            err(sender, "You cannot change your own role. Use /guilds transfer <player>.");
            return;
        }
        if (up && current == GuildRole.OFFICER) {
            err(sender, "Already an officer. Use /guilds transfer <player> to make them the leader.");
            return;
        }
        if (!up && current == GuildRole.MEMBER) {
            err(sender, "This player is already a plain member.");
            return;
        }
        final GuildRole next = up ? GuildRole.OFFICER : GuildRole.MEMBER;
        gm.setRole(guild, target, next);
        gm.broadcast(guild, "&b" + guild.getMemberName(target) + " &fis now " + next.getDisplay() + "&f.");
    }

    private void transfer(CommandSender sender, GuildManager gm, String[] args) {
        if (!requirePlayer(sender)) return;
        final Player player = (Player) sender;
        final Guild guild = gm.getGuildOf(player);
        if (guild == null) {
            err(sender, "You are not in a guild.");
            return;
        }
        if (guild.getRole(player.getUniqueId()) != GuildRole.LEADER) {
            err(sender, "Only the guild leader can transfer the leadership.");
            return;
        }
        if (args.length < 2) {
            err(sender, "Usage: /guilds transfer <player>");
            return;
        }
        final UUID target = guild.findMember(args[1]);
        if (target == null) {
            err(sender, "That player is not in your guild.");
            return;
        }
        if (target.equals(player.getUniqueId())) {
            err(sender, "You are already the leader.");
            return;
        }
        gm.setRole(guild, target, GuildRole.LEADER);
        gm.setRole(guild, player.getUniqueId(), GuildRole.OFFICER);
        gm.broadcast(guild, "&b" + guild.getMemberName(target) + " &fis the new guild leader!");
    }

    // ------------------------------------------------------------------ settings

    private void color(CommandSender sender, GuildManager gm, String[] args) {
        if (!requirePlayer(sender)) return;
        final Player player = (Player) sender;
        final Guild guild = gm.getGuildOf(player);
        if (guild == null) {
            err(sender, "You are not in a guild.");
            return;
        }
        if (guild.getRole(player.getUniqueId()) != GuildRole.LEADER) {
            err(sender, "Only the guild leader can change the colour.");
            return;
        }
        final String code = args.length < 2 ? null : GuildManager.parseColor(args[1]);
        if (code == null) {
            err(sender, "Usage: /guilds color <color>  (" + String.join(", ", GuildManager.colorNames()) + ")");
            return;
        }
        guild.setColor(code);
        gm.saveNow();
        msg(sender, "Guild tag colour changed: " + gm.formatTag(guild));
    }

    private void desc(CommandSender sender, GuildManager gm, String[] args) {
        if (!requirePlayer(sender)) return;
        final Player player = (Player) sender;
        final Guild guild = gm.getGuildOf(player);
        if (guild == null) {
            err(sender, "You are not in a guild.");
            return;
        }
        if (guild.getRole(player.getUniqueId()) != GuildRole.LEADER) {
            err(sender, "Only the guild leader can change the description.");
            return;
        }
        final int max = plugin.getConfig().getInt("guilds.description_max_length", 64);
        final String text = args.length < 2 ? "" : String.join(" ", Arrays.copyOfRange(args, 1, args.length));
        if (text.length() > max) {
            err(sender, "The description can be at most " + max + " characters long.");
            return;
        }
        guild.setDescription(text);
        gm.saveNow();
        msg(sender, text.isEmpty() ? "Description removed." : "Description updated.");
    }

    private void guildChat(CommandSender sender, GuildManager gm, String[] args) {
        if (!requirePlayer(sender)) return;
        final Player player = (Player) sender;
        final Guild guild = gm.getGuildOf(player);
        if (guild == null) {
            err(sender, "You are not in a guild.");
            return;
        }
        if (args.length == 0) {
            final boolean on = gm.toggleGuildChat(player.getUniqueId());
            msg(sender, "Guild chat is now " + (on ? "&aON &7(all your messages go to the guild)" : "&cOFF") + "&f.");
            return;
        }
        final me.pafias.pffa.objects.User user = plugin.getSM().getUserManager().getUser(player);
        if (user != null && user.isInDuel()) {
            err(sender, "You cannot use guild chat during a duel.");
            return;
        }
        gm.sendGuildChat(player, guild, String.join(" ", args));
    }

    // ------------------------------------------------------------------ information

    private void infoCommand(CommandSender sender, GuildManager gm, String[] args) {
        Guild guild = null;
        if (args.length >= 2) {
            guild = gm.getGuild(args[1]);
            if (guild == null) {
                final Player target = Bukkit.getPlayerExact(args[1]);
                if (target != null) guild = gm.getGuildOf(target);
            }
            if (guild == null) {
                err(sender, "Guild or guild member not found.");
                return;
            }
        } else if (sender instanceof Player player) {
            guild = gm.getGuildOf(player);
            if (guild == null) {
                err(sender, "You are not in a guild. Use /guilds info <guild>.");
                return;
            }
        } else {
            err(sender, "Usage: /guilds info <guild>");
            return;
        }
        info(sender, gm, guild);
    }

    private void info(CommandSender sender, GuildManager gm, Guild guild) {
        final UUID leader = guild.getLeader();
        int online = 0;
        for (UUID uuid : guild.getMembers().keySet())
            if (Bukkit.getPlayer(uuid) != null) online++;
        sender.sendMessage(c("&f-------------- &b" + guild.getName() + " &f" + gm.formatTag(guild) + " &f--------------"));
        if (!guild.getDescription().isBlank())
            sender.sendMessage(c("&7" + guild.getDescription()));
        sender.sendMessage(c("&3Leader: &f" + (leader == null ? "-" : guild.getMemberName(leader))));
        sender.sendMessage(c("&3Members: &f" + guild.size() + "&7/" + gm.getMaxMembers() + " &7(" + online + " online)"));
        sender.sendMessage(c("&3Kills: &a" + guild.getKills() + " &3Deaths: &c" + guild.getDeaths()
                + " &3KDR: &f" + String.format(Locale.ROOT, "%.2f", guild.getKdr())));
        sender.sendMessage(c("&3Created: &f" + new SimpleDateFormat("yyyy-MM-dd").format(new Date(guild.getCreatedAt()))));
    }

    private void members(CommandSender sender, GuildManager gm, String[] args) {
        Guild guild;
        if (args.length >= 2) {
            guild = gm.getGuild(args[1]);
            if (guild == null) {
                err(sender, "Guild not found.");
                return;
            }
        } else if (sender instanceof Player player) {
            guild = gm.getGuildOf(player);
            if (guild == null) {
                err(sender, "You are not in a guild.");
                return;
            }
        } else {
            err(sender, "Usage: /guilds members <guild>");
            return;
        }
        final List<UUID> sorted = new ArrayList<>(guild.getMembers().keySet());
        final Guild g = guild;
        sorted.sort(Comparator.<UUID>comparingInt(u -> -g.getRole(u).getLevel())
                .thenComparing(u -> g.getMemberName(u).toLowerCase(Locale.ROOT)));
        sender.sendMessage(c("&6Members of &b" + guild.getName() + " &7(" + guild.size() + "/" + gm.getMaxMembers() + ")&6:"));
        for (UUID uuid : sorted) {
            final boolean online = Bukkit.getPlayer(uuid) != null;
            sender.sendMessage(c((online ? " &a" : " &7") + g.getMemberName(uuid) + " &8- " + roleOf(g, uuid)));
        }
    }

    private void list(CommandSender sender, GuildManager gm, String[] args) {
        final List<Guild> all = gm.getGuilds();
        if (all.isEmpty()) {
            msg(sender, "There are no guilds yet. Create one with &b/guilds create <name> <tag>&f.");
            return;
        }
        all.sort(Comparator.comparingInt(Guild::size).reversed().thenComparing(Guild::getName));
        final int perPage = 10;
        final int pages = (all.size() + perPage - 1) / perPage;
        int page = 1;
        if (args.length >= 2) {
            try {
                page = Math.max(1, Math.min(pages, Integer.parseInt(args[1])));
            } catch (NumberFormatException ignored) {
                // keep page 1
            }
        }
        sender.sendMessage(c("&6Guilds &7(page " + page + "/" + pages + ")&6:"));
        for (int i = (page - 1) * perPage; i < Math.min(all.size(), page * perPage); i++) {
            final Guild g = all.get(i);
            sender.sendMessage(c(" &b" + g.getName() + " " + gm.formatTag(g) + " &8- &f" + g.size() + "&7/" + gm.getMaxMembers()
                    + " &7members, &a" + g.getKills() + " &7kills"));
        }
    }

    private void top(CommandSender sender, GuildManager gm) {
        final List<Guild> top = gm.getTop();
        if (top.isEmpty()) {
            msg(sender, "There are no guilds yet.");
            return;
        }
        final int size = Math.max(1, plugin.getConfig().getInt("guilds.top_size", 10));
        sender.sendMessage(c("&6Top guilds by kills:"));
        for (int i = 0; i < Math.min(size, top.size()); i++) {
            final Guild g = top.get(i);
            sender.sendMessage(c(" &e#" + (i + 1) + " &b" + g.getName() + " " + gm.formatTag(g) + " &8- &a" + g.getKills()
                    + " &7kills, &c" + g.getDeaths() + " &7deaths, KDR &f" + String.format(Locale.ROOT, "%.2f", g.getKdr())));
        }
    }

    // ------------------------------------------------------------------ admin

    private void admin(CommandSender sender, GuildManager gm, String[] args) {
        if (!sender.hasPermission(ADMIN)) {
            help(sender);
            return;
        }
        if (args.length < 3) {
            err(sender, "Usage: /guilds admin disband <guild> | kick <player>");
            return;
        }
        final String action = args[1].toLowerCase(Locale.ROOT);
        switch (action) {
            case "disband" -> {
                final Guild guild = gm.getGuild(args[2]);
                if (guild == null) {
                    err(sender, "Guild not found.");
                    return;
                }
                gm.broadcast(guild, "&cYour guild was disbanded by an administrator.");
                gm.deleteGuild(guild);
                msg(sender, "Guild &b" + guild.getName() + " &fdeleted.");
            }
            case "kick" -> {
                for (Guild guild : gm.getGuilds()) {
                    final UUID target = guild.findMember(args[2]);
                    if (target == null) continue;
                    if (guild.getRole(target) == GuildRole.LEADER && guild.size() > 1) {
                        err(sender, "That player is the leader of " + guild.getName() + ". Transfer the leadership or disband the guild instead.");
                        return;
                    }
                    final String name = guild.getMemberName(target);
                    if (guild.size() == 1) {
                        gm.deleteGuild(guild);
                    } else {
                        gm.removeMember(guild, target);
                        gm.broadcast(guild, "&c" + name + " &fwas removed by an administrator.");
                    }
                    msg(sender, "&b" + name + " &fremoved from &b" + guild.getName() + "&f.");
                    return;
                }
                err(sender, "That player is not in any guild.");
            }
            default -> err(sender, "Usage: /guilds admin disband <guild> | kick <player>");
        }
    }

    // ------------------------------------------------------------------ tab completion

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String[] args) {
        final GuildManager gm = plugin.getSM().getGuildManager();
        if (gm == null || command.getName().equalsIgnoreCase("gc")) return Collections.emptyList();

        if (args.length == 1) {
            final List<String> subs = new ArrayList<>(List.of("help", "create", "disband", "invite", "accept", "deny", "leave", "kick",
                    "promote", "demote", "transfer", "color", "desc", "chat", "info", "members", "list", "top"));
            if (sender.hasPermission(ADMIN)) subs.add("admin");
            return filter(subs, args[0]);
        }
        final String sub = args[0].toLowerCase(Locale.ROOT);
        final List<String> guildNames = gm.getGuilds().stream().map(Guild::getName).toList();
        if (args.length == 2) {
            switch (sub) {
                case "invite", "add" -> {
                    return filter(Bukkit.getOnlinePlayers().stream().map(Player::getName).toList(), args[1]);
                }
                case "info", "members", "who" -> {
                    return filter(guildNames, args[1]);
                }
                case "accept", "join", "deny", "decline" -> {
                    if (sender instanceof Player p)
                        return filter(gm.getInvites(p.getUniqueId()).stream()
                                .map(i -> gm.getGuildById(i.guildId()))
                                .filter(g -> g != null)
                                .map(Guild::getName).toList(), args[1]);
                }
                case "kick", "remove", "promote", "demote", "transfer", "leader" -> {
                    if (sender instanceof Player p && gm.getGuildOf(p) != null)
                        return filter(gm.getGuildOf(p).getMembers().keySet().stream()
                                .map(u -> gm.getGuildOf(p).getMemberName(u)).toList(), args[1]);
                }
                case "color", "colour" -> {
                    return filter(GuildManager.colorNames(), args[1]);
                }
                case "disband", "delete" -> {
                    return filter(List.of("confirm"), args[1]);
                }
                case "admin" -> {
                    if (sender.hasPermission(ADMIN)) return filter(List.of("disband", "kick"), args[1]);
                }
                default -> {
                    return Collections.emptyList();
                }
            }
        }
        if (args.length == 3 && sub.equals("admin") && sender.hasPermission(ADMIN)) {
            if (args[1].equalsIgnoreCase("disband")) return filter(guildNames, args[2]);
            if (args[1].equalsIgnoreCase("kick"))
                return filter(Bukkit.getOnlinePlayers().stream().map(Player::getName).toList(), args[2]);
        }
        return Collections.emptyList();
    }

    private static List<String> filter(List<String> list, String prefix) {
        final String lower = prefix.toLowerCase(Locale.ROOT);
        return list.stream().filter(s -> s.toLowerCase(Locale.ROOT).startsWith(lower)).toList();
    }

}
