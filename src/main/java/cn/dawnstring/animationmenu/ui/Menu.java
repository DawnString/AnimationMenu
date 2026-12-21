package cn.dawnstring.animationmenu.ui;

import cn.dawnstring.animationmenu.AnimationMenu;
import cn.dawnstring.animationmenu.render.Lighting;
import cn.dawnstring.animationmenu.render.SceneMesh;
import cn.dawnstring.animationmenu.scene.ProjectScreen;
import cn.dawnstring.animationmenu.scene.Projects;
import cn.dawnstring.animationmenu.studio.Camera;
import cn.dawnstring.animationmenu.studio.CameraDraft;
import cn.dawnstring.animationmenu.studio.Motion;
import com.google.gson.Gson;
import com.mojang.logging.LogUtils;
import java.io.*;
import java.nio.file.*;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.neoforged.fml.loading.FMLPaths;

public final class Menu extends TitleScreen
{
    private SceneMesh mesh;
    private final CameraDraft draft;
    private final Path project;

    public Menu()
    {
        this(null, null);
    }

    public Menu(CameraDraft draft, Path project)
    {
        this.draft = draft;
        this.project = project;
    }

    public boolean loaded()
    {
        return mesh != null;
    }

    public void resetPreview()
    {
        selected = candidate = "default";
        from = target = config.cameras().get("default");
        pending = null;
        curve = Motion.LINE;
        started = since = 0;
        duration = 1;
    }

    public void simulateClick(double x, double y)
    {
        var b = hit(x, y);
        String id = key(b);
        if (!id.equals("default"))
        {
            pending = b;
            clickMove(id);
        }
    }

    private AnimationMenu.Config config;
    private Camera from, target;
    private Motion.Curve curve = Motion.LINE;
    private String candidate, selected;
    private long since, started;
    private int duration;
    private Button pending;
    private MenuLayout layout;

    private static Path example(Path dir, String name) throws IOException
    {
        var file = dir.resolve(name);
        if (Files.notExists(file))
        {
            try (var stream = AnimationMenu.class.getResourceAsStream("/assets/animationmenu/" + name))
            {
                Files.copy(stream, file);
            }
        }
        return file;
    }

    @Override
    protected void init()
    {
        var oldEditor = editing() ? layout.editor : null;
        super.init();
        if (draft == null)
        {
            release();
        }
        else if (layout != null)
        {
            layout.art.close();
        }
        layout = null;
        try
        {
            var dir = Files.createDirectories(FMLPaths.CONFIGDIR.get().resolve("animationmenu"));
            layout = MenuLayout.load(example(dir, "ui.json"), font, width, height, children());
            if (layout != null)
            {
                layout.editor.resume(oldEditor);
            }
            if (draft != null && mesh != null)
            {
                return;
            }
            Projects.installVillage(dir);
            String active = Projects.current();
            Path folder = draft != null ? project : active.isEmpty() ? dir : Projects.dir(active);
            config = draft != null ? draft.config
                                   : new Gson().fromJson(Files.readString(folder.resolve("scene.json")),
                                         AnimationMenu.Config.class);
            var defaults = example(dir, "lighting.json");
            var local = folder.resolve(
                config.structure().substring(0, config.structure().length() - 4) + ".lighting.json");
            var lighting = Lighting.read(Files.isRegularFile(local) ? local : defaults);
            try (var input = Files.newInputStream(folder.resolve(config.structure())))
            {
                mesh = new SceneMesh(input, lighting);
            }
            resetPreview();
        }
        catch (Exception e)
        {
            LogUtils.getLogger().error("AnimationMenu: using vanilla panorama", e);
        }
    }

    private Button hit(double x, double y)
    {
        for (var child : children())
        {
            if (child instanceof Button b && b.active && b.isMouseOver(x, y))
            {
                return b;
            }
        }
        return null;
    }

    private String key(Button b)
    {
        if (b != null && b.getMessage().getContents() instanceof TranslatableContents t &&
            (config.cameras().containsKey(t.getKey()) || config.bindings().containsKey(t.getKey())))
        {
            return t.getKey();
        }
        return "default";
    }

    private Camera sample(long now)
    {
        return curve.sample(from, target, Math.clamp((now - started) / (double)duration, 0, 1));
    }

    private void clickMove(String id)
    {
        selected = id;
        move(Motion.click(config, id), Util.getMillis(), Motion.time(config, id, true),
            Motion.get(config, id).push());
    }

    private void travel(String next, long now, boolean afterClick)
    {
        boolean back = next.equals("default");
        String route = back ? selected : next;
        var path = Motion.get(config, route).travel();
        if (afterClick && next.equals(selected))
        {
            path = Motion.get(config, selected).push().reverse();
        }
        else if (back)
        {
            path = path.reverse();
        }
        Camera end = back ? config.cameras().get("default") : Motion.hover(config, next);
        long elapsed = now - started;
        if (!afterClick && elapsed >= 0 && elapsed < duration && end.equals(from) && path.equals(curve.reverse()))
        {
            // Smoothstep is symmetric. Reverse at the current parameter without a spatial jump.
            from = target;
            target = end;
            started = now - (duration - elapsed);
            curve = path;
        }
        else
        {
            move(end, now, Motion.time(config, route, afterClick && next.equals(selected)), path);
        }
        selected = next;
    }

