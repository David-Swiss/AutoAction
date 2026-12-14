package dev.zunox.autoaction;

import net.minecraft.client.Minecraft;
import java.util.LinkedHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Map;

public final class AutoActionModules {
    public enum Category { PLAYER, NAVIGATION, MOVEMENT, INVENTORY, ECONOMY, COMBAT, PROGRESSION, HUD, SAFETY }
    public record Module(String id, String name, String description, Category category) {}
    private static final Map<String, Module> MODULES = new LinkedHashMap<>();
    private static final Map<String, Boolean> ENABLED = new ConcurrentHashMap<>();

    static {
        register("ai_agent", "KI-Agent", "Bridge zum separat gestarteten lokalen Python-Agent und Ollama-Modell", Category.NAVIGATION);
        register("auto_walk", "AutoWalk", "Enable local model movement and A* navigation for saved coordinate goals", Category.NAVIGATION);
        register("hazard_scan", "Hazard Scanner", "Detects lava, gravel, falling blocks and unsafe terrain", Category.NAVIGATION);
        register("auto_mine", "AutoMine", "Selects a suitable hotbar tool and targets directly visible nearby ores", Category.PLAYER);
        register("auto_farm", "AutoFarm", "Finds and harvests directly visible mature vanilla crops", Category.PLAYER);
        register("auto_fishing", "AutoFishing", "Detect a fish bite and reel in automatically", Category.PLAYER);
        register("auto_right_click", "AutoRightClick", "Repeat the normal use action", Category.PLAYER);
        register("auto_sneak", "AutoSneak", "Keep the normal sneak action active", Category.PLAYER);
        register("auto_eat", "AutoEat", "Automatically eat suitable hotbar food when hungry", Category.PLAYER);
        register("food_manager", "Food Manager", "Monitor food reserves and warn about low supplies", Category.INVENTORY);
        register("food_production", "Food Production Planner", "Warn when food supplies need replenishing", Category.INVENTORY);
        register("health_manager", "Health Manager", "Monitor health and hunger and warn about critical states", Category.SAFETY);
        register("auto_totem", "AutoTotem", "Equip a carried totem into the offhand and warn when none is available", Category.INVENTORY);
        register("durability_alert", "Durability Alert", "Warn when inventory equipment is close to breaking", Category.SAFETY);
        register("auto_sell", "AutoSell", "Inventory helper for compatible sell menus", Category.INVENTORY);
        register("economy_assistant", "Economy Assistant", "Inspect /ah, /shop and /baltop once per server without purchases", Category.ECONOMY);
        register("mob_combat", "Mob Combat", "Defend against nearby hostile mobs; never target players or passive mobs", Category.COMBAT);
        register("skill_tree", "Skill Tree", "Show unlocked survival, combat and economy skills", Category.PROGRESSION);
        register("auto_elytra", "AutoElytra", "PLANNED – Elytra flight controller is not implemented yet", Category.MOVEMENT);
        register("auto_boat", "AutoBoat", "PLANNED – boat steering controller is not implemented yet", Category.MOVEMENT);
        register("auto_escape", "AutoEscape", "Automatically moves away from nearby players using a checked safe step", Category.SAFETY);
        register("coordinates", "Coordinates", "PLANNED – coordinate HUD overlay is not implemented yet", Category.HUD);
        register("keystrokes", "Keystrokes", "PLANNED – keystrokes HUD overlay is not implemented yet", Category.HUD);
        register("fps", "FPS Counter", "PLANNED – FPS HUD overlay is not implemented yet", Category.HUD);
    }

    private AutoActionModules() {}
    private static void register(String id, String name, String description, Category category) {
        MODULES.put(id, new Module(id, name, description, category));
        // The AI Agent starts enabled on a fresh install; every other module stays opt-in.
        ENABLED.put(id, "ai_agent".equals(id));
    }
    public static Map<String, Module> all() { return Map.copyOf(MODULES); }
    public static boolean enabled(String id) { return ENABLED.getOrDefault(id, false); }
    public static boolean implemented(String id) {
        Module module = MODULES.get(id);
        return module != null && !module.description().startsWith("PLANNED");
    }
    public static void setEnabled(String id, boolean enabled) {
        if (!implemented(id)) return;
        boolean previous = ENABLED.getOrDefault(id, false);
        ENABLED.put(id, enabled);
        AutoActionConfig.save();
        if ("ai_agent".equals(id) && previous != enabled) {
            if (enabled) AgentProcessManager.start();
            else AgentProcessManager.stop();
        }
    }
    public static void toggle(String id) { setEnabled(id, !enabled(id)); }
    public static void tick(Minecraft client) {
        HazardScanner.tick(client);
        PlayerProximityMonitor.tick(client);
        AutoMineController.tick(client);
        AutoFarmController.tick(client);
        BasicActionController.tick(client);
        AutoEatController.tick(client);
        AutoTotemController.tick(client);
        FoodSupplyMonitor.tick(client);
        AutoFishingController.tick(client);
        InventorySafetyMonitor.tick(client);
        AgentBridge.tick(client);
        AutoEscapeController.tick(client);
    }
    static void restore(Map<String, Boolean> values) {
        values.forEach((id, enabled) -> {
            if (implemented(id)) ENABLED.put(id, enabled);
        });
    }
    static Map<String, Boolean> snapshot() { return Map.copyOf(ENABLED); }
}
