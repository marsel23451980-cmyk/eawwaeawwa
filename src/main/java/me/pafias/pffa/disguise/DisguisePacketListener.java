package me.pafias.pffa.disguise;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.SimplePacketListenerAbstract;
import com.github.retrooper.packetevents.event.simple.PacketPlayReceiveEvent;
import com.github.retrooper.packetevents.event.simple.PacketPlaySendEvent;
import com.github.retrooper.packetevents.protocol.entity.type.EntityTypes;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.UserProfile;
import com.github.retrooper.packetevents.wrapper.PacketWrapper;
import com.github.retrooper.packetevents.wrapper.play.server.*;
import me.pafias.pffa.pFFA;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Rewrites what the clients receive, so the real name / UUID of a disguised player never reaches them.
 * Everything is wrapped in try/catch: a packet that cannot be rewritten is sent unchanged and never kicks anybody.
 * <p>
 * A failing rewrite never switches the protection off for good: after 5 failures in a row that one kind of packet
 * is paused for a minute and then tried again (and the pause is logged), so one odd packet cannot leave the whole
 * server unprotected until the next restart.
 * <p>
 * Scores (TAB: ping in the tab list, health under the name) are keyed by player NAME. The client looks them up
 * by the name it sees (the fake one), so they are moved to the fake name. The last score of every online player
 * is remembered per viewer, so it can be sent again right after /disguise or /undisguise (TAB only sends a score
 * when the value changes: without this, health would show the "NPC" default until the next hit).
 * <p>
 * Viewers with ffa.disguise.see (staff) get nothing rewritten (apart from their own tab entry).
 */
public class DisguisePacketListener extends SimplePacketListenerAbstract {

    private static final String WRAPPERS = "com.github.retrooper.packetevents.wrapper.play.";
    private static final String RESET_SCORE_WRAPPER = WRAPPERS + "server.WrapperPlayServerResetScore";
    private static final String COMBAT_KILL_WRAPPER = WRAPPERS + "server.WrapperPlayServerDeathCombatEvent";
    private static final String TITLE_WRAPPER = WRAPPERS + "server.WrapperPlayServerSetTitleText";
    private static final String SUBTITLE_WRAPPER = WRAPPERS + "server.WrapperPlayServerSetTitleSubtitle";
    private static final String ACTIONBAR_WRAPPER = WRAPPERS + "server.WrapperPlayServerActionBar";
    private static final String BOSSBAR_WRAPPER = WRAPPERS + "server.WrapperPlayServerBossBar";
    private static final String SPECTATE_WRAPPER = WRAPPERS + "client.WrapperPlayClientSpectate";

    /** Packet types that do not exist in every packetevents version: looked up once, null if missing. */
    private static final Object RESET_SCORE = packetType(PacketType.Play.Server.class, "RESET_SCORE");
    private static final Object DEATH_COMBAT = packetType(PacketType.Play.Server.class, "DEATH_COMBAT_EVENT");
    private static final Object TITLE_TEXT = packetType(PacketType.Play.Server.class, "SET_TITLE_TEXT");
    private static final Object TITLE_SUBTITLE = packetType(PacketType.Play.Server.class, "SET_TITLE_SUBTITLE");
    /** Player#sendActionBar uses this packet, not a system chat message with the overlay flag. */
    private static final Object ACTION_BAR = packetType(PacketType.Play.Server.class, "ACTION_BAR");
    private static final Object BOSS_BAR = packetType(PacketType.Play.Server.class, "BOSS_BAR");
    private static final Object SPECTATE = packetType(PacketType.Play.Client.class, "SPECTATE");

    private static final int MAX_FAILURES = 5;
    private static final long PAUSE_MILLIS = 60_000L;

    private record CachedScore(Object action, String objective, int value, Object displayName, Object format) {
    }

    @FunctionalInterface
    private interface Action {
        void run() throws Exception;
    }

    private static final class Guard {
        volatile int streak = 0;
        volatile long pausedUntil = 0L;
    }

