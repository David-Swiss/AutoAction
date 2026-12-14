package dev.zunox.autoaction;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.core.component.DataComponents;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.BufferedWriter;
import java.io.OutputStreamWriter;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Local-only bridge for a separately running AI agent.
 * It binds exclusively to loopback and accepts a small, allow-listed action set.
 */
public final class AgentBridge {
    public static final int PORT = 38761;
    private static final int MAX_LINE_LENGTH = 262144;
    private static final Path TOKEN_FILE = FabricLoader.getInstance().getConfigDir()
            .resolve("autoaction-agent.token");
    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();
    private static final Set<String> ALLOWED_KEYS = Set.of("forward", "back", "left", "right", "jump", "sneak", "sprint", "use", "attack");
    private static final ConcurrentLinkedQueue<AgentCommand> COMMANDS = new ConcurrentLinkedQueue<>();
    private static final ConcurrentLinkedQueue<GuiClick> GUI_CLICKS = new ConcurrentLinkedQueue<>();
    private static final ConcurrentLinkedQueue<Integer> GUI_CLOSES = new ConcurrentLinkedQueue<>();
    private static final ConcurrentLinkedQueue<String> CHAT_COMMANDS = new ConcurrentLinkedQueue<>();
    private static volatile String latestBalanceMessage = "";
    private static volatile String lastServerId = "";
    private static volatile String latestSkillStatus = "Warte auf Skill-Tree-Agent";
    private static volatile String latestEconomyStatus = "Wirtschaft noch nicht geprüft";
    private static volatile JsonObject latestAgentStatus = new JsonObject();

    private static volatile boolean running;
    private static volatile String token;
    private static volatile JsonObject latestState = new JsonObject();
    private static Thread serverThread;
    private static Set<String> activeKeys = Set.of();
    /** Keys currently held by the agent; never release keys owned by the player. */
    private static Set<String> appliedKeys = new HashSet<>();
    private static int activeTicks;
    private static Float activeYaw;
    private static Float activePitch;
    private static int blockScanCooldown;
    private static JsonArray cachedNearbyBlocks = new JsonArray();

    private AgentBridge() {}

    public static String skillStatus() { return latestSkillStatus; }
    public static String economyStatus() { return latestEconomyStatus; }

    public static void recordBalanceMessage(String message) {
        if (message != null && !message.isBlank()) latestBalanceMessage = message.length() > 300 ? message.substring(0, 300) : message;
    }

    public static JsonObject dashboardState() { return latestState.deepCopy(); }
    public static JsonObject dashboardStatus() { return latestAgentStatus.deepCopy(); }

    public static synchronized void start() {
        if (serverThread != null) return;
        try {
            token = loadOrCreateToken();
        } catch (IOException exception) {
            System.err.println("[AutoAction] Agent token could not be prepared: " + exception.getMessage());
            return;
        }
        running = true;
        serverThread = new Thread(AgentBridge::serve, "AutoAction-AgentBridge");
        serverThread.setDaemon(true);
        serverThread.start();
    }

    public static synchronized void stop() {
        running = false;
        if (serverThread != null) {
            serverThread.interrupt();
            serverThread = null;
        }
        COMMANDS.clear();
        GUI_CLICKS.clear();
        GUI_CLOSES.clear();
        CHAT_COMMANDS.clear();
        activeKeys = Set.of();
        appliedKeys.clear();
        activeTicks = 0;
        activeYaw = null;
        activePitch = null;
    }

