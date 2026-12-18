package net.saturn.itemlimiter.command;

import net.saturn.itemlimiter.ItemLimiter;
import net.saturn.itemlimiter.managers.ItemLimitManager;
import net.saturn.itemlimiter.util.ItemNameFormatter;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

public class ItemLimitCommand implements CommandExecutor, TabCompleter {

    private static final List<String> SUB_COMMANDS =
            List.of("add", "remove", "list", "check", "clear", "containers", "info", "reload", "group");

    private static final List<String> GROUP_SUB_COMMANDS =
            List.of("make", "delete", "add", "remove", "list", "info", "check", "clear");

    /** Subcommands whose first argument is the name of an existing group. */
    private static final Set<String> GROUP_NAME_SUB_COMMANDS =
            Set.of("delete", "del", "add", "remove", "info", "check", "clear");

    // Built once instead of on every tab-complete keystroke.
    private static final List<String> ITEM_NAMES = Arrays.stream(Material.values())
            .filter(m -> !m.isLegacy() && m.isItem() && !m.isAir())
            .map(Material::name)
            .sorted()
            .toList();

    private final ItemLimiter plugin;
    private final ItemLimitManager itemLimitManager;

    public ItemLimitCommand(ItemLimiter plugin, ItemLimitManager itemLimitManager) {
        this.plugin = plugin;
        this.itemLimitManager = itemLimitManager;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("itemlimiter.admin")) {
            sender.sendMessage(colorize("&cYou don't have permission to use this command!"));
            return true;
        }

        args = expandGroupShortcut(command, args);

        if (args.length == 0) {
            sendHelp(sender);
            return true;
        }

        String subCommand = args[0].toLowerCase();

