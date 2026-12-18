package com.artillexstudios.axplayerwarps.warps;

import com.artillexstudios.axapi.placeholders.PlaceholderHandler;
import com.artillexstudios.axapi.utils.Cooldown;
import com.artillexstudios.axapi.utils.PaperUtils;
import com.artillexstudios.axplayerwarps.AxPlayerWarps;
import com.artillexstudios.axplayerwarps.api.events.AxPlayerWarpsDeleteEvent;
import com.artillexstudios.axplayerwarps.api.events.AxPlayerWarpsPreTeleportEvent;
import com.artillexstudios.axplayerwarps.api.events.AxPlayerWarpsTeleportEvent;
import com.artillexstudios.axplayerwarps.category.Category;
import com.artillexstudios.axplayerwarps.database.impl.Base;
import com.artillexstudios.axplayerwarps.enums.Access;
import com.artillexstudios.axplayerwarps.enums.AccessList;
import com.artillexstudios.axplayerwarps.hooks.currency.CurrencyHook;
import com.artillexstudios.axplayerwarps.placeholders.WarpPlaceholders;
import com.artillexstudios.axplayerwarps.utils.DialogUtils;
import com.artillexstudios.axplayerwarps.utils.FoliaScheduler;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.lang.reflect.Array;
import java.lang.reflect.Method;

import static com.artillexstudios.axplayerwarps.AxPlayerWarps.CONFIG;
import static com.artillexstudios.axplayerwarps.AxPlayerWarps.MESSAGEUTILS;

public class Warp {
    private int id;
    private UUID owner;
    private String ownerName;
    private Location location;
    private String name;
    private @Nullable String description;
    private @Nullable Category category;
    private final long created;
    private Access access;
    private @Nullable CurrencyHook currency;
    private double teleportPrice;
    private volatile double earnedMoney;
    private final Object earnedMoneyLock = new Object();
    private Material icon;
    private volatile int favorites;
    private volatile Map<UUID, Integer> rating = new ConcurrentHashMap<>();
    private volatile int visits;
    private volatile Set<UUID> visitors = ConcurrentHashMap.newKeySet();
    private List<Base.AccessPlayer> whitelisted = Collections.synchronizedList(new ArrayList<>());
    private List<Base.AccessPlayer> blacklisted = Collections.synchronizedList(new ArrayList<>());
    private String worldName;
    private boolean warningZone;
    private @Nullable String warningReason;

    public Warp(int id, long created, @Nullable String description, String name,
                Location location, String worldName, @Nullable Category category,
                UUID owner, String ownerName, Access access, @Nullable CurrencyHook currency,
                double teleportPrice, double earnedMoney, @Nullable Material icon
    ) {
        this(id, created, description, name, location, worldName, category, owner, ownerName, access, currency, teleportPrice, earnedMoney, icon, false, null);
    }

    public Warp(int id, long created, @Nullable String description, String name,
                Location location, String worldName, @Nullable Category category,
                UUID owner, String ownerName, Access access, @Nullable CurrencyHook currency,
                double teleportPrice, double earnedMoney, @Nullable Material icon, boolean warningZone
    ) {
        this(id, created, description, name, location, worldName, category, owner, ownerName, access, currency, teleportPrice, earnedMoney, icon, warningZone, null);
    }

    public Warp(int id, long created, @Nullable String description, String name,
                Location location, String worldName, @Nullable Category category,
                UUID owner, String ownerName, Access access, @Nullable CurrencyHook currency,
                double teleportPrice, double earnedMoney, @Nullable Material icon, boolean warningZone, @Nullable String warningReason
    ) {
        location.setX(location.getBlockX());
        location.setY(location.getBlockY());
        location.setZ(location.getBlockZ());
        location.add(0.5, 0, 0.5);
        this.id = -1;
        this.created = created;
        this.description = description;
        this.name = name;
        this.location = location;
        this.worldName = worldName;
        this.category = category;
        this.owner = owner;
        this.ownerName = ownerName;
        this.access = access;
        this.currency = currency;
        this.teleportPrice = teleportPrice;
        this.earnedMoney = earnedMoney;
        this.icon = icon;
        this.warningZone = warningZone;
        this.warningReason = warningReason;

        if (id >= 0) setId(id);
    }

