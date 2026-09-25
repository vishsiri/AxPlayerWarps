package com.artillexstudios.axplayerwarps.utils;

import com.artillexstudios.axplayerwarps.AxPlayerWarps;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public final class FoliaScheduler {
    private FoliaScheduler() {
    }

    public static boolean run(Player player, Runnable runnable) {
        if (!player.isOnline()) {
            return false;
        }

        if (Bukkit.isOwnedByCurrentRegion(player)) {
            runnable.run();
            return true;
        }

        player.getScheduler().run(AxPlayerWarps.getInstance(), task -> runnable.run(), null);
        return true;
    }

    public static boolean runLater(Player player, Runnable runnable, long delayTicks) {
        if (!player.isOnline()) {
            return false;
        }

        player.getScheduler().runDelayed(AxPlayerWarps.getInstance(), task -> runnable.run(), null, Math.max(1L, delayTicks));
        return true;
    }

    public static void run(CommandSender sender, Runnable runnable) {
        if (sender instanceof Player player) {
            run(player, runnable);
            return;
        }
        if (Bukkit.isGlobalTickThread()) {
            runnable.run();
            return;
        }
        runGlobal(runnable);
    }

    public static void runGlobal(Runnable runnable) {
        Bukkit.getGlobalRegionScheduler().execute(AxPlayerWarps.getInstance(), runnable);
    }
}
