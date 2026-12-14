package dev.zunox.autoaction;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

public final class AutoActionClient implements ClientModInitializer {
    private static KeyMapping openMenuKey;

    @Override
    public void onInitializeClient() {
        KeyMapping.Category category = KeyMapping.Category.register(IdentifierHelper.id("general"));
        // SDL3 scancode 230 = Right Alt (AltGr on most German keyboard layouts).
        openMenuKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.autoaction.open_menu", InputConstants.Type.KEYBOARD, 230, category
        ));
        AutoActionConfig.load();
        AgentBridge.start();
        // Respect the persisted AI Agent toggle. The default is enabled only for a fresh config.
        if (AutoActionModules.enabled("ai_agent")) AgentProcessManager.start();
        AutoUpdater.start();
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> AgentBridge.recordBalanceMessage(message.getString()));
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
            AgentProcessManager.stop();
            AgentBridge.stop();
        });
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (openMenuKey.consumeClick()) {
                if (client.gui.screen() == null) client.gui.setScreen(new AutoActionScreen());
            }
            AutoActionModules.tick(client);
        });
    }

    public static Minecraft client() { return Minecraft.getInstance(); }
}
