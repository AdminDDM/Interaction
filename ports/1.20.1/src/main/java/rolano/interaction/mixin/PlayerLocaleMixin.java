package rolano.interaction.mixin;

import net.minecraft.network.protocol.game.ServerboundClientInformationPacket;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rolano.interaction.Interaction;

@Mixin(ServerGamePacketListenerImpl.class)
public abstract class PlayerLocaleMixin implements Interaction.LocalizedPlayer {
    @Unique private String interaction$language = "en_us";

    @Inject(method = "handleClientInformation", at = @At("TAIL"))
    private void interaction$remember(ServerboundClientInformationPacket packet, CallbackInfo callback) {
        interaction$language = packet.language();
    }

    @Override public String interaction$locale() {
        return interaction$language;
    }
}
