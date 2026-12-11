package me.pafias.pffa.cases;

import me.pafias.pffa.cosmetics.CosmeticsManager;
import me.pafias.pffa.pFFA;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * All the menus of the cases:
 * <ul>
 *     <li>players: the list of the cases they own, the contents of a case, the opening roulette;</li>
 *     <li>admins ({@code ffa.cases.admin}): the list of all cases, the case editor (name, icon, description,
 *     weights, duplicates) and the pickers to add trims / tags / chat colours / animations.</li>
 * </ul>
 */
public class CaseGui implements Listener {

    @FunctionalInterface
    private interface Action {
        void run(Player player, InventoryClickEvent event);
    }

    private static final class Menu implements InventoryHolder {
        final Map<Integer, Action> actions = new HashMap<>();
        final boolean admin;
        Inventory inventory;

        Menu(boolean admin) {
            this.admin = admin;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    /** The one case menu: idle (finished == true) until the chest is clicked, then the roulette runs in the middle row. */
    private static final class RouletteHolder implements InventoryHolder {
        final UUID uuid;
        final CaseDefinition def;
        CaseItem reward;
        final List<CaseItem> strip = new ArrayList<>();
        Inventory inventory;
        int offset = 0;
        int steps;
        /** true while nothing is rolling (the screen just shows the crate) */
        boolean finished = true;
        BukkitTask task;
        /** Puts the chest back a moment after the reward was shown. */
        BukkitTask resetTask;

        RouletteHolder(UUID uuid, CaseDefinition def) {
            this.uuid = uuid;
            this.def = def;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private static final int PER_PAGE = 45;
    /** Length of the strip that scrolls by in the roulette; the reward sits at WINNER_INDEX. */
    private static final int STRIP_LENGTH = 60;
    private static final int WINNER_INDEX = 54;

    private final pFFA plugin;
    private final CaseManager manager;
    private final Map<UUID, RouletteHolder> rolling = new ConcurrentHashMap<>();

    public CaseGui(pFFA plugin, CaseManager manager) {
        this.plugin = plugin;
        this.manager = manager;
    }

    /** True for every inventory this class made (menus and the roulette). */
    static boolean isCaseInventory(Inventory inventory) {
        final InventoryHolder holder = inventory.getHolder();
        return holder instanceof Menu || holder instanceof RouletteHolder;
    }

    /** Called on shutdown / reload: finishes running roulettes (the reward was already given) and closes our menus. */
    public void shutdown() {
        for (RouletteHolder holder : new ArrayList<>(rolling.values())) {
            finish(Bukkit.getPlayer(holder.uuid), holder, false);
        }
        for (Player player : Bukkit.getOnlinePlayers()) {
            final InventoryHolder top = player.getOpenInventory().getTopInventory().getHolder();
            if (top instanceof Menu || top instanceof RouletteHolder)
                player.closeInventory();
        }
    }

    // ------------------------------------------------------------------ helpers

    private static ItemStack item(Material material, String name, List<String> lore) {
        final ItemStack stack = new ItemStack(material);
        final ItemMeta meta = stack.getItemMeta();
        meta.displayName(CaseManager.text(name));
        if (!lore.isEmpty()) {
            final List<net.kyori.adventure.text.Component> components = new ArrayList<>();
            for (String line : lore) components.add(CaseManager.text(line));
            meta.lore(components);
        }
        meta.addItemFlags(ItemFlag.values());
        stack.setItemMeta(meta);
        return stack;
    }

    private static ItemStack item(Material material, String name, String... lore) {
        return item(material, name, List.of(lore));
    }

    private static ItemStack glow(ItemStack stack) {
        final ItemMeta meta = stack.getItemMeta();
        meta.setEnchantmentGlintOverride(true);
        stack.setItemMeta(meta);
        return stack;
    }

    private static ItemStack filler(Material material) {
        return item(material, " ");
    }

    private Menu menu(String title, int size, boolean admin) {
        final Menu menu = new Menu(admin);
        menu.inventory = Bukkit.createInventory(menu, size, CaseManager.text(title));
        return menu;
    }

    private static int pages(int total) {
        return Math.max(1, (total + PER_PAGE - 1) / PER_PAGE);
    }

    private static int clampPage(int page, int total) {
        return Math.max(0, Math.min(page, pages(total) - 1));
    }

    /** The icon of a reward, with the type and (optionally) extra lines. */
    private ItemStack rewardStack(CaseItem item, List<String> extra) {
        final CaseManager.Shown shown = manager.describe(item);
        final List<String> lore = new ArrayList<>();
        lore.add("&7Type: &f" + shown.typeLabel());
        if (shown.detail() != null && !shown.detail().isBlank())
            lore.add("&7" + shown.detail());
        lore.addAll(extra);
        return item(shown.icon(), shown.name(), lore);
    }

    private boolean isAdmin(Player player) {
        return player.hasPermission(CaseManager.ADMIN_PERMISSION);
    }

    // ------------------------------------------------------------------ player: my cases

    public void openPlayerMenu(Player player) {
        final Map<String, Integer> owned = manager.getBalances(player.getUniqueId());
        if (owned.isEmpty()) {
            manager.send(player, "&cYou don't have any cases.");
            return;
        }
        final int size = Math.max(9, ((Math.min(owned.size(), 54) + 8) / 9) * 9);
        final Menu menu = menu("&8Your cases", size, false);
        int slot = 0;
        for (Map.Entry<String, Integer> entry : owned.entrySet()) {
            if (slot >= 54) break;
            final CaseDefinition def = manager.getCase(entry.getKey());
            if (def == null) continue;
            final List<String> lore = new ArrayList<>();
            for (String line : def.descriptionLines()) lore.add("&7" + line);
            if (!lore.isEmpty()) lore.add("");
            lore.add("&7You have: &e" + entry.getValue());
            lore.add("&7Rewards inside: &f" + manager.validItems(def).size());
            lore.add("");
            lore.add("&aLeft-click &7to open");
            lore.add("&eRight-click &7to see what is inside");
            final ItemStack stack = item(def.icon(), def.display(), lore);
            stack.setAmount(Math.max(1, Math.min(64, entry.getValue())));
            menu.inventory.setItem(slot, stack);
            menu.actions.put(slot, (p, e) -> {
                if (e.isRightClick())
                    openPreview(p, def, 0, () -> openPlayerMenu(p));
                else
                    open(p, def);
            });
            slot++;
        }
        player.openInventory(menu.inventory);
    }

    // ------------------------------------------------------------------ everybody: what is inside

    public void openPreview(Player player, CaseDefinition def, int page, Runnable back) {
        final List<CaseItem> list = new ArrayList<>(manager.validItems(def));
        list.sort(Comparator.comparingInt(CaseItem::weight)); // rarest first
        page = clampPage(page, list.size());
        final int currentPage = page;
        final Menu menu = menu("&8Inside: &r" + def.display(), 54, false);

        for (int i = page * PER_PAGE; i < list.size() && i < (page + 1) * PER_PAGE; i++) {
            final CaseItem entry = list.get(i);
            final List<String> extra = new ArrayList<>();
            extra.add("&7Chance: &a" + CaseManager.percent(manager.chance(def, entry)));
            extra.add(manager.owns(player.getUniqueId(), entry) ? "&aYou already own this" : "&7You don't own this yet");
            menu.inventory.setItem(i - page * PER_PAGE, rewardStack(entry, extra));
        }

        menu.inventory.setItem(45, item(Material.ARROW, "&eBack"));
        menu.actions.put(45, (p, e) -> {
            if (back != null) back.run();
            else p.closeInventory();
        });
        if (pages(list.size()) > 1) {
            menu.inventory.setItem(53, item(Material.SPECTRAL_ARROW, "&ePage " + (page + 1) + "/" + pages(list.size()),
                    "&7Click for the next page"));
            menu.actions.put(53, (p, e) -> openPreview(p, def, (currentPage + 1) % pages(list.size()), back));
        }
        player.openInventory(menu.inventory);
    }

    // ------------------------------------------------------------------ the one case menu + roulette
    //
    //  row 0:   . . . . [arrow] . . . .
    //  row 1:   . . . . [CHEST] . . . .   <- click the chest to open the case (needs a key);
    //                                        while opening, this row is the roulette strip
    //  row 2:   . . . . [arrow] . . . .

    private static final int SLOT_ARROW_TOP = 4;
    private static final int STRIP_START = 9;
    private static final int SLOT_CHEST = 13;
    private static final int STRIP_CENTER = 13;
    private static final int SLOT_ARROW_BOTTOM = 22;
    /** How long the reward stays in the middle before the chest comes back. */
    private static final long REVEAL_TICKS = 50L;

    /** Window title. config.yml cases.gui_title, %case% = the case name (put a resource pack glyph in front for a custom background). */
    private String crateTitle(CaseDefinition def) {
        return plugin.getConfig().getString("cases.gui_title", "&8%case%").replace("%case%", def.display());
    }

    /**
     * Opens the case menu: a chest in the middle. Nothing is used up until the chest is clicked,
     * and that only works while the player has a key (a copy of this case).
     *
     * @return false if the menu could not be opened
     */
    public boolean open(Player player, CaseDefinition def) {
        final UUID uuid = player.getUniqueId();
        if (rolling.containsKey(uuid)) {
            manager.send(player, "&cYou are already opening a case.");
            return false;
        }
        final RouletteHolder holder = new RouletteHolder(uuid, def);
        holder.inventory = Bukkit.createInventory(holder, 27, CaseManager.text(crateTitle(def)));
        drawCrate(holder);
        player.openInventory(holder.inventory);
        return true;
    }

    /** Background and the chest in the middle (also used to put the chest back after an opening). */
    private void drawCrate(RouletteHolder holder) {
        final Inventory inv = holder.inventory;
        final CaseDefinition def = holder.def;
        final ItemStack background = filler(Material.GRAY_STAINED_GLASS_PANE);
        for (int i = 0; i < inv.getSize(); i++)
            inv.setItem(i, background);

        final int keys = manager.getBalance(holder.uuid, def.id());
        final List<String> lore = new ArrayList<>();
        for (String line : def.descriptionLines()) lore.add("&7" + line);
        if (!lore.isEmpty()) lore.add("");
        lore.add("&7Keys: " + (keys > 0 ? "&e" + keys : "&c0"));
        lore.add("");
        lore.add(keys > 0 ? "&aClick to open" : "&cYou don't have a key for this case");
        final ItemStack chest = item(def.icon(), def.display(), lore);
        inv.setItem(SLOT_CHEST, keys > 0 ? glow(chest) : chest);
    }

    private void cancelReset(RouletteHolder holder) {
        if (holder.resetTask != null) {
            holder.resetTask.cancel();
            holder.resetTask = null;
        }
    }

    /**
     * Uses up one key, rolls and gives the reward right away, then runs the roulette. The roulette is only
     * for show: closing the screen early does not change what the player got.
     */
    private void begin(Player player, RouletteHolder holder) {
        final UUID uuid = player.getUniqueId();
        final CaseDefinition def = holder.def;
        if (!holder.finished || rolling.containsKey(uuid)) return;
        if (manager.getBalance(uuid, def.id()) < 1) {
            manager.send(player, "&cYou don't have a key for this case.");
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1f);
            return;
        }
        final CaseManager.RollResult result = manager.roll(def, uuid);
        if (result.item() == null) {
            manager.send(player, "&c" + result.error());
            return;
        }
        if (manager.take(uuid, def.id(), 1) < 1) return;
        if (!manager.award(uuid, result.item())) {
            manager.give(uuid, def.id(), 1);
            manager.send(player, "&cThe reward could not be given, your key was returned.");
            return;
        }

        cancelReset(holder);
        holder.reward = result.item();
        holder.offset = 0;
        holder.steps = WINNER_INDEX - 4;
        holder.strip.clear();
        final List<CaseItem> pool = manager.validItems(def);
        for (int i = 0; i < STRIP_LENGTH; i++)
            holder.strip.add(i == WINNER_INDEX ? holder.reward : manager.pick(pool));
        holder.finished = false;

        final Inventory inv = holder.inventory;
        final ItemStack background = filler(Material.GRAY_STAINED_GLASS_PANE);
        for (int i = 0; i < inv.getSize(); i++)
            inv.setItem(i, background);
        inv.setItem(SLOT_ARROW_TOP, item(Material.LIGHT_BLUE_STAINED_GLASS_PANE, "&b\u25BC"));
        inv.setItem(SLOT_ARROW_BOTTOM, item(Material.LIGHT_BLUE_STAINED_GLASS_PANE, "&b\u25B2"));
        render(holder);

        rolling.put(uuid, holder);
        schedule(player, holder);
    }

    private void render(RouletteHolder holder) {
        for (int i = 0; i < 9; i++)
            holder.inventory.setItem(STRIP_START + i, rewardStack(holder.strip.get(holder.offset + i), List.of()));
    }

    /** Fast at the start, slower and slower at the end. */
    private static int delayFor(int remaining) {
        if (remaining > 25) return 1;
        if (remaining > 15) return 2;
        if (remaining > 8) return 3;
        if (remaining > 3) return 5;
        return 8;
    }

    private void schedule(Player player, RouletteHolder holder) {
        final int delay = delayFor(holder.steps - holder.offset);
        holder.task = Bukkit.getScheduler().runTaskLater(plugin, () -> advance(player, holder), delay);
    }

    private void advance(Player player, RouletteHolder holder) {
        if (holder.finished) return;
        if (!player.isOnline()) {
            finish(null, holder, false);
            return;
        }
        holder.offset++;
        render(holder);
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1.4f);
        if (holder.offset >= holder.steps)
            finish(player, holder, true);
        else
            schedule(player, holder);
    }

    /** Ends the roulette (once) and tells the player what he got. The menu stays open; the chest comes back after a moment. */
    private void finish(Player player, RouletteHolder holder, boolean animate) {
        if (holder.finished) return;
        holder.finished = true;
        if (holder.task != null) holder.task.cancel();
        rolling.remove(holder.uuid);
        if (player == null) return;

        if (animate) {
            holder.inventory.setItem(SLOT_ARROW_TOP, item(Material.LIME_STAINED_GLASS_PANE, "&a\u25BC"));
            holder.inventory.setItem(SLOT_ARROW_BOTTOM, item(Material.LIME_STAINED_GLASS_PANE, "&a\u25B2"));
            holder.inventory.setItem(STRIP_CENTER, glow(rewardStack(holder.reward, List.of())));
            player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1f);
            holder.resetTask = Bukkit.getScheduler().runTaskLater(plugin, () -> {
                holder.resetTask = null;
                if (holder.finished && !holder.inventory.getViewers().isEmpty())
                    drawCrate(holder);
            }, REVEAL_TICKS);
        }

        final CaseManager.Shown shown = manager.describe(holder.reward);
        manager.send(player, "&fYou opened " + holder.def.display() + "&f and got &r" + shown.name()
                + " &7(" + shown.typeLabel() + ", " + CaseManager.percent(manager.chance(holder.def, holder.reward)) + ")");
        manager.send(player, "&7" + CaseManager.usageHint(holder.reward.type()));
        final int left = manager.getBalance(holder.uuid, holder.def.id());
        if (left > 0)
            manager.send(player, "&7You have &e" + left + " &7more keys for this case. Click the chest again to open another.");
    }