    private final pFFA plugin;
    private final DisguiseManager manager;
    private final Map<String, Guard> guards = new ConcurrentHashMap<>();

    /** viewer -> holder (real name, lower case) -> objective -> last score */
    private final Map<UUID, Map<String, Map<String, CachedScore>>> scores = new ConcurrentHashMap<>();

    public DisguisePacketListener(pFFA plugin, DisguiseManager manager) {
        this.plugin = plugin;
        this.manager = manager;
    }

    // ------------------------------------------------------------------ dispatch

    @Override
    public void onPacketPlaySend(PacketPlaySendEvent event) {
        final Object type = event.getPacketType();
        final UUID viewer = event.getUser() == null ? null : event.getUser().getUUID();

        // Scores are remembered even when nobody is disguised (needed the moment somebody disguises)
        if (type == PacketType.Play.Server.UPDATE_SCORE) {
            guarded("score", () -> updateScore(event, viewer));
            return;
        }
        if (type == RESET_SCORE) {
            guarded("score", () -> resetScore(event, viewer));
            return;
        }

        if (!manager.isActive()) return;
        final boolean staff = viewer != null && manager.isStaffViewer(viewer);

        if (type == PacketType.Play.Server.PLAYER_INFO_UPDATE) {
            guarded("info_update", () -> playerInfoUpdate(event, viewer, staff));
            return;
        }
        if (staff) return; // staff see the real names
        if (type == PacketType.Play.Server.PLAYER_INFO_REMOVE) {
            guarded("info_remove", () -> playerInfoRemove(event, viewer));
        } else if (type == PacketType.Play.Server.SPAWN_ENTITY) {
            guarded("spawn", () -> spawnEntity(event, viewer));
        } else if (type == PacketType.Play.Server.TEAMS) {
            guarded("teams", () -> teams(event));
        } else if (type == PacketType.Play.Server.SYSTEM_CHAT_MESSAGE) {
            guarded("chat", () -> systemChat(event));
        } else if (type == PacketType.Play.Server.TAB_COMPLETE) {
            guarded("tab_complete", () -> tabComplete(event));
        } else if (type == DEATH_COMBAT) {
            // the death screen: "<victim> was slain by <killer>" (the killer may be disguised)
            guarded("death_screen", () -> component(event, COMBAT_KILL_WRAPPER, new String[]{"getDeathMessage"}, new String[]{"setDeathMessage"}));
        } else if (type == TITLE_TEXT) {
            guarded("title", () -> component(event, TITLE_WRAPPER, new String[]{"getTitle"}, new String[]{"setTitle"}));
        } else if (type == TITLE_SUBTITLE) {
            guarded("title", () -> component(event, SUBTITLE_WRAPPER, new String[]{"getSubtitle", "getTitle"}, new String[]{"setSubtitle", "setTitle"}));
        } else if (type == ACTION_BAR) {
            // sent every 2 ticks (branding, combat timer): only walked when a real name is in its text
            guarded("actionbar", () -> component(event, ACTIONBAR_WRAPPER, new String[]{"getActionBarText"}, new String[]{"setActionBarText"}, true));
        } else if (type == BOSS_BAR) {
            guarded("bossbar", () -> component(event, BOSSBAR_WRAPPER, new String[]{"getTitle"}, new String[]{"setTitle"}));
        }
    }

    /** The spectator menu teleports by the UUID it knows from the tab list: that is the FAKE one. */
    @Override
    public void onPacketPlayReceive(PacketPlayReceiveEvent event) {
        if (SPECTATE == null || event.getPacketType() != SPECTATE || !manager.isActive()) return;
        guarded("spectate", () -> {
            final Object packet = newWrapper(SPECTATE_WRAPPER, event);
            if (packet == null) return;
            final Object target = get(packet, "getTargetUUID");
            if (!(target instanceof UUID fake)) return;
            final UUID real = manager.realUuidOfFakeUuid(fake);
            if (real != null && invoke(packet, "setTargetUUID", real)) event.markForReEncode(true);
        });
    }