    public void setId(int id) {
        if (this.id >= 0 || id < 0) throw new IllegalStateException("Warp ID already assigned or invalid");
        this.id = id;
        AxPlayerWarps.getThreadedQueue().submit(() -> {
            favorites = AxPlayerWarps.getDatabase().getFavorites(this);
            rating = new ConcurrentHashMap<>(AxPlayerWarps.getDatabase().getAllRatings(this));
            visits = AxPlayerWarps.getDatabase().getVisits(this);
            Set<UUID> loadedVisitors = ConcurrentHashMap.newKeySet();
            loadedVisitors.addAll(AxPlayerWarps.getDatabase().getVisitors(this));
            visitors = loadedVisitors;
            whitelisted = Collections.synchronizedList(AxPlayerWarps.getDatabase().getAccessList(this, AccessList.WHITELIST));
            blacklisted = Collections.synchronizedList(AxPlayerWarps.getDatabase().getAccessList(this, AccessList.BLACKLIST));
        });
    }

    public void reload() {
        // reload category & other stuff
    }

    public int getId() {
        return id;
    }

    public UUID getOwner() {
        return owner;
    }

    public void setOwner(UUID owner) {
        this.owner = owner;
    }

    public Location getLocation() {
        return location;
    }

    public void setLocation(Location location) {
        this.location = location;
    }

    public String getName() {
        return name;
    }

    public boolean setName(String name) {
        if (AxPlayerWarps.getDatabase().warpExists(name)) return false;
        this.name = name;
        return true;
    }

    public String getDescription() {
        if (description == null) {
            return CONFIG.getString("warp-description.default", "");
        }
        return description;
    }

    @Nullable
    public String getRealDescription() {
        return description;
    }

    public void setDescription(@Nullable String description) {
        this.description = description;
    }

    public void setDescription(List<String> description) {
        String newDesc = String.join("\n", description);
        this.description = newDesc.isBlank() ? null : newDesc;
    }

    @Nullable
    public Category getCategory() {
        return category;
    }

    public void setCategory(@Nullable Category category) {
        this.category = category;
    }

    public long getCreated() {
        return created;
    }

    public Access getAccess() {
        return access;
    }

    public void setAccess(Access access) {
        this.access = access;
    }

    @Nullable
    public CurrencyHook getCurrency() {
        return currency;
    }

    public void setCurrency(@Nullable CurrencyHook currency) {
        this.currency = currency;
    }

    public double getTeleportPrice() {
        return teleportPrice;
    }

    public void setTeleportPrice(double teleportPrice) {
        this.teleportPrice = teleportPrice;
    }

    public double getEarnedMoney() {
        return earnedMoney;
    }

    public void setEarnedMoney(double earnedMoney) {
        this.earnedMoney = earnedMoney;
    }

    public Material getIcon() {
        if (icon == null) {
            return Material.matchMaterial(CONFIG.getString("default-material", "PLAYER_HEAD"));
        }
        return icon;
    }

    public void setIcon(Material icon) {
        this.icon = icon;
    }

    public String getOwnerName() {
        return ownerName;
    }

    public void setOwnerName(String ownerName) {
        this.ownerName = ownerName;
    }

    public int getFavorites() {
        return favorites;
    }

    public void setFavorites(int favorites) {
        this.favorites = favorites;
    }

    public Map<UUID, Integer> getAllRatings() {
        return rating;
    }

    public float getRating() {
        return (float) rating.values().stream().mapToDouble(Integer::doubleValue).average().orElse(0);
    }

    public int getRatingAmount() {
        return rating.size();
    }

    public void setRating(Map<UUID, Integer> rating) {
        this.rating = new ConcurrentHashMap<>(rating);
    }

    public int getVisits() {
        return visits;
    }

    public void setVisits(int visits) {
        this.visits = visits;
    }

    public Set<UUID> getVisitors() {
        return visitors;
    }

    public int getUniqueVisits() {
        return visitors.size();
    }

    public List<Base.AccessPlayer> getBlacklisted() {
        return blacklisted;
    }

    public List<Base.AccessPlayer> getWhitelisted() {
        return whitelisted;
    }

    public List<Base.AccessPlayer> getAccessList(AccessList al) {
        return al == AccessList.WHITELIST ? whitelisted : blacklisted;
    }

    public String getWorldName() {
        return worldName;
    }

    public boolean isPaid() {
        return currency != null && teleportPrice != 0;
    }

    public boolean isWarningZone() {
        return warningZone;
    }

    public boolean isAutoWarningZone() {
        if (!CONFIG.getBoolean("warning-zone.auto-detect-pvp.enabled", true)) {
            return false;
        }
        Boolean worldGuardPvp = worldGuardPvpState();
        if (worldGuardPvp != null) {
            return worldGuardPvp;
        }
        World world = location.getWorld();
        if (world == null) {
            world = Bukkit.getWorld(worldName);
        }
        return world != null && world.getPVP();
    }

