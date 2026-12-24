package rolano.interaction;

import java.util.List;
import net.minecraft.network.chat.Component;

enum Gesture {
    HUG("hug", "Hug", "✋", 5),
    TIGHT_HUG("tight_hug", "Tight hug", "✋", 5),
    KISS("kiss", "Kiss", "♥", 5),
    HANDSHAKE("handshake", "Handshake", "✋", 10),
    PURR("purr", "Purr", "🐈", 0),
    PASSIONATE_KISS("passionate_kiss", "Passionate kiss", "💋", 5),
    LOVE("love", "Declare love", "❤", 5),
    THANK("thank", "Thank", "❤", 0);

    static final List<Gesture> PICKER_ORDER = List.of(THANK, PURR, HANDSHAKE, HUG, TIGHT_HUG, KISS, PASSIONATE_KISS, LOVE);

    final String id;
    final String name;
    final String symbol;
    static final double MAX_DISTANCE = 3.0;
    final double soundReach;

    Gesture(String id, String name, String symbol, double soundReach) {
        this.id = id;
        this.name = name;
        this.symbol = symbol;
        this.soundReach = soundReach;
    }

    static boolean inRange(double distanceSquared, double maxDistance) {
        return maxDistance > 0 && distanceSquared <= maxDistance * maxDistance;
    }

    Component label() {
        return Component.translatableWithFallback("interaction.gesture." + id, name);
    }
}
