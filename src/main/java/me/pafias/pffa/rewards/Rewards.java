package me.pafias.pffa.rewards;

import me.pafias.pffa.cosmetics.CosmeticsManager;
import me.pafias.pffa.objects.User;
import me.pafias.pffa.pFFA;
import me.pafias.putils.CC;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Loading, saving, validating and giving {@link Reward rewards}. */
public final class Rewards {

    private Rewards() {
    }

    // ------------------------------------------------------------------ yml

    public static List<Reward> load(ConfigurationSection section, String path) {
        final List<Reward> list = new ArrayList<>();
        for (Map<?, ?> map : section.getMapList(path)) {
            try {
                final Reward.Type type = Reward.Type.valueOf(String.valueOf(map.get("type")).toUpperCase(Locale.ROOT));
                final Object value = map.get("value");
                final Object amount = map.get("amount");
                list.add(new Reward(type, value == null ? "" : String.valueOf(value),
                        amount == null ? 1 : Math.max(1, Integer.parseInt(String.valueOf(amount)))));
            } catch (Exception ignored) {
                // a broken entry is skipped
            }
        }
        return list;
    }

    public static void save(ConfigurationSection section, String path, List<Reward> rewards) {
        final List<Map<String, Object>> maps = new ArrayList<>();
        for (Reward reward : rewards) {
            final Map<String, Object> map = new LinkedHashMap<>();
            map.put("type", reward.type().name());
            map.put("value", reward.value());
            map.put("amount", reward.amount());
            maps.add(map);
        }
        section.set(path, maps);
    }

    // ------------------------------------------------------------------ text

    public static String describe(Reward r) {
        return switch (r.type()) {
            case XP -> "&b+" + r.amount() + " XP";
            case TAG -> "&eTag &f" + r.value();
            case ANIMATION -> "&dKill animation &f" + r.value();
            case KILLSOUND -> "&aKill sound &f" + r.value();
            case CHATCOLOR -> "&6Chat color &f" + r.value();
            case CASE -> "&6" + r.amount() + "x case &f" + r.value();
            case COMMAND -> "&7Command &f/" + r.value();
        };
    }

    public static List<String> describeAll(List<Reward> rewards) {
        final List<String> lines = new ArrayList<>();
        for (Reward reward : rewards) lines.add(" &8- " + describe(reward));
        if (lines.isEmpty()) lines.add(" &8- &7(no reward set)");
        return lines;
    }

    public static Material icon(Reward.Type type) {
        return switch (type) {
            case XP -> Material.EXPERIENCE_BOTTLE;
            case TAG -> Material.NAME_TAG;
            case ANIMATION -> Material.FIREWORK_ROCKET;
            case KILLSOUND -> Material.NOTE_BLOCK;
            case CHATCOLOR -> Material.PAINTING;
            case CASE -> Material.CHEST;
            case COMMAND -> Material.COMMAND_BLOCK;
        };
    }

    private static String hint(Reward r) {
        return switch (r.type()) {
            case TAG -> "Equip it with /tags";
            case ANIMATION -> "Pick it with /animations";
            case KILLSOUND -> "Pick it with /killsounds";
            case CHATCOLOR -> "Pick it with /chatcolor";
            case CASE -> "Open it with /cases";
            default -> "";
        };
    }

    // ------------------------------------------------------------------ checks

    /** @return null if the reward can be given, otherwise what is wrong with it */
    public static String validate(Reward r) {
        final var sm = pFFA.get().getSM();
        switch (r.type()) {
            case XP:
                return r.amount() > 0 ? null : "The XP amount must be positive.";
            case TAG:
                return sm.getCosmeticsManager() != null && sm.getCosmeticsManager().getTag(r.value()) != null
                        ? null : "There is no tag with the id '" + r.value() + "'.";
            case ANIMATION:
                return sm.getAnimationManager() != null && sm.getAnimationManager().get(r.value()) != null
                        ? null : "There is no animation with the id '" + r.value() + "'.";
            case KILLSOUND:
                return sm.getKillSoundManager() != null && sm.getKillSoundManager().get(r.value()) != null
                        ? null : "There is no kill sound with the id '" + r.value() + "'.";
            case CHATCOLOR:
                return sm.getChatColorManager() != null && sm.getChatColorManager().giveNames().contains(r.value().toLowerCase(Locale.ROOT))
                        ? null : "Unknown chat colour '" + r.value() + "'.";
            case CASE:
                return sm.getCaseManager() != null && sm.getCaseManager().getCase(r.value()) != null
                        ? null : "There is no case with the id '" + r.value() + "'.";
            case COMMAND:
                return r.value().isBlank() ? "The command is empty." : null;
            default:
                return "Unknown reward.";
        }
    }

    // ------------------------------------------------------------------ giving

    /** Gives one reward. @return true if it worked */
    public static boolean give(Player player, Reward r) {
        final var sm = pFFA.get().getSM();
        try {
            switch (r.type()) {
                case XP -> {
                    final User user = sm.getUserManager().getUser(player);
                    if (user == null) return false;
                    user.addXp(r.amount());
                    return true;
                }
                case TAG -> {
                    return sm.getCosmeticsManager() != null && sm.getCosmeticsManager().grant(player.getUniqueId(), r.value());
                }
                case ANIMATION -> {
                    return sm.getAnimationManager() != null && sm.getAnimationManager().grant(player.getUniqueId(), r.value());
                }
                case KILLSOUND -> {
                    return sm.getKillSoundManager() != null && sm.getKillSoundManager().grant(player.getUniqueId(), r.value());
                }
                case CHATCOLOR -> {
                    return sm.getChatColorManager() != null && sm.getChatColorManager().grant(player.getUniqueId(), r.value());
                }
                case CASE -> {
                    return sm.getCaseManager() != null && sm.getCaseManager().give(player.getUniqueId(), r.value(), r.amount());
                }
                case COMMAND -> {
                    return Bukkit.dispatchCommand(Bukkit.getConsoleSender(), r.value().replace("%player%", player.getName()));
                }
            }
        } catch (Throwable t) {
            pFFA.get().getLogger().log(java.util.logging.Level.WARNING, "Failed to give reward " + r, t);
        }
        return false;
    }

    /** Gives all rewards and tells the player what he got. */
    public static void giveAll(Player player, List<Reward> rewards, String prefix) {
        for (Reward reward : rewards) {
            if (give(player, reward)) {
                player.sendMessage(CC.t(prefix + "Reward: " + describe(reward)));
                final String hint = hint(reward);
                if (!hint.isEmpty()) player.sendMessage(CC.t("&7" + hint));
            } else {
                player.sendMessage(CC.t("&cA reward could not be given (" + describe(reward) + "&c). Tell an admin."));
                pFFA.get().getLogger().warning("Reward failed for " + player.getName() + ": " + reward);
            }
        }
    }

    /** True if the reward is a cosmetic reward for the cosmetics owned check (used for "unlocked" lore). */
    public static String idsHint(List<String> ids) {
        if (ids.isEmpty()) return "(none yet)";
        final List<String> shown = ids.size() > 15 ? ids.subList(0, 15) : ids;
        return String.join(", ", shown) + (ids.size() > 15 ? ", ..." : "");
    }

    /** Used by the editor to list the tag ids. */
    public static List<String> tagIds() {
        final CosmeticsManager cosmetics = pFFA.get().getSM().getCosmeticsManager();
        final List<String> ids = new ArrayList<>();
        if (cosmetics != null) for (CosmeticsManager.Tag tag : cosmetics.getTags()) ids.add(tag.id());
        return ids;
    }
}
