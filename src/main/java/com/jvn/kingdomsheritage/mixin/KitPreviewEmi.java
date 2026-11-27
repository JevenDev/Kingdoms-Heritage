package com.jvn.kingdomsheritage.mixin;

import com.jvn.kingdomsheritage.client.KitSelection;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Pseudo
@Mixin(targets = "dev.emi.emi.screen.EmiScreenBase", remap = false)
public abstract class KitPreviewEmi {
    @ModifyVariable(method = "of(Lnet/minecraft/client/gui/screens/Screen;)Ldev/emi/emi/screen/EmiScreenBase;",
            at = @At("HEAD"), argsOnly = true, require = 0)
    private static Screen skipKitPreview(Screen screen) {
        return KitSelection.isPreviewInventory(screen) ? null : screen;
    }
}
