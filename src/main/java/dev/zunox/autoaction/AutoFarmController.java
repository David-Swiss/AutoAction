package dev.zunox.autoaction;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.Set;

/**
 * Harvests mature, directly visible vanilla crops and replants them when the
 * matching seed is already available in the hotbar.
 */
public final class AutoFarmController {
    private static final Set<String> CROPS = Set.of(
            "minecraft:wheat", "minecraft:carrots", "minecraft:potatoes",
            "minecraft:beetroots", "minecraft:nether_wart"
    );
    private static final Map<String, String> SEEDS = Map.of(
            "minecraft:wheat", "minecraft:wheat_seeds",
            "minecraft:carrots", "minecraft:carrot",
            "minecraft:potatoes", "minecraft:potato",
            "minecraft:beetroots", "minecraft:beetroot_seeds",
            "minecraft:nether_wart", "minecraft:nether_wart"
    );
    private static BlockPos target;
    private static BlockPos harvestedTarget;
    private static String harvestedCropId;
    private static BlockPos replantTarget;
    private static int originalSlot = -1;
    private static int seedSlot = -1;
    private static int replantTicks;

    private AutoFarmController() {}

    public static void tick(Minecraft client) {
        target = null;
        if (client.player == null || client.level == null) {
            reset(client);
            return;
        }
        if (!AutoActionModules.enabled("auto_farm")) {
            reset(client);
            return;
        }
        if ((client.gui.screen() != null && !(client.gui.screen() instanceof AutoActionScreen)) || PlayerProximityMonitor.shouldPauseAutomation()
                || HazardScanner.shouldPauseMining()) return;

        if (replantTarget != null) {
            if (!client.level.getBlockState(replantTarget).isAir()) {
                restoreSlot(client);
                clearReplant();
            } else if (replantTicks-- <= 0) {
                restoreSlot(client);
                clearReplant();
            } else {
                aimAtSoil(client, replantTarget.below());
                return;
            }
        }

        if (harvestedTarget != null) {
            BlockState harvestedState = client.level.getBlockState(harvestedTarget);
            if (harvestedState.isAir()) {
                String seedId = SEEDS.get(harvestedCropId);
                BlockPos soil = harvestedTarget.below();
                BlockState soilState = client.level.getBlockState(soil);
                boolean validSoil = "minecraft:nether_wart".equals(harvestedCropId)
                        ? soilState.is(Blocks.SOUL_SAND)
                        : soilState.is(Blocks.FARMLAND);
                int availableSeedSlot = findSeedSlot(client, seedId);
                if (validSoil && availableSeedSlot >= 0) {
                    originalSlot = client.player.getInventory().getSelectedSlot();
                    seedSlot = availableSeedSlot;
                    client.player.getInventory().setSelectedSlot(seedSlot);
                    replantTarget = harvestedTarget;
                    replantTicks = 40;
                    aimAtSoil(client, soil);
                    return;
                }
                harvestedTarget = null;
                harvestedCropId = null;
            } else if (!isMatureCrop(harvestedState)) {
                harvestedTarget = null;
                harvestedCropId = null;
            }
        }

        if (client.hitResult instanceof BlockHitResult hit
                && isMatureCrop(client.level.getBlockState(hit.getBlockPos()))) {
            target = hit.getBlockPos().immutable();
            return;
        }

        BlockPos origin = client.player.blockPosition();
        double bestDistance = Double.MAX_VALUE;
        for (int x = -6; x <= 6; x++) {
            for (int y = -3; y <= 3; y++) {
                for (int z = -6; z <= 6; z++) {
                    BlockPos candidate = origin.offset(x, y, z);
                    if (!client.level.hasChunkAt(candidate)) continue;
                    BlockState state = client.level.getBlockState(candidate);
                    if (!isMatureCrop(state)) continue;
                    double distance = client.player.distanceToSqr(Vec3.atCenterOf(candidate));
                    if (distance >= bestDistance) continue;

                    Vec3 eye = client.player.getEyePosition();
                    Vec3 center = Vec3.atCenterOf(candidate);
                    var trace = client.level.clip(new ClipContext(
                            eye, center, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, client.player));
                    if (!(trace instanceof BlockHitResult blockHit)
                            || !blockHit.getBlockPos().equals(candidate)) continue;

                    target = candidate.immutable();
                    bestDistance = distance;
                }
            }
        }

        if (target != null) {
            aimAtSoil(client, target);
        }
    }

    public static boolean shouldHarvest(Minecraft client) {
        if (target == null || client.player == null || client.level == null
                || !(client.hitResult instanceof BlockHitResult hit)) return false;
        if (!target.equals(hit.getBlockPos()) || !isMatureCrop(client.level.getBlockState(target))) return false;
        harvestedTarget = target.immutable();
        harvestedCropId = BuiltInRegistries.BLOCK.getKey(client.level.getBlockState(target).getBlock()).toString();
        return true;
    }

    public static boolean shouldReplant(Minecraft client) {
        if (replantTarget == null || client.player == null || client.level == null
                || !(client.hitResult instanceof BlockHitResult hit)) return false;
        return client.level.getBlockState(replantTarget).isAir()
                && hit.getBlockPos().equals(replantTarget.below());
    }

    private static int findSeedSlot(Minecraft client, String seedId) {
        if (seedId == null) return -1;
        for (int slot = 0; slot < 9; slot++) {
            ItemStack stack = client.player.getInventory().getItem(slot);
            if (!stack.isEmpty() && BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().equals(seedId)) {
                return slot;
            }
        }
        return -1;
    }

    private static void aimAtSoil(Minecraft client, BlockPos pos) {
        Vec3 delta = Vec3.atCenterOf(pos).subtract(client.player.getEyePosition());
        double horizontal = Math.sqrt(delta.x * delta.x + delta.z * delta.z);
        float yaw = (float) (Math.toDegrees(Math.atan2(delta.z, delta.x)) - 90.0);
        float pitch = (float) -Math.toDegrees(Math.atan2(delta.y, Math.max(horizontal, 0.001)));
        client.player.setYRot(yaw);
        client.player.setXRot(pitch);
    }

    private static boolean isMatureCrop(BlockState state) {
        String id = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
        if (!CROPS.contains(id)) return false;
        for (var value : state.getValues().toList()) {
            if (!"age".equals(value.property().getName())) continue;
            if (value.value() instanceof Integer age) {
                return age >= value.property().getPossibleValues().size() - 1;
            }
        }
        return false;
    }

    private static void restoreSlot(Minecraft client) {
        if (client.player != null && originalSlot >= 0 && originalSlot < 9) {
            client.player.getInventory().setSelectedSlot(originalSlot);
        }
        originalSlot = -1;
        seedSlot = -1;
    }

    private static void clearReplant() {
        replantTarget = null;
        replantTicks = 0;
    }

    private static void reset(Minecraft client) {
        restoreSlot(client);
        clearReplant();
        harvestedTarget = null;
        harvestedCropId = null;
    }
}
