package rolano.interaction;

import com.google.gson.Gson;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;
import net.minecraft.network.chat.Component;
import org.slf4j.LoggerFactory;

final class WheelOptions {
    private static final Gson JSON = new Gson();
    private static final String[] DEFAULTS = {"thank", "purr", "handshake", "hug", "tight_hug", "kiss", "passionate_kiss", "love"};
    static final List<String> CHOICES = Stream.concat(Gesture.PICKER_ORDER.stream().map(g -> g.id), Stream.of("none")).toList();
    private final Path file;
    private final String[] defaults = DEFAULTS.clone();
    private final Map<String, String[]> byName = new LinkedHashMap<>();

    private boolean colorful;

    private record Data(Integer count, String[] slots, Map<String, String[]> players, Boolean colorful) {}

    WheelOptions(Path file) {
        this.file = file;
        if (!Files.isRegularFile(file)) return;
        try (var reader = Files.newBufferedReader(file)) {
            Data saved = JSON.fromJson(reader, Data.class);
            if (saved == null) return;
            colorful = Boolean.TRUE.equals(saved.colorful());
            if (saved.slots() != null) {
                int limit = saved.count() == null ? 8 : Math.min(8, Math.max(2, saved.count()));
                System.arraycopy(validSlots(saved.slots(), limit), 0, defaults, 0, 8);
            }
            if (saved.players() != null) {
                saved.players().forEach((name, slots) -> {
                    if (name != null && !name.isBlank() && slots != null) byName.put(key(name), validSlots(slots, 8));
                });
            }
        } catch (IOException | RuntimeException e) {
            LoggerFactory.getLogger("Interaction").warn("Could not read interaction wheel settings", e);
        }
    }

    private static String key(String name) { return name.toLowerCase(Locale.ROOT); }

    private static String[] validSlots(String[] from, int limit) {
        String[] result = new String[8];
        Arrays.fill(result, "none");
        for (int i = 0; i < Math.min(limit, from.length); i++) {
            if (from[i] != null && CHOICES.contains(from[i])) result[i] = from[i];
        }
        return result;
    }

    private String[] forName(String name) {
        return name == null ? defaults : byName.getOrDefault(key(name), defaults);
    }

    boolean colorful() { return colorful; }

    void toggleTheme() {
        colorful = !colorful;
        save();
    }

    List<String> slots(String name) { return List.of(forName(name)); }

    List<String> active(String name) {
        return Arrays.stream(forName(name)).filter(id -> gesture(id) != null).toList();
    }

    void set(String name, int index, String value) {
        if (index < 0 || index >= 8 || value == null || !CHOICES.contains(value)) return;
        if (forName(name)[index].equals(value)) return;
        String[] slots = name == null ? defaults : byName.computeIfAbsent(key(name), unused -> defaults.clone());
        slots[index] = value;
        save();
    }

    boolean hasOverride(String name) { return name != null && byName.containsKey(key(name)); }

    void reset(String name) {
        if (name != null && byName.remove(key(name)) != null) save();
    }

    static Gesture gesture(String id) {
        for (Gesture gesture : Gesture.values()) if (gesture.id.equals(id)) return gesture;
        return null;
    }

    static Component label(String id) {
        Gesture gesture = gesture(id);
        return gesture == null ? Component.translatable("interaction.settings.empty") : gesture.label();
    }


    private void save() {
        try {
            Files.createDirectories(file.getParent());
            Path temp = Files.createTempFile(file.getParent(), "interaction-wheel-", ".json");
            try {
                Files.writeString(temp, JSON.toJson(new Data(null, defaults, byName, colorful)));
                try {
                    Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                } catch (java.nio.file.AtomicMoveNotSupportedException e) {
                    Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
                }
            } finally {
                Files.deleteIfExists(temp);
            }
        } catch (IOException e) {
            LoggerFactory.getLogger("Interaction").warn("Could not save interaction wheel settings", e);
        }
    }
}
