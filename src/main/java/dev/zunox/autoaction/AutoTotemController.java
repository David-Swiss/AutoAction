package dev.zunox.autoaction;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Equips a carried totem into the offhand using the normal inventory swap action.
 * It never drops, destroys, or moves unrelated stacks intentionally.
 */
public final class AutoTotemController {
    private static int cooldown;

    private AutoTotemController() {}

    public static void tick(Minecraft client) {
        if (client.player == null || client.level == null || (client.gui.screen() != null && !(client.gui.screen() instanceof AutoActionScreen))
                || !AutoActionModules.enabled("auto_totem") || client.gameMode == null) {
            cooldown = 0;
            return;
        }
        if (client.player.getOffhandItem().is(Items.TOTEM_OF_UNDYING)) return;
        if (cooldown > 0) {
            cooldown--;
            return;
        }

        Inventory inventory = client.player.getInventory();
        for (int inventorySlot = 0; inventorySlot < inventory.getContainerSize(); inventorySlot++) {
            ItemStack stack = inventory.getItem(inventorySlot);
            if (stack.isEmpty() || !stack.is(Items.TOTEM_OF_UNDYING)) continue;

            // Player inventory menu: hotbar indices 0-8 map to menu slots 36-44.
            int menuSlot = inventorySlot < 9 ? inventorySlot + 36 : inventorySlot;
            client.gameMode.handleContainerInput(
                    client.player.containerMenu.containerId,
                    menuSlot,
                    40, // Swap with the offhand slot.
                    ContainerInput.SWAP,
                    client.player
            );
            cooldown = 20;
            return;
        }
    }
}
