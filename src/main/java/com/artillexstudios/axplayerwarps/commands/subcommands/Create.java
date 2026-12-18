package com.artillexstudios.axplayerwarps.commands.subcommands;

import com.artillexstudios.axapi.utils.Cooldown;
import com.artillexstudios.axintegrations.types.ProtectionIntegration;
import com.artillexstudios.axplayerwarps.AxPlayerWarps;
import com.artillexstudios.axplayerwarps.api.events.AxPlayerWarpsCreateEvent;
import com.artillexstudios.axplayerwarps.api.events.AxPlayerWarpsPreCreateEvent;
import com.artillexstudios.axplayerwarps.enums.Access;
import com.artillexstudios.axplayerwarps.hooks.HookManager;
import com.artillexstudios.axplayerwarps.hooks.currency.CurrencyHook;
import com.artillexstudios.axplayerwarps.user.Users;
import com.artillexstudios.axplayerwarps.user.WarpUser;
import com.artillexstudios.axplayerwarps.utils.FormatUtils;
import com.artillexstudios.axplayerwarps.utils.FoliaScheduler;
import com.artillexstudios.axplayerwarps.utils.SimpleRegex;
import com.artillexstudios.axplayerwarps.utils.WarpNameUtils;
import com.artillexstudios.axplayerwarps.warps.Warp;
import com.artillexstudios.axplayerwarps.warps.WarpManager;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import static com.artillexstudios.axplayerwarps.AxPlayerWarps.CONFIG;
import static com.artillexstudios.axplayerwarps.AxPlayerWarps.MESSAGEUTILS;

public enum Create {
    INSTANCE;

    private final Cooldown<Player> cooldown = Cooldown.create();
    private final Set<String> pendingCreations = ConcurrentHashMap.newKeySet();
    public void execute(Player sender, String warpName) {
        execute(sender, warpName, null);
    }

    public void execute(Player sender, String warpName, @Nullable OfflinePlayer setPlayer) {
        WarpUser user = Users.get(sender);
        long limit = user.getWarpLimit();
        long warps = WarpManager.getWarps(sender).size();
        if (limit <= warps) {
            MESSAGEUTILS.sendLang(sender, "errors.limit-reached",
                    Map.of("%current%", "" + warps, "%limit%", "" + limit));
            return;
        }

        Location warpLocation = sender.getLocation();
        if (SimpleRegex.matches(CONFIG.getStringList("disallowed-worlds"), warpLocation.getWorld().getName())) {
            MESSAGEUTILS.sendLang(sender, "errors.disallowed-world");
            return;
        }

        if (!ProtectionIntegration.hasPermission(sender, warpLocation, ProtectionIntegration.Permission.BREAK)) {
            MESSAGEUTILS.sendLang(sender, "errors.cannot-create-here");
            return;
        }

        switch (WarpNameUtils.isAllowed(warpName)) {
            case DISALLOWED -> {
                MESSAGEUTILS.sendLang(sender, "errors.disallowed-name-blacklisted");
                return;
            }
            case CONTAINS_SPACES -> {
                MESSAGEUTILS.sendLang(sender, "errors.disallowed-name-space");
                return;
            }
            case INVALID_LENGTH -> {
                MESSAGEUTILS.sendLang(sender, "errors.disallowed-name-length");
                return;
            }
        }

        Optional<Warp> warpOpt = WarpManager.getWarps().stream().filter(warp -> {
            boolean caseSensitive = CONFIG.getBoolean("warp-naming.case-sensitive", false);
            if (caseSensitive) return warp.getName().equals(warpName);
            else return warp.getName().equalsIgnoreCase(warpName);
        }).findAny();
        if (warpOpt.isPresent()) {
            MESSAGEUTILS.sendLang(sender, "errors.name-exists");
            return;
        }

        OfflinePlayer usedPlayer = setPlayer == null ? sender : setPlayer;
        Warp draft = new Warp(-1, System.currentTimeMillis(), null, warpName, warpLocation.clone(), warpLocation.getWorld().getName(), null, usedPlayer.getUniqueId(), usedPlayer.getName(), Access.PUBLIC, null, 0, 0, null);
        boolean creationPaid = CONFIG.getBoolean("warp-creation-cost.enabled", false);
        double configuredPrice = creationPaid ? CONFIG.getDouble("warp-creation-cost.price", 1000) : 0;
        AxPlayerWarpsPreCreateEvent event = new AxPlayerWarpsPreCreateEvent(sender, draft, configuredPrice);
        Bukkit.getPluginManager().callEvent(event);
        if (event.isCancelled()) return;
        double price = creationPaid ? event.getCreationPrice() : 0;
        if (!Double.isFinite(price) || price < 0) return;
        CurrencyHook currencyHook = null;
        if (creationPaid) {
            String currStr = CONFIG.getString("warp-creation-cost.currency", "Experience");
            currencyHook = HookManager.getCurrencyHook(currStr);
            if (currencyHook == null) {
                MESSAGEUTILS.sendLang(sender, "errors.currency-unavailable", Map.of("%currency%", currStr));
                return;
            }
            try {
                if (currencyHook.getBalance(sender.getUniqueId()) < price) {
                    MESSAGEUTILS.sendLang(sender, "errors.create-not-enough-currency",
                            Map.of("%price%", FormatUtils.formatCurrency(currencyHook, price)));
                    return;
                }
            } catch (Throwable error) {
                MESSAGEUTILS.sendLang(sender, "errors.currency-unavailable", Map.of("%currency%", currStr));
                return;
            }
            if (CONFIG.getBoolean("warp-creation-cost.confirm", true) && !cooldown.hasCooldown(sender)) {
                cooldown.addCooldown(sender, 10_000L);
                MESSAGEUTILS.sendLang(sender, "create.confirm",
                        Map.of("%price%", FormatUtils.formatCurrency(currencyHook, price)));
                return;
            }
        }

        beginCreate(sender, warpName, setPlayer, warpLocation.clone(), draft, currencyHook, price);
    }

