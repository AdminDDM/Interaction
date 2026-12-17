package rolano.interaction.rules;

import java.nio.file.Files;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

public final class ServerIncomingTest {
    public static void main(String[] args) throws Exception {
        var directory = Files.createTempDirectory("interaction-rules-test");
        try {
            var owner = UUID.randomUUID();
            var another = UUID.randomUUID();
            var rules = new ServerIncoming(directory);
            check(!rules.blocks(owner, "Sender", "kiss"));
            check(rules.command(owner, new String[]{"restrict", "kiss", "global"}).success());
            check(rules.blocks(owner, "Sender", "kiss") && !rules.blocks(owner, "Sender", "hug"));
            check(!rules.blocks(another, "Sender", "kiss"));
            check(rules.command(owner, new String[]{"permit", "kiss", "sEnDeR"}).success());
            check(!rules.blocks(owner, "SENDER", "kiss") && rules.blocks(owner, "Others", "kiss"));
            check(rules.command(owner, new String[]{"restrict", "hug", "Sender"}).success());
            rules = new ServerIncoming(directory);
            check(rules.blocks(owner, "Sender", "hug") && !rules.blocks(owner, "Sender", "kiss"));
            check(rules.command(owner, new String[]{"reset", "kiss", "Sender"}).success());
            rules.forget(owner);
            check(rules.blocks(owner, "Sender", "kiss"));
            check(rules.command(owner, new String[]{"reset", "kiss"}).success());
            check(!rules.blocks(owner, "Sender", "kiss") && rules.blocks(owner, "Sender", "hug"));
            check(rules.command(owner, new String[]{"restrict", "all", "global"}).success());
            check(rules.blocks(owner, "Others", "thank") && rules.blocks(owner, "Others", "handshake"));
            check(!rules.command(owner, new String[]{"permit", "all", "@a"}).success());
            check(!rules.command(owner, new String[]{"permit", "incorrect"}).success());
            check(rules.command(owner, new String[]{"status", "OTHERS"}).english().contains("thank"));
            check(ServerIncoming.complete(new String[]{"restrict", "ki"}, List.of()).equals(List.of("kiss")));
            check(ServerIncoming.complete(new String[]{"restrict", "all", "sen"}, List.of("Sender", "Others")).equals(List.of("Sender")));
            check(rules.command(owner, new String[]{"reset"}).success());
            check(!rules.blocks(owner, "Sender", "hug"));
            check(!rules.command(owner, new String[]{"restrict", "kiss"}).success());
            check(rules.command(owner, new String[]{"restrict", "kiss", "player:Global"}).success());
            check(rules.blocks(owner, "Global", "kiss") && !rules.blocks(owner, "Other", "kiss"));
            check(rules.command(owner, new String[]{"incoming", "reset", "kiss", "player:Global"}).success());
            check(!rules.blocks(owner, "Global", "kiss"));
            check(ServerIncoming.complete(new String[]{"permit", "kiss", "g"}, List.of("Global")).equals(List.of("global")));
            Files.writeString(directory.resolve(owner + ".properties"), "version=0\n");
            rules.forget(owner);
            check(rules.blocks(owner, "Sender", "hug"));
            check(!rules.command(owner, new String[]{"permit", "all", "global"}).success());
            check(Files.readString(directory.resolve(owner + ".properties")).equals("version=0\n"));
            check(!rules.blocks(another, "Sender", "hug"));
            System.out.println("Incoming gesture rules: defaults, isolation, restart, case, overrides, reset, completion and corrupt-file protection passed");
        } finally {
            try (var files = Files.walk(directory)) {
                for (var file : files.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(file);
            }
        }
    }

    private static void check(boolean outcome) { if (!outcome) throw new AssertionError(); }
}
