package dev.zunox.autoaction;

import com.google.gson.JsonObject;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.List;

public final class AutoActionScreen extends Screen {
    private static final int BG = 0xF20A1020;
    private static final int PANEL = 0xF2121E32;
    private static final int PANEL_ALT = 0xF018263D;
    private static final int NEON = 0xFF65FF9A;
    private static final int MUTED = 0xFF91A4B8;
    private static final int WHITE = 0xFFF1F5FA;

    private AutoActionModules.Category selected = AutoActionModules.Category.NAVIGATION;
    private int categoryOffset;
    private int moduleOffset;
    private List<AutoActionModules.Category> categories = List.of();
    private List<AutoActionModules.Module> visibleModules = List.of();

    public AutoActionScreen() { super(Component.literal("AutoAction")); }

    private int panelWidth() { return Math.max(1, Math.min(780, width - 16)); }
    private int panelHeight() { return Math.max(1, Math.min(500, height - 16)); }
    private int left() { return (width - panelWidth()) / 2; }
    private int top() { return (height - panelHeight()) / 2; }
    private int categoryRows() { return Math.max(1, (panelHeight() - 142) / 31); }
    private int moduleRows() { return Math.max(1, (panelHeight() - 178) / 52); }

    @Override
    protected void init() {
        clearWidgets();
        categories = List.of(AutoActionModules.Category.values());
        categoryOffset = Math.max(0, Math.min(categoryOffset, Math.max(0, categories.size() - categoryRows())));
        int left = left();
        int top = top();
        int width = panelWidth();
        int height = panelHeight();
        int sidebarWidth = Math.max(104, Math.min(150, width / 5));
        int mainX = left + sidebarWidth + 18;
        int mainWidth = width - sidebarWidth - 36;
        int moduleWidth = Math.max(90, Math.min(360, (mainWidth * 56) / 100));
        int sideX = mainX + moduleWidth + 12;
        int sideWidth = Math.max(105, left + width - sideX - 14);

        int rows = categoryRows();
        for (int i = 0; i < rows && categoryOffset + i < categories.size(); i++) {
            AutoActionModules.Category category = categories.get(categoryOffset + i);
            addRenderableWidget(Button.builder(Component.literal(categoryLabel(category)),
                    button -> { selected = category; moduleOffset = 0; rebuildWidgets(); })
                    .bounds(left + 10, top + 58 + i * 31, sidebarWidth - 16, 24).build());
        }

        visibleModules = AutoActionModules.all().values().stream()
                .filter(module -> module.category() == selected).toList();
        moduleOffset = Math.max(0, Math.min(moduleOffset, Math.max(0, visibleModules.size() - moduleRows())));
        int moduleCount = moduleRows();
        for (int i = 0; i < moduleCount && moduleOffset + i < visibleModules.size(); i++) {
            AutoActionModules.Module module = visibleModules.get(moduleOffset + i);
            int y = top + 82 + i * 52;
            addRenderableWidget(Button.builder(
                    Component.literal(module.name() + (AutoActionModules.enabled(module.id()) ? "   ON" : "   OFF")),
                    button -> { AutoActionModules.toggle(module.id()); rebuildWidgets(); })
                    .bounds(mainX, y, moduleWidth, 25).build());
        }

        addRenderableWidget(Button.builder(Component.literal("ALLE STOPPEN"), button -> {
            for (String id : AutoActionModules.all().keySet()) AutoActionModules.setEnabled(id, false);
            rebuildWidgets();
        }).bounds(mainX, top + height - 43, Math.min(130, moduleWidth), 25).build());
        addRenderableWidget(Button.builder(Component.literal("SCHLIESSEN"), button -> onClose())
                .bounds(left + width - 126, top + height - 43, 112, 25).build());
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        int left = left(), top = top(), width = panelWidth(), height = panelHeight();
        int sidebarWidth = Math.max(104, Math.min(150, width / 5));
        int mainX = left + sidebarWidth + 18;
        int mainWidth = width - sidebarWidth - 36;
        int moduleWidth = Math.max(90, Math.min(360, (mainWidth * 56) / 100));
        int sideX = mainX + moduleWidth + 12;

        graphics.fill(0, 0, this.width, this.height, 0xA9000000);
        graphics.fill(left, top, left + width, top + height, BG);
        graphics.fill(left, top, left + width, top + 3, NEON);
        graphics.fill(left + 8, top + 48, left + sidebarWidth, top + height - 54, PANEL_ALT);
        graphics.fill(mainX - 8, top + 48, sideX - 6, top + height - 54, PANEL);
        graphics.fill(sideX, top + 48, left + width - 10, top + height - 54, PANEL_ALT);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        super.extractRenderState(graphics, mouseX, mouseY, delta);
        int left = left(), top = top(), width = panelWidth(), height = panelHeight();
        int sidebarWidth = Math.max(104, Math.min(150, width / 5));
        int mainX = left + sidebarWidth + 18;
        int mainWidth = width - sidebarWidth - 36;
        int moduleWidth = Math.max(90, Math.min(360, (mainWidth * 56) / 100));
        int sideX = mainX + moduleWidth + 12;
        int sideWidth = Math.max(1, left + width - sideX - 14);
        int sideTextChars = Math.max(10, sideWidth / 6);

        graphics.text(font, "AUTOACTION", left + 18, top + 14, WHITE, false);
        graphics.text(font, "CONTROL CENTER  /  LIVE", left + 150, top + 17, NEON, false);
        int active = 0;
        for (String id : AutoActionModules.all().keySet()) if (AutoActionModules.enabled(id)) active++;
        graphics.text(font, active + " AKTIV  /  " + AutoActionModules.all().size() + " MODULE", left + width - 190, top + 17, MUTED, false);
        graphics.text(font, "KATEGORIEN  ↕", left + 16, top + 51, MUTED, false);
        graphics.text(font, categoryLabel(selected).toUpperCase(), mainX, top + 54, NEON, false);
        graphics.text(font, "MODULE  ↕", mainX, top + 68, MUTED, false);

        for (int i = 0; i < visibleModules.size(); i++) {
            if (i < moduleOffset || i >= moduleOffset + moduleRows()) continue;
            AutoActionModules.Module module = visibleModules.get(i);
            int y = top + 110 + (i - moduleOffset) * 52;
            graphics.text(font, trim(module.description(), Math.max(12, moduleWidth / 6)),
                    mainX + 2, y, MUTED, false);
        }

        JsonObject state = AgentBridge.dashboardState();
        JsonObject status = AgentBridge.dashboardStatus();
        boolean inWorld = state.has("inWorld") && state.get("inWorld").getAsBoolean();
        String mode = text(status, "mode", text(state, "economyMode", "unbekannt"));
        String server = text(state, "serverId", "Kein Server");
        graphics.text(font, "LIVE-STATUS", sideX + 10, top + 55, NEON, false);
        graphics.text(font, inWorld ? "WELT VERBUNDEN" : "WARTET AUF WELT", sideX + 10, top + 76,
                inWorld ? NEON : MUTED, false);
        graphics.text(font, trim(server, sideTextChars), sideX + 10, top + 94, WHITE, false);
        graphics.text(font, "KI-SCHRITT", sideX + 10, top + 122, NEON, false);
        drawLines(graphics, text(status, "step", "Noch kein Agent-Schritt"), sideX + 10, top + 140, 17, 2, left + width - 10);
        graphics.text(font, "AKTION", sideX + 10, top + 180, NEON, false);
        graphics.text(font, trim(text(status, "action", "Wartet auf Agent"), sideTextChars), sideX + 10, top + 198, WHITE, false);
        graphics.text(font, "KURZBEGRÜNDUNG", sideX + 10, top + 222, NEON, false);
        drawLines(graphics, text(status, "reason", "Sobald der Agent arbeitet, erscheint hier die Schritt-Zusammenfassung."),
                sideX + 10, top + 240, 16, 3, left + width - 10);

        if ("economy".equalsIgnoreCase(mode)) {
            graphics.text(font, "WIRTSCHAFT", sideX + 10, top + height - 104, NEON, false);
            graphics.text(font, "Kontostand: " + trim(text(status, "balance", text(state, "balanceMessage", "unbekannt")), sideTextChars - 4),
                    sideX + 10, top + height - 84, WHITE, false);
            graphics.text(font, "AH " + feature(status, "ah") + "  SHOP " + feature(status, "shop"),
                    sideX + 10, top + height - 66, MUTED, false);
            graphics.text(font, "BALTOP " + feature(status, "baltop"), sideX + 10, top + height - 49, MUTED, false);
        } else {
            graphics.text(font, "SURVIVAL  ·  KI-SCHRITTE", sideX + 10, top + height - 82, NEON, false);
            graphics.text(font, "Keine Economy-Statistiken in diesem Modus.", sideX + 10, top + height - 60, MUTED, false);
        }

        graphics.text(font, "ALT GR  •  SCROLLEN ZUM NAVIGIEREN", left + 16, top + height - 25, MUTED, false);
    }

