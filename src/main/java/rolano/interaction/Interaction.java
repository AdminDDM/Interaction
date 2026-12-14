package rolano.interaction;

import java.io.IOException;
import java.nio.file.Path;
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
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class Interaction implements ModInitializer {
    record Request(UUID target, int gesture) implements CustomPacketPayload {
        static final Type<Request> TYPE = new Type<>(Identifier.fromNamespaceAndPath("interaction", "gesture_v1"));
        static final StreamCodec<RegistryFriendlyByteBuf, Request> CODEC = StreamCodec.of(
                (buffer, request) -> { buffer.writeUUID(request.target); buffer.writeByte(request.gesture); },
                buffer -> new Request(buffer.readUUID(), buffer.readUnsignedByte()));

        @Override public Type<Request> type() { return TYPE; }
    }

    private static final Logger LOG = LoggerFactory.getLogger("Interaction");
    private final Map<UUID, IncomingRules> incoming = new HashMap<>();
    private final Set<UUID> dirty = new HashSet<>();
    private final Set<UUID> pending = new HashSet<>();
    private final Set<UUID> saveErrors = new HashSet<>();
    private Path incomingStore;

    private GestureRules rules = new GestureRules();
    private final Map<UUID, EnumMap<Gesture, Long>> cooldowns = new HashMap<>();

    @Override public void onInitialize() {
        PayloadTypeRegistry.serverboundPlay().register(Request.TYPE, Request.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(GestureRules.Sync.TYPE, GestureRules.Sync.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(IncomingRules.Sync.TYPE, IncomingRules.Sync.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(IncomingRules.Ready.TYPE, IncomingRules.Ready.CODEC);
        ServerLifecycleEvents.SERVER_STARTING.register(server -> {
            rules = GestureRules.load(FabricLoader.getInstance().getConfigDir().resolve("interaction-server.json"));
            incomingStore = server.getWorldPath(LevelResource.ROOT).resolve("interaction-incoming");
        });
        ServerPlayConnectionEvents.JOIN.register((listener, sender, server) -> {
            if (ServerPlayNetworking.canSend(listener.player, IncomingRules.Ready.TYPE)) pending.add(listener.player.getUUID());
            if (ServerPlayNetworking.canSend(listener.player, GestureRules.Sync.TYPE)) sender.sendPacket(rules.sync());
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.getTickCount() % 20 == 0) dirty.removeIf(owner -> {
                if (!flush(owner)) return false;
                if (server.getPlayerList().getPlayer(owner) == null) incoming.remove(owner);
                return true;
            });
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
            if (!dirty.contains(owner) || flush(owner)) {
                dirty.remove(owner);
                incoming.remove(owner);
            }
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> dirty.removeIf(this::flush));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            cooldowns.clear();
            pending.clear();
            dirty.clear();
            saveErrors.clear();
            incoming.clear();
        });
        ServerPlayNetworking.registerGlobalReceiver(IncomingRules.Sync.TYPE, (sync, context) -> {
            ServerPlayer recipient = context.player();
            UUID owner = recipient.getUUID();
            if (!sync.rules().equals(profile(owner))) {
                incoming.put(owner, sync.rules());
                dirty.add(owner);
            }
            pending.remove(owner);
        });
        ServerPlayNetworking.registerGlobalReceiver(Request.TYPE, (request, context) -> perform(context.player(), request));
    }

    private Path profileFile(UUID owner) { return incomingStore.resolve(owner + ".json"); }

    private IncomingRules profile(UUID owner) {
        return incoming.computeIfAbsent(owner, id -> IncomingRules.load(profileFile(id)));
    }

    private boolean flush(UUID owner) {
        try {
            profile(owner).save(profileFile(owner));
            saveErrors.remove(owner);
            return true;
        } catch (IOException e) {
            if (saveErrors.add(owner)) LOG.warn("Could not save interaction permissions for {}", owner, e);
            return false;
        }
    }

    private void perform(ServerPlayer from, Request request) {
        var gestures = Gesture.values();
        if (request.gesture >= gestures.length || from.isSpectator() || !from.isAlive()) return;
        Gesture gesture = gestures[request.gesture];
        GestureRules.Rule rule = rules.get(gesture);
        if (!rule.enabled()) return;
        ServerLevel level = from.level();
        ServerPlayer to = from.level().getServer().getPlayerList().getPlayer(request.target);
        if (to == null || to == from || !to.isAlive() || to.isSpectator() || to.level() != level
                || !Gesture.inRange(from.distanceToSqr(to), rule.maxDistance()) || !from.hasLineOfSight(to)) {
            from.sendSystemMessage(Component.literal("⚠ | ").append(Component.translatableWithFallback("interaction.unavailable",
                    "Игрок слишком далеко или недоступен.")).withStyle(ChatFormatting.RED));
            return;
        }

        if (pending.contains(to.getUUID()) || profile(to.getUUID()).blocks(from.getGameProfile().name(), gesture)) {
            from.sendSystemMessage(Component.translatableWithFallback("interaction.incoming.denied",
                    "You are not allowed to perform this action.").withStyle(ChatFormatting.RED));
            return;
        }

        long now = System.nanoTime();
        EnumMap<Gesture, Long> previous = cooldowns.computeIfAbsent(from.getUUID(), key -> new EnumMap<>(Gesture.class));
        Long last = previous.get(gesture);
        if (last != null && remaining(now, last, rule) > 0) {
            long seconds = Math.ceilDiv(remaining(now, last, rule), 1_000_000_000L);
            from.sendOverlayMessage(Component.translatableWithFallback("interaction.cooldown", "Wait %s s.", seconds)
                    .withStyle(ChatFormatting.RED));
            return;
        }
        previous.put(gesture, now);

        GestureEffects.particles(gesture, from, to, (type, origin, offset, count, spreadXz, spreadY) ->
                level.sendParticles(type, origin.getX(), origin.getY() + offset, origin.getZ(), count,
                        spreadXz, spreadY, spreadXz, 0));

        from.sendSystemMessage(GestureEffects.outgoing(gesture, to.getDisplayName()));
        to.sendSystemMessage(GestureEffects.incoming(gesture, from.getDisplayName()));
        Component overlay = GestureEffects.overlay(gesture);
        from.sendOverlayMessage(overlay);
        to.sendOverlayMessage(overlay);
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
