package rolano.interaction;

import com.google.gson.Gson;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

record IncomingRules(int blocked, Map<String, ExceptionRule> players) {
    private static final Gson JSON = new Gson();
    private static final Logger LOG = LoggerFactory.getLogger("Interaction");
    private static final int ALL = (1 << Gesture.values().length) - 1;
    static final int MAX_PLAYERS = 512;
    static final IncomingRules OPEN = new IncomingRules(0, Map.of());
    private static final IncomingRules CLOSED = new IncomingRules(ALL, Map.of());

    enum Setting {
        DEFAULT, ALLOW, BLOCK;

        Setting next() {
            return switch (this) {
                case DEFAULT -> ALLOW;
                case ALLOW -> BLOCK;
                case BLOCK -> DEFAULT;
            };
        }
    }

    record ExceptionRule(int allowed, int blocked) {
        ExceptionRule {
            blocked &= ALL;
            allowed &= ALL & ~blocked;
        }
    }

    IncomingRules {
        blocked &= ALL;
        Map<String, ExceptionRule> normalized = new LinkedHashMap<>();
        if (players != null) {
            for (var entry : players.entrySet()) {
                String name = key(entry.getKey());
                ExceptionRule override = entry.getValue();
                if (name != null && override != null && (override.allowed | override.blocked) != 0) {
                    normalized.put(name, override);
                    if (normalized.size() == MAX_PLAYERS) break;
                }
            }
        }
        players = Map.copyOf(normalized);
    }

    private static String key(String name) {
        if (name == null || name.isBlank() || name.length() > 64 || name.codePoints().anyMatch(Character::isISOControl)) return null;
        return name.toLowerCase(Locale.ROOT);
    }

    private static int bit(Gesture gesture) { return 1 << gesture.ordinal(); }

    boolean blocks(String sender, Gesture gesture) {
        return switch (setting(sender, gesture)) {
            case ALLOW -> false;
            case BLOCK -> true;
            case DEFAULT -> (blocked & bit(gesture)) != 0;
        };
    }

    Setting setting(String sender, Gesture gesture) {
        String name = key(sender);
        if (name == null) return Setting.DEFAULT;
        ExceptionRule override = players.get(name);
        if (override == null) return Setting.DEFAULT;
        int bit = bit(gesture);
        if ((override.blocked & bit) != 0) return Setting.BLOCK;
        if ((override.allowed & bit) != 0) return Setting.ALLOW;
        return Setting.DEFAULT;
    }

    IncomingRules toggleGlobal(Gesture gesture) {
        return new IncomingRules(blocked ^ bit(gesture), players);
    }

    IncomingRules withSetting(String sender, Gesture gesture, Setting setting) {
        String name = key(sender);
        if (name == null) throw new IllegalArgumentException("Invalid player name");
        ExceptionRule previous = players.get(name);
        if (previous == null && setting != Setting.DEFAULT && players.size() >= MAX_PLAYERS) {
            throw new IllegalArgumentException("Too many player overrides");
        }
        int bit = bit(gesture);
        int allowed = previous == null ? 0 : previous.allowed & ~bit;
        int denied = previous == null ? 0 : previous.blocked & ~bit;
        if (setting == Setting.ALLOW) allowed |= bit;
        if (setting == Setting.BLOCK) denied |= bit;
        Map<String, ExceptionRule> updated = new LinkedHashMap<>(players);
        if ((allowed | denied) == 0) updated.remove(name);
        else updated.put(name, new ExceptionRule(allowed, denied));
        return new IncomingRules(blocked, updated);
    }

    static IncomingRules load(Path file) {
        if (Files.notExists(file)) return OPEN;
        try (var reader = Files.newBufferedReader(file)) {
            IncomingRules saved = JSON.fromJson(reader, IncomingRules.class);
            if (saved != null) return saved;
        } catch (IOException | RuntimeException e) {
            LOG.warn("Could not read interaction permissions from {}", file, e);
        }
        return CLOSED;
    }

    void save(Path file) throws IOException {
        Files.createDirectories(file.getParent());
        Path temp = Files.createTempFile(file.getParent(), "incoming-", ".tmp");
        try {
            Files.writeString(temp, JSON.toJson(this));
            Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    record Sync(IncomingRules rules) implements CustomPacketPayload {
        static final Type<Sync> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("interaction", "incoming_rules_v1"));
        static final StreamCodec<RegistryFriendlyByteBuf, Sync> CODEC = StreamCodec.of(
                (buffer, sync) -> {
                    buffer.writeVarInt(sync.rules.blocked);
                    buffer.writeVarInt(sync.rules.players.size());
                    sync.rules.players.forEach((name, ruling) -> {
                        buffer.writeUtf(name, 64);
                        buffer.writeVarInt(ruling.allowed);
                        buffer.writeVarInt(ruling.blocked);
                    });
                },
                buffer -> {
                    int blocked = buffer.readVarInt(), count = buffer.readVarInt();
                    if (count < 0 || count > MAX_PLAYERS) throw new IllegalArgumentException("Invalid interaction rule count");
                    Map<String, ExceptionRule> players = new LinkedHashMap<>();
                    for (int i = 0; i < count; i++) {
                        players.put(buffer.readUtf(64), new ExceptionRule(buffer.readVarInt(), buffer.readVarInt()));
                    }
                    return new Sync(new IncomingRules(blocked, players));
                });

        @Override public Type<Sync> type() { return TYPE; }
    }

    record Ready() implements CustomPacketPayload {
        static final Type<Ready> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("interaction", "incoming_ready_v1"));
        static final StreamCodec<RegistryFriendlyByteBuf, Ready> CODEC = StreamCodec.unit(new Ready());

        @Override public Type<Ready> type() { return TYPE; }
    }
}