        switch (subCommand) {
            case "add":
                return handleAdd(sender, args);
            case "remove":
                return handleRemove(sender, args);
            case "list":
                return handleList(sender, args);
            case "clear":
                return handleClear(sender);
            case "check":
                return handleCheck(sender, args);
            case "containers":
            case "nested": // old name, kept so existing muscle memory/scripts still work
                return handleContainers(sender, args);
            case "reload":
                return handleReload(sender);
            case "info":
                return handleInfo(sender, args);
            case "group":
                return handleGroup(sender, args);
            default:
                sendHelp(sender);
                return true;
        }
    }

    private boolean handleAdd(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(colorize("&cUsage: /itemlimit add <item> [maxQuantity]"));
            sender.sendMessage(colorize("&7Example: /itemlimit add GOLDEN_APPLE 64"));
            sender.sendMessage(colorize("&7Example: /itemlimit add TOTEM_OF_UNDYING 1"));
            sender.sendMessage(colorize("&7Example: /itemlimit add NETHERITE_SWORD 0 &8(completely ban)"));
            return true;
        }

        // The quantity, if given, is always the last argument. Everything between
        // "add" and the quantity (or the end, if no quantity) is the item name,
        // so multi-word names like "golden apple" work without underscores.
        int itemEnd = args.length;
        Integer parsedQuantity = null;
        if (args.length >= 3) {
            try {
                parsedQuantity = Integer.parseInt(args[args.length - 1]);
                itemEnd = args.length - 1;
            } catch (NumberFormatException ignored) {
                // Last token isn't a number, so treat the whole remainder as the item name.
            }
        }

        String rawName = String.join(" ", Arrays.copyOfRange(args, 1, itemEnd));
        Material material = parseMaterial(rawName);

        if (material == null) {
            sender.sendMessage(colorize("&cInvalid item: &e" + rawName));
            sender.sendMessage(colorize("&7Use tab completion or check the Minecraft wiki for valid item names."));
            return true;
        }

        if (material == Material.AIR) {
            sender.sendMessage(colorize("&cYou cannot limit AIR!"));
            return true;
        }

        // Default to 0 (banned) if no quantity specified
        int maxQuantity = parsedQuantity != null ? parsedQuantity : 0;

        if (parsedQuantity != null) {
            if (maxQuantity < 0) {
                sender.sendMessage(colorize("&cQuantity cannot be negative!"));
                return true;
            }

            if (maxQuantity > 2304) { // 36 stacks (full inventory)
                sender.sendMessage(colorize("&cQuantity cannot exceed 2304 (36 stacks)!"));
                return true;
            }
        }

        itemLimitManager.addItem(material, maxQuantity);

        if (maxQuantity == 0) {
            sender.sendMessage(colorize("&aCompletely banned &e" + formatMaterialName(material) + "&a!"));
            sender.sendMessage(colorize("&7Players cannot obtain this item at all."));

            String message = plugin.getConfig().getString(
                    "messages.item-banned",
                    "&e{item} &chas been completely banned!"
            ).replace("{item}", formatMaterialName(material));
            Bukkit.broadcastMessage(colorize(message));
        } else {
            sender.sendMessage(colorize("&aLimited &e" + formatMaterialName(material) + " &ato &6" + maxQuantity + " &aitems!"));
            sender.sendMessage(colorize("&7Players can have a maximum of " + maxQuantity + " of this item."));

            String message = plugin.getConfig().getString(
                            "messages.item-limited-quantity",
                            "&e{item} &chas been limited to &6{quantity} &citems!"
                    ).replace("{item}", formatMaterialName(material))
                    .replace("{quantity}", String.valueOf(maxQuantity));
            Bukkit.broadcastMessage(colorize(message));
        }

        return true;
    }

    private boolean handleRemove(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(colorize("&cUsage: /itemlimit remove <item>"));
            sender.sendMessage(colorize("&7Example: /itemlimit remove GOLDEN_APPLE"));
            return true;
        }

        String rawName = String.join(" ", Arrays.copyOfRange(args, 1, args.length));
        Material material = parseMaterial(rawName);

        if (material == null) {
            sender.sendMessage(colorize("&cInvalid item: &e" + rawName));
            return true;
        }

        if (!itemLimitManager.isItemLimited(material)) {
            sender.sendMessage(colorize("&e" + formatMaterialName(material) + " &cis not currently limited!"));
            return true;
        }

        itemLimitManager.removeItem(material);
        sender.sendMessage(colorize("&aRemoved limit on &e" + formatMaterialName(material) + "&a!"));

        String message = plugin.getConfig().getString(
                "messages.item-limit-removed",
                "&e{item} &ais no longer limited!"
        ).replace("{item}", formatMaterialName(material));
        Bukkit.broadcastMessage(colorize(message));

        return true;
    }

    private boolean handleList(CommandSender sender, String[] args) {
        Map<Material, Integer> limitedItems = itemLimitManager.getLimitedItems();

        if (limitedItems.isEmpty()) {
            sender.sendMessage(colorize("&eNo items are currently limited."));
            sender.sendMessage(colorize("&7Use &e/itemlimit add <item> [quantity] &7to limit an item."));
            return true;
        }

        int page = 1;
        int itemsPerPage = 10;

        if (args.length >= 2) {
            try {
                page = Integer.parseInt(args[1]);
            } catch (NumberFormatException e) {
                sender.sendMessage(colorize("&cInvalid page number!"));
                return true;
            }
        }

        List<Map.Entry<Material, Integer>> entries = new ArrayList<>(limitedItems.entrySet());
        entries.sort(Map.Entry.comparingByKey(Comparator.comparing(Material::name)));

        int totalPages = (int) Math.ceil((double) entries.size() / itemsPerPage);

        if (page < 1 || page > totalPages) {
            sender.sendMessage(colorize("&cInvalid page! Valid pages: 1-" + totalPages));
            return true;
        }

        int startIndex = (page - 1) * itemsPerPage;
        int endIndex = Math.min(startIndex + itemsPerPage, entries.size());

        sender.sendMessage(colorize("&6&m----------&r &e&lLimited Items &7(Page " + page + "/" + totalPages + ") &6&m----------"));
        sender.sendMessage(colorize("&7Total: &e" + entries.size()));
        sender.sendMessage("");

        for (int i = startIndex; i < endIndex; i++) {
            Map.Entry<Material, Integer> entry = entries.get(i);
            String itemName = formatMaterialName(entry.getKey());
            int limit = entry.getValue();

            if (limit == 0) {
                sender.sendMessage(colorize("&8• &e" + itemName + " &c[BANNED]"));
            } else {
                sender.sendMessage(colorize("&8• &e" + itemName + " &7- Max: &6" + limit));
            }
        }

        if (page < totalPages) {
            sender.sendMessage("");
            sender.sendMessage(colorize("&7Use &e/itemlimit list " + (page + 1) + " &7for the next page."));
        }

        sender.sendMessage(colorize("&6&m---------------------------------------"));

        return true;
    }

    private boolean handleClear(CommandSender sender) {
        int count = itemLimitManager.getLimitedItemCount();

        if (count == 0) {
            sender.sendMessage(colorize("&cNo items are currently limited!"));
            return true;
        }

        itemLimitManager.clearItems();
        sender.sendMessage(colorize("&aCleared all &e" + count + " &alimited items!"));

        String message = plugin.getConfig().getString(
                "messages.all-item-limits-removed",
                "&aAll item limitations have been removed!"
        );
        Bukkit.broadcastMessage(colorize(message));

        return true;
    }

    private boolean handleCheck(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(colorize("&cUsage: /itemlimit check <item>"));
            sender.sendMessage(colorize("&7Example: /itemlimit check GOLDEN_APPLE"));
            return true;
        }

        String rawName = String.join(" ", Arrays.copyOfRange(args, 1, args.length));
        Material material = parseMaterial(rawName);

        if (material == null) {
            sender.sendMessage(colorize("&cInvalid item: &e" + rawName));
            return true;
        }

        if (itemLimitManager.isItemLimited(material)) {
            Integer limit = itemLimitManager.getLimit(material);
            if (limit == 0) {
                sender.sendMessage(colorize("&e" + formatMaterialName(material) + " &cis completely BANNED!"));
                sender.sendMessage(colorize("&7Players cannot obtain this item at all."));
            } else {
                sender.sendMessage(colorize("&e" + formatMaterialName(material) + " &cis limited to &6" + limit + " &citems!"));
                sender.sendMessage(colorize("&7Players can have a maximum of " + limit + " of this item."));
            }
        } else {
            sender.sendMessage(colorize("&e" + formatMaterialName(material) + " &ais not limited."));
        }

        return true;
    }

    private boolean handleContainers(CommandSender sender, String[] args) {
        if (args.length < 2) {
            boolean current = itemLimitManager.isCountingItemsInContainers();
            sender.sendMessage(colorize("&cUsage: /itemlimit containers <on|off>"));
            sender.sendMessage(colorize("&7Currently: " + (current
                    ? "&aON &7(items in bundles/shulker boxes count)"
                    : "&cOFF &7(only items directly in the inventory count)")));
            return true;
        }

        boolean value;
        switch (args[1].toLowerCase(Locale.ROOT)) {
            case "on", "true", "enable" -> value = true;
            case "off", "false", "disable" -> value = false;
            default -> {
                sender.sendMessage(colorize("&cUsage: /itemlimit containers <on|off>"));
                return true;
            }
        }

        itemLimitManager.setCountItemsInContainers(value);

        if (value) {
            sender.sendMessage(colorize("&aItems inside bundles and shulker boxes now count toward limits."));
        } else {
            sender.sendMessage(colorize("&eItems inside bundles and shulker boxes no longer count toward limits."));
            sender.sendMessage(colorize("&7Only items sitting directly in a player's inventory/armor/off-hand are limited."));
        }

        return true;
    }

    private boolean handleReload(CommandSender sender) {
        plugin.reloadConfig();
        itemLimitManager.load();
        sender.sendMessage(colorize("&aReloaded config.yml and limited-items.yml!"));
        return true;
    }

    private boolean handleInfo(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(colorize("&cUsage: /itemlimit info <player>"));
            return true;
        }

        Player target = Bukkit.getPlayer(args[1]);
        if (target == null) {
            sender.sendMessage(colorize("&cPlayer not found or not online: &e" + args[1]));
            return true;
        }

        Map<Material, Integer> limitedItems = itemLimitManager.getLimitedItems();
        if (limitedItems.isEmpty()) {
            sender.sendMessage(colorize("&eNo items are currently limited."));
            return true;
        }

        sender.sendMessage(colorize("&6&m----------&r &e&lLimits for " + target.getName() + " &6&m----------"));
        if (itemLimitManager.isExempt(target)) {
            sender.sendMessage(colorize("&b" + target.getName() + " is EXEMPT from limits &7(itemlimiter.off)"));
        }

        boolean any = false;
        List<Material> sorted = new ArrayList<>(limitedItems.keySet());
        sorted.sort(Comparator.comparing(Material::name));

        for (Material material : sorted) {
            int count = itemLimitManager.countItemInInventory(target, material);
            if (count <= 0) continue;

            any = true;
            int limit = limitedItems.get(material);
            String status = limit == 0 ? "&c[BANNED]" : (count >= limit ? "&c[AT MAX]" : "&a[OK]");
            sender.sendMessage(colorize("&8• &e" + formatMaterialName(material) + " &7- " + count + "/" + limit + " " + status));
        }

        if (!any) {
            sender.sendMessage(colorize("&7" + target.getName() + " has none of the limited items."));
        }

        sender.sendMessage(colorize("&6&m---------------------------------------"));
        return true;
    }

    // ------------------------------------------------------------------
    // Groups - per-permission-group item limits
    //
    //   /itemlimit group make <group>                 create a group
    //   /itemlimit group add <group> <item> [max]     set what that group may carry
    //   /itemlimit group list                         every group
    //   /itemlimit group info <group>                 one group's items + members
    //
    // Players join a group through the permission itemlimiter.group.<group>.
    // ------------------------------------------------------------------

    /** {@code /itemgroup ...} is a shortcut for {@code /itemlimit group ...}. */
    private static String[] expandGroupShortcut(Command command, String[] args) {
        if (!command.getName().equalsIgnoreCase("itemgroup")) {
            return args;
        }
        String[] expanded = new String[args.length + 1];
        expanded[0] = "group";
        System.arraycopy(args, 0, expanded, 1, args.length);
        return expanded;
    }

    private boolean handleGroup(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sendGroupHelp(sender);
            return true;
        }

        switch (args[1].toLowerCase(Locale.ROOT)) {
            case "make":
            case "create":
            case "new":
                return handleGroupMake(sender, args);
            case "delete":
            case "del":
                return handleGroupDelete(sender, args);
            case "add":
                return handleGroupAdd(sender, args);
            case "remove":
                return handleGroupRemove(sender, args);
            case "list":
            case "groups": // old name
                return handleGroupList(sender, args);
            case "info":
                return handleGroupInfo(sender, args);
            case "check":
                return handleGroupCheck(sender, args);
            case "clear":
                return handleGroupClear(sender, args);
            default:
                sendGroupHelp(sender);
                return true;
        }
    }

    /** Returns the group's normalized name, or null (after telling the sender) if it doesn't exist. */
    private String requireGroup(CommandSender sender, String name) {
        if (itemLimitManager.groupExists(name)) {
            return name.toLowerCase(Locale.ROOT);
        }
        sender.sendMessage(colorize("&cThere is no group called &e" + name + "&c."));
        sender.sendMessage(colorize("&7Create it with &e/itemlimit group make " + name + " &7or see &e/itemlimit group list&7."));
        return null;
    }

    private boolean handleGroupMake(CommandSender sender, String[] args) {
        if (args.length < 3) {
            sender.sendMessage(colorize("&cUsage: /itemlimit group make <group>"));
            sender.sendMessage(colorize("&7Example: /itemlimit group make vip"));
            return true;
        }

        String groupName = ItemLimitManager.normalizeGroupName(args[2]);
        if (groupName == null) {
            sender.sendMessage(colorize("&cInvalid group name: &e" + args[2]));
            sender.sendMessage(colorize("&7Use 1-32 letters, numbers, - or _ (no spaces or dots)."));
            return true;
        }

        if (!itemLimitManager.makeGroup(groupName)) {
            sender.sendMessage(colorize("&cThe group &e" + groupName + " &calready exists."));
            sender.sendMessage(colorize("&7See it with &e/itemlimit group info " + groupName + "&7."));
            return true;
        }

        sender.sendMessage(colorize("&aCreated group &e" + groupName + "&a."));
        sender.sendMessage(colorize("&71) Add items:  &e/itemlimit group add " + groupName + " <item> [max]"));
        sender.sendMessage(colorize("&72) Give players the permission &e" + ItemLimitManager.groupPermission(groupName)
                + " &7(e.g. with LuckPerms) so they count as part of it."));
        return true;
    }

    private boolean handleGroupDelete(CommandSender sender, String[] args) {
        if (args.length < 3) {
            sender.sendMessage(colorize("&cUsage: /itemlimit group delete <group>"));
            return true;
        }

        String groupName = requireGroup(sender, args[2]);
        if (groupName == null) return true;

        itemLimitManager.deleteGroup(groupName);
        sender.sendMessage(colorize("&aDeleted group &e" + groupName + "&a and all of its items."));
        sender.sendMessage(colorize("&7Players that still have &e" + ItemLimitManager.groupPermission(groupName)
                + " &7just fall back to the default limits."));
        return true;
    }

    private boolean handleGroupAdd(CommandSender sender, String[] args) {
        if (args.length < 4) {
            sender.sendMessage(colorize("&cUsage: /itemlimit group add <group> <item> [max]"));
            sender.sendMessage(colorize("&7Example: /itemlimit group add vip ENDER_PEARL 32"));
            return true;
        }

        String groupName = requireGroup(sender, args[2]);
        if (groupName == null) return true;

        int itemEnd = args.length;
        Integer parsedQuantity = null;
        if (args.length >= 5) {
            try {
                parsedQuantity = Integer.parseInt(args[args.length - 1]);
                itemEnd = args.length - 1;
            } catch (NumberFormatException ignored) {
                // Last token isn't a number, so treat the whole remainder as the item name.
            }
        }

        String rawName = String.join(" ", Arrays.copyOfRange(args, 3, itemEnd));
        Material material = parseMaterial(rawName);

        if (material == null) {
            sender.sendMessage(colorize("&cInvalid item: &e" + rawName));
            return true;
        }
        if (material == Material.AIR) {
            sender.sendMessage(colorize("&cYou cannot limit AIR!"));
            return true;
        }

        int maxQuantity = parsedQuantity != null ? parsedQuantity : 0;
        if (maxQuantity < 0) {
            sender.sendMessage(colorize("&cQuantity cannot be negative!"));
            return true;
        }
        if (maxQuantity > 2304) { // 36 stacks (full inventory)
            sender.sendMessage(colorize("&cQuantity cannot exceed 2304 (36 stacks)!"));
            return true;
        }

        itemLimitManager.addGroupItem(groupName, material, maxQuantity);

        String item = formatMaterialName(material);
        String amount = maxQuantity == 0 ? "&cnone &7(banned)" : "up to &6" + maxQuantity;
        sender.sendMessage(colorize("&aSet &e" + groupName + " &ato &e" + item + "&a: &7" + amount + "&7."));

        Integer defaultLimit = itemLimitManager.getLimit(material);
        if (defaultLimit == null) {
            sender.sendMessage(colorize("&7" + item + " has no default limit, so only &e" + groupName
                    + " &7players are held to this. Everyone else can carry any amount."));
        } else if (maxQuantity > defaultLimit) {
            sender.sendMessage(colorize("&7Everyone else is held to the default of &6" + defaultLimit
                    + "&7, so &e" + groupName + " &7gets more than them."));
        } else {
            sender.sendMessage(colorize("&eHeads up: &7the default is already &6" + defaultLimit
                    + "&7, and groups can only raise it, so this has no effect."));
        }

        return true;
    }

    private boolean handleGroupRemove(CommandSender sender, String[] args) {
        if (args.length < 4) {
            sender.sendMessage(colorize("&cUsage: /itemlimit group remove <group> <item>"));
            return true;
        }

        String groupName = requireGroup(sender, args[2]);
        if (groupName == null) return true;

        String rawName = String.join(" ", Arrays.copyOfRange(args, 3, args.length));
        Material material = parseMaterial(rawName);

        if (material == null) {
            sender.sendMessage(colorize("&cInvalid item: &e" + rawName));
            return true;
        }

        if (!itemLimitManager.removeGroupItem(groupName, material)) {
            sender.sendMessage(colorize("&e" + groupName + " &chas no entry for &e" + formatMaterialName(material) + "&c."));
            return true;
        }

        sender.sendMessage(colorize("&aRemoved &e" + formatMaterialName(material) + " &afrom group &e" + groupName + "&a."));
        return true;
    }

    private boolean handleGroupClear(CommandSender sender, String[] args) {
        if (args.length < 3) {
            sender.sendMessage(colorize("&cUsage: /itemlimit group clear <group>"));
            sender.sendMessage(colorize("&7Removes every item from the group but keeps the group. Use &e/itemlimit group delete &7to remove it."));
            return true;
        }

        String groupName = requireGroup(sender, args[2]);
        if (groupName == null) return true;

        int removed = itemLimitManager.clearGroupItems(groupName);
        if (removed == 0) {
            sender.sendMessage(colorize("&e" + groupName + " &7doesn't have any items."));
            return true;
        }

        sender.sendMessage(colorize("&aRemoved all &e" + removed + " &aitem" + (removed == 1 ? "" : "s")
                + " from &e" + groupName + "&a. The group itself still exists."));
        return true;
    }

    private boolean handleGroupList(CommandSender sender, String[] args) {
        // Old syntax was "group list <group>" - still show that group's items.
        if (args.length >= 3 && itemLimitManager.groupExists(args[2])) {
            return handleGroupInfo(sender, args);
        }

        Set<String> groups = itemLimitManager.getGroupNames();

        if (groups.isEmpty()) {
            sender.sendMessage(colorize("&eThere are no groups yet."));
            sender.sendMessage(colorize("&7Create one with &e/itemlimit group make <group>&7."));
            return true;
        }

        sender.sendMessage(colorize("&6&m----------&r &e&lItem Limit Groups &6&m----------"));
        for (String group : new TreeSet<>(groups)) {
            int itemCount = itemLimitManager.getGroupLimits(group).size();
            int online = onlineMembers(group).size();
            sender.sendMessage(colorize("&8• &e" + group + " &7- " + itemCount + " item" + (itemCount == 1 ? "" : "s")
                    + ", " + online + " online"));
        }
        sender.sendMessage(colorize("&7Details: &e/itemlimit group info <group>"));
        sender.sendMessage(colorize("&6&m---------------------------------------"));

        return true;
    }

    private boolean handleGroupInfo(CommandSender sender, String[] args) {
        if (args.length < 3) {
            sender.sendMessage(colorize("&cUsage: /itemlimit group info <group> [page]"));
            return true;
        }

        String groupName = requireGroup(sender, args[2]);
        if (groupName == null) return true;

        Map<Material, Integer> limits = itemLimitManager.getGroupLimits(groupName);

        int page = 1;
        int itemsPerPage = 10;
        if (args.length >= 4) {
            try {
                page = Integer.parseInt(args[3]);
            } catch (NumberFormatException e) {
                sender.sendMessage(colorize("&cInvalid page number!"));
                return true;
            }
        }

        List<Map.Entry<Material, Integer>> entries = new ArrayList<>(limits.entrySet());
        entries.sort(Map.Entry.comparingByKey(Comparator.comparing(Material::name)));

        int totalPages = Math.max(1, (int) Math.ceil((double) entries.size() / itemsPerPage));
        if (page < 1 || page > totalPages) {
            sender.sendMessage(colorize("&cInvalid page! Valid pages: 1-" + totalPages));
            return true;
        }

        sender.sendMessage(colorize("&6&m----------&r &e&lGroup: " + groupName + " &7(Page " + page + "/" + totalPages + ") &6&m----------"));
        sender.sendMessage(colorize("&7Permission: &e" + ItemLimitManager.groupPermission(groupName)));

        List<String> members = onlineMembers(groupName);
        if (members.isEmpty()) {
            sender.sendMessage(colorize("&7Online members: &8none"));
        } else {
            String shown = String.join(", ", members.subList(0, Math.min(members.size(), 10)));
            String extra = members.size() > 10 ? " &7(+" + (members.size() - 10) + " more)" : "";
            sender.sendMessage(colorize("&7Online members: &f" + shown + extra));
        }

        if (entries.isEmpty()) {
            sender.sendMessage("");
            sender.sendMessage(colorize("&eThis group has no items yet."));
            sender.sendMessage(colorize("&7Add one with &e/itemlimit group add " + groupName + " <item> [max]&7."));
        } else {
            sender.sendMessage("");
            int startIndex = (page - 1) * itemsPerPage;
            int endIndex = Math.min(startIndex + itemsPerPage, entries.size());
            for (int i = startIndex; i < endIndex; i++) {
                Map.Entry<Material, Integer> entry = entries.get(i);
                String itemName = formatMaterialName(entry.getKey());
                int limit = entry.getValue();
                String amount = limit == 0 ? "&cBANNED" : "Max: &6" + limit;
                sender.sendMessage(colorize("&8• &e" + itemName + " &7- " + amount + " &8(" + describeDefault(entry.getKey()) + "&8)"));
            }

            if (page < totalPages) {
                sender.sendMessage("");
                sender.sendMessage(colorize("&7Use &e/itemlimit group info " + groupName + " " + (page + 1) + " &7for the next page."));
            }
        }

        sender.sendMessage(colorize("&6&m---------------------------------------"));
        return true;
    }

    private boolean handleGroupCheck(CommandSender sender, String[] args) {
        if (args.length < 4) {
            sender.sendMessage(colorize("&cUsage: /itemlimit group check <group> <item>"));
            return true;
        }

        String groupName = requireGroup(sender, args[2]);
        if (groupName == null) return true;

        String rawName = String.join(" ", Arrays.copyOfRange(args, 3, args.length));
        Material material = parseMaterial(rawName);

        if (material == null) {
            sender.sendMessage(colorize("&cInvalid item: &e" + rawName));
            return true;
        }

        String item = formatMaterialName(material);
        Integer limit = itemLimitManager.getGroupLimits(groupName).get(material);
        if (limit == null) {
            sender.sendMessage(colorize("&e" + groupName + " &7has no entry for &e" + item + "&7 (" + describeDefault(material) + "&7)."));
        } else if (limit == 0) {
            sender.sendMessage(colorize("&e" + groupName + " &7players cannot have any &e" + item + "&7."));
        } else {
            sender.sendMessage(colorize("&e" + groupName + " &7players can have up to &6" + limit + " &e" + item + "&7 (" + describeDefault(material) + "&7)."));
        }

        return true;
    }

    /** "default: 16", "default: banned" or "no default limit", for showing next to a group's entry. */
    private String describeDefault(Material material) {
        Integer defaultLimit = itemLimitManager.getLimit(material);
        if (defaultLimit == null) return "&7no default limit";
        return defaultLimit == 0 ? "&7default: banned" : "&7default: " + defaultLimit;
    }

    private List<String> onlineMembers(String groupName) {
        String permission = ItemLimitManager.groupPermission(groupName);
        return Bukkit.getOnlinePlayers().stream()
                .filter(p -> p.hasPermission(permission))
                .map(Player::getName)
                .sorted(String.CASE_INSENSITIVE_ORDER)
                .toList();
    }

    private void sendGroupHelp(CommandSender sender) {
        sender.sendMessage(colorize("&6&m----------&r &e&lItem Limit Groups &6&m----------"));
        sender.sendMessage(colorize("&7Groups let some players (VIPs, staff...) have different limits than everyone else."));
        sender.sendMessage(colorize("&e/itemlimit group make <group> &7- Create a group"));
        sender.sendMessage(colorize("&e/itemlimit group add <group> <item> [max] &7- Set what the group can carry"));
        sender.sendMessage(colorize("&e/itemlimit group remove <group> <item> &7- Take an item out of the group"));
        sender.sendMessage(colorize("&e/itemlimit group list &7- List all groups"));
        sender.sendMessage(colorize("&e/itemlimit group info <group> [page] &7- Show a group's items and online members"));
        sender.sendMessage(colorize("&e/itemlimit group check <group> <item> &7- Check one item in a group"));
        sender.sendMessage(colorize("&e/itemlimit group clear <group> &7- Remove all items, keep the group"));
        sender.sendMessage(colorize("&e/itemlimit group delete <group> &7- Delete the group"));
        sender.sendMessage(colorize("&7Players join a group by having the permission &eitemlimiter.group.<group>&7."));
        sender.sendMessage(colorize("&7LuckPerms: &e/lp user <player> permission set itemlimiter.group.<group> true"));
        sender.sendMessage(colorize("&7In more than one group? The highest limit wins. Groups raise the default limit, never lower it."));
        sender.sendMessage(colorize("&7Shortcut: &e/itemgroup <...> &7works like &e/itemlimit group <...>"));
        sender.sendMessage(colorize("&6&m---------------------------------------"));
    }

    private void sendHelp(CommandSender sender) {
        sender.sendMessage(colorize("&6&m----------&r &e&lItem Limiter &6&m----------"));
        sender.sendMessage(colorize("&e/itemlimit add <item> [quantity] &7- Limit an item"));
        sender.sendMessage(colorize("  &8• &7No quantity = completely banned"));
        sender.sendMessage(colorize("  &8• &7Quantity 0 = completely banned"));
        sender.sendMessage(colorize("  &8• &7Quantity 1-2304 = max amount allowed"));
        sender.sendMessage(colorize("&e/itemlimit remove <item> &7- Remove item limit"));
        sender.sendMessage(colorize("&e/itemlimit list [page] &7- List all limited items"));
        sender.sendMessage(colorize("&e/itemlimit check <item> &7- Check if item is limited"));
        sender.sendMessage(colorize("&e/itemlimit clear &7- Clear all limited items"));
        sender.sendMessage(colorize("&e/itemlimit containers <on|off> &7- Toggle counting items inside bundles/shulker boxes"));
        sender.sendMessage(colorize("&e/itemlimit info <player> &7- Show a player's current counts of limited items"));
        sender.sendMessage(colorize("&e/itemlimit group &7- Give groups (VIP, etc) their own limits: make, add, list, info..."));
        sender.sendMessage(colorize("&e/itemlimit reload &7- Reload config.yml and limited-items.yml"));
        sender.sendMessage(colorize("&6&m---------------------------------------"));
    }

    /**
     * Resolves user-typed item names to a Material, accepting friendly forms
     * like "golden apple" or "golden-apple" in addition to "GOLDEN_APPLE".
     */
    private Material parseMaterial(String rawName) {
        String normalized = rawName.trim().replace(' ', '_').replace('-', '_').toUpperCase(Locale.ROOT);
        Material material = Material.matchMaterial(normalized);
        // Rejects legacy materials and non-items (WATER, CAVE_AIR, ...).
        return material != null && !material.isLegacy() && material.isItem() ? material : null;
    }

    private String formatMaterialName(Material material) {
        return ItemNameFormatter.format(material);
    }

    private String colorize(String message) {
        return ItemNameFormatter.colorize(message);
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        args = expandGroupShortcut(command, args);
        List<String> completions = new ArrayList<>();

        if (args.length == 1) {
            completions.addAll(SUB_COMMANDS);
        } else if (args[0].equalsIgnoreCase("group")) {
            completions.addAll(groupTabComplete(args));
        } else if (args.length == 2) {
            switch (args[0].toLowerCase(Locale.ROOT)) {
                case "add", "check" -> completions.addAll(ITEM_NAMES);
                case "remove" -> completions.addAll(itemLimitManager.getLimitedItemNames());
                case "list" -> {
                    int totalPages = (int) Math.ceil(itemLimitManager.getLimitedItemCount() / 10.0);
                    for (int i = 1; i <= Math.min(totalPages, 5); i++) {
                        completions.add(String.valueOf(i));
                    }
                }
                case "containers", "nested" -> completions.addAll(List.of("on", "off"));
                case "info" -> Bukkit.getOnlinePlayers().forEach(p -> completions.add(p.getName()));
                default -> { }
            }
        } else if (args.length == 3 && args[0].equalsIgnoreCase("add")) {
            completions.addAll(List.of("0", "1", "8", "16", "32", "64"));
        }

        String prefix = args[args.length - 1].toLowerCase(Locale.ROOT);
        return completions.stream()
                .filter(s -> s.toLowerCase(Locale.ROOT).startsWith(prefix))
                .toList();
    }

    private List<String> groupTabComplete(String[] args) {
        if (args.length == 2) {
            return GROUP_SUB_COMMANDS;
        }

        String sub = args[1].toLowerCase(Locale.ROOT);

        if (args.length == 3) {
            if (sub.equals("list")) {
                return new ArrayList<>(itemLimitManager.getGroupNames()); // old "list <group>" still works
            }
            return GROUP_NAME_SUB_COMMANDS.contains(sub)
                    ? new ArrayList<>(itemLimitManager.getGroupNames())
                    : List.of(); // "make" takes a brand new name, nothing to suggest
        }

        if (args.length == 4) {
            return switch (sub) {
                case "add", "check" -> ITEM_NAMES;
                case "remove" -> itemLimitManager.getGroupLimits(args[2]).keySet().stream()
                        .map(Material::name).sorted().toList();
                default -> List.of();
            };
        }

        if (args.length == 5 && sub.equals("add")) {
            return List.of("0", "1", "8", "16", "32", "64");
        }

        return List.of();
    }
}
