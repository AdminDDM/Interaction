package rolano.interaction;

import com.mojang.blaze3d.platform.NativeImage;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.GuiPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

abstract class RadialScreen extends Screen {
    private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath("interaction", "wheel_runtime");
    private static final Identifier CENTER_BUTTONS = Identifier.fromNamespaceAndPath("interaction", "textures/gui/center_buttons.png");

    protected enum CenterButton {
        RESTRICTIONS(2), SETTINGS(20);

        private final int iconY;

        CenterButton(int iconY) {
            this.iconY = iconY;
        }
    }

    private static final int TEXTURE_SIZE = 256;
    private static final double DIVIDER_WIDTH = 2.4;
    private static final int DIVIDER_COLOR = 0xb03a3a3a;
    private static final int FILL = 0xff3a3a3a;
    private static final int HOVER_FILL = 0xff515151;
    private NativeImage pixels;
    private TextureResources texture;
    private int painted = Integer.MIN_VALUE;
    private List<String> paintedSlots = List.of();
    private boolean paintedColorful;
    private final boolean editor;

    RadialScreen(Component title, boolean editor) {
        super(title);
        this.editor = editor;
    }

    protected int radius() {
        return Math.min(115, Math.max(26, Math.min(width, height) / 2 - 25));
    }

    @Override public final boolean isPauseScreen() { return false; }

    @Override public void extractBackground(GuiGraphicsExtractor graphics) {}

    protected final int hit(double x, double y, List<String> slots) {
        return WheelLayout.hit(x - width / 2, y - height / 2, radius(), slots.size());
    }

    protected final void drawWheel(GuiGraphicsExtractor graphics, int x, int y, List<String> slots,
                                   CenterButton button, Component hint, Component detail, boolean colorful) {
        int cx = width / 2, cy = height / 2, radius = radius(), count = slots.size();
        int selected = hit(x, y, slots);
        paint(selected, slots, colorful);
        graphics.blit(GuiPipeline.TEXTURED, TEXTURE, cx - radius, cy - radius, 0, 0,
                radius * 2, radius * 2, TEXTURE_SIZE, TEXTURE_SIZE, TEXTURE_SIZE, TEXTURE_SIZE);
        int centerSize = Math.max(8, (int) (radius * WheelLayout.INNER));
        centerSize -= centerSize % 2;
        GestureArt.shadowedIcon(graphics, CENTER_BUTTONS, cx - centerSize / 2, cy - centerSize / 2,
                centerSize, 56, button.iconY, 72, 38);
        center(graphics, hint, cx, cy + (count == 0 ? (int) (radius * WheelLayout.INNER) : radius) + 10, 0xffefe1fa);

        boolean compact = count >= 5 || radius < 88;
        int iconSize = radius >= 90 ? 22 : radius >= 60 ? 16 : 12;
        for (int i = 0; i < count; i++) {
            Gesture gesture = WheelOptions.gesture(slots.get(i));
            double angle = WheelLayout.labelAngle(i, count);
            int tx = cx + (int) Math.round(Math.cos(angle) * radius * 0.65);
            int ty = cy + (int) Math.round(Math.sin(angle) * radius * 0.65);
            if (editor) {
                center(graphics, Component.literal(Integer.toString(i + 1)), tx - 12, ty - 4, 0xfffaf6ef);
                if (gesture == null) center(graphics, Component.literal("+"), tx + 5, ty - 4, 0xffd0c6b7);
                else GestureArt.icon(graphics, gesture, tx + 3 - iconSize / 2, ty - iconSize / 2, iconSize, colorful);
            } else if (gesture != null) {
                int iconY = compact ? ty - iconSize / 2 : ty - iconSize / 2 - 7;
                GestureArt.icon(graphics, gesture, tx - iconSize / 2, iconY, iconSize, colorful);
                if (!compact) center(graphics, gesture.label(), tx, ty + iconSize / 2 - 3, 0xffffffff);
            }
        }
        if (detail != null) center(graphics, detail, cx, cy - radius - 14, 0xffffffff);
        else if (compact && selected >= 0) center(graphics, WheelOptions.label(slots.get(selected)), cx, cy - radius - 14, 0xffffffff);
    }

    private void paint(int selected, List<String> slots, boolean colorful) {
        if (painted == selected && paintedColorful == colorful && paintedSlots.equals(slots)) return;
        paintedColorful = colorful;
        painted = selected;
        paintedSlots = List.copyOf(slots);
        if (texture == null) {
            pixels = new NativeImage(TEXTURE_SIZE, TEXTURE_SIZE, true);
            texture = TextureResources.from2dImage(() -> "Interaction wheel", pixels);
            minecraft.getTextureManager().registerProvider(TEXTURE, new ExternalTextureProvider(texture));
        }

        double radius = TEXTURE_SIZE / 2.0;
        int count = slots.size();
        Gesture[] gestures = slots.stream().map(WheelOptions::gesture).toArray(Gesture[]::new);
        for (int y = 0; y < TEXTURE_SIZE; y++) {
            for (int x = 0; x < TEXTURE_SIZE; x++) {
                double dx = x + 0.5 - radius, dy = y + 0.5 - radius, distance = Math.hypot(dx, dy), d = distance / radius;
                int color = 0;
                if (d <= WheelLayout.INNER) {
                    color = radius * WheelLayout.INNER - distance < DIVIDER_WIDTH ? DIVIDER_COLOR
                            : selected == WheelLayout.CENTER ? HOVER_FILL : FILL;
                } else if (d <= 1 && count > 0) {
                    int sector = WheelLayout.sector(dx, dy, count);
                    Gesture gesture = gestures[sector];
                    boolean hover = sector == selected;
                    double angle = (Math.atan2(dy, dx) + Math.PI) * count / Math.TAU;
                    double seam = Math.abs(angle - Math.rint(angle)) * Math.TAU / count * distance;
                    if (radius - distance < DIVIDER_WIDTH || (count > 1 && seam < DIVIDER_WIDTH / 2)) {
                        color = DIVIDER_COLOR;
                    } else if (!colorful) {
                        color = hover ? HOVER_FILL : FILL;
                    } else {
                        color = gesture == null ? (hover ? 0xe85d5245 : 0xe8302923)
                                : GestureArt.color(gesture, hover ? 1 : 2, 232);
                    }
                }
                pixels.setPixel(x, y, color);
            }
        }
        pixels.writeToGpuTexture(RenderSystem.getDevice().createCommandEncoder(), texture.texture());
    }

    @Override public void removed() {
        if (texture != null) {
            minecraft.getTextureManager().release(TEXTURE);
            texture.close();
            pixels.close();
            texture = null;
            pixels = null;
        }
        painted = Integer.MIN_VALUE;
    }

    protected final void center(GuiGraphicsExtractor graphics, Component component, int x, int y, int color) {
        graphics.text(font, component, x - font.width(component) / 2, y, color, true);
    }
}
