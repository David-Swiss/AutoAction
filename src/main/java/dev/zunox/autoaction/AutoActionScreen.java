package dev.zunox.autoaction;

import com.google.gson.JsonObject;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.Comparator;
import java.util.List;

/**
 * Lunar-inspired AutoAction control center.
 * Custom-drawn cards and switches keep the layout independent from vanilla button styling.
 */
public final class AutoActionScreen extends Screen {
    private static final int OVERLAY = 0xB9000000;
    private static final int WINDOW = 0xF20B0D12;
    private static final int HEADER = 0xF212151D;
    private static final int SIDEBAR = 0xF20F121A;
    private static final int CARD = 0xF21A1E29;
    private static final int CARD_HOVER = 0xF2252B39;
    private static final int BORDER = 0xFF2B3140;
    private static final int ACCENT = 0xFF67E6A5;
    private static final int TEXT = 0xFFF2F4F8;
    private static final int MUTED = 0xFF9AA3B2;
    private static final int OFF = 0xFF515968;

    private AutoActionModules.Category selected = AutoActionModules.Category.NAVIGATION;
    private List<AutoActionModules.Module> visibleModules = List.of();

    public AutoActionScreen() { super(Component.literal("AutoAction")); }

    private int panelW() { return Math.max(1, Math.min(1120, width - 24)); }
    private int panelH() { return Math.max(1, Math.min(700, height - 24)); }
    private int left() { return (width - panelW()) / 2; }
    private int top() { return (height - panelH()) / 2; }
    private int headerH() { return 66; }
    private int footerH() { return 48; }
    private int sideW() { return Math.min(190, Math.max(142, panelW() / 5)); }
    private int sideX() { return left() + 12; }
    private int sideY() { return top() + headerH() + 12; }
    private int sideH() { return panelH() - headerH() - footerH() - 24; }
    private boolean showStatus() { return panelW() >= 850 && panelH() >= 560; }
    private int statusW() { return showStatus() ? Math.max(210, Math.min(270, panelW() / 4)) : 0; }
    private int mainX() { return left() + sideW() + 30; }
    private int mainW() { return panelW() - sideW() - statusW() - (showStatus() ? 58 : 42); }
    private int statusX() { return mainX() + mainW() + 14; }
    private int mainY() { return top() + 108; }
    private int mainBottom() { return top() + panelH() - footerH() - 12; }
    private int moduleRowH() { return Math.min(42, Math.max(36, (mainBottom() - mainY() - 8) / 5)); }
    private int moduleRows() { return Math.max(1, (mainBottom() - mainY() - 8) / moduleRowH()); }
    private int categoryRowH() { return Math.min(30, Math.max(22, (sideH() - 48) / Math.max(1, categoryRows()))); }
    private int categoryRows() { return AutoActionModules.Category.values().length; }

