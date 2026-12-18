package dev.zunox.autoaction;

import net.fabricmc.loader.api.FabricLoader;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Properties;

public final class AutoActionConfig {
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("autoaction.properties");
    private static boolean updaterEnabled = true;
    private AutoActionConfig() {}

    public static void load() {
        if (!Files.exists(FILE)) {
            updaterEnabled = true;
            return;
        }
        Properties properties = new Properties();
        try (Reader reader = Files.newBufferedReader(FILE)) {
            properties.load(reader);
            updaterEnabled = Boolean.parseBoolean(properties.getProperty("updater.enabled", "true"));
            Map<String, Boolean> values = new LinkedHashMap<>();
            for (String key : AutoActionModules.all().keySet()) {
                values.put(key, Boolean.parseBoolean(properties.getProperty("module." + key, "false")));
            }
            AutoActionModules.restore(values);
        } catch (IOException exception) {
            System.err.println("[AutoAction] Could not load config: " + exception.getMessage());
        }
    }

    public static boolean updaterEnabled() { return updaterEnabled; }

    public static void setUpdaterEnabled(boolean enabled) {
        updaterEnabled = enabled;
        save();
    }

    public static void save() {
        Properties properties = new Properties();
        properties.setProperty("updater.enabled", Boolean.toString(updaterEnabled));
        AutoActionModules.snapshot().forEach((key, value) ->
                properties.setProperty("module." + key, Boolean.toString(value)));
        try {
            Files.createDirectories(FILE.getParent());
            try (Writer writer = Files.newBufferedWriter(FILE)) {
                properties.store(writer, "AutoAction client settings");
            }
        } catch (IOException exception) {
            System.err.println("[AutoAction] Could not save config: " + exception.getMessage());
        }
    }
}
