package dev.zunox.autoaction;

import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.BlockHitResult;

/**
 * Conservative input controller. It only takes ownership of keys for enabled modules;
 * when a module is disabled, normal player input is left alone.
 */
public final class BasicActionController {
    private static boolean ownsAttack;
    private static boolean ownsUse;
    private static boolean ownsSneak;

    private BasicActionController() {}

    public static void tick(Minecraft client) {
        if (client.player == null || client.level == null
                || client.gui.screen() != null && !(client.gui.screen() instanceof AutoActionScreen)
                || PlayerProximityMonitor.shouldPauseAutomation()) {
            releaseOwnedKeys(client);
            return;
        }

        boolean mineModule = AutoActionModules.enabled("auto_mine")
                || AutoActionModules.enabled("auto_farm");
        boolean mine = (AutoActionModules.enabled("auto_mine") && !HazardScanner.shouldPauseMining()
                && client.hitResult instanceof BlockHitResult hit
                && AutoMineController.isSupportedOre(client.level.getBlockState(hit.getBlockPos())))
                || (AutoActionModules.enabled("auto_farm") && AutoFarmController.shouldHarvest(client)
                && !HazardScanner.shouldPauseMining());

        boolean useModule = AutoActionModules.enabled("auto_right_click")
                || AutoActionModules.enabled("auto_farm");
        boolean use = (AutoActionModules.enabled("auto_right_click")
                && !AutoActionModules.enabled("auto_fishing")
                && !AutoActionModules.enabled("auto_eat"))
                || (AutoActionModules.enabled("auto_farm")
                && !AutoActionModules.enabled("auto_fishing")
                && !AutoActionModules.enabled("auto_eat")
                && AutoFarmController.shouldReplant(client));

        boolean sneakModule = AutoActionModules.enabled("auto_sneak");
        boolean sneak = sneakModule;

        if (mineModule) {
            client.options.keyAttack.setDown(mine);
            ownsAttack = true;
        } else if (ownsAttack) {
            client.options.keyAttack.setDown(false);
            ownsAttack = false;
        }

        if (useModule) {
            client.options.keyUse.setDown(use);
            ownsUse = true;
        } else if (ownsUse) {
            client.options.keyUse.setDown(false);
            ownsUse = false;
        }

        if (sneakModule) {
            client.options.keyShift.setDown(sneak);
            ownsSneak = true;
        } else if (ownsSneak) {
            client.options.keyShift.setDown(false);
            ownsSneak = false;
        }
    }

    private static void releaseOwnedKeys(Minecraft client) {
        if (ownsAttack) client.options.keyAttack.setDown(false);
        if (ownsUse) client.options.keyUse.setDown(false);
        if (ownsSneak) client.options.keyShift.setDown(false);
        ownsAttack = false;
        ownsUse = false;
        ownsSneak = false;
    }
}