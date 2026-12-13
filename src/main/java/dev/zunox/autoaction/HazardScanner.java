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
 * Only examines chunks already loaded by the client.
 */
public final class HazardScanner {
    private static int tickCounter;
    private static String lastWarning = "";
    private static boolean gravelThreat;

    private HazardScanner() {}

    public static void tick(Minecraft client) {
        if (!AutoActionModules.enabled("hazard_scan")) {
            lastWarning = "";
            gravelThreat = false;
            return;
        }
        if (client.player == null || client.level == null) return;
        if (++tickCounter < 10) return;
        tickCounter = 0;

        String warning = scan(client.level, client.player.blockPosition());
        if (!warning.equals(lastWarning)) {
            lastWarning = warning;
            if (!warning.isEmpty()) {
                client.gui.hud.setOverlayMessage(Component.literal("AutoAction: " + warning), false);
            }
        }
    }

    /** True while nearby gravel could fall into the player's immediate area. */
    public static boolean shouldPauseMining() {
        return AutoActionModules.enabled("hazard_scan") && gravelThreat;
    }

    static String scan(Level level, BlockPos origin) {
        String nearest = "";
        double nearestDistance = Double.MAX_VALUE;
        gravelThreat = false;

        // Scan a compact volume. Unloaded chunks are deliberately ignored.
        for (int x = -4; x <= 4; x++) {
            for (int y = -2; y <= 4; y++) {
                for (int z = -4; z <= 4; z++) {
                    BlockPos pos = origin.offset(x, y, z);
                    if (!level.hasChunkAt(pos)) continue;

                    BlockState state = level.getBlockState(pos);
                    String type = null;
                    boolean closeToPlayer = Math.abs(x) <= 2 && Math.abs(z) <= 2;

                    if (state.is(Blocks.LAVA) || state.getFluidState().is(net.minecraft.tags.FluidTags.LAVA)) {
                        type = "Lava in der Nähe";
                    } else if (state.getBlock() instanceof FallingBlock
                            && level.hasChunkAt(pos.below())
                            && level.getBlockState(pos.below()).isAir()) {
                        type = state.is(Blocks.GRAVEL) ? "Fallender Kies" : "Fallender Block";
                        if (state.is(Blocks.GRAVEL) && closeToPlayer && y >= -1 && y <= 4) {
                            gravelThreat = true;
                        }
                    } else if ((state.is(Blocks.GRAVEL) || state.is(Blocks.SAND)) && y >= 2 && y <= 4) {
                        type = state.is(Blocks.GRAVEL) ? "Kies über dir" : "Sand über dir";
                        if (state.is(Blocks.GRAVEL) && closeToPlayer) gravelThreat = true;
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