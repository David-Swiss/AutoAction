package dev.zunox.autoaction;

import com.google.gson.JsonObject;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.Comparator;
import java.util.List;

/** Compact, responsive control screen. All module buttons change persisted module state. */
public final class AutoActionScreen extends Screen {
    private static final int BG = 0xF20A0F1B;
    private static final int PANEL = 0xF2162233;
    private static final int PANEL_DARK = 0xF2101927;
    private static final int BORDER = 0xFF29394D;
    private static final int ACCENT = 0xFF68F0A0;
    private static final int TEXT = 0xFFF1F5FA;
    private static final int MUTED = 0xFF9AAABD;

    private AutoActionModules.Category selected = AutoActionModules.Category.NAVIGATION;
    private int moduleOffset;
    private double scrollRemainder;
    private List<AutoActionModules.Module> visibleModules = List.of();

    public AutoActionScreen() { super(Component.literal("AutoAction")); }

    private int panelWidth() { return Math.max(1, Math.min(1040, width - 24)); }
    private int panelHeight() { return Math.max(1, Math.min(650, height - 24)); }
    private int left() { return (width - panelWidth()) / 2; }
    private int top() { return (height - panelHeight()) / 2; }
    private int sidebarWidth() { return Math.max(116, Math.min(174, panelWidth() / 5)); }
    private int contentTop() { return top() + 104; }
    private int footerY() { return top() + panelHeight() - 42; }
    private int rowHeight() { return 54; }
    private int moduleRows() { return Math.max(1, (footerY() - contentTop() - 12) / rowHeight()); }
    private int moduleX() { return left() + sidebarWidth() + 18; }
    private int moduleWidth() { return Math.max(170, panelWidth() - sidebarWidth() - 350); }
    private int statusX() { return moduleX() + moduleWidth() + 14; }
    private int statusWidth() { return Math.max(150, left() + panelWidth() - statusX() - 14); }

