package rolano.interaction.rules;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import java.util.regex.Pattern;

public final class ServerIncoming {
    private static final List<String> ACTIONS = List.of("hug", "tight_hug", "kiss", "handshake", "purr",
            "passionate_kiss", "love", "thank");
    private static final List<String> VERBS = List.of("permit", "restrict", "status", "reset");
    private static final Pattern USERNAME = Pattern.compile("[a-zA-Z0-9_]{1,16}");
    private static final int ALL = (1 << ACTIONS.size()) - 1;
    private static final int MAX_OVERRIDES = 512;
    private static final String USAGE = "/interaction <permit|restrict> <action|all> <global|player> · /interaction incoming [status|reset]";
    private static final Rules OPEN = new Rules(0, Map.of(), true);
    private static final Rules UNREADABLE = new Rules(ALL, Map.of(), false);

    private final Path directory;
    private final Map<UUID, Rules> online = new java.util.concurrent.ConcurrentHashMap<>();

    public ServerIncoming(Path directory) { this.directory = directory; }

    public record Reply(boolean success, String english, String russian) {
        public String text(boolean useRussian) { return useRussian ? russian : english; }
    }

    private record Override(int allowed, int blocked) {}
    private record Rules(int blocked, Map<String, Override> names, boolean readable) {
        boolean blocks(String sender, int bits) {
            var rule = names.get(sender);
            int effective = rule == null ? blocked : (blocked & ~rule.allowed()) | rule.blocked();
            return (effective & bits) != 0;
        }
    }

    public boolean blocks(UUID owner, String senderName, String actionId) {
        return load(owner).blocks(senderName.toLowerCase(Locale.ROOT), bits(actionId));
    }

    public void forget(UUID owner) { online.remove(owner); }

    public Reply command(UUID owner, String[] args) {
        if (args.length == 0) return status(load(owner), "");
        if (args[0].equalsIgnoreCase("incoming")) {
            if (args.length > 1 && !args[1].equalsIgnoreCase("status") && !args[1].equalsIgnoreCase("reset")) return usage();
            return command(owner, java.util.Arrays.copyOfRange(args, 1, args.length));
        }
        String verb = args[0].toLowerCase(Locale.ROOT);
        if (!VERBS.contains(verb) || args.length > 3) return usage();
        if (verb.equals("status")) {
            if (args.length > 2 || args.length == 2 && !validName(args[1])) return usage();
            return status(load(owner), args.length == 2 ? args[1].toLowerCase(Locale.ROOT) : "");
        }
        boolean reset = verb.equals("reset");
        if (!reset && args.length != 3) return usage();
        int bits = args.length == 1 ? ALL : bits(args[1]);
        if (bits == 0 || args.length == 3 && !validScope(args[2])) return usage();
        var old = load(owner);
        if (!old.readable()) return ioError();
        String name = args.length == 3 && !args[2].equalsIgnoreCase("global")
                ? playerName(args[2]).toLowerCase(Locale.ROOT) : null;
        var updated = new HashMap<>(old.names());
        int blocked = old.blocked();
        if (reset && args.length == 1) {
            blocked = 0;
            updated.clear();
        } else if (name == null) {
            blocked = verb.equals("restrict") ? blocked | bits : blocked & ~bits;
            if (reset) {
                for (String player : List.copyOf(updated.keySet())) {
                    var previous = updated.get(player);
                    set(updated, player, previous.allowed() & ~bits, previous.blocked() & ~bits);
                }
            }
        } else {
            var previous = updated.get(name);
            int allow = previous == null ? 0 : previous.allowed() & ~bits;
            int deny = previous == null ? 0 : previous.blocked() & ~bits;
            if (verb.equals("permit")) allow |= bits;
            if (verb.equals("restrict")) deny |= bits;
            if (previous == null && (allow | deny) != 0 && updated.size() >= MAX_OVERRIDES) {
                return new Reply(false, "At most 512 player exceptions are allowed.", "Можно задать не больше 512 исключений.");
            }
            set(updated, name, allow, deny);
        }
        var result = new Rules(blocked, Map.copyOf(updated), true);
        if (!result.equals(old)) {
            try { save(owner, result); }
            catch (IOException | RuntimeException e) { return ioError(); }
            online.put(owner, result);
        }
        return new Reply(true, "Incoming gesture rules saved for this server.", "Правила входящих жестов сохранены на этом сервере.");
    }