    private void clickCrate(Player player, RouletteHolder holder, int slot) {
        if (slot == SLOT_CHEST) begin(player, holder);
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (event.getInventory().getHolder() instanceof RouletteHolder holder) {
            cancelReset(holder);
            if (!holder.finished)
                finish(event.getPlayer() instanceof Player player ? player : null, holder, false);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        final RouletteHolder holder = rolling.get(event.getPlayer().getUniqueId());
        if (holder != null) finish(null, holder, false);
    }

    // ------------------------------------------------------------------ admin: list of all cases

    public void openAdminList(Player player) {
        if (!isAdmin(player)) return;
        final Menu menu = menu("&8Cases (admin)", 54, true);
        int slot = 0;
        for (CaseDefinition def : manager.getCases()) {
            if (slot >= 53) break;
            final List<String> lore = new ArrayList<>();
            lore.add("&7Id: &f" + def.id());
            lore.add("&7Rewards: &f" + def.items().size());
            for (String line : def.descriptionLines()) lore.add("&7" + line);
            lore.add("");
            lore.add("&aLeft-click &7to edit");
            lore.add("&eRight-click &7to give yourself 1");
            menu.inventory.setItem(slot, item(def.icon(), def.display(), lore));
            menu.actions.put(slot, (p, e) -> {
                if (e.isRightClick()) {
                    manager.give(p.getUniqueId(), def.id(), 1);
                    manager.send(p, "&aGave yourself 1x " + def.display() + "&a.");
                } else {
                    openEditor(p, def, 0);
                }
            });
            slot++;
        }
        menu.inventory.setItem(53, item(Material.EMERALD, "&aCreate a new case",
                "&7Click, then type the id in chat"));
        menu.actions.put(53, (p, e) -> manager.prompt(p,
                "Type the id of the new case (letters, numbers, _ and -, max 32).",
                message -> {
                    final String id = message.split("\\s+")[0];
                    final CaseDefinition created = CosmeticsManager.isValidId(id)
                            ? manager.createCase(id, "&6" + CosmeticsManager.prettify(id.toLowerCase()) + " Case") : null;
                    if (created == null) {
                        manager.send(p, "&cInvalid id, or a case with this id already exists.");
                        openAdminList(p);
                    } else {
                        manager.send(p, "&aCreated case &b" + created.id() + "&a. Now add rewards to it.");
                        openEditor(p, created, 0);
                    }
                },
                () -> openAdminList(p)));
        player.openInventory(menu.inventory);
    }

    // ------------------------------------------------------------------ admin: case editor

    public void openEditor(Player player, CaseDefinition def, int page) {
        if (!isAdmin(player)) return;
        final List<CaseItem> items = def.items();
        final int currentPage = clampPage(page, items.size());
        final int pageCount = pages(items.size());
        final Menu menu = menu("&8Editing: &r" + def.display(), 54, true);

        for (int i = currentPage * PER_PAGE; i < items.size() && i < (currentPage + 1) * PER_PAGE; i++) {
            final CaseItem entry = items.get(i);
            final int slot = i - currentPage * PER_PAGE;
            final List<String> extra = new ArrayList<>();
            extra.add("&7Weight: &e" + entry.weight() + " &8(" + CaseManager.percent(manager.chance(def, entry)) + ")");
            if (!manager.isValid(entry)) extra.add("&cUnavailable: it never drops");
            extra.add("");
            extra.add("&aLeft-click &7to change the weight");
            extra.add("&cShift + right-click &7to remove");
            menu.inventory.setItem(slot, rewardStack(entry, extra));
            menu.actions.put(slot, (p, e) -> {
                if (e.isRightClick() && e.isShiftClick()) {
                    def.items().remove(entry);
                    manager.saveCases();
                    openEditor(p, def, currentPage);
                } else if (e.isLeftClick()) {
                    manager.prompt(p, "Type the new weight (a whole number, 1 or more). Current: " + entry.weight(),
                            message -> {
                                try {
                                    final int weight = Integer.parseInt(message.trim());
                                    if (weight < 1 || weight > 1_000_000) throw new NumberFormatException();
                                    entry.setWeight(weight);
                                    manager.saveCases();
                                    manager.send(p, "&aWeight set to &e" + weight + "&a.");
                                } catch (NumberFormatException ex) {
                                    manager.send(p, "&cThat is not a whole number between 1 and 1000000.");
                                }
                                openEditor(p, def, currentPage);
                            },
                            () -> openEditor(p, def, currentPage));
                }
            });
        }

        // bottom row
        menu.inventory.setItem(45, item(Material.ARROW, "&eBack", "&7To the list of cases"));
        menu.actions.put(45, (p, e) -> openAdminList(p));

        menu.inventory.setItem(46, item(Material.NAME_TAG, "&bRename",
                "&7Now: &r" + def.display(), "&7Supports &c& &7colour codes and &c&#RRGGBB", "", "&aClick &7to change"));
        menu.actions.put(46, (p, e) -> manager.prompt(p, "Type the new name of the case (colour codes with &).",
                message -> {
                    def.setDisplay(message);
                    manager.saveCases();
                    manager.send(p, "&aRenamed to &r" + message + "&a.");
                    openEditor(p, def, currentPage);
                },
                () -> openEditor(p, def, currentPage)));

        menu.inventory.setItem(47, item(def.icon(), "&bIcon",
                "&7Now: &f" + def.icon().name(), "", "&aClick &7with an item in your main hand", "&7to use it as the icon"));
        menu.actions.put(47, (p, e) -> {
            final Material held = p.getInventory().getItemInMainHand().getType();
            if (held.isAir() || !held.isItem()) {
                manager.send(p, "&cHold the item you want as the icon in your main hand first.");
                return;
            }
            def.setIcon(held);
            manager.saveCases();
            openEditor(p, def, currentPage);
        });

        final List<String> descLore = new ArrayList<>();
        descLore.add(def.description().isBlank() ? "&7Now: &8(none)" : "&7Now: &f" + def.description());
        descLore.add("&7A '|' starts a new line");
        descLore.add("");
        descLore.add("&aClick &7to change");
        menu.inventory.setItem(48, item(Material.WRITABLE_BOOK, "&bDescription", descLore));
        menu.actions.put(48, (p, e) -> manager.prompt(p, "Type the new description (use | for a new line, or 'none' to clear it).",
                message -> {
                    def.setDescription(message.equalsIgnoreCase("none") ? "" : message);
                    manager.saveCases();
                    openEditor(p, def, currentPage);
                },
                () -> openEditor(p, def, currentPage)));

        menu.inventory.setItem(49, item(Material.EMERALD, "&aAdd rewards",
                "&7Trims, tags, chat colours, animations",
                "&7Trims: &f" + def.count(CaseItem.Type.TRIM) + " &7Tags: &f" + def.count(CaseItem.Type.TAG),
                "&7Colours: &f" + def.count(CaseItem.Type.CHATCOLOR) + " &7Animations: &f" + def.count(CaseItem.Type.ANIMATION),
                "", "&aClick &7to choose"));
        menu.actions.put(49, (p, e) -> openCategories(p, def));

        menu.inventory.setItem(51, item(Material.CHEST, "&bGive yourself 1",
                "&7To test the case", "", "&aClick &7to get one"));
        menu.actions.put(51, (p, e) -> {
            manager.give(p.getUniqueId(), def.id(), 1);
            manager.send(p, "&aGave yourself 1x " + def.display() + "&a. Open it with /cases.");
        });

        menu.inventory.setItem(52, item(Material.TNT, "&cDelete this case",
                "&7Also removes it from every player", "", "&cShift + right-click &7to delete"));
        menu.actions.put(52, (p, e) -> {
            if (e.isRightClick() && e.isShiftClick()) {
                manager.deleteCase(def.id());
                manager.send(p, "&cDeleted case &b" + def.id() + "&c.");
                openAdminList(p);
            }
        });

        if (pageCount > 1) {
            menu.inventory.setItem(53, item(Material.SPECTRAL_ARROW, "&ePage " + (currentPage + 1) + "/" + pageCount,
                    "&7Click for the next page"));
            menu.actions.put(53, (p, e) -> openEditor(p, def, (currentPage + 1) % pageCount));
        } else {
            menu.inventory.setItem(53, item(Material.PAPER, "&7Rewards: &f" + items.size(),
                    "&7Higher weight = drops more often"));
        }
        player.openInventory(menu.inventory);
    }

    // ------------------------------------------------------------------ admin: add rewards

    private void openCategories(Player player, CaseDefinition def) {
        if (!isAdmin(player)) return;
        final Menu menu = menu("&8Add to: &r" + def.display(), 27, true);
        final CaseItem.Type[] types = CaseItem.Type.values();
        final Material[] icons = {Material.CHAINMAIL_CHESTPLATE, Material.NAME_TAG, Material.WRITABLE_BOOK, Material.FIREWORK_ROCKET};
        final String[] names = {"&bArmor trims", "&bTags", "&bChat colours", "&bKill animations"};
        final int[] slots = {10, 12, 14, 16};
        for (int i = 0; i < types.length; i++) {
            final CaseItem.Type type = types[i];
            menu.inventory.setItem(slots[i], item(icons[i], names[i],
                    "&7In this case: &f" + def.count(type),
                    "&7Available: &f" + manager.availableValues(type).size(),
                    "", "&aClick &7to choose"));
            menu.actions.put(slots[i], (p, e) -> openPicker(p, def, type, 0));
        }
        menu.inventory.setItem(22, item(Material.ARROW, "&eBack", "&7To the case editor"));
        menu.actions.put(22, (p, e) -> openEditor(p, def, 0));
        player.openInventory(menu.inventory);
    }

    private ItemStack pickerStack(CaseDefinition def, CaseItem.Type type, String value) {
        final CaseItem present = def.find(type, value);
        final CaseItem probe = present != null ? present : new CaseItem(type, value, manager.defaultWeight());
        final List<String> extra = new ArrayList<>();
        extra.add("");
        if (present != null) {
            extra.add("&aIn this case &7(weight " + present.weight() + ")");
            extra.add("&eClick &7to remove it");
        } else {
            extra.add("&eClick &7to add it (weight " + probe.weight() + ")");
        }
        final ItemStack stack = rewardStack(probe, extra);
        return present != null ? glow(stack) : stack;
    }

    private void openPicker(Player player, CaseDefinition def, CaseItem.Type type, int page) {
        if (!isAdmin(player)) return;
        final List<String> values = manager.availableValues(type);
        final int currentPage = clampPage(page, values.size());
        final int pageCount = pages(values.size());
        final Menu menu = menu("&8Pick: &r" + type.label() + "s", 54, true);

        for (int i = currentPage * PER_PAGE; i < values.size() && i < (currentPage + 1) * PER_PAGE; i++) {
            final String value = values.get(i);
            final int slot = i - currentPage * PER_PAGE;
            menu.inventory.setItem(slot, pickerStack(def, type, value));
            menu.actions.put(slot, (p, e) -> {
                if (def.find(type, value) != null)
                    def.removeItem(type, value);
                else
                    def.items().add(new CaseItem(type, value, manager.defaultWeight()));
                manager.saveCases();
                menu.inventory.setItem(slot, pickerStack(def, type, value)); // update in place, no reopening
            });
        }

        menu.inventory.setItem(45, item(Material.ARROW, "&eBack", "&7To the categories"));
        menu.actions.put(45, (p, e) -> openCategories(p, def));

        menu.inventory.setItem(46, item(Material.BARRIER, "&cRemove all of this type",
                "&7Takes every " + type.label().toLowerCase() + " out of the case", "", "&cShift-click &7to confirm"));
        menu.actions.put(46, (p, e) -> {
            if (!e.isShiftClick()) return;
            def.items().removeIf(item -> item.type() == type);
            manager.saveCases();
            openPicker(p, def, type, currentPage);
        });

        if (pageCount > 1) {
            menu.inventory.setItem(48, item(Material.ARROW, "&ePrevious page"));
            menu.actions.put(48, (p, e) -> openPicker(p, def, type, (currentPage + pageCount - 1) % pageCount));
            menu.inventory.setItem(50, item(Material.ARROW, "&eNext page"));
            menu.actions.put(50, (p, e) -> openPicker(p, def, type, (currentPage + 1) % pageCount));
        }
        menu.inventory.setItem(49, item(Material.PAPER, "&7Page " + (currentPage + 1) + "/" + pageCount,
                "&7In this case: &f" + def.count(type) + "&7 / " + values.size(),
                "&7Glowing = already added", "&7Click an entry to add / remove it",
                "&7Edit weights in the case editor"));

        menu.inventory.setItem(52, item(Material.EMERALD, "&aAdd all",
                "&7Adds every " + type.label().toLowerCase() + " that is not in the case yet", "", "&aClick &7to add"));
        menu.actions.put(52, (p, e) -> {
            for (String value : values)
                if (def.find(type, value) == null)
                    def.items().add(new CaseItem(type, value, manager.defaultWeight()));
            manager.saveCases();
            openPicker(p, def, type, currentPage);
        });

        if (values.isEmpty())
            menu.inventory.setItem(22, item(Material.BARRIER, "&cNothing available",
                    "&7Create tags with /tags create, for example"));
        player.openInventory(menu.inventory);
    }

    // ------------------------------------------------------------------ clicks

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        final InventoryHolder holder = event.getInventory().getHolder();
        if (holder instanceof RouletteHolder crate) {
            event.setCancelled(true);
            if (!(event.getWhoClicked() instanceof Player clicker)) return;
            if (event.getClickedInventory() == null || event.getClickedInventory() != event.getInventory()) return;
            clickCrate(clicker, crate, event.getSlot());
            return;
        }
        if (!(holder instanceof Menu menu)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (event.getClickedInventory() == null || event.getClickedInventory() != event.getInventory()) return;
        final Action action = menu.actions.get(event.getSlot());
        if (action == null) return;
        if (menu.admin && !isAdmin(player)) {
            player.closeInventory();
            return;
        }
        action.run(player, event);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        final InventoryHolder holder = event.getInventory().getHolder();
        if (holder instanceof Menu || holder instanceof RouletteHolder)
            event.setCancelled(true);
    }

}
