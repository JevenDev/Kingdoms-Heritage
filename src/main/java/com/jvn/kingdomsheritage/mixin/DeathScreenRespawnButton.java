package com.jvn.kingdomsheritage.mixin;

import com.jvn.kingdomsheritage.client.RespawnScreen;
import java.util.List;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(DeathScreen.class)
public abstract class DeathScreenRespawnButton extends Screen {
    @Shadow @Final private List<Button> exitButtons;
    @Shadow @Final private boolean hardcore;

    protected DeathScreenRespawnButton(Component title) { super(title); }

    @Inject(method = "init", at = @At("TAIL"))
    private void addHeritageRespawn(CallbackInfo callback) {
        if (hardcore || !RespawnScreen.available() || exitButtons.isEmpty()) return;
        var respawn = exitButtons.getFirst();
        var heritage = RespawnScreen.openButton((DeathScreen) (Object) this, respawn);
        exitButtons.add(addRenderableWidget(heritage));
    }
}
