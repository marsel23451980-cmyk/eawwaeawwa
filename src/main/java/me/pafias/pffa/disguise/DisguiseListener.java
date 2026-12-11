package me.pafias.pffa.disguise;

import me.pafias.pffa.pFFA;
import me.pafias.putils.Tasks;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chat, private messages and command arguments for disguised players.
 */
public class DisguiseListener implements Listener {

    private static final Set<String> WHISPER = Set.of("msg", "tell", "w", "whisper", "m", "t", "pm");
    private static final Set<String> REPLY = Set.of("r", "reply");
    /** Commands whose arguments are free text: names in them are never translated. */
    private static final Set<String> FREE_TEXT = Set.of("me", "say", "tellraw", "title", "teammsg", "tm", "disguise", "undisguise");

    private final pFFA plugin;
    private final DisguiseManager manager;
    private final Map<UUID, UUID> lastPartner = new ConcurrentHashMap<>();

    public DisguiseListener(pFFA plugin, DisguiseManager manager) {
        this.plugin = plugin;
        this.manager = manager;
    }

    // ------------------------------------------------------------------ chat

    /**
     * A disguised player's message is cancelled and sent again as a plain (unsigned) system message,
     * so no signed chat packet carries the real UUID, and no rank / tag / guild prefix (donate) is added.
     * Runs last, so mutes, filters and the duel chat isolation have already been applied.
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onChat(AsyncPlayerChatEvent event) {
        final Player player = event.getPlayer();
        final DisguiseManager.Disguise disguise = manager.get(player.getUniqueId());
        if (disguise == null) return;
        event.setCancelled(true);

        // /chatcolor of the player still applies (disguise.keep_chat_color): colour only, never a rank / tag
        Component body = Component.text(event.getMessage());
        if (plugin.getConfig().getBoolean("disguise.keep_chat_color", true)) {
            try {
                final me.pafias.pffa.chatcolor.ChatColorManager colors = plugin.getSM().getChatColorManager();
                final String prefix = colors == null ? "" : colors.getPrefix(player);
                if (prefix != null && !prefix.isEmpty())
                    body = net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacySection()
                            .deserialize(prefix + event.getMessage().replace("\u00a7", ""));
            } catch (Throwable ignored) {
            }
        }
        final Component line = Component.text("<" + disguise.fakeName() + "> ").append(body);
        // staff (ffa.disguise.see) can hover the nickname to see who it really is
        final Component staffLine = line.hoverEvent(HoverEvent.showText(
                Component.text("Real name: " + disguise.realName(), NamedTextColor.YELLOW)));
        for (final Player recipient : new ArrayList<>(event.getRecipients()))
            recipient.sendMessage(manager.isStaffViewer(recipient.getUniqueId()) ? staffLine : line);
        if (plugin.getConfig().getBoolean("disguise.log_real_name_to_console", true))
            plugin.getLogger().info("[Disguise] " + disguise.realName() + " (as " + disguise.fakeName() + "): " + event.getMessage());
        manager.log("CHAT " + disguise.realName() + " (as " + disguise.fakeName() + "): " + event.getMessage());
    }

    // ------------------------------------------------------------------ commands

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        if (!manager.isActive()) return;
        final Player sender = event.getPlayer();
        final boolean staff = manager.isStaffViewer(sender.getUniqueId());
        final String raw = event.getMessage();
        if (raw.length() < 2) return;
        final String[] parts = raw.substring(1).trim().split("\\s+");
        if (parts.length == 0) return;
        String label = parts[0].toLowerCase(Locale.ROOT);
        if (label.startsWith("minecraft:")) label = label.substring("minecraft:".length());

        if (WHISPER.contains(label)) {
            if (parts.length >= 2 && whisper(sender, staff, parts[1], parts.length >= 3 ? String.join(" ", Arrays.copyOfRange(parts, 2, parts.length)) : null))
                event.setCancelled(true);
            return;
        }
        if (REPLY.contains(label)) {
            final UUID partnerId = lastPartner.get(sender.getUniqueId());
            final Player partner = partnerId == null ? null : plugin.getServer().getPlayer(partnerId);
            if (partner == null) return; // not ours: leave it to whoever handles /r
            if (parts.length < 2) {
                sender.sendMessage(Component.text("Usage: /" + label + " <message>", NamedTextColor.RED));
            } else {
                deliver(sender, partner, String.join(" ", Arrays.copyOfRange(parts, 1, parts.length)));
            }
            event.setCancelled(true);
            return;
        }
        if (FREE_TEXT.contains(label)) return;

        // Typed fake name -> real name (so /tp, /ft10, /stats... work); the real name of a disguised player finds nobody
        boolean changed = false;
        for (int i = 1; i < parts.length; i++) {
            final DisguiseManager.Disguise byFake = manager.getByFakeName(parts[i]);
            if (byFake != null) {
                parts[i] = byFake.realName();
                changed = true;
            } else if (!staff && manager.isRealNameOfDisguised(parts[i])
                    && !sender.getUniqueId().equals(manager.realUuidOfDisguisedName(parts[i]))) {
                parts[i] = "Unknown_" + parts[i];
                changed = true;
            }
        }
        if (changed) event.setMessage("/" + String.join(" ", parts));
    }

    /**
     * @return true when the command was handled here (a disguised player is involved), false to leave it to vanilla
     */
    private boolean whisper(Player sender, boolean staff, String targetToken, String message) {
        final boolean involved = manager.isDisguised(sender)
                || manager.getByFakeName(targetToken) != null
                || manager.isRealNameOfDisguised(targetToken);
        if (!involved) return false;

        final Player target = manager.resolve(targetToken, staff);
        if (target == null || !sender.canSee(target)) {
            sender.sendMessage(Component.text("No player was found", NamedTextColor.RED));
            return true;
        }
        if (message == null || message.isBlank()) {
            sender.sendMessage(Component.text("Usage: /msg <player> <message>", NamedTextColor.RED));
            return true;
        }
        deliver(sender, target, message);
        return true;
    }

