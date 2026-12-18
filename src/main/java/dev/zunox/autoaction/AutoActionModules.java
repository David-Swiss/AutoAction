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
        register("ai_agent", "KI-Agent", "Verbindet Minecraft mit dem lokalen Python-Agenten und Ollama.", Category.NAVIGATION);
        register("auto_walk", "AutoWalk", "Erlaubt dem Agenten Bewegung und lokale A*-Navigation zu gespeicherten Zielen.", Category.NAVIGATION);
        register("hazard_scan", "Hazard Scanner", "Erkennt Lava, Kies, fallende Blöcke und gefährliches Gelände.", Category.NAVIGATION);
        register("auto_mine", "AutoMine", "Wählt ein passendes Werkzeug und baut direkt sichtbare Erze in der Nähe ab.", Category.PLAYER);
        register("auto_farm", "AutoFarm", "Erntet sichtbare, reife Standardfeldfrüchte.", Category.PLAYER);
        register("auto_fishing", "AutoFishing", "Erkennt einen Fischbiss und holt die Angel automatisch ein.", Category.PLAYER);
        register("auto_right_click", "AutoRightClick", "Wiederholt die normale Benutzen-Aktion.", Category.PLAYER);
        register("auto_sneak", "AutoSneak", "Hält die Schleichen-Aktion aktiv.", Category.PLAYER);
        register("auto_eat", "AutoEat", "Isst geeignete Nahrung aus der Hotbar, wenn nötig.", Category.PLAYER);
        register("food_manager", "Food Manager", "Überwacht Nahrungsvorräte und warnt bei knappem Bestand.", Category.INVENTORY);
        register("food_production", "Food Production Planner", "Meldet, wenn Nahrungsvorräte aufgefüllt werden sollten.", Category.INVENTORY);
        register("health_manager", "Health Manager", "Überwacht Gesundheit und Hunger und meldet kritische Zustände.", Category.SAFETY);
        register("auto_totem", "AutoTotem", "Rüstet ein vorhandenes Totem in der Zweithand aus.", Category.INVENTORY);
        register("durability_alert", "Durability Alert", "Warnt vor fast beschädigter Ausrüstung.", Category.SAFETY);
        register("auto_sell", "AutoSell", "Inventarhilfe für eindeutig erkannte Verkaufsmenüs.", Category.INVENTORY);
        register("economy_assistant", "Economy Assistant", "Untersucht /ah, /shop und /baltop lesend – ohne Käufe.", Category.ECONOMY);
        register("mob_combat", "Mob Combat", "Optionale Abwehr naher feindlicher Mobs; keine Spieler oder friedlichen Tiere als Ziele.", Category.COMBAT);
        register("skill_tree", "Skill Tree", "Zeigt anhand beobachteter Daten freigeschaltete Fähigkeiten.", Category.PROGRESSION);
        register("auto_elytra", "AutoElytra", "PLANNED – Elytra-Steuerung ist noch nicht verfügbar.", Category.MOVEMENT);
        register("auto_boat", "AutoBoat", "PLANNED – Bootssteuerung ist noch nicht verfügbar.", Category.MOVEMENT);
        register("auto_escape", "AutoEscape", "Bewegt sich mit geprüften Schritten von nahen Spielern weg.", Category.SAFETY);
        register("coordinates", "Coordinates", "PLANNED – Koordinatenanzeige ist noch nicht verfügbar.", Category.HUD);
        register("keystrokes", "Keystrokes", "PLANNED – Tastenanzeige ist noch nicht verfügbar.", Category.HUD);
        register("fps", "FPS Counter", "PLANNED – FPS-Anzeige ist noch nicht verfügbar.", Category.HUD);
    }

    private AutoActionModules() {}
    private static void register(String id, String name, String description, Category category) {
        MODULES.put(id, new Module(id, name, description, category));
        ENABLED.put(id, false);
    }
    public static Map<String, Module> all() { return Map.copyOf(MODULES); }
    public static boolean enabled(String id) { return ENABLED.getOrDefault(id, false); }
    public static boolean implemented(String id) {
        Module module = MODULES.get(id);
        return module != null && !module.description().startsWith("PLANNED");
    }
    public static void setEnabled(String id, boolean enabled) {
        if (!implemented(id)) return;
        ENABLED.put(id, enabled);
        AutoActionConfig.save();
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
