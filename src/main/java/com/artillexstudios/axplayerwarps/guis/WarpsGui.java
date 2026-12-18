package com.artillexstudios.axplayerwarps.guis;

import com.artillexstudios.axapi.config.Config;
import com.artillexstudios.axapi.libs.boostedyaml.settings.dumper.DumperSettings;
import com.artillexstudios.axapi.libs.boostedyaml.settings.general.GeneralSettings;
import com.artillexstudios.axapi.libs.boostedyaml.settings.loader.LoaderSettings;
import com.artillexstudios.axapi.libs.boostedyaml.settings.updater.UpdaterSettings;
import com.artillexstudios.axapi.utils.AsyncUtils;
import com.artillexstudios.axapi.utils.ItemBuilder;
import com.artillexstudios.axguiframework.PaginatedGuiFrame;
import com.artillexstudios.axguiframework.actions.GuiActions;
import com.artillexstudios.axguiframework.item.AxGuiItem;
import com.artillexstudios.axguiframework.libs.gui.guis.Gui;
import com.artillexstudios.axguiframework.replacements.Replacements;
import com.artillexstudios.axguiframework.utils.CooldownManager;
import com.artillexstudios.axplayerwarps.AxPlayerWarps;
import com.artillexstudios.axplayerwarps.category.Category;
import com.artillexstudios.axplayerwarps.guis.actions.BackAction;
import com.artillexstudios.axplayerwarps.guis.actions.CategoryAction;
import com.artillexstudios.axplayerwarps.input.InputManager;
import com.artillexstudios.axplayerwarps.sorting.WarpComparator;
import com.artillexstudios.axplayerwarps.utils.FoliaScheduler;
import com.artillexstudios.axplayerwarps.utils.WarpHeadUtils;
import com.artillexstudios.axplayerwarps.user.Users;
import com.artillexstudios.axplayerwarps.user.WarpUser;
import com.artillexstudios.axplayerwarps.warps.Warp;
import com.artillexstudios.axplayerwarps.warps.WarpManager;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

import static com.artillexstudios.axplayerwarps.AxPlayerWarps.CONFIG;
import static com.artillexstudios.axplayerwarps.AxPlayerWarps.LANG;
import static com.artillexstudios.axplayerwarps.AxPlayerWarps.MESSAGEUTILS;

public class WarpsGui extends PaginatedGuiFrame {
    private static final Config GUI = new Config(new File(AxPlayerWarps.getInstance().getDataFolder(), "guis/warps.yml"),
            AxPlayerWarps.getInstance().getResource("guis/warps.yml"),
            GeneralSettings.builder().setUseDefaults(false).build(),
            LoaderSettings.builder().build(),
            DumperSettings.DEFAULT,
            UpdaterSettings.builder().build()
    );

    private Category category = null;
    private String search = null;
    private final WarpUser user;

    public WarpsGui(Player player, Category category) {
        this(player, category, null);
    }

    public WarpsGui(Player player, Category category, @Nullable String search) {
        this(player);
        this.category = category;
        this.search = search;
    }

    public WarpsGui(Player player) {
        super(GUI.getInt("auto-update-ticks", -1), GUI, player);
        this.user = Users.get(player);

        gui = Gui.paginated()
                .disableAllInteractions()
                .title(Component.empty())
                .rows(GUI.getInt("rows", 5))
                .pageSize(GUI.getInt("page-size", 27))
                .create();

        addReplacement(new Replacements("%page%", () -> String.valueOf(gui.getCurrentPageNum())));
        addReplacement(new Replacements("%current_page%", () -> String.valueOf(gui.getCurrentPageNum())));
        addReplacement(new Replacements("%max_page%", () -> String.valueOf(Math.max(1, gui.getPagesNum()))));
        addReplacement(new Replacements("%pages%", () -> String.valueOf(Math.max(1, gui.getPagesNum()))));
        addReplacement(new Replacements("%category_selected%", () -> Optional.ofNullable(category).map(Category::formatted).orElse(LANG.getString("placeholders.no-category"))));
        addReplacement(new Replacements("%search%", () -> Optional.ofNullable(search).orElse(LANG.getString("placeholders.no-search"))));

        setGui(gui, () -> parseComponent(GUI.getString("title", "")));
        user.addGui(this);
    }