    @Override
    protected void init() {
        clearWidgets();
        int l = left(), t = top(), sw = sidebarWidth();
        int categoryY = t + 78;
        int categoryH = Math.max(22, Math.min(28, (footerY() - categoryY - 8) / AutoActionModules.Category.values().length));
        int categoryGap = 4;
        int categoryButtonH = Math.max(20, categoryH - categoryGap);
        int idx = 0;
        for (AutoActionModules.Category category : AutoActionModules.Category.values()) {
            int y = categoryY + idx++ * categoryH;
            if (y + categoryButtonH > footerY() - 4) break;
            addRenderableWidget(Button.builder(Component.literal(categoryLabel(category)),
                    b -> { selected = category; moduleOffset = 0; rebuildWidgets(); })
                    .bounds(l + 12, y, sw - 24, categoryButtonH).build());
        }

        visibleModules = AutoActionModules.all().values().stream()
                .filter(m -> m.category() == selected)
                .sorted(Comparator.comparing(AutoActionModules.Module::name, String.CASE_INSENSITIVE_ORDER))
                .toList();
        moduleOffset = Math.max(0, Math.min(moduleOffset, Math.max(0, visibleModules.size() - moduleRows())));
        int mx = moduleX(), mw = moduleWidth();
        for (int row = 0; row < moduleRows() && moduleOffset + row < visibleModules.size(); row++) {
            AutoActionModules.Module module = visibleModules.get(moduleOffset + row);
            int y = contentTop() + row * rowHeight();
            String state = AutoActionModules.enabled(module.id()) ? "  •  EIN" : "  •  AUS";
            addRenderableWidget(Button.builder(Component.literal(module.name() + state),
                    b -> { AutoActionModules.toggle(module.id()); rebuildWidgets(); })
                    .bounds(mx, y, mw, 27).build());
        }

        addRenderableWidget(Button.builder(Component.literal("ALLE MODULE STOPPEN"), b -> {
            for (String id : AutoActionModules.all().keySet()) AutoActionModules.setEnabled(id, false);
            rebuildWidgets();
        }).bounds(l + 12, footerY(), Math.min(190, sw + 10), 27).build());
        addRenderableWidget(Button.builder(Component.literal("SCHLIESSEN"), b -> onClose())
                .bounds(l + panelWidth() - 126, footerY(), 112, 27).build());
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        int l = left(), t = top(), w = panelWidth(), h = panelHeight();
        int sw = sidebarWidth(), mx = moduleX(), mw = moduleWidth(), sx = statusX();
        g.fill(0, 0, width, height, 0xB9000000);
        g.fill(l, t, l + w, t + h, BG);
        g.fill(l, t, l + w, t + 3, ACCENT);
        g.fill(l + 1, t + 1, l + w - 1, t + 61, PANEL_DARK);
        g.fill(l + 10, t + 68, l + sw, footerY() - 8, PANEL);
        g.fill(mx - 8, t + 68, mx + mw + 8, footerY() - 8, PANEL);
        g.fill(sx, t + 68, l + w - 10, footerY() - 8, PANEL_DARK);
        g.fill(l + 10, t + 66, l + w - 10, t + 67, BORDER);
        g.fill(l + 10, footerY() - 7, l + w - 10, footerY() - 6, BORDER);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        super.extractRenderState(g, mouseX, mouseY, delta);
        int l = left(), t = top(), w = panelWidth(), h = panelHeight();
        int mx = moduleX(), mw = moduleWidth(), sx = statusX(), sw = statusWidth();
        g.text(font, "AUTOACTION", l + 18, t + 16, TEXT, false);
        g.text(font, "CONTROL PANEL", l + 18, t + 34, ACCENT, false);
        int enabled = 0;
        for (String id : AutoActionModules.all().keySet()) if (AutoActionModules.enabled(id)) enabled++;
        String count = enabled + " / " + AutoActionModules.all().size() + " MODULE AKTIV";
        g.text(font, fit(count, Math.max(90, w - 230)), l + w - font.width(count) - 18, t + 24, MUTED, false);

        g.text(font, "BEREICHE", l + 18, t + 72, MUTED, false);
        g.text(font, categoryLabel(selected).toUpperCase(), mx, t + 72, ACCENT, false);
        g.text(font, "MODULE  ·  " + visibleModules.size(), mx, t + 88, MUTED, false);
        for (int row = 0; row < moduleRows() && moduleOffset + row < visibleModules.size(); row++) {
            AutoActionModules.Module m = visibleModules.get(moduleOffset + row);
            int y = contentTop() + row * rowHeight() + 31;
            drawWrapped(g, m.description(), mx + 4, y, Math.max(80, mw - 10), 2, MUTED);
        }
        if (visibleModules.isEmpty()) g.text(font, "Keine Module in diesem Bereich.", mx + 8, contentTop() + 8, MUTED, false);

        JsonObject state = AgentBridge.dashboardState();
        JsonObject status = AgentBridge.dashboardStatus();
        boolean inWorld = state.has("inWorld") && state.get("inWorld").getAsBoolean();
        String mode = read(status, "mode", read(state, "economyMode", "survival"));
        g.text(font, "LIVE-ÜBERSICHT", sx + 12, t + 72, ACCENT, false);
        g.text(font, inWorld ? "WELT VERBUNDEN" : "WARTET AUF WELT", sx + 12, t + 94, inWorld ? ACCENT : MUTED, false);
        drawWrapped(g, read(state, "serverId", "Kein Server verbunden"), sx + 12, t + 112, sw - 24, 2, TEXT);
        g.text(font, "AKTUELLER KI-SCHRITT", sx + 12, t + 158, ACCENT, false);
        drawWrapped(g, read(status, "step", "Noch keine Agent-Daten"), sx + 12, t + 176, sw - 24, 3, TEXT);
        g.text(font, "AKTION", sx + 12, t + 236, ACCENT, false);
        drawWrapped(g, read(status, "action", "Agent wartet"), sx + 12, t + 254, sw - 24, 2, TEXT);
        g.text(font, "SCHRITT-INFO", sx + 12, t + 300, ACCENT, false);
        drawWrapped(g, read(status, "reason", "Hier erscheint eine kurze Erklärung zum aktuellen Schritt."),
                sx + 12, t + 318, sw - 24, 4, MUTED);

        if ("economy".equalsIgnoreCase(mode)) {
            g.text(font, "ECONOMY", sx + 12, t + h - 105, ACCENT, false);
            drawWrapped(g, "Kontostand: " + read(status, "balance", read(state, "balanceMessage", "unbekannt")),
                    sx + 12, t + h - 85, sw - 24, 2, TEXT);
            g.text(font, "AH " + feature(status, "ah") + "   SHOP " + feature(status, "shop"),
                    sx + 12, t + h - 49, MUTED, false);
            g.text(font, "BALTOP " + feature(status, "baltop"), sx + 12, t + h - 32, MUTED, false);
        } else {
            g.text(font, "SURVIVAL  ·  KI-SCHRITTE", sx + 12, t + h - 58, ACCENT, false);
            drawWrapped(g, "Economy-Anzeigen sind in diesem Modus ausgeblendet.",
                    sx + 12, t + h - 39, sw - 24, 2, MUTED);
        }
        String footer = "MAUSRAD: LISTE SCROLLEN";
        g.text(font, footer, mx, t + h - 24, MUTED, false);
    }