    public boolean isEffectiveWarningZone() {
        return warningZone || isAutoWarningZone();
    }

    public void setWarningZone(boolean warningZone) {
        this.warningZone = warningZone;
    }

    @Nullable
    public String getRealWarningReason() {
        return warningReason;
    }

    public String getWarningReason() {
        if (warningReason == null || warningReason.isBlank()) {
            if (isAutoWarningZone()) {
                return AxPlayerWarps.LANG.getString("warning-zone.reason-pvp", "PvP is enabled at this location");
            }
            return AxPlayerWarps.LANG.getString("warning-zone.reason-default", "Dangerous area");
        }
        return warningReason;
    }

    public void setWarningReason(@Nullable String warningReason) {
        this.warningReason = warningReason == null || warningReason.isBlank() ? null : warningReason;
    }

    @Nullable
    private Boolean worldGuardPvpState() {
        if (!CONFIG.getBoolean("warning-zone.auto-detect-pvp.worldguard", true)) {
            return null;
        }
        if (Bukkit.getPluginManager().getPlugin("WorldGuard") == null) {
            return null;
        }

        try {
            Class<?> bukkitAdapterClass = Class.forName("com.sk89q.worldedit.bukkit.BukkitAdapter");
            Object worldEditLocation = bukkitAdapterClass.getMethod("adapt", Location.class).invoke(null, location);

            Class<?> worldGuardClass = Class.forName("com.sk89q.worldguard.WorldGuard");
            Object worldGuard = worldGuardClass.getMethod("getInstance").invoke(null);
            Object platform = worldGuardClass.getMethod("getPlatform").invoke(worldGuard);
            Object regionContainer = platform.getClass().getMethod("getRegionContainer").invoke(platform);
            Object regionQuery = regionContainer.getClass().getMethod("createQuery").invoke(regionContainer);

            Class<?> flagsClass = Class.forName("com.sk89q.worldguard.protection.flags.Flags");
            Object pvpFlag = flagsClass.getField("PVP").get(null);
            Class<?> stateFlagClass = Class.forName("com.sk89q.worldguard.protection.flags.StateFlag");
            Object stateFlags = Array.newInstance(stateFlagClass, 1);
            Array.set(stateFlags, 0, pvpFlag);

            Class<?> worldEditLocationClass = Class.forName("com.sk89q.worldedit.util.Location");
            Class<?> regionAssociableClass = Class.forName("com.sk89q.worldguard.protection.association.RegionAssociable");
            Method queryState = regionQuery.getClass().getMethod("queryState", worldEditLocationClass, regionAssociableClass, stateFlags.getClass());
            Object state = queryState.invoke(regionQuery, worldEditLocation, null, stateFlags);
            if (state == null) {
                return null;
            }

            return state.toString().equalsIgnoreCase("ALLOW");
        } catch (Throwable ignored) {
            return null;
        }
    }

    public CompletableFuture<Boolean> isDangerous() {
        if (isEffectiveWarningZone()) {
            return CompletableFuture.completedFuture(true);
        }

        if (!CONFIG.getBoolean("check-unsafe-warps", true)) {
            return CompletableFuture.completedFuture(false);
        }

        Location checkLocation = location.clone();
        CompletableFuture<Boolean> result = new CompletableFuture<>();
        PaperUtils.getChunkAtAsync(checkLocation).whenComplete((chunk, error) -> {
            if (error != null) {
                result.complete(true);
                return;
            }
            Bukkit.getRegionScheduler().execute(AxPlayerWarps.getInstance(), checkLocation, () -> {
                int x = checkLocation.getBlockX() & 15;
                int y = checkLocation.getBlockY();
                int z = checkLocation.getBlockZ() & 15;
                Block at = chunk.getBlock(x, y, z);
                Block under = at.getRelative(BlockFace.DOWN);
                Block above = at.getRelative(BlockFace.UP);
                result.complete(!at.getType().isAir() || !above.getType().isAir() || !under.getType().isSolid());
            });
        });
        return result;
    }

    private final Cooldown<Player> confirmUnsafe = Cooldown.create();
    private final Cooldown<Player> confirmPaid = Cooldown.create();
    public void teleportPlayer(Player player) {
        validateTeleport(player, false, bool -> {
            if (!bool) return;
            if (player.hasPermission("axplayerwarps.delay-bypass")) {
                completeTeleportPlayer(player);
                return;
            }
            FoliaScheduler.run(player, player::closeInventory);
            WarpQueue.addToQueue(player, this);
        });
    }

