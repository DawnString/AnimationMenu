package cn.dawnstring.animationmenu.studio;

import cn.dawnstring.animationmenu.AnimationMenu;
import cn.dawnstring.animationmenu.scene.ProjectScreen;
import cn.dawnstring.animationmenu.scene.Projects;
import cn.dawnstring.animationmenu.ui.Menu;
import com.mojang.logging.LogUtils;
import java.nio.file.Path;
import java.util.Locale;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import static org.lwjgl.glfw.GLFW.*;

public final class StudioScreen extends Screen
{
    static final String[] LABELS = {"默认全景", "单人游戏", "多人游戏", "Realms", "模组", "设置", "退出游戏"};
    private static final int GOLD = 0xffffcf82, MINT = 0xff81e9d5;
    private final ProjectScreen parent;
    private final CameraDraft draft;
    private final Menu menu;
    private final PathEditor paths;
    net.minecraft.client.gui.Font typeface()
    {
        return font;
    }

    private final CameraGuides guides = new CameraGuides();
    private final String project;
    private boolean preview, hidden, confirm, looking;
    private long last, statusUntil, readoutAt;
    private String status = "", readout = "";
    private double speed = 6;

    public StudioScreen(ProjectScreen parent, Path folder, CameraDraft draft)
    {
        super(Component.literal("AnimationMenu Studio"));
        this.parent = parent;
        this.draft = draft;
        paths = new PathEditor(this, draft);
        project = folder.equals(Projects.root()) ? "原有场景" : folder.getFileName().toString();
        menu = new Menu(draft, folder);
    }

    @Override
    protected void init()
    {
        paths.release();
        menu.init(minecraft, width, height);
        last = Util.getMillis();
        looking = false;
    }

    @Override
    public void removed()
    {
        menu.removed();
    }

    private int down(int key)
    {
        return glfwGetKey(minecraft.getWindow().getWindow(), key) == GLFW_PRESS ? 1 : 0;
    }

    private void flight(long now)
    {
        double dt = Math.clamp((now - last) / 1000., 0, .075);
        last = now;
        if (!minecraft.isWindowActive() || confirm || paths.dragging() || hasControlDown())
        {
            return;
        }
        draft.fly(down(GLFW_KEY_W) - down(GLFW_KEY_S), down(GLFW_KEY_D) - down(GLFW_KEY_A),
            down(GLFW_KEY_SPACE) - (hasShiftDown() ? 1 : 0), dt * speed * (hasAltDown() ? 4 : 1));
    }

    private void overview()
    {
        Camera c = draft.at(0);
        double span = 5;
        for (int i = 1; i < LABELS.length; i++)
        {
            Camera b = draft.at(i);
            if (b != null)
            {
                span = Math.max(span, Math.sqrt(Math.pow(b.x() - c.x(), 2) + Math.pow(b.y() - c.y(), 2) +
                                                Math.pow(b.z() - c.z(), 2)));
            }
        }
        draft.eye = new Camera(c.x(), c.y() + span * 1.6, c.z() + span * 1.6, 180, 45, 65);
    }

    void notifyUser(String s)
    {
        status = s;
        statusUntil = Util.getMillis() + 2400;
    }

    private boolean save()
    {
        try
        {
            draft.save();
            notifyUser("机位已保存");
            return true;
        }
        catch (Exception e)
        {
            LogUtils.getLogger().error("Cannot save scene cameras", e);
            confirm = false;
            notifyUser("保存失败，请检查文件权限或外部修改");
            return false;
        }
    }

    void record()
    {
        draft.recordView();
        notifyUser("已记录 · " + LABELS[draft.slot] + "   Ctrl+S 保存");
    }

    private void togglePreview()
    {
        preview = !preview;
        looking = false;
        last = Util.getMillis();
        menu.resetPreview();
    }

