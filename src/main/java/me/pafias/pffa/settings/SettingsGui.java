package me.pafias.pffa.settings;

import io.papermc.paper.event.player.AsyncChatEvent;
import me.pafias.pffa.pFFA;
import me.pafias.putils.CC;
import me.pafias.putils.Tasks;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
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

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * All the menus of the settings system:
 * <ul>
 *   <li>the player menu (27 slots, opened with the book / /settings)</li>
 *   <li>the admin menus (/settingsadmin): list, setting editor, options editor, book editor</li>
 * </ul>
 */
public class SettingsGui implements Listener {

    public static final String ADMIN_PERMISSION = "ffa.settings.admin";

    public enum Kind {PLAYER, ADMIN, EDIT, OPTIONS, BOOK, HOTBAR, COSMETIC}

    public static final class Holder implements InventoryHolder {
        final Kind kind;
        final String settingId;
        Inventory inventory;
        /** ADMIN menu: slot -> setting id */
        final List<String> ids = new ArrayList<>();
        /** HOTBAR panel: true = the admin edits the defaults, false = a player edits his own layout */
        boolean admin;
        /** HOTBAR panel: the item that is picked up right now */
        HotbarItem selected;

        Holder(Kind kind, String settingId) {
            this.kind = kind;
            this.settingId = settingId;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private record Prompt(Consumer<String> handler, Runnable back) {
    }

    private final pFFA plugin;
    private final SettingsManager manager;
    private final Map<UUID, Prompt> prompts = new ConcurrentHashMap<>();

    public SettingsGui(pFFA plugin, SettingsManager manager) {
        this.plugin = plugin;
        this.manager = manager;
    }

    // ------------------------------------------------------------------ helpers

    private static ItemStack item(Material material, String name, String... lore) {
        final ItemStack item = new ItemStack(material);
        final ItemMeta meta = item.getItemMeta();
        meta.displayName(CC.a(name));
        final List<Component> lines = new ArrayList<>();
        for (final String line : lore) lines.add(CC.a(line));
        meta.lore(lines);
        meta.addItemFlags(ItemFlag.values());
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack filler() {
        return item(SettingsManager.material(manager.getFillerMaterial(), Material.WHITE_STAINED_GLASS_PANE), " ");
    }

    private static String onOff(boolean value) {
        return value ? "&aEnabled" : "&cDisabled";
    }

    private void click(Player player) {
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.2f);
    }

    private static boolean isAdmin(Player player) {
        return player.hasPermission(ADMIN_PERMISSION);
    }

    /** Applies and saves a change made by an admin, then redraws every open settings menu. */
    private void commit() {
        manager.save();
        manager.refreshAll();
    }

    private Material handMaterial(Player player) {
        final Material m = player.getInventory().getItemInMainHand().getType();
        if (m == Material.AIR || !m.isItem()) {
            player.sendMessage(CC.t("&cHold an item in your main hand first."));
            return null;
        }
        return m;
    }

    // ------------------------------------------------------------------ chat prompts

    private void prompt(Player player, String question, Consumer<String> handler, Runnable back) {
        player.closeInventory();
        prompts.put(player.getUniqueId(), new Prompt(handler, back));
        player.sendMessage(CC.t("&e" + question));
        player.sendMessage(CC.t("&7Type it in chat (color codes with &f&&7 allowed), or type &ccancel&7 to abort."));
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncChatEvent event) {
        final Prompt prompt = prompts.remove(event.getPlayer().getUniqueId());
        if (prompt == null) return;
        event.setCancelled(true);
        final String text = PlainTextComponentSerializer.plainText().serialize(event.message()).trim();
        final Player player = event.getPlayer();
        Tasks.runSync(() -> {
            if (!isAdmin(player)) return;
            if (text.equalsIgnoreCase("cancel")) {
                player.sendMessage(CC.t("&7Cancelled."));
            } else {
                prompt.handler().accept(text);
            }
            prompt.back().run();
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        prompts.remove(event.getPlayer().getUniqueId());
    }

    // ------------------------------------------------------------------ player menu

    public void openPlayerMenu(Player player) {
        final Holder holder = new Holder(Kind.PLAYER, null);
        holder.inventory = Bukkit.createInventory(holder, SettingsManager.MENU_SIZE, CC.a(manager.getMenuTitle()));
        fill(holder, player);
        player.openInventory(holder.inventory);
    }

    private void fillPlayer(Holder holder, Player player) {
        final Inventory inv = holder.inventory;
        inv.clear();
        final ItemStack filler = filler();
        for (int i = 0; i < inv.getSize(); i++) inv.setItem(i, filler);
        for (final SettingDef def : manager.getDefs()) {
            if (!def.isEnabled()) continue;
            if (def.getSlot() < 1 || def.getSlot() > SettingsManager.MENU_SIZE) continue;
            final boolean locked = def.hasPermission() && !player.hasPermission(def.getPermission());
            inv.setItem(def.getSlot() - 1, manager.buildItem(def, manager.getValue(player, def), locked));
        }
    }

    private void clickPlayer(Player player, Holder holder, int slot, ClickType click) {
        final SettingDef def = manager.bySlot(slot + 1);
        if (def == null || !def.isEnabled()) return;
        if (def.hasPermission() && !player.hasPermission(def.getPermission())) {
            player.sendMessage(CC.t("&cYou do not have permission to change this setting."));
            return;
        }
        if (!click.isLeftClick() && !click.isRightClick()) return;
        manager.cycle(player, def, click.isRightClick() ? -1 : 1);
        click(player);
        holder.inventory.setItem(slot, manager.buildItem(def, manager.getValue(player, def), false));
    }

    // ------------------------------------------------------------------ admin: list

    public void openAdminMenu(Player player) {
        final Holder holder = new Holder(Kind.ADMIN, null);
        holder.inventory = Bukkit.createInventory(holder, 54, CC.a("&8Settings admin"));
        fill(holder, player);
        player.openInventory(holder.inventory);
    }

    private void fillAdmin(Holder holder) {
        final Inventory inv = holder.inventory;
        inv.clear();
        holder.ids.clear();
        int i = 0;
        for (final SettingDef def : manager.getDefs()) {
            if (i >= 45) break;
            final String perm = def.hasPermission() ? def.getPermission() : "none";
            inv.setItem(i, item(SettingsManager.material(def.getMaterial(), Material.PAPER), def.getName(),
                    "&7ID: &f" + def.getId(),
                    "&7Type: &f" + def.getType(),
                    "&7Menu slot: &f" + def.getSlot(),
                    "&7Status: " + onOff(def.isEnabled()),
                    "&7Options: &f" + def.getOptions().size(),
                    "&7Permission: &f" + perm,
                    "",
                    "&eClick to edit"));
            holder.ids.add(def.getId());
            i++;
        }
        final ItemStack glass = item(Material.BLACK_STAINED_GLASS_PANE, " ");
        for (int s = 45; s < 54; s++) inv.setItem(s, glass);
        inv.setItem(45, item(Material.ENCHANTED_BOOK, "&dSettings book",
                "&7Status: " + onOff(manager.isBookEnabled()),
                "&7Hotbar slot: &f" + manager.getBookSlot(),
                "", "&eClick to edit"));
        inv.setItem(46, item(Material.ITEM_FRAME, "&aHotbar defaults",
                "&7Default slots of the settings book,", "&7battle pass totem and feather.", "", "&eClick to edit"));
        inv.setItem(47, item(Material.ENDER_EYE, "&bPreview player menu", "&7Open the menu like a player sees it"));
        inv.setItem(49, item(Material.EMERALD, "&aAdd new setting",
                "&7Creates a custom setting (stored per player,",
                "&7usable with the &f%ffa_setting_<id>% &7placeholder",
                "&7and option commands).", "", "&eClick to create"));
        inv.setItem(51, item(Material.CLOCK, "&6Reload settings.yml", "&7Re-read the file from disk"));
        inv.setItem(53, item(Material.BARRIER, "&cClose"));
    }

    private void clickAdmin(Player player, Holder holder, int slot, ClickType click) {
        if (slot >= 0 && slot < holder.ids.size()) {
            final SettingDef def = manager.getDef(holder.ids.get(slot));
            if (def != null) openEdit(player, def);
            return;
        }
        switch (slot) {
            case 45 -> openBook(player);
            case 46 -> openHotbar(player, true);
            case 47 -> openPlayerMenu(player);
            case 49 -> createSetting(player);
            case 51 -> {
                manager.load();
                manager.refreshAll();
                player.sendMessage(CC.t("&aReloaded settings.yml."));
                openAdminMenu(player);
            }
            case 53 -> player.closeInventory();
            default -> {
            }
        }
    }

    private void createSetting(Player player) {
        if (manager.firstFreeSlot() == -1) {
            player.sendMessage(CC.t("&cThe settings menu is full (27 slots). Delete or move a setting first."));
            return;
        }
        final Material hand = player.getInventory().getItemInMainHand().getType();
        prompt(player, "Name (id) of the new setting? Letters, numbers and _ only, e.g. 'fastmode'.", text -> {
            final String id = text.toLowerCase(java.util.Locale.ROOT);
            if (!id.matches("[a-z0-9_]{1,24}")) {
                player.sendMessage(CC.t("&cInvalid id. Use a-z, 0-9 and _ (max 24 characters)."));
                return;
            }
            if (manager.getDef(id) != null) {
                player.sendMessage(CC.t("&cA setting with that id already exists."));
                return;
            }
            final int slot = manager.firstFreeSlot();
            if (slot == -1) {
                player.sendMessage(CC.t("&cThe settings menu is full."));
                return;
            }
            final SettingDef def = new SettingDef(id, SettingType.CUSTOM, "&f" + id);
            def.setSlot(slot);
            def.setMaterial(hand != Material.AIR && hand.isItem() ? hand.name() : "PAPER");
            def.getLore().add("&7Custom setting.");
            for (final SettingOption o : SettingType.CUSTOM.defaultOptions()) def.getOptions().add(o.copy());
            def.setDefaultOption(SettingType.CUSTOM.defaultOptionId());
            manager.addDef(def);
            commit();
            player.sendMessage(CC.t("&aCreated setting &f" + id + "&a in slot " + slot + "."));
        }, () -> openAdminMenu(player));
    }

    // ------------------------------------------------------------------ admin: setting editor

    public void openEdit(Player player, SettingDef def) {
        final Holder holder = new Holder(Kind.EDIT, def.getId());
        holder.inventory = Bukkit.createInventory(holder, 27, CC.a("&8Edit: " + def.getId()));
        fill(holder, player);
        player.openInventory(holder.inventory);
    }

    private void fillEdit(Holder holder) {
        final Inventory inv = holder.inventory;
        inv.clear();
        final SettingDef def = manager.getDef(holder.settingId);
        if (def == null) return;
        final ItemStack glass = item(Material.GRAY_STAINED_GLASS_PANE, " ");
        for (int i = 0; i < inv.getSize(); i++) inv.setItem(i, glass);
        inv.setItem(4, manager.buildItem(def, def.getDefaultOption(), false));
        inv.setItem(10, item(def.isEnabled() ? Material.LIME_DYE : Material.GRAY_DYE, "&eStatus: " + onOff(def.isEnabled()),
                "&7Disabled settings are hidden from the menu", "&7and do nothing.", "", "&eClick to toggle"));
        inv.setItem(11, item(SettingsManager.material(def.getMaterial(), Material.PAPER), "&eIcon: &f" + def.getMaterial(),
                "&7Hold an item in your main hand", "&7and click to use it as the icon."));
        inv.setItem(12, item(Material.NAME_TAG, "&eName", "&7Current: &r" + def.getName(), "", "&eClick to rename"));
        inv.setItem(13, item(Material.COMPARATOR, "&eMenu slot: &f" + def.getSlot(),
                "&7Slots 1-27 (1 = top left, 27 = bottom right).", "&7A setting in the target slot swaps places.",
                "", "&eLeft click: &7+1", "&eRight click: &7-1", "&eShift click: &7+/-9 (one row)"));
        final List<String> loreLines = new ArrayList<>();
        loreLines.add("&7Description lines:");
        if (def.getLore().isEmpty()) loreLines.add("&8(none)");
        for (final String line : def.getLore()) loreLines.add("&8- &r" + line);
        loreLines.add("");
        loreLines.add("&eLeft click: &7add a line");
        loreLines.add("&eRight click: &7remove last line");
        inv.setItem(14, item(Material.WRITABLE_BOOK, "&eDescription", loreLines.toArray(new String[0])));
        inv.setItem(15, item(Material.CHEST, "&eOptions &7(" + def.getOptions().size() + ")",
                "&7Names, icons, default and commands", "&7of the choices.", "", "&eClick to edit"));
        inv.setItem(16, item(Material.TRIPWIRE_HOOK, "&ePermission: &f" + (def.hasPermission() ? def.getPermission() : "none"),
                "&7Permission needed to change this setting.", "", "&eClick to change", "&eRight click: &7remove"));
        if (def.getType().isBuiltIn())
            inv.setItem(22, item(Material.BARRIER, "&7Built-in setting (" + def.getType() + ")", "&7It can be disabled, not deleted."));
        else
            inv.setItem(22, item(Material.TNT, "&cDelete setting", "&7Players' saved choices are ignored.", "", "&eShift + click to delete"));
        inv.setItem(18, item(Material.ARROW, "&7Back"));
    }

    private void clickEdit(Player player, Holder holder, int slot, ClickType click) {
        final SettingDef def = manager.getDef(holder.settingId);
        if (def == null) {
            openAdminMenu(player);
            return;
        }
        final Runnable back = () -> {
            if (manager.getDef(def.getId()) != null) openEdit(player, def);
            else openAdminMenu(player);
        };
        switch (slot) {
            case 18 -> openAdminMenu(player);
            case 10 -> {
                def.setEnabled(!def.isEnabled());
                commit();
            }
            case 11 -> {
                final Material m = handMaterial(player);
                if (m != null) {
                    def.setMaterial(m.name());
                    commit();
                }
            }
            case 12 -> prompt(player, "New name for '" + def.getId() + "'?", text -> {
                def.setName(text);
                commit();
            }, back);
            case 13 -> {
                final int step = click.isShiftClick() ? 9 : 1;
                final int dir = click.isRightClick() ? -1 : 1;
                int target = def.getSlot() + dir * step;
                final int max = SettingsManager.MENU_SIZE;
                target = ((target - 1) % max + max) % max + 1;
                manager.moveSlot(def, target);
                commit();
            }
            case 14 -> {
                if (click.isRightClick()) {
                    if (!def.getLore().isEmpty()) def.getLore().remove(def.getLore().size() - 1);
                    commit();
                } else {
                    prompt(player, "Description line to add?", text -> {
                        def.getLore().add(text);
                        commit();
                    }, back);
                }
            }
            case 15 -> openOptions(player, def);
            case 16 -> {
                if (click.isRightClick()) {
                    def.setPermission("");
                    commit();
                } else {
                    prompt(player, "Permission needed to change this setting?", text -> {
                        def.setPermission(text.equalsIgnoreCase("none") ? "" : text);
                        commit();
                    }, back);
                }
            }
            case 22 -> {
                if (!def.getType().isBuiltIn() && click.isShiftClick()) {
                    manager.removeDef(def);
                    commit();
                    player.sendMessage(CC.t("&cDeleted setting &f" + def.getId() + "&c."));
                    openAdminMenu(player);
                }
            }
            default -> {
            }
        }
    }

    // ------------------------------------------------------------------ admin: options editor

    public void openOptions(Player player, SettingDef def) {
        final Holder holder = new Holder(Kind.OPTIONS, def.getId());
        holder.inventory = Bukkit.createInventory(holder, 36, CC.a("&8Options: " + def.getId()));
        fill(holder, player);
        player.openInventory(holder.inventory);
    }

    private void fillOptions(Holder holder) {
        final Inventory inv = holder.inventory;
        inv.clear();
        final SettingDef def = manager.getDef(holder.settingId);
        if (def == null) return;
        int i = 0;
        for (final SettingOption o : def.getOptions()) {
            if (i >= 27) break;
            final String mat = o.getMaterial().isEmpty() ? def.getMaterial() : o.getMaterial();
            final List<String> lore = new ArrayList<>();
            lore.add("&7ID: &f" + o.getId() + (o.getId().equalsIgnoreCase(def.getDefaultOption()) ? " &a(default)" : ""));
            lore.add("&7Icon: &f" + (o.getMaterial().isEmpty() ? "setting icon" : o.getMaterial()));
            if (o.getCommands().isEmpty()) {
                lore.add("&7Commands: &8none");
            } else {
                lore.add("&7Commands (console, {player}):");
                for (final String c : o.getCommands()) lore.add("&8- &f" + c);
            }
            lore.add("");
            lore.add("&eLeft click: &7rename");
            lore.add("&eShift + left: &7make default");
            lore.add("&eShift + right: &7icon = item in hand");
            lore.add("&eMiddle click: &7add command");
            lore.add("&e" + "Q (drop): &7clear commands");
            if (!def.getType().isBuiltIn()) lore.add("&eRight click: &7remove option");
            inv.setItem(i, item(SettingsManager.material(mat, Material.PAPER), o.getDisplay(), lore.toArray(new String[0])));
            i++;
        }
        final ItemStack glass = item(Material.BLACK_STAINED_GLASS_PANE, " ");
        for (int s = 27; s < 36; s++) inv.setItem(s, glass);
        inv.setItem(27, item(Material.ARROW, "&7Back"));
        if (!def.getType().isBuiltIn())
            inv.setItem(31, item(Material.EMERALD, "&aAdd option", "&eClick to add"));
    }

    private void clickOptions(Player player, Holder holder, int slot, ClickType click) {
        final SettingDef def = manager.getDef(holder.settingId);
        if (def == null) {
            openAdminMenu(player);
            return;
        }
        final Runnable back = () -> openOptions(player, def);
        if (slot == 27) {
            openEdit(player, def);
            return;
        }
        if (slot == 31 && !def.getType().isBuiltIn()) {
            prompt(player, "ID of the new option? (a-z, 0-9, _)", text -> {
                final String id = text.toLowerCase(java.util.Locale.ROOT);
                if (!id.matches("[a-z0-9_]{1,24}") || def.getOption(id) != null) {
                    player.sendMessage(CC.t("&cInvalid or duplicate option id."));
                    return;
                }
                if (def.getOptions().size() >= 27) {
                    player.sendMessage(CC.t("&cToo many options."));
                    return;
                }
                def.getOptions().add(new SettingOption(id, "&f" + id, ""));
                commit();
            }, back);
            return;
        }
        if (slot < 0 || slot >= def.getOptions().size()) return;
        final SettingOption option = def.getOptions().get(slot);
        if (click == ClickType.DROP || click == ClickType.CONTROL_DROP) {
            option.getCommands().clear();
            commit();
        } else if (click == ClickType.MIDDLE) {
            prompt(player, "Console command to run when '" + option.getId() + "' is picked? (no leading /, {player} = player name)", text -> {
                option.getCommands().add(text.startsWith("/") ? text.substring(1) : text);
                commit();
            }, back);
        } else if (click == ClickType.SHIFT_LEFT) {
            def.setDefaultOption(option.getId());
            commit();
        } else if (click == ClickType.SHIFT_RIGHT) {
            final Material m = handMaterial(player);
            if (m != null) {
                option.setMaterial(m.name());
                commit();
            }
        } else if (click == ClickType.LEFT) {
            prompt(player, "New display name for option '" + option.getId() + "'?", text -> {
                option.setDisplay(text);
                commit();
            }, back);
        } else if (click == ClickType.RIGHT && !def.getType().isBuiltIn()) {
            if (def.getOptions().size() <= 2) {
                player.sendMessage(CC.t("&cA setting needs at least 2 options."));
                return;
            }
            def.getOptions().remove(option);
            commit();
        }
    }

    // ------------------------------------------------------------------ admin: book editor

    public void openBook(Player player) {
        final Holder holder = new Holder(Kind.BOOK, null);
        holder.inventory = Bukkit.createInventory(holder, 27, CC.a("&8Settings book"));
        fill(holder, player);
        player.openInventory(holder.inventory);
    }

    private void fillBook(Holder holder) {
        final Inventory inv = holder.inventory;
        inv.clear();
        final ItemStack glass = item(Material.GRAY_STAINED_GLASS_PANE, " ");
        for (int i = 0; i < inv.getSize(); i++) inv.setItem(i, glass);
        inv.setItem(4, manager.createBook());
        inv.setItem(10, item(manager.isBookEnabled() ? Material.LIME_DYE : Material.GRAY_DYE,
                "&eStatus: " + onOff(manager.isBookEnabled()), "&7Disabled = nobody gets the book.", "", "&eClick to toggle"));
        inv.setItem(11, item(SettingsManager.material(manager.getBookMaterial(), Material.ENCHANTED_BOOK),
                "&eIcon: &f" + manager.getBookMaterial(), "&7Hold an item and click to use it."));
        inv.setItem(12, item(Material.NAME_TAG, "&eName", "&7Current: &r" + manager.getBookName(), "", "&eClick to rename"));
        inv.setItem(13, item(Material.COMPARATOR, "&eHotbar slot: &f" + manager.getBookSlot(),
                "&7Slots 1-9 (9 = far right).", "", "&eLeft click: &7+1", "&eRight click: &7-1"));
        inv.setItem(14, item(Material.CHEST, "&eGive me the book", "&7Puts the current book in your hotbar slot."));
        inv.setItem(18, item(Material.ARROW, "&7Back"));
    }

    private void clickBook(Player player, Holder holder, int slot, ClickType click) {
        final Runnable back = () -> openBook(player);
        switch (slot) {
            case 18 -> openAdminMenu(player);
            case 10 -> {
                manager.setBookEnabled(!manager.isBookEnabled());
                commit();
            }
            case 11 -> {
                final Material m = handMaterial(player);
                if (m != null) {
                    manager.setBookMaterial(m.name());
                    commit();
                }
            }
            case 12 -> prompt(player, "New name of the settings book?", text -> {
                manager.setBookName(text);
                commit();
            }, back);
            case 13 -> {
                final int next = manager.getBookSlot() + (click.isRightClick() ? -1 : 1);
                manager.setBookSlot(((next - 1) % 9 + 9) % 9 + 1);
                commit();
            }
            case 14 -> {
                manager.giveBook(player);
                player.sendMessage(CC.t("&aGave you the settings book."));
            }
            default -> {
            }
        }
    }

    // ------------------------------------------------------------------ cosmetics menu (the compass)

    private record Cosmetic(int slot, String command, String permission, String material, String name, String description) {
    }

    // Same layout as the /settings menu: middle row, 2nd / 4th / 6th / 8th slot (inventory indexes 10, 12, 14, 16)
    private static final List<Cosmetic> COSMETICS = List.of(
            new Cosmetic(10, "trims", "ffa.trims", "COAST_ARMOR_TRIM_SMITHING_TEMPLATE", "&a&lArmor trims", "Put a trim on your armor."),
            new Cosmetic(12, "tags", "ffa.tags", "NAME_TAG", "&e&lTags", "Choose the tag next to your name."),
            new Cosmetic(14, "animations", "ffa.animations", "FIREWORK_ROCKET", "&d&lKill animations", "Choose your kill animation."),
            new Cosmetic(16, "chatcolor", "ffa.chatcolor", "PAINTING", "&6&lChat color", "Choose the colour of your chat messages."),
            new Cosmetic(22, "killsounds", "ffa.killsounds", "NOTE_BLOCK", "&b&lKill sounds", "Choose the sound you hear on a kill."));

    public void openCosmeticMenu(Player player) {
        final Holder holder = new Holder(Kind.COSMETIC, null);
        holder.inventory = Bukkit.createInventory(holder, 27, CC.a("&8Cosmetics"));
        fill(holder, player);
        player.openInventory(holder.inventory);
    }

    private void fillCosmetic(Holder holder, Player player) {
        final Inventory inv = holder.inventory;
        inv.clear();
        final ItemStack filler = filler();
        for (int i = 0; i < inv.getSize(); i++) inv.setItem(i, filler);
        for (final Cosmetic c : COSMETICS) {
            final boolean allowed = player.hasPermission(c.permission());
            inv.setItem(c.slot(), item(SettingsManager.material(c.material(), Material.PAPER), c.name(),
                    "&7" + c.description(), "",
                    allowed ? "&eClick to open" : "&cYou do not have access to this"));
        }
    }

    private void clickCosmetic(Player player, int slot) {
        for (final Cosmetic c : COSMETICS) {
            if (c.slot() != slot) continue;
            if (!player.hasPermission(c.permission())) {
                player.sendMessage(CC.t("&cYou do not have permission to use this."));
                return;
            }
            click(player);
            player.closeInventory();
            Tasks.runSync(() -> player.performCommand(c.command()));
            return;
        }
    }

    // ------------------------------------------------------------------ hotbar panel

    private static final int[] PALETTE_SLOTS = {0, 2, 4, 6, 8};
    private static final int HOTBAR_ROW = 9; // inventory index of hotbar slot 1 is HOTBAR_ROW

    public void openHotbar(Player player, boolean admin) {
        if (!isAdmin(player)) return; // the hotbar layout is for admins only
        final Holder holder = new Holder(Kind.HOTBAR, null);
        holder.admin = true;
        holder.inventory = Bukkit.createInventory(holder, 27, CC.a("&8Hotbar defaults"));
        fill(holder, player);
        player.openInventory(holder.inventory);
    }

    private int hotbarSlot(Holder holder, Player player, HotbarItem item) {
        return holder.admin ? manager.getDefaultHotbarSlot(item) : manager.getHotbarSlot(player, item);
    }

    private void setHotbarSlot(Holder holder, Player player, HotbarItem item, int slot) {
        if (holder.admin) {
            manager.setDefaultHotbarSlot(item, slot);
        } else {
            manager.setHotbarSlot(player, item, slot);
        }
    }

    private HotbarItem itemAt(Holder holder, Player player, int slot) {
        for (final HotbarItem item : HotbarItem.values())
            if (hotbarSlot(holder, player, item) == slot) return item;
        return null;
    }

    private ItemStack hotbarIcon(Holder holder, Player player, HotbarItem item, boolean palette) {
        final int slot = hotbarSlot(holder, player, item);
        final List<String> lore = new ArrayList<>();
        lore.add(slot >= 1 ? "&7Hotbar slot: &f" + slot : "&7Hotbar slot: &cHidden");
        lore.add("");
        if (palette) {
            lore.add("&eClick: &7pick up, then click a hotbar slot");
            if (item.isHideable() || holder.admin)
                lore.add("&eShift + click: &7hide / show");
        } else {
            lore.add("&eClick: &7pick up to move it");
        }
        final ItemStack icon = item(item.getIcon(), item.getTitle(), lore.toArray(new String[0]));
        if (holder.selected == item) {
            final ItemMeta meta = icon.getItemMeta();
            meta.setEnchantmentGlintOverride(true);
            meta.displayName(CC.a("&a\u25B6 " + item.getTitle()));
            icon.setItemMeta(meta);
        }
        return icon;
    }

    private void fillHotbar(Holder holder, Player player) {
        final Inventory inv = holder.inventory;
        inv.clear();
        final ItemStack glass = item(Material.GRAY_STAINED_GLASS_PANE, " ");
        for (int i = 0; i < inv.getSize(); i++) inv.setItem(i, glass);
        final HotbarItem[] items = HotbarItem.values();
        for (int i = 0; i < items.length; i++)
            inv.setItem(PALETTE_SLOTS[i], hotbarIcon(holder, player, items[i], true));
        for (int n = 1; n <= 9; n++) {
            final HotbarItem at = itemAt(holder, player, n);
            if (at != null)
                inv.setItem(HOTBAR_ROW + n - 1, hotbarIcon(holder, player, at, false));
            else
                inv.setItem(HOTBAR_ROW + n - 1, item(Material.LIGHT_GRAY_STAINED_GLASS_PANE, "&7Hotbar slot " + n,
                        "&8Empty", holder.selected != null ? "&eClick to put the item here" : ""));
        }
        inv.setItem(18, item(Material.ARROW, "&7Back"));
        inv.setItem(22, item(Material.BARRIER, "&cReset",
                holder.admin ? "&7Back to the built-in defaults" : "&7Back to the server defaults"));
        inv.setItem(26, item(Material.PAPER, "&7How it works",
                "&7Pick up an item above and click", "&7the hotbar slot (bottom row of the", "&7hotbar preview) where it should be."));
    }

    private void clickHotbar(Player player, Holder holder, int slot, ClickType click) {
        if (slot == 18) {
            if (holder.admin) openAdminMenu(player);
            else openPlayerMenu(player);
            return;
        }
        if (slot == 22) {
            if (holder.admin) {
                manager.resetDefaultHotbar();
                commit();
            } else {
                manager.resetHotbar(player);
                manager.commitHotbar(player);
            }
            holder.selected = null;
            fill(holder, player);
            return;
        }
        final HotbarItem[] items = HotbarItem.values();
        for (int i = 0; i < items.length; i++) {
            if (slot != PALETTE_SLOTS[i]) continue;
            final HotbarItem item = items[i];
            if (click.isShiftClick()) {
                if (!item.isHideable() && !holder.admin) {
                    player.sendMessage(CC.t("&cYou can't hide the settings book."));
                    return;
                }
                final int current = hotbarSlot(holder, player, item);
                if (current >= 1) {
                    setHotbarSlot(holder, player, item, 0);
                } else {
                    int free = 0;
                    for (int n = 1; n <= 9 && free == 0; n++)
                        if (itemAt(holder, player, n) == null) free = n;
                    if (free == 0) {
                        player.sendMessage(CC.t("&cNo free hotbar slot."));
                        return;
                    }
                    setHotbarSlot(holder, player, item, free);
                }
                holder.selected = null;
                saveHotbar(holder, player);
            } else {
                holder.selected = holder.selected == item ? null : item;
            }
            fill(holder, player);
            return;
        }
        if (slot >= HOTBAR_ROW && slot < HOTBAR_ROW + 9) {
            final int n = slot - HOTBAR_ROW + 1;
            final HotbarItem occupant = itemAt(holder, player, n);
            if (holder.selected == null) {
                if (occupant != null) holder.selected = occupant;
            } else {
                final HotbarItem moving = holder.selected;
                if (occupant != null && occupant != moving) {
                    final int old = hotbarSlot(holder, player, moving);
                    if (old >= 1) {
                        setHotbarSlot(holder, player, occupant, old); // swap places
                    } else if (occupant.isHideable() || holder.admin) {
                        setHotbarSlot(holder, player, occupant, 0); // the hidden item takes the slot, the other is hidden
                    } else {
                        player.sendMessage(CC.t("&cThat slot is taken by the settings book."));
                        return;
                    }
                }
                setHotbarSlot(holder, player, moving, n);
                holder.selected = null;
                saveHotbar(holder, player);
            }
            fill(holder, player);
        }
    }

    private void saveHotbar(Holder holder, Player player) {
        if (holder.admin) commit();
        else manager.commitHotbar(player);
    }

    // ------------------------------------------------------------------ dispatching

    private void fill(Holder holder, Player player) {
        switch (holder.kind) {
            case PLAYER -> fillPlayer(holder, player);
            case ADMIN -> fillAdmin(holder);
            case EDIT -> fillEdit(holder);
            case OPTIONS -> fillOptions(holder);
            case BOOK -> fillBook(holder);
            case HOTBAR -> fillHotbar(holder, player);
            case COSMETIC -> fillCosmetic(holder, player);
        }
    }

    /** Redraws the settings menus that are open right now (after a setting changed). */
    public void refreshOpenMenus() {
        for (final Player p : Bukkit.getOnlinePlayers()) {
            final InventoryHolder h = p.getOpenInventory().getTopInventory().getHolder();
            if (!(h instanceof Holder holder) || holder.inventory == null) continue;
            if (holder.kind != Kind.PLAYER && holder.settingId != null && manager.getDef(holder.settingId) == null) {
                openAdminMenu(p);
                continue;
            }
            fill(holder, p);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onClick(InventoryClickEvent event) {
        final InventoryHolder top = event.getView().getTopInventory().getHolder();
        if (!(top instanceof Holder holder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (event.getClickedInventory() == null || event.getClickedInventory() != event.getView().getTopInventory()) return;
        final int slot = event.getSlot();
        final ClickType click = event.getClick();
        final boolean playerPanel = holder.kind == Kind.PLAYER || holder.kind == Kind.COSMETIC;
        if (!playerPanel) {
            if (!isAdmin(player)) {
                player.closeInventory();
                return;
            }
            click(player);
        }
        switch (holder.kind) {
            case PLAYER -> clickPlayer(player, holder, slot, click);
            case ADMIN -> clickAdmin(player, holder, slot, click);
            case EDIT -> clickEdit(player, holder, slot, click);
            case OPTIONS -> clickOptions(player, holder, slot, click);
            case BOOK -> clickBook(player, holder, slot, click);
            case HOTBAR -> clickHotbar(player, holder, slot, click);
            case COSMETIC -> clickCosmetic(player, slot);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof Holder)
            event.setCancelled(true);
    }
}