    /** Runs a rewrite; a failure only affects this kind of packet, and only for a minute after repeated errors. */
    private void guarded(String key, Action action) {
        final Guard guard = guards.get(key);
        if (guard != null && guard.pausedUntil > System.currentTimeMillis()) return;
        try {
            action.run();
            if (guard != null && guard.streak != 0) guard.streak = 0;
        } catch (Throwable t) {
            final Guard g = guards.computeIfAbsent(key, k -> new Guard());
            synchronized (g) {
                g.streak++;
                if (g.streak >= MAX_FAILURES) {
                    g.streak = 0;
                    g.pausedUntil = System.currentTimeMillis() + PAUSE_MILLIS;
                    plugin.getLogger().warning("Disguise: '" + key + "' packets failed " + MAX_FAILURES + " times in a row ("
                            + t + "). Paused for " + (PAUSE_MILLIS / 1000) + "s, then tried again. "
                            + "Is your packetevents version supported?");
                } else {
                    plugin.getLogger().warning("Disguise: failed to rewrite a '" + key + "' packet (" + g.streak + "/" + MAX_FAILURES + "): " + t);
                }
            }
        }
    }

    // ------------------------------------------------------------------ tab list

    /** Tab list entry: fake name, fake skin, fake UUID (the player's own client keeps the real UUID). */
    private void playerInfoUpdate(PacketPlaySendEvent event, UUID viewer, boolean staff) {
        final WrapperPlayServerPlayerInfoUpdate packet = new WrapperPlayServerPlayerInfoUpdate(event);
        final boolean hasDisplayName = packet.getActions().contains(WrapperPlayServerPlayerInfoUpdate.Action.UPDATE_DISPLAY_NAME);
        boolean hasListOrder = false;
        for (final Enum<?> action : packet.getActions())
            if (action.name().equals("UPDATE_LIST_ORDER")) hasListOrder = true;
        boolean changed = false;
        for (final WrapperPlayServerPlayerInfoUpdate.PlayerInfo info : packet.getEntries()) {
            final UserProfile profile = info.getGameProfile();
            if (profile == null || profile.getUUID() == null) continue;
            final DisguiseManager.Disguise disguise = manager.get(profile.getUUID());
            if (disguise == null) continue;
            final boolean self = profile.getUUID().equals(viewer);
            if (staff && !self) continue;
            info.setGameProfile(new UserProfile(
                    self ? disguise.realUuid() : disguise.fakeUuid(),
                    disguise.fakeName(),
                    disguise.textures()
            ));
            // Plugins (TAB...) put the rank prefix / the real name into the display name: show the plain nickname
            if (hasDisplayName) info.setDisplayName(null);
            // 1.21.2+ tab order: a disguised player is sorted like a player without any rank (at the bottom)
            if (hasListOrder) invoke(info, "setListOrder", 0);
            changed = true;
        }
        if (changed) event.markForReEncode(true);
    }

    private void playerInfoRemove(PacketPlaySendEvent event, UUID viewer) {
        final WrapperPlayServerPlayerInfoRemove packet = new WrapperPlayServerPlayerInfoRemove(event);
        final List<UUID> original = packet.getProfileIds();
        if (original == null) return;
        final List<UUID> result = new ArrayList<>(original);
        boolean changed = false;
        for (final UUID id : original) {
            if (id.equals(viewer)) continue;
            // Remove the real UUID too, and every fake UUID this player ever had for the clients
            final Set<UUID> fakes = manager.fakeUuidsOf(id);
            if (fakes.isEmpty()) continue;
            for (final UUID fake : fakes)
                if (!result.contains(fake)) result.add(fake);
            changed = true;
        }
        if (changed) {
            packet.setProfileIds(result);
            event.markForReEncode(true);
        }
    }

