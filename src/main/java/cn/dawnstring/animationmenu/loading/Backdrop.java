package cn.dawnstring.animationmenu.loading;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

final class Backdrop implements AutoCloseable
{
    private final ResourceLocation id;
    private DynamicTexture texture;
    private VideoStream video;
    private int width, height;

    Backdrop(String slot, String name, boolean loop)
    {
        this(slot, name, loop, LoadingScreens.CONFIG);
    }

    Backdrop(String slot, String name, boolean loop, LoadingConfig config)
    {
        id = ResourceLocation.fromNamespaceAndPath("animationmenu", "loading/" + slot);
        var path = config.resolve(cn.dawnstring.animationmenu.scene.Projects.root(), name);
        if (path == null) return;
        try
        {
            var file = path.toString().toLowerCase(Locale.ROOT);
            if (file.endsWith(".mp4") && config.video)
            {
                width = VideoStream.WIDTH;
                height = VideoStream.HEIGHT;
                video = new VideoStream(path, loop);
            }
            else if (file.endsWith(".png"))
            {
                try (var stream = Files.newInputStream(path))
                {
                    var image = NativeImage.read(NativeImage.Format.RGBA, stream);
                    width = image.getWidth();
                    height = image.getHeight();
                    if (width > RenderSystem.maxSupportedTextureSize() || height > RenderSystem.maxSupportedTextureSize())
                    {
                        image.close();
                        throw new IOException("Image exceeds GPU texture size");
                    }
                    register(new DynamicTexture(image));
                }
            }
        }
        catch (IOException | RuntimeException e)
        {
            LogUtils.getLogger().warn("Cannot load {}", path, e);
            close();
        }
    }

    private void register(DynamicTexture value)
    {
        texture = value;
        Minecraft.getInstance().getTextureManager().register(id, value);
        texture.setFilter(true, false);
    }

    boolean ready()
    {
        if (video != null)
        {
            if (video.finished())
            {
                video.close();
                video = null;
                return texture != null;
            }
            var frame = video.poll();
            if (frame != null)
            {
                if (texture == null) register(new DynamicTexture(width, height, false));
                texture.bind();
                RenderSystem.pixelStore(GL12.GL_UNPACK_ROW_LENGTH, 0);
                RenderSystem.pixelStore(GL12.GL_UNPACK_SKIP_ROWS, 0);
                RenderSystem.pixelStore(GL12.GL_UNPACK_SKIP_PIXELS, 0);
                GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, width, height, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, frame);
                video.recycle(frame);
            }
        }
        return texture != null;
    }

    boolean playing()
    {
        return video != null;
    }

    boolean hasFrame()
    {
        return texture != null;
    }

    void draw(GuiGraphics g)
    {
        int w = g.guiWidth(), h = g.guiHeight();
        double scale = Math.max((double) w / width, (double) h / height);
        int dw = (int) Math.ceil(width * scale), dh = (int) Math.ceil(height * scale);
        g.blit(id, (w - dw) / 2, (h - dh) / 2, 0f, 0f, dw, dh, dw, dh);
    }

    public void close()
    {
        if (video != null) video.close();
        video = null;
        if (texture != null) Minecraft.getInstance().getTextureManager().release(id);
        texture = null;
    }
}
