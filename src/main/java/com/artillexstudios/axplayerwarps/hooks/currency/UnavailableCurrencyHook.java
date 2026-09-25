package com.artillexstudios.axplayerwarps.hooks.currency;

import org.jetbrains.annotations.NotNull;

import java.util.UUID;

public final class UnavailableCurrencyHook implements CurrencyHook {
    private final String name;

    public UnavailableCurrencyHook(String name) {
        this.name = name;
    }

    @Override
    public void setup() {
    }

    @Override
    public String getName() {
        return name;
    }

    @Override
    public String getDisplayName() {
        return "Unavailable currency (" + name + "): %price%";
    }

    @Override
    public boolean worksOffline() {
        return false;
    }

    @Override
    public boolean usesDouble() {
        return true;
    }

    @Override
    public boolean isPersistent() {
        return true;
    }

    @Override
    public double getBalance(@NotNull UUID player) {
        return 0;
    }

    @Override
    public void giveBalance(@NotNull UUID player, double amount) {
    }

    @Override
    public void takeBalance(@NotNull UUID player, double amount) {
    }

    @Override
    public boolean takeBalanceIfEnough(@NotNull UUID player, double amount) {
        return false;
    }
}
