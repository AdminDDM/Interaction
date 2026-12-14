package rolano.interaction;

import java.util.EnumMap;
import java.util.HashSet;
import java.util.Set;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;

public final class Interaction implements ModInitializer {
    record Request(UUID target, int gesture) implements CustomPacketPayload {
        static final Type<Request> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("interaction", "gesture_v1"));
        static final StreamCodec<RegistryFriendlyByteBuf, Request> CODEC = StreamCodec.of(
                (buffer, request) -> { buffer.writeUUID(request.target); buffer.writeByte(request.gesture); },
                buffer -> new Request(buffer.readUUID(), buffer.readUnsignedByte()));

        @Override public Type<Request> type() { return TYPE; }
    }

    private final Map<UUID, IncomingRules> incoming = new HashMap<>();
    private final Set<UUID> pending = new HashSet<>();

    private GestureRules rules = new GestureRules();
    private final Map<UUID, EnumMap<Gesture, Long>> cooldowns = new HashMap<>();

    @Override public void onInitialize() {
        PayloadTypeRegistry.playC2S().register(Request.TYPE, Request.CODEC);
        PayloadTypeRegistry.playS2C().register(GestureRules.Sync.TYPE, GestureRules.Sync.CODEC);
        PayloadTypeRegistry.playC2S().register(IncomingRules.Sync.TYPE, IncomingRules.Sync.CODEC);
        PayloadTypeRegistry.playS2C().register(IncomingRules.Ready.TYPE, IncomingRules.Ready.CODEC);
        ServerLifecycleEvents.SERVER_STARTING.register(server -> {
            rules = GestureRules.load(FabricLoader.getInstance().getConfigDir().resolve("interaction-server.json"));
        });
        ServerPlayConnectionEvents.JOIN.register((listener, sender, server) -> {
            if (ServerPlayNetworking.canSend(listener.player, IncomingRules.Ready.TYPE)) {
                pending.add(listener.player.getUUID());
                sender.sendPacket(new IncomingRules.Ready());
            }
            if (ServerPlayNetworking.canSend(listener.player, GestureRules.Sync.TYPE)) sender.sendPacket(rules.sync());
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.getTickCount() % 100 != 0) return;
            long now = System.nanoTime();
            cooldowns.values().removeIf(actions -> {
                actions.entrySet().removeIf(entry -> remaining(now, entry.getValue(), rules.get(entry.getKey())) == 0);
                return actions.isEmpty();
            });
        });
        ServerPlayConnectionEvents.DISCONNECT.register((listener, server) -> {
            UUID owner = listener.player.getUUID();
            pending.remove(owner);
            incoming.remove(owner);
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            cooldowns.clear();
            pending.clear();
            incoming.clear();
        });
        ServerPlayNetworking.registerGlobalReceiver(IncomingRules.Sync.TYPE, (sync, context) -> {
            UUID owner = context.player().getUUID();
            IncomingRules received = sync.rules();
            if (received.equals(IncomingRules.OPEN)) incoming.remove(owner);
            else incoming.put(owner, received);
            pending.remove(owner);
        });
        ServerPlayNetworking.registerGlobalReceiver(Request.TYPE, (request, context) -> perform(context.player(), request));
    }

    private void perform(ServerPlayer from, Request request) {
        var gestures = Gesture.values();
        if (request.gesture >= gestures.length || from.isSpectator() || !from.isAlive()) return;
        Gesture gesture = gestures[request.gesture];
        GestureRules.Rule rule = rules.get(gesture);
        if (!rule.enabled()) return;
        String locale = from.clientInformation().language();
        ServerLevel level = from.serverLevel();
        ServerPlayer to = level.getServer().getPlayerList().getPlayer(request.target);
        if (to == null || to == from || !to.isAlive() || to.isSpectator() || to.level() != level
                || !Gesture.inRange(from.distanceToSqr(to), rule.maxDistance()) || !from.hasLineOfSight(to)) {
            from.sendSystemMessage(Component.literal("⚠ | ").append(Messages.text(locale, "interaction.unavailable")).withStyle(ChatFormatting.RED));
            return;
        }

        if (pending.contains(to.getUUID()) || incoming.getOrDefault(to.getUUID(), IncomingRules.OPEN).blocks(from.getGameProfile().getName(), gesture)) {
            from.sendSystemMessage(Messages.text(locale, "interaction.incoming.denied").withStyle(ChatFormatting.RED));
            return;
        }

        long now = System.nanoTime();
        EnumMap<Gesture, Long> previous = cooldowns.computeIfAbsent(from.getUUID(), key -> new EnumMap<>(Gesture.class));
        Long last = previous.get(gesture);
        if (last != null && remaining(now, last, rule) > 0) {
            long seconds = Math.ceilDiv(remaining(now, last, rule), 1_000_000_000L);
            from.displayClientMessage(Messages.text(locale, "interaction.cooldown", seconds)
                    .withStyle(ChatFormatting.RED), true);
            return;
        }
        previous.put(gesture, now);

        GestureEffects.particles(gesture, from, to, (type, origin, offset, count, spreadXz, spreadY) ->
                level.sendParticles(type, origin.getX(), origin.getY() + offset, origin.getZ(), count,
                        spreadXz, spreadY, spreadXz, 0));

        from.sendSystemMessage(GestureEffects.outgoing(gesture, to.getDisplayName(), locale));
        to.sendSystemMessage(GestureEffects.incoming(gesture, from.getDisplayName(), to.clientInformation().language()));
        Component overlay = GestureEffects.overlay(gesture);
        from.displayClientMessage(overlay, true);
        to.displayClientMessage(overlay, true);
        Component title = GestureEffects.title(gesture);
        if (title != null) {
            from.connection.send(new ClientboundSetTitleTextPacket(title));
            to.connection.send(new ClientboundSetTitleTextPacket(title));
        }

        GestureEffects.sounds(gesture, (sound, source) -> {
            var packet = new ClientboundSoundPacket(sound, source, from.getX(), from.getY(), from.getZ(),
                    1, 1, from.getRandom().nextLong());
            if (gesture == Gesture.PURR) {
                from.connection.send(packet);
                to.connection.send(packet);
            } else {
                double range = gesture.soundReach;
                for (ServerPlayer listener : level.players()) {
                    if (listener.distanceToSqr(from) <= range * range) listener.connection.send(packet);
                }
            }
        });
    }

    static long remaining(long now, long last, GestureRules.Rule rule) {
        return Math.max(0, rule.cooldownNanos() - (now - last));
    }

}
