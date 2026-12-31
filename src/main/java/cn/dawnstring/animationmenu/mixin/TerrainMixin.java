package cn.dawnstring.animationmenu.mixin;

import cn.dawnstring.animationmenu.loading.LoadingScreens;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ReceivingLevelScreen.class)
abstract class TerrainMixin
{
    @Shadow @Final private ReceivingLevelScreen.Reason reason;

    @Inject(method = "renderBackground", at = @At("HEAD"), cancellable = true)
    private void animationmenu$terrain(GuiGraphics g, int x, int y, float delta, CallbackInfo ci)
    {
        if (LoadingScreens.terrain((ReceivingLevelScreen) (Object) this, g, reason)) ci.cancel();
    }
}
