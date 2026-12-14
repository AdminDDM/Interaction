package rolano.interaction;

import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;

final class GestureEffects {
    private static final Holder<SoundEvent> PURR_SOUND = Holder.direct(SoundEvent.createVariableRangeEvent(
            Identifier.withDefaultNamespace("entity.cat.purreow")));

    interface Particles {
        void emit(ParticleOptions type, Player origin, double yOffset, int count, double spreadXz, double spreadY);
    }

    interface Sounds {
        void emit(Holder<SoundEvent> sound, SoundSource source);
    }

    static void particles(Gesture gesture, Player from, Player to, Particles particles) {
        switch (gesture) {
            case HUG, HANDSHAKE, PURR, THANK -> particles.emit(ParticleTypes.CRIT, from, 1, 20, .5, .5);
            case TIGHT_HUG -> {
                particles.emit(ParticleTypes.HEART, from, 0, 2, .2, 1);
                particles.emit(ParticleTypes.CRIT, from, 1, 50, .5, .5);
                particles.emit(ParticleTypes.CRIT, to, 1, 50, .5, .5);
            }
            case KISS -> particles.emit(ParticleTypes.HEART, from, 0, 10, .2, 1);
            case PASSIONATE_KISS -> particles.emit(ParticleTypes.HEART, from, 0, 30, .5, 1);
            case LOVE -> particles.emit(ParticleTypes.HEART, from, 0, 60, .7, 1);
        }
    }

    static void sounds(Gesture gesture, Sounds sounds) {
        switch (gesture) {
            case HUG, TIGHT_HUG -> sounds.emit(SoundEvents.ARMOR_EQUIP_LEATHER, SoundSource.PLAYERS);
            case HANDSHAKE -> sounds.emit(SoundEvents.ARMOR_EQUIP_TURTLE, SoundSource.PLAYERS);
            case KISS, PASSIONATE_KISS -> sounds.emit(Holder.direct(SoundEvents.DOLPHIN_EAT), SoundSource.PLAYERS);
            case LOVE -> {
                sounds.emit(Holder.direct(SoundEvents.DOLPHIN_EAT), SoundSource.PLAYERS);
                sounds.emit(SoundEvents.ARMOR_EQUIP_LEATHER, SoundSource.PLAYERS);
            }
            case THANK -> {}
            case PURR -> sounds.emit(PURR_SOUND, SoundSource.NEUTRAL);
        }
    }

    static Component outgoing(Gesture gesture, Component name) {
        String fallback = switch (gesture) {
            case THANK -> "Вы отблагодарили игрока %s";
            case PURR -> "Вы помурлыкали игроку %s";
            case HANDSHAKE -> "Вы пожали руку игроку %s";
            case HUG -> "Вы обняли игрока %s";
            case TIGHT_HUG -> "Вы очень крепко обняли игрока %s";
            case KISS -> "Вы поцеловали игрока %s";
            case PASSIONATE_KISS -> "Вы страстно поцеловали игрока %s";
            case LOVE -> "Вы сообщили игроку %s о своей любви";
        };
        return line(gesture, "outgoing", fallback, name);
    }
    static Component incoming(Gesture gesture, Component name) {
        String fallback = switch (gesture) {
            case THANK -> "Вас отблагодарил игрок %s";
            case PURR -> "Вам помурлыкал игрок %s";
            case HANDSHAKE -> "Вам пожал руку игрок %s";
            case HUG -> "Вас обнял игрок %s";
            case TIGHT_HUG -> "Вас очень крепко обнял игрок %s";
            case KISS -> "Вас поцеловал игрок %s";
            case PASSIONATE_KISS -> "Вас страстно поцеловал игрок %s";
            case LOVE -> "Игрок %s любит вас";
        };
        return line(gesture, "incoming", fallback, name);
    }
    private static ChatFormatting color(Gesture gesture) {
        return switch (gesture) {
            case KISS, TIGHT_HUG, PASSIONATE_KISS -> ChatFormatting.RED;
            case LOVE -> ChatFormatting.DARK_RED;
            case THANK -> ChatFormatting.GREEN;
            default -> ChatFormatting.YELLOW;
        };
    }

    static Component overlay(Gesture gesture) {
        return symbols(gesture, 3);
    }

    static Component title(Gesture gesture) {
        return switch (gesture) {
            case LOVE -> symbols(gesture, 5);
            case PASSIONATE_KISS -> overlay(gesture);
            default -> null;
        };
    }

    private static Component symbols(Gesture gesture, int count) {
        return Component.literal(String.join(" ", java.util.Collections.nCopies(count, gesture.symbol))).withStyle(color(gesture));
    }

    private static Component line(Gesture gesture, String direction, String fallback, Component name) {
        return Component.empty()
                .append(Component.literal(gesture.symbol + " | ").withStyle(color(gesture)))
                .append(Component.translatableWithFallback("interaction.chat." + direction + "." + gesture.id, fallback,
                        Component.literal(name.getString())).withStyle(ChatFormatting.WHITE));
    }
}
