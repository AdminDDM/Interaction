package rolano.interaction;

import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.commands.suggestions.SuggestionProviders;
import net.minecraft.server.MinecraftServer;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import rolano.interaction.rules.ServerIncoming;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import java.util.EnumMap;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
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

public final class Interaction implements ModInitializer {
    record Request(UUID target, int gesture) implements CustomPacketPayload {
        static final Type<Request> TYPE = new Type<>(Identifier.fromNamespaceAndPath("interaction", "gesture_v1"));
        static final StreamCodec<RegistryFriendlyByteBuf, Request> CODEC = StreamCodec.of(
                (buffer, request) -> { buffer.writeUUID(request.target); buffer.writeByte(request.gesture); },
                buffer -> new Request(buffer.readUUID(), buffer.readUnsignedByte()));

        @Override public Type<Request> type() { return TYPE; }
    }

    private final Map<UUID, IncomingRules> incoming = new HashMap<>();
    private final Set<UUID> pending = new HashSet<>();

    private GestureRules rules = new GestureRules();
    private ServerIncoming serverIncoming;
    private final Map<UUID, EnumMap<Gesture, Long>> cooldowns = new HashMap<>();

    @Override public void onInitialize() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) -> {
            var root = Commands.literal("interaction");
            for (Gesture gesture : Gesture.values()) {
                root.then(gestureCommand(Commands.literal(gesture.id), gesture));
                String alias = switch (gesture) {
                    case HUG -> "hug";
                    case TIGHT_HUG -> "huuug";
                    case KISS -> "kiss";
                    case HANDSHAKE -> "handshake";
                    case PURR -> "purr";
                    case PASSIONATE_KISS -> "kiiiss";
                    case LOVE -> "love";
                    case THANK -> "thank";
                };
                if (dispatcher.getRoot().getChild(alias) == null)
                    dispatcher.register(gestureCommand(Commands.literal(alias), gesture));
            }
            root.then(incomingCommand());
            root.then(incomingMutation("permit", false));
            root.then(incomingMutation("restrict", false));
            dispatcher.register(root);
        });
        PayloadTypeRegistry.serverboundPlay().register(Request.TYPE, Request.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(GestureRules.Sync.TYPE, GestureRules.Sync.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(IncomingRules.Sync.TYPE, IncomingRules.Sync.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(IncomingRules.Ready.TYPE, IncomingRules.Ready.CODEC);
        ServerLifecycleEvents.SERVER_STARTING.register(server -> {
            serverIncoming = new ServerIncoming(FabricLoader.getInstance().getConfigDir().resolve("interaction-incoming-server"));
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
            serverIncoming.forget(owner);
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

    private LiteralArgumentBuilder<CommandSourceStack> incomingCommand() {
        var incoming = Commands.literal("incoming").executes(c -> runIncoming(c));
        incoming.then(Commands.literal("status")
                .executes(c -> runIncoming(c, "status"))
                .then(Commands.argument("player", StringArgument.word())
                        .suggests(SuggestionProviders.serverOnly((server, c, b) -> suggestIncoming(server, b, "status")))
                        .executes(c -> runIncoming(c, "status", StringArgument.getString(c, "player")))));
        return incoming.then(incomingMutation("reset", true));
    }

    private LiteralArgumentBuilder<CommandSourceStack> incomingMutation(String verb, boolean optional) {
        var command = Commands.literal(verb);
        var action = Commands.argument("action", StringArgument.word())
                .suggests(SuggestionProviders.serverOnly((server, c, b) -> suggestIncoming(server, b, verb)));
        if (optional) {
            command.executes(c -> runIncoming(c, verb));
            action.executes(c -> runIncoming(c, verb, StringArgument.getString(c, "action")));
        }
        action.then(Commands.argument("scope", StringArgument.greedyString())
                .suggests(SuggestionProviders.serverOnly((server, c, b) -> suggestIncoming(server, b, verb, StringArgument.getString(c, "action"))))
                .executes(c -> runIncoming(c, verb, StringArgument.getString(c, "action"),
                        StringArgument.getString(c, "scope"))));
        return command.then(action);
    }

    private java.util.concurrent.CompletableFuture<com.mojang.brigadier.suggestion.Suggestions> suggestIncoming(
            MinecraftServer server, SuggestionsBuilder builder, String... leading) {
        String[] parts = java.util.Arrays.copyOf(leading, leading.length + 1);
        parts[leading.length] = builder.getRemaining();
        var online = server.getPlayerList().getPlayers().stream()
                .map(p -> p.getGameProfile().name()).toList();
        ServerIncoming.complete(parts, online).forEach(builder::suggest);
        return builder.buildFuture();
    }

    private int runIncoming(CommandContext<CommandSourceStack> context, String... args)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        var player = context.getSource().getPlayerOrException();
        var reply = serverIncoming.command(player.getUUID(), args);
        var locale = player.clientInformation().language();
        player.sendSystemMessage(Component.literal(reply.text(locale != null && locale.startsWith("ru")))
                .withStyle(reply.success() ? ChatFormatting.GREEN : ChatFormatting.RED));
        return reply.success() ? 1 : 0;
    }

    private LiteralArgumentBuilder<CommandSourceStack> gestureCommand(
            LiteralArgumentBuilder<CommandSourceStack> command, Gesture gesture) {
        return command.then(Commands.argument("player", StringArgument.word())
                .executes(context -> performCommand(context, gesture)));
    }

    private int performCommand(CommandContext<CommandSourceStack> context, Gesture gesture)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        var source = context.getSource();
        ServerPlayer from = source.getPlayerOrException();
        ServerPlayer to = source.getServer().getPlayerList().getPlayerByName(
                StringArgument.getString(context, "player"));
        return perform(from, to, gesture.ordinal(), true) ? 1 : 0;
    }

    private void perform(ServerPlayer from, Request request) {
        ServerLevel level = from.level();
        perform(from, from.level().getServer().getPlayerList().getPlayer(request.target), request.gesture, false);
    }

    private boolean perform(ServerPlayer from, ServerPlayer to, int action, boolean command) {
        var gestures = Gesture.values();
        if (action < 0 || action >= gestures.length || from.isSpectator() || !from.isAlive()) return false;
        Gesture gesture = gestures[action];
        GestureRules.Rule rule = rules.get(gesture);
        String locale = from.clientInformation().language();
        if (!rule.enabled()) {
            if (command) from.sendSystemMessage(Messages.text(locale, "interaction.unavailable").withStyle(ChatFormatting.RED));
            return false;
        }
        ServerLevel level = from.level();
        if (to == null || to == from || !to.isAlive() || to.isSpectator() || to.level() != level
                || !Gesture.inRange(from.distanceToSqr(to), rule.maxDistance()) || !from.hasLineOfSight(to)) {
            from.sendSystemMessage(Component.literal("⚠ | ").append(Messages.text(locale, "interaction.unavailable")).withStyle(ChatFormatting.RED));
            return false;
        }

        if (serverIncoming.blocks(to.getUUID(), from.getGameProfile().name(), gesture.id)
                || pending.contains(to.getUUID()) || incoming.getOrDefault(to.getUUID(), IncomingRules.OPEN).blocks(from.getGameProfile().name(), gesture)) {
            from.sendSystemMessage(Messages.text(locale, "interaction.incoming.denied").withStyle(ChatFormatting.RED));
            return false;
        }

        long now = System.nanoTime();
        EnumMap<Gesture, Long> previous = cooldowns.computeIfAbsent(from.getUUID(), key -> new EnumMap<>(Gesture.class));
        Long last = previous.get(gesture);
        if (last != null && remaining(now, last, rule) > 0) {
            long seconds = Math.ceilDiv(remaining(now, last, rule), 1_000_000_000L);
            from.sendOverlayMessage(Messages.text(locale, "interaction.cooldown", seconds)
                    .withStyle(ChatFormatting.RED));
            return false;
        }
        previous.put(gesture, now);

        GestureEffects.particles(gesture, from, to, (type, origin, offset, count, spreadXz, spreadY) ->
                level.sendParticles(type, origin.getX(), origin.getY() + offset, origin.getZ(), count,
                        spreadXz, spreadY, spreadXz, 0));

        from.sendSystemMessage(GestureEffects.outgoing(gesture, to.getDisplayName(), locale));
        to.sendSystemMessage(GestureEffects.incoming(gesture, from.getDisplayName(), to.clientInformation().language()));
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
        return true;
    }

    static long remaining(long now, long last, GestureRules.Rule rule) {
        return Math.max(0, rule.cooldownNanos() - (now - last));
    }

}
