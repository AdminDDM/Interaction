package rolano.interaction;

import com.mojang.brigadier.arguments.StringArgumentType;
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
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.PacketSender;
import net.fabricmc.fabric.api.networking.v1.S2CPlayChannelEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;

public final class Interaction implements ModInitializer {
    static final ResourceLocation REQUEST = new ResourceLocation("interaction", "gesture_v1");
    static final ResourceLocation RULES = new ResourceLocation("interaction", "server_rules_v1");
    static final ResourceLocation SYNC = new ResourceLocation("interaction", "incoming_rules_v1");
    static final ResourceLocation READY = new ResourceLocation("interaction", "incoming_ready_v1");

    record Request(UUID target, int gesture) {
        void write(FriendlyByteBuf buffer) {
            buffer.writeUUID(target);
            buffer.writeByte(gesture);
        }
    }

    public interface LocalizedPlayer {
        String interaction$locale();
    }

    private static String locale(ServerPlayer player) {
        return ((LocalizedPlayer) player.connection).interaction$locale();
    }

    static long ceilSeconds(long nanos) {
        return (nanos + 999_999_999L) / 1_000_000_000L;
    }

    private final Map<UUID, IncomingRules> incoming = new HashMap<>();
    private final Set<UUID> pending = new HashSet<>();
    private final Set<UUID> readySent = new HashSet<>();
    private final Set<UUID> rulesSent = new HashSet<>();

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




