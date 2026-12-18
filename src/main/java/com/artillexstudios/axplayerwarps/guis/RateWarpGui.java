package com.artillexstudios.axplayerwarps.guis;

import com.artillexstudios.axapi.config.Config;
import com.artillexstudios.axapi.libs.boostedyaml.block.implementation.Section;
import com.artillexstudios.axapi.libs.boostedyaml.settings.dumper.DumperSettings;
import com.artillexstudios.axapi.libs.boostedyaml.settings.general.GeneralSettings;
import com.artillexstudios.axapi.libs.boostedyaml.settings.loader.LoaderSettings;
import com.artillexstudios.axapi.libs.boostedyaml.settings.updater.UpdaterSettings;
import com.artillexstudios.axapi.utils.NumberUtils;
import net.kyori.adventure.text.Component;
import com.artillexstudios.axguiframework.GuiFrame;
import com.artillexstudios.axguiframework.actions.GuiActions;
import com.artillexstudios.axguiframework.libs.gui.guis.Gui;
import com.artillexstudios.axguiframework.replacements.Replacements;
import com.artillexstudios.axplayerwarps.AxPlayerWarps;
import com.artillexstudios.axplayerwarps.input.InputManager;
import com.artillexstudios.axplayerwarps.utils.FoliaScheduler;
import com.artillexstudios.axplayerwarps.user.Users;
import com.artillexstudios.axplayerwarps.user.WarpUser;
import com.artillexstudios.axplayerwarps.warps.Warp;
import org.bukkit.entity.Player;

import java.io.File;
import java.util.List;
import java.util.Map;

import static com.artillexstudios.axplayerwarps.AxPlayerWarps.MESSAGEUTILS;

public class RateWarpGui extends GuiFrame<Gui> {
    private static final Config GUI = new Config(new File(AxPlayerWarps.getInstance().getDataFolder(), "guis/rate-warp.yml"),
            AxPlayerWarps.getInstance().getResource("guis/rate-warp.yml"),
            GeneralSettings.builder().setUseDefaults(false).build(),
            LoaderSettings.builder().build(),
            DumperSettings.DEFAULT,
            UpdaterSettings.builder().build()
    );

    private final Warp warp;
    private final WarpUser user;

    public RateWarpGui(Player player, Warp warp) {
        super(GUI.getInt("auto-update-ticks", -1), GUI, player);
        this.user = Users.get(player);
        this.warp = warp;
        this.gui = Gui.gui()
            .disableAllInteractions()
            .title(Component.empty())
            .rows(GUI.getInt("rows", 5))
            .create();

        addReplacement(new Replacements("%warp%", warp.getName()));
        addPlaceholderParameter(warp);

        setGui(gui, () -> parseComponent(GUI.getString("title", "")));
        user.addGui(this);
    }

    public static boolean reload() {
        return GUI.reload();
    }

    public void open() {
        Section favorite = section.getSection("favorite");
        if (favorite != null) {
            List<String> slots = section.getStringList("favorite.slot");
            List<Integer> slotOverrides = getSlots(slots.isEmpty() ? List.of(section.getString("favorite.slot", "")) : slots);

            boolean isFavorite = user.getFavorites().contains(warp);
            createItem("favorite." + (isFavorite ? "favorite" : "not-favorite"), event -> {
                GuiActions.run(player, this, event, section.getStringList("favorite.actions"));
                AxPlayerWarps.getThreadedQueue().submit(() -> {
                    if (isFavorite) {
                        AxPlayerWarps.getDatabase().removeFromFavorites(player, warp);
                    } else {
                        AxPlayerWarps.getDatabase().addToFavorites(player, warp);
                    }
                    FoliaScheduler.run(player, () -> {
                        MESSAGEUTILS.sendLang(player, isFavorite ? "favorite.remove" : "favorite.add", Map.of("%warp%", warp.getName()));
                        open();
                    });
                });
            }, slotOverrides);
        }

        createItem("teleport", event -> {
            GuiActions.run(player, this, event, section.getStringList("teleport.actions"));
            warp.teleportPlayer(player);
        });

        createItem("rate", event -> {
            GuiActions.run(player, this, event, section.getStringList("rate.actions"));
            if (event.isRightClick()) {
                AxPlayerWarps.getThreadedQueue().submit(() -> {
                    AxPlayerWarps.getDatabase().removeRating(player, warp);
                    FoliaScheduler.run(player, () -> {
                        MESSAGEUTILS.sendLang(player, "rate.remove");
                        open();
                    });
                });
            }
            if (event.isLeftClick()) {
                InputManager.getInput(player, "rate", result -> {
                    if (!NumberUtils.isInt(result)) {
                        MESSAGEUTILS.sendLang(player, "errors.not-a-number");
                    } else {
                        int i = Math.clamp(Integer.parseInt(result), 1, 5);
                        AxPlayerWarps.getThreadedQueue().submit(() -> {
                            AxPlayerWarps.getDatabase().setRating(player, warp, i);
                            FoliaScheduler.run(player, () -> {
                                MESSAGEUTILS.sendLang(player, "rate.add", Map.of("%rating%", "" + i));
                                open();
                            });
                        });
                        return;
                    }
                    open();
                });
            }
        });

        gui.update();
        gui.open(player);
    }
}
