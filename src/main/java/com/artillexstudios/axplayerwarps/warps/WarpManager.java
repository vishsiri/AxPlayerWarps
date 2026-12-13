package com.artillexstudios.axplayerwarps.warps;

import com.artillexstudios.axplayerwarps.AxPlayerWarps;

import java.util.ArrayList;

public class WarpManager extends WarpManagerApi {

    public static void load() {
        AxPlayerWarps.getThreadedQueue().submit(() -> AxPlayerWarps.getDatabase().loadWarps());
    }

    public static ArrayList<Warp> getWarps() {
        return warps;
    }
}
