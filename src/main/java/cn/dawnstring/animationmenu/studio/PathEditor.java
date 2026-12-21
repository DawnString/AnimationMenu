package cn.dawnstring.animationmenu.studio;

import java.lang.Math;
import net.minecraft.client.gui.GuiGraphics;
import org.joml.*;
import static org.lwjgl.glfw.GLFW.*;

final class PathEditor
{
    private final StudioScreen ui;
    private final CameraDraft d;
    private final Matrix4f clip = new Matrix4f(), inverse = new Matrix4f();
    private final Vector4f[] handles = {new Vector4f(), new Vector4f()};
    private final Vector4f[] samples = new Vector4f[33];
    private final Vector4f tmp = new Vector4f();
    private Motion.Curve pending;
    private int dragging = -1;
    private double grabX, grabY;
    private float dragDepth;
    private long playStart = -1;
    private Camera playFrom, playTo;
    private Motion.Curve playing;
    private int playMs;

    Camera playback(long now)
    {
        if (playStart < 0)
        {
            return null;
        }
        if (now - playStart > playMs + 450)
        {
            playStart = -1;
            return null;
        }
        return playing.sample(playFrom, playTo, (now - playStart) / (double)playMs);
    }

    boolean stop()
    {
        if (playStart < 0)
        {
            return false;
        }
        playStart = -1;
        return true;
    }

    private void play()
    {
        playFrom = a();
        playTo = b();
        playing = curve();
        playMs = ms();
        playStart = net.minecraft.Util.getMillis();
    }
    boolean active, click;
    private int w, h;
    private Camera lastEye, start, end;
    private Motion.Curve lastCurve;
    private int lastW, lastH;

    PathEditor(StudioScreen ui, CameraDraft draft)
    {
        this.ui = ui;
        d = draft;
        for (int i = 0; i < samples.length; i++)
        {
            samples[i] = new Vector4f();
        }
    }

    private Camera a()
    {
        return click ? Motion.hover(d.config, d.key()) : d.at(0);
    }

    private Camera b()
    {
        return click ? Motion.click(d.config, d.key()) : Motion.hover(d.config, d.key());
    }

    private Motion.Curve curve()
    {
        return pending != null ? pending : click ? d.route().push() : d.route().travel();
    }

    private int ms()
    {
        return Motion.time(d.config, d.key(), click);
    }

    boolean dragging()
    {
        return dragging >= 0;
    }

    void toggle()
    {
        release();
        active = !active;
        if (active)
        {
            if (d.slot == 0)
            {
                d.slot = 1;
            }
            click = false;
            frame();
        }
    }

    // Look across the segment so both handles are visible, even for a vertical move.
    void frame()
    {
        var from = a();
        var to = b();
        double dx = to.x() - from.x(), dy = to.y() - from.y(), dz = to.z() - from.z();
        double angle = Math.atan2(dz, dx);
        double dist = Math.max(3, 1.45 * Math.sqrt(dx * dx + dy * dy + dz * dz));
        for (var o : new Motion.Offset[] {curve().a(), curve().b()})
        {
            dist += Math.sqrt(o.x() * o.x() + o.y() * o.y() + o.z() * o.z());
        }
        d.eye = new Camera((from.x() + to.x()) * .5 + Math.sin(angle) * dist, (from.y() + to.y()) * .5,
            (from.z() + to.z()) * .5 - Math.cos(angle) * dist, Math.toDegrees(angle), 0, 65);
    }

    private void project(Vector4f out, double x, double y, double z)
    {
        out.set((float)x, (float)y, (float)z, 1).mul(clip);
        if (out.w > .05f)
        {
            out.x = (1 + out.x / out.w) * w * .5f;
            out.y = (1 - out.y / out.w) * h * .5f;
            out.z /= out.w;
        }
    }

