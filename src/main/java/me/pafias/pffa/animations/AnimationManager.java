package me.pafias.pffa.animations;

import me.pafias.pffa.pFFA;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * /animations: kill animations. The animation the KILLER picked is played at the place where the victim died.
 * <ul>
 *     <li>Page 1 of the menu: animations made of vanilla particles and sounds only (nothing to clean up).</li>
 *     <li>Page 2 of the menu: BLOCK animations (temporary BlockDisplay entities, no particles). They are removed
 *     here when the animation ends, is stopped / deleted or the plugin is disabled, and they are never saved with
 *     the chunk. Only for players with {@code ffa.animations.blocks} (default: operators) or the single
 *     {@code ffa.animations.<id>} permission, so donator ranks can be set up later.</li>
 *     <li>An animation lasts at most {@link KillAnimation#MAX_TICKS} ticks (3 seconds) - this is enforced here,
 *     whatever an animation asks for.</li>
 *     <li>Page 3 of the menu: SWORD animations (ItemDisplay swords + particles + sounds, nothing big in the way).</li>
 *     <li>A player can remove his animation at any time ({@code /animations remove}). Admins can DELETE an animation
 *     FOR GOOD (Shift+RMB in the menu or {@code /animations delete <id>}), always after a confirmation. There is no
 *     way back: the animation is removed from memory, from every player's selection, from the config lists and
 *     it is never loaded again. Admins can also stop everything that is running ({@code /animations stopall}).</li>
 * </ul>
 * Selections are stored in {@code animations.yml}.
 */
public class AnimationManager implements Listener {

    /** Stored / config value: "no animation". */
    public static final String NONE = "none";
    /** Stored value: a random (allowed) animation on every kill. */
    public static final String RANDOM = "random";

    /** Permission for ALL block animations (menu page 2). Default: operators (see plugin.yml). */
    public static final String BLOCKS_PERMISSION = "ffa.animations.blocks";

    private static final String PREFIX = "&6[Animations] &f";
    private static final int PAGE_SIZE = 45;

    private static final class Run {
        final KillAnimation animation;
        final AnimationContext context;
        int tick;

        Run(KillAnimation animation, AnimationContext context) {
            this.animation = animation;
            this.context = context;
        }
    }

    private static final class MenuHolder implements InventoryHolder {
        final Map<Integer, String> slots = new HashMap<>();
        int page;
        Inventory inventory;

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private static final String PREV = "__prev__";
    private static final String NEXT = "__next__";
    private static final String REMOVE = "__remove__";
    private static final String RANDOM_SLOT = "__random__";

    /** The window that asks "delete for good?". */
    private static final class ConfirmHolder implements InventoryHolder {
        final String id;
        final int returnPage;
        Inventory inventory;

        ConfirmHolder(String id, int returnPage) {
            this.id = id;
            this.returnPage = returnPage;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    /** A delete command that waits for "confirm". */
    private record PendingPurge(String id, long expires) {
    }

    private static final long CONFIRM_MILLIS = 20_000L;

    private final pFFA plugin;
    private final File file;
    private final Map<String, KillAnimation> animations = new LinkedHashMap<>();
    private final Map<UUID, String> selected = new ConcurrentHashMap<>();
    /** Animations given with /animations give. */
    private final Map<UUID, Set<String>> owned = new ConcurrentHashMap<>();
    /** Running animations, one per owner (killer / previewing player). Only touched from the main thread. */
    private final Map<UUID, Run> runs = new LinkedHashMap<>();
    private final Map<UUID, Long> previewCooldown = new HashMap<>();
    private final Set<String> brokenAnimations = new HashSet<>();
    /**
     * Animations an admin deleted FOR GOOD. The animation classes are part of the plugin jar, so the only way to keep
     * a deleted one from coming back at the next start is to remember its id here (animations.yml). Nothing in the
     * plugin can take an id out of this list again.
     */
    private final Set<String> purged = ConcurrentHashMap.newKeySet();
    private final Map<String, PendingPurge> pendingPurges = new HashMap<>();
    private BukkitTask task;

    public AnimationManager(pFFA plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "animations.yml");
        for (KillAnimation animation : KillAnimations.createAll(plugin.getLogger()))
            animations.put(animation.id(), animation);
        load();
        for (String id : purged) animations.remove(id); // deleted for good: never available again
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    // ------------------------------------------------------------------ helpers

    private static Component legacy(String text) {
        return LegacyComponentSerializer.legacyAmpersand().deserialize(text)
                .decoration(TextDecoration.ITALIC, false);
    }

    private static String c(String s) {
        return ChatColor.translateAlternateColorCodes('&', s);
    }

    public static String plain(String ampersandText) {
        return ChatColor.stripColor(c(ampersandText));
    }

    private static String seconds(KillAnimation animation) {
        return String.format(Locale.ROOT, "%.1f", animation.seconds());
    }

    private boolean enabled() {
        return plugin.getConfig().getBoolean("animations.enabled", true);
    }

    private boolean isDisabled(String id) {
        if (purged.contains(id.toLowerCase(Locale.ROOT))) return true;
        for (String s : plugin.getConfig().getStringList("animations.disabled"))
            if (s.equalsIgnoreCase(id)) return true;
        return false;
    }

    public boolean isEnabled() {
        return enabled();
    }

    // ------------------------------------------------------------------ animations / permissions

    /** All animations that are not disabled in the config, in menu order. */
    public List<KillAnimation> available() {
        final List<KillAnimation> list = new ArrayList<>();
        for (KillAnimation animation : animations.values())
            if (!isDisabled(animation.id())) list.add(animation);
        return list;
    }

    /** @return the animation, or null if it does not exist or is disabled in the config */
    @Nullable
    public KillAnimation get(String id) {
        if (id == null) return null;
        final KillAnimation animation = animations.get(id.toLowerCase(Locale.ROOT));
        return animation == null || isDisabled(animation.id()) ? null : animation;
    }

    private boolean unlockedByBattlePass(Player player, String id) {
        final me.pafias.pffa.battlepass.BattlePassManager bp = plugin.getSM().getBattlePassManager();
        return bp != null && bp.hasUnlocked(player.getUniqueId(), me.pafias.pffa.battlepass.BattlePassManager.RewardType.ANIMATION, id);
    }

    private boolean isGranted(UUID uuid, String id) {
        final Set<String> ids = owned.get(uuid);
        return ids != null && ids.contains(id);
    }

    /** @return false if there is no such animation */
    public boolean grant(UUID uuid, String id) {
        final KillAnimation animation = get(id);
        if (animation == null) return false;
        owned.computeIfAbsent(uuid, ignored -> ConcurrentHashMap.newKeySet()).add(animation.id());
        save();
        return true;
    }

    /** Takes away a given animation. Battle pass unlocks stay. @return false if there is no such animation */
    public boolean revoke(UUID uuid, String id) {
        final KillAnimation animation = get(id);
        if (animation == null) return false;
        final Set<String> ids = owned.get(uuid);
        if (ids != null) ids.remove(animation.id());
        final me.pafias.pffa.battlepass.BattlePassManager bp = plugin.getSM().getBattlePassManager();
        if (bp == null || !bp.hasUnlocked(uuid, me.pafias.pffa.battlepass.BattlePassManager.RewardType.ANIMATION, animation.id()))
            selected.remove(uuid, animation.id());
        save();
        return true;
    }

    /** True if the animation was given to the player (battle pass or /animations give, cases). */
    public boolean owns(UUID uuid, String id) {
        final KillAnimation animation = get(id);
        if (animation == null) return false;
        if (isGranted(uuid, animation.id())) return true;
        final me.pafias.pffa.battlepass.BattlePassManager bp = plugin.getSM().getBattlePassManager();
        return bp != null && bp.hasUnlocked(uuid, me.pafias.pffa.battlepass.BattlePassManager.RewardType.ANIMATION, animation.id());
    }

    /** Operators, or players who own at least one animation (battle pass or /animations give). */
    public boolean hasAccess(Player player) {
        if (player.isOp()) return true;
        final Set<String> ids = owned.get(player.getUniqueId());
        if (ids != null && ids.stream().anyMatch(id -> get(id) != null)) return true;
        final me.pafias.pffa.battlepass.BattlePassManager bp = plugin.getSM().getBattlePassManager();
        return bp != null && bp.hasAny(player.getUniqueId(), me.pafias.pffa.battlepass.BattlePassManager.RewardType.ANIMATION);
    }

    public boolean canUse(Player player, KillAnimation animation) {
        if (unlockedByBattlePass(player, animation.id())) return true;
        if (isGranted(player.getUniqueId(), animation.id())) return true;
        if (!player.isOp()) return false; // kill animations are for admins (operators) only
        if (!player.hasPermission("ffa.animations")) return false;
        if (animation.isBlocks()) {
            // Block animations: operators, or ffa.animations.blocks (all of them), or ffa.animations.<id> (one of them)
            return player.isOp() || player.hasPermission(BLOCKS_PERMISSION)
                    || player.hasPermission("ffa.animations.*") || player.hasPermission(animation.permission());
        }
        for (String s : plugin.getConfig().getStringList("animations.permission_required")) {
            if (s.equalsIgnoreCase(animation.id()))
                return player.hasPermission(animation.permission()) || player.hasPermission("ffa.animations.*");
        }
        return true;
    }

    public List<String> ids() {
        final List<String> list = new ArrayList<>();
        for (KillAnimation animation : available()) list.add(animation.id());
        return list;
    }

    // ------------------------------------------------------------------ storage

    private void load() {
        selected.clear();
        purged.clear();
        owned.clear();
        if (!file.exists()) return;
        final YamlConfiguration config = YamlConfiguration.loadConfiguration(file);
        for (String id : config.getStringList("purged"))
            purged.add(id.toLowerCase(Locale.ROOT));
        // older versions could undo a delete: those are final now
        for (String id : config.getStringList("deleted"))
            purged.add(id.toLowerCase(Locale.ROOT));
        final ConfigurationSection section = config.getConfigurationSection("players");
        if (section == null) return;
        for (String key : section.getKeys(false)) {
            final UUID uuid;
            try {
                uuid = UUID.fromString(key);
            } catch (IllegalArgumentException ex) {
                continue;
            }
            final String id = section.getString(key + ".animation");
            if (id != null && !id.isBlank() && !purged.contains(id.toLowerCase(Locale.ROOT)))
                selected.put(uuid, id.toLowerCase(Locale.ROOT));
            for (String given : section.getStringList(key + ".owned"))
                owned.computeIfAbsent(uuid, ignored -> ConcurrentHashMap.newKeySet()).add(given.toLowerCase(Locale.ROOT));
        }
    }

    private synchronized void save() {
        final YamlConfiguration config = new YamlConfiguration();
        final List<String> gone = new ArrayList<>(purged);
        Collections.sort(gone);
        config.set("purged", gone);
        for (Map.Entry<UUID, String> entry : selected.entrySet())
            config.set("players." + entry.getKey() + ".animation", entry.getValue());
        for (Map.Entry<UUID, Set<String>> entry : owned.entrySet())
            if (!entry.getValue().isEmpty())
                config.set("players." + entry.getKey() + ".owned", new ArrayList<>(entry.getValue()));
        try {
            plugin.getDataFolder().mkdirs();
            config.save(file);
        } catch (IOException ex) {
            plugin.getLogger().severe("Failed to save animations.yml");
            me.pafias.pffa.pFFA.get().getLogger().log(java.util.logging.Level.SEVERE, "Unexpected error", ex);
        }
    }

    public void shutdown() {
        stopAll();
        save();
    }

    // ------------------------------------------------------------------ selection API

    /**
     * @return what the player has picked: an animation id, {@link #RANDOM} or {@link #NONE}.
     * Players who never chose anything get {@code animations.default} from the config.
     */
    public String getSelectedId(Player player) {
        final String stored = selected.get(player.getUniqueId());
        if (stored != null) return stored;
        final String def = plugin.getConfig().getString("animations.default", "");
        return def == null || def.isBlank() ? NONE : def.toLowerCase(Locale.ROOT);
    }

    /** The animation that will be played on the next kill of this player, or null (none / random / not allowed). */
    @Nullable
    public KillAnimation getSelected(Player player) {
        final String id = getSelectedId(player);
        if (id.equals(NONE) || id.equals(RANDOM)) return null;
        final KillAnimation animation = get(id);
        return animation != null && canUse(player, animation) ? animation : null;
    }

    /** @return null on success, otherwise an error message */
    @Nullable
    public String select(Player player, String id) {
        if (id.equalsIgnoreCase(RANDOM)) {
            if (!hasAccess(player) || !player.hasPermission("ffa.animations")) return "You don't have access to animations. Unlock them in /bp";
            selected.put(player.getUniqueId(), RANDOM);
            save();
            return null;
        }
        final KillAnimation animation = get(id);
        if (animation == null) return "No such animation. Open the menu: /animations";
        if (!canUse(player, animation)) return "You don't have access to this animation.";
        selected.put(player.getUniqueId(), animation.id());
        save();
        return null;
    }

    /** Removes the player's animation: nothing is played when he kills somebody. */
    public void remove(Player player) {
        selected.put(player.getUniqueId(), NONE);
        save();
        stop(player);
    }

    /** Readable name of the current setting (colour codes included). */
    public String describe(Player player) {
        final String id = getSelectedId(player);
        if (id.equals(RANDOM)) return "&dRandom";
        final KillAnimation animation = id.equals(NONE) ? null : get(id);
        if (animation == null) return "&7default";
        return canUse(player, animation) ? animation.displayName() : "&7default";
    }

    // ------------------------------------------------------------------ deleting (admins)

    /**
     * Deletes an animation FOR GOOD, for everybody. There is no undo:
     * <ul>
     *     <li>whatever is playing right now with it is stopped and its entities are removed,</li>
     *     <li>it is taken out of the list of animations in memory,</li>
     *     <li>every player who had it selected loses that selection,</li>
     *     <li>it is removed from {@code animations.default}, {@code animations.disabled} and
     *     {@code animations.permission_required} in the config,</li>
     *     <li>its id is written to {@code animations.yml} so it is not loaded again after a restart.</li>
     * </ul>
     * Always ask the person for a confirmation before calling this.
     *
     * @return false if there is no such animation
     */
    public boolean purge(String id) {
        final String key = id == null ? "" : id.toLowerCase(Locale.ROOT);
        final KillAnimation animation = animations.remove(key);
        if (animation == null) return false;
        purged.add(key);
        runs.values().removeIf(run -> {
            if (run.animation != animation) return false;
            run.context.cleanup();
            return true;
        });
        selected.values().removeIf(value -> value.equalsIgnoreCase(key));
        owned.values().forEach(ids -> ids.remove(key));
        brokenAnimations.remove(key);
        pendingPurges.values().removeIf(p -> p.id().equals(key));
        save();
        purgeFromConfig(key);
        try { // battle pass tiers that gave this animation lose the reward
            final me.pafias.pffa.battlepass.BattlePassManager bp = plugin.getSM().getBattlePassManager();
            if (bp != null) bp.removeAnimationRewards(key);
        } catch (Throwable ex) {
            plugin.getLogger().warning("[Animations] Could not clean the battle pass: " + ex);
        }
        return true;
    }

    private void purgeFromConfig(String id) {
        boolean changed = false;
        for (String path : new String[]{"animations.disabled", "animations.permission_required"}) {
            final List<String> list = new ArrayList<>(plugin.getConfig().getStringList(path));
            if (list.removeIf(entry -> entry.equalsIgnoreCase(id))) {
                plugin.getConfig().set(path, list);
                changed = true;
            }
        }
        if (id.equalsIgnoreCase(plugin.getConfig().getString("animations.default", ""))) {
            plugin.getConfig().set("animations.default", "");
            changed = true;
        }
        if (changed) plugin.saveConfig();
    }

    /**
     * Step 1 of a delete from the command line: remembers it for {@value #CONFIRM_MILLIS} ms.
     *
     * @return the animation, or null if there is no such animation
     */
    @Nullable
    public KillAnimation requestPurge(String senderKey, String id) {
        final KillAnimation animation = get(id);
        if (animation == null) return null;
        pendingPurges.put(senderKey, new PendingPurge(animation.id(), System.currentTimeMillis() + CONFIRM_MILLIS));
        return animation;
    }

    /**
     * Step 2: only deletes if the same sender asked for exactly this animation in the last 20 seconds.
     *
     * @return the deleted animation, or null if nothing was waiting for a confirmation
     */
    @Nullable
    public KillAnimation confirmPurge(String senderKey, String id) {
        final PendingPurge pending = pendingPurges.remove(senderKey);
        if (pending == null || id == null || System.currentTimeMillis() > pending.expires()
                || !pending.id().equalsIgnoreCase(id)) return null;
        final KillAnimation animation = animations.get(pending.id());
        return animation != null && purge(pending.id()) ? animation : null;
    }

    // ------------------------------------------------------------------ playing

    /** Called by the DeathListener: plays the killer's animation where the victim died. */
    public void playKill(Player killer, Player victim) {
        play(killer, victim, viewersFor(killer, victim));
    }

    private void play(Player killer, Player victim, @Nullable Collection<Player> viewers) {
        try {
            if (!enabled() || killer.hasMetadata("NPC")) return;
            final KillAnimation animation = resolve(killer);
            if (animation == null) {
                playDefault(victim, viewers);
                return;
            }
            final Location where = groundLocation(victim.getLocation());
            if (where == null) return; // fell into the void
            start(animation, where, killer, viewers);
        } catch (Throwable ex) {
            // An animation must never break the death handling
            plugin.getLogger().warning("[Animations] Failed to start a kill animation: " + ex);
        }
    }

    /**
     * Plays an animation a few blocks in front of the player, turned towards him.
     *
     * @return null on success, otherwise an error message
     */
    @Nullable
    public String preview(Player player, KillAnimation animation) {
        if (!enabled()) return "Animations are disabled right now.";
        if (!hasAccess(player)) return "You don't have access to animations. Unlock them in /bp";
        if ((animation.isBlocks() || !player.isOp()) && !canUse(player, animation)) return "You don't have access to this animation.";
        final long now = System.currentTimeMillis();
        final long cooldown = plugin.getConfig().getLong("animations.preview_cooldown_seconds", 4) * 1000L;
        final Long last = previewCooldown.get(player.getUniqueId());
        if (last != null && now - last < cooldown && !player.hasPermission("ffa.animations.admin"))
            return "Wait a moment before the next preview.";

        final Location base = player.getLocation();
        Vector dir = base.getDirection().setY(0);
        if (dir.lengthSquared() < 1.0E-4) dir = new Vector(0, 0, 1);
        dir.normalize();
        final Location front = base.clone().add(dir.multiply(4));
        Location where = groundLocation(front);
        if (where == null) where = groundLocation(base);
        if (where == null) return "A preview can't be played here.";

        if (!start(animation, where, player, List.of(player)))
            return "Too many animations are running right now, try again later.";
        previewCooldown.put(player.getUniqueId(), now);
        return null;
    }

    /**
     * The DEFAULT kill animation for every kill of a player who has no animation of his own: the victim's body falls
     * over with the vanilla death sound (see {@link DeathBody}). The victim really died here, so the vanilla sound is
     * not played a second time.
     */
    private void playDefault(Player victim, @Nullable Collection<Player> viewers) {
        if (!plugin.getConfig().getBoolean("animations.default_death_body", true)) return;
        final Location at = victim.getLocation();
        final Collection<Player> who = viewers != null ? viewers : DeathBody.nearby(victim, at, 64);
        DeathBody.spawn(plugin, victim, at, who, plugin.getConfig().getInt("animations.death_body_ticks", 40), false);
    }

    @Nullable
    private KillAnimation resolve(Player killer) {
        final String id = getSelectedId(killer);
        if (id.equals(NONE)) return null;
        if (id.equals(RANDOM)) {
            final List<KillAnimation> usable = new ArrayList<>();
            for (KillAnimation animation : available())
                if (canUse(killer, animation)) usable.add(animation);
            if (usable.isEmpty()) return null;
            return usable.get(ThreadLocalRandom.current().nextInt(usable.size()));
        }
        final KillAnimation animation = get(id);
        return animation != null && canUse(killer, animation) ? animation : null;
    }

    @Nullable
    private Collection<Player> viewersFor(Player killer, Player victim) {
        if (plugin.getConfig().getBoolean("animations.show_to_all", true)) return null;
        return List.of(killer, victim);
    }

    /**
     * Snaps a location to the ground below it (at most 5 blocks down). Returns null when it is below the world
     * (void deaths), so nothing is drawn at the bottom of the world.
     */
    @Nullable
    private static Location groundLocation(Location loc) {
        final World world = loc.getWorld();
        if (world == null || loc.getY() < world.getMinHeight() + 1) return null;
        final int bx = loc.getBlockX(), bz = loc.getBlockZ();
        final int by = (int) Math.floor(loc.getY());
        try {
            for (int dy = 0; dy <= 5; dy++) {
                final int y = by - 1 - dy;
                if (y < world.getMinHeight()) break;
                final Block block = world.getBlockAt(bx, y, bz);
                if (block.getType().isSolid()) {
                    final Location result = loc.clone();
                    result.setY(y + 1);
                    return result;
                }
            }
        } catch (Throwable ignored) {
            // chunk problems etc.: just use the raw location
        }
        return loc.clone();
    }

    private boolean start(KillAnimation animation, Location where, Player owner, @Nullable Collection<Player> viewers) {
        finish(runs.remove(owner.getUniqueId())); // a new animation replaces the old one of the same player
        final int max = Math.max(1, plugin.getConfig().getInt("animations.max_concurrent", 8));
        if (runs.size() >= max) return false;
        if (animation.usesEntities()) { // block / sword animations spawn entities: they have their own, smaller limit
            final int maxBlocks = Math.max(1, plugin.getConfig().getInt("animations.max_concurrent_blocks", 3));
            int running = 0;
            for (Run run : runs.values()) if (run.animation.usesEntities()) running++;
            if (running >= maxBlocks) return false;
        }
        final boolean sounds = plugin.getConfig().getBoolean("animations.sounds", true);
        final AnimationContext context = new AnimationContext(where, owner, plugin.getLogger(), viewers, sounds, plugin);
        runs.put(owner.getUniqueId(), new Run(animation, context));
        if (task == null)
            task = plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, 1L, 1L);
        return true;
    }

    private void tick() {
        final Iterator<Run> iterator = runs.values().iterator();
        while (iterator.hasNext()) {
            final Run run = iterator.next();
            // The 3 second limit is enforced here as well, whatever the animation says
            boolean done = run.tick >= run.animation.ticks() || run.tick >= KillAnimation.MAX_TICKS;
            if (!done && Bukkit.getWorld(run.context.world().getUID()) == null)
                done = true; // the world was unloaded
            if (!done) {
                try {
                    run.context.advance();
                    run.animation.render(run.context, run.tick);
                } catch (Throwable ex) {
                    done = true;
                    if (brokenAnimations.add(run.animation.id()))
                        plugin.getLogger().warning("[Animations] '" + run.animation.id() + "' failed and was stopped: " + ex);
                }
                run.tick++;
            }
            if (done) {
                finish(run);
                iterator.remove();
            }
        }
        if (runs.isEmpty() && task != null) {
            task.cancel();
            task = null;
        }
    }

    /** Stops the running animation of this player (the one he started by killing / previewing). */
    public void stop(Player player) {
        finish(runs.remove(player.getUniqueId()));
    }

    /** Removes the blocks of a finished / stopped animation. */
    private static void finish(@Nullable Run run) {
        if (run != null) run.context.cleanup();
    }

    /** Stops every running animation. @return how many were running */
    public int stopAll() {
        final int count = runs.size();
        for (Run run : runs.values()) finish(run);
        runs.clear();
        if (task != null) {
            task.cancel();
            task = null;
        }
        return count;
    }

    public int runningCount() {
        return runs.size();
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        previewCooldown.remove(event.getPlayer().getUniqueId());
        pendingPurges.remove(event.getPlayer().getName());
    }

    // ------------------------------------------------------------------ menu

    public void openMenu(Player player) {
        openMenu(player, 0);
    }

    /** One page of the menu: the animations of ONE category (classic first, then blocks). */
    private record MenuPage(KillAnimation.Category category, List<KillAnimation> items) {
    }

    private List<MenuPage> menuPages() {
        final List<MenuPage> pages = new ArrayList<>();
        final List<KillAnimation> all = available();
        for (KillAnimation.Category category : KillAnimation.Category.values()) {
            final List<KillAnimation> list = new ArrayList<>();
            for (KillAnimation animation : all) if (animation.category() == category) list.add(animation);
            for (int i = 0; i < list.size(); i += PAGE_SIZE)
                pages.add(new MenuPage(category, list.subList(i, Math.min(list.size(), i + PAGE_SIZE))));
        }
        if (pages.isEmpty()) pages.add(new MenuPage(KillAnimation.Category.CLASSIC, List.of()));
        return pages;
    }

    private static String pageTitle(KillAnimation.Category category) {
        return switch (category) {
            case BLOCKS -> "&5Block animations";
            case SWORDS -> "&bSword animations";
            default -> "&8Kill animations";
        };
    }

    private static Material pageIcon(KillAnimation.Category category) {
        return switch (category) {
            case BLOCKS -> Material.END_CRYSTAL;
            case SWORDS -> Material.DIAMOND_SWORD;
            default -> Material.ARROW;
        };
    }

    private static String pageDescription(KillAnimation.Category category) {
        return switch (category) {
            case BLOCKS -> "&7Crazy block animations (no particles)";
            case SWORDS -> "&7Giant swords, light and cracks in the ground";
            default -> "&7Regular animations";
        };
    }

    /** "Delete for good?" window: a green button deletes, a red one cancels. */
    private void openConfirm(Player player, KillAnimation animation, int returnPage) {
        final ConfirmHolder holder = new ConfirmHolder(animation.id(), returnPage);
        holder.inventory = Bukkit.createInventory(holder, 27, legacy("&4Delete for good?"));
        final ItemStack info = new ItemStack(animation.icon());
        final ItemMeta meta = info.getItemMeta();
        meta.displayName(legacy(animation.displayName()));
        meta.lore(List.of(
                legacy("&7" + animation.description()),
                Component.empty(),
                legacy("&cThe animation is removed from the plugin,"),
                legacy("&cfrom every player and from the config."),
                legacy("&4&lThis can NOT be undone.")));
        meta.addItemFlags(ItemFlag.values());
        info.setItemMeta(meta);
        holder.inventory.setItem(13, info);
        holder.inventory.setItem(11, simpleItem(Material.LIME_CONCRETE, "&a&lYES, delete for good",
                "&7" + plain(animation.displayName()) + " will be gone forever"));
        holder.inventory.setItem(15, simpleItem(Material.RED_CONCRETE, "&c&lNo, keep it",
                "&7Nothing is deleted"));
        player.openInventory(holder.inventory);
    }

    public void openMenu(Player player, int page) {
        final List<MenuPage> pages = menuPages();
        final int current = Math.max(0, Math.min(page, pages.size() - 1));
        final MenuPage menuPage = pages.get(current);
        final boolean blocksPage = menuPage.category() == KillAnimation.Category.BLOCKS;

        final MenuHolder holder = new MenuHolder();
        holder.page = current;
        final String suffix = pages.size() > 1 ? " (" + (current + 1) + "/" + pages.size() + ")" : "";
        holder.inventory = Bukkit.createInventory(holder, 54, legacy(pageTitle(menuPage.category()) + suffix));

        final String selectedId = getSelectedId(player);
        for (int i = 0; i < menuPage.items().size(); i++) {
            final KillAnimation animation = menuPage.items().get(i);
            holder.inventory.setItem(i, animationItem(player, animation, selectedId));
            holder.slots.put(i, animation.id());
        }

        if (current > 0) {
            holder.inventory.setItem(45, simpleItem(Material.ARROW, "&eBack", "&7Page " + current,
                    pageTitle(pages.get(current - 1).category())));
            holder.slots.put(45, PREV);
        }
        if (current < pages.size() - 1) {
            final KillAnimation.Category nextCategory = pages.get(current + 1).category();
            final boolean nextSame = nextCategory == menuPage.category();
            holder.inventory.setItem(53, simpleItem(nextSame ? Material.ARROW : pageIcon(nextCategory),
                    nextSame ? "&eNext" : pageTitle(nextCategory) + " &e->", "&7Page " + (current + 2),
                    nextSame ? "&7More animations" : pageDescription(nextCategory)));
            holder.slots.put(53, NEXT);
        }
        if (menuPage.category() == KillAnimation.Category.SWORDS) {
            holder.inventory.setItem(46, simpleItem(Material.DIAMOND_SWORD, "&b&lSword animations",
                    "&7Giant swords, light and cracks in the ground",
                    "&7Nothing stays behind, nothing is in your way"));
        }
        if (blocksPage) {
            final boolean access = player.isOp() || player.hasPermission(BLOCKS_PERMISSION) || player.hasPermission("ffa.animations.*");
            holder.inventory.setItem(46, simpleItem(Material.PURPUR_BLOCK, "&5&lBlock animations",
                    "&7Made of blocks, no particles",
                    "&7The blocks are temporary and disappear by themselves",
                    access ? "&aYou have access" : "&cAvailable with a rank only"));
        }

        final boolean random = selectedId.equals(RANDOM);
        final ItemStack randomItem = simpleItem(Material.COMPASS, "&d&lRandom animation",
                "&7A new animation on every kill",
                !hasAccess(player) ? "&cLocked: you have no animations" : random ? "&aSelected" : "&eClick to select");
        if (random) glow(randomItem);
        holder.inventory.setItem(48, randomItem);
        holder.slots.put(48, RANDOM_SLOT);

        holder.inventory.setItem(49, simpleItem(Material.BOOK, "&6Your animation",
                "&7Current: " + describe(player),
                "&7Lasts 3 seconds at most",
                "",
                "&eLeft-click &7- select",
                "&eRight-click &7- preview"));

        holder.inventory.setItem(50, simpleItem(Material.BARRIER, "&c&lRemove animation",
                "&7Nothing will be played",
                "&7when you kill somebody",
                selectedId.equals(NONE) ? "&aNo animation right now" : "&eClick to remove"));
        holder.slots.put(50, REMOVE);

        player.openInventory(holder.inventory);
    }

    private ItemStack animationItem(Player player, KillAnimation animation, String selectedId) {
        final boolean usable = canUse(player, animation);
        final boolean chosen = usable && animation.id().equals(selectedId);
        final ItemStack item = new ItemStack(usable ? animation.icon() : Material.GRAY_DYE);
        final ItemMeta meta = item.getItemMeta();
        meta.displayName(legacy(animation.displayName()));
        final List<Component> lore = new ArrayList<>();
        lore.add(legacy("&7" + animation.description()));
        lore.add(legacy("&8Duration: " + seconds(animation) + " sec"));
        lore.add(Component.empty());
        if (animation.isBlocks()) lore.add(legacy("&5Block animation &8(no particles)"));
        if (animation.isSwords()) lore.add(legacy("&bSword animation"));
        if (!usable) lore.add(legacy(animation.isBlocks() ? "&cAvailable with a rank only" : "&cYou don't have access"));
        else if (chosen) lore.add(legacy("&aSelected"));
        else lore.add(legacy("&eLeft-click &7- select"));
        if (usable) lore.add(legacy("&eRight-click &7- preview"));
        if (player.hasPermission("ffa.animations.admin"))
            lore.add(legacy("&cShift + right-click &7- delete FOR GOOD"));
        meta.lore(lore);
        meta.addItemFlags(ItemFlag.values());
        if (chosen) meta.setEnchantmentGlintOverride(true);
        item.setItemMeta(meta);
        return item;
    }

    private static ItemStack simpleItem(Material material, String name, String... lore) {
        final ItemStack item = new ItemStack(material);
        final ItemMeta meta = item.getItemMeta();
        meta.displayName(legacy(name));
        final List<Component> lines = new ArrayList<>();
        for (String line : lore) lines.add(line.isEmpty() ? Component.empty() : legacy(line));
        meta.lore(lines);
        meta.addItemFlags(ItemFlag.values());
        item.setItemMeta(meta);
        return item;
    }

    private static void glow(ItemStack item) {
        final ItemMeta meta = item.getItemMeta();
        meta.setEnchantmentGlintOverride(true);
        item.setItemMeta(meta);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof MenuHolder holder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (event.getClickedInventory() == null || event.getClickedInventory() != event.getInventory()) return;
        final String value = holder.slots.get(event.getSlot());
        if (value == null) return;

        switch (value) {
            case PREV -> openMenu(player, holder.page - 1);
            case NEXT -> openMenu(player, holder.page + 1);
            case REMOVE -> {
                remove(player);
                player.sendMessage(c(PREFIX + "Animation removed."));
                openMenu(player, holder.page);
            }
            case RANDOM_SLOT -> {
                final String error = select(player, RANDOM);
                player.sendMessage(c(error != null ? "&c" + error : PREFIX + "A &drandom &fanimation now plays on every kill."));
                openMenu(player, holder.page);
            }
            default -> {
                final KillAnimation animation = get(value);
                if (animation == null) {
                    player.sendMessage(c("&cThis animation is no longer available."));
                    openMenu(player, holder.page);
                    return;
                }
                if (event.getClick() == ClickType.SHIFT_RIGHT) {
                    if (!player.hasPermission("ffa.animations.admin")) return;
                    openConfirm(player, animation, holder.page);
                    return;
                }
                if (event.getClick() == ClickType.RIGHT) {
                    final String error = preview(player, animation);
                    if (error != null) {
                        player.sendMessage(c("&c" + error));
                    } else {
                        player.closeInventory();
                        player.sendMessage(c(PREFIX + "Preview: " + animation.displayName()));
                    }
                    return;
                }
                final String error = select(player, animation.id());
                if (error != null) {
                    player.sendMessage(c("&c" + error));
                } else {
                    player.sendMessage(c(PREFIX + "Selected animation: " + animation.displayName()));
                    openMenu(player, holder.page);
                }
            }
        }
    }

    @EventHandler
    public void onConfirmClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof ConfirmHolder holder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (event.getClickedInventory() == null || event.getClickedInventory() != event.getInventory()) return;
        final int slot = event.getSlot();
        if (slot == 15) { // cancel
            player.sendMessage(c(PREFIX + "Nothing was deleted."));
            openMenu(player, holder.returnPage);
            return;
        }
        if (slot != 11) return;
        // checked again here: the window may have been open for a while
        if (!player.isOp() || !player.hasPermission("ffa.animations.admin")) {
            player.closeInventory();
            player.sendMessage(c("&cNo permission."));
            return;
        }
        final KillAnimation animation = animations.get(holder.id);
        final String name = animation == null ? holder.id : animation.displayName();
        if (purge(holder.id)) {
            player.sendMessage(c(PREFIX + "Animation deleted for good: " + name));
            plugin.getLogger().info("[Animations] " + player.getName() + " deleted the animation '" + holder.id + "' for good.");
        } else {
            player.sendMessage(c("&cThis animation does not exist any more."));
        }
        openMenu(player, holder.returnPage);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof MenuHolder || event.getInventory().getHolder() instanceof ConfirmHolder)
            event.setCancelled(true);
    }

}
