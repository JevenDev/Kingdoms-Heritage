package com.jvn.kingdomsheritage.mixin;

import com.jvn.kingdomsheritage.client.RespawnScreen;
import com.jvn.kingdomsheritage.network.HeritageNetwork;
import java.util.List;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(DeathScreen.class)
public abstract class DeathScreenRespawnButton extends Screen {
    @Shadow @Final private List<Button> exitButtons;
    @Shadow @Final private boolean hardcore;

    protected DeathScreenRespawnButton(Component title) { super(title); }

    @ModifyArg(method = "init", at = @At(value = "INVOKE", ordinal = 0, target = "Lnet/minecraft/client/gui/components/Button;builder"
            + "(Lnet/minecraft/network/chat/Component;Lnet/minecraft/client/gui/components/Button$OnPress;)Lnet/minecraft/client/gui/components/Button$Builder;"), index = 1)
    private Button.OnPress useOnlyDestination(Button.OnPress original) {
        if (hardcore) return original;
        var choices = RespawnScreen.enabledChoices();
        if (choices.size() != 1) return original;
        var choice = choices.iterator().next();
        return button -> {
            PacketDistributor.sendToServer(new HeritageNetwork.RespawnRequest(choice));
            button.active = false;
        };
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void addHeritageRespawn(CallbackInfo callback) {
        if (hardcore || exitButtons.isEmpty() || RespawnScreen.enabledChoices().size() < 2) return;
        var respawn = exitButtons.getFirst();
        var heritage = RespawnScreen.openButton((DeathScreen) (Object) this, respawn);
        exitButtons.add(addRenderableWidget(heritage));
    }
}
