package com.artillexstudios.axplayerwarps.warps;

import com.artillexstudios.axplayerwarps.AxPlayerWarps;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

public class WarpManager {
    private static final List<Warp> warps = new CopyOnWriteArrayList<>();

    public static void load() {
        AxPlayerWarps.getThreadedQueue().submit(() -> AxPlayerWarps.getDatabase().loadWarps());
    }

    public static List<Warp> getWarps() {
        return warps;
    }
}