    public void validateTeleport(Player player, boolean noConfirm, Consumer<Boolean> response) {
        if (!location.isWorldLoaded()) {
            World world = Bukkit.getWorld(worldName);
            if (world == null) {
                MESSAGEUTILS.sendLang(player, "errors.invalid-world");
                response.accept(false);
                return;
            }
            location.setWorld(world);
        }

        if (player.hasPermission("axplayerwarps.admin.bypass")) {
            response.accept(true);
            return;
        }

        boolean isOwner = player.getUniqueId().equals(owner);
        if (!isOwner && isPaid()) {
            if (!canAffordTeleport(player)) {
                MESSAGEUTILS.sendLang(player, "errors.not-enough-balance");
                response.accept(false);
                return;
            }

            if (!confirmPaid.hasCooldown(player)) {
                confirmPaid.addCooldown(player, CONFIG.getLong("confirmation-milliseconds"));
                String price = currency.getDisplayName().replace("%price%", WarpPlaceholders.format(teleportPrice));
                if (!openPaidConfirm(player, price)) {
                    MESSAGEUTILS.sendLang(player, "confirm.paid", Map.of("%warp%", getName(), "%price%", price));
                }
                response.accept(false);
                return;
            }
        }

        isDangerous().whenComplete((dangerousResult, error) -> FoliaScheduler.run(player, () -> {
            boolean dangerous = error != null || Boolean.TRUE.equals(dangerousResult);
            if (!noConfirm) {
                if (dangerous && !confirmUnsafe.hasCooldown(player)) {
                    confirmUnsafe.addCooldown(player, CONFIG.getLong("confirmation-milliseconds"));
                    if (!openWarningConfirm(player)) {
                        MESSAGEUTILS.sendLang(player, "confirm.unsafe", Map.of("%warp%", getName(), "%reason%", getWarningReason()));
                    }
                    response.accept(false);
                    return;
                }

                // check whitelist/blacklist, check access state
                if (access == Access.PRIVATE && !isOwner) {
                    MESSAGEUTILS.sendLang(player, "errors.private", Map.of("%warp%", getName()));
                    response.accept(false);
                    return;
                }
            }

            if (matchesAccessList(blacklisted, player)) {
                MESSAGEUTILS.sendLang(player, "errors.blacklisted", Map.of("%warp%", getName()));
                response.accept(false);
                return;
            }

            if (access == Access.WHITELISTED && !isOwner && !matchesAccessList(whitelisted, player)) {
                MESSAGEUTILS.sendLang(player, "errors.whitelisted", Map.of("%warp%", getName()));
                response.accept(false);
                return;
            }

            // check balance
            if (!isOwner && isPaid() && !canAffordTeleport(player)) {
                MESSAGEUTILS.sendLang(player, "errors.not-enough-balance");
                response.accept(false);
                return;
            }

            response.accept(true);
        }));
    }

    private boolean openPaidConfirm(Player player, String price) {
        if (!CONFIG.getBoolean("dialogs.teleport-confirm.enabled", true)) {
            return false;
        }
        return DialogUtils.openConfirm(
                player,
                AxPlayerWarps.LANG.getString("dialogs.teleport-paid.title", "Paid Warp"),
                List.of(
                        AxPlayerWarps.LANG.getString("dialogs.teleport-paid.body.0", "Warp: %warp%").replace("%warp%", getName()),
                        AxPlayerWarps.LANG.getString("dialogs.teleport-paid.body.1", "Cost: %price%").replace("%price%", price)
                ),
                AxPlayerWarps.LANG.getString("dialogs.confirm", "Confirm"),
                AxPlayerWarps.LANG.getString("dialogs.cancel", "Cancel"),
                () -> teleportPlayer(player),
                () -> MESSAGEUTILS.sendLang(player, "confirm.paid", Map.of("%warp%", getName(), "%price%", price))
        );
    }

