package com.artillexstudios.axplayerwarps.hooks.currency;

import com.artillexstudios.axapi.libs.boostedyaml.block.implementation.Section;
import com.artillexstudios.axplayerwarps.utils.FoliaScheduler;
import me.clip.placeholderapi.PlaceholderAPI;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.text.DecimalFormat;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

public class PlaceholderCurrencyHook implements CurrencyHook {
    private final String name;
    private final Section section;
    private final ConcurrentMap<UUID, CompletableFuture<Boolean>> pendingWithdrawals = new ConcurrentHashMap<>();
    private DecimalFormat df;

    public PlaceholderCurrencyHook(String name, Section section) {
        this.name = name;
        this.section = section;
    }

    @Override
    public void setup() {
        df = new DecimalFormat("#");
    }

    @Override
    public String getName() {
        return name;
    }

    @Override
    public String getDisplayName() {
        return section.getString("name", "---");
    }

    @Override
    public boolean worksOffline() {
        return section.getBoolean("works-offline", false);
    }

    @Override
    public boolean usesDouble() {
        return section.getBoolean("uses-double", false);
    }

    @Override
    public boolean isPersistent() {
        return false;
    }

    @Override
    public double getBalance(@NotNull UUID player) {
        final OfflinePlayer pl = Bukkit.getOfflinePlayer(player);
        final String placeholder = section.getString("settings.raw-placeholder");
        return Double.parseDouble(PlaceholderAPI.setPlaceholders(pl.getPlayer() == null ? pl : pl.getPlayer(), placeholder));
    }

    @Override
    public void giveBalance(@NotNull UUID player, double amount) {
        final OfflinePlayer pl = Bukkit.getOfflinePlayer(player);
        if (pl.getName() == null) return;
        final String placeholder = section.getString("settings.give-command")
                .replace("%amount%", parseNumber(amount))
                .replace("%player%", pl.getName());
        FoliaScheduler.runGlobal(() -> Bukkit.dispatchCommand(Bukkit.getConsoleSender(), placeholder));
    }

    @Override
    public void takeBalance(@NotNull UUID player, double amount) {
        final OfflinePlayer pl = Bukkit.getOfflinePlayer(player);
        if (pl.getName() == null) return;
        final String command = section.getString("settings.take-command")
                .replace("%amount%", parseNumber(amount))
                .replace("%player%", pl.getName());
        FoliaScheduler.runGlobal(() -> Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command));
    }

    @Override
    public CompletableFuture<Boolean> takeBalanceIfEnoughAsync(@NotNull UUID playerId, double amount) {
        if (!Double.isFinite(amount) || amount < 0) {
            return CompletableFuture.completedFuture(false);
        }
        if (amount == 0) {
            return CompletableFuture.completedFuture(true);
        }

        Player player = Bukkit.getPlayer(playerId);
        if (player == null) {
            return CompletableFuture.completedFuture(false);
        }

        CompletableFuture<Boolean> result = new CompletableFuture<>();
        if (pendingWithdrawals.putIfAbsent(playerId, result) != null) {
            return CompletableFuture.completedFuture(false);
        }
        result.whenComplete((ignored, error) -> pendingWithdrawals.remove(playerId, result));

        boolean scheduled = FoliaScheduler.run(player, () -> {
            double before;
            try {
                before = getBalance(playerId);
            } catch (Throwable error) {
                result.complete(false);
                return;
            }
            if (before + 0.00001D < amount) {
                result.complete(false);
                return;
            }

            OfflinePlayer offlinePlayer = Bukkit.getOfflinePlayer(playerId);
            if (offlinePlayer.getName() == null) {
                result.complete(false);
                return;
            }
            String command = section.getString("settings.take-command")
                    .replace("%amount%", parseNumber(amount))
                    .replace("%player%", offlinePlayer.getName());

            FoliaScheduler.runGlobal(() -> {
                boolean dispatched;
                try {
                    dispatched = Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command);
                } catch (Throwable error) {
                    result.complete(false);
                    return;
                }
                if (!dispatched) {
                    result.complete(false);
                    return;
                }
                if (!FoliaScheduler.runLater(player, () -> {
                    try {
                        double after = getBalance(playerId);
                        result.complete(after <= before - amount + 0.00001D);
                    } catch (Throwable error) {
                        result.complete(false);
                    }
                }, 5L)) {
                    result.complete(false);
                }
            });
        });
        if (!scheduled) {
            result.complete(false);
        }
        return result;
    }

    private String parseNumber(double amount) {
        return df.format(usesDouble() ? amount : Math.round(amount));
    }
}
