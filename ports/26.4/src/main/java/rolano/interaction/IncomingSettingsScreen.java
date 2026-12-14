package rolano.interaction;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

final class IncomingSettingsScreen extends RadialScreen {
    private static final List<String> SLOTS = Gesture.PICKER_ORDER.stream().map(gesture -> gesture.id).toList();
    private final WheelOptions options;
    private final String playerName;
    private final Screen parent;

    IncomingSettingsScreen(WheelOptions options, String playerName, Screen parent) {
        super(playerName == null ? Component.translatable("interaction.incoming.global")
                : Component.translatable("interaction.incoming.player", playerName), false);
        this.options = options;
        this.playerName = playerName;
        this.parent = parent;
    }

    @Override protected int radius() {
        return Math.min(super.radius(), Math.max(26, height / 2 - 42));
    }

    @Override public void onClose() { minecraft.gui.setScreen(parent); }

    @Override public void extractRenderState(GuiGraphicsExtractor graphics) {
        int x = graphics.mouseX(), y = graphics.mouseY();
        IncomingRules rules = InteractionClient.incomingRules();
        int selected = hit(x, y, SLOTS);
        Component hint = selected == WheelLayout.CENTER ? Component.translatable("interaction.incoming.back")
                : Component.translatable(playerName == null ? "interaction.incoming.toggle" : "interaction.incoming.cycle");
        Component detail = getTitle();
        if (selected >= 0) {
            Gesture gesture = Gesture.PICKER_ORDER.get(selected);
            IncomingRules.Setting setting = rules.setting(playerName, gesture);
            String effective = rules.blocks(playerName, gesture) ? "blocked" : "allowed";
            String label = playerName != null && setting == IncomingRules.Setting.DEFAULT ? "default_" + effective : effective;
            detail = gesture.label().copy().append(": ").append(Component.translatable("interaction.incoming." + label));
        }
        drawWheel(graphics, x, y, SLOTS, CenterButton.SETTINGS, hint, detail, options.colorful());
        for (int i = 0; i < SLOTS.size(); i++) {
            double angle = WheelLayout.labelAngle(i, SLOTS.size());
            int tx = width / 2 + (int) Math.round(Math.cos(angle) * radius() * 0.65);
            int ty = height / 2 + (int) Math.round(Math.sin(angle) * radius() * 0.65);
            Gesture gesture = Gesture.PICKER_ORDER.get(i);
            boolean blocks = rules.blocks(playerName, gesture);
            boolean inherited = playerName != null && rules.setting(playerName, gesture) == IncomingRules.Setting.DEFAULT;
            int offset = radius() >= 90 ? 11 : radius() >= 60 ? 8 : 6;
            int bx = tx + offset, by = ty + offset - 6;
            graphics.fill(bx - 6, by - 1, bx + 7, by + 9, blocks ? 0xfb6a151b : 0xfb17452c);
            center(graphics, Component.literal(inherited ? "=" : blocks ? "×" : "+"), bx, by, 0xffffffff);
        }
        if (!InteractionClient.incomingSupported()) {
            center(graphics, Component.translatable("interaction.incoming.local_only"), width / 2,
                    height / 2 + radius() + 24, 0xffffce7b);
        }
    }

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) return false;
        int selected = hit(event.x(), event.y(), SLOTS);
        if (selected == WheelLayout.CENTER) {
            onClose();
            return true;
        }
        if (selected < 0) return false;
        Gesture gesture = Gesture.PICKER_ORDER.get(selected);
        IncomingRules rules = InteractionClient.incomingRules();
        try {
            var updated = playerName == null ? rules.toggleGlobal(gesture)
                    : rules.withSetting(playerName, gesture, rules.setting(playerName, gesture).next());
            InteractionClient.updateIncoming(updated);
        } catch (IllegalArgumentException ex) {
            minecraft.gui.hud.setOverlayMessage(Component.translatable("interaction.incoming.limit", IncomingRules.MAX_PLAYERS), false);
        }
        return true;
    }
}
