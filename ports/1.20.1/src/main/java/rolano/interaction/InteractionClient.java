package rolano.interaction;

import com.mojang.blaze3d.platform.InputConstants;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Arrays;
import java.util.EnumMap;
import net.minecraft.ChatFormatting;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.client.gui.screens.Screen;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

public final class InteractionClient implements ClientModInitializer {
    private static KeyMapping wheel;
    private static KeyMapping settings;
    private static WheelOptions options;
    private static GestureRules.Sync serverRules;
    private static Path incomingFile;
    private static IncomingRules incoming;
    private static final GestureRules LOCAL_RULES = new GestureRules();
    private static final EnumMap<Gesture, Long> LOCAL_COOLDOWNS = new EnumMap<>(Gesture.class);

    @Override public void onInitializeClient() {
        options = new WheelOptions(FabricLoader.getInstance().getConfigDir().resolve("interaction-wheel.json"));
        incomingFile = FabricLoader.getInstance().getConfigDir().resolve("interaction-incoming.json");
        incoming = IncomingRules.load(incomingFile);
        ClientPlayNetworking.registerGlobalReceiver(Interaction.READY, (client, handler, buffer, sender) -> {
            if (!buffer.isReadable()) client.execute(() -> {
                if (client.getConnection() == handler) syncIncoming();
            });
        });
        ClientPlayConnectionEvents.JOIN.register((listener, sender, client) -> syncIncoming());
        ClientPlayConnectionEvents.INIT.register((listener, client) -> serverRules = null);
        ClientPlayConnectionEvents.DISCONNECT.register((listener, client) -> {
            serverRules = null;
            LOCAL_COOLDOWNS.clear();
        });
        ClientPlayNetworking.registerGlobalReceiver(Interaction.RULES, (client, handler, buffer, sender) -> {
            try {
                GestureRules.Sync rules = GestureRules.Sync.read(buffer);
                client.execute(() -> {
                    if (client.getConnection() == handler) serverRules = rules;
                });
            } catch (RuntimeException ignored) {}
        });
        String category = "key.categories.interaction.controls";
        wheel = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.interaction.wheel", InputConstants.Type.KEYSYM,
                GLFW.GLFW_KEY_LEFT_ALT, category));
        settings = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.interaction.settings", InputConstants.Type.KEYSYM,
                GLFW.GLFW_KEY_UNKNOWN, category));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            boolean pressed = false, settingsPressed = false;
            while (wheel.consumeClick()) pressed = true;
            while (settings.consumeClick()) settingsPressed = true;
            if (client.screen != null || client.player == null || !client.isWindowActive()) return;
            if (settingsPressed) {
                client.setScreen(defaultSettings(null));
                return;
            }
            if (!pressed || !wheel.isDown()) return;
            Player target = aimedPlayer(client);
            if (target != null) client.setScreen(new Wheel(target));
        });
    }

    static IncomingRules incomingRules() { return incoming; }

    static boolean incomingSupported() {
        return Minecraft.getInstance().getConnection() != null && ClientPlayNetworking.canSend(Interaction.SYNC);
    }

    private static void syncIncoming() {
        if (incomingSupported()) {
            var buffer = PacketByteBufs.create();
            new IncomingRules.Sync(incoming).write(buffer);
            ClientPlayNetworking.send(Interaction.SYNC, buffer);
        }
    }

    static void updateIncoming(IncomingRules updated) {
        try {
            updated.save(incomingFile);
            incoming = updated;
            syncIncoming();
        } catch (IOException e) {
            Minecraft.getInstance().gui.setOverlayMessage(Component.translatable("interaction.incoming.save_failed"), false);
        }
    }

    static Screen defaultSettings(Screen parent) {
        return new WheelSettingsScreen(options, null, parent);
    }

    private static Player aimedPlayer(Minecraft client) {
        if (client.level == null || client.player == null || client.player.isSpectator()) return null;
        if (client.hitResult instanceof EntityHitResult hit) return hit.getEntity() instanceof Player p ? p : null;
        var player = client.player;
        Vec3 eye = player.getEyePosition();
        double range = Arrays.stream(Gesture.values()).mapToDouble(InteractionClient::reach).max().orElse(0);
        Vec3 ray = player.getViewVector(1).scale(Math.max(Gesture.MAX_DISTANCE, range));
        Vec3 end = eye.add(ray);
        var block = client.level.clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        var hit = ProjectileUtil.getEntityHitResult(player, eye, block.getLocation(),
                player.getBoundingBox().expandTowards(ray).inflate(1), e -> e.isPickable() && !e.isSpectator(),
                eye.distanceToSqr(block.getLocation()));
        return hit != null && hit.getEntity() instanceof Player p && p != player && p.isAlive() ? p : null;
    }

    static double reach(Gesture gesture) {
        return serverRules == null ? Gesture.MAX_DISTANCE : serverRules.distance(gesture);
    }

    private static void send(Minecraft client, Player target, Gesture gesture) {
        if (client.player == null || client.getConnection() == null || client.level == null
                || client.player.isSpectator() || !client.player.isAlive()
                || client.level.getEntity(target.getId()) != target || !target.isAlive() || target.isSpectator()
                || !Gesture.inRange(client.player.distanceToSqr(target), reach(gesture))
                || !client.player.hasLineOfSight(target)) {
            if (client.player != null) client.gui.setOverlayMessage(Component.translatable("interaction.unavailable"), true);
            return;
        }
        if (ClientPlayNetworking.canSend(Interaction.REQUEST)) {
            var buffer = PacketByteBufs.create();
            new Interaction.Request(target.getUUID(), gesture.ordinal()).write(buffer);
            ClientPlayNetworking.send(Interaction.REQUEST, buffer);
            return;
        }
        playLocally(client, target, gesture);
    }

    private static void playLocally(Minecraft client, Player target, Gesture gesture) {
        var from = client.player;
        var listener = client.getConnection();
        long now = System.nanoTime();
        var rule = LOCAL_RULES.get(gesture);
        Long previous = LOCAL_COOLDOWNS.get(gesture);
        long remaining = previous == null ? 0 : Interaction.remaining(now, previous, rule);
        if (remaining > 0) {
            long seconds = Interaction.ceilSeconds(remaining);
            client.gui.setOverlayMessage(Component.translatable("interaction.cooldown", seconds)
                    .withStyle(ChatFormatting.RED), false);
            return;
        }
        LOCAL_COOLDOWNS.put(gesture, now);

        GestureEffects.particles(gesture, from, target, (type, origin, offset, count, spreadXz, spreadY) ->
                listener.handleParticleEvent(new ClientboundLevelParticlesPacket(type, false,
                        origin.getX(), origin.getY() + offset, origin.getZ(),
                        (float) spreadXz, (float) spreadY, (float) spreadXz, 0, count)));
        GestureEffects.sounds(gesture, (sound, source) -> listener.handleSoundEvent(
                new ClientboundSoundPacket(sound, source, from.getX(), from.getY(), from.getZ(),
                        1, 1, from.getRandom().nextLong())));
        client.getChatListener().handleSystemMessage(GestureEffects.outgoing(gesture, target.getDisplayName(), client.options.languageCode), false);
        client.gui.setOverlayMessage(GestureEffects.overlay(gesture), false);
        Component title = GestureEffects.title(gesture);
        if (title != null) client.gui.setTitle(title);
    }

    private static final class Wheel extends RadialScreen {
        private final Player target;
        private final List<String> slots;
        private boolean done;

        Wheel(Player target) {
            super(Component.translatable("key.interaction.wheel"), false);
            this.target = target;
            this.slots = options.active(target.getGameProfile().getName()).stream().filter(id -> reach(WheelOptions.gesture(id)) > 0).toList();
        }

        @Override protected int radius() {
            return Math.min(super.radius(), Math.max(26, height / 2 - 36));
        }

        @Override public void tick() {
            if (!minecraft.isWindowActive() || minecraft.level == null || minecraft.level.getEntity(target.getId()) != target) onClose();
        }

        @Override public void render(GuiGraphics graphics, int x, int y, float tick) {
            int selected = hit(x, y, slots);
            Component hint = selected == WheelLayout.CENTER || slots.isEmpty() ? Component.translatable("interaction.wheel.settings")
                    : Component.translatable("interaction.wheel.hint", wheel.getTranslatedKeyMessage());
            drawWheel(graphics, x, y, slots, CenterButton.SETTINGS, hint, null, options.colorful());
            String name = target.getGameProfile().getName();
            int available = Math.max(0, width - 16);
            if (font.width(name) > available) {
                name = font.plainSubstrByWidth(name, Math.max(0, available - font.width("…"))) + "…";
            }
            center(graphics, Component.literal(name), width / 2, height / 2 - radius() - 26, 0xffffffff);
        }

        private boolean confirm(double x, double y) {
            if (!done) {
                done = true;
                int index = hit(x, y, slots);
                Gesture gesture = index < 0 ? null : WheelOptions.gesture(slots.get(index));
                onClose();
                if (gesture != null) send(minecraft, target, gesture);
            }
            return true;
        }

        private boolean confirmAtCursor() {
            var window = minecraft.getWindow();
            return confirm(minecraft.mouseHandler.xpos() * window.getGuiScaledWidth() / window.getScreenWidth(),
                    minecraft.mouseHandler.ypos() * window.getGuiScaledHeight() / window.getScreenHeight());
        }

        @Override public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
            return wheel.matches(keyCode, scanCode) ? confirmAtCursor() : super.keyReleased(keyCode, scanCode, modifiers);
        }

        @Override public boolean mouseReleased(double mouseX, double mouseY, int button) {
            return wheel.matchesMouse(button) && confirm(mouseX, mouseY);
        }

        @Override public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT || wheel.matchesMouse(button)) return false;
            int index = hit(mouseX, mouseY, slots);
            if (index == WheelLayout.CENTER) {
                done = true;
                minecraft.setScreen(new WheelSettingsScreen(options, target.getGameProfile().getName(), null));
                return true;
            }
            return index >= 0 && confirm(mouseX, mouseY);
        }
    }
}
