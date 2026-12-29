package rolano.interaction.paper;

import java.nio.BufferUnderflowException;
import java.util.ArrayList;
import java.util.concurrent.ConcurrentHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.SoundCategory;
import org.bukkit.entity.Player;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRegisterChannelEvent;
import org.bukkit.plugin.java.JavaPlugin;
import rolano.interaction.rules.ServerIncoming;

public final class InteractionPaper extends JavaPlugin implements Listener {
    private static final long MIN_ATTEMPT_NANOS = 100_000_000L;
    private static final Action[] ACTIONS = Action.values();
    private final Map<UUID, Session> sessions = new ConcurrentHashMap<>();
    private final Map<String, Session> names = new ConcurrentHashMap<>();
    private final Map<UUID, long[]> recentCooldowns = new ConcurrentHashMap<>();
    private final Rule[] rules = new Rule[ACTIONS.length];

    private Translations translations;
    private ServerIncoming serverIncoming;
    private byte[] rulesPayload;
    private boolean folia;

    private enum Action {
        HUG("hug", "✋", NamedTextColor.YELLOW, 5, "item.armor.equip_leather"),
        TIGHT_HUG("tight_hug", "✋", NamedTextColor.RED, 5, "item.armor.equip_leather"),
        KISS("kiss", "♥", NamedTextColor.RED, 5, "entity.dolphin.eat"),
        HANDSHAKE("handshake", "✋", NamedTextColor.YELLOW, 10, "item.armor.equip_turtle"),
        PURR("purr", "🐈", NamedTextColor.YELLOW, 0, "entity.cat.purreow"),
        PASSIONATE_KISS("passionate_kiss", "💋", NamedTextColor.RED, 5, "entity.dolphin.eat"),
        LOVE("love", "❤", NamedTextColor.DARK_RED, 5, "entity.dolphin.eat"),
        THANK("thank", "❤", NamedTextColor.GREEN, 0, null);

        final String id;
        final double soundReach;
        final String sound;
        final NamedTextColor color;
        final Component prefix;
        final Component overlay;
        final Title title;
        final String outgoing;
        final String incoming;

        Action(String id, String symbol, NamedTextColor color, double soundReach, String sound) {
            this.id = id;
            this.soundReach = soundReach;
            this.sound = sound == null ? null : "minecraft:" + sound;
            this.color = color;
            this.prefix = Component.text(symbol + " | ", color);
            this.overlay = Component.text(symbol + " " + symbol + " " + symbol, color);
            this.title = switch (id) {
                case "love" -> Title.title(overlay.append(Component.text(" " + symbol + " " + symbol, color)), Component.empty());
                case "passionate_kiss" -> Title.title(overlay, Component.empty());
                default -> null;
            };
            this.outgoing = "interaction.chat.outgoing." + id;
            this.incoming = "interaction.chat.incoming." + id;
        }
    }

    private record Rule(double distanceSquared, long cooldownNanos) {}

    private static final class Session {
        final String name;
        final Player player;
        final UUID id;
        Protocol.Incoming incoming = Protocol.Incoming.OPEN;
        boolean expectsSync;
        boolean synced;
        boolean rulesSent;
        long attemptAt = Long.MIN_VALUE;
        long[] lastGesture;

        Session(Player player) {
            this.player = player;
            this.id = player.getUniqueId();
            this.name = player.getName().toLowerCase(Locale.ROOT);
        }

        boolean blocks(String sender, int action) { return expectsSync && !synced || incoming.blocks(sender, action); }

        long remaining(int action, long now, long cooldown) {
            if (lastGesture == null || lastGesture[action] == Long.MIN_VALUE) return 0;
            return Math.max(0, cooldown - (now - lastGesture[action]));
        }

        void used(int action, long now, long cooldown) {
            if (cooldown == 0) return;
            if (lastGesture == null) {
                lastGesture = new long[ACTIONS.length];
                java.util.Arrays.fill(lastGesture, Long.MIN_VALUE);
            }
            lastGesture[action] = now;
        }
    }