    private boolean openWarningConfirm(Player player) {
        if (!CONFIG.getBoolean("dialogs.teleport-confirm.enabled", true)) {
            return false;
        }
        return DialogUtils.openConfirm(
                player,
                AxPlayerWarps.LANG.getString("dialogs.teleport-warning.title", "Warning Zone"),
                List.of(
                        AxPlayerWarps.LANG.getString("dialogs.teleport-warning.body.0", "Warp: %warp%").replace("%warp%", getName()),
                        AxPlayerWarps.LANG.getString("dialogs.teleport-warning.body.1", "Reason: %reason%").replace("%reason%", getWarningReason())
                ),
                AxPlayerWarps.LANG.getString("dialogs.enter", "Enter"),
                AxPlayerWarps.LANG.getString("dialogs.cancel", "Cancel"),
                () -> teleportPlayer(player),
                () -> MESSAGEUTILS.sendLang(player, "confirm.unsafe", Map.of("%warp%", getName(), "%reason%", getWarningReason()))
        );
    }

    public void completeTeleportPlayer(Player player) {
        validateTeleport(player, true, bool -> {
            if (!bool) return;
            boolean isOwner = player.getUniqueId().equals(owner);
            CurrencyHook paymentCurrency = currency;
            boolean needsToPay = !isOwner && isPaid();
            AxPlayerWarpsPreTeleportEvent preTeleportEvent = new AxPlayerWarpsPreTeleportEvent(player, this, needsToPay ? teleportPrice : 0);
            Bukkit.getPluginManager().callEvent(preTeleportEvent);
            if (preTeleportEvent.isCancelled()) return;
            double paymentAmount = preTeleportEvent.getTeleportPrice();
            if (!Double.isFinite(paymentAmount) || paymentAmount < 0) return;
            player.closeInventory();
            if (needsToPay && paymentAmount > 0) {
                paymentCurrency.takeBalanceIfEnoughAsync(player.getUniqueId(), paymentAmount).whenComplete((withdrawn, error) -> {
                    boolean scheduled = FoliaScheduler.run(player, () -> {
                        if (error != null || !Boolean.TRUE.equals(withdrawn)) {
                            MESSAGEUTILS.sendLang(player, "errors.not-enough-balance");
                            confirmUnsafe.remove(player);
                            confirmPaid.remove(player);
                            return;
                        }
                        MESSAGEUTILS.sendLang(player, "money.take", Map.of("%price%",
                                paymentCurrency.getDisplayName().replace("%price%", WarpPlaceholders.format(paymentAmount))));
                        beginTeleport(player, isOwner, paymentCurrency, paymentAmount);
                    });
                    if (!scheduled && Boolean.TRUE.equals(withdrawn) && paymentCurrency.worksOffline()) {
                        FoliaScheduler.runGlobal(() -> paymentCurrency.giveBalance(player.getUniqueId(), paymentAmount));
                    }
                });
                return;
            }

            beginTeleport(player, isOwner, null, 0);
        });
    }

    private void beginTeleport(Player player, boolean isOwner, @Nullable CurrencyHook chargedCurrency, double chargedAmount) {
        confirmUnsafe.remove(player);
        confirmPaid.remove(player);
        player.teleportAsync(location.clone()).whenComplete((success, error) -> {
            Runnable completion = () -> finishTeleport(player, isOwner, chargedCurrency, chargedAmount, error == null && Boolean.TRUE.equals(success));
            if (!FoliaScheduler.run(player, completion)
                    && chargedCurrency != null
                    && chargedAmount > 0
                    && chargedCurrency.worksOffline()) {
                FoliaScheduler.runGlobal(() -> chargedCurrency.giveBalance(player.getUniqueId(), chargedAmount));
            }
        });
    }

    private void finishTeleport(Player player, boolean isOwner, @Nullable CurrencyHook chargedCurrency, double chargedAmount, boolean success) {
        if (!success) {
            if (chargedCurrency != null && chargedAmount > 0) {
                chargedCurrency.giveBalance(player.getUniqueId(), chargedAmount);
                MESSAGEUTILS.sendLang(player, "errors.teleport-failed-refunded", Map.of(
                        "%price%", chargedCurrency.getDisplayName().replace("%price%", WarpPlaceholders.format(chargedAmount))
                ));
            } else {
                MESSAGEUTILS.sendLang(player, "errors.teleport-failed");
            }
            return;
        }

        if (chargedCurrency != null && chargedAmount > 0) {
            synchronized (earnedMoneyLock) {
                earnedMoney += chargedAmount;
            }
            AxPlayerWarps.getThreadedQueue().submit(() -> AxPlayerWarps.getDatabase().updateWarp(this));
        }

        Bukkit.getPluginManager().callEvent(new AxPlayerWarpsTeleportEvent(player, this, chargedAmount));
        MESSAGEUTILS.sendLang(player, "teleport.success", Map.of("%warp%", getName()));

        for (String m : CONFIG.getStringList("teleport-commands")) {
            String command = PlaceholderHandler.parse(m.replace("%player%", player.getName()), this, player);
            FoliaScheduler.runGlobal(() -> Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command));
        }

