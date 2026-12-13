package com.artillexstudios.axplayerwarps.category;

import java.util.Map;

/** Preserves the fork's Map-returning JVM descriptor alongside the legacy concrete return type. */
public abstract class CategoryManagerApi {
    protected static volatile Map<String, Category> categories = Map.of();

    public static Map<String, Category> getCategories() {
        return categories;
    }
}
