package dev.zunox.autoaction;

import com.google.gson.JsonObject;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.Comparator;
import java.util.List;

/**
 * Responsive AutoAction control center.
 * Layout dimensions are derived from the active window so the controls remain
 * reachable on smaller displays and status panels do not overlap module cards.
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
    private static final int DANGER = 0xFFFF8585;

    private AutoActionModules.Category selected = AutoActionModules.Category.NAVIGATION;
    private int moduleOffset;
    private int categoryOffset;
    private double moduleWheel;
    private double categoryWheel;
    private List<AutoActionModules.Module> visibleModules = List.of();

    public AutoActionScreen() {
        super(Component.literal("AutoAction"));
    }

    private int panelW() {
        return Math.max(1, Math.min(1120, width - 16));
    }

    private int panelH() {
        return Math.max(1, Math.min(700, height - 16));
    }

    private int left() { return (width - panelW()) / 2; }
    private int top() { return (height - panelH()) / 2; }
    private int headerH() { return 62; }
    private int footerH() { return 46; }

    private int sideW() {
        return Math.min(190, Math.max(138, panelW() / 5));
    }

    private int sideX() { return left() + 10; }
    private int sideY() { return top() + headerH() + 10; }

    private int sideH() {
        return Math.max(1, panelH() - headerH() - footerH() - 20);
    }

    private boolean showStatus() {
        return panelW() >= 1000 && panelH() >= 600;
    }

    private int statusW() {
        return showStatus() ? Math.max(205, Math.min(250, panelW() / 4)) : 0;
    }

    private int mainX() { return left() + sideW() + 24; }

    private int mainW() {
        return Math.max(1, panelW() - sideW() - statusW() - (showStatus() ? 54 : 36));
    }

    private int statusX() { return mainX() + mainW() + 12; }
    private int mainY() { return top() + 100; }
    private int mainBottom() { return top() + panelH() - footerH() - 10; }

    private int moduleRowH() {
        int available = Math.max(48, mainBottom() - mainY());
        return Math.max(48, Math.min(62, available / 5));
    }

    private int moduleRows() {
        return Math.max(1, (mainBottom() - mainY()) / moduleRowH());
    }

    private int categoryRowH() { return 34; }

    private int categoryRows() {
        return Math.max(1, (sideH() - 56) / categoryRowH());
    }

    private void refreshModules() {
        visibleModules = AutoActionModules.all().values().stream()
                .filter(module -> module.category() == selected)
                .sorted(Comparator.comparing(AutoActionModules.Module::name, String.CASE_INSENSITIVE_ORDER))
                .toList();
        moduleOffset = Math.max(0, Math.min(moduleOffset,
                Math.max(0, visibleModules.size() - moduleRows())));
    }

    @Override
    protected void init() {
        refreshModules();
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        int l = left();
        int t = top();
        int w = panelW();
        int h = panelH();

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

        int l = left();
        int t = top();
        int w = panelW();
        int h = panelH();

        g.fill(l + 16, t + 15, l + 19, t + 47, ACCENT);
        g.text(font, "AUTOACTION", l + 29, t + 15, TEXT, false);
        g.text(font, "CONTROL CENTER  /  LOCAL AGENT", l + 29, t + 34, MUTED, false);

        int active = 0;
        int implemented = 0;
        for (String id : AutoActionModules.all().keySet()) {
            if (!AutoActionModules.implemented(id)) continue;
            implemented++;
            if (AutoActionModules.enabled(id)) active++;
        }
        String summary = active + " / " + implemented + " AKTIV";
        g.text(font, summary, l + w - font.width(summary) - 16, t + 25, ACCENT, false);

        refreshModules();
        drawSidebar(g, mouseX, mouseY);
        drawModules(g, mouseX, mouseY);
        if (showStatus()) drawStatus(g);

        g.text(font, "AUTOACTION  •  MINECRAFT 26.3", l + 16, t + h - 27, MUTED, false);
        int stopX = l + w - 164;
        int stopY = t + h - 35;
        drawAction(g, stopX, stopY, 148, 25, "ALLE STOPPEN", true, mouseX, mouseY);
        g.text(font, "ESC  SCHLIESSEN", l + w - 278, t + h - 27, MUTED, false);
    }

    private void drawSidebar(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        int x = sideX() + 10;
        int y = sideY() + 12;
        g.text(font, "KATEGORIEN", x, y, MUTED, false);

        AutoActionModules.Category[] categories = AutoActionModules.Category.values();
        int start = Math.max(0, Math.min(categoryOffset,
                Math.max(0, categories.length - categoryRows())));

        for (int i = 0; i < categoryRows() && start + i < categories.length; i++) {
            AutoActionModules.Category category = categories[start + i];
            int cy = sideY() + 34 + i * categoryRowH();
            boolean active = category == selected;
            boolean hover = inside(mouseX, mouseY, x - 5, cy - 4, sideW() - 20, 29);

            if (active) {
                g.fill(x - 5, cy - 4, x + sideW() - 25, cy + 25, 0xFF26352F);
                g.fill(x - 5, cy - 4, x - 2, cy + 25, ACCENT);
            } else if (hover) {
                g.fill(x - 5, cy - 4, x + sideW() - 25, cy + 25, CARD_HOVER);
            }

            String label = categoryLabel(category);
            g.text(font, label, x + 5, cy + 5, active ? ACCENT : TEXT, false);
        }

        if (categories.length > categoryRows()) {
            g.text(font, "MAUSRAD ZUM SCROLLEN", x, sideY() + sideH() - 18, MUTED, false);
        }
    }

    private void drawModules(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        int x = mainX();
        int y = mainY();
        int w = mainW();

        String heading = categoryLabel(selected).toUpperCase();
        g.text(font, heading, x, top() + 72, TEXT, false);
        String count = visibleModules.size() + " MODULE  •  KLICK ZUM UMSCHALTEN";
        g.text(font, count, x, top() + 86, MUTED, false);

        int cardHeight = Math.max(42, moduleRowH() - 7);
        for (int i = 0; i < moduleRows() && moduleOffset + i < visibleModules.size(); i++) {
            AutoActionModules.Module module = visibleModules.get(moduleOffset + i);
            int cy = y + i * moduleRowH();
            boolean available = AutoActionModules.implemented(module.id());
            boolean enabled = available && AutoActionModules.enabled(module.id());
            boolean hover = inside(mouseX, mouseY, x, cy, w, cardHeight);

            g.fill(x, cy, x + w, cy + cardHeight, hover ? CARD_HOVER : CARD);
            g.fill(x, cy, x + w, cy + 1, BORDER);
            g.text(font, module.name(), x + 12, cy + 9, TEXT, false);

            int descriptionWidth = Math.max(50, w - 110);
            drawWrapped(g, module.description(), x + 12, cy + 25,
                    descriptionWidth, 2, MUTED);

            int switchX = x + w - 52;
            drawSwitch(g, switchX, cy + 13, enabled);
            String state = available ? (enabled ? "AN" : "AUS") : "GEPLANT";
            int labelX = x + w - (available ? 84 : 108);
            g.text(font, state, labelX, cy + 18, enabled ? ACCENT : MUTED, false);
        }

        if (visibleModules.isEmpty()) {
            g.text(font, "Keine Module in dieser Kategorie.", x + 8, y + 12, MUTED, false);
        }

        if (visibleModules.size() > moduleRows()) {
            String scroll = (moduleOffset + 1) + "–"
                    + Math.min(visibleModules.size(), moduleOffset + moduleRows())
                    + " / " + visibleModules.size() + "  •  MAUSRAD";
            g.text(font, scroll, x, mainBottom() - 1, MUTED, false);
        }
    }

    private void drawStatus(GuiGraphicsExtractor g) {
        int x = statusX() + 10;
        int y = sideY() + 12;
        int w = Math.max(1, statusW() - 20);
        JsonObject state = AgentBridge.dashboardState();
        JsonObject status = AgentBridge.dashboardStatus();
        boolean inWorld = state.has("inWorld") && state.get("inWorld").getAsBoolean();

        g.text(font, "LIVE-STATUS", x, y, MUTED, false);
        g.fill(x, y + 22, x + w, y + 58, CARD);
        g.fill(x, y + 22, x + 3, y + 58, inWorld ? ACCENT : OFF);
        g.text(font, inWorld ? "WELT VERBUNDEN" : "WARTE AUF WELT",
                x + 10, y + 29, inWorld ? ACCENT : MUTED, false);
        drawWrapped(g, read(state, "serverId", "Kein Server verbunden"),
                x + 10, y + 43, w - 18, 1, TEXT);

        String agent = AgentProcessManager.status();
        g.text(font, "AGENT  " + agent, x, y + 68,
                agent.toLowerCase().contains("läuft") ? ACCENT : MUTED, false);

        String update = AutoUpdater.status();
        g.text(font, "UPDATE  " + update, x, y + 82,
                update.startsWith("Aktuell") ? ACCENT : MUTED, false);

        int cy = y + 108;
        drawStatusItem(g, "AKTUELLER SCHRITT",
                read(status, "step", "Noch keine Agent-Daten"), x, cy, w, 2);
        cy += 62;
        drawStatusItem(g, "AKTION",
                read(status, "action", "Agent wartet"), x, cy, w, 2);
        cy += 62;
        drawStatusItem(g, "BEGRÜNDUNG",
                read(status, "reason", "Hier erscheint die Erklärung zur aktuellen Aktion."),
                x, cy, w, 3);

        if ("economy".equalsIgnoreCase(read(status, "mode", ""))) {
            int bottom = sideY() + sideH() - 52;
            g.text(font, "ECONOMY", x, bottom, ACCENT, false);
            drawWrapped(g, "Kontostand: " + read(status, "balance",
                    read(state, "balanceMessage", "unbekannt")), x, bottom + 16, w, 2, TEXT);
        }
    }

    private void drawStatusItem(GuiGraphicsExtractor g, String title, String value,
                                int x, int y, int w, int lines) {
        g.text(font, title, x, y, ACCENT, false);
        drawWrapped(g, value, x, y + 16, w, lines, TEXT);
    }

    private void drawSwitch(GuiGraphicsExtractor g, int x, int y, boolean enabled) {
        g.fill(x, y, x + 40, y + 20, enabled ? 0xFF315B48 : 0xFF343B47);
        int knobX = enabled ? x + 23 : x + 3;
        g.fill(knobX, y + 3, knobX + 14, y + 17, enabled ? ACCENT : OFF);
    }

    private void drawAction(GuiGraphicsExtractor g, int x, int y, int w, int h,
                            String label, boolean danger, int mouseX, int mouseY) {
        boolean hover = inside(mouseX, mouseY, x, y, w, h);
        g.fill(x, y, x + w, y + h, hover ? 0xFF3A252A : 0xFF2B2025);
        g.fill(x, y, x + 2, y + h, danger ? DANGER : ACCENT);
        g.text(font, label, x + 10, y + 8, danger ? 0xFFFFA0A0 : ACCENT, false);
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

    private static boolean inside(double mouseX, double mouseY,
                                  int x, int y, int w, int h) {
        return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x();
        double mouseY = event.y();
        if (event.button() != 0) return super.mouseClicked(event, doubleClick);

        int x = sideX() + 10;
        AutoActionModules.Category[] categories = AutoActionModules.Category.values();
        int start = Math.max(0, Math.min(categoryOffset,
                Math.max(0, categories.length - categoryRows())));

        for (int i = 0; i < categoryRows() && start + i < categories.length; i++) {
            int cy = sideY() + 34 + i * categoryRowH();
            if (inside(mouseX, mouseY, x - 5, cy - 4, sideW() - 20, 29)) {
                selected = categories[start + i];
                moduleOffset = 0;
                moduleWheel = 0;
                refreshModules();
                return true;
            }
        }

        int mx = mainX();
        int my = mainY();
        int mw = mainW();
        int cardHeight = Math.max(42, moduleRowH() - 7);
        for (int i = 0; i < moduleRows() && moduleOffset + i < visibleModules.size(); i++) {
            int cy = my + i * moduleRowH();
            if (inside(mouseX, mouseY, mx, cy, mw, cardHeight)) {
                String moduleId = visibleModules.get(moduleOffset + i).id();
                if (AutoActionModules.implemented(moduleId)) {
                    AutoActionModules.toggle(moduleId);
                }
                return true;
            }
        }

        int stopX = left() + panelW() - 164;
        int stopY = top() + panelH() - 35;
        if (inside(mouseX, mouseY, stopX, stopY, 148, 25)) {
            for (String id : AutoActionModules.all().keySet()) {
                AutoActionModules.setEnabled(id, false);
            }
            return true;
        }

        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY,
                                 double horizontalAmount, double verticalAmount) {
        if (inside(mouseX, mouseY, sideX(), sideY(), sideW(), sideH())) {
            categoryWheel += verticalAmount;
            int steps = (int) categoryWheel;
            if (steps != 0) {
                categoryOffset = Math.max(0, Math.min(
                        AutoActionModules.Category.values().length - categoryRows(),
                        categoryOffset - steps));
                categoryWheel -= steps;
            }
            return true;
        }

        if (inside(mouseX, mouseY, mainX(), mainY() - 8,
                mainW(), Math.max(1, mainBottom() - mainY()))) {
            moduleWheel += verticalAmount;
            int steps = (int) moduleWheel;
            if (steps != 0) {
                moduleOffset = Math.max(0, Math.min(
                        visibleModules.size() - moduleRows(), moduleOffset - steps));
                moduleWheel -= steps;
            }
            return true;
        }

        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    private static String read(JsonObject object, String key, String fallback) {
        try {
            return object != null && object.has(key) ? object.get(key).getAsString() : fallback;
        } catch (RuntimeException ignored) {
            return fallback;
        }
    }

    private static String categoryLabel(AutoActionModules.Category category) {
        return switch (category) {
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
    public void onClose() {
        Minecraft.getInstance().gui.setScreen(null);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
