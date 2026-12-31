package cn.dawnstring.animationmenu.loading;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.*;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.neoforged.neoforge.client.event.ScreenEvent;
import org.lwjgl.glfw.GLFW;

public final class LoadingScreens
{
    static final java.nio.file.Path FILE = cn.dawnstring.animationmenu.scene.Projects.root().resolve("loading.json");
    static LoadingConfig CONFIG = LoadingConfig.read(FILE);
    private static Backdrop startup, background;
    private static Screen owner;
    private static boolean down;
    private static long click;
    private static int cx, cy;

    public static void background(ScreenEvent.BackgroundRendered event)
    {
        Screen screen = event.getScreen();
        var config = CONFIG;
        if (screen instanceof ConnectScreen)
            draw(screen, event.getGuiGraphics(), config.server);
        else if (screen instanceof LevelLoadingScreen || screen instanceof GenericMessageScreen &&
            screen.getTitle().getContents() instanceof TranslatableContents text &&
            (text.getKey().equals("selectWorld.data_read") || text.getKey().equals("selectWorld.resource_load")))
            draw(screen, event.getGuiGraphics(), config.world);
    }

    public static boolean terrain(Screen screen, GuiGraphics g, ReceivingLevelScreen.Reason reason)
    {
        var config = CONFIG;
        String name = reason != ReceivingLevelScreen.Reason.OTHER ? config.dimension :
            Minecraft.getInstance().isLocalServer() ? config.world : config.server;
        return draw(screen, g, name);
    }

    private static boolean draw(Screen screen, GuiGraphics g, String name)
    {
        if (owner != screen)
        {
            if (background != null) background.close();
            owner = screen;
            background = new Backdrop("world", name, true);
        }
        if (!background.ready()) return false;
        g.flush();
        background.draw(g);
        g.fill(0, 0, g.guiWidth(), g.guiHeight(), 0x65000000);
        if (CONFIG.particles) particles(g);
        return true;
    }

    public static void closing(ScreenEvent.Closing event)
    {
        if (owner == event.getScreen())
        {
            background.close();
            background = null;
            owner = null;
        }
    }

    public static boolean hasStartupFrame()
    {
        return startup != null && startup.hasFrame();
    }

    // NeoForge leaves the projection in framebuffer pixels, with the origin at bottom left.
    public static void startup(GuiGraphics g, float progress, long fadeStart)
    {
        long elapsed = fadeStart < 0 ? 0 : Util.getMillis() - fadeStart;
        if (elapsed >= 2000 || Minecraft.getInstance().getOverlay() == null)
        {
            if (startup != null) startup.close();
            startup = null;
            return;
        }
        if (startup == null) startup = new Backdrop("startup", CONFIG.startup, true);
        if (!startup.ready()) return;
        var win = Minecraft.getInstance().getWindow();
        int w = g.guiWidth(), h = g.guiHeight();
        float alpha = Math.min(1, (2000 - elapsed) / 1000f);
        g.pose().pushPose();
        g.pose().translate(0, win.getHeight(), 0);
        g.pose().scale((float) win.getWidth() / w, -(float) win.getHeight() / h, 1);
        RenderSystem.disableDepthTest();
        RenderSystem.enableBlend();
        RenderSystem.setShaderColor(1, 1, 1, alpha);
        try
        {
            startup.draw(g);
            if (CONFIG.particles) particles(g);
            int x = w / 10, y = h - h / 8;
            g.fill(x, y, w - x, y + 4, 0x99000000);
            g.fill(x, y, x + Math.round((w - 2 * x) * progress), y + 4, 0xffffd589);
            g.flush();
        }
        finally
        {
            RenderSystem.setShaderColor(1, 1, 1, 1);
            RenderSystem.disableBlend();
            RenderSystem.enableDepthTest();
            g.pose().popPose();
        }
    }

    private static void particles(GuiGraphics g)
    {
        particles(g, 0, 0, 1);
    }

    static void particles(GuiGraphics g, int left, int top, float scale)
    {
        var mc = Minecraft.getInstance();
        var window = mc.getWindow();
        int w = g.guiWidth(), h = g.guiHeight();
        long now = Util.getMillis();
        boolean pressed = GLFW.glfwGetMouseButton(window.getWindow(), GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
        if (pressed && !down)
        {
            click = now;
            cx = (int) ((mc.mouseHandler.xpos() * w / window.getScreenWidth() - left) / scale);
            cy = (int) ((mc.mouseHandler.ypos() * h / window.getScreenHeight() - top) / scale);
            if (cx < 0 || cx >= w || cy < 0 || cy >= h) click = 0;
        }
        down = pressed;
        for (int i = 0; i < 32; i++)
        {
            int x = (int) ((i * 137 + now / 180) % w);
            int y = (int) (h * (.55 + .35 * Math.sin(i * 57)) + 8 * Math.sin(now / 730.0 + i));
            g.fill(x, y, x + 1, y + 1, 0xbaffdc85);
        }
        double t = (now - click) / 850.0;
        if (click == 0 || t >= 1) return;
        for (int i = 0; i < 18; i++)
        {
            int x = cx + (int) (Math.cos(i * 2.4) * 32 * t);
            int y = cy + (int) ((Math.sin(i * 2.4) * 26 - 12) * t);
            g.fill(x, y, x + 2, y + 2, ((int) (255 * (1 - t)) << 24) | 0xffdc85);
        }
    }
}
