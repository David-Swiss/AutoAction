package dev.zunox.autoaction;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Inventory warnings; this monitor never moves equipment or discards items. */
public final class InventorySafetyMonitor {
    private static int tickCounter;
    private static String lastTotemState = "";
    private static String lastDurabilityState = "";
    private static String lastHealthState = "";

    private InventorySafetyMonitor() {}

    public static void tick(Minecraft client) {
        if (client.player == null || client.level == null || client.gui.screen() != null) return;
        if (++tickCounter < 40) return;
        tickCounter = 0;
        Player player = client.player;

        if (AutoActionModules.enabled("auto_totem")) {
            boolean hasTotem = player.getOffhandItem().is(Items.TOTEM_OF_UNDYING);
            String state = hasTotem ? "present" : "missing";
            if (!state.equals(lastTotemState)) {
                lastTotemState = state;
                if (!hasTotem) warn(client, "Totem Monitor: Kein Totem in der Zweithand!");
            }
        } else lastTotemState = "";

        if (AutoActionModules.enabled("durability_alert")) {
            String state = inventoryDurabilityState(player);
            if (!state.equals(lastDurabilityState)) {
                lastDurabilityState = state;
                if (!state.isEmpty()) warn(client, "Durability Alert: " + state);
            }
        } else lastDurabilityState = "";

        if (AutoActionModules.enabled("health_manager")) {
            String state = healthState(player);
            if (!state.equals(lastHealthState)) {
                lastHealthState = state;
                if (!state.isEmpty()) warn(client, "Health Manager: " + state);
            }
        } else lastHealthState = "";
    }

    private static String healthState(Player player) {
        if (player.getHealth() <= 6.0f) return "Gesundheit kritisch – riskante Aktionen stoppen.";
        if (player.getFoodData().getFoodLevel() <= 6) return "Hunger kritisch – Nahrung wird dringend benötigt.";
        if (player.getHealth() <= 10.0f) return "Gesundheit niedrig – vorsichtig vorgehen.";
        return "";
    }

    private static String inventoryDurabilityState(Player player) {
        for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            String warning = lowDurability(stack);
            if (!warning.isEmpty()) return stack.getHoverName().getString() + " (" + warning + ")";
        }
        return lowDurability(player.getOffhandItem());
    }

    private static String lowDurability(ItemStack stack) {
        if (stack.isEmpty() || !stack.isDamageableItem()) return "";
        int max = stack.getMaxDamage();
        int remaining = max - stack.getDamageValue();
        int percent = (int) Math.floor(100.0 * remaining / max);
        return percent <= 15 ? "nur noch " + percent + "% Haltbarkeit" : "";
    }

    private static void warn(Minecraft client, String message) {
        client.gui.hud.setOverlayMessage(Component.literal("AutoAction: " + message), false);
    }
}