    @Override public void onEnable() {
        folia = isFolia();
        saveDefaultConfig();
        serverIncoming = new ServerIncoming(getDataFolder().toPath().resolve("incoming"));
        translations = new Translations(getLogger());
        double[] distances = new double[ACTIONS.length];
        for (Action action : ACTIONS) {
            int index = action.ordinal();
            String key = "gestures." + action.id + ".";
            double maximum = getConfig().getDouble(key + "maxDistance", 3);
            maximum = Double.isFinite(maximum) ? Math.max(0.1, Math.min(64.0, maximum)) : 3.0;
            if (!getConfig().getBoolean(key + "enabled", true)) maximum = 0;
            int seconds = Math.max(0, Math.min(3600, getConfig().getInt(key + "cooldownSeconds", action == Action.LOVE ? 30 : 10)));
            rules[index] = new Rule(maximum * maximum, seconds * 1_000_000_000L);
            distances[index] = maximum;
        }
        rulesPayload = Protocol.rules(distances);
        var messenger = getServer().getMessenger();
        messenger.registerOutgoingPluginChannel(this, Protocol.RULES);
        messenger.registerOutgoingPluginChannel(this, Protocol.READY);
        messenger.registerIncomingPluginChannel(this, Protocol.REQUEST, this::onMessage);
        messenger.registerIncomingPluginChannel(this, Protocol.SYNC, this::onMessage);
        getServer().getPluginManager().registerEvents(this, this);
        for (Player player : getServer().getOnlinePlayers()) onOwner(player, () -> advertise(player));
        getLogger().info("Interaction scheduler: " + (folia ? "Folia region-owned" : "Paper synchronous"));
    }

    @Override public void onDisable() {
        sessions.clear();
        names.clear();
        recentCooldowns.clear();
    }

    @EventHandler public void onJoin(PlayerJoinEvent event) {
        advertise(event.getPlayer());
    }

