package com.artillexstudios.axplayerwarps.warps;

import com.artillexstudios.axplayerwarps.utils.SnapshotArrayList;

import java.util.List;

/**
 * Keeps the fork's List-returning JVM descriptor available through static method resolution.
 * WarpManager declares the legacy covariant ArrayList return type for older callers.
 */
public abstract class WarpManagerApi {
    protected static final SnapshotArrayList<Warp> warps = new SnapshotArrayList<>();

    public static List<Warp> getWarps() {
        return warps;
    }
}
