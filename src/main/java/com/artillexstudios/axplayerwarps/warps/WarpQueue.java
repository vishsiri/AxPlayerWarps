package com.artillexstudios.axplayerwarps.warps;

import com.artillexstudios.axplayerwarps.AxPlayerWarps;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import org.bukkit.entity.Player;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.Objects;

import static com.artillexstudios.axplayerwarps.AxPlayerWarps.CONFIG;
import static com.artillexstudios.axplayerwarps.AxPlayerWarps.MESSAGEUTILS;

public class WarpQueue {
    private static final ConcurrentMap<UUID, QueueEntry> queue = new ConcurrentHashMap<>();

    public static void start() {
        queue.clear();
    }

    public static void addToQueue(Player player, Warp warp) {
        cancel(player);

        UUID playerId = player.getUniqueId();
        TeleportData data = new TeleportData(warp, System.currentTimeMillis(), warp.getLocation().clone(), warp.getCurrency(), warp.getTeleportPrice());
        QueueEntry entry = new QueueEntry(data);
        queue.put(playerId, entry);

        ScheduledTask task = player.getScheduler().runAtFixedRate(
                AxPlayerWarps.getInstance(),
                scheduledTask -> tick(player, entry, scheduledTask),
                () -> queue.remove(playerId, entry),
                1L,
                20L
        );
        entry.task = task;
    }

    public static boolean isQueued(Player player) {
        return queue.containsKey(player.getUniqueId());
    }

    public static boolean cancel(Player player) {
        QueueEntry entry = queue.remove(player.getUniqueId());
        if (entry == null) {
            return false;
        }
        ScheduledTask task = entry.task;
        if (task != null) {
            task.cancel();
        }
        return true;
    }

    public static void clear() {
        for (QueueEntry entry : queue.values()) {
            ScheduledTask task = entry.task;
            if (task != null) {
                task.cancel();
            }
        }
        queue.clear();
    }

    private static void tick(Player player, QueueEntry entry, ScheduledTask task) {
        UUID playerId = player.getUniqueId();
        if (queue.get(playerId) != entry) {
            task.cancel();
            return;
        }

        TeleportData data = entry.data;
        Warp warp = data.warp();
        long delaySeconds = CONFIG.getLong("teleport-delay-seconds");
        long spentSeconds = (System.currentTimeMillis() - data.date()) / 1_000L;
        if (spentSeconds < delaySeconds) {
            MESSAGEUTILS.sendLang(player, "teleport.in", java.util.Map.of("%seconds%", String.valueOf(delaySeconds - spentSeconds)));
            return;
        }

        queue.remove(playerId, entry);
        task.cancel();
        if (!warp.getLocation().equals(data.location())
                || warp.getTeleportPrice() != data.teleportPrice()
                || !Objects.equals(warp.getCurrency(), data.currency())) {
            MESSAGEUTILS.sendLang(player, "errors.warp-changed");
            return;
        }

        warp.completeTeleportPlayer(player);
    }

    private static final class QueueEntry {
        private final TeleportData data;
        private volatile ScheduledTask task;

        private QueueEntry(TeleportData data) {
            this.data = data;
        }
    }
}
