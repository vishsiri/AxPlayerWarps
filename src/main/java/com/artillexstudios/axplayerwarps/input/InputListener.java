package com.artillexstudios.axplayerwarps.input;

import com.artillexstudios.axplayerwarps.utils.FoliaScheduler;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

import static com.artillexstudios.axplayerwarps.AxPlayerWarps.INPUT;

public class InputListener implements Listener {
    private static final Map<Player, Consumer<String>> inputPlayers = new ConcurrentHashMap<>();

    public static Map<Player, Consumer<String>> getInputPlayers() {
        return inputPlayers;
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        inputPlayers.remove(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncPlayerChatEvent event) {
        Consumer<String> consumer = inputPlayers.remove(event.getPlayer());
        if (consumer == null) return;
        event.setCancelled(true);
        if (INPUT.getStringList("chat-cancel-words").contains(event.getMessage())) {
            FoliaScheduler.run(event.getPlayer(), () -> consumer.accept(""));
            return;
        }
        FoliaScheduler.run(event.getPlayer(), () -> consumer.accept(event.getMessage()));
    }
}
