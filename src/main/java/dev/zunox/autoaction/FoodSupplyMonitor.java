package dev.zunox.autoaction;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.core.component.DataComponents;

/** Counts edible supplies and gives low-stock reminders. */
public final class FoodSupplyMonitor {
    private static int ticks;
    private static String lastState = "";

    private FoodSupplyMonitor() {}

    public static void tick(Minecraft client) {
        if (client.player == null || client.level == null || client.gui.screen() != null) return;
        if (++ticks < 100) return;
        ticks = 0;
        Player player = client.player;
        int foodCount = countFood(player);
        String state = foodCount == 0 ? "empty" : foodCount < 8 ? "low" : "ok";
        if (AutoActionModules.enabled("food_manager") && !state.equals(lastState)) {
            lastState = state;
            if (foodCount == 0) warn(client, "Keine essbare Nahrung im Inventar gefunden.");
            else if (foodCount < 8) warn(client, "Nahrungsvorrat niedrig (" + foodCount + " essbare Items).");
        }
        if (AutoActionModules.enabled("food_production") && foodCount < 4
                && !"production-warning".equals(lastState)) {
            lastState = "production-warning";
            warn(client, "Nahrung knapp: Versorgung planen, bevor die Erkundung weitergeht.");
        }
    }

    private static int countFood(Player player) {
        int count = 0;
        for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            FoodProperties food = stack.get(DataComponents.FOOD);
            if (food != null) count += stack.getCount();
        }
        return count;
    }

    private static void warn(Minecraft client, String message) {
        client.gui.hud.setOverlayMessage(Component.literal("AutoAction: " + message), false);
    }
}
