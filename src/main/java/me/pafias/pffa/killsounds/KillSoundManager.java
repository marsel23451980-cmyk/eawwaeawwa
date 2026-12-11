package me.pafias.pffa.killsounds;

import me.pafias.pffa.pFFA;
import me.pafias.pffa.ui.Items;
import me.pafias.pffa.ui.Menu;
import me.pafias.pffa.ui.Ui;
import me.pafias.pffa.util.YamlStore;
import me.pafias.putils.CC;
import me.pafias.putils.Tasks;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.SoundCategory;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Kill sounds: /killsounds (also /kill sounds). The killer's selected sound plays when he kills somebody.
 * A sound can have several layers (sound, volume, pitch, delay in ticks), so it can be a short melody.
 * <ul>
 *     <li>Free for everybody: no permission and not locked.</li>
 *     <li>Rank: set a permission on the sound.</li>
 *     <li>Locked: only obtainable as a reward (quests, achievements, advent, login streak, ...) or with /killsounds give.</li>
 * </ul>
 * Everything is edited in game with /killsounds admin. File: killsounds.yml
 */
public class KillSoundManager {

    public static final String PERMISSION = "ffa.killsounds";
    public static final String ADMIN_PERMISSION = "ffa.killsounds.admin";
    /** Plays every sound, even the locked ones (operators). */
    public static final String ALL_PERMISSION = "ffa.killsounds.all";
    public static final String NONE = "none";
    public static final String RANDOM = "random";
    private static final String PREFIX = "&6[KillSounds] &f";
    private static final int MAX_LAYERS = 7;

    public static final class Layer {
        public String sound;
        public float volume;
        public float pitch;
        public int delay;

        public Layer(String sound, float volume, float pitch, int delay) {
            this.sound = sound;
            this.volume = volume;
            this.pitch = pitch;
            this.delay = delay;
        }

        public String line() {
            return sound + " " + volume + " " + pitch + " " + delay;
        }
    }

    public static final class KillSound {
        public final String id;
        public String name;
        public Material icon;
        public String permission = "";
        public boolean locked;
        public final List<Layer> layers = new ArrayList<>();

        KillSound(String id, String name, Material icon) {
            this.id = id;
            this.name = name;
            this.icon = icon;
        }

        public String id() {
            return id;
        }
    }

    public enum Mode {KILLER, WORLD}

    private final pFFA plugin;
    private final YamlStore store;
    private final Map<String, KillSound> sounds = new LinkedHashMap<>();
    private final Map<UUID, Long> previewCooldown = new ConcurrentHashMap<>();
    private Mode mode = Mode.KILLER;
    private double volumeMultiplier = 1.0;

    public KillSoundManager(pFFA plugin) {
        this.plugin = plugin;
        this.store = new YamlStore(plugin, "killsounds.yml", 30);
        load();
    }

    public void shutdown() {
        store.shutdown();
    }

    // ------------------------------------------------------------------ storage