    private void spawnEntity(PacketPlaySendEvent event, UUID viewer) {
        final WrapperPlayServerSpawnEntity packet = new WrapperPlayServerSpawnEntity(event);
        if (packet.getEntityType() != EntityTypes.PLAYER) return;
        final Optional<UUID> uuid = packet.getUUID();
        if (uuid == null || uuid.isEmpty() || uuid.get().equals(viewer)) return;
        final DisguiseManager.Disguise disguise = manager.get(uuid.get());
        if (disguise == null) return;
        packet.setUUID(Optional.of(disguise.fakeUuid()));
        event.markForReEncode(true);
    }

    /**
     * Scoreboard teams list players by NAME: the real name is replaced with the fake one. The player stays in
     * their TAB team, which (while disguised) has an empty prefix / suffix and a forced name that sorts last,
     * so the tab list shows them like a normal player and the name tag works. Removing them from the team
     * instead (old behaviour) put them at the TOP of the tab list, above every rank.
     * Also rewritten for a player who has just left: TAB removes them from their team after the quit.
     */
    private void teams(PacketPlaySendEvent event) {
        final WrapperPlayServerTeams packet = new WrapperPlayServerTeams(event);
        final Collection<String> players = packet.getPlayers();
        if (players == null || players.isEmpty()) return;
        boolean changed = false;
        final List<String> result = new ArrayList<>(players.size());
        for (final String name : players) {
            final DisguiseManager.Disguise disguise = manager.getByRealNameForPackets(name);
            if (disguise != null) {
                result.add(disguise.fakeName());
                changed = true;
            } else {
                result.add(name);
            }
        }
        if (!changed) return;
        packet.setPlayers(result);
        event.markForReEncode(true);
    }

    // ------------------------------------------------------------------ chat

    /** Command output, vanilla messages, other plugins' broadcasts, action bars... */
    private void systemChat(PacketPlaySendEvent event) {
        final WrapperPlayServerSystemChatMessage packet = new WrapperPlayServerSystemChatMessage(event);
        final Component message = packet.getMessage();
        if (message == null) return;
        // The action bar is sent every 2 ticks (eu.ffa.gg branding): only walk it when a real name is in its text
        final Component sanitized = packet.isOverlay() ? manager.sanitizeFast(message) : manager.sanitize(message);
        if (sanitized.equals(message)) return;
        packet.setMessage(sanitized);
        event.markForReEncode(true);
    }

    /**
     * A packet with one (or more) {@link Component} properties: the death screen, titles, boss bars.
     * Written with reflection because these wrappers are not the same in every packetevents version.
     */
    private void component(PacketPlaySendEvent event, String wrapperClass, String[] getters, String[] setters) throws Exception {
        component(event, wrapperClass, getters, setters, false);
    }

    private void component(PacketPlaySendEvent event, String wrapperClass, String[] getters, String[] setters, boolean fast) throws Exception {
        final Object packet = newWrapper(wrapperClass, event);
        if (packet == null) return;
        for (int i = 0; i < getters.length; i++) {
            Object value = get(packet, getters[i]);
            if (value instanceof Optional<?> optional) value = optional.orElse(null);
            if (!(value instanceof Component component)) continue;
            final Component sanitized = fast ? manager.sanitizeFast(component) : manager.sanitize(component);
            if (sanitized.equals(component)) return;
            if (invoke(packet, setters[i], sanitized)) event.markForReEncode(true);
            return;
        }
    }

    /** /msg <TAB>, /tp <TAB>... */
    private void tabComplete(PacketPlaySendEvent event) {
        final WrapperPlayServerTabComplete packet = new WrapperPlayServerTabComplete(event);
        final List<WrapperPlayServerTabComplete.CommandMatch> matches = packet.getCommandMatches();
        if (matches == null || matches.isEmpty()) return;
        final Map<String, String> map = manager.realToFake();
        if (map.isEmpty()) return;
        final List<WrapperPlayServerTabComplete.CommandMatch> result = new ArrayList<>();
        boolean changed = false;
        for (final WrapperPlayServerTabComplete.CommandMatch match : matches) {
            final String fake = map.get(match.getText().toLowerCase(Locale.ROOT));
            if (fake != null) {
                result.add(new WrapperPlayServerTabComplete.CommandMatch(fake));
                changed = true;
            } else {
                result.add(match);
            }
        }
        if (changed) {
            packet.setCommandMatches(result);
            event.markForReEncode(true);
        }
    }

