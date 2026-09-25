package com.artillexstudios.axplayerwarps.hooks.currency;

import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.jetbrains.annotations.NotNull;

import java.util.UUID;

import static com.artillexstudios.axplayerwarps.AxPlayerWarps.CURRENCIES;

public class VaultHook implements CurrencyHook {
    private Economy econ = null;

    @Override
    public void setup() {
        final RegisteredServiceProvider<Economy> rsp = Bukkit.getServer().getServicesManager().getRegistration(Economy.class);
        if (rsp == null) return;

        econ = rsp.getProvider();
    }

    @Override
    public String getName() {
        return "Vault";
    }

    @Override
    public String getDisplayName() {
        return CURRENCIES.getString("currencies.Vault.name");
    }

    @Override
    public boolean worksOffline() {
        return true;
    }

    @Override
    public boolean usesDouble() {
        return true;
    }

    @Override
    public boolean isPersistent() {
        return false;
    }

    @Override
    public double getBalance(@NotNull UUID player) {
        return econ.getBalance(Bukkit.getOfflinePlayer(player));
    }

    @Override
    public void giveBalance(@NotNull UUID player, double amount) {
        econ.depositPlayer(Bukkit.getOfflinePlayer(player), amount);
    }

    @Override
    public void takeBalance(@NotNull UUID player, double amount) {
        econ.withdrawPlayer(Bukkit.getOfflinePlayer(player), amount);
    }

    @Override
    public boolean takeBalanceIfEnough(@NotNull UUID player, double amount) {
        if (!Double.isFinite(amount) || amount < 0) {
            return false;
        }
        if (amount == 0) {
            return true;
        }
        if (!econ.has(Bukkit.getOfflinePlayer(player), amount)) {
            return false;
        }
        return econ.withdrawPlayer(Bukkit.getOfflinePlayer(player), amount).transactionSuccess();
    }
}
