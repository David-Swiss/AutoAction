package dev.zunox.autoaction;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Moves away from nearby players when AutoEscape is enabled.
 * It only uses ordinary movement input and never attacks, interacts, or logs out.
 */
public final class AutoEscapeController {
    private static final double DETECT_DISTANCE = 12.0;
    private static boolean wasEscaping;

    private AutoEscapeController() {}

    public static void tick(Minecraft client) {
        if (!AutoActionModules.enabled("auto_escape")
                || client.player == null || client.level == null
                || client.gui.screen() != null) {
            if (wasEscaping) releaseMovement(client);
            wasEscaping = false;
            return;
        }

        var player = client.player;
        net.minecraft.world.entity.player.Player nearest = null;
        double nearestDistance = DETECT_DISTANCE * DETECT_DISTANCE;
        for (var other : client.level.players()) {
            if (other == player) continue;
            double distance = player.distanceToSqr(other);
            if (distance < nearestDistance) {
                nearest = other;
                nearestDistance = distance;
            }
        }

        if (nearest == null) {
            if (wasEscaping) releaseMovement(client);
            wasEscaping = false;
            return;
        }

        Vec3 away = player.position().subtract(nearest.position());
        away = new Vec3(away.x, 0.0, away.z);
        if (away.lengthSqr() < 0.0001) {
            float fallbackYaw = player.getYRot() + 180.0F;
            double radians = Math.toRadians(fallbackYaw);
            away = new Vec3(-Math.sin(radians), 0.0, Math.cos(radians));
        } else {
            away = away.normalize();
        }

        // Prefer directly away, then try progressively wider turns if blocked.
        double[] turns = {0.0, -Math.PI / 4.0, Math.PI / 4.0,
                -Math.PI / 2.0, Math.PI / 2.0, -3.0 * Math.PI / 4.0,
                3.0 * Math.PI / 4.0, Math.PI};
        Vec3 chosen = null;
        for (double turn : turns) {
            double cos = Math.cos(turn);
            double sin = Math.sin(turn);
            Vec3 direction = new Vec3(
                    away.x * cos - away.z * sin,
                    0.0,
                    away.x * sin + away.z * cos
            );
            if (isSafeStep(client, direction)) {
                chosen = direction;
                break;
            }
        }

        if (chosen == null) {
            releaseMovement(client);
            wasEscaping = true;
            return;
        }

        float yaw = (float) (Math.toDegrees(Math.atan2(-chosen.x, chosen.z)));
        player.setYRot(yaw);
        player.setYHeadRot(yaw);
        player.setXRot(0.0F);

        client.options.keyUp.setDown(true);
        client.options.keyDown.setDown(false);
        client.options.keyLeft.setDown(false);
        client.options.keyRight.setDown(false);
        client.options.keyJump.setDown(false);
        client.options.keyShift.setDown(false);
        client.options.keyAttack.setDown(false);
        client.options.keyUse.setDown(false);
        wasEscaping = true;
    }

    private static boolean isSafeStep(Minecraft client, Vec3 direction) {
        var player = client.player;
        Vec3 next = player.position().add(direction.scale(1.35));
        BlockPos feet = BlockPos.containing(next.x, player.getY(), next.z);
        BlockPos head = feet.above();
        BlockPos floor = feet.below();
        if (!client.level.hasChunkAt(feet) || !client.level.hasChunkAt(head)
                || !client.level.hasChunkAt(floor)) return false;

        BlockState feetState = client.level.getBlockState(feet);
        BlockState headState = client.level.getBlockState(head);
        BlockState floorState = client.level.getBlockState(floor);
        if (isDanger(feetState) || isDanger(headState) || isDanger(floorState)) return false;
        if (!feetState.getCollisionShape(client.level, feet).isEmpty()
                || !headState.getCollisionShape(client.level, head).isEmpty()) return false;
        if (!feetState.getFluidState().isEmpty() || !headState.getFluidState().isEmpty()
                || !floorState.getFluidState().isEmpty()) return false;
        return !floorState.getCollisionShape(client.level, floor).isEmpty();
    }

    private static boolean isDanger(BlockState state) {
        return state.is(Blocks.LAVA) || state.is(Blocks.FIRE) || state.is(Blocks.SOUL_FIRE)
                || state.is(Blocks.CACTUS) || state.is(Blocks.MAGMA_BLOCK)
                || state.is(Blocks.CAMPFIRE) || state.is(Blocks.SOUL_CAMPFIRE);
    }

    private static void releaseMovement(Minecraft client) {
        if (client.player == null) return;
        client.options.keyUp.setDown(false);
        client.options.keyDown.setDown(false);
        client.options.keyLeft.setDown(false);
        client.options.keyRight.setDown(false);
    }
}
