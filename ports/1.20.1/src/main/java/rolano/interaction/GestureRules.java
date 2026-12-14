package rolano.interaction;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumMap;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.LoggerFactory;

final class GestureRules {
    record Rule(boolean enabled, int cooldownSeconds, double maxDistance) {
        long cooldownNanos() { return cooldownSeconds * 1_000_000_000L; }
    }

    record Sync(double[] distances) {
        void write(FriendlyByteBuf buffer) {
            buffer.writeVarInt(distances.length);
            for (double value : distances) buffer.writeDouble(value);
        }

        static Sync read(FriendlyByteBuf buffer) {
            int count = buffer.readVarInt();
            if (count < 0 || count > 64 || buffer.readableBytes() != count * Double.BYTES) {
                throw new IllegalArgumentException("Invalid gesture rule count");
            }
            double[] values = new double[count];
            for (int i = 0; i < count; i++) {
                double value = buffer.readDouble();
                values[i] = Double.isFinite(value) ? Math.min(64, Math.max(0, value)) : 0;
            }
            return new Sync(values);
        }

        double distance(Gesture gesture) {
            return gesture.ordinal() < distances.length ? distances[gesture.ordinal()] : 0;
        }
    }

    private final EnumMap<Gesture, Rule> rules = new EnumMap<>(Gesture.class);

    GestureRules() {
        for (Gesture gesture : Gesture.values()) {
            rules.put(gesture, new Rule(true, gesture == Gesture.LOVE ? 30 : 10, Gesture.MAX_DISTANCE));
        }
    }

    Rule get(Gesture gesture) { return rules.get(gesture); }

    Sync sync() {
        double[] distances = new double[rules.size()];
        for (Gesture gesture : Gesture.values()) {
            Rule rule = get(gesture);
            distances[gesture.ordinal()] = rule.enabled() ? rule.maxDistance() : 0;
        }
        return new Sync(distances);
    }

    static GestureRules load(Path file) {
        GestureRules result = new GestureRules();
        try {
            if (Files.notExists(file)) {
                Files.createDirectories(file.getParent());
                Files.writeString(file, new GsonBuilder().setPrettyPrinting().create().toJson(result.toJson()) + "\n");
            } else {
                try (var reader = Files.newBufferedReader(file)) {
                    JsonObject root = JsonParser.parseReader(reader).getAsJsonObject().getAsJsonObject("gestures");
                    if (root == null) return result;
                    for (Gesture gesture : Gesture.values()) {
                        if (!root.has(gesture.id)) continue;
                        try {
                            JsonObject row = root.getAsJsonObject(gesture.id);
                            Rule fallback = result.get(gesture);
                            boolean enabled = row.has("enabled") ? row.get("enabled").getAsBoolean() : fallback.enabled();
                            int cooldown = row.has("cooldownSeconds") ? Math.min(3600, Math.max(0, row.get("cooldownSeconds").getAsInt())) : fallback.cooldownSeconds();
                            double distance = row.has("maxDistance") ? row.get("maxDistance").getAsDouble() : fallback.maxDistance();
                            distance = Double.isFinite(distance) ? Math.min(64, Math.max(0.1, distance)) : fallback.maxDistance();
                            result.rules.put(gesture, new Rule(enabled, cooldown, distance));
                        } catch (RuntimeException e) {
                            LoggerFactory.getLogger("Interaction").warn("Invalid server rules for {}; using defaults", gesture.id);
                        }
                    }
                }
            }
        } catch (IOException | RuntimeException e) {
            LoggerFactory.getLogger("Interaction").warn("Could not read interaction server settings; using defaults", e);
        }
        return result;
    }

    private JsonObject toJson() {
        JsonObject gestures = new JsonObject();
        for (Gesture gesture : Gesture.values()) {
            Rule rule = get(gesture);
            JsonObject row = new JsonObject();
            row.addProperty("enabled", rule.enabled());
            row.addProperty("cooldownSeconds", rule.cooldownSeconds());
            row.addProperty("maxDistance", rule.maxDistance());
            gestures.add(gesture.id, row);
        }
        JsonObject root = new JsonObject();
        root.add("gestures", gestures);
        return root;
    }
}
