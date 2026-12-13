package dev.zunox.autoaction;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import java.util.Set;

/** Eats suitable food from the hotbar when hunger is low. */
public final class AutoEatController {
    private static final int HUNGER_THRESHOLD = 16;
    private static final int EAT_TICKS = 32;
    private static final Set<String> UNSAFE_FOOD = Set.of(
            "minecraft:rotten_flesh", "minecraft:poisonous_potato", "minecraft:spider_eye",
            "minecraft:fermented_spider_eye", "minecraft:pufferfish", "minecraft:chorus_fruit",
            "minecraft:suspicious_stew"
    );
    private static int remainingUseTicks;
    private static int originalSlot = -1;

    private AutoEatController() {}

    public static void tick(Minecraft client) {
        if (client.player == null || client.level == null || (client.gui.screen() != null && !(client.gui.screen() instanceof AutoActionScreen))
                || !AutoActionModules.enabled("auto_eat")) {
            stop(client);
            return;
        }
        var player = client.player;
        if (remainingUseTicks > 0) {
            if (!player.canEat(false) || player.getFoodData().getFoodLevel() > HUNGER_THRESHOLD) {
                stop(client);
                return;
            }
            client.options.keyUse.setDown(true);
            remainingUseTicks--;
            if (remainingUseTicks == 0) restoreSlot(client);
            return;
        }
        if (!player.canEat(false) || player.getFoodData().getFoodLevel() > HUNGER_THRESHOLD) return;

        Inventory inventory = player.getInventory();
        int bestSlot = findBestFood(inventory, player);
        if (bestSlot < 0) return;
        originalSlot = inventory.getSelectedSlot();
        inventory.setSelectedSlot(bestSlot);
        remainingUseTicks = EAT_TICKS;
        client.options.keyUse.setDown(true);
    }

    private static int findBestFood(Inventory inventory, net.minecraft.world.entity.player.Player player) {
        int best = -1;
        double bestScore = Double.NEGATIVE_INFINITY;
        for (int slot = 0; slot < 9; slot++) {
            ItemStack stack = inventory.getItem(slot);
            FoodProperties food = stack.get(DataComponents.FOOD);
            if (stack.isEmpty() || food == null) continue;
            String itemId = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
            if (UNSAFE_FOOD.contains(itemId)) continue;
            double score = food.nutrition() * 2.0 + food.saturation();
            if (score > bestScore) {
                bestScore = score;
                best = slot;
            }
        }
        return best;
    }

    private static void restoreSlot(Minecraft client) {
        if (client.player != null && originalSlot >= 0 && originalSlot < 9) {
            client.player.getInventory().setSelectedSlot(originalSlot);
        }
        originalSlot = -1;
        remainingUseTicks = 0;
        client.options.keyUse.setDown(false);
    }

    private static void stop(Minecraft client) {
        if (client.player != null && originalSlot >= 0) restoreSlot(client);
        else {
            remainingUseTicks = 0;
            originalSlot = -1;
            client.options.keyUse.setDown(false);
        }
    }
}
