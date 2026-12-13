package dev.zunox.autoaction;

import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.Set;

/** Selects the strongest available hotbar tool for the block under the crosshair. */
public final class AutoMineController {
    private static int originalSlot = -1;
    private static int selectedToolSlot = -1;
    private static int scanCooldown;
    private static final Set<String> ORE_IDS = Set.of(
            "minecraft:coal_ore", "minecraft:deepslate_coal_ore",
            "minecraft:iron_ore", "minecraft:deepslate_iron_ore",
            "minecraft:copper_ore", "minecraft:deepslate_copper_ore",
            "minecraft:gold_ore", "minecraft:deepslate_gold_ore",
            "minecraft:redstone_ore", "minecraft:deepslate_redstone_ore",
            "minecraft:lapis_ore", "minecraft:deepslate_lapis_ore",
            "minecraft:diamond_ore", "minecraft:deepslate_diamond_ore",
            "minecraft:emerald_ore", "minecraft:deepslate_emerald_ore",
            "minecraft:nether_quartz_ore", "minecraft:nether_gold_ore",
            "minecraft:ancient_debris"
    );

    private AutoMineController() {}

    /** True only for blocks explicitly supported by AutoMine. */
    public static boolean isSupportedOre(BlockState state) {
        if (state == null || state.isAir() || !state.getFluidState().isEmpty()) return false;
        String id = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
        return ORE_IDS.contains(id);
    }

    public static void tick(Minecraft client) {
        if (client.player == null || client.level == null
                || !AutoActionModules.enabled("auto_mine")
                || HazardScanner.shouldPauseMining()
                || PlayerProximityMonitor.shouldPauseAutomation()) {
            restoreIfNeeded(client);
            return;
        }

        if (!(client.hitResult instanceof BlockHitResult hit)) {
            if (scanCooldown-- <= 0) {
                scanCooldown = 5;
                acquireVisibleOreTarget(client);
            }
            return;
        }
        scanCooldown = 0;
        BlockState target = client.level.getBlockState(hit.getBlockPos());
        String targetId = BuiltInRegistries.BLOCK.getKey(target.getBlock()).toString();
        if (!isSupportedOre(target)) {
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


    /**
     * Acquires a nearby, directly visible ore when the player is not already
     * looking at a block. It never rotates through walls or targets entities.
     */
    private static void acquireVisibleOreTarget(Minecraft client) {
        BlockPos origin = client.player.blockPosition();
        BlockPos best = null;
        double bestDistance = Double.MAX_VALUE;
        for (int x = -6; x <= 6; x++) {
            for (int y = -4; y <= 4; y++) {
                for (int z = -6; z <= 6; z++) {
                    BlockPos candidate = origin.offset(x, y, z);
                    if (!client.level.hasChunkAt(candidate)) continue;
                    BlockState state = client.level.getBlockState(candidate);
                    String id = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
                    if (!ORE_IDS.contains(id) || state.isAir() || !state.getFluidState().isEmpty()) continue;
                    double distance = client.player.distanceToSqr(Vec3.atCenterOf(candidate));
                    if (distance >= bestDistance) continue;
                    Vec3 eye = client.player.getEyePosition();
                    Vec3 center = Vec3.atCenterOf(candidate);
                    var trace = client.level.clip(new ClipContext(
                            eye, center, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, client.player));
                    if (!(trace instanceof BlockHitResult blockHit)
                            || !blockHit.getBlockPos().equals(candidate)) continue;
                    if (hasAdjacentHazard(client, candidate)) continue;
                    best = candidate;
                    bestDistance = distance;
                }
            }
        }
        if (best == null) return;

        Vec3 delta = Vec3.atCenterOf(best).subtract(client.player.getEyePosition());
        double horizontal = Math.sqrt(delta.x * delta.x + delta.z * delta.z);
        float yaw = (float) (Math.toDegrees(Math.atan2(delta.z, delta.x)) - 90.0);
        float pitch = (float) -Math.toDegrees(Math.atan2(delta.y, horizontal));
        client.player.setYRot(yaw);
        client.player.setXRot(pitch);
    }

    private static boolean hasAdjacentHazard(Minecraft client, BlockPos pos) {
        for (BlockPos adjacent : BlockPos.betweenClosed(pos.offset(-1, -1, -1), pos.offset(1, 1, 1))) {
            if (!client.level.hasChunkAt(adjacent)) return true;
            BlockState state = client.level.getBlockState(adjacent);
            if (state.is(net.minecraft.world.level.block.Blocks.LAVA)
                    || state.is(net.minecraft.world.level.block.Blocks.FIRE)
                    || state.is(net.minecraft.world.level.block.Blocks.SOUL_FIRE)
                    || state.is(net.minecraft.world.level.block.Blocks.MAGMA_BLOCK)) return true;
        }
        return false;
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
        scanCooldown = 0;
    }
}
