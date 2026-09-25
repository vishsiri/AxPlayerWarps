package com.artillexstudios.axplayerwarps.hooks.currency;

import org.jetbrains.annotations.NotNull;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public interface CurrencyHook {
    Object[] WITHDRAW_LOCKS = createWithdrawalLocks();

    void setup();

    String getName();

    String getDisplayName();

    boolean worksOffline();

    boolean usesDouble();

    boolean isPersistent();

    double getBalance(@NotNull UUID player);

    void giveBalance(@NotNull UUID player, double amount);

    void takeBalance(@NotNull UUID player, double amount);

    default boolean takeBalanceIfEnough(@NotNull UUID player, double amount) {
        if (!Double.isFinite(amount) || amount < 0) {
            return false;
        }
        if (amount == 0) {
            return true;
        }

        Object lock = WITHDRAW_LOCKS[Math.floorMod(player.hashCode(), WITHDRAW_LOCKS.length)];
        synchronized (lock) {
            try {
                double before = getBalance(player);
                if (before + 0.00001D < amount) {
                    return false;
                }

                takeBalance(player, amount);
                double after = getBalance(player);
                return after <= before - amount + 0.00001D;
            } catch (Throwable ignored) {
                return false;
            }
        }
    }

    default CompletableFuture<Boolean> takeBalanceIfEnoughAsync(@NotNull UUID player, double amount) {
        return CompletableFuture.completedFuture(takeBalanceIfEnough(player, amount));
    }

    private static Object[] createWithdrawalLocks() {
        Object[] locks = new Object[64];
        for (int i = 0; i < locks.length; i++) {
            locks[i] = new Object();
        }
        return locks;
    }
}