    private void deliver(Player sender, Player target, String message) {
        // This listener cancels the command, so the "private messages off" setting would never see it: check it here
        final me.pafias.pffa.settings.SettingsManager settings = plugin.getSM().getSettingsManager();
        if (settings != null) {
            if (settings.isPrivateMessageBlocked(sender, target)) {
                sender.sendMessage(Component.text(DisguiseManager.nameOf(target) + " has disabled private messages.", NamedTextColor.RED));
                return;
            }
            settings.noteMessaged(sender, target);
        }
        final String senderName = DisguiseManager.nameOf(sender);
        final String targetName = DisguiseManager.nameOf(target);
        sender.sendMessage(Component.text("You whisper to " + targetName + ": " + message, NamedTextColor.GRAY, TextDecoration.ITALIC));
        target.sendMessage(Component.text(senderName + " whispers to you: " + message, NamedTextColor.GRAY, TextDecoration.ITALIC));
        lastPartner.put(sender.getUniqueId(), target.getUniqueId());
        lastPartner.put(target.getUniqueId(), sender.getUniqueId());
        if (plugin.getConfig().getBoolean("disguise.log_real_name_to_console", true))
            plugin.getLogger().info("[Disguise] MSG " + sender.getName() + " -> " + target.getName() + ": " + message);
        manager.log("MSG " + sender.getName() + " -> " + target.getName() + ": " + message);
    }

    // ------------------------------------------------------------------ join / quit

    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(PlayerJoinEvent event) {
        final Player player = event.getPlayer();
        manager.onJoin(player);
        // ffa.disguise.auto: streamers / staff are disguised as soon as they join
        if (manager.isAvailable() && player.hasPermission("ffa.disguise.auto")) {
            Tasks.runLaterSync(30L, () -> {
                if (!player.isOnline() || manager.isDisguised(player)) return;
                manager.disguise(player, disguise -> {
                    if (disguise != null && player.isOnline())
                        player.sendMessage(Component.text("You are disguised as " + disguise.fakeName() + ". Use /undisguise to turn it off.", NamedTextColor.GREEN));
                });
            });
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(PlayerQuitEvent event) {
        final Player player = event.getPlayer();
        lastPartner.remove(player.getUniqueId());
        lastPartner.values().removeIf(uuid -> uuid.equals(player.getUniqueId()));
        manager.onQuit(player);
    }

}
