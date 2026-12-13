package dev.zunox.autoaction;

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
    private AutoActionModules.Category selected = AutoActionModules.Category.NAVIGATION;
    private int modulePage;
    private List<AutoActionModules.Module> visibleModules = List.of();
    private int pageCount = 1;

    public AutoActionScreen() { super(Component.literal("AutoAction")); }

    @Override
    protected void init() {
        clearWidgets();
        int left = Math.max(18, (width - 520) / 2);
        int top = Math.max(18, (height - 330) / 2);
        int panelLeft = left + 150;

        int tabIndex = 0;
        for (AutoActionModules.Category category : AutoActionModules.Category.values()) {
            final AutoActionModules.Category target = category;
            addRenderableWidget(Button.builder(Component.literal(categoryLabel(category)), button -> {
                selected = target;
                modulePage = 0;
                refreshControls();
            }).bounds(left + 10, top + 62 + tabIndex * 30, 130, 24).build());
            tabIndex++;
        }

        visibleModules = AutoActionModules.all().values().stream()
                .filter(module -> module.category() == selected).toList();
        pageCount = Math.max(1, (visibleModules.size() + 3) / 4);
        modulePage = Math.max(0, Math.min(modulePage, pageCount - 1));
        int start = modulePage * 4;
        int end = Math.min(visibleModules.size(), start + 4);
        for (int i = start; i < end; i++) {
            AutoActionModules.Module module = visibleModules.get(i);
            int y = top + 68 + (i - start) * 43;
            addRenderableWidget(Button.builder(
                    Component.literal(module.name() + (AutoActionModules.enabled(module.id()) ? "  ON" : "  OFF")),
                    button -> {
                        AutoActionModules.toggle(module.id());
                        rebuildWidgets();
                    }).bounds(panelLeft + 16, y, 318, 25).build());
        }
        if (pageCount > 1) {
            addRenderableWidget(Button.builder(Component.literal("<"), button -> {
                modulePage = Math.max(0, modulePage - 1);
                refreshControls();
            }).bounds(panelLeft + 16, top + 244, 58, 22).build());
            addRenderableWidget(Button.builder(Component.literal(">"), button -> {
                modulePage = Math.min(pageCount - 1, modulePage + 1);
                refreshControls();
            }).bounds(panelLeft + 276, top + 244, 58, 22).build());
        }

        addRenderableWidget(Button.builder(Component.literal("ALLE STOPPEN"), button -> {
            for (String id : AutoActionModules.all().keySet()) AutoActionModules.setEnabled(id, false);
            rebuildWidgets();
        }).bounds(panelLeft + 16, top + 276, 150, 24).build());
        addRenderableWidget(Button.builder(Component.literal("SCHLIESSEN"), button -> onClose())
                .bounds(panelLeft + 190, top + 276, 144, 24).build());
    }

    private void refreshControls() { clearWidgets(); init(); }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        graphics.fill(0, 0, width, height, 0x99000000);
        int left = Math.max(18, (width - 520) / 2);
        int top = Math.max(18, (height - 330) / 2);
        graphics.fill(left, top, left + 520, top + 330, BG);
        graphics.fill(left, top, left + 520, top + 3, NEON);
        graphics.fill(left + 8, top + 48, left + 142, top + 314, PANEL_ALT);
        graphics.fill(left + 150, top + 48, left + 512, top + 314, PANEL);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        super.extractRenderState(graphics, mouseX, mouseY, delta);
        int left = Math.max(18, (width - 520) / 2);
        int top = Math.max(18, (height - 330) / 2);
        graphics.text(font, "AUTOACTION", left + 18, top + 14, 0xFFFFFFFF, false);
        graphics.text(font, "CLIENT CONTROL CENTER  /  26.3", left + 166, top + 18, NEON, false);
        graphics.text(font, "MODULES", left + 18, top + 54, MUTED, false);
        graphics.text(font, categoryLabel(selected).toUpperCase(), left + 166, top + 54, NEON, false);
        int active = 0;
        for (String id : AutoActionModules.all().keySet()) {
            if (AutoActionModules.enabled(id)) active++;
        }
        graphics.text(font, active + " AKTIV  /  " + AutoActionModules.all().size() + " MODULE", left + 166, top + 36, MUTED, false);
        for (int i = 0; i < visibleModules.size(); i++) {
            int pageStart = modulePage * 4;
            if (i < pageStart || i >= pageStart + 4) continue;
            AutoActionModules.Module module = visibleModules.get(i);
            int rowY = top + 68 + (i - pageStart) * 43;
            graphics.text(font, module.description(), left + 166, rowY + 27, MUTED, false);
        }
        if (pageCount > 1) {
            graphics.text(font, (modulePage + 1) + " / " + pageCount, left + 330, top + 250, MUTED, false);
        }
        graphics.text(font, "ALT GR  •  MENU", left + 18, top + 306, MUTED, false);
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

    @Override
    public void onClose() {
        net.minecraft.client.Minecraft.getInstance().gui.setScreen(null);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
