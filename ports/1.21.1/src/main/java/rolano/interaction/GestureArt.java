package rolano.interaction;

import com.mojang.blaze3d.systems.RenderSystem;
import java.util.EnumMap;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

final class GestureArt {
    private static final int[] GREEN = {0xc3faa0, 0x90f054, 0x63ca23, 0x469a11, 0x33730a};
    private static final int[] GOLD = {0xfff590, 0xffe33a, 0xeab320, 0xca7009, 0xa65b05};
    private static final int[] ORANGE = {0xffcc93, 0xfdb05a, 0xf0760f, 0xd23a07, 0xac2d02};
    private static final int[] RED = {0xff9e8c, 0xff5f42, 0xd43619, 0x9e0505, 0x7c0101};
    private static final int[] DEEP_RED = {0xfe8279, 0xe35247, 0xaa2c22, 0x780e06, 0x5a0802};
    private static final EnumMap<Gesture, ResourceLocation> ICONS = new EnumMap<>(Gesture.class);

    static {
        for (Gesture gesture : Gesture.values()) {
            ICONS.put(gesture, ResourceLocation.fromNamespaceAndPath("interaction", "textures/gui/gestures/" + gesture.id + ".png"));
        }
    }

    private static int[] palette(Gesture gesture) {
        return switch (gesture) {
            case THANK -> GREEN;
            case PURR, HANDSHAKE -> GOLD;
            case HUG -> ORANGE;
            case TIGHT_HUG, KISS -> RED;
            case PASSIONATE_KISS, LOVE -> DEEP_RED;
        };
    }

    static int color(Gesture gesture, int shade, int alpha) {
        return (alpha << 24) | palette(gesture)[shade];
    }

    static void icon(GuiGraphics graphics, Gesture gesture, int x, int y, int size) {
        icon(graphics, gesture, x, y, size, true);
    }

    static void icon(GuiGraphics graphics, Gesture gesture, int x, int y, int size, boolean colorful) {
        shadowedIcon(graphics, ICONS.get(gesture), x, y, size, 0, 0, 16, 16,
                colorful ? 0xffffffff : color(gesture, 1, 255));
    }

    static void shadowedIcon(GuiGraphics graphics, ResourceLocation texture, int x, int y, int size,
                             int u, int v, int width, int height) {
        shadowedIcon(graphics, texture, x, y, size, u, v, width, height, 0xffffffff);
    }

    private static void shadowedIcon(GuiGraphics graphics, ResourceLocation texture, int x, int y, int size,
                                     int u, int v, int width, int height, int tint) {
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        setTint(graphics, 0x990c0906);
        graphics.blit(texture, x + 1, y + 1, size, size, u, v, 16, 16, width, height);
        setTint(graphics, tint);
        graphics.blit(texture, x, y, size, size, u, v, 16, 16, width, height);
        graphics.setColor(1, 1, 1, 1);
        RenderSystem.disableBlend();
    }

    private static void setTint(GuiGraphics graphics, int color) {
        graphics.setColor((color >> 16 & 255) / 255f, (color >> 8 & 255) / 255f,
                (color & 255) / 255f, (color >>> 24) / 255f);
    }

    static void swatch(GuiGraphics graphics, Gesture gesture, int x, int y) {
        graphics.fill(x, y, x + 16, y + 16, color(gesture, 4, 255));
        graphics.fill(x + 1, y + 1, x + 15, y + 15, color(gesture, 2, 255));
        graphics.fill(x + 1, y + 1, x + 15, y + 2, color(gesture, 0, 255));
        graphics.fill(x + 1, y + 2, x + 2, y + 15, color(gesture, 1, 255));
        icon(graphics, gesture, x + 1, y + 1, 14);
    }
}