    private void drawWrapped(GuiGraphicsExtractor g, String value, int x, int y, int maxWidth, int maxLines, int color) {
        String rest = value == null ? "" : value.replace('\n', ' ').strip();
        for (int line = 0; line < maxLines && !rest.isEmpty(); line++) {
            int end = rest.length();
            while (end > 1 && font.width(rest.substring(0, end)) > maxWidth) end--;
            if (end < rest.length()) {
                int space = rest.lastIndexOf(' ', end);
                if (space > 0) end = space;
            }
            String part = rest.substring(0, end).strip();
            g.text(font, part, x, y + line * 12, color, false);
            rest = rest.substring(end).stripLeading();
        }
    }

    private String fit(String value, int maxWidth) {
        String result = value;
        while (!result.isEmpty() && font.width(result) > maxWidth) result = result.substring(0, result.length() - 1);
        return result;
    }

    private static String read(JsonObject obj, String key, String fallback) {
        try { return obj != null && obj.has(key) ? obj.get(key).getAsString() : fallback; }
        catch (RuntimeException ignored) { return fallback; }
    }
    private static String feature(JsonObject obj, String key) {
        return switch (read(obj, key, "unknown")) {
            case "available" -> "OK"; case "unavailable" -> "NEIN"; default -> "?";
        };
    }
    private static String categoryLabel(AutoActionModules.Category c) {
        return switch (c) {
            case PLAYER -> "Spieler";
            case NAVIGATION -> "Navigation";
            case MOVEMENT -> "Bewegung";
            case INVENTORY -> "Inventar";
            case ECONOMY -> "Wirtschaft";
            case COMBAT -> "Mob-Abwehr";
            case PROGRESSION -> "Skill Tree";
            case HUD -> "HUD";
            case SAFETY -> "Sicherheit";
        };
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        int l = left(), t = top();
        boolean overModuleList = mouseX >= moduleX() - 8 && mouseX <= moduleX() + moduleWidth() + 8
                && mouseY >= contentTop() - 6 && mouseY < footerY() - 8;
        boolean overCategories = mouseX >= l + 10 && mouseX <= l + sidebarWidth()
                && mouseY >= t + 68 && mouseY < footerY() - 8;
        if (overModuleList) {
            scrollRemainder += verticalAmount;
            int steps = (int) scrollRemainder;
            if (steps != 0) {
                moduleOffset = Math.max(0, Math.min(Math.max(0, visibleModules.size() - moduleRows()), moduleOffset - steps));
                scrollRemainder -= steps;
                rebuildWidgets();
            }
            return true;
        }
        if (overCategories) {
            AutoActionModules.Category[] all = AutoActionModules.Category.values();
            int current = selected.ordinal();
            scrollRemainder += verticalAmount;
            int steps = (int) scrollRemainder;
            if (steps != 0) {
                selected = all[Math.max(0, Math.min(all.length - 1, current - steps))];
                moduleOffset = 0;
                scrollRemainder -= steps;
                rebuildWidgets();
            }
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    @Override public void onClose() { net.minecraft.client.Minecraft.getInstance().gui.setScreen(null); }
    @Override public boolean isPauseScreen() { return false; }
}
