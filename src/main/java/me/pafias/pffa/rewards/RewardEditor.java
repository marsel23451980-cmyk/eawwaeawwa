package me.pafias.pffa.rewards;

import me.pafias.pffa.cosmetics.CosmeticsManager;
import me.pafias.pffa.pFFA;
import me.pafias.pffa.ui.Items;
import me.pafias.pffa.ui.Menu;
import me.pafias.pffa.ui.Ui;
import me.pafias.putils.CC;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/** In-game editor for a list of rewards. Used by every admin panel. */
public final class RewardEditor {

    private static final int MAX = 27;

    private RewardEditor() {
    }

    /**
     * @param rewards the live list that is edited
     * @param save    called after every change
     * @param back    called by the back button
     */
    public static void open(Player player, String title, List<Reward> rewards, Runnable save, Runnable back) {
        final Menu menu = new Menu(title, 4);
        for (int i = 0; i < rewards.size() && i < MAX; i++) {
            final int index = i;
            final Reward reward = rewards.get(i);
            menu.set(i, Items.of(Rewards.icon(reward.type()), Rewards.describe(reward), "",
                    "&eLeft-click: &7change", "&cRight-click: &7remove"), c -> {
                Ui.click(c.player());
                if (c.right()) {
                    rewards.remove(index);
                    save.run();
                    open(c.player(), title, rewards, save, back);
                } else {
                    pickType(c.player(), title, rewards, index, save, back);
                }
            });
        }
        menu.set(27, Items.back(), c -> back.run());
        menu.set(31, Items.of(Material.EMERALD, "&a&lAdd a reward", "&7XP, tag, animation, kill sound,", "&7chat colour, case or command"), c -> {
            Ui.click(c.player());
            if (rewards.size() >= MAX) {
                c.player().sendMessage(CC.t("&cThere can be at most " + MAX + " rewards."));
                return;
            }
            pickType(c.player(), title, rewards, -1, save, back);
        });
        menu.set(35, Items.of(Material.BOOK, "&eRewards", "&7Everything in this list is given",
                "&7when the reward is claimed.", "", "&7Tags are created here too: type a new", "&7id and then its display text."));
        menu.open(player);
    }

    private static void pickType(Player player, String title, List<Reward> rewards, int index, Runnable save, Runnable back) {
        final Menu menu = new Menu("&8Reward type", 3);
        int slot = 10;
        for (Reward.Type type : Reward.Type.values()) {
            final Reward.Type chosen = type;
            menu.set(slot++, Items.of(Rewards.icon(type), "&e" + Items.pretty(type.name()), "&7Click to choose"), c -> {
                Ui.click(c.player());
                ask(c.player(), chosen, title, rewards, index, save, back);
            });
        }
        menu.set(18, Items.back(), c -> open(c.player(), title, rewards, save, back));
        menu.fillEmpty().open(player);
    }

