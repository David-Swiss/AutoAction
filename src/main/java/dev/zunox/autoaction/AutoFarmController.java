package dev.zunox.autoaction;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.Set;

/**
 * Harvests mature, directly visible vanilla crops.
 * Replanting and automatic storage are deliberately separate follow-up systems.
 */
public final class AutoFarmController {
    private static final Set<String> CROPS = Set.of(
            "minecraft:wheat", "minecraft:carrots", "minecraft:potatoes",
            "minecraft:beetroots", "minecraft:nether_wart"
    );
    private static BlockPos target;

    private AutoFarmController() {}

    public static void tick(Minecraft client) {
        target = null;
        if (!AutoActionModules.enabled("auto_farm") || client.player == null
                || client.level == null || client.gui.screen() != null
                || PlayerProximityMonitor.shouldPauseAutomation()
                || HazardScanner.shouldPauseMining()) return;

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
            Vec3 delta = Vec3.atCenterOf(target).subtract(client.player.getEyePosition());
            double horizontal = Math.sqrt(delta.x * delta.x + delta.z * delta.z);
            float yaw = (float) (Math.toDegrees(Math.atan2(delta.z, delta.x)) - 90.0);
            float pitch = (float) -Math.toDegrees(Math.atan2(delta.y, horizontal));
            client.player.setYRot(yaw);
            client.player.setXRot(pitch);
        }
    }

    public static boolean shouldHarvest(Minecraft client) {
        if (target == null || client.player == null || client.level == null
                || !(client.hitResult instanceof BlockHitResult hit)) return false;
        return target.equals(hit.getBlockPos())
                && isMatureCrop(client.level.getBlockState(target));
    }

    private static boolean isMatureCrop(BlockState state) {
        String id = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
        if (!CROPS.contains(id)) return false;
        for (var entry : state.getValues().entrySet()) {
            if (!"age".equals(entry.getKey().getName())) continue;
            if (entry.getValue() instanceof Integer age) {
                return age >= entry.getKey().getPossibleValues().size() - 1;
            }
        }
        return false;
    }
}