    private void load() {
        sounds.clear();
        final ConfigurationSection cfg = store.cfg();
        if (store.isFresh()) {
            defaults();
            saveDefs();
            return;
        }
        try {
            mode = Mode.valueOf(cfg.getString("settings.mode", "KILLER").toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            mode = Mode.KILLER;
        }
        volumeMultiplier = Math.max(0.1, Math.min(2.0, cfg.getDouble("settings.volume_multiplier", 1.0)));
        final ConfigurationSection section = cfg.getConfigurationSection("sounds");
        if (section == null) return;
        for (String id : section.getKeys(false)) {
            final ConfigurationSection s = section.getConfigurationSection(id);
            if (s == null) continue;
            final KillSound sound = new KillSound(id, s.getString("name", "&f" + id),
                    Items.material(s.getString("icon"), Material.NOTE_BLOCK));
            sound.permission = s.getString("permission", "");
            sound.locked = s.getBoolean("locked", false);
            for (Map<?, ?> map : s.getMapList("layers")) {
                try {
                    sound.layers.add(new Layer(String.valueOf(map.get("sound")),
                            Float.parseFloat(String.valueOf(map.get("volume"))),
                            Float.parseFloat(String.valueOf(map.get("pitch"))),
                            Integer.parseInt(String.valueOf(map.get("delay")))));
                } catch (Exception ignored) {
                    // broken layer: skipped
                }
            }
            sounds.put(id, sound);
        }
    }

    public void saveDefs() {
        final ConfigurationSection cfg = store.cfg();
        cfg.set("settings.mode", mode.name());
        cfg.set("settings.volume_multiplier", volumeMultiplier);
        cfg.set("sounds", null);
        for (KillSound sound : sounds.values()) {
            final String path = "sounds." + sound.id;
            cfg.set(path + ".name", sound.name);
            cfg.set(path + ".icon", sound.icon.name());
            cfg.set(path + ".permission", sound.permission);
            cfg.set(path + ".locked", sound.locked);
            final List<Map<String, Object>> layers = new ArrayList<>();
            for (Layer layer : sound.layers) {
                final Map<String, Object> map = new LinkedHashMap<>();
                map.put("sound", layer.sound);
                map.put("volume", layer.volume);
                map.put("pitch", layer.pitch);
                map.put("delay", layer.delay);
                layers.add(map);
            }
            cfg.set(path + ".layers", layers);
        }
        store.markDirty();
    }

    private void add(String id, String name, Material icon, String permission, boolean locked, Object... layers) {
        final KillSound sound = new KillSound(id, name, icon);
        sound.permission = permission;
        sound.locked = locked;
        for (int i = 0; i + 3 < layers.length; i += 4)
            sound.layers.add(new Layer((String) layers[i], ((Number) layers[i + 1]).floatValue(),
                    ((Number) layers[i + 2]).floatValue(), ((Number) layers[i + 3]).intValue()));
        sounds.put(id, sound);
    }

    private void defaults() {
        // free for everybody
        add("ding", "&aDing", Material.EXPERIENCE_BOTTLE, "", false, "entity.experience_orb.pickup", 1, 1.0, 0);
        add("levelup", "&aLevel up", Material.EMERALD, "", false, "entity.player.levelup", 1, 1.2, 0);
        add("pling", "&bDouble pling", Material.NOTE_BLOCK, "", false,
                "block.note_block.pling", 1.5, 1.6, 0, "block.note_block.pling", 1.5, 2.0, 3);
        add("bell", "&6Bell", Material.BELL, "", false, "block.bell.use", 1, 1.4, 0);
        add("anvil", "&7Anvil", Material.ANVIL, "", false, "block.anvil.land", 0.8, 1.3, 0);
        add("headshot", "&cHeadshot", Material.BOW, "", false,
                "entity.arrow.hit_player", 1, 1.0, 0, "entity.player.attack.crit", 1, 1.0, 2);
        // rank sounds
        add("thunder", "&eThunder", Material.LIGHTNING_ROD, "ffa.killsounds.vip", false, "entity.lightning_bolt.thunder", 0.8, 1.2, 0);
        add("dragon", "&5Dragon", Material.DRAGON_HEAD, "ffa.killsounds.vip", false, "entity.ender_dragon.growl", 0.8, 1.0, 0);
        add("boom", "&cBoom", Material.TNT, "ffa.killsounds.vip", false,
                "entity.dragon_fireball.explode", 0.9, 1.1, 0, "entity.firework_rocket.blast", 1, 0.8, 2);
        add("totem", "&6Totem", Material.TOTEM_OF_UNDYING, "ffa.killsounds.vip", false, "item.totem.use", 0.8, 1.0, 0);
        // rewards only
        add("wither", "&8Wither", Material.WITHER_SKELETON_SKULL, "", true, "entity.wither.spawn", 0.5, 1.4, 0);
        add("trident", "&3Trident storm", Material.TRIDENT, "", true, "item.trident.thunder", 1, 1.0, 0);
        add("melody", "&dMelody", Material.JUKEBOX, "", true,
                "block.note_block.harp", 1.5, 1.0, 0, "block.note_block.harp", 1.5, 1.26, 3,
                "block.note_block.harp", 1.5, 1.5, 6, "block.note_block.harp", 1.5, 2.0, 9);
    }

    // ------------------------------------------------------------------ access

    public List<KillSound> all() {
        return new ArrayList<>(sounds.values());
    }

    public List<String> ids() {
        return new ArrayList<>(sounds.keySet());
    }

    public KillSound get(String id) {
        return id == null ? null : sounds.get(id.toLowerCase(Locale.ROOT));
    }

    public KillSound create(String id) {
        id = id.toLowerCase(Locale.ROOT);
        if (!id.matches("[a-z0-9_\\-]{1,24}") || sounds.containsKey(id)) return null;
        final KillSound sound = new KillSound(id, "&f" + Items.pretty(id), Material.NOTE_BLOCK);
        sound.layers.add(new Layer("entity.experience_orb.pickup", 1f, 1f, 0));
        sounds.put(id, sound);
        saveDefs();
        return sound;
    }

    public boolean delete(String id) {
        if (sounds.remove(id.toLowerCase(Locale.ROOT)) == null) return false;
        final ConfigurationSection players = store.cfg().getConfigurationSection("players");
        if (players != null) {
            for (String uuid : players.getKeys(false)) {
                if (id.equalsIgnoreCase(players.getString(uuid + ".selected"))) players.set(uuid + ".selected", null);
                final List<String> owned = new ArrayList<>(players.getStringList(uuid + ".owned"));
                if (owned.remove(id.toLowerCase(Locale.ROOT))) players.set(uuid + ".owned", owned);
            }
        }
        saveDefs();
        return true;
    }

    public boolean owns(UUID uuid, String id) {
        return store.cfg().getStringList("players." + uuid + ".owned").contains(id.toLowerCase(Locale.ROOT));
    }

    public boolean grant(UUID uuid, String id) {
        final KillSound sound = get(id);
        if (sound == null) return false;
        final List<String> owned = new ArrayList<>(store.cfg().getStringList("players." + uuid + ".owned"));
        if (!owned.contains(sound.id)) owned.add(sound.id);
        store.cfg().set("players." + uuid + ".owned", owned);
        store.markDirty();
        return true;
    }

    public boolean revoke(UUID uuid, String id) {
        final KillSound sound = get(id);
        if (sound == null) return false;
        final List<String> owned = new ArrayList<>(store.cfg().getStringList("players." + uuid + ".owned"));
        owned.remove(sound.id);
        store.cfg().set("players." + uuid + ".owned", owned);
        if (sound.id.equals(store.cfg().getString("players." + uuid + ".selected")))
            store.cfg().set("players." + uuid + ".selected", null);
        store.markDirty();
        return true;
    }

    public boolean canUse(Player player, KillSound sound) {
        if (player.hasPermission(ALL_PERMISSION)) return true;
        if (owns(player.getUniqueId(), sound.id)) return true;
        if (sound.locked) return false;
        return sound.permission.isBlank() || player.hasPermission(sound.permission);
    }

    public String getSelectedId(Player player) {
        return store.cfg().getString("players." + player.getUniqueId() + ".selected", NONE);
    }

    /** @return null on success, otherwise the error */
    public String select(Player player, String id) {
        if (id.equalsIgnoreCase(RANDOM)) {
            store.cfg().set("players." + player.getUniqueId() + ".selected", RANDOM);
            store.markDirty();
            return null;
        }
        final KillSound sound = get(id);
        if (sound == null) return "No such kill sound.";
        if (!canUse(player, sound)) return "You do not have this kill sound yet.";
        store.cfg().set("players." + player.getUniqueId() + ".selected", sound.id);
        store.markDirty();
        return null;
    }

    public void remove(Player player) {
        store.cfg().set("players." + player.getUniqueId() + ".selected", null);
        store.markDirty();
    }

    public String describe(Player player) {
        final String selected = getSelectedId(player);
        if (selected.equals(NONE)) return "&7None";
        if (selected.equals(RANDOM)) return "&dRandom";
        final KillSound sound = get(selected);
        return sound == null ? "&7None" : sound.name;
    }

    // ------------------------------------------------------------------ playing

    public static boolean validSound(String key) {
        try {
            final NamespacedKey namespaced = NamespacedKey.fromString(key.toLowerCase(Locale.ROOT));
            return namespaced != null && Registry.SOUNDS.get(namespaced) != null;
        } catch (Throwable t) {
            return true; // cannot check on this server version: trust the admin
        }
    }

    private static String key(String sound) {
        final String lower = sound.toLowerCase(Locale.ROOT);
        return lower.contains(":") ? lower : "minecraft:" + lower;
    }

    private void play(KillSound sound, Player listener, org.bukkit.Location at, boolean world) {
        for (Layer layer : sound.layers) {
            final float volume = (float) Math.max(0.05, layer.volume * volumeMultiplier);
            final Runnable run = () -> {
                try {
                    if (world && at.getWorld() != null) {
                        at.getWorld().playSound(at, key(layer.sound), SoundCategory.PLAYERS, volume, layer.pitch);
                    } else if (listener.isOnline()) {
                        listener.playSound(listener.getLocation(), key(layer.sound), SoundCategory.PLAYERS, volume, layer.pitch);
                    }
                } catch (Throwable ignored) {
                    // a wrong sound id must never break a kill
                }
            };
            if (layer.delay <= 0) run.run();
            else Tasks.runLaterSync(layer.delay, run);
        }
    }

    /** Called when {@code killer} killed {@code victim}. */
    public void playKill(Player killer, Player victim) {
        String selected = getSelectedId(killer);
        if (selected.equals(NONE)) return;
        KillSound sound;
        if (selected.equals(RANDOM)) {
            final List<KillSound> usable = new ArrayList<>();
            for (KillSound s : sounds.values()) if (canUse(killer, s)) usable.add(s);
            if (usable.isEmpty()) return;
            sound = usable.get(java.util.concurrent.ThreadLocalRandom.current().nextInt(usable.size()));
        } else {
            sound = get(selected);
            if (sound == null || !canUse(killer, sound)) return;
        }
        play(sound, killer, victim.getLocation(), mode == Mode.WORLD);
    }

    public String preview(Player player, KillSound sound) {
        final long now = System.currentTimeMillis();
        final Long last = previewCooldown.get(player.getUniqueId());
        if (last != null && now - last < 1200 && !player.hasPermission(ADMIN_PERMISSION)) return "Wait a moment.";
        previewCooldown.put(player.getUniqueId(), now);
        play(sound, player, player.getLocation(), false);
        return null;
    }

    // ------------------------------------------------------------------ player menu

    public void openMenu(Player player) {
        openMenu(player, 0);
    }

    public void openMenu(Player player, int page) {
        final List<KillSound> list = all();
        final int pages = Ui.pageCount(list.size(), 45);
        final int current = Math.max(0, Math.min(page, pages - 1));
        final Menu menu = new Menu("&8Kill sounds &7(" + (current + 1) + "/" + pages + ")", 6);
        final String selected = getSelectedId(player);
        for (int i = 0; i < 45; i++) {
            final int index = current * 45 + i;
            if (index >= list.size()) break;
            final KillSound sound = list.get(index);
            final boolean usable = canUse(player, sound);
            final boolean isSelected = sound.id.equals(selected);
            final List<String> lore = new ArrayList<>();
            lore.add("");
            if (isSelected) lore.add("&a&lSELECTED");
            else if (usable) lore.add("&eLeft-click: &7select");
            else lore.add(sound.locked ? "&cLocked &7- get it as a reward" : "&cLocked &7- you need a higher rank");
            lore.add("&bRight-click: &7preview");
            final var stack = Items.of(usable ? sound.icon : Material.GRAY_DYE, sound.name, lore);
            menu.set(i, isSelected ? Items.glow(stack) : stack, c -> {
                if (c.right()) {
                    final String error = preview(c.player(), sound);
                    if (error != null) c.player().sendMessage(CC.t("&c" + error));
                    return;
                }
                final String error = select(c.player(), sound.id);
                if (error != null) {
                    c.player().sendMessage(CC.t("&c" + error));
                    return;
                }
                Ui.click(c.player());
                c.player().sendMessage(CC.t(PREFIX + "Selected: " + sound.name));
                openMenu(c.player(), current);
            });
        }
        if (current > 0)
            menu.set(45, Items.of(Material.ARROW, "&ePrevious page"), c -> openMenu(c.player(), current - 1));
        menu.set(47, Items.of(Material.BARRIER, "&cNo kill sound", "&7Nothing plays when you kill."), c -> {
            remove(c.player());
            Ui.click(c.player());
            openMenu(c.player(), current);
        });
        menu.set(49, Items.of(Material.NOTE_BLOCK, "&6Your kill sound", "&7Selected: " + describe(player)));
        menu.set(51, Items.of(Material.ENDER_PEARL, "&dRandom", "&7A random sound you own plays", "&7on every kill."), c -> {
            select(c.player(), RANDOM);
            Ui.click(c.player());
            openMenu(c.player(), current);
        });
        if (current < pages - 1)
            menu.set(53, Items.of(Material.ARROW, "&eNext page"), c -> openMenu(c.player(), current + 1));
        if (player.hasPermission(ADMIN_PERMISSION))
            menu.set(52, Items.of(Material.COMMAND_BLOCK, "&c&lAdmin panel"), c -> openAdmin(c.player(), 0));
        menu.fillEmpty().open(player);
    }

    // ------------------------------------------------------------------ admin panel

    public void openAdmin(Player player, int page) {
        final List<KillSound> list = all();
        final int pages = Ui.pageCount(list.size(), 45);
        final int current = Math.max(0, Math.min(page, pages - 1));
        final Menu menu = new Menu("&8Kill sounds admin &7(" + (current + 1) + "/" + pages + ")", 6);
        for (int i = 0; i < 45; i++) {
            final int index = current * 45 + i;
            if (index >= list.size()) break;
            final KillSound sound = list.get(index);
            menu.set(i, Items.of(sound.icon, sound.name, "&7id: &f" + sound.id,
                    "&7Access: " + access(sound), "&7Layers: &f" + sound.layers.size(), "", "&eClick to edit"),
                    c -> openEdit(c.player(), sound));
        }
        if (current > 0) menu.set(45, Items.of(Material.ARROW, "&ePrevious page"), c -> openAdmin(c.player(), current - 1));
        menu.set(47, Items.of(Material.COMPARATOR, "&eSettings", "&7Where the sound is heard,", "&7and its volume."), c -> openSettings(c.player()));
        menu.set(49, Items.of(Material.EMERALD, "&a&lNew kill sound"), c -> {
            Ui.prompt(c.player(), "Id of the new kill sound (letters, numbers, _ -):", text -> {
                final KillSound created = create(text);
                if (created == null) {
                    c.player().sendMessage(CC.t("&cInvalid id or it exists already."));
                    openAdmin(c.player(), current);
                    return;
                }
                openEdit(c.player(), created);
            }, () -> openAdmin(c.player(), current));
        });
        menu.set(51, Items.of(Material.BOOK, "&eHelp", "&7Access: no permission and not locked", "&7= everybody. A permission = rank.", "&7Locked = rewards / /killsounds give."));
        if (current < pages - 1) menu.set(53, Items.of(Material.ARROW, "&eNext page"), c -> openAdmin(c.player(), current + 1));
        menu.set(46, Items.back(), c -> openMenu(c.player(), 0));
        menu.fillEmpty().open(player);
    }

    private static String access(KillSound sound) {
        if (sound.locked) return "&cRewards only";
        if (!sound.permission.isBlank()) return "&6Rank &7(" + sound.permission + ")";
        return "&aEverybody";
    }

    private void openEdit(Player player, KillSound sound) {
        final Menu menu = new Menu("&8Edit: " + sound.id, 5);
        final Runnable again = () -> openEdit(player, sound);
        menu.set(4, Items.of(sound.icon, sound.name, "&7id: &f" + sound.id, "&7Access: " + access(sound)));
        menu.set(10, Items.of(Material.NAME_TAG, "&eName", "&7" + sound.name, "", "&eClick to change"), c ->
                Ui.prompt(c.player(), "New name (colour codes with &):", text -> {
                    sound.name = text;
                    saveDefs();
                    again.run();
                }, again));
        menu.set(11, Items.of(Material.ITEM_FRAME, "&eIcon", "&7" + sound.icon.name(), "", "&eClick to change"), c ->
                Ui.prompt(c.player(), "Material name of the icon (e.g. BELL, NOTE_BLOCK):", text -> {
                    final Material material = Items.material(text, null);
                    if (material == null) c.player().sendMessage(CC.t("&cThat is not an item."));
                    else {
                        sound.icon = material;
                        saveDefs();
                    }
                    again.run();
                }, again));
        menu.set(12, Items.of(Material.PAPER, "&ePermission", "&7" + (sound.permission.isBlank() ? "none" : sound.permission),
                "", "&eClick to change", "&7Type &fnone &7to remove it."), c ->
                Ui.prompt(c.player(), "Permission (or 'none'):", text -> {
                    sound.permission = text.equalsIgnoreCase("none") ? "" : text;
                    saveDefs();
                    again.run();
                }, again));
        menu.set(13, Items.of(sound.locked ? Material.RED_DYE : Material.LIME_DYE, "&eRewards only: " + (sound.locked ? "&cYES" : "&aNO"),
                "&7Locked sounds can only be won", "&7(quests, achievements, ...).", "", "&eClick to toggle"), c -> {
            sound.locked = !sound.locked;
            saveDefs();
            again.run();
        });
        menu.set(15, Items.of(Material.NOTE_BLOCK, "&bTest", "&7Plays the sound for you."), c -> {
            play(sound, c.player(), c.player().getLocation(), false);
        });
        menu.set(16, Items.of(Material.TNT, "&c&lDelete", "&7For everybody. Cannot be undone."), c ->
                Ui.confirm(c.player(), "&8Delete " + sound.id + "?", "Delete " + sound.id, () -> {
                    delete(sound.id);
                    openAdmin(c.player(), 0);
                }, again));
        for (int i = 0; i < sound.layers.size() && i < MAX_LAYERS; i++) {
            final int index = i;
            final Layer layer = sound.layers.get(i);
            menu.set(19 + i, Items.of(Material.MUSIC_DISC_CAT, "&eLayer " + (i + 1), "&7sound: &f" + layer.sound,
                    "&7volume: &f" + layer.volume, "&7pitch: &f" + layer.pitch, "&7delay: &f" + layer.delay + " ticks", "",
                    "&eLeft-click: &7change", "&cRight-click: &7remove"), c -> {
                if (c.right()) {
                    if (sound.layers.size() <= 1) {
                        c.player().sendMessage(CC.t("&cA sound needs at least one layer."));
                        return;
                    }
                    sound.layers.remove(index);
                    saveDefs();
                    again.run();
                    return;
                }
                promptLayer(c.player(), sound, index, again);
            });
        }
        menu.set(31, Items.of(Material.LIME_DYE, "&a&lAdd a layer", "&7Up to " + MAX_LAYERS + " layers. A layer is one", "&7sound with a delay: melodies!"), c -> {
            if (sound.layers.size() >= MAX_LAYERS) {
                c.player().sendMessage(CC.t("&cThere can be at most " + MAX_LAYERS + " layers."));
                return;
            }
            promptLayer(c.player(), sound, -1, again);
        });
        menu.set(36, Items.back(), c -> openAdmin(c.player(), 0));
        menu.fillEmpty().open(player);
    }

    private void promptLayer(Player player, KillSound sound, int index, Runnable again) {
        Ui.prompt(player, "Type: <sound> [volume] [pitch] [delay ticks]   e.g. entity.player.levelup 1 1.2 0", text -> {
            final String[] parts = text.split("\\s+");
            try {
                final String name = parts[0].toLowerCase(Locale.ROOT);
                if (!validSound(name)) {
                    player.sendMessage(CC.t("&c'" + name + "' is not a Minecraft sound (look at the sound list on the wiki)."));
                    again.run();
                    return;
                }
                final float volume = parts.length > 1 ? Math.max(0.1f, Math.min(4f, Float.parseFloat(parts[1]))) : 1f;
                final float pitch = parts.length > 2 ? Math.max(0.5f, Math.min(2f, Float.parseFloat(parts[2]))) : 1f;
                final int delay = parts.length > 3 ? Math.max(0, Math.min(60, Integer.parseInt(parts[3]))) : 0;
                final Layer layer = new Layer(name, volume, pitch, delay);
                if (index >= 0 && index < sound.layers.size()) sound.layers.set(index, layer);
                else sound.layers.add(layer);
                saveDefs();
                play(sound, player, player.getLocation(), false);
            } catch (NumberFormatException ex) {
                player.sendMessage(CC.t("&cVolume, pitch and delay must be numbers."));
            }
            again.run();
        }, again);
    }

    private void openSettings(Player player) {
        final Menu menu = new Menu("&8Kill sound settings", 3);
        menu.set(11, Items.of(Material.JUKEBOX, "&eWho hears it: &f" + (mode == Mode.KILLER ? "only the killer" : "everybody nearby"),
                "&7Nearby = played at the place where", "&7the victim died.", "", "&eClick to toggle"), c -> {
            mode = mode == Mode.KILLER ? Mode.WORLD : Mode.KILLER;
            saveDefs();
            openSettings(c.player());
        });
        menu.set(15, Items.of(Material.NOTE_BLOCK, "&eVolume: &f" + String.format(Locale.ROOT, "%.1f", volumeMultiplier) + "x",
                "&7Multiplies the volume of all sounds.", "", "&eLeft-click: &7+0.1", "&eRight-click: &7-0.1"), c -> {
            volumeMultiplier = Math.max(0.1, Math.min(2.0, volumeMultiplier + (c.left() ? 0.1 : -0.1)));
            volumeMultiplier = Math.round(volumeMultiplier * 10) / 10.0;
            saveDefs();
            openSettings(c.player());
        });
        menu.set(18, Items.back(), c -> openAdmin(c.player(), 0));
        menu.fillEmpty().open(player);
    }
}