    private void beginCreate(Player sender, String warpName, @Nullable OfflinePlayer setPlayer, Location warpLocation, Warp draft, @Nullable CurrencyHook currencyHook, double price) {
        String pendingKey = CONFIG.getBoolean("warp-naming.case-sensitive", false) ? warpName : warpName.toLowerCase(Locale.ROOT);
        if (!pendingCreations.add(pendingKey)) {
            MESSAGEUTILS.sendLang(sender, "errors.create-pending");
            return;
        }

        if (currencyHook == null || price <= 0) {
            persistWarp(sender, warpName, setPlayer, warpLocation, draft, null, 0, pendingKey);
            return;
        }

        currencyHook.takeBalanceIfEnoughAsync(sender.getUniqueId(), price).whenComplete((withdrawn, error) -> {
            boolean scheduled = FoliaScheduler.run(sender, () -> {
                    if (error != null || !Boolean.TRUE.equals(withdrawn)) {
                        pendingCreations.remove(pendingKey);
                        MESSAGEUTILS.sendLang(sender, "errors.create-not-enough-currency",
                                Map.of("%price%", FormatUtils.formatCurrency(currencyHook, price)));
                        return;
                    }
                    persistWarp(sender, warpName, setPlayer, warpLocation, draft, currencyHook, price, pendingKey);
            });
            if (!scheduled) {
                pendingCreations.remove(pendingKey);
                if (Boolean.TRUE.equals(withdrawn) && currencyHook.worksOffline()) {
                    FoliaScheduler.runGlobal(() -> currencyHook.giveBalance(sender.getUniqueId(), price));
                }
            }
        });
    }

    private void persistWarp(Player sender, String warpName, @Nullable OfflinePlayer setPlayer, Location warpLocation, Warp draft,
                             @Nullable CurrencyHook currencyHook, double price, String pendingKey) {
        AxPlayerWarps.getThreadedQueue().submit(() -> {
            OfflinePlayer usedPlayer = setPlayer == null ? sender : setPlayer;
            int id = AxPlayerWarps.getDatabase().createWarp(usedPlayer, warpLocation, warpName);
            if (id < 0) {
                pendingCreations.remove(pendingKey);
                boolean scheduled = FoliaScheduler.run(sender, () -> {
                    if (currencyHook != null && price > 0) {
                        currencyHook.giveBalance(sender.getUniqueId(), price);
                    }
                    MESSAGEUTILS.sendLang(sender, "errors.create-failed", Map.of("%price%", FormatUtils.formatCurrency(currencyHook, price)));
                });
                if (!scheduled && currencyHook != null && price > 0 && currencyHook.worksOffline()) {
                    FoliaScheduler.runGlobal(() -> currencyHook.giveBalance(sender.getUniqueId(), price));
                }
                return;
            }
            draft.setId(id);
            WarpManager.getWarps().add(draft);
            pendingCreations.remove(pendingKey);
            FoliaScheduler.run(sender, () -> {
                Bukkit.getPluginManager().callEvent(new AxPlayerWarpsCreateEvent(sender, draft, price));
                MESSAGEUTILS.sendLang(sender, "create.created", Map.of("%warp%", warpName, "%price%", FormatUtils.formatCurrency(currencyHook, price)));
            });
        });
    }
}