    private void drawLines(GuiGraphicsExtractor graphics, String value, int x, int y, int lineHeight, int maxLines, int rightEdge) {
        int maxChars = Math.max(12, (rightEdge - x - 12) / 6);
        String remaining = value == null ? "" : value;
        for (int i = 0; i < maxLines && !remaining.isEmpty(); i++) {
            String line = remaining.length() > maxChars ? remaining.substring(0, maxChars) : remaining;
            graphics.text(font, line, x, y + i * lineHeight, WHITE, false);
            remaining = remaining.length() > line.length() ? remaining.substring(line.length()).stripLeading() : "";
        }
    }

    private static String text(JsonObject object, String key, String fallback) {
        try { return object != null && object.has(key) ? object.get(key).getAsString() : fallback; }
        catch (RuntimeException ignored) { return fallback; }
    }
    private static String number(JsonObject object, String key) {
        try { return object != null && object.has(key) ? String.format(java.util.Locale.ROOT, "%.1f", object.get(key).getAsDouble()) : "--"; }
        catch (RuntimeException ignored) { return "--"; }
    }
    private static String coordinate(JsonObject object, String key) {
        try { return object != null && object.has(key) ? String.format(java.util.Locale.ROOT, "%.0f", object.get(key).getAsDouble()) : "--"; }
        catch (RuntimeException ignored) { return "--"; }
    }
    private static String feature(JsonObject status, String key) {
        String value = text(status, key, "offen");
        return switch (value) { case "available" -> "OK"; case "unavailable" -> "NEIN"; case "unknown" -> "?"; default -> "…"; };
    }
    private static String trim(String value, int max) {
        if (value == null) return "";
        return value.length() <= max ? value : value.substring(0, Math.max(0, max - 1)) + "…";
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        int left = left(), top = top();
        int sidebarWidth = Math.max(104, Math.min(150, panelWidth() / 5));
        int mainX = left + sidebarWidth + 18;
        if (mouseX >= left && mouseX <= left + sidebarWidth && mouseY >= top + 48 && mouseY <= top + panelHeight() - 50) {
            int max = Math.max(0, categories.size() - categoryRows());
            categoryOffset = Math.max(0, Math.min(max, categoryOffset - (int) Math.signum(verticalAmount * 2.0)));
            rebuildWidgets();
            return true;
        }
        int sidebarWidthForScroll = Math.max(104, Math.min(150, panelWidth() / 5));
        int moduleLeft = left + sidebarWidthForScroll + 10;
        int mainWidthForScroll = panelWidth() - sidebarWidthForScroll - 36;
        int moduleWidthForScroll = Math.max(90, Math.min(360, (mainWidthForScroll * 56) / 100));
        int moduleRight = moduleLeft + moduleWidthForScroll;
        if (mouseX >= moduleLeft && mouseX <= Math.max(moduleLeft, moduleRight)
                && mouseY >= top + 76 && mouseY <= top + panelHeight() - 50) {
            int max = Math.max(0, visibleModules.size() - moduleRows());
            moduleOffset = Math.max(0, Math.min(max, moduleOffset - (int) Math.signum(verticalAmount * 2.0)));
            rebuildWidgets();
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    private static String categoryLabel(AutoActionModules.Category category) {
        return switch (category) {
            case PLAYER -> "Player";
            case NAVIGATION -> "Navigation";
            case MOVEMENT -> "Movement";
            case INVENTORY -> "Inventory";
            case ECONOMY -> "Economy";
            case COMBAT -> "Combat";
            case PROGRESSION -> "Skill Tree";
            case HUD -> "HUD";
            case SAFETY -> "Safety";
        };
    }

    @Override public void onClose() { net.minecraft.client.Minecraft.getInstance().gui.setScreen(null); }
    @Override public boolean isPauseScreen() { return false; }
}