    private static void ask(Player p, Reward.Type type, String title, List<Reward> rewards, int index, Runnable save, Runnable back) {
        final Runnable reopen = () -> open(p, title, rewards, save, back);
        final Consumer<Reward> commit = reward -> {
            if (index >= 0 && index < rewards.size()) rewards.set(index, reward);
            else rewards.add(reward);
            save.run();
            p.sendMessage(CC.t("&aReward saved: " + Rewards.describe(reward)));
            reopen.run();
        };
        final var sm = pFFA.get().getSM();
        switch (type) {
            case XP -> Ui.promptInt(p, "How much XP? (this is battle pass XP)", 1, 1_000_000,
                    n -> commit.accept(Reward.xp(n)), reopen);
            case TAG -> {
                final CosmeticsManager cosmetics = sm.getCosmeticsManager();
                if (cosmetics == null) {
                    p.sendMessage(CC.t("&cTags are unavailable."));
                    reopen.run();
                    return;
                }
                Ui.prompt(p, "Tag id (new or existing). Existing: " + Rewards.idsHint(Rewards.tagIds()), text -> {
                    final String id = text.toLowerCase(Locale.ROOT);
                    if (!CosmeticsManager.isValidId(id)) {
                        p.sendMessage(CC.t("&cInvalid id (letters, numbers, _ and - only)."));
                        reopen.run();
                        return;
                    }
                    if (cosmetics.getTag(id) != null) {
                        commit.accept(new Reward(Reward.Type.TAG, id, 1));
                        return;
                    }
                    Ui.prompt(p, "The tag '" + id + "' does not exist yet. Type its display text to create it (e.g. &c[Slayer]):", display -> {
                        if (!cosmetics.createTag(id, display)) {
                            p.sendMessage(CC.t("&cCould not create the tag."));
                            reopen.run();
                            return;
                        }
                        commit.accept(new Reward(Reward.Type.TAG, id, 1));
                    }, reopen);
                }, reopen);
            }
            case ANIMATION -> {
                if (sm.getAnimationManager() == null) {
                    p.sendMessage(CC.t("&cAnimations are unavailable."));
                    reopen.run();
                    return;
                }
                Ui.prompt(p, "Animation id. Available: " + Rewards.idsHint(sm.getAnimationManager().ids()), text -> {
                    final var animation = sm.getAnimationManager().get(text);
                    if (animation == null) {
                        p.sendMessage(CC.t("&cNo such animation."));
                        reopen.run();
                        return;
                    }
                    commit.accept(new Reward(Reward.Type.ANIMATION, animation.id(), 1));
                }, reopen);
            }
            case KILLSOUND -> {
                if (sm.getKillSoundManager() == null) {
                    p.sendMessage(CC.t("&cKill sounds are unavailable."));
                    reopen.run();
                    return;
                }
                Ui.prompt(p, "Kill sound id. Available: " + Rewards.idsHint(sm.getKillSoundManager().ids()), text -> {
                    final var sound = sm.getKillSoundManager().get(text);
                    if (sound == null) {
                        p.sendMessage(CC.t("&cNo such kill sound."));
                        reopen.run();
                        return;
                    }
                    commit.accept(new Reward(Reward.Type.KILLSOUND, sound.id(), 1));
                }, reopen);
            }
            case CHATCOLOR -> {
                if (sm.getChatColorManager() == null) {
                    p.sendMessage(CC.t("&cChat colours are unavailable."));
                    reopen.run();
                    return;
                }
                final List<String> names = sm.getChatColorManager().giveNames();
                Ui.prompt(p, "Chat colour. Available: " + Rewards.idsHint(names), text -> {
                    final String name = text.toLowerCase(Locale.ROOT);
                    if (!names.contains(name)) {
                        p.sendMessage(CC.t("&cNo such chat colour."));
                        reopen.run();
                        return;
                    }
                    commit.accept(new Reward(Reward.Type.CHATCOLOR, name, 1));
                }, reopen);
            }
            case CASE -> {
                if (sm.getCaseManager() == null) {
                    p.sendMessage(CC.t("&cCases are unavailable."));
                    reopen.run();
                    return;
                }
                final List<String> ids = sm.getCaseManager().getCases().stream().map(def -> def.id()).toList();
                Ui.prompt(p, "Case id. Available: " + Rewards.idsHint(ids), text -> {
                    final var def = sm.getCaseManager().getCase(text);
                    if (def == null) {
                        p.sendMessage(CC.t("&cNo such case."));
                        reopen.run();
                        return;
                    }
                    Ui.promptInt(p, "How many cases?", 1, 1000, n -> commit.accept(new Reward(Reward.Type.CASE, def.id(), n)), reopen);
                }, reopen);
            }
            case COMMAND -> Ui.prompt(p, "Console command without the slash. %player% is the player's name:", text -> {
                final String command = text.startsWith("/") ? text.substring(1) : text;
                if (command.isBlank()) {
                    reopen.run();
                    return;
                }
                commit.accept(new Reward(Reward.Type.COMMAND, command, 1));
            }, reopen);
        }
    }
}