    public static boolean reload() {
        long cd = CONFIG.getLong("gui-refresh-cooldown-milliseconds", 50);
        CooldownManager.setCooldownMillis(cd);

        GuiActions.register(new CategoryAction());
        GuiActions.register(new BackAction());

        return GUI.reload();
    }

    public void open() {
        open(1);
    }

    public void open(int page) {
        createItem("search", event -> {
            GuiActions.run(player, this, event, section.getStringList("search.actions"));
            if (event.isShiftClick()) {
                search = null;
                MESSAGEUTILS.sendLang(player, "search.reset");
                open();
                return;
            }
            InputManager.getInput(player, "search", result -> {
                if (result.isBlank()) search = null;
                else search = result;
                if (search == null)
                    MESSAGEUTILS.sendLang(player, "search.reset");
                else
                    MESSAGEUTILS.sendLang(player, "search.show", Map.of("%search%", search));
                open();
            });
        });

        createItem("sorting", event -> {
            GuiActions.run(player, this, event, section.getStringList("sorting.actions"));
            if (event.isShiftClick()) {
                user.resetSorting();
            } else {
                if (event.isLeftClick()) user.changeSorting(1);
                if (event.isRightClick()) user.changeSorting(-1);
            }
            open(gui.getCurrentPageNum());
        });

        createItem("category", event -> {
            GuiActions.run(player, this, event, section.getStringList("category.actions"));
            if (event.isShiftClick()) {
                user.resetCategory();
                category = null;
                open(gui.getCurrentPageNum());
                return;
            }
            if (event.isLeftClick()) user.changeCategory(1);
            if (event.isRightClick()) user.changeCategory(-1);
            category = user.getCategory();
            open(gui.getCurrentPageNum());
        });

        loadWarps().thenRun(() -> {
            gui.open(player, page);
        });
    }

    public void update() {
        loadWarps().thenRun(() -> {
            gui.update();
        });
    }

    public CompletableFuture<Void> loadWarps() {
        CompletableFuture<Void> future = new CompletableFuture<>();
        boolean scheduled = FoliaScheduler.run(player, () -> {
            Location playerLocation = player.getLocation().clone();
            var sorting = user.getSorting();
            Category selectedCategory = category;
            String selectedSearch = search == null ? null : search.toLowerCase(Locale.ROOT);

            AsyncUtils.submit(() -> {
                List<Warp> filtered = WarpManager.getWarps().stream()
                        .filter(warp -> selectedCategory == null || Objects.equals(warp.getCategory(), selectedCategory))
                        .filter(warp -> selectedSearch == null
                                || warp.getName().toLowerCase(Locale.ROOT).contains(selectedSearch)
                                || warp.getOwnerName().toLowerCase(Locale.ROOT).contains(selectedSearch))
                        .sorted(new WarpComparator(sorting, playerLocation))
                        .toList();

                FoliaScheduler.run(player, () -> {
                    gui.clearPageItems();
                    for (Warp warp : filtered) {
                        gui.addItem(createWarpItem(warp));
                    }
                    updateTitle();
                    future.complete(null);
                });
            });
        });
        if (!scheduled) {
            future.cancel(false);
        }

        return future;
    }

    private AxGuiItem createWarpItem(Warp warp) {
        Material icon = warp.getIcon();
        ItemBuilder builder = ItemBuilder.create(new ItemStack(icon));
        builder.setName(parseText(GUI.getString("warp.name"), warp));

        String[] description = warp.getDescription().split("\n", CONFIG.getInt("warp-description.max-lines", 3));
        List<String> lore = new ArrayList<>();
        List<String> configuredLore = new ArrayList<>(GUI.getStringList("warp.lore"));
        for (int i = 0; i < configuredLore.size(); i++) {
            String line = configuredLore.get(i);
            if (!line.contains("%description%")) {
                lore.add(line);
                continue;
            }
            for (int j = description.length - 1; j >= 0; j--) {
                lore.add(i, line.replace("%description%", description[j]));
            }
        }
        builder.setLore(parseText(lore, warp));

        ItemStack item = WarpHeadUtils.applyOwnerProfile(builder.get(), warp);
        return new AxGuiItem(item, event -> {
            if (event.isLeftClick()) {
                warp.teleportPlayer(player);
            } else {
                new RateWarpGui(player, warp).open();
            }
        });
    }
}
