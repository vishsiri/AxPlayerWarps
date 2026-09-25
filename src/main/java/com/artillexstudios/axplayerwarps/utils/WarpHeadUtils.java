package com.artillexstudios.axplayerwarps.utils;

import com.artillexstudios.axplayerwarps.warps.Warp;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.UUID;

public final class WarpHeadUtils {
    private WarpHeadUtils() {
    }

    public static ItemStack applyOwnerProfile(ItemStack item, Warp warp) {
        return applyProfile(item, warp.getOwner(), warp.getOwnerName());
    }

    public static ItemStack applyProfile(ItemStack item, UUID playerId, String playerName) {
        if (item.getType() != Material.PLAYER_HEAD || !(item.getItemMeta() instanceof SkullMeta meta)) {
            return item;
        }

        meta.setOwnerProfile(Bukkit.createPlayerProfile(playerId, playerName));
        item.setItemMeta(meta);
        return item;
    }
}