    private void refreshModules() {
        visibleModules = AutoActionModules.all().values().stream()
                .filter(m -> m.category() == selected)
                .sorted(Comparator.comparing(AutoActionModules.Module::name, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    @Override
    protected void init() {
        refreshModules();
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        int l = left(), t = top(), w = panelW(), h = panelH();
        g.fill(0, 0, width, height, OVERLAY);
        g.fill(l, t, l + w, t + h, WINDOW);
        g.fill(l, t, l + w, t + headerH(), HEADER);
        g.fill(l, t + headerH() - 1, l + w, t + headerH(), BORDER);
        g.fill(sideX(), sideY(), sideX() + sideW(), sideY() + sideH(), SIDEBAR);
        g.fill(sideX() + sideW(), sideY(), sideX() + sideW() + 1, sideY() + sideH(), BORDER);
        if (showStatus()) {
            g.fill(statusX() - 8, sideY(), statusX() + statusW(), sideY() + sideH(), SIDEBAR);
            g.fill(statusX() - 9, sideY(), statusX() - 8, sideY() + sideH(), BORDER);
        }
        g.fill(l, t + h - footerH(), l + w, t + h, HEADER);
        g.fill(l, t + h - footerH(), l + w, t + h - footerH() + 1, BORDER);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        super.extractRenderState(g, mouseX, mouseY, delta);
        int l = left(), t = top(), w = panelW(), h = panelH();
        g.fill(l + 18, t + 17, l + 21, t + 48, ACCENT);
        g.text(font, "AUTOACTION", l + 32, t + 17, TEXT, false);
        String agentBadge = "KI-AGENT: " + AgentProcessManager.status();
        g.text(font, agentBadge, l + 32, t + 35, agentBadge.contains("läuft") ? ACCENT : MUTED, false);

        int active = 0;
        int available = 0;
        for (String id : AutoActionModules.all().keySet()) {
            if (AutoActionModules.implemented(id)) {
                available++;
                if (AutoActionModules.enabled(id)) active++;
            }
        }
        String summary = active + " / " + available + " VERFÜGBARE MODULE AKTIV";
        if (w >= 760) {
            g.text(font, summary, l + w - font.width(summary) - 20, t + 22, ACCENT, false);
        }
        String updaterLabel = "AUTO-UPDATE: " + (AutoUpdater.enabled() ? "AN" : "AUS");
        int updaterColor = AutoUpdater.enabled() ? ACCENT : MUTED;
        g.text(font, updaterLabel, l + w - font.width(updaterLabel) - 20, t + 43, updaterColor, false);
        if (w < 760) {
            String compactSummary = active + "/" + available + " MODULE AKTIV";
            g.text(font, compactSummary, l + w - font.width(compactSummary) - 20, t + 22, ACCENT, false);
        }

        drawSidebar(g, mouseX, mouseY);
        drawModules(g, mouseX, mouseY);
        if (showStatus()) drawStatus(g);
        g.text(font, "AUTOACTION  •  " + "26.3", l + 18, t + h - 29, MUTED, false);
        drawAction(g, l + w - 206, t + h - 37, 184, 25, "ALLE MODULE AUS", true,
                mouseX, mouseY);
        g.text(font, "ESC  SCHLIESSEN", l + w - 355, t + h - 29, MUTED, false);
    }

    private void drawSidebar(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        int x = sideX() + 12, y = sideY() + 14;
        g.text(font, "NAVIGATION", x, y, MUTED, false);
        AutoActionModules.Category[] categories = AutoActionModules.Category.values();
        for (int i = 0; i < categoryRows() && i < categories.length; i++) {
            AutoActionModules.Category c = categories[i];
            int cy = sideY() + 38 + i * categoryRowH();
            boolean selectedRow = c == selected;
            int rowH = categoryRowH();
            boolean hover = inside(mouseX, mouseY, x - 6, cy - 4, sideW() - 24, rowH);
            if (selectedRow) {
                g.fill(x - 7, cy - 4, x + sideW() - 30, cy + rowH - 4, 0xFF26352F);
                g.fill(x - 7, cy - 4, x - 4, cy + rowH - 4, ACCENT);
            } else if (hover) {
                g.fill(x - 7, cy - 4, x + sideW() - 30, cy + rowH - 4, CARD_HOVER);
            }
            g.text(font, categoryLabel(c), x + 4, cy + Math.max(2, (rowH - 10) / 2), selectedRow ? ACCENT : TEXT, false);
        }
    }

    private void drawModules(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        int x = mainX(), y = mainY(), w = mainW();
        refreshModules();
        g.text(font, categoryLabel(selected).toUpperCase(), x, top() + 78, TEXT, false);
        g.text(font, visibleModules.size() + " MODULE  •  STATUS UND STEUERUNG", x, top() + 91, MUTED, false);
        for (int i = 0; i < moduleRows() && i < visibleModules.size(); i++) {
            AutoActionModules.Module module = visibleModules.get(i);
            int cy = y + i * moduleRowH();
            boolean available = AutoActionModules.implemented(module.id());
            boolean enabled = available && AutoActionModules.enabled(module.id());
            boolean hover = inside(mouseX, mouseY, x, cy, w, 38);
            g.fill(x, cy, x + w, cy + 38, hover ? CARD_HOVER : CARD);
            g.fill(x, cy, x + w, cy + 1, BORDER);
            if (enabled) g.fill(x, cy + 1, x + 2, cy + 37, ACCENT);
            g.text(font, module.name(), x + 13, cy + 11, TEXT, false);
            drawWrapped(g, module.description(), x + 13, cy + 29, Math.max(60, w - 105), 2, MUTED);
            if (available) {
                String stateLabel = enabled ? "AN" : "AUS";
                g.text(font, stateLabel, x + w - 91, cy + 22, enabled ? ACCENT : MUTED, false);
                drawSwitch(g, x + w - 58, cy + 17, enabled);
            } else {
                int chipX = x + w - 91;
                g.fill(chipX, cy + 17, chipX + 78, cy + 38, 0xFF303542);
                g.text(font, "GEPLANT", chipX + 8, cy + 23, MUTED, false);
            }
        }
        if (visibleModules.isEmpty()) {
            g.text(font, "Keine Module in dieser Kategorie.", x + 8, y + 12, MUTED, false);
        }
    }

    private void drawStatus(GuiGraphicsExtractor g) {
        int x = statusX() + 12, y = sideY() + 14, w = statusW() - 24;
        JsonObject state = AgentBridge.dashboardState();
        JsonObject status = AgentBridge.dashboardStatus();
        boolean inWorld = state.has("inWorld") && state.get("inWorld").getAsBoolean();
        String mode = read(status, "mode", read(state, "economyMode", "survival"));
        g.text(font, "LIVE STATUS", x, y, MUTED, false);
        g.fill(x, y + 24, x + w, y + 62, CARD);
        g.fill(x, y + 24, x + 3, y + 62, inWorld ? ACCENT : OFF);
        g.text(font, inWorld ? "WELT VERBUNDEN" : "WARTE AUF WELT", x + 12, y + 31,
                inWorld ? ACCENT : MUTED, false);
        drawWrapped(g, read(state, "serverId", "Kein Server verbunden"), x + 12, y + 47, w - 22, 2, TEXT);

        String agentState = AgentProcessManager.status();
        g.text(font, "AGENT  " + agentState, x, y + 70,
                agentState.contains("läuft") ? ACCENT : MUTED, false);
        String updateState = AutoUpdater.status();
        g.text(font, "UPDATE  " + updateState, x, y + 84,
                updateState.startsWith("Aktuell") ? ACCENT : MUTED, false);
        g.text(font, "AUTO-UPDATE  •  " + (AutoUpdater.enabled() ? "AKTIV" : "PAUSIERT"), x, y + 101,
                AutoUpdater.enabled() ? ACCENT : MUTED, false);

        int cy = y + 114;
        drawStatusItem(g, "AKTUELLER SCHRITT", read(status, "step", "Noch keine Agent-Daten"), x, cy, w, 3);
        cy += 86;
        drawStatusItem(g, "AKTION", read(status, "action", "Agent wartet"), x, cy, w, 2);
        cy += 66;
        drawStatusItem(g, "BEGRÜNDUNG", read(status, "reason", "Hier erscheint die Erklärung zur aktuellen Aktion."),
                x, cy, w, 5);
        if ("economy".equalsIgnoreCase(mode)) {
            int bottom = sideY() + sideH() - 68;
            g.text(font, "ECONOMY", x, bottom, ACCENT, false);
            drawWrapped(g, "Kontostand: " + read(status, "balance",
                    read(state, "balanceMessage", "unbekannt")), x, bottom + 18, w, 2, TEXT);
            g.text(font, "AH " + feature(status, "ah") + "  SHOP " + feature(status, "shop")
                    + "  BALTOP " + feature(status, "baltop"), x, bottom + 43, MUTED, false);
        }
    }

    private void drawStatusItem(GuiGraphicsExtractor g, String title, String value,
                                int x, int y, int w, int lines) {
        g.text(font, title, x, y, ACCENT, false);
        drawWrapped(g, value, x, y + 18, w, lines, TEXT);
    }

    private void drawSwitch(GuiGraphicsExtractor g, int x, int y, boolean enabled) {
        int color = enabled ? ACCENT : OFF;
        g.fill(x, y, x + 43, y + 21, enabled ? 0xFF315B48 : 0xFF343B47);
        int knobX = enabled ? x + 25 : x + 3;
        g.fill(knobX, y + 3, knobX + 15, y + 18, color);
    }

    private void drawAction(GuiGraphicsExtractor g, int x, int y, int w, int h,
                            String label, boolean danger, int mouseX, int mouseY) {
        boolean hover = inside(mouseX, mouseY, x, y, w, h);
        int bg = hover ? 0xFF3A252A : 0xFF2B2025;
        g.fill(x, y, x + w, y + h, bg);
        g.fill(x, y, x + 2, y + h, danger ? 0xFFFF7777 : ACCENT);
        g.text(font, label, x + 12, y + 8, danger ? 0xFFFFA0A0 : ACCENT, false);
    }

    private void drawWrapped(GuiGraphicsExtractor g, String value, int x, int y,
                             int maxWidth, int maxLines, int color) {
        String rest = value == null ? "" : value.replace('\n', ' ').strip();
        for (int line = 0; line < maxLines && !rest.isEmpty(); line++) {
            int end = rest.length();
            while (end > 1 && font.width(rest.substring(0, end)) > maxWidth) end--;
            if (end < rest.length()) {
                int space = rest.lastIndexOf(' ', end);
                if (space > 0) end = space;
            }
            g.text(font, rest.substring(0, end).strip(), x, y + line * 11, color, false);
            rest = rest.substring(end).stripLeading();
        }
    }

    private static boolean inside(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x();
        double mouseY = event.y();
        if (event.button() != 0) return super.mouseClicked(event, doubleClick);
        int l = left(), t = top(), x = sideX() + 12;
        String updaterLabel = "AUTO-UPDATE: " + (AutoUpdater.enabled() ? "AN" : "AUS");
        int updaterX = l + panelW() - font.width(updaterLabel) - 20;
        if (inside(mouseX, mouseY, updaterX - 5, t + 38, font.width(updaterLabel) + 10, 22)) {
            AutoUpdater.setEnabled(!AutoUpdater.enabled());
            return true;
        }
        for (int i = 0; i < categoryRows() && i < AutoActionModules.Category.values().length; i++) {
            int cy = sideY() + 38 + i * categoryRowH();
            if (inside(mouseX, mouseY, x - 7, cy - 4, sideW() - 24, categoryRowH())) {
                selected = AutoActionModules.Category.values()[i];
                refreshModules();
                return true;
            }
        }
        int mx = mainX(), my = mainY(), mw = mainW();
        for (int i = 0; i < moduleRows() && i < visibleModules.size(); i++) {
            int cy = my + i * moduleRowH();
            if (inside(mouseX, mouseY, mx, cy, mw, 38)) {
                String moduleId = visibleModules.get(i).id();
                if (AutoActionModules.implemented(moduleId)) AutoActionModules.toggle(moduleId);
                return true;
            }
        }
        int stopX = l + panelW() - 206, stopY = t + panelH() - 37;
        if (inside(mouseX, mouseY, stopX, stopY, 184, 25)) {
            for (String id : AutoActionModules.all().keySet()) AutoActionModules.setEnabled(id, false);
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }


    private static String read(JsonObject obj, String key, String fallback) {
        try { return obj != null && obj.has(key) ? obj.get(key).getAsString() : fallback; }
        catch (RuntimeException ignored) { return fallback; }
    }
    private static String feature(JsonObject obj, String key) {
        return switch (read(obj, key, "unknown")) {
            case "available" -> "OK";
            case "unavailable" -> "NEIN";
            default -> "?";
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

    @Override public void onClose() { net.minecraft.client.Minecraft.getInstance().gui.setScreen(null); }
    @Override public boolean isPauseScreen() { return false; }
}