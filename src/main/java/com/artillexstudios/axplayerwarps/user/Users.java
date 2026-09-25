package com.artillexstudios.axplayerwarps.user;

import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

public class Users {
    private static final ConcurrentMap<Player, WarpUser> players = new ConcurrentHashMap<>();

    public static ConcurrentMap<Player, WarpUser> getPlayers() {
        return players;
    }

    @NotNull
    public static WarpUser get(Player player) {
        return players.computeIfAbsent(player, WarpUser::new);
    }

    @NotNull
    public static WarpUser create(Player player) {
        return players.computeIfAbsent(player, WarpUser::new);
    }
}
