package dev.zunox.autoaction;

import dev.zunox.autoaction.mixin.FishingHookAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.network.chat.Component;

/**
 * Simple automatic fishing loop. It only uses a fishing rod in the main hand.
 * It stops when the rod is no longer available and never changes inventory slots.
 */
public final class AutoFishingController {
    private static int useCooldown;
    private static boolean hadHook;
    private static boolean reeledThisCast;
    private static boolean warnedNoRod;

    private AutoFishingController() {}

    public static void tick(Minecraft client) {
        if (!AutoActionModules.enabled("auto_fishing") || AutoActionModules.enabled("auto_eat")
                || PlayerProximityMonitor.shouldPauseAutomation()) {
            reset(client);
            return;
        }
        if (client.player == null || client.level == null || client.gui.screen() != null && !(client.gui.screen() instanceof AutoActionScreen)) {
            client.options.keyUse.setDown(false);
            return;
        }

        ItemStack rod = client.player.getMainHandItem();
        if (rod.isEmpty() || !(rod.getItem() instanceof FishingRodItem)) {
            client.options.keyUse.setDown(false);
            if (!warnedNoRod) {
                client.gui.hud.setOverlayMessage(
                        Component.literal("AutoAction: AutoFishing pausiert – Angel in die Haupthand legen."),
                        false
                );
                warnedNoRod = true;
            }
            hadHook = false;
            reeledThisCast = false;
            return;
        }
        warnedNoRod = false;

        if (useCooldown > 0) useCooldown--;
        FishingHook hook = client.player.fishing;
        boolean tapUse = false;

        if (hook != null && hook.isAlive()) {
            hadHook = true;
            if (((FishingHookAccessor) hook).autoaction$isBiting() && !reeledThisCast && useCooldown == 0) {
                tapUse = true;
                reeledThisCast = true;
                useCooldown = 8;
            }
        } else {
            if (hadHook) {
                hadHook = false;
                reeledThisCast = false;
                useCooldown = Math.max(useCooldown, 10);
            } else if (useCooldown == 0) {
                // Cast initially and recast after each completed catch.
                tapUse = true;
                useCooldown = 20;
            }
        }

        // A one-tick pulse is important: holding use would not reel/cast reliably.
        client.options.keyUse.setDown(tapUse);
    }

    private static void reset(Minecraft client) {
        client.options.keyUse.setDown(false);
        useCooldown = 0;
        hadHook = false;
        reeledThisCast = false;
        warnedNoRod = false;
    }
}