    // ------------------------------------------------------------------ scores (ping in tab, health under the name)

    private void updateScore(PacketPlaySendEvent event, UUID viewer) {
        final WrapperPlayServerUpdateScore packet = new WrapperPlayServerUpdateScore(event);
        final Object holderObj = get(packet, "getEntityName");
        if (!(holderObj instanceof String holder)) return;
        final Object objectiveObj = get(packet, "getObjectiveName");
        final String objective = objectiveObj instanceof String s ? s : null;
        final Object action = get(packet, "getAction");
        final boolean remove = action instanceof Enum<?> e && e.name().startsWith("REMOVE");

        // Remember the ORIGINAL score (real name) of online players
        if (viewer != null && objective != null && manager.isOnlineName(holder)) {
            final String key = holder.toLowerCase(Locale.ROOT);
            if (remove) {
                final Map<String, Map<String, CachedScore>> byHolder = scores.get(viewer);
                final Map<String, CachedScore> map = byHolder == null ? null : byHolder.get(key);
                if (map != null) map.remove(objective);
            } else {
                scores.computeIfAbsent(viewer, k -> new ConcurrentHashMap<>())
                        .computeIfAbsent(key, k -> new ConcurrentHashMap<>())
                        .put(objective, new CachedScore(action, objective, intValue(get(packet, "getValue")),
                                get(packet, "getEntityDisplayName"), get(packet, "getScoreFormat")));
            }
        }

        if (viewer != null && manager.isStaffViewer(viewer)) return;
        final DisguiseManager.Disguise disguise = manager.getByRealNameForPackets(holder);
        if (disguise == null) return;
        if (invoke(packet, "setEntityName", disguise.fakeName())) event.markForReEncode(true);
    }

    private void resetScore(PacketPlaySendEvent event, UUID viewer) throws Exception {
        final Object packet = newWrapper(RESET_SCORE_WRAPPER, event);
        if (packet == null) return;
        Object holderObj = get(packet, "getTargetName");
        if (holderObj == null) holderObj = get(packet, "getEntityName");
        if (!(holderObj instanceof String holder)) return;
        Object objectiveObj = get(packet, "getObjective");
        if (objectiveObj == null) objectiveObj = get(packet, "getObjectiveName");
        if (objectiveObj instanceof Optional<?> optional) objectiveObj = optional.orElse(null);
        final String objective = objectiveObj instanceof String s ? s : null;

        if (viewer != null) {
            final Map<String, Map<String, CachedScore>> byHolder = scores.get(viewer);
            if (byHolder != null) {
                final String key = holder.toLowerCase(Locale.ROOT);
                if (objective == null) byHolder.remove(key);
                else {
                    final Map<String, CachedScore> map = byHolder.get(key);
                    if (map != null) map.remove(objective);
                }
            }
        }

        if (viewer != null && manager.isStaffViewer(viewer)) return;
        final DisguiseManager.Disguise disguise = manager.getByRealNameForPackets(holder);
        if (disguise == null) return;
        if (invoke(packet, "setTargetName", disguise.fakeName()) || invoke(packet, "setEntityName", disguise.fakeName()))
            event.markForReEncode(true);
    }

    /**
     * Sends every remembered score of {@code realName} again, to every viewer, under {@code holder}
     * (the fake name while disguised, the real name after /undisguise). Main thread.
     */
    public void resendScores(String realName, String holder) {
        if (realName == null || holder == null) return;
        final String key = realName.toLowerCase(Locale.ROOT);
        for (final Player viewer : Bukkit.getOnlinePlayers()) {
            if (manager.isStaffViewer(viewer.getUniqueId())) continue; // they see the real name all along
            final Map<String, Map<String, CachedScore>> byHolder = scores.get(viewer.getUniqueId());
            final Map<String, CachedScore> map = byHolder == null ? null : byHolder.get(key);
            if (map == null) continue;
            for (final CachedScore score : new ArrayList<>(map.values())) {
                try {
                    final PacketWrapper<?> packet = build(holder, score);
                    if (packet != null) PacketEvents.getAPI().getPlayerManager().sendPacket(viewer, packet);
                } catch (Throwable ignored) {
                }
            }
        }
    }

