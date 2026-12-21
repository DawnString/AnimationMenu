package cn.dawnstring.animationmenu.render;

import cn.dawnstring.animationmenu.ui.Menu;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import static org.lwjgl.opengl.GL30.*;

public final class MenuShaders implements AutoCloseable
{
    static ShaderInstance lit, bloom;
    private TextureTarget small;

    public static void register(RegisterShadersEvent event)
    {
        lit = bloom = null;
        try
        {
            event.registerShader(new ShaderInstance(event.getResourceProvider(),
                                     ResourceLocation.fromNamespaceAndPath("animationmenu", "lit"),
                                     DefaultVertexFormat.POSITION_TEX_COLOR),
                shader -> lit = shader);
            event.registerShader(
                new ShaderInstance(event.getResourceProvider(),
                    ResourceLocation.fromNamespaceAndPath("animationmenu", "bloom"), DefaultVertexFormat.POSITION),
                shader -> bloom = shader);
        }
        catch (Exception e)
        {
            LogUtils.getLogger().warn("Menu shaders unavailable", e);
        }
    }

    void composite(Lighting cfg)
    {
        if (bloom == null || cfg.steps() == 0 || cfg.bloomIntensity == 0)
        {
            return;
        }
        var main = Minecraft.getInstance().getMainRenderTarget();
        int scale = cfg.quality.equals("high") ? 2 : 4;
        int w = Math.max(1, main.width / scale), h = Math.max(1, main.height / scale);
        try
        {
            if (small == null || small.width != w || small.height != h)
            {
                close();
                small = new TextureTarget(w, h, false, Minecraft.ON_OSX);
                small.setFilterMode(GL_LINEAR);
            }
            glBindFramebuffer(GL_READ_FRAMEBUFFER, main.frameBufferId);
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, small.frameBufferId);
            glBlitFramebuffer(0, 0, main.width, main.height, 0, 0, w, h, GL_COLOR_BUFFER_BIT, GL_LINEAR);
        }
        finally
        {
            main.bindWrite(true);
        }
        bloom.setSampler("Sampler0", small.getColorTextureId());
        bloom.safeGetUniform("Glow").set(
            cfg.bloomRadius / w, cfg.bloomRadius / h, cfg.bloomThreshold, cfg.bloomIntensity);
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GL_ONE, GL_ONE);
        try
        {
            bloom.apply();
            var b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION);
            b.addVertex(-1, -1, 0);
            b.addVertex(1, -1, 0);
            b.addVertex(1, 1, 0);
            b.addVertex(-1, 1, 0);
            BufferUploader.draw(b.buildOrThrow());
        }
        finally
        {
            bloom.clear();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
        }
    }

    public void close()
    {
        if (small != null)
        {
            small.destroyBuffers();
        }
        small = null;
    }
}
