package dev.zunox.autoaction;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** Pauses automated movement/actions when another player gets very close. */
public final class PlayerProximityMonitor {
    private static final double PAUSE_DISTANCE = 12.0;
    private static int scanCooldown;
    private static boolean nearby;
    private static boolean warned;

    private PlayerProximityMonitor() {}

    public static void tick(Minecraft client) {
        if (!AutoActionModules.enabled("auto_escape") || client.player == null || client.level == null
                || client.gui.screen() != null) {
            nearby = false;
            scanCooldown = 0;
            warned = false;
            return;
        }
        if (scanCooldown > 0) {
            scanCooldown--;
            return;
        }
        scanCooldown = 5;
        nearby = false;
        for (var other : client.level.players()) {
            if (other == client.player) continue;
            if (client.player.distanceTo(other) <= PAUSE_DISTANCE) {
                nearby = true;
                break;
            }
        }
        if (nearby && !warned) {
            client.gui.hud.setOverlayMessage(
                    Component.literal("AutoAction: Spieler in der Nähe – Automatisierung pausiert."),
                    false
            );
            warned = true;
        } else if (!nearby) {
            warned = false;
        }
    }

    public static boolean shouldPauseAutomation() {
        return AutoActionModules.enabled("auto_escape") && nearby;
    }
}
