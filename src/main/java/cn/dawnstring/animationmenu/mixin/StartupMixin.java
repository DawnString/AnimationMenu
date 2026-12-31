package cn.dawnstring.animationmenu.mixin;

import cn.dawnstring.animationmenu.loading.LoadingScreens;
import net.minecraft.client.gui.GuiGraphics;
import net.neoforged.neoforge.client.loading.NeoForgeLoadingOverlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = NeoForgeLoadingOverlay.class, remap = false)
abstract class StartupMixin
{
    @Shadow private float currentProgress;
    @Shadow private long fadeOutStart;

    // Hide the original framebuffer during the crossfade, leaving the menu underneath.
    @ModifyArg(method = "render", at = @At(value = "INVOKE", ordinal = 1,
        target = "Lcom/mojang/blaze3d/systems/RenderSystem;setShaderColor(FFFF)V"), index = 3)
    private float animationmenu$originalAlpha(float alpha)
    {
        return LoadingScreens.hasStartupFrame() ? 0 : alpha;
    }

    @Inject(method = "render", at = @At("TAIL"))
    private void animationmenu$startup(GuiGraphics g, int x, int y, float delta, CallbackInfo ci)
    {
        LoadingScreens.startup(g, fadeOutStart < 0 ? currentProgress : 1, fadeOutStart);
    }
}