        ServerLifecycleEvents.SERVER_STARTING.register(server -> {
            serverIncoming = new ServerIncoming(FabricLoader.getInstance().getConfigDir().resolve("interaction-incoming-server"));
            rules = GestureRules.load(FabricLoader.getInstance().getConfigDir().resolve("interaction-server.json"));
        });
        ServerPlayConnectionEvents.JOIN.register((listener, sender, server) -> advertise(listener.player, sender));
        S2CPlayChannelEvents.REGISTER.register((listener, sender, server, channels) -> {
            if (channels.contains(READY) || channels.contains(RULES)) {
                server.execute(() -> {
                    ServerPlayer player = listener.player;
                    if (server.getPlayerList().getPlayer(player.getUUID()) == player) advertise(player, sender);
                });
            }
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
            readySent.remove(owner);
            rulesSent.remove(owner);
            incoming.remove(owner);
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            cooldowns.clear();
            pending.clear();
            readySent.clear();
            rulesSent.clear();
            incoming.clear();
        });
        ServerPlayNetworking.registerGlobalReceiver(SYNC, (server, player, handler, buffer, sender) -> {
            IncomingRules received;
            try {
                received = IncomingRules.Sync.read(buffer).rules();
            } catch (RuntimeException invalid) {
                return;
            }
            server.execute(() -> {
                UUID owner = player.getUUID();
                if (server.getPlayerList().getPlayer(owner) != player) return;
                if (received.equals(IncomingRules.OPEN)) incoming.remove(owner);
                else incoming.put(owner, received);
                pending.remove(owner);
            });
        });
        ServerPlayNetworking.registerGlobalReceiver(REQUEST, (server, player, handler, buffer, sender) -> {
            if (buffer.readableBytes() != 17) return;
            Request request = new Request(buffer.readUUID(), buffer.readUnsignedByte());
            server.execute(() -> {
                if (server.getPlayerList().getPlayer(player.getUUID()) == player) perform(player, request);
            });
        });
    }

    private void advertise(ServerPlayer player, PacketSender sender) {
        UUID owner = player.getUUID();
        if (ServerPlayNetworking.canSend(player, READY) && readySent.add(owner)) {
            pending.add(owner);
            sender.sendPacket(READY, PacketByteBufs.empty());
        }
        if (ServerPlayNetworking.canSend(player, RULES) && rulesSent.add(owner)) {
            FriendlyByteBuf buffer = PacketByteBufs.create();
            rules.sync().write(buffer);
            sender.sendPacket(RULES, buffer);
        }
    }

    private LiteralArgumentBuilder<CommandSourceStack> incomingCommand() {
        var incoming = Commands.literal("incoming").executes(c -> runIncoming(c));
        incoming.then(Commands.literal("status")
                .executes(c -> runIncoming(c, "status"))
                .then(Commands.argument("player", StringArgumentType.word())
                        .suggests((c, b) -> suggestIncoming(c, b, "status"))
                        .executes(c -> runIncoming(c, "status", StringArgumentType.getString(c, "player")))));
        return incoming.then(incomingMutation("reset", true));
    }

    private LiteralArgumentBuilder<CommandSourceStack> incomingMutation(String verb, boolean optional) {
        var command = Commands.literal(verb);
        var action = Commands.argument("action", StringArgumentType.word())
                .suggests((c, b) -> suggestIncoming(c, b, verb));
        if (optional) {
            command.executes(c -> runIncoming(c, verb));
            action.executes(c -> runIncoming(c, verb, StringArgumentType.getString(c, "action")));
        }
        action.then(Commands.argument("scope", StringArgumentType.greedyString())
                .suggests((c, b) -> suggestIncoming(c, b, verb, StringArgumentType.getString(c, "action")))
                .executes(c -> runIncoming(c, verb, StringArgumentType.getString(c, "action"),
                        StringArgumentType.getString(c, "scope"))));
        return command.then(action);
    }

    private java.util.concurrent.CompletableFuture<com.mojang.brigadier.suggestion.Suggestions> suggestIncoming(
            CommandContext<CommandSourceStack> context, SuggestionsBuilder builder, String... leading) {
        String[] parts = java.util.Arrays.copyOf(leading, leading.length + 1);
        parts[leading.length] = builder.getRemaining();
        var online = context.getSource().getServer().getPlayerList().getPlayers().stream()
                .map(p -> p.getGameProfile().getName()).toList();
        ServerIncoming.complete(parts, online).forEach(builder::suggest);
        return builder.buildFuture();
    }

    private int runIncoming(CommandContext<CommandSourceStack> context, String... args)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        var player = context.getSource().getPlayerOrException();
        var reply = serverIncoming.command(player.getUUID(), args);
        var locale = locale(player);
        player.sendSystemMessage(Component.literal(reply.text(locale != null && locale.startsWith("ru")))
                .withStyle(reply.success() ? ChatFormatting.GREEN : ChatFormatting.RED));
        return reply.success() ? 1 : 0;
    }

    private LiteralArgumentBuilder<CommandSourceStack> gestureCommand(
            LiteralArgumentBuilder<CommandSourceStack> command, Gesture gesture) {
        return command.then(Commands.argument("player", StringArgumentType.word())
                .executes(context -> performCommand(context, gesture)));
    }

    private int performCommand(CommandContext<CommandSourceStack> context, Gesture gesture)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        var source = context.getSource();
        ServerPlayer from = source.getPlayerOrException();
        ServerPlayer to = source.getServer().getPlayerList().getPlayerByName(
                StringArgumentType.getString(context, "player"));
        return perform(from, to, gesture.ordinal(), true) ? 1 : 0;
    }

    private void perform(ServerPlayer from, Request request) {
        ServerLevel level = from.serverLevel();
        perform(from, level.getServer().getPlayerList().getPlayer(request.target), request.gesture, false);
    }

    private boolean perform(ServerPlayer from, ServerPlayer to, int action, boolean command) {
        var gestures = Gesture.values();
        if (action < 0 || action >= gestures.length || from.isSpectator() || !from.isAlive()) return false;
        Gesture gesture = gestures[action];
        GestureRules.Rule rule = rules.get(gesture);
        String locale = locale(from);
        if (!rule.enabled()) {
            if (command) from.sendSystemMessage(Messages.text(locale, "interaction.unavailable").withStyle(ChatFormatting.RED));
            return false;
        }
        ServerLevel level = from.serverLevel();
        if (to == null || to == from || !to.isAlive() || to.isSpectator() || to.level() != level
                || !Gesture.inRange(from.distanceToSqr(to), rule.maxDistance()) || !from.hasLineOfSight(to)) {
            from.sendSystemMessage(Component.literal("⚠ | ").append(Messages.text(locale, "interaction.unavailable")).withStyle(ChatFormatting.RED));
            return false;
        }

        if (serverIncoming.blocks(to.getUUID(), from.getGameProfile().getName(), gesture.id)
                || pending.contains(to.getUUID()) || incoming.getOrDefault(to.getUUID(), IncomingRules.OPEN).blocks(from.getGameProfile().getName(), gesture)) {
            from.sendSystemMessage(Messages.text(locale, "interaction.incoming.denied").withStyle(ChatFormatting.RED));
            return false;
        }

        long now = System.nanoTime();
        EnumMap<Gesture, Long> previous = cooldowns.computeIfAbsent(from.getUUID(), key -> new EnumMap<>(Gesture.class));
        Long last = previous.get(gesture);
        if (last != null && remaining(now, last, rule) > 0) {
            long seconds = ceilSeconds(remaining(now, last, rule));
            from.displayClientMessage(Messages.text(locale, "interaction.cooldown", seconds).withStyle(ChatFormatting.RED), true);
            return false;
        }
        previous.put(gesture, now);

        GestureEffects.particles(gesture, from, to, (type, origin, offset, count, spreadXz, spreadY) ->
                level.sendParticles(type, origin.getX(), origin.getY() + offset, origin.getZ(), count,
                        spreadXz, spreadY, spreadXz, 0));

        from.sendSystemMessage(GestureEffects.outgoing(gesture, to.getDisplayName(), locale));
        to.sendSystemMessage(GestureEffects.incoming(gesture, from.getDisplayName(), locale(to)));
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
        return true;
    }

    static long remaining(long now, long last, GestureRules.Rule rule) {
        return Math.max(0, rule.cooldownNanos() - (now - last));
    }

}