    private void move(Camera end, long now, int ms, Motion.Curve path)
    {
        from = sample(now);
        curve = path;
        target = end;
        started = now;
        duration = ms;
    }

    @Override
    public void render(GuiGraphics g, int x, int y, float delta)
    {
        if (draft != null && pending != null && Util.getMillis() - started >= duration)
        {
            pending = null;
            candidate = key(hit(x, y));
            travel(candidate, Util.getMillis(), true);
        }
        Button focus = hit(x, y);
        if (minecraft.getLastInputType().isKeyboard() && getFocused() instanceof Button b && b.active)
        {
            focus = b;
        }
        if (editing())
        {
            focus = null;
        }
        if (!editing() && mesh != null && pending == null)
        {
            long now = Util.getMillis();
            String next = key(focus);
            if (!next.equals(candidate))
            {
                candidate = next;
                since = now;
            }
            if (!selected.equals(candidate) && now - since >= config.hoverMs())
            {
                travel(candidate, now, false);
            }
        }
        if (layout == null)
        {
            super.render(g, x, y, delta);
            return;
        }
        renderPanorama(g, delta);
        layout.render(g, pending != null ? pending : focus, Util.getMillis());
        if (editing())
        {
            if (layout.editor.textPanel != null)
            {
                layout.editor.textPanel.render(g, x, y, delta);
            }
            return;
        }
        for (var child : children())
        {
            if (child instanceof Button b && b.visible && b.getTooltip() != null && x >= b.getX() &&
                x < b.getRight() && y >= b.getY() && y < b.getBottom())
            {
                setTooltipForNextRenderPass(b.getTooltip().toCharSequence(minecraft));
            }
        }
    }

    @Override
    protected void renderPanorama(GuiGraphics g, float delta)
    {
        if (mesh == null)
        {
            super.renderPanorama(g, delta);
            return;
        }
        long now = Util.getMillis();
        drawScene(g, sample(now), .12f * (float)Math.sin(now * .00045));
    }

    public void drawScene(GuiGraphics g, Camera camera, float drift)
    {
        g.fillGradient(0, 0, width, height, 0xff3a547e, 0xffffb576);
        g.flush();
        mesh.draw(camera, width / (float)height, drift);
        g.fillGradient(0, 0, width, height, 0x240a0c19, 0x72060812);
    }

    private boolean editing()
    {
        return layout != null && layout.editor.active();
    }

    @Override
    public boolean charTyped(char c, int mods)
    {
        if (!editing())
        {
            return super.charTyped(c, mods);
        }
        if (layout.editor.textPanel != null)
        {
            layout.editor.textPanel.type(c, mods);
        }
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods)
    {
        if (editing())
        {
            if (layout.editor.textPanel != null)
            {
                layout.editor.textPanel.key(key, scan, mods);
            }
            else
            {
                layout.editor.key(key);
            }
            return true;
        }
        if (pending == null && key == org.lwjgl.glfw.GLFW.GLFW_KEY_F9)
        {
            minecraft.setScreen(new ProjectScreen(this));
            return true;
        }
        if (layout != null && pending == null && key == org.lwjgl.glfw.GLFW.GLFW_KEY_F8)
        {
            layout.editor.start();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy)
    {
        if (!editing())
        {
            return super.mouseDragged(x, y, button, dx, dy);
        }
        layout.editor.drag(x, y, hasShiftDown());
        return true;
    }

    @Override
    public boolean mouseReleased(double x, double y, int button)
    {
        if (!editing())
        {
            return super.mouseReleased(x, y, button);
        }
        layout.editor.release();
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double dx, double dy)
    {
        if (!editing())
        {
            return super.mouseScrolled(x, y, dx, dy);
        }
        layout.editor.scroll(dy);
        return true;
    }

    @Override
    public boolean mouseClicked(double x, double y, int button)
    {
        if (editing())
        {
            if (button == 0)
            {
                layout.editor.click(x, y);
            }
            else if (button == 1)
            {
                layout.editor.editAt(x, y);
            }
            return true;
        }
        if (pending != null)
        {
            return true;
        }
        if (mesh != null && button == 0)
        {
            Button b = hit(x, y);
            String name = key(b);
            if (!name.equals("default"))
            {
                pending = b;
                b.playDownSound(minecraft.getSoundManager());
                clickMove(name);
                return true;
            }
        }
        if (layout != null && hit(x, y) == null)
        {
            return false;
        }
        return super.mouseClicked(x, y, button);
    }

    @Override
    public void tick()
    {
        super.tick();
        if (pending != null && Util.getMillis() - started >= duration)
        {
            Button b = pending;
            pending = null;
            if (minecraft.screen == this && b.active && b.visible)
            {
                b.onPress();
            }
        }
    }

    private void release()
    {
        pending = null;
        if (layout != null)
        {
            layout.art.close();
        }
        if (mesh != null)
        {
            mesh.close();
        }
        mesh = null;
    }

    @Override
    public void removed()
    {
        release();
        super.removed();
    }
}
