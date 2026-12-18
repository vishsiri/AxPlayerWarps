package com.artillexstudios.axplayerwarps.guis;

import com.artillexstudios.axapi.config.Config;
import com.artillexstudios.axapi.libs.boostedyaml.settings.dumper.DumperSettings;
import com.artillexstudios.axapi.libs.boostedyaml.settings.general.GeneralSettings;
import com.artillexstudios.axapi.libs.boostedyaml.settings.loader.LoaderSettings;
import com.artillexstudios.axapi.libs.boostedyaml.settings.updater.UpdaterSettings;
import com.artillexstudios.axapi.placeholders.PlaceholderHandler;
import com.artillexstudios.axapi.utils.ItemBuilder;
import com.artillexstudios.axguiframework.PaginatedGuiFrame;
import com.artillexstudios.axguiframework.actions.GuiActions;
import com.artillexstudios.axguiframework.item.AxGuiItem;
import com.artillexstudios.axguiframework.libs.gui.guis.Gui;
import com.artillexstudios.axguiframework.libs.gui.guis.PaginatedGui;
import com.artillexstudios.axguiframework.replacements.Replacements;
import com.artillexstudios.axplayerwarps.AxPlayerWarps;
import com.artillexstudios.axplayerwarps.database.impl.Base;
import com.artillexstudios.axplayerwarps.enums.AccessList;
import com.artillexstudios.axplayerwarps.input.InputManager;
import com.artillexstudios.axplayerwarps.utils.FoliaScheduler;
import com.artillexstudios.axplayerwarps.utils.WarpHeadUtils;
import com.artillexstudios.axplayerwarps.user.Users;
import com.artillexstudios.axplayerwarps.user.WarpUser;
import com.artillexstudios.axplayerwarps.warps.Warp;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static com.artillexstudios.axplayerwarps.AxPlayerWarps.MESSAGEUTILS;

public class BlacklistGui extends PaginatedGuiFrame {
    private static final Config GUI = new Config(new File(AxPlayerWarps.getInstance().getDataFolder(), "guis/blacklist.yml"),
            AxPlayerWarps.getInstance().getResource("guis/blacklist.yml"),
            GeneralSettings.builder().setUseDefaults(false).build(),
            LoaderSettings.builder().build(),
            DumperSettings.DEFAULT,
            UpdaterSettings.builder().build()
    );

    private final Warp warp;
    private final WarpUser user;
    private static final AccessList listType = AccessList.BLACKLIST;

    public BlacklistGui(Player player, Warp warp) {
        super(GUI.getInt("auto-update-ticks", -1), GUI, player);
        this.user = Users.get(player);
        this.warp = warp;

        gui = Gui.paginated()
                .disableAllInteractions()
                .title(Component.empty())
                .rows(GUI.getInt("rows", 5))
                .pageSize(GUI.getInt("page-size", 21))
                .create();

        addReplacement(new Replacements("%page%", () -> String.valueOf(gui.getCurrentPageNum())));
        addReplacement(new Replacements("%current_page%", () -> String.valueOf(gui.getCurrentPageNum())));
        addReplacement(new Replacements("%max_page%", () -> String.valueOf(Math.max(1, gui.getPagesNum()))));
        addReplacement(new Replacements("%pages%", () -> String.valueOf(Math.max(1, gui.getPagesNum()))));
        addReplacement(new Replacements("%warp%", warp.getName()));
        addPlaceholderParameter(warp);

        setGui(gui, () -> parseComponent(GUI.getString("title", "")));
        user.addGui(this);
    }

    public static boolean reload() {
        return GUI.reload();
    }

    public void open() {
        createItem("add", event -> {
            GuiActions.run(player, this, event, section.getStringList("add.actions"));
            if (event.isRightClick() && event.isShiftClick()) {
                AxPlayerWarps.getThreadedQueue().submit(() -> {
                    AxPlayerWarps.getDatabase().clearList(warp, listType);
                    FoliaScheduler.run(player, () -> {
                        MESSAGEUTILS.sendLang(player, listType.name().toLowerCase() + ".clear");
                        open();
                    });
                });
                return;
            }
            InputManager.getInput(player, "add-player", result -> {
                if (result.equalsIgnoreCase(player.getName())) {
                    MESSAGEUTILS.sendLang(player, "errors." + listType.name().toLowerCase() + "-self");
                    open();
                    return;
                }
                AxPlayerWarps.getThreadedQueue().submit(() -> {
                    UUID uuid = AxPlayerWarps.getDatabase().getUUIDFromName(result);
                    if (uuid != null) {
                        AxPlayerWarps.getDatabase().addToList(warp, listType, Bukkit.getOfflinePlayer(uuid));
                    }
                    FoliaScheduler.run(player, () -> {
                        if (uuid == null) {
                            MESSAGEUTILS.sendLang(player, "errors.player-not-found");
                        } else {
                            MESSAGEUTILS.sendLang(player, listType.name().toLowerCase() + ".add", Map.of("%player%", result));
                        }
                        open();
                    });
                });
            });
        });

        load().thenRun(() -> {
            updateTitle();
            gui.open(player);
        });
    }

    public void update() {
        load().thenRun(() -> {
            gui.update();
        });
    }

    public CompletableFuture<Void> load() {
        CompletableFuture<Void> future = new CompletableFuture<>();
        boolean scheduled = FoliaScheduler.run(player, () -> {
            gui.clearPageItems();
            for (Base.AccessPlayer accessPlayer : List.copyOf(warp.getAccessList(listType))) {
                ItemBuilder builder = ItemBuilder.create(section.getSection(listType.getRoute()));

                builder.setName(PlaceholderHandler.parse(GUI.getString(listType.getRoute() + ".name"), accessPlayer, player));
                List<String> lore = new ArrayList<>(GUI.getStringList(listType.getRoute() + ".lore"));
                lore.replaceAll(s -> {
                    return PlaceholderHandler.parse(s, accessPlayer, player);
                });
                builder.setLore(lore);

                var listedPlayerId = accessPlayer.player().getUniqueId();
                var item = WarpHeadUtils.applyProfile(builder.get(), listedPlayerId, accessPlayer.name());
                gui.addItem(new AxGuiItem(item, event -> {
                    AxPlayerWarps.getThreadedQueue().submit(() -> {
                        AxPlayerWarps.getDatabase().removeFromList(warp, listType, accessPlayer.player());
                        FoliaScheduler.run(player, () -> {
                            MESSAGEUTILS.sendLang(player, listType.name().toLowerCase() + ".remove", Map.of("%player%", accessPlayer.name()));
                            open();
                        });
                    });
                }));
            }
            future.complete(null);
        });
        if (!scheduled) {
            future.cancel(false);
        }

        return future;
    }
}