    private void update()
    {
        var c = curve();
        Camera from = a(), to = b();
        if (lastW == w && lastH == h && d.eye.equals(lastEye) && from.equals(start) && to.equals(end) &&
            c.equals(lastCurve))
        {
            return;
        }
        start = from;
        end = to;
        lastCurve = c;
        lastEye = d.eye;
        lastW = w;
        lastH = h;
        clip.set(CameraDraft.projection(d.eye, w / (float)h)).mul(CameraDraft.view(d.eye, 0));
        inverse.set(CameraDraft.view(d.eye, 0)).invert();
        for (int i = 0; i < samples.length; i++)
        {
            var point = c.sample(start, end, i / (double)(samples.length - 1));
            project(samples[i], point.x(), point.y(), point.z());
        }
        for (int i = 0; i < 2; i++)
        {
            var offset = i == 0 ? c.a() : c.b();
            double t = (i + 1) / 3.;
            project(handles[i], Math.fma(end.x() - start.x(), t, start.x()) + offset.x(),
                Math.fma(end.y() - start.y(), t, start.y()) + offset.y(),
                Math.fma(end.z() - start.z(), t, start.z()) + offset.z());
        }
    }

    void drag(double x, double y)
    {
        if (!dragging())
        {
            return;
        }
        double unit = 2 * dragDepth * Math.tan(Math.toRadians(lastEye.fov() * .5)) / h;
        tmp.set((float)((x - grabX - w * .5) * unit), (float)((h * .5 - y + grabY) * unit), -dragDepth, 1)
            .mul(inverse);
        double t = (dragging + 1) / 3.;
        double ox = tmp.x / tmp.w - (start.x() + (end.x() - start.x()) * t);
        double oy = tmp.y / tmp.w - (start.y() + (end.y() - start.y()) * t);
        double oz = tmp.z / tmp.w - (start.z() + (end.z() - start.z()) * t);
        if (!(Math.max(Math.abs(ox), Math.max(Math.abs(oy), Math.abs(oz))) <= 8192))
        {
            return;
        }
        var offset = new Motion.Offset(ox, oy, oz);
        pending = dragging == 0 ? new Motion.Curve(offset, curve().b()) : new Motion.Curve(curve().a(), offset);
    }

    void release()
    {
        if (pending != null)
        {
            d.change(d.route().curve(click, pending));
        }
        pending = null;
        dragging = -1;
    }

    private void bind()
    {
        int at = CameraDraft.KEYS.indexOf(d.route().hover() == null ? d.key() : d.route().hover());
        for (int i = 1; i <= 7; i++)
        {
            int n = (at + i) % 7;
            if (d.at(n) != null)
            {
                d.change(d.route().bind(n == d.slot ? null : CameraDraft.KEYS.get(n)));
                return;
            }
        }
    }

    void record()
    {
        if (click)
        {
            d.change(d.route().lens(d.eye));
            ui.notifyUser("已记录独立点击机位 · Ctrl+S 保存");
        }
        else
        {
            if (d.route().hover() != null)
            {
                ui.notifyUser("请切回本按钮机位后再记录，或按 P 编辑目标机位");
            }
            else
            {
                ui.record();
            }
        }
    }

    boolean key(int k)
    {
        if (k == GLFW_KEY_T)
        {
            play();
        }
        else if (k == GLFW_KEY_O)
        {
            frame();
        }
        else if (k == GLFW_KEY_F)
        {
            d.eye = b();
        }
        else if (k == GLFW_KEY_R)
        {
            record
            ();
        }
        else if (k == GLFW_KEY_TAB)
        {
            click = !click;
        }
        else if (k == GLFW_KEY_1)
        {
            return true;
        }
        else
        {
            return false;
        }
        return true;
    }

    private boolean hit(double x, double y, int left, int top, int width)
    {
        return StudioScreen.inside(x, y, left, top, width);
    }