    public static void tick(Minecraft client) {
        if (client.player == null || client.level == null) {
            release(client);
            latestState = new JsonObject();
            lastServerId = "";
            latestBalanceMessage = "";
            latestSkillStatus = "Warte auf Skill-Tree-Agent";
            latestEconomyStatus = "Wirtschaft noch nicht geprüft";
            latestAgentStatus = new JsonObject();
            return;
        }

        JsonObject state = new JsonObject();
        Vec3 position = client.player.position();
        state.addProperty("inWorld", true);
        state.addProperty("x", position.x);
        state.addProperty("y", position.y);
        state.addProperty("z", position.z);
        state.addProperty("yaw", client.player.getYRot());
        state.addProperty("pitch", client.player.getXRot());
        state.addProperty("health", client.player.getHealth());
        state.addProperty("hunger", client.player.getFoodData().getFoodLevel());
        state.addProperty("saturation", client.player.getFoodData().getSaturationLevel());
        state.addProperty("selectedSlot", client.player.getInventory().getSelectedSlot());
        JsonArray inventory = new JsonArray();
        for (int slot = 0; slot < client.player.getInventory().getContainerSize(); slot++) {
            ItemStack stack = client.player.getInventory().getItem(slot);
            if (stack.isEmpty()) continue;
            JsonObject item = new JsonObject();
            item.addProperty("slot", slot);
            item.addProperty("name", stack.getHoverName().getString());
            item.addProperty("id", BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
            item.addProperty("count", stack.getCount());
            FoodProperties food = stack.get(DataComponents.FOOD);
            item.addProperty("edible", food != null);
            if (food != null) {
                item.addProperty("nutrition", food.nutrition());
                item.addProperty("saturation", food.saturation());
            }
            item.addProperty("damageable", stack.isDamageableItem());
            if (stack.isDamageableItem()) {
                item.addProperty("durabilityPercent", Math.max(0, 100 * (stack.getMaxDamage() - stack.getDamageValue()) / stack.getMaxDamage()));
            }
            inventory.add(item);
        }
        state.add("inventory", inventory);
        JsonObject openMenu = new JsonObject();
        boolean containerOpen = client.gui.screen() != null
                && client.player.containerMenu != client.player.inventoryMenu;
        openMenu.addProperty("open", containerOpen);
        if (containerOpen) {
            var menu = client.player.containerMenu;
            openMenu.addProperty("containerId", menu.containerId);
            openMenu.addProperty("type", menu.getClass().getSimpleName());
            openMenu.addProperty("title", client.gui.screen().getTitle().getString());
            JsonArray menuSlots = new JsonArray();
            for (int slotIndex = 0; slotIndex < menu.slots.size() && slotIndex < 128; slotIndex++) {
                var slot = menu.slots.get(slotIndex);
                ItemStack stack = slot.getItem();
                JsonObject slotData = new JsonObject();
                slotData.addProperty("slot", slotIndex);
                slotData.addProperty("item", stack.isEmpty() ? "minecraft:air"
                        : BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
                slotData.addProperty("count", stack.getCount());
                slotData.addProperty("name", stack.isEmpty() ? "" : stack.getHoverName().getString());
                if (!stack.isEmpty()) {
                    var lore = stack.get(DataComponents.LORE);
                    if (lore != null) {
                        JsonArray loreLines = new JsonArray();
                        for (var line : lore.lines()) {
                            loreLines.add(line.getString());
                            if (loreLines.size() >= 8) break;
                        }
                        slotData.add("lore", loreLines);
                    }
                }
                menuSlots.add(slotData);
            }
            openMenu.add("slots", menuSlots);
        }
        state.add("menu", openMenu);
        JsonArray armor = new JsonArray();
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
            ItemStack stack = client.player.getItemBySlot(slot);
            JsonObject piece = new JsonObject();
            piece.addProperty("slot", slot.getName());
            piece.addProperty("id", stack.isEmpty() ? "minecraft:air" : BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
            piece.addProperty("damageable", stack.isDamageableItem());
            if (stack.isDamageableItem()) {
                piece.addProperty("durabilityPercent", Math.max(0, 100 * (stack.getMaxDamage() - stack.getDamageValue()) / stack.getMaxDamage()));
            }
            armor.add(piece);
        }
        state.add("armor", armor);
        ItemStack selectedStack = client.player.getMainHandItem();
        state.addProperty("heldItem", selectedStack.isEmpty() ? "minecraft:air" : BuiltInRegistries.ITEM.getKey(selectedStack.getItem()).toString());
        ItemStack offhandStack = client.player.getOffhandItem();
        state.addProperty("offhandItem", offhandStack.isEmpty() ? "minecraft:air" : BuiltInRegistries.ITEM.getKey(offhandStack.getItem()).toString());

        // Compact local perception window. Only loaded client-world blocks are observed.
        if (blockScanCooldown <= 0) {
            blockScanCooldown = 5;
            JsonArray nearbyBlocks = new JsonArray();
            BlockPos origin = client.player.blockPosition();
            for (int dx = -8; dx <= 8; dx++) {
                for (int dy = -1; dy <= 2; dy++) {
                    for (int dz = -8; dz <= 8; dz++) {
                        BlockPos observedPos = origin.offset(dx, dy, dz);
                        if (!client.level.hasChunkAt(observedPos)) continue;
                        var blockState = client.level.getBlockState(observedPos);
                        JsonObject block = new JsonObject();
                        block.addProperty("dx", dx);
                        block.addProperty("dy", dy);
                        block.addProperty("dz", dz);
                        block.addProperty("id", BuiltInRegistries.BLOCK.getKey(blockState.getBlock()).toString());
                        block.addProperty("air", blockState.isAir());
                        block.addProperty("fluid", !blockState.getFluidState().isEmpty());
                        block.addProperty("solid", !blockState.getCollisionShape(client.level, observedPos).isEmpty());
                        block.addProperty("hardness", blockState.getDestroySpeed(client.level, observedPos));
                        block.addProperty("requiresCorrectTool", blockState.requiresCorrectToolForDrops());
                        block.addProperty("hazard", blockState.is(net.minecraft.world.level.block.Blocks.LAVA)
                                || blockState.is(net.minecraft.world.level.block.Blocks.FIRE)
                                || blockState.is(net.minecraft.world.level.block.Blocks.SOUL_FIRE)
                                || blockState.is(net.minecraft.world.level.block.Blocks.CACTUS)
                                || blockState.is(net.minecraft.world.level.block.Blocks.MAGMA_BLOCK));
                        nearbyBlocks.add(block);
                    }
                }
            }
            cachedNearbyBlocks = nearbyBlocks;
        } else {
            blockScanCooldown--;
        }
        state.add("nearbyBlocks", cachedNearbyBlocks.deepCopy());
        JsonArray nearbyPlayers = new JsonArray();
        boolean playerNearby = false;
        for (var otherPlayer : client.level.players()) {
            if (otherPlayer == client.player) continue;
            double distance = client.player.distanceTo(otherPlayer);
            if (distance > 32.0) continue;
            JsonObject observedPlayer = new JsonObject();
            observedPlayer.addProperty("name", otherPlayer.getName().getString());
            observedPlayer.addProperty("distance", distance);
            observedPlayer.addProperty("x", otherPlayer.getX());
            observedPlayer.addProperty("y", otherPlayer.getY());
            observedPlayer.addProperty("z", otherPlayer.getZ());
            nearbyPlayers.add(observedPlayer);
            if (distance <= 12.0) playerNearby = true;
        }
        state.add("nearbyPlayers", nearbyPlayers);
        state.addProperty("playerNearby", playerNearby);
        state.addProperty("onGround", client.player.onGround());
        state.addProperty("fallDistance", client.player.fallDistance);
        state.addProperty("fallFlying", client.player.isFallFlying());
        state.addProperty("passenger", client.player.isPassenger());
        state.addProperty("vehicle", client.player.getVehicle() == null ? "minecraft:none"
                : BuiltInRegistries.ENTITY_TYPE.getKey(client.player.getVehicle().getType()).toString());
        state.addProperty("velocityX", client.player.getDeltaMovement().x);
        state.addProperty("velocityY", client.player.getDeltaMovement().y);
        state.addProperty("velocityZ", client.player.getDeltaMovement().z);
        state.addProperty("onFire", client.player.isOnFire());
        state.addProperty("inWater", client.player.isInWater());
        state.addProperty("airSupply", client.player.getAirSupply());
        state.addProperty("autoWalkEnabled", AutoActionModules.enabled("auto_walk"));
        state.addProperty("autoSellEnabled", AutoActionModules.enabled("auto_sell"));
        state.addProperty("mobCombatEnabled", AutoActionModules.enabled("mob_combat"));
        state.addProperty("economyAssistantEnabled", AutoActionModules.enabled("economy_assistant"));
        state.addProperty("skillTreeEnabled", AutoActionModules.enabled("skill_tree"));
        state.addProperty("dimension", client.level.dimension().toString());
        var serverData = client.getCurrentServer();
        String serverId = serverData == null ? "singleplayer" : serverData.ip.toLowerCase();
        if (serverData == null && client.getSingleplayerServer() != null) {
            serverId = "singleplayer:" + client.getSingleplayerServer().getWorldData().getLevelName();
        }
        // Do not leak the previous world's balance or agent status into a newly joined server.
        if (!serverId.equals(lastServerId)) {
            lastServerId = serverId;
            latestBalanceMessage = "";
            latestSkillStatus = "Warte auf Skill-Tree-Agent";
            latestEconomyStatus = "Wirtschaft noch nicht geprüft";
            latestAgentStatus = new JsonObject();
        }
        state.addProperty("serverId", serverId);
        state.addProperty("balanceMessage", latestBalanceMessage);
        state.addProperty("skillStatus", latestSkillStatus);
        state.addProperty("economyStatus", latestEconomyStatus);
        state.addProperty("gameTime", client.level.getGameTime());
        state.addProperty("raining", client.level.isRaining());
        state.addProperty("thundering", client.level.isThundering());
        state.addProperty("biome", client.level.getBiome(client.player.blockPosition()).toString());

        JsonArray nearbyEntities = new JsonArray();
        for (var entity : client.level.getEntitiesOfClass(
                net.minecraft.world.entity.LivingEntity.class,
                client.player.getBoundingBox().inflate(16.0),
                candidate -> candidate != client.player)) {
            JsonObject observed = new JsonObject();
            observed.addProperty("id", BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString());
            observed.addProperty("name", entity.getName().getString());
            observed.addProperty("x", entity.getX());
            observed.addProperty("y", entity.getY());
            observed.addProperty("z", entity.getZ());
            observed.addProperty("distance", client.player.distanceTo(entity));
            observed.addProperty("health", entity.getHealth());
            observed.addProperty("alive", entity.isAlive());
            observed.addProperty("kind", entity instanceof net.minecraft.world.entity.animal.Animal
                    ? "animal" : entity instanceof net.minecraft.world.entity.monster.Monster
                    ? "hostile" : "living");
            nearbyEntities.add(observed);
        }
        state.add("nearbyEntities", nearbyEntities);
        latestState = state;

        String chatCommand;
        while ((chatCommand = CHAT_COMMANDS.poll()) != null) {
            if (AutoActionModules.enabled("ai_agent") && AutoActionModules.enabled("economy_assistant")
                    && client.player.connection != null) client.player.connection.sendCommand(chatCommand);
        }

        Integer closeContainerId;
        while ((closeContainerId = GUI_CLOSES.poll()) != null) {
            boolean mayCloseForEconomy = AutoActionModules.enabled("economy_assistant");
            boolean mayCloseForSell = AutoActionModules.enabled("auto_sell");
            if (AutoActionModules.enabled("ai_agent") && (mayCloseForEconomy || mayCloseForSell)
                    && client.player.containerMenu != client.player.inventoryMenu
                    && client.player.containerMenu.containerId == closeContainerId) {
                client.player.closeContainer();
            }
        }

        GuiClick guiClick;
        while ((guiClick = GUI_CLICKS.poll()) != null) {
            if (AutoActionModules.enabled("ai_agent") && AutoActionModules.enabled("auto_sell")
                    && client.gui.screen() != null
                    && client.player.containerMenu != client.player.inventoryMenu
                    && client.player.containerMenu.containerId == guiClick.containerId()
                    && guiClick.slot() < client.player.containerMenu.slots.size()
                    && client.gameMode != null) {
                client.gameMode.handleContainerInput(guiClick.containerId(), guiClick.slot(),
                        guiClick.button(), ContainerInput.PICKUP, client.player);
            }
        }

        if (AutoActionModules.enabled("auto_escape") && playerNearby) {
            COMMANDS.clear();
            activeKeys = Set.of();
            activeTicks = 0;
            release(client);
            return;
        }

        if (!AutoActionModules.enabled("ai_agent")
                || (client.gui.screen() != null && !(client.gui.screen() instanceof AutoActionScreen))) {
            COMMANDS.clear();
            activeKeys = Set.of();
            activeTicks = 0;
            release(client);
            return;
        }

        AgentCommand command;
        while ((command = COMMANDS.poll()) != null) {
            activeKeys = command.keys();
            activeTicks = command.ticks();
            activeYaw = command.yaw();
            activePitch = command.pitch();
        }

        if (activeTicks > 0) {
            Set<String> allowedKeys = new HashSet<>(activeKeys);
            if (!AutoActionModules.enabled("auto_walk")) {
                allowedKeys.removeAll(Set.of("forward", "back", "left", "right", "jump", "sprint", "sneak"));
            }
            if (!AutoActionModules.enabled("mob_combat")) {
                allowedKeys.removeAll(Set.of("attack", "use"));
            }
            boolean hasMovement = allowedKeys.stream().anyMatch(key ->
                    Set.of("forward", "back", "left", "right", "jump", "sprint").contains(key));
            if (hasMovement && activeYaw != null && activePitch != null) {
                client.player.setYRot(activeYaw);
                client.player.setXRot(activePitch);
            }
            apply(client, allowedKeys);
            activeTicks--;
        } else {
            activeKeys = Set.of();
            release(client);
        }
    }

    private static void apply(Minecraft client, Set<String> requested) {
        Set<String> next = new HashSet<>();
        for (String key : requested) {
            boolean movement = Set.of("forward", "back", "left", "right", "jump", "sprint", "sneak").contains(key);
            boolean combat = Set.of("attack", "use").contains(key);
            if ((movement && AutoActionModules.enabled("auto_walk"))
                    || (combat && AutoActionModules.enabled("mob_combat"))) {
                next.add(key);
            }
        }

        // Only change key states that this agent previously held or is now requesting.
        // With AutoWalk disabled, ordinary keyboard movement remains entirely untouched.
        Set<String> changed = new HashSet<>(appliedKeys);
        changed.addAll(next);
        for (String key : changed) {
            setKey(client, key, next.contains(key));
        }
        appliedKeys = next;
    }

    private static void setKey(Minecraft client, String key, boolean down) {
        switch (key) {
            case "forward" -> client.options.keyUp.setDown(down);
            case "back" -> client.options.keyDown.setDown(down);
            case "left" -> client.options.keyLeft.setDown(down);
            case "right" -> client.options.keyRight.setDown(down);
            case "jump" -> client.options.keyJump.setDown(down);
            case "sneak" -> client.options.keyShift.setDown(down);
            case "sprint" -> client.options.keySprint.setDown(down);
            case "use" -> client.options.keyUse.setDown(down);
            case "attack" -> client.options.keyAttack.setDown(down);
        }
    }

    private static void release(Minecraft client) {
        for (String key : appliedKeys) setKey(client, key, false);
        appliedKeys.clear();
    }

    private static void serve() {
        try (ServerSocket server = new ServerSocket(PORT, 16, InetAddress.getByName("127.0.0.1"))) {
            server.setSoTimeout(1000);
            while (running) {
                try (Socket socket = server.accept()) {
                    socket.setSoTimeout(2000);
                    handle(socket);
                } catch (java.net.SocketTimeoutException ignored) {
                    // Re-check running so the bridge can shut down cleanly.
                } catch (IOException exception) {
                    if (running) System.err.println("[AutoAction] Agent bridge client error: " + exception.getMessage());
                }
            }
        } catch (IOException exception) {
            if (running) System.err.println("[AutoAction] Agent bridge could not bind localhost:" + PORT
                    + ": " + exception.getMessage());
        } finally {
            running = false;
        }
    }

    private static void handle(Socket socket) throws IOException {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
             BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8))) {
            String line = reader.readLine();
            if (line == null || line.length() > MAX_LINE_LENGTH) return;
            JsonObject request;
            try {
                request = JsonParser.parseString(line).getAsJsonObject();
            } catch (RuntimeException exception) {
                write(writer, error("invalid_json"));
                return;
            }

            String supplied = request.has("token") ? request.get("token").getAsString() : "";
            if (!constantTimeEquals(token, supplied)) {
                write(writer, error("unauthorized"));
                return;
            }

            String type = request.has("type") ? request.get("type").getAsString() : "";
            if ("observe".equals(type)) {
                JsonObject response = new JsonObject();
                response.addProperty("ok", true);
                response.add("state", latestState.deepCopy());
                write(writer, response);
                return;
            }
            if ("economy_status".equals(type)) {
                String summary = request.has("summary") ? request.get("summary").getAsString() : "";
                if (summary.length() > 160) { write(writer, error("economy_status_too_long")); return; }
                latestEconomyStatus = summary.isBlank() ? "Keine Economy-Daten" : summary;
                JsonObject response = new JsonObject(); response.addProperty("ok", true); write(writer, response); return;
            }
            if ("skill_status".equals(type)) {
                String summary = request.has("summary") ? request.get("summary").getAsString() : "";
                if (summary.length() > 160) { write(writer, error("skill_status_too_long")); return; }
                latestSkillStatus = summary.isBlank() ? "Keine Skill-Daten" : summary;
                JsonObject response = new JsonObject(); response.addProperty("ok", true); write(writer, response); return;
            }
            if ("agent_status".equals(type)) {
                JsonObject status = request.has("status") && request.get("status").isJsonObject()
                        ? request.getAsJsonObject("status").deepCopy() : new JsonObject();
                latestAgentStatus = status;
                JsonObject response = new JsonObject();
                response.addProperty("ok", true);
                write(writer, response);
                return;
            }
            if ("server_command".equals(type)) {
                if (!AutoActionModules.enabled("ai_agent")) { write(writer, error("agent_module_disabled")); return; }
                if (!AutoActionModules.enabled("economy_assistant")) { write(writer, error("economy_assistant_disabled")); return; }
                String command = request.has("command") ? request.get("command").getAsString().toLowerCase() : "";
                if (!Set.of("bal", "ah", "shop", "baltop").contains(command)) {
                    write(writer, error("command_not_allowlisted")); return;
                }
                CHAT_COMMANDS.offer(command);
                JsonObject response = new JsonObject(); response.addProperty("ok", true); response.addProperty("queued", true); write(writer, response); return;
            }
            if ("check_balance".equals(type)) {
                if (!AutoActionModules.enabled("ai_agent")) { write(writer, error("agent_module_disabled")); return; }
                if (!AutoActionModules.enabled("economy_assistant")) { write(writer, error("economy_assistant_disabled")); return; }
                latestBalanceMessage = "";
                CHAT_COMMANDS.offer("bal");
                JsonObject response = new JsonObject(); response.addProperty("ok", true); response.addProperty("queued", true); write(writer, response); return;
            }
            if ("close_container".equals(type)) {
                if (!AutoActionModules.enabled("auto_sell")
                        && !AutoActionModules.enabled("economy_assistant")) {
                    write(writer, error("container_close_disabled"));
                    return;
                }
                if (!AutoActionModules.enabled("ai_agent")) {
                    write(writer, error("agent_module_disabled"));
                    return;
                }
                int containerId = request.has("containerId") ? request.get("containerId").getAsInt() : -1;
                if (containerId < 0) {
                    write(writer, error("invalid_container_close"));
                    return;
                }
                GUI_CLOSES.offer(containerId);
                JsonObject response = new JsonObject();
                response.addProperty("ok", true);
                response.addProperty("queued", true);
                write(writer, response);
                return;
            }
            if ("click_slot".equals(type)) {
                if (!AutoActionModules.enabled("auto_sell")) {
                    write(writer, error("auto_sell_disabled"));
                    return;
                }
                if (!AutoActionModules.enabled("ai_agent")) {
                    write(writer, error("agent_module_disabled"));
                    return;
                }
                int slot = request.has("slot") ? request.get("slot").getAsInt() : -1;
                int button = request.has("button") ? request.get("button").getAsInt() : 0;
                int containerId = request.has("containerId") ? request.get("containerId").getAsInt() : -1;
                if (slot < 0 || slot >= 128 || button < 0 || button > 1 || containerId < 0) {
                    write(writer, error("invalid_container_click"));
                    return;
                }
                GUI_CLICKS.offer(new GuiClick(containerId, slot, button));
                JsonObject response = new JsonObject();
                response.addProperty("ok", true);
                response.addProperty("queued", true);
                write(writer, response);
                return;
            }
            if ("action".equals(type)) {
                if (!AutoActionModules.enabled("ai_agent")) {
                    write(writer, error("agent_module_disabled"));
                    return;
                }
                Set<String> keys = new HashSet<>();
                if (request.has("keys") && request.get("keys").isJsonArray()) {
                    JsonArray array = request.getAsJsonArray("keys");
                    for (int i = 0; i < Math.min(array.size(), 6); i++) {
                        String key = array.get(i).getAsString();
                        if (ALLOWED_KEYS.contains(key)) keys.add(key);
                    }
                }
                // Enforce each gameplay feature's toggle at the Java boundary, not only in Python.
                keys.removeIf(key -> switch (key) {
                    case "forward", "back", "left", "right", "jump", "sprint", "sneak" ->
                            !AutoActionModules.enabled("auto_walk");
                    case "attack", "use" -> !AutoActionModules.enabled("mob_combat");
                    default -> true;
                });
                int ticks = request.has("ticks") ? request.get("ticks").getAsInt() : 1;
                ticks = Math.max(1, Math.min(10, ticks));
                boolean mayTurn = keys.stream().anyMatch(key ->
                        Set.of("forward", "back", "left", "right", "jump", "sprint").contains(key))
                        || (keys.contains("attack") && AutoActionModules.enabled("mob_combat"));
                Float yaw = mayTurn && request.has("yaw") ? request.get("yaw").getAsFloat() : null;
                Float pitch = yaw != null && request.has("pitch") ? request.get("pitch").getAsFloat() : null;
                if ((yaw == null) != (pitch == null)
                        || (yaw != null && (!Float.isFinite(yaw) || !Float.isFinite(pitch)
                        || pitch < -90.0f || pitch > 90.0f))) {
                    write(writer, error("invalid_look_target"));
                    return;
                }
                COMMANDS.offer(new AgentCommand(Set.copyOf(keys), ticks, yaw, pitch));
                JsonObject response = new JsonObject();
                response.addProperty("ok", true);
                response.addProperty("queued", true);
                write(writer, response);
                return;
            }
            write(writer, error("unknown_type"));
        }
    }

    private static JsonObject error(String message) {
        JsonObject response = new JsonObject();
        response.addProperty("ok", false);
        response.addProperty("error", message);
        return response;
    }

    private static void write(BufferedWriter writer, JsonObject value) throws IOException {
        writer.write(GSON.toJson(value));
        writer.newLine();
        writer.flush();
    }

    private static boolean constantTimeEquals(String expected, String supplied) {
        if (expected == null || supplied == null) return false;
        return MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
                supplied.getBytes(StandardCharsets.UTF_8));
    }

    private static String loadOrCreateToken() throws IOException {
        Files.createDirectories(TOKEN_FILE.getParent());
        if (Files.exists(TOKEN_FILE)) {
            String existing = Files.readString(TOKEN_FILE, StandardCharsets.UTF_8).trim();
            if (!existing.isEmpty()) return existing;
        }
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        String created = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        Files.writeString(TOKEN_FILE, created, StandardCharsets.UTF_8);
        return created;
    }

    private record AgentCommand(Set<String> keys, int ticks, Float yaw, Float pitch) {}
    private record GuiClick(int containerId, int slot, int button) {}
}
