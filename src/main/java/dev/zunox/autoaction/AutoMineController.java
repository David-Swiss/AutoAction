package dev.zunox.autoaction;

import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/** Selects the strongest available hotbar tool for the block under the crosshair. */
public final class AutoMineController {
    private static int originalSlot = -1;
    private static int selectedToolSlot = -1;

    private AutoMineController() {}

    public static void tick(Minecraft client) {
        if (client.player == null || client.level == null
                || !AutoActionModules.enabled("auto_mine")
                || HazardScanner.shouldPauseMining()
                || PlayerProximityMonitor.shouldPauseAutomation()
                || !(client.hitResult instanceof BlockHitResult hit)) {
            restoreIfNeeded(client);
            return;
        }

        BlockState target = client.level.getBlockState(hit.getBlockPos());
        if (target.isAir() || !target.getFluidState().isEmpty()) {
            restoreIfNeeded(client);
            return;
        }

        int bestSlot = -1;
        float bestSpeed = 1.0F;
        for (int slot = 0; slot < 9; slot++) {
            ItemStack stack = client.player.getInventory().getItem(slot);
            if (stack.isEmpty()) continue;
            float speed = stack.getDestroySpeed(target);
            if (stack.isCorrectToolForDrops(target)) speed += 1000.0F;
            if (speed > bestSpeed) {
                bestSpeed = speed;
                bestSlot = slot;
            }
        }

        if (bestSlot >= 0 && bestSlot != client.player.getInventory().getSelectedSlot()) {
            if (originalSlot < 0) originalSlot = client.player.getInventory().getSelectedSlot();
            client.player.getInventory().setSelectedSlot(bestSlot);
            selectedToolSlot = bestSlot;
        }
    }

    private static void restoreIfNeeded(Minecraft client) {
        if (client.player != null && originalSlot >= 0) {
            if (selectedToolSlot >= 0
                    && client.player.getInventory().getSelectedSlot() == selectedToolSlot) {
                client.player.getInventory().setSelectedSlot(originalSlot);
            }
        }
        originalSlot = -1;
        selectedToolSlot = -1;
    }
}