    boolean press(double x, double y)
    {
        if (hit(x, y, 293, h - 60, 22))
        {
            play();
            return true;
        }
        if (hit(x, y, 5, 28, 85))
        {
            d.slot = d.slot % 6 + 1;
            return true;
        }
        if (hit(x, y, 93, 28, 66))
        {
            click = !click;
            return true;
        }
        if (hit(x, y, 162, 28, 90))
        {
            if (click)
            {
                d.change(d.route().lens(null));
            }
            else
            {
                bind();
            }
            return true;
        }
        if (hit(x, y, 255, 28, 59))
        {
            frame();
            return true;
        }
        int bar = h - 60;
        if (hit(x, y, 5, bar, 60))
        {
            record
            ();
            return true;
        }
        if (hit(x, y, 68, bar, 54))
        {
            d.eye = b();
            return true;
        }
        if (hit(x, y, 125, bar, 56))
        {
            d.change(d.route().curve(click, Motion.LINE));
            return true;
        }
        if (hit(x, y, 184, bar, 24) || hit(x, y, 266, bar, 24))
        {
            d.change(d.route().time(click, Math.clamp(ms() + (x < 210 ? -50 : 50), 50, click ? 2000 : 10000)));
            return true;
        }
        update();
        for (int n = 0; n < 2; n++)
        {
            int i = net.minecraft.client.gui.screens.Screen.hasShiftDown() ? 1 - n : n;
            var p = handles[i];
            if (p.w > .05f && Math.hypot(x - p.x, y - p.y) < 10)
            {
                dragging = i;
                dragDepth = p.w;
                grabX = x - p.x;
                grabY = y - p.y;
                return true;
            }
        }
        return y >= 24;
    }

    void draw(GuiGraphics g, int mx, int my)
    {
        w = ui.width;
        h = ui.height;
        update();
        int gold = 0xffffce79, mint = 0xff77ebd4;
        for (int i = 1; i < samples.length; i++)
        {
            CameraGuides.line(g, samples[i - 1], samples[i], click ? gold : mint);
        }
        for (int i = 0; i < 2; i++)
        {
            Vector4f point = samples[i * 32], p = handles[i];
            CameraGuides.line(g, point, p, 0xffa5aeb7);
            if (point.w > .05f)
            {
                g.renderOutline((int)point.x - 4, (int)point.y - 4, 9, 9, mint);
                g.drawCenteredString(
                    ui.typeface(), i == 0 ? "起" : "终", (int)point.x, (int)point.y + (i == 0 ? -17 : 8), mint);
            }
            if (p.w <= .05f)
            {
                continue;
            }
            int x = Math.round(p.x), y = Math.round(p.y);
            g.fill(x - 8, y - 7, x + 8, y + 7, 0xee112029);
            g.renderOutline(x - 8, y - 7, 16, 14, dragging == i ? -1 : gold);
            g.drawCenteredString(ui.typeface(), i == 0 ? "A" : "B", x, y - 4, gold);
        }
        var route = d.route();
        int bound = route.hover() == null ? d.slot : CameraDraft.KEYS.indexOf(route.hover());
        String name = bound < 0 ? "自定义" : StudioScreen.LABELS[bound];
        ui.chip(g, 5, 28, 85, "按钮 " + StudioScreen.LABELS[d.slot], true, mx, my);
        ui.chip(g, 93, 28, 66, click ? "点击  Tab" : "悬停  Tab", click, mx, my);
        ui.chip(g, 162, 28, 90, click ? (route.click() == null ? "自动推近" : "独立 · 点此清除") : "绑定 " + name,
            false, mx, my);
        ui.chip(g, 255, 28, 59, "总览 O", false, mx, my);
        int bar = h - 60;
        ui.chip(g, 5, bar, 60, click ? "录点击 R" : "录原位 R", false, mx, my);
        ui.chip(g, 68, bar, 54, "终点 F", false, mx, my);
        ui.chip(g, 125, bar, 56, "恢复直线", false, mx, my);
        ui.chip(g, 184, bar, 24, "-", false, mx, my);
        ui.chip(g, 209, bar, 56, ms() + " ms", false, mx, my);
        ui.chip(g, 266, bar, 24, "+", false, mx, my);
        ui.chip(g, 293, bar, 22, "T", false, mx, my);
    }
}