    @EventHandler public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        serverIncoming.forget(id);
        Session session = sessions.remove(id);
        if (session != null) names.remove(session.name, session);
        if (session == null || session.lastGesture == null) return;
        long now = System.nanoTime();
        long remaining = 0;
        for (int action = 0; action < rules.length; action++) {
            remaining = Math.max(remaining, session.remaining(action, now, rules[action].cooldownNanos));
        }
        if (remaining == 0) return;
        long[] cooldowns = session.lastGesture.clone();
        recentCooldowns.put(id, cooldowns);
        long delay = Math.max(1, (remaining + 49_999_999L) / 50_000_000L);
        if (folia) getServer().getGlobalRegionScheduler().runDelayed(this, task -> recentCooldowns.remove(id, cooldowns), delay);
        else getServer().getScheduler().runTaskLater(this, () -> recentCooldowns.remove(id, cooldowns), delay);
    }

    @EventHandler public void onChannelRegister(PlayerRegisterChannelEvent event) {
        String channel = event.getChannel();
        if (channel.equals(Protocol.READY) || channel.equals(Protocol.RULES)) {
            Player player = event.getPlayer();
            onOwner(player, () -> advertise(player));
        }
    }

    private Session session(Player player) {
        return sessions.computeIfAbsent(player.getUniqueId(), id -> {
            Session session = new Session(player);
            session.lastGesture = recentCooldowns.remove(id);
            names.put(session.name, session);
            return session;
        });
    }

    private void advertise(Player player) {
        if (!player.isOnline()) return;
        Session session = session(player);
        var channels = player.getListeningPluginChannels();
        if (!channels.contains(Protocol.READY) && !channels.contains(Protocol.RULES)) return;
        if (!session.expectsSync && channels.contains(Protocol.READY)) {
            session.expectsSync = true;
            if (!session.synced) player.sendPluginMessage(this, Protocol.READY, Protocol.EMPTY_PAYLOAD);
        }
        if (!session.rulesSent && channels.contains(Protocol.RULES)) {
            session.rulesSent = true;
            player.sendPluginMessage(this, Protocol.RULES, rulesPayload);
        }
    }

    private void onMessage(String channel, Player player, byte[] payload) {
        if (folia && !Bukkit.isOwnedByCurrentRegion(player)) {
            byte[] copy = payload.clone();
            onOwner(player, () -> onMessage(channel, player, copy));
            return;
        }
        if (!player.isOnline()) return;
        if (channel.equals(Protocol.SYNC)) {
            try {
                var incoming = Protocol.incoming(payload);
                var session = session(player);
                session.incoming = incoming;
                session.expectsSync = true;
                session.synced = true;
            } catch (IllegalArgumentException | BufferUnderflowException ignored) {
                // Invalid input never replaces the previous rules.
            }
            return;
        }

        if (payload.length != 17) return;
        var request = Protocol.request(payload);
        perform(player, byUuid(request.target()), request.action(), false);
    }

    @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Only players can use this command.");
            return true;
        }
        if (folia && !Bukkit.isOwnedByCurrentRegion(player)) {
            String[] copy = args.clone();
            onOwner(player, () -> onCommand(player, command, label, copy));
            return true;
        }
        if (!player.isOnline()) return true;
        if (command.getName().equals("interaction") && args.length > 0 && incomingVerb(args[0])) {
            var reply = serverIncoming.command(player.getUniqueId(), args);
            player.sendMessage(Component.text(reply.text(player.locale().getLanguage().equals("ru")),
                    reply.success() ? NamedTextColor.GREEN : NamedTextColor.RED));
            return true;
        }
        Action action = null;
        switch (command.getName()) {
            case "hug" -> action = Action.HUG;
            case "huuug" -> action = Action.TIGHT_HUG;
            case "kiss" -> action = Action.KISS;
            case "handshake" -> action = Action.HANDSHAKE;
            case "purr" -> action = Action.PURR;
            case "kiiiss" -> action = Action.PASSIONATE_KISS;
            case "love" -> action = Action.LOVE;
            case "thank" -> action = Action.THANK;
            default -> {
                if (args.length != 2) return false;
                for (Action candidate : ACTIONS) {
                    if (candidate.id.equals(args[0])) {
                        action = candidate;
                        break;
                    }
                }
            }
        }
        int nameIndex = command.getName().equals("interaction") ? 1 : 0;
        if (action == null || args.length != nameIndex + 1) return false;
        perform(player, byName(args[nameIndex]), action.ordinal(), true);
        return true;
    }

    private static boolean incomingVerb(String arg) {
        return arg.equalsIgnoreCase("permit") || arg.equalsIgnoreCase("restrict") || arg.equalsIgnoreCase("incoming");
    }

    @Override public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!(sender instanceof Player player)) return List.of();
        if (command.getName().equals("interaction") && args.length > 1 && incomingVerb(args[0])) {
            var names = args.length >= 3 ? visibleNames(player) : List.<String>of();
            return ServerIncoming.complete(args, names);
        }
        if (command.getName().equals("interaction") && args.length == 1) {
            var matches = new ArrayList<String>();
            for (Action action : ACTIONS) if (action.id.startsWith(args[0])) matches.add(action.id);
            matches.addAll(ServerIncoming.complete(args, List.of()));
            return matches;
        }
        return List.of();
    }

    private void perform(Player player, Player recipient, int index, boolean command) {
        if (player.getGameMode() == GameMode.SPECTATOR || player.isDead() || index < 0 || index >= ACTIONS.length) return;
        long now = System.nanoTime();
        Session sender = session(player);
        if (sender.attemptAt != Long.MIN_VALUE && now - sender.attemptAt < MIN_ATTEMPT_NANOS) return;
        sender.attemptAt = now;
        var rule = rules[index];
        if (rule.distanceSquared == 0) {
            if (command) unavailable(player);
            return;
        }
        if (recipient == null || recipient == player || (folia && !Bukkit.isOwnedByCurrentRegion(recipient))
                || !recipient.isOnline() || recipient.getGameMode() == GameMode.SPECTATOR || recipient.isDead()
                || recipient.getWorld() != player.getWorld() || !player.canSee(recipient)) {
            unavailable(player);
            return;
        }
        Location from = player.getLocation();
        Location to = recipient.getLocation();
        if (from.distanceSquared(to) > rule.distanceSquared) {
            unavailable(player);
            return;
        }
        Session target = sessions.get(recipient.getUniqueId());
        if ((target != null && target.blocks(sender.name, index))
                || serverIncoming.blocks(recipient.getUniqueId(), sender.name, ACTIONS[index].id)) {
            player.sendMessage(translations.text(player.locale(), "interaction.incoming.denied").color(NamedTextColor.RED));
            return;
        }
        long wait = sender.remaining(index, now, rule.cooldownNanos);
        if (wait > 0) {
            player.sendActionBar(translations.text(player.locale(), "interaction.cooldown",
                    Component.text((wait + 999_999_999L) / 1_000_000_000L)).color(NamedTextColor.RED));
            return;
        }
        if ((folia && !ownsLineOfSight(from, to)) || !player.hasLineOfSight(recipient)) {
            unavailable(player);
            return;
        }
        sender.used(index, now, rule.cooldownNanos);
        play(ACTIONS[index], player, recipient, from, to);
    }

    private void unavailable(Player player) {
        player.sendMessage(Component.text("⚠ | ", NamedTextColor.RED).append(
                translations.text(player.locale(), "interaction.unavailable")));
    }

    private void play(Action action, Player sender, Player recipient, Location from, Location to) {
        if (folia) {
            playFolia(action, sender, recipient, from, to);
            return;
        }
        List<Player> viewers = particleViewers(from);
        switch (action) {
            case HUG, HANDSHAKE, PURR, THANK -> particles(viewers, Particle.CRIT, from, 1, 20, .5, .5);
            case TIGHT_HUG -> {
                particles(viewers, Particle.HEART, from, 0, 2, .2, 1);
                particles(viewers, Particle.CRIT, from, 1, 50, .5, .5);
                particles(particleViewers(to), Particle.CRIT, to, 1, 50, .5, .5);
            }
            case KISS -> particles(viewers, Particle.HEART, from, 0, 10, .2, 1);
            case PASSIONATE_KISS -> particles(viewers, Particle.HEART, from, 0, 30, .5, 1);
            case LOVE -> particles(viewers, Particle.HEART, from, 0, 60, .7, 1);
        }
        notifyParticipants(action, sender, recipient);
        if (action == Action.PURR) {
            sender.playSound(from, action.sound, SoundCategory.NEUTRAL, 1f, 1f);
            recipient.playSound(from, action.sound, SoundCategory.NEUTRAL, 1f, 1f);
        } else if (action.sound != null) {
            double reach = action.soundReach;
            double radiusSquared = reach * reach;
            Location position = new Location(from.getWorld(), 0, 0, 0);
            for (Player player : viewers) {
                if (from.distanceSquared(player.getLocation(position)) > radiusSquared) continue;
                player.playSound(from, action.sound, SoundCategory.PLAYERS, 1f, 1f);
                if (action == Action.LOVE) player.playSound(from, "minecraft:item.armor.equip_leather", SoundCategory.PLAYERS, 1f, 1f);
            }
        }
    }

    private void notifyParticipants(Action action, Player sender, Player recipient) {
        sender.sendMessage(action.prefix.append(translations.text(sender.locale(), action.outgoing,
                Component.text(recipient.getName())).color(NamedTextColor.WHITE)));
        recipient.sendMessage(action.prefix.append(translations.text(recipient.locale(), action.incoming,
                Component.text(sender.getName())).color(NamedTextColor.WHITE)));
        sender.sendActionBar(action.overlay);
        recipient.sendActionBar(action.overlay);
        if (action.title != null) {
            sender.showTitle(action.title);
            recipient.showTitle(action.title);
        }
    }

    private boolean isFolia() {
        try {
            Class.forName("io.papermc.paper.threadedregions.RegionizedServer");
            return true;
        } catch (ClassNotFoundException ignored) {
            return false;
        }
    }

    private void onOwner(Player player, Runnable run) {
        if (!folia || Bukkit.isOwnedByCurrentRegion(player)) run.run();
        else player.getScheduler().execute(this, () -> {
            if (player.isOnline()) run.run();
        }, null, 1);
    }

    private Player byUuid(UUID id) {
        if (!folia) return getServer().getPlayer(id);
        Session session = sessions.get(id);
        return session == null ? null : session.player;
    }

    private Player byName(String name) {
        if (!folia) return getServer().getPlayerExact(name);
        Session session = names.get(name.toLowerCase(Locale.ROOT));
        return session == null ? null : session.player;
    }

    private List<String> visibleNames(Player player) {
        if (!folia) return getServer().getOnlinePlayers().stream()
                .filter(other -> other != player && player.canSee(other)).map(Player::getName).toList();
        if (!Bukkit.isOwnedByCurrentRegion(player)) return List.of();
        // Folia may reject cross-region visibility reads; never expose hidden remote players.
        return sessions.values().stream().map(s -> s.player)
                .filter(other -> other != player && Bukkit.isOwnedByCurrentRegion(other) && player.canSee(other))
                .map(Player::getName).toList();
    }

    private boolean ownsLineOfSight(Location from, Location to) {
        // Ray tracing must not read chunks outside the currently owned region. The maximum
        // configurable range bounds this rectangle to only a few chunks.
        int minX = Math.min(from.getBlockX(), to.getBlockX()) >> 4;
        int maxX = Math.max(from.getBlockX(), to.getBlockX()) >> 4;
        int minZ = Math.min(from.getBlockZ(), to.getBlockZ()) >> 4;
        int maxZ = Math.max(from.getBlockZ(), to.getBlockZ()) >> 4;
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                if (!Bukkit.isOwnedByCurrentRegion(from.getWorld(), x, z)) return false;
            }
        }
        return true;
    }

    private void playFolia(Action action, Player sender, Player recipient, Location from, Location to) {
        // Both participants have already been checked on the current region. Their consent,
        // cooldown, notifications and participant-specific audio form one owner-thread action.
        notifyParticipants(action, sender, recipient);
        if (action == Action.PURR) {
            sender.playSound(from, action.sound, SoundCategory.NEUTRAL, 1f, 1f);
            recipient.playSound(from, action.sound, SoundCategory.NEUTRAL, 1f, 1f);
        }
        // Never iterate a foreign world's entities. Each viewer computes its own distance and
        // sends its own particle/sound packets on its own entity scheduler.
        for (Session viewerSession : sessions.values()) {
            Player viewer = viewerSession.player;
            onOwner(viewer, () -> {
                if (!viewer.isOnline() || viewer.getWorld() != from.getWorld()) return;
                Location position = viewer.getLocation();
                double fromDistance = from.distanceSquared(position);
                if (fromDistance <= 33 * 33) {
                    switch (action) {
                        case HUG, HANDSHAKE, PURR, THANK -> particle(viewer, Particle.CRIT, from, 1, 20, .5, .5);
                        case TIGHT_HUG -> {
                            particle(viewer, Particle.HEART, from, 0, 2, .2, 1);
                            particle(viewer, Particle.CRIT, from, 1, 50, .5, .5);
                        }
                        case KISS -> particle(viewer, Particle.HEART, from, 0, 10, .2, 1);
                        case PASSIONATE_KISS -> particle(viewer, Particle.HEART, from, 0, 30, .5, 1);
                        case LOVE -> particle(viewer, Particle.HEART, from, 0, 60, .7, 1);
                    }
                }
                if (action == Action.TIGHT_HUG && to.distanceSquared(position) <= 33 * 33) {
                    particle(viewer, Particle.CRIT, to, 1, 50, .5, .5);
                }
                if (action != Action.PURR && action.sound != null && fromDistance <= action.soundReach * action.soundReach) {
                    viewer.playSound(from, action.sound, SoundCategory.PLAYERS, 1f, 1f);
                    if (action == Action.LOVE) viewer.playSound(from, "minecraft:item.armor.equip_leather", SoundCategory.PLAYERS, 1f, 1f);
                }
            });
        }
    }

    private static void particle(Player viewer, Particle particle, Location position, double height, int count,
                                 double spreadXz, double spreadY) {
        viewer.spawnParticle(particle, position.getX(), position.getY() + height, position.getZ(),
                count, spreadXz, spreadY, spreadXz, 0);
    }

    private static List<Player> particleViewers(Location position) {
        return new ArrayList<>(position.getWorld().getNearbyPlayers(position, 33));
    }

    private static void particles(List<Player> viewers, Particle particle, Location position, double height, int count,
                                  double spreadXz, double spreadY) {
        position.getWorld().spawnParticle(particle, viewers, null, position.getX(), position.getY() + height,
                position.getZ(), count, spreadXz, spreadY, spreadXz, 0, null);
    }
}