    @Override
    public void onClose()
    {
        if (preview)
        {
            togglePreview();
        }
        else if (confirm)
        {
            confirm = false;
        }
        else if (draft.dirty())
        {
            confirm = true;
            looking = false;
        }
        else
        {
            minecraft.setScreen(parent);
        }
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods)
    {
        if (paths.stop())
        {
            return true;
        }
        if (paths.dragging())
        {
            paths.release();
        }
        if (key == GLFW_KEY_ESCAPE)
        {
            onClose();
            return true;
        }
        if (!menu.loaded() || confirm)
        {
            return true;
        }
        if (key == GLFW_KEY_F5)
        {
            togglePreview();
            return true;
        }
        if (preview)
        {
            return true;
        }
        if (key == GLFW_KEY_P)
        {
            paths.toggle();
            hidden = false;
            return true;
        }
        if (paths.active && !hasControlDown() && paths.key(key))
        {
            return true;
        }
        if (hasControlDown())
        {
            if (key == GLFW_KEY_S)
            {
                save();
            }
            if (key == GLFW_KEY_Z || key == GLFW_KEY_Y)
            {
                draft.history(key == GLFW_KEY_Y || hasShiftDown());
            }
            if (paths.active && draft.slot == 0)
            {
                paths.active = false;
            }
        }
        else if (key >= GLFW_KEY_1 && key <= GLFW_KEY_7)
        {
            draft.slot = key - GLFW_KEY_1;
        }
        else
        {
            switch (key)
            {
                case GLFW_KEY_F1 -> hidden = !hidden;
                case GLFW_KEY_F -> draft.jump();
                case GLFW_KEY_R -> record ();
                case GLFW_KEY_O -> overview();
                case GLFW_KEY_LEFT -> draft.rotate(-2, 0, 0);
                case GLFW_KEY_RIGHT -> draft.rotate(2, 0, 0);
                case GLFW_KEY_UP -> draft.rotate(0, -2, 0);
                case GLFW_KEY_DOWN -> draft.rotate(0, 2, 0);
            }
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double dx, double dy)
    {
        if (!preview && !confirm)
        {
            if (hasControlDown())
            {
                draft.rotate(0, 0, -2 * dy);
            }
            else
            {
                speed = Math.clamp(speed * Math.pow(1.25, dy), .25, 256);
            }
        }
        return true;
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy)
    {
        if (button == 0 && paths.dragging())
        {
            paths.drag(x, y);
        }
        if (looking && button == 1 && !preview && !confirm)
        {
            draft.rotate(dx * 180 / height, dy * 180 / height, 0);
        }
        return true;
    }

    @Override
    public boolean mouseReleased(double x, double y, int button)
    {
        if (button == 1)
        {
            looking = false;
        }
        if (button == 0)
        {
            paths.release();
        }
        return true;
    }

    static boolean inside(double x, double y, int l, int t, int w)
    {
        return x >= l && x < l + w && y >= t && y < t + 16;
    }

    @Override
    public boolean mouseClicked(double x, double y, int button)
    {
        if (paths.stop())
        {
            return true;
        }
        if (!menu.loaded())
        {
            onClose();
            return true;
        }
        if (confirm)
        {
            if (button != 0)
            {
                return true;
            }
            int l = width / 2 - 106, t = height / 2 + 4;
            if (inside(x, y, l, t, 68) && save())
            {
                minecraft.setScreen(parent);
            }
            else if (inside(x, y, l + 72, t, 68))
            {
                minecraft.setScreen(parent);
            }
            else if (inside(x, y, l + 144, t, 68))
            {
                confirm = false;
            }
            return true;
        }
        if (preview)
        {
            if (button == 0)
            {
                menu.simulateClick(x, y);
            }
            return true;
        }
        if (button == 1)
        {
            looking = true;
            return true;
        }
        if (hidden || button != 0)
        {
            return true;
        }
        if (inside(x, y, width - 206, 4, 48))
        {
            paths.toggle();
        }
        else if (paths.active && paths.press(x, y))
        {
            return true;
        }
        else if (inside(x, y, width - 155, 4, 48))
        {
            save();
        }
        else if (inside(x, y, width - 104, 4, 48))
        {
            togglePreview();
        }
        else if (inside(x, y, width - 53, 4, 48))
        {
            onClose();
        }
        else if (inside(x, y, 6, 155, 43))
        {
            draft.jump();
        }
        else if (inside(x, y, 52, 155, 43))
        {
            record
            ();
        }
        else if (inside(x, y, 6, 174, 89))
        {
            overview();
        }
        else if (inside(x, y, width - 91, 28, 40))
        {
            draft.rotate(0, 0, -2);
        }
        else if (inside(x, y, width - 48, 28, 42))
        {
            draft.rotate(0, 0, 2);
        }
        else
        {
            for (int i = 0; i < LABELS.length; i++)
            {
                if (inside(x, y, 6, 28 + i * 18, 89))
                {
                    draft.slot = i;
                    return true;
                }
            }
            int marker = guides.hit(x, y);
            if (marker >= 0)
            {
                draft.slot = marker;
            }
        }
        return true;
    }

    void chip(GuiGraphics g, int x, int y, int w, String text, boolean active, int mx, int my)
    {
        g.fill(x, y, x + w, y + 16, active ? 0xf535534f : inside(mx, my, x, y, w) ? 0xff3a464d : 0xdf131c24);
        g.drawCenteredString(font, text, x + w / 2, y + 4, active ? MINT : 0xfff5eee1);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float delta)
    {
        if (!menu.loaded())
        {
            g.fill(0, 0, width, height, 0xff131c24);
            g.drawCenteredString(
                font, "场景加载失败，请检查结构文件和日志 · 点击返回", width / 2, height / 2, GOLD);
            return;
        }
        if (preview)
        {
            menu.render(g, mx, my, delta);
            return;
        }
        long now = Util.getMillis();
        Camera test = paths.playback(now);
        if (test != null)
        {
            last = now;
            menu.drawScene(g, test, 0);
            return;
        }
        flight(now);
        menu.drawScene(g, draft.eye, 0);
        if (!hidden)
        {
            if (paths.active)
            {
                paths.draw(g, mx, my);
            }
            else
            {
                guides.draw(g, font, draft, width, height);
            }
            g.fill(0, 0, width, 24, 0xe60c141b);
            g.drawString(font,
                font.plainSubstrByWidth("STUDIO  /  " + project + (draft.dirty() ? " *" : ""), width - 215), 7, 8,
                GOLD);
            chip(g, width - 206, 4, 48, paths.active ? "机位 P" : "路径 P", paths.active, mx, my);
            chip(g, width - 155, 4, 48, "保存", draft.dirty(), mx, my);
            chip(g, width - 104, 4, 48, "预览 F5", false, mx, my);
            chip(g, width - 53, 4, 48, "返回", false, mx, my);
            if (!paths.active)
            {
                for (int i = 0; i < LABELS.length; i++)
                {
                    chip(g, 6, 28 + i * 18, 89, (i + 1) + "  " + LABELS[i] + (draft.at(i) == null ? "  +" : ""),
                        draft.slot == i, mx, my);
                }
                chip(g, 6, 155, 43, "跳转 F", false, mx, my);
                chip(g, 52, 155, 43, "记录 R", false, mx, my);
                chip(g, 6, 174, 89, "机位总览 O", false, mx, my);
                chip(g, width - 91, 28, 40, "FOV -", false, mx, my);
                chip(g, width - 48, 28, 42, "FOV +", false, mx, my);
            }
            if (now >= readoutAt)
            {
                Camera c = draft.eye;
                readout = String.format(Locale.ROOT, "XYZ %.1f %.1f %.1f   Y/P %.1f %.1f   FOV %.0f   %.1f m/s",
                    c.x(), c.y(), c.z(), c.yaw(), c.pitch(), c.fov(), speed);
                readoutAt = now + 100;
            }
            g.fill(0, height - 40, width, height, 0xe60c141b);
            g.drawString(font, font.plainSubstrByWidth(readout, width - 10), 6, height - 36, MINT);
            g.drawString(font,
                paths.active ? "拖动 A/B · 右拖转向 · O 总览 · 数字 2–7 切换按钮"
                             : "WASD 飞行 · 右拖转向 · 空格/Shift 升降 · 滚轮调速",
                6, height - 24, -1);
            g.drawString(font,
                paths.active ? "Tab 切换 · T 试播 · Ctrl+Z 撤销 · F5 预览 · P 返回"
                             : "Ctrl+滚轮 视角 · Ctrl+Z 撤销 · F1 隐藏 · F5 预览/返回",
                6, height - 12, -1);
        }
        if (now < statusUntil)
        {
            g.drawCenteredString(font, status, width / 2, paths.active ? height - 74 : height - 53, GOLD);
        }
        if (confirm)
        {
            int l = width / 2 - 106, t = height / 2 + 4;
            g.fill(0, 0, width, height, 0xa0000000);
            g.fill(l - 6, t - 30, l + 218, t + 22, 0xff17222c);
            g.drawCenteredString(font, "机位尚未保存", width / 2, t - 19, GOLD);
            chip(g, l, t, 68, "保存退出", true, mx, my);
            chip(g, l + 72, t, 68, "放弃更改", false, mx, my);
            chip(g, l + 144, t, 68, "继续编辑", false, mx, my);
        }
    }
}
