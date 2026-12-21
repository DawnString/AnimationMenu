package cn.dawnstring.animationmenu.ui;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import java.awt.Font;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

final class MenuArt implements AutoCloseable
{
    record Picture(ResourceLocation id, int w, int h)
    {
        void draw(GuiGraphics g, int x, int y, int width, int height, int color)
        {
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            g.setColor((color >> 16 & 255) / 255f, (color >> 8 & 255) / 255f, (color & 255) / 255f, 1);
            g.blit(id, x, y, width, height, 0f, 0f, w, h, w, h);
            g.setColor(1, 1, 1, 1);
            RenderSystem.disableBlend();
        }
    }

    private final Path root;
    private final Map<String, Picture> cache = new LinkedHashMap<>();
    private Font face;
    boolean failed;

    MenuArt(Path root, String font)
    {
        this.root = root;
        if (!font.isBlank())
        {
            try (var in = Files.newInputStream(resolve(font)))
            {
                face = Font.createFont(Font.TRUETYPE_FONT, in).deriveFont(48f);
            }
            catch (Exception e)
            {
                error(font, e);
            }
        }
    }

    private void error(String name, Exception e)
    {
        failed = true;
        LogUtils.getLogger().warn("Cannot load menu asset {}", name, e);
    }

    private Path resolve(String name) throws IOException
    {
        if (!name.matches("[^/:\\\\]+"))
        {
            throw new IOException("Expected a file name");
        }
        var p = root.resolve(name);
        if (!Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS) || Files.size(p) > 33554432)
        {
            throw new IOException("Missing or oversized asset");
        }
        return p;
    }

    String next(String current, boolean fonts)
    {
        try (Stream<Path> files = Files.list(root))
        {
            var names = files.filter(Files::isRegularFile)
                            .map(p -> p.getFileName().toString())
                            .filter(n -> n.matches(fonts ? "(?i).+\\.(ttf|otf)" : "(?i).+\\.png"))
                            .sorted()
                            .toList();
            int i = names.indexOf(current) + 1;
            return i == names.size() ? "" : names.get(i);
        }
        catch (IOException e)
        {
            error(current, e);
            return current;
        }
    }

    Picture png(String name)
    {
        if (name == null || name.isBlank())
        {
            return null;
        }
        if (!cache.containsKey(name))
        {
            try (var in = new DataInputStream(Files.newInputStream(resolve(name))))
            {
                if (in.readLong() != 0x89504e470d0a1a0aL || in.readInt() != 13 || in.readInt() != 0x49484452)
                {
                    throw new IOException("Invalid PNG");
                }
                int w = in.readInt(), h = in.readInt();
                if (w < 1 || h < 1 || w > 4096 || h > 4096 || w * h > 4194304)
                {
                    throw new IOException("Oversized PNG");
                }
                try (var image = Files.newInputStream(resolve(name)))
                {
                    upload(name, NativeImage.read(image));
                }
            }
            catch (Exception e)
            {
                cache.put(name, null);
                error(name, e);
            }
        }
        return cache.get(name);
    }

    // Rasterize each localized label once. Missing glyphs use Minecraft's font for the entire label.
    Picture label(String text)
    {
        if (face == null || text.isBlank())
        {
            return null;
        }
        String key = "\n" + text;
        if (!cache.containsKey(key))
        {
            if (cache.size() >= 64)
            {
                var keys = cache.keySet().iterator();
                while (keys.hasNext())
                {
                    String old = keys.next();
                    if (!old.startsWith("\n"))
                    {
                        continue;
                    }
                    var picture = cache.get(old);
                    if (picture != null)
                    {
                        Minecraft.getInstance().getTextureManager().release(picture.id());
                    }
                    keys.remove();
                    break;
                }
            }
            cache.put(key, null);
            if (face.canDisplayUpTo(text) >= 0)
            {
                return null;
            }
            try
            {
                var context = new java.awt.font.FontRenderContext(null, true, true);
                var line = new java.awt.font.TextLayout(text, face, context);
                var bounds = line.getPixelBounds(context, 0, 0);
                if (bounds.width > 4092 || bounds.height > 252)
                {
                    return null;
                }
                var img = new BufferedImage(bounds.width + 4, bounds.height + 4, BufferedImage.TYPE_INT_ARGB);
                var graphics = img.createGraphics();
                graphics.setRenderingHint(
                    RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                graphics.setColor(java.awt.Color.WHITE);
                line.draw(graphics, 2 - bounds.x, 2 - bounds.y);
                graphics.dispose();
                var pixels = new NativeImage(img.getWidth(), img.getHeight(), false);
                for (int y = 0; y < img.getHeight(); y++)
                {
                    for (int x = 0; x < img.getWidth(); x++)
                    {
                        pixels.setPixelRGBA(x, y, img.getRGB(x, y));
                    }
                }
                upload(key, pixels);
            }
            catch (Exception e)
            {
                error(text, e);
            }
        }
        return cache.get(key);
    }

    private void upload(String key, NativeImage image)
    {
        var texture = new DynamicTexture(image);
        texture.setFilter(true, false);
        var id = Minecraft.getInstance().getTextureManager().register("animationmenu", texture);
        cache.put(key, new Picture(id, image.getWidth(), image.getHeight()));
    }

    public void close()
    {
        for (var p : cache.values())
        {
            if (p != null)
            {
                Minecraft.getInstance().getTextureManager().release(p.id);
            }
        }
        cache.clear();
    }
}
