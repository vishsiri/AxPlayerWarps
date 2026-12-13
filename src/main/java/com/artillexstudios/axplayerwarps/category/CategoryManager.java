package com.artillexstudios.axplayerwarps.category;

import com.artillexstudios.axapi.libs.boostedyaml.block.implementation.Section;
import com.artillexstudios.axplayerwarps.AxPlayerWarps;
import com.artillexstudios.axplayerwarps.warps.Warp;
import com.artillexstudios.axplayerwarps.warps.WarpManager;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import static com.artillexstudios.axplayerwarps.AxPlayerWarps.CONFIG;

public class CategoryManager extends CategoryManagerApi {

    public static void reload() {
        AxPlayerWarps.getThreadedQueue().submit(() -> {
            if (CONFIG.getSection("categories") == null) {
                categories = Map.of();
                return;
            }
            LinkedHashMap<String, Category> loadedCategories = new LinkedHashMap<>();
            for (String raw : CONFIG.getSection("categories").getRoutesAsStrings(false)) {
                Section section = CONFIG.getSection("categories." + raw);

                String name = section.getString("name");
                int id = AxPlayerWarps.getDatabase().getCategoryId(raw);

                Category category = new Category(id, raw, name, section);
                loadedCategories.put(raw, category);
            }

            categories = Collections.unmodifiableMap(loadedCategories);

            for (Warp warp : WarpManager.getWarps()) {
                Category curr = warp.getCategory();
                if (curr == null) continue;
                Category nw = categories.get(curr.raw());
                warp.setCategory(nw);
            }
        });
    }

    public static LinkedHashMap<String, Category> getCategories() {
        // Preserve the legacy descriptor without exposing the published immutable map to mutation.
        return new LinkedHashMap<>(categories);
    }
}
