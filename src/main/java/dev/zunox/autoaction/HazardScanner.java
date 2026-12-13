package dev.zunox.autoaction;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Conservative client-side hazard scanner.
 *
 * Only examines chunks already loaded by the client. It warns about hazards;
 * it does not pretend to know terrain in unloaded chunks or move the player.
 */
public final class HazardScanner {
    private static int tickCounter;
    private static String lastWarning = "";

    private HazardScanner() {}

    public static void tick(Minecraft client) {
        if (!AutoActionModules.enabled("hazard_scan")) {
            lastWarning = "";
            return;
        }
        if (client.player == null || client.level == null) return;
        if (++tickCounter < 10) return;
        tickCounter = 0;

        String warning = scan(client.level, client.player.blockPosition());
        if (!warning.equals(lastWarning)) {
            lastWarning = warning;
            if (!warning.isEmpty()) {
                client.player.displayClientMessage(Component.literal("AutoAction: " + warning), true);
            }
        }
    }

    static String scan(Level level, BlockPos origin) {
        String nearest = "";
        double nearestDistance = Double.MAX_VALUE;

        // Scan a compact volume around the player. Never request unloaded chunks.
        for (int x = -4; x <= 4; x++) {
            for (int y = -2; y <= 4; y++) {
                for (int z = -4; z <= 4; z++) {
                    BlockPos pos = origin.offset(x, y, z);
                    if (!level.hasChunkAt(pos)) continue;

                    BlockState state = level.getBlockState(pos);
                    String type = null;

                    if (state.is(Blocks.LAVA) || state.getFluidState().is(net.minecraft.tags.FluidTags.LAVA)) {
                        type = "Lava in der Nähe";
                    } else if (state.getBlock() instanceof FallingBlock
                            && level.hasChunkAt(pos.below())
                            && level.getBlockState(pos.below()).isAir()) {
                        type = state.is(Blocks.GRAVEL) ? "Fallender Kies" : "Fallender Block";
                    } else if ((state.is(Blocks.GRAVEL) || state.is(Blocks.SAND))
                            && y >= 2 && y <= 4) {
                        type = state.is(Blocks.GRAVEL) ? "Kies über dir" : "Sand über dir";
                    } else if (state.is(Blocks.FIRE) || state.is(Blocks.SOUL_FIRE)
                            || state.is(Blocks.MAGMA_BLOCK) || state.is(Blocks.CAMPFIRE)
                            || state.is(Blocks.SOUL_CAMPFIRE)) {
                        type = "Heißer Block / Feuer in der Nähe";
                    }

                    if (type != null) {
                        double distance = x * x + y * y + z * z;
                        if (distance < nearestDistance) {
                            nearestDistance = distance;
                            nearest = type;
                        }
                    }
                }
            }
        }
        return nearest;
    }
}
