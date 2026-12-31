package cn.dawnstring.animationmenu.loading;

import cn.dawnstring.animationmenu.ui.Menu;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import net.neoforged.neoforge.client.event.ScreenEvent;

public final class IntroScreen extends Screen
{
    private static boolean first = true;
    private static long menuStart;
    private Backdrop media;
    private boolean video;
    private long start, fade;

    private IntroScreen()
    {
        super(Component.literal("AnimationMenu"));
    }

    public static Screen title()
    {
        boolean play = first && LoadingScreens.CONFIG.intro != null && !LoadingScreens.CONFIG.intro.isBlank();
        first = false;
        return play ? new IntroScreen() : new Menu();
    }

    @Override
    public void render(GuiGraphics g, int x, int y, float delta)
    {
        g.fill(0, 0, width, height, 0xff000000);
        if (minecraft.getOverlay() != null) return;
        if (media == null)
        {
            media = new Backdrop("intro", LoadingScreens.CONFIG.intro, false);
            video = media.playing();
        }
        long now = Util.getMillis();
        if (!media.ready())
        {
            if (!media.playing()) onClose();
            return;
        }
        if (start == 0) start = now;
        media.draw(g);
        if (!media.playing() && (video || now - start >= 3000) && fade == 0) fade = now;
        float opacity = fade == 0 ? 1 - (now - start) / 350f : (now - fade) / 350f;
        if (opacity > 0) g.fill(0, 0, width, height, (int) (255 * Math.min(1, opacity)) << 24);
        if (fade != 0 && now - fade >= 350) onClose();
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods)
    {
        if (key == GLFW.GLFW_KEY_SPACE || key == GLFW.GLFW_KEY_ESCAPE)
        {
            onClose();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public void onClose()
    {
        minecraft.setScreen(new Menu());
        if (start != 0) menuStart = Util.getMillis();
    }

    public static void fadeMenu(ScreenEvent.Render.Post event)
    {
        if (menuStart == 0 || !(event.getScreen() instanceof Menu)) return;
        long elapsed = Util.getMillis() - menuStart;
        if (elapsed >= 350)
        {
            menuStart = 0;
            return;
        }
        var g = event.getGuiGraphics();
        g.fill(0, 0, g.guiWidth(), g.guiHeight(), (int) (255 * (350 - elapsed) / 350) << 24);
    }

    @Override
    public void removed()
    {
        if (media != null) media.close();
    }
}
