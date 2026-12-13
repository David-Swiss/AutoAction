package dev.zunox.autoaction;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Client-side inventory warnings; this monitor never moves items or clicks slots. */
public final class InventorySafetyMonitor {
    private static int tickCounter;
    private static String lastTotemState = "";
    private static String lastDurabilityState = "";

    private InventorySafetyMonitor() {}

    public static void tick(Minecraft client) {
        if (client.player == null || client.level == null || client.gui.screen() != null) return;
        if (++tickCounter < 40) return;
        tickCounter = 0;

        if (AutoActionModules.enabled("auto_totem")) {
            boolean hasTotem = client.player.getOffhandItem().is(Items.TOTEM_OF_UNDYING);
            String state = hasTotem ? "present" : "missing";
            if (!state.equals(lastTotemState)) {
                lastTotemState = state;
                if (!hasTotem) warn(client, "Totem Monitor: Kein Totem in der Zweithand!");
            }
        } else {
            lastTotemState = "";
        }

        if (AutoActionModules.enabled("durability_alert")) {
            String state = durabilityState(client.player.getMainHandItem(), client.player.getOffhandItem());
            if (!state.equals(lastDurabilityState)) {
                lastDurabilityState = state;
                if (!state.isEmpty()) warn(client, "Durability Alert: " + state);
            }
        } else {
            lastDurabilityState = "";
        }
    }

    private static String durabilityState(ItemStack main, ItemStack off) {
        String warning = lowDurability(main, "Haupthand");
        return warning.isEmpty() ? lowDurability(off, "Zweithand") : warning;
    }

    private static String lowDurability(ItemStack stack, String hand) {
        if (stack.isEmpty() || !stack.isDamageableItem()) return "";
        int max = stack.getMaxDamage();
        int remaining = max - stack.getDamageValue();
        int percent = (int) Math.floor(100.0 * remaining / max);
        return percent <= 15 ? hand + " nur noch " + percent + "% Haltbarkeit" : "";
    }

    private static void warn(Minecraft client, String message) {
        client.gui.hud.setOverlayMessage(Component.literal("AutoAction: " + message), false);
    }
}