    /** Called when a player leaves. */
    public void forget(UUID uuid, String name) {
        scores.remove(uuid);
        if (name == null) return;
        final String key = name.toLowerCase(Locale.ROOT);
        for (final Map<String, Map<String, CachedScore>> byHolder : scores.values())
            byHolder.remove(key);
    }

    private static PacketWrapper<?> build(String holder, CachedScore score) throws Exception {
        for (final Constructor<?> constructor : WrapperPlayServerUpdateScore.class.getConstructors()) {
            final Class<?>[] types = constructor.getParameterTypes();
            if (types.length == 6 && types[0] == String.class && types[2] == String.class && types[3] == int.class)
                return (PacketWrapper<?>) constructor.newInstance(holder, score.action(), score.objective(), score.value(),
                        score.displayName(), score.format());
        }
        for (final Constructor<?> constructor : WrapperPlayServerUpdateScore.class.getConstructors()) {
            final Class<?>[] types = constructor.getParameterTypes();
            if (types.length == 4 && types[0] == String.class && types[2] == String.class && types[3] == Optional.class)
                return (PacketWrapper<?>) constructor.newInstance(holder, score.action(), score.objective(), Optional.of(score.value()));
        }
        return null;
    }

    // ------------------------------------------------------------------ reflection (packetevents API differs between versions)

    /** Method / class lookups are done once: these helpers run for every score packet of every player. */
    private static final Map<String, Method[]> METHODS = new ConcurrentHashMap<>();
    private static final Map<String, Optional<Class<?>>> CLASSES = new ConcurrentHashMap<>();

    private static Object packetType(Class<?> holder, String field) {
        try {
            return holder.getField(field).get(null);
        } catch (Throwable t) {
            return null;
        }
    }

    private static Method[] methodsNamed(Class<?> type, String name) {
        return METHODS.computeIfAbsent(type.getName() + "#" + name, k -> {
            final List<Method> list = new ArrayList<>();
            for (final Method method : type.getMethods())
                if (method.getName().equals(name)) list.add(method);
            return list.toArray(new Method[0]);
        });
    }

    /** A wrapper that reads the packet of this event, or null if the class or its constructor does not exist. */
    private static Object newWrapper(String className, Object event) throws Exception {
        final Class<?> wrapperClass = CLASSES.computeIfAbsent(className, name -> {
            try {
                return Optional.of(Class.forName(name));
            } catch (Throwable t) {
                return Optional.empty();
            }
        }).orElse(null);
        if (wrapperClass == null) return null;
        for (final Constructor<?> constructor : wrapperClass.getConstructors())
            if (constructor.getParameterCount() == 1 && constructor.getParameterTypes()[0].isInstance(event))
                return constructor.newInstance(event);
        return null;
    }

    private static int intValue(Object value) {
        if (value instanceof Optional<?> optional) value = optional.orElse(null);
        return value instanceof Number number ? number.intValue() : 0;
    }

    private static Object get(Object target, String name) {
        for (final Method method : methodsNamed(target.getClass(), name)) {
            if (method.getParameterCount() != 0) continue;
            try {
                return method.invoke(target);
            } catch (Throwable t) {
                return null;
            }
        }
        return null;
    }

    /** Calls a one-argument method by name; returns false if there is no such method or it failed. */
    private static boolean invoke(Object target, String name, Object argument) {
        for (final Method method : methodsNamed(target.getClass(), name)) {
            if (method.getParameterCount() != 1) continue;
            try {
                method.invoke(target, argument);
                return true;
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

}
