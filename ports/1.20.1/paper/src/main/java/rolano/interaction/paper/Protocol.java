package rolano.interaction.paper;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

final class Protocol {
    static final String REQUEST = "interaction:gesture_v1";
    static final String RULES = "interaction:server_rules_v1";
    static final String SYNC = "interaction:incoming_rules_v1";
    static final String READY = "interaction:incoming_ready_v1";
    static final byte[] EMPTY_PAYLOAD = new byte[0];
    static final int ALL_ACTIONS = 0xff;

    record Request(UUID target, int action) {}
    record ExceptionRule(int allowed, int blocked) {}
    record Incoming(int blocked, Map<String, ExceptionRule> players) {
        static final Incoming OPEN = new Incoming(0, Map.of());

        boolean blocks(String sender, int action) {
            int bit = 1 << action;
            ExceptionRule override = players.get(sender);
            if (override != null) {
                if ((override.blocked & bit) != 0) return true;
                if ((override.allowed & bit) != 0) return false;
            }
            return (blocked & bit) != 0;
        }
    }

    static Request request(byte[] bytes) {
        if (bytes.length != 17) return null;
        ByteBuffer data = ByteBuffer.wrap(bytes);
        return new Request(new UUID(data.getLong(), data.getLong()), Byte.toUnsignedInt(data.get()));
    }

    static Incoming incoming(byte[] bytes) {
        ByteBuffer data = ByteBuffer.wrap(bytes);
        int blocked = varInt(data);
        int count = varInt(data);
        if (count < 0 || count > 512 || count > data.remaining() / 4) {
            throw new IllegalArgumentException("Invalid exception count");
        }
        Map<String, ExceptionRule> players = new HashMap<>((count * 4 + 2) / 3);
        for (int i = 0; i < count; i++) {
            int length = varInt(data);
            if (length <= 0 || length > 192 || length > data.remaining()) {
                throw new IllegalArgumentException("Invalid username length");
            }
            int start = data.position();
            String name = new String(bytes, start, length, StandardCharsets.UTF_8);
            data.position(start + length);
            int allow = varInt(data) & ALL_ACTIONS;
            int deny = varInt(data) & ALL_ACTIONS;
            if (name.length() <= 64 && !name.isBlank() && !name.codePoints().anyMatch(Character::isISOControl)
                    && (allow | deny) != 0) {
                players.put(name.toLowerCase(Locale.ROOT), new ExceptionRule(allow & ~deny, deny));
            }
        }
        if (data.hasRemaining()) throw new IllegalArgumentException("Trailing data");
        return new Incoming(blocked & ALL_ACTIONS, Map.copyOf(players));
    }

    static byte[] rules(double[] distances) {
        ByteBuffer data = ByteBuffer.allocate(1 + Double.BYTES * distances.length);
        data.put((byte) distances.length);
        for (double distance : distances) data.putDouble(distance);
        return data.array();
    }

    private static int varInt(ByteBuffer data) {
        int result = 0;
        for (int shift = 0; shift <= 28; shift += 7) {
            int value = Byte.toUnsignedInt(data.get());
            if (shift == 28 && (value & 0xf0) != 0) throw new IllegalArgumentException("Invalid VarInt");
            result |= (value & 0x7f) << shift;
            if ((value & 0x80) == 0) return result;
        }
        throw new IllegalArgumentException("Invalid VarInt");
    }

    private Protocol() {}
}