    public static List<String> complete(String[] args, Collection<String> onlineNames) {
        if (args.length == 0) return List.of();
        if (args.length > 1 && args[0].equalsIgnoreCase("incoming")) {
            if (args.length == 2) {
                String prefix = args[1].toLowerCase(Locale.ROOT);
                return List.of("status", "reset").stream().filter(s -> s.startsWith(prefix)).toList();
            }
            return complete(java.util.Arrays.copyOfRange(args, 1, args.length), onlineNames);
        }
        if (args.length > 3) return List.of();
        String prefix = args[args.length - 1].toLowerCase(Locale.ROOT);
        String verb = args[0].toLowerCase(Locale.ROOT);
        final Collection<String> options;
        if (args.length == 1) options = List.of("permit", "restrict", "incoming");
        else if (args.length == 2 && verb.equals("status")) options = onlineNames;
        else if (args.length == 2 && VERBS.contains(verb)) {
            var actions = new ArrayList<>(ACTIONS);
            actions.add("all");
            options = actions;
        } else if (args.length == 3 && !verb.equals("status") && VERBS.contains(verb) && bits(args[1]) != 0) {
            var scopes = new ArrayList<String>();
            scopes.add("global");
            onlineNames.forEach(name -> scopes.add(name.equalsIgnoreCase("global") ? "player:" + name : name));
            options = scopes;
        }
        else return List.of();
        return options.stream().filter(s -> s.toLowerCase(Locale.ROOT).startsWith(prefix)).toList();
    }

    private static boolean validScope(String scope) {
        return scope.equalsIgnoreCase("global") || validName(playerName(scope));
    }

    private static String playerName(String scope) {
        return scope.regionMatches(true, 0, "player:", 0, 7) ? scope.substring(7) : scope;
    }

    private static boolean validName(String name) { return USERNAME.matcher(name).matches(); }

    private static int bits(String id) {
        int index = ACTIONS.indexOf(id.toLowerCase(Locale.ROOT));
        return id.equalsIgnoreCase("all") ? ALL : index < 0 ? 0 : 1 << index;
    }

    private static void set(Map<String, Override> rules, String name, int allowed, int blocked) {
        if ((allowed | blocked) == 0) rules.remove(name);
        else rules.put(name, new Override(allowed, blocked));
    }

    private static Reply usage() { return new Reply(false, USAGE, USAGE); }
    private static Reply ioError() {
        return new Reply(false, "Could not read or save your server rules. Contact a server admin.",
                "Не удалось прочитать или сохранить серверные правила. Сообщи администратору.");
    }

    private static Reply status(Rules rules, String player) {
        if (!rules.readable()) return ioError();
        List<String> blocked = ACTIONS.stream().filter(action -> rules.blocks(player, bits(action))).toList();
        String suffix = player.isEmpty() ? "" : " (" + player + ")";
        return new Reply(true, "Server rules" + suffix + " · Blocked: " + (blocked.isEmpty() ? "none" : String.join(", ", blocked))
                + (player.isEmpty() ? " · Player exceptions: " + rules.names().size() : ""),
                "Серверные правила" + suffix + " · Запрещены: " + (blocked.isEmpty() ? "нет" : String.join(", ", blocked))
                + (player.isEmpty() ? " · Исключений для игроков: " + rules.names().size() : ""));
    }

    private Rules load(UUID owner) {
        return online.computeIfAbsent(owner, id -> {
            Path file = directory.resolve(id + ".properties");
            if (Files.notExists(file)) return OPEN;
            try {
                if (Files.size(file) > 65536) return UNREADABLE;
                var props = new Properties();
                try (var reader = Files.newBufferedReader(file)) { props.load(reader); }
                if (!"1".equals(props.getProperty("version"))) return UNREADABLE;
                int blocked = parseMask(props.getProperty("blocked"));
                Map<String, Override> others = new HashMap<>();
                for (String key : props.stringPropertyNames()) {
                    if (key.equals("version") || key.equals("blocked")) continue;
                    if (!key.startsWith("player.")) return UNREADABLE;
                    String name = key.substring("player.".length());
                    if (!validName(name) || others.size() >= MAX_OVERRIDES) return UNREADABLE;
                    String[] fields = props.getProperty(key).split(",", -1);
                    if (fields.length != 2) return UNREADABLE;
                    int allowed = parseMask(fields[0]), denied = parseMask(fields[1]);
                    if ((allowed & denied) != 0) return UNREADABLE;
                    set(others, name.toLowerCase(Locale.ROOT), allowed, denied);
                }
                return new Rules(blocked, Map.copyOf(others), true);
            } catch (IOException | RuntimeException e) {
                return UNREADABLE;
            }
        });
    }

    private static int parseMask(String value) {
        int number = Integer.parseInt(value);
        if (number < 0 || number > ALL) throw new IllegalArgumentException();
        return number;
    }

    private void save(UUID owner, Rules rules) throws IOException {
        Files.createDirectories(directory);
        var file = directory.resolve(owner + ".properties");
        var props = new Properties();
        props.setProperty("version", "1");
        props.setProperty("blocked", Integer.toString(rules.blocked()));
        rules.names().forEach((name, rule) -> props.setProperty("player." + name, rule.allowed() + "," + rule.blocked()));
        Path temporary = Files.createTempFile(directory, "incoming-", ".tmp");
        try {
            try (var writer = Files.newBufferedWriter(temporary)) { props.store(writer, null); }
            Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }
}
