package dev.zunox.autoaction;

import net.minecraft.client.Minecraft;
import net.minecraft.world.item.PickaxeItem;

/**
 * Small, deliberately conservative input controller.
 * All keys are released whenever the module is inactive or no world is available.
 */
public final class BasicActionController {
    private BasicActionController() {}

    public static void tick(Minecraft client) {
        if (client.player == null || client.level == null || client.screen != null) {
            release(client);
            return;
        }

        boolean mine = AutoActionModules.enabled("auto_mine")
                && client.player.getMainHandItem().getItem() instanceof PickaxeItem;
        boolean use = AutoActionModules.enabled("auto_right_click");
        boolean sneak = AutoActionModules.enabled("auto_sneak");

        client.options.keyAttack.setDown(mine);
        client.options.keyUse.setDown(use);
        client.options.keyShift.setDown(sneak);
    }

    private static void release(Minecraft client) {
        client.options.keyAttack.setDown(false);
        client.options.keyUse.setDown(false);
        client.options.keyShift.setDown(false);
    }
}
