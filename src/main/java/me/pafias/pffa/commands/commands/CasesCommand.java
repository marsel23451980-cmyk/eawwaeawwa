package me.pafias.pffa.commands.commands;

import me.pafias.pffa.cases.CaseDefinition;
import me.pafias.pffa.cases.CaseManager;
import me.pafias.pffa.cosmetics.CosmeticsManager;
import me.pafias.pffa.pFFA;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Player: /cases, /cases open &lt;case&gt;, /cases list, /cases balance
 * Admin (ffa.cases.admin): /cases give|take|giveall|create|delete|edit|admin|preview|reload
 */
public class CasesCommand implements CommandExecutor, TabExecutor {

    private static final String ADMIN = CaseManager.ADMIN_PERMISSION;

    private final pFFA plugin;

    public CasesCommand(pFFA plugin) {
        this.plugin = plugin;
    }

    private static String c(String s) {
        return ChatColor.translateAlternateColorCodes('&', s);
    }

    private void help(CommandSender sender) {
        sender.sendMessage(c("&f-------------------- &bCases &f--------------------"));
        sender.sendMessage(c("&3/cases &9- Your cases"));
        sender.sendMessage(c("&3/cases open <case> &9- Open one of your cases"));
        sender.sendMessage(c("&3/cases balance &9- How many cases you have"));
        if (sender.hasPermission(ADMIN)) {
            sender.sendMessage(c("&3/cases give <player> <case> [amount] &9- Give cases"));
            sender.sendMessage(c("&3/cases take <player> <case> [amount] &9- Take cases away"));
            sender.sendMessage(c("&3/cases giveall <case> [amount] &9- Give cases to everybody online"));
            sender.sendMessage(c("&3/cases admin &9- Menu with all cases (create / edit)"));
            sender.sendMessage(c("&3/cases create <id> [name] &9- Create a case"));
            sender.sendMessage(c("&3/cases edit <id> &9- Edit a case (name, icon, rewards, weights)"));
            sender.sendMessage(c("&3/cases delete <id> confirm &9- Delete a case for good"));
            sender.sendMessage(c("&3/cases createchest <case> &9- Make the Ender Chest you look at open that case (its name hangs above it)"));
            sender.sendMessage(c("&3/cases removechest &9- Stop the Ender Chest you look at from opening a case"));
            sender.sendMessage(c("&3/cases chests &9- List the case chests"));
            sender.sendMessage(c("&3/cases list &9- List all cases"));
            sender.sendMessage(c("&3/cases preview <id> &9- See what is inside"));
            sender.sendMessage(c("&3/cases reload &9- Re-read cases.yml"));
        }
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        final CaseManager cases = plugin.getSM().getCaseManager();
        if (cases == null) {
            sender.sendMessage(ChatColor.RED + "Cases are not available right now.");
            return true;
        }
        if (args.length == 0) {
            if (sender instanceof Player player) {
                if (cases.canOpenByCommand(player)) cases.gui().openPlayerMenu(player);
                else {
                    balance(sender, cases, args);
                    cases.send(player, "&7Open your cases at the &dEnder Chest &7in the lobby.");
                }
            } else
                help(sender);
            return true;
        }

        final String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "help" -> help(sender);
            case "open" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(ChatColor.RED + "Only players.");
                    return true;
                }
                if (!cases.canOpenByCommand(player)) {
                    cases.send(player, "&cOpen your cases at the &dEnder Chest &cin the lobby.");
                    return true;
                }
                if (args.length < 2) {
                    cases.gui().openPlayerMenu(player);
                    return true;
                }
                final CaseDefinition def = cases.getCase(args[1]);
                if (def == null) cases.send(player, "&cUnknown case.");
                else cases.gui().open(player, def);
            }
            case "balance", "bal", "my" -> balance(sender, cases, args);
            case "list" -> list(sender, cases);
            default -> admin(sender, cases, sub, args);
        }
        return true;
    }

    // ------------------------------------------------------------------ player

    private void balance(CommandSender sender, CaseManager cases, String[] args) {
        OfflinePlayer target;
        if (args.length >= 2 && sender.hasPermission(ADMIN)) {
            target = CosmeticsManager.findPlayer(args[1]);
            if (target == null) {
                cases.send(sender, "&cPlayer not found (they must have joined before).");
                return;
            }
        } else if (sender instanceof Player player) {
            target = player;
        } else {
            sender.sendMessage(ChatColor.RED + "/cases balance <player>");
            return;
        }
        final Map<String, Integer> owned = cases.getBalances(target.getUniqueId());
        if (owned.isEmpty()) {
            cases.send(sender, "&7" + (target.getName() == null ? "That player" : target.getName()) + " has no cases.");
            return;
        }
        cases.send(sender, "&6Cases of &b" + target.getName() + "&6:");
        for (Map.Entry<String, Integer> entry : owned.entrySet()) {
            final CaseDefinition def = cases.getCase(entry.getKey());
            if (def != null)
                sender.sendMessage(CaseManager.text("&7- &e" + entry.getValue() + "x &r" + def.display() + " &8(" + def.id() + ")"));
        }
    }

    private void list(CommandSender sender, CaseManager cases) {
        if (cases.getCases().isEmpty()) {
            cases.send(sender, "&cThere are no cases yet." + (sender.hasPermission(ADMIN) ? " Create one with /cases create <id>." : ""));
            return;
        }
        cases.send(sender, "&6Cases:");
        for (CaseDefinition def : cases.getCases())
            sender.sendMessage(CaseManager.text("&7- &b" + def.id() + " &7(" + def.items().size() + " rewards) &r" + def.display()));
    }

    // ------------------------------------------------------------------ admin

    @Nullable
    private static Integer parseAmount(String text) {
        try {
            final int amount = Integer.parseInt(text);
            return amount >= 1 && amount <= CaseManager.MAX_BALANCE ? amount : null;
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private void admin(CommandSender sender, CaseManager cases, String sub, String[] args) {
        if (!sender.hasPermission(ADMIN)) {
            help(sender);
            return;
        }
        switch (sub) {
            case "give", "take" -> giveOrTake(sender, cases, sub, args);
            case "giveall" -> {
                if (args.length < 2) {
                    cases.send(sender, "&c/cases giveall <case> [amount]");
                    return;
                }
                final CaseDefinition def = cases.getCase(args[1]);
                if (def == null) {
                    cases.send(sender, "&cUnknown case.");
                    return;
                }
                final Integer amount = args.length >= 3 ? parseAmount(args[2]) : Integer.valueOf(1);
                if (amount == null) {
                    cases.send(sender, "&cThe amount must be a whole number from 1 to " + CaseManager.MAX_BALANCE + ".");
                    return;
                }
                int count = 0;
                for (Player online : plugin.getServer().getOnlinePlayers()) {
                    if (online.hasMetadata("NPC")) continue;
                    cases.give(online.getUniqueId(), def.id(), amount);
                    cases.send(online, "&aYou received &e" + amount + "x &r" + def.display() + "&a. Open it with &f/cases&a.");
                    count++;
                }
                cases.send(sender, "&aGave &e" + amount + "x &r" + def.display() + " &ato &f" + count + " &aplayers.");
            }
            case "admin", "menu" -> {
                if (sender instanceof Player player) cases.gui().openAdminList(player);
                else sender.sendMessage(ChatColor.RED + "Only players.");
            }
            case "edit" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(ChatColor.RED + "Only players.");
                    return;
                }
                if (args.length < 2) {
                    cases.gui().openAdminList(player);
                    return;
                }
                final CaseDefinition def = cases.getCase(args[1]);
                if (def == null) cases.send(sender, "&cUnknown case.");
                else cases.gui().openEditor(player, def, 0);
            }
            case "preview" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(ChatColor.RED + "Only players.");
                    return;
                }
                final CaseDefinition def = args.length >= 2 ? cases.getCase(args[1]) : null;
                if (def == null) cases.send(sender, "&c/cases preview <case>");
                else cases.gui().openPreview(player, def, 0, player::closeInventory);
            }
            case "create" -> {
                if (args.length < 2) {
                    cases.send(sender, "&c/cases create <id> [name]");
                    return;
                }
                if (!CosmeticsManager.isValidId(args[1])) {
                    cases.send(sender, "&cThe id may only contain letters, numbers, '_' and '-' (max 32).");
                    return;
                }
                final String display = args.length >= 3
                        ? String.join(" ", Arrays.copyOfRange(args, 2, args.length))
                        : "&6" + CosmeticsManager.prettify(args[1].toLowerCase(Locale.ROOT)) + " Case";
                final CaseDefinition def = cases.createCase(args[1], display);
                if (def == null) {
                    cases.send(sender, "&cA case with this id already exists.");
                    return;
                }
                cases.send(sender, "&aCreated case &b" + def.id() + "&a.");
                if (sender instanceof Player player) cases.gui().openEditor(player, def, 0);
            }
            case "delete" -> {
                if (args.length < 2) {
                    cases.send(sender, "&c/cases delete <id> confirm");
                    return;
                }
                if (cases.getCase(args[1]) == null) {
                    cases.send(sender, "&cUnknown case.");
                    return;
                }
                if (args.length < 3 || !args[2].equalsIgnoreCase("confirm")) {
                    cases.send(sender, "&cThis deletes the case and every copy players hold. Run &f/cases delete " + args[1] + " confirm &cto continue.");
                    return;
                }
                cases.deleteCase(args[1]);
                cases.send(sender, "&aDeleted case &b" + args[1].toLowerCase(Locale.ROOT) + "&a.");
            }
            case "createchest", "setchest", "removechest", "chests" -> chestAdmin(sender, cases, sub, args);
            case "reload" -> {
                cases.reload();
                cases.send(sender, "&aReloaded cases.yml and case_balances.yml (" + cases.getCases().size() + " cases).");
            }
            default -> help(sender);
        }
    }

    private void chestAdmin(CommandSender sender, CaseManager cases, String sub, String[] args) {
        if (sub.equals("chests")) {
            final Map<String, String> chests = cases.getChests();
            if (chests.isEmpty()) {
                cases.send(sender, "&cThere are no case chests. Look at an Ender Chest and run /cases createchest <case>.");
                return;
            }
            cases.send(sender, "&6Case chests (world;x;y;z -> case):");
            for (Map.Entry<String, String> entry : chests.entrySet())
                sender.sendMessage(c("&7- &f" + entry.getKey() + " &7-> " + (entry.getValue().isEmpty() ? "&cnot linked" : "&b" + entry.getValue())));
            return;
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage(ChatColor.RED + "Only players.");
            return;
        }

        final boolean create = sub.equals("createchest") || sub.equals("setchest");
        CaseDefinition def = null;
        if (create) {
            if (args.length < 2) {
                cases.send(player, "&c/cases createchest <case> &7(an existing case; see /cases list)");
                return;
            }
            def = cases.getCase(args[1]);
            if (def == null) {
                cases.send(player, "&cUnknown case. Create it first with &f/cases create <id>&c, or see &f/cases list&c.");
                return;
            }
        }

        final Block target = player.getTargetBlockExact(6);
        if (target == null || target.getType() != Material.ENDER_CHEST) {
            cases.send(player, "&cLook at an Ender Chest (within 6 blocks) first.");
            return;
        }
        if (create) {
            final boolean created = cases.setChest(target, def.id());
            cases.send(player, (created ? "&aThis Ender Chest now opens " : "&aThis Ender Chest now opens (changed) ")
                    + "&r" + def.display() + "&a. Its name hangs above it.");
        } else {
            if (cases.removeChest(target)) cases.send(player, "&aThis Ender Chest is a normal one again.");
            else cases.send(player, "&cThis chest is not a case chest.");
        }
    }

    private void giveOrTake(CommandSender sender, CaseManager cases, String sub, String[] args) {
        if (args.length < 3) {
            cases.send(sender, "&c/cases " + sub + " <player> <case> [amount]");
            return;
        }
        final OfflinePlayer target = CosmeticsManager.findPlayer(args[1]);
        if (target == null) {
            cases.send(sender, "&cPlayer not found (they must have joined before).");
            return;
        }
        final CaseDefinition def = cases.getCase(args[2]);
        if (def == null) {
            cases.send(sender, "&cUnknown case. See /cases list.");
            return;
        }
        final Integer amount = args.length >= 4 ? parseAmount(args[3]) : Integer.valueOf(1);
        if (amount == null) {
            cases.send(sender, "&cThe amount must be a whole number from 1 to " + CaseManager.MAX_BALANCE + ".");
            return;
        }
        final String name = target.getName() == null ? args[1] : target.getName();
        final Player online = target.getPlayer();
        if (sub.equals("give")) {
            cases.give(target.getUniqueId(), def.id(), amount);
            cases.send(sender, "&aGave &e" + amount + "x &r" + def.display() + " &ato &f" + name
                    + "&a. They now have &e" + cases.getBalance(target.getUniqueId(), def.id()) + "&a.");
            if (online != null)
                cases.send(online, "&aYou received &e" + amount + "x &r" + def.display() + "&a. Open it with &f/cases&a.");
        } else {
            final int taken = cases.take(target.getUniqueId(), def.id(), amount);
            if (taken == 0) {
                cases.send(sender, "&c" + name + " has no &r" + def.display() + "&c.");
                return;
            }
            cases.send(sender, "&aTook &e" + taken + "x &r" + def.display() + " &afrom &f" + name
                    + "&a" + (taken < amount ? " (that was all they had)" : "") + ".");
            if (online != null)
                cases.send(online, "&c" + taken + "x &r" + def.display() + " &cwas taken from you.");
        }
    }

    // ------------------------------------------------------------------ tab completion

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String[] args) {
        final CaseManager cases = plugin.getSM().getCaseManager();
        if (cases == null) return List.of();
        final boolean admin = sender.hasPermission(ADMIN);
        final List<String> options = new ArrayList<>();
        final List<String> caseIds = cases.getCases().stream().map(CaseDefinition::id).toList();
        final List<String> players = plugin.getServer().getOnlinePlayers().stream().map(Player::getName).toList();

        if (args.length == 1) {
            options.addAll(List.of("open", "list", "balance"));
            if (admin)
                options.addAll(List.of("give", "take", "giveall", "admin", "create", "edit", "delete", "preview", "createchest", "removechest", "chests", "reload"));
        } else {
            final String sub = args[0].toLowerCase(Locale.ROOT);
            if (sub.equals("open") && args.length == 2) {
                if (sender instanceof Player player)
                    options.addAll(cases.getBalances(player.getUniqueId()).keySet());
            } else if (admin) {
                switch (sub) {
                    case "give", "take" -> {
                        if (args.length == 2) options.addAll(players);
                        else if (args.length == 3) options.addAll(caseIds);
                        else if (args.length == 4) options.addAll(List.of("1", "5", "10", "50"));
                    }
                    case "giveall" -> {
                        if (args.length == 2) options.addAll(caseIds);
                        else if (args.length == 3) options.addAll(List.of("1", "5", "10"));
                    }
                    case "createchest", "setchest" -> {
                        if (args.length == 2) options.addAll(caseIds);
                    }
                    case "edit", "delete", "preview" -> {
                        if (args.length == 2) options.addAll(caseIds);
                        else if (args.length == 3 && sub.equals("delete")) options.add("confirm");
                    }
                    case "balance" -> {
                        if (args.length == 2) options.addAll(players);
                    }
                    default -> {
                    }
                }
            }
        }
        final String prefix = args[args.length - 1].toLowerCase(Locale.ROOT);
        return options.stream().filter(s -> s.toLowerCase(Locale.ROOT).startsWith(prefix)).toList();
    }

}
