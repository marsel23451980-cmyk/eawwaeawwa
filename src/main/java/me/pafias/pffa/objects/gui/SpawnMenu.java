package me.pafias.pffa.objects.gui;

import lombok.Getter;
import lombok.Setter;
import me.pafias.pffa.events.FFAPlayerSpawnedEvent;
import me.pafias.pffa.events.FFAPlayerSpawnEvent;
import me.pafias.pffa.objects.Kit;
import me.pafias.pffa.objects.Spawn;
import me.pafias.pffa.objects.User;
import me.pafias.pffa.pFFA;
import me.pafias.pffa.services.SpawnMenuConfig;
import me.pafias.putils.CC;
import me.pafias.putils.Tasks;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

public class SpawnMenu extends GuiMenu {

    private final User user;
    @Getter
    @Setter
    private Kit kit;

    private final Map<Integer, Spawn> mapping = new HashMap<>();

    public SpawnMenu(User user, Kit kit, Collection<Spawn> spawns) {
        super(user.getPlayer(), CC.t(config().getTitle()), config().getSize());
        this.user = user;
        this.kit = kit;
        update(spawns);
    }

    private static SpawnMenuConfig config() {
        return pFFA.get().getSM().getSpawnManager().getMenuConfig();
    }

    /**
     * Rebuilds the menu from spawn_menu.yml: spawns go into their configured slots,
     * lore placeholders ({players}) are filled in.
     */
    public void update(final Collection<Spawn> spawns) {
        final SpawnMenuConfig cfg = config();
        getInventory().clear();
        mapping.clear();

        if (cfg.isFillerEnabled()) {
            final ItemStack filler = cfg.fillerItem();
            for (int i = 0; i < getInventory().getSize(); i++)
                getInventory().setItem(i, filler);
        }

        for (final Map.Entry<Integer, Spawn> entry : cfg.layout(spawns).entrySet()) {
            final int slot = entry.getKey();
            if (slot >= getInventory().getSize()) continue;
            final Spawn spawn = entry.getValue();

            int players = 0;
            if (spawn.getNearbyPlayers() != null) {
                for (final Player p : spawn.getNearbyPlayers()) {
                    if (cfg.isCountVisibleOnly() && !player.canSee(p)) continue;
                    players++;
                }
            }
            final boolean locked = spawn.hasPermission() && !player.hasPermission(spawn.getPermission());

            mapping.put(slot, spawn);
            getInventory().setItem(slot, cfg.buildItem(spawn, players, locked));
        }
    }

    @Override
    public void clickHandler(@Nullable ItemStack item, int slot) {
        if (item == null) {
            setCloseOnClick(false);
            return;
        }
        Spawn spawn = mapping.get(slot);
        if (spawn == null) {
            setCloseOnClick(false);
            return;
        }
        if (user.isInDuel()) {
            player.sendMessage(CC.t("&cYou cannot do that during a duel."));
            setCloseOnClick(false);
            return;
        }
        if (spawn.hasPermission() && !player.hasPermission(spawn.getPermission())) {
            player.sendMessage(CC.t("&cYou don't have permission to spawn here!"));
            setCloseOnClick(false);
            return;
        }
        final FFAPlayerSpawnEvent event = new FFAPlayerSpawnEvent(player, spawn, kit);
        Bukkit.getPluginManager().callEvent(event);
        if (event.isCancelled())
            return;
        spawn = event.getSpawn();
        kit = event.getKit();
        if (spawn != null) {
            event.getSpawn().teleport(user.getPlayer());
            user.setLastSpawn(spawn);
        }
        if (kit != null) {
            kit.give(user.getPlayer());
            user.setLastKit(kit);
        }
        user.heal(false);
        Tasks.runLaterSync(1, () -> player.closeInventory());
        Bukkit.getPluginManager().callEvent(new FFAPlayerSpawnedEvent(user.getPlayer(), spawn, kit));
    }

}
