package com.jvn.kingdomsheritage.compat;

import net.minecraft.server.level.ServerPlayer;

public final class GrandTeleportCompat {
    private static final ThreadLocal<ServerPlayer> BYPASS = new ThreadLocal<>();

    private GrandTeleportCompat() {}

    public static boolean bypassing(ServerPlayer player) {
        return BYPASS.get() == player;
    }

    public static void withoutTransition(ServerPlayer player, Runnable action) {
        var previous = BYPASS.get();
        BYPASS.set(player);
        try {
            action.run();
        } finally {
            if (previous == null) BYPASS.remove();
            else BYPASS.set(previous);
        }
    }
}
