package dev.zunox.autoaction;

import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.BlockHitResult;

/**
 * Small, deliberately conservative input controller.
 * All keys are released whenever the module is inactive or no world is available.
 */
public final class BasicActionController {
    private BasicActionController() {}

    public static void tick(Minecraft client) {
        if (client.player == null || client.level == null || client.gui.screen() != null && !(client.gui.screen() instanceof AutoActionScreen)) {
            release(client);
            return;
        }

        if (PlayerProximityMonitor.shouldPauseAutomation()) {
            release(client);
            return;
        }

        // Stop mining when the scanner detects gravel that could fall nearby.
        boolean mine = (AutoActionModules.enabled("auto_mine") && !HazardScanner.shouldPauseMining()
                && client.hitResult instanceof BlockHitResult hit
                && AutoMineController.isSupportedOre(client.level.getBlockState(hit.getBlockPos())))
                || (AutoActionModules.enabled("auto_farm") && AutoFarmController.shouldHarvest(client)
                && !HazardScanner.shouldPauseMining());
        boolean use = AutoActionModules.enabled("auto_right_click")
                && !AutoActionModules.enabled("auto_fishing")
                && !AutoActionModules.enabled("auto_eat");
        boolean replant = AutoActionModules.enabled("auto_farm")
                && !AutoActionModules.enabled("auto_fishing")
                && !AutoActionModules.enabled("auto_eat")
                && AutoFarmController.shouldReplant(client);
        boolean sneak = AutoActionModules.enabled("auto_sneak");

        client.options.keyAttack.setDown(mine);
        client.options.keyUse.setDown(use || replant);
        client.options.keyShift.setDown(sneak);
    }

    private static void release(Minecraft client) {
        client.options.keyAttack.setDown(false);
        client.options.keyUse.setDown(false);
        client.options.keyShift.setDown(false);
    }
}