        if (CONFIG.getBoolean("teleport-announcement.enabled", true)
                && (CONFIG.getBoolean("teleport-announcement.include-owner", false) || !isOwner)
                && (!CONFIG.getBoolean("teleport-announcement.only-warning-zone", false) || isEffectiveWarningZone())) {
            for (Player onlinePlayer : Bukkit.getOnlinePlayers()) {
                Map<String, String> replacements = Map.of(
                        "%player%", player.getName(),
                        "%warp%", getName(),
                        "%owner%", getOwnerName(),
                        "%reason%", getWarningReason()
                );
                FoliaScheduler.run(onlinePlayer, () -> MESSAGEUTILS.sendLang(onlinePlayer, "teleport.announcement", replacements));
            }
        }

        AxPlayerWarps.getThreadedQueue().submit(() -> {
            AxPlayerWarps.getDatabase().addVisit(player, this);
        });
    }

    public void delete() {
        Player player = Bukkit.getPlayer(owner);
        AxPlayerWarpsDeleteEvent event = new AxPlayerWarpsDeleteEvent(player, this);
        Bukkit.getPluginManager().callEvent(event);
        if (event.isCancelled()) return;
        CurrencyHook currencyHook = currency;
        double amount;
        synchronized (earnedMoneyLock) {
            if (earnedMoney > 0 && currencyHook != null && (player != null || currencyHook.worksOffline())) {
                amount = earnedMoney;
                earnedMoney = 0;
            } else {
                amount = 0;
            }
        }

        AxPlayerWarps.getThreadedQueue().submit(() -> {
            AxPlayerWarps.getDatabase().deleteWarp(this);
            Runnable payout = () -> {
                if (amount > 0) {
                    currencyHook.giveBalance(owner, amount);
                }

                if (player != null) {
                    if (amount > 0) {
                        MESSAGEUTILS.sendLang(player, "money.got", Map.of("%price%",
                                currencyHook.getDisplayName()
                                        .replace("%price%", WarpPlaceholders.format(amount))));
                    }
                    MESSAGEUTILS.sendLang(player, "delete.deleted", Map.of("%warp%", getName()));
                }
            };
            if (player == null) {
                FoliaScheduler.runGlobal(payout);
            } else {
                FoliaScheduler.run(player, payout);
            }
        });
    }

    public void withdrawMoney() {
        Player player = Bukkit.getPlayer(owner);
        if (player == null) {
            return;
        }

        CurrencyHook currencyHook = currency;
        double amount;
        synchronized (earnedMoneyLock) {
            if (earnedMoney <= 0 || currencyHook == null) {
                MESSAGEUTILS.sendLang(player, "errors.nothing-withdrawable");
                return;
            }

            amount = earnedMoney;
            earnedMoney = 0;
        }

        AxPlayerWarps.getThreadedQueue().submit(() -> {
            AxPlayerWarps.getDatabase().updateWarp(this);
            FoliaScheduler.run(player, () -> {
                currencyHook.giveBalance(owner, amount);
                MESSAGEUTILS.sendLang(player, "money.got", Map.of("%price%",
                        currencyHook.getDisplayName()
                                .replace("%price%", WarpPlaceholders.format(amount))));
            });
        });
    }

    private boolean matchesAccessPlayer(Base.AccessPlayer accessPlayer, Player player) {
        if (accessPlayer.player().getUniqueId() == null) {
            return accessPlayer.name() != null && accessPlayer.name().equalsIgnoreCase(player.getName());
        }

        return accessPlayer.player().getUniqueId().equals(player.getUniqueId());
    }

    private boolean matchesAccessList(List<Base.AccessPlayer> players, Player player) {
        synchronized (players) {
            return players.stream().anyMatch(accessPlayer -> matchesAccessPlayer(accessPlayer, player));
        }
    }

    private boolean canAffordTeleport(Player player) {
        CurrencyHook currencyHook = currency;
        if (currencyHook == null || !Double.isFinite(teleportPrice) || teleportPrice <= 0) {
            return false;
        }

        try {
            return currencyHook.getBalance(player.getUniqueId()) + 0.00001D >= teleportPrice;
        } catch (Throwable ignored) {
            return false;
        }
    }
}
