package me.pafias.pffa.objects;

import lombok.Data;
import me.pafias.pffa.pFFA;
import me.pafias.pffa.services.LobbyManager;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;

import java.util.UUID;

@Data
public class User {

    private final LobbyManager lobbyManager = pFFA.get().getSM().getLobbyManager();

    private final Player player;
    private UserData userData;

    private int currentKillstreak;

    private Kit lastKit;
    private Spawn lastSpawn;

    public long lastKillMillis = 0;

    private boolean spectating = false;

    /**
     * True from the moment the player was sent to an arena (arena menu, NPC, armorstand, quick respawn, media arena)
     * until he is back in the lobby (death, /spawn, duel end, walking back to the lobby spawn). While it is set
     * the lobby hotbar items are never given, even when the arena is within the lobby item radius.
     */
    private boolean inArena = false;

    public User(Player player, UserData userData) {
        this.player = player;
        this.userData = userData;
    }

    public boolean isInDuel() {
        final me.pafias.pffa.duel.DuelManager duelManager = pFFA.get().getSM().getDuelManager();
        return duelManager != null && duelManager.isInDuel(player);
    }

    public boolean isInSpawn() {
        return lobbyManager.isInSpawn(player);
    }

    /**
     * Whether the player should have the lobby hotbar items right now: within lobby.items_radius (default 100
     * blocks) of the lobby spawn and not on an arena. The arena flag is dropped again when the player is standing
     * on the lobby spawn.
     */
    public boolean isInLobbyItemZone() {
        if (inArena && lobbyManager.isAtLobbyCore(player))
            inArena = false;
        return !inArena && lobbyManager.isInItemZone(player);
    }

    public void heal(boolean clearPotionEffects) {
        if (clearPotionEffects)
            for (final PotionEffect pe : player.getActivePotionEffects())
                player.removePotionEffect(pe.getType());
        player.setHealth(player.getMaxHealth());
        player.setFoodLevel(20);
        player.setSaturation(0);
    }

    /**
     * Teleports the player to the lobby spawn with nothing on them: inventory, armor, offhand and cursor item are
     * cleared, potion effects removed and health/food restored. Creative/spectator players keep their items.
     *
     * @return false when the lobby spawn is not set (nothing is changed then)
     */
    public boolean sendToSpawnNaked() {
        final org.bukkit.Location lobby = pFFA.get().getLobbySpawn();
        if (lobby == null || lobby.getWorld() == null)
            return false;
        final org.bukkit.GameMode mode = player.getGameMode();
        if (mode != org.bukkit.GameMode.CREATIVE && mode != org.bukkit.GameMode.SPECTATOR) {
            player.setItemOnCursor(null);
            player.getInventory().clear(); // also clears armor and offhand
            player.getInventory().setArmorContents(new org.bukkit.inventory.ItemStack[4]);
            player.getInventory().setItemInOffHand(null);
            heal(true);
            // the settings book (hotbar slot 9)
            final me.pafias.pffa.settings.SettingsManager settings = pFFA.get().getSM().getSettingsManager();
            if (settings != null) {
                settings.giveBook(player);
            }
        }
        player.setFireTicks(0);
        player.setFallDistance(0);
        inArena = false;
        player.teleport(lobby);
        // lobby items right away (and once more a tick later, after the teleport has fully settled)
        final me.pafias.pffa.settings.SettingsManager lobbyItems = pFFA.get().getSM().getSettingsManager();
        if (lobbyItems != null) {
            lobbyItems.syncLobbyItems(player);
            me.pafias.putils.Tasks.runLaterSync(2L, () -> {
                if (player.isOnline()) lobbyItems.syncLobbyItems(player);
            });
        }
        return true;
    }

    public UUID getUniqueId() {
        return player.getUniqueId();
    }

    public String getName() {
        return me.pafias.pffa.disguise.DisguiseManager.nameOf(player);
    }

    public int getKills() {
        return userData.getFfaData().getKills();
    }

    public int getXp() {
        return userData.getFfaData().getXp();
    }

    public void setXp(int xp) {
        userData.getFfaData().setXp(Math.max(0, xp));
    }

    public void addXp(int amount) {
        final int oldXp = getXp();
        setXp((int) Math.min(Integer.MAX_VALUE, (long) oldXp + amount));
        try {
            final me.pafias.pffa.battlepass.BattlePassManager bp = pFFA.get().getSM().getBattlePassManager();
            if (bp != null) bp.onXpChanged(player, oldXp, getXp());
        } catch (Throwable ignored) {
            // the battle pass must never break XP / kills
        }
    }

    public void addKill() {
        addXp(pFFA.get().getConfig().getInt("xp.per_kill", 10));
        setKills(getKills() + 1);
        setCurrentKillstreak(getCurrentKillstreak() + 1);
        if (getCurrentKillstreak() > getBestKillstreak()) setBestKillstreak(getCurrentKillstreak());
    }

    public void setKills(int kills) {
        userData.getFfaData().setKills(kills);
    }

    public int getDeaths() {
        return userData.getFfaData().getDeaths();
    }

    public void addDeath() {
        addXp(pFFA.get().getConfig().getInt("xp.per_death", 5));
        setDeaths(getDeaths() + 1);
        setCurrentKillstreak(0);
    }

    public void setDeaths(int deaths) {
        userData.getFfaData().setDeaths(deaths);
    }

    public double getKDR() {
        return getKills() / (double) (getDeaths() == 0 ? 1 : getDeaths());
    }

    public int getBestKillstreak() {
        return userData.getFfaData().getKillstreak();
    }

    public void setBestKillstreak(int bestKillstreak) {
        userData.getFfaData().setKillstreak(bestKillstreak);
    }

}
