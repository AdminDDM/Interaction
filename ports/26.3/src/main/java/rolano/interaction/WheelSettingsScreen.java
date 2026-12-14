package rolano.interaction;

import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import com.mojang.blaze3d.platform.InputConstants;

final class WheelSettingsScreen extends RadialScreen {
    private final WheelOptions options;
    private final String playerName;
    private final Screen parent;

    WheelSettingsScreen(WheelOptions options, String playerName, Screen parent) {
        super(playerName == null ? Component.translatable("interaction.settings.default")
                : Component.translatable("interaction.settings.player", playerName), true);
        this.options = options;
        this.playerName = playerName;
        this.parent = parent;
    }

    @Override protected int radius() {
        return Math.min(super.radius(), Math.max(26, height / 2 - 46));
    }

    @Override protected void init() {
        int buttonWidth = Math.min(170, width - 18);
        if (playerName == null) {
            addRenderableWidget(Button.builder(themeLabel(), button -> {
                options.toggleTheme();
                button.setMessage(themeLabel());
            }).bounds((width - buttonWidth) / 2, height - 23, buttonWidth, 20).build());
            return;
        }
        Button reset = addRenderableWidget(Button.builder(Component.translatable("interaction.settings.reset"), button -> {
            options.reset(playerName);
            button.active = false;
        }).bounds((width - buttonWidth) / 2, height - 23, buttonWidth, 20).build());
        reset.active = options.hasOverride(playerName);
    }

    private Component themeLabel() {
        return Component.translatable(options.colorful() ? "interaction.settings.theme.colorful" : "interaction.settings.theme.dark");
    }

    @Override public void onClose() { minecraft.gui.setScreen(parent); }

    @Override public void extractRenderState(GuiGraphicsExtractor graphics, int x, int y, float ticks) {
        List<String> slots = options.slots(playerName);
        int selected = hit(x, y, slots);
        Component hint = selected == WheelLayout.CENTER ? Component.translatable("interaction.incoming.open")
                : Component.translatable("interaction.settings.choose");
        Component detail = selected >= 0 ? Component.translatable("interaction.settings.slot", selected + 1)
                .append(": ").append(WheelOptions.label(slots.get(selected))) : getTitle();
        drawWheel(graphics, x, y, slots, CenterButton.RESTRICTIONS, hint, detail, options.colorful());
        super.extractRenderState(graphics, x, y, ticks);
    }

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (super.mouseClicked(event, doubleClick)) return true;
        if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) return false;
        int selected = hit(event.x(), event.y(), options.slots(playerName));
        if (selected == WheelLayout.CENTER) {
            minecraft.gui.setScreen(new IncomingSettingsScreen(options, playerName, this));
            return true;
        }
        if (selected < 0) return false;
        minecraft.gui.setScreen(new AssignScreen(selected));
        return true;
    }

    private final class AssignScreen extends Screen {
        private final int index;
        AssignScreen(int index) {
            super(Component.translatable("interaction.settings.slot", index + 1));
            this.index = index;
        }

        @Override public boolean isPauseScreen() { return false; }

        @Override protected void init() {
            int columns = 2;
            int w = Math.min(156, (width - 20) / columns);
            int top = gridTop();
            for (int i = 0; i < WheelOptions.CHOICES.size(); i++) {
                String id = WheelOptions.CHOICES.get(i);
                Component label = WheelOptions.label(id);
                if (id.equals(options.slots(playerName).get(index))) label = Component.literal("✓ ").append(label);
                int x = i % columns == 0 ? width / 2 - w - 4 : width / 2 + 4;
                int y = top + i / columns * 24;
                addRenderableWidget(Button.builder(label, b -> {
                    options.set(playerName, index, id);
                    onClose();
                }).bounds(x, y, w, 20).build());
            }
            addRenderableWidget(Button.builder(Component.translatable("interaction.settings.back"), button -> onClose())
                    .bounds(width / 2 + 4, top + (WheelOptions.CHOICES.size() / columns) * 24, w, 20).build());
        }

        private int gridTop() { return (height - ((WheelOptions.CHOICES.size() + 1) / 2) * 24) / 2 + 8; }

        @Override public void onClose() { minecraft.gui.setScreen(WheelSettingsScreen.this); }

        @Override public void extractRenderState(GuiGraphicsExtractor graphics, int x, int y, float ticks) {
            super.extractRenderState(graphics, x, y, ticks);
            int top = gridTop(), w = Math.min(156, (width - 20) / 2);
            graphics.text(font, title, (width - font.width(title)) / 2, top - 19, 0xffffffff, true);
            for (int i = 0; i < WheelOptions.CHOICES.size(); i++) {
                Gesture g = WheelOptions.gesture(WheelOptions.CHOICES.get(i));
                if (g == null) continue;
                int left = (i % 2 == 0 ? width / 2 - w - 4 : width / 2 + 4);
                GestureArt.swatch(graphics, g, left + 4, top + i / 2 * 24 + 2);
            }
        }
    }
}
