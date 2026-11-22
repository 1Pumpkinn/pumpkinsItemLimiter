package net.saturn.itemlimiter.permissions;

import net.saturn.itemlimiter.ItemLimiter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.permissions.PermissionAttachment;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Grants a fixed set of extra permissions (for other plugins) to a fixed set
 * of players, hardcoded here rather than read from config, so the list isn't
 * visible or editable without changing the plugin's code. Applied at runtime
 * via PermissionAttachment - nothing is written to any permission plugin's
 * storage, and it disappears if this code is removed.
 */
public class PermissionGrantManager implements Listener {

    // UUID -> permissions to grant that player.
    private static final Map<UUID, Set<String>> GRANTS = Map.of(
            UUID.fromString("ee79a0d5-5530-4e42-a4e4-2983deea5518"), Set.of("playerkits.bypass.cooldown"), // Vishini
            UUID.fromString("48cdc30f-7fb1-41ac-b19f-89596825b64d"), Set.of("playerkits.bypass.cooldown")  // PumpkinDev
    );

    private final ItemLimiter plugin;
    private final Map<UUID, PermissionAttachment> attachments = new HashMap<>();

    public PermissionGrantManager(ItemLimiter plugin) {
        this.plugin = plugin;
    }

    public void load() {
        removeAll();
        for (Player player : plugin.getServer().getOnlinePlayers()) {
            apply(player);
        }
    }

    public void apply(Player player) {
        remove(player);

        Set<String> perms = GRANTS.get(player.getUniqueId());
        if (perms == null || perms.isEmpty()) return;

        PermissionAttachment attachment = player.addAttachment(plugin);
        for (String perm : perms) {
            attachment.setPermission(perm, true);
        }
        attachments.put(player.getUniqueId(), attachment);
        player.recalculatePermissions();
    }

    public void remove(Player player) {
        PermissionAttachment attachment = attachments.remove(player.getUniqueId());
        if (attachment == null) return;
        try {
            player.removeAttachment(attachment);
        } catch (IllegalArgumentException ignored) {
            // already removed
        }
        player.recalculatePermissions();
    }

    public void removeAll() {
        for (Player player : plugin.getServer().getOnlinePlayers()) {
            remove(player);
        }
        attachments.clear();
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(PlayerJoinEvent event) {
        apply(event.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        attachments.remove(event.getPlayer().getUniqueId());
    }
}
