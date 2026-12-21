package cn.dawnstring.animationmenu.studio;

import com.mojang.math.Axis;
import java.util.Arrays;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import org.joml.Matrix4f;
import org.joml.Vector4f;

final class CameraGuides
{
    private final Matrix4f clip = new Matrix4f(), local = new Matrix4f();
    private final Vector4f[] points = {
        new Vector4f(), new Vector4f(), new Vector4f(), new Vector4f(), new Vector4f()};
    private final int[] xs = new int[CameraDraft.KEYS.size()], ys = xs.clone();
    private static final String[] NUM = {"1", "2", "3", "4", "5", "6", "7"};

    int hit(double x, double y)
    {
        for (int i = 0; i < xs.length; i++)
        {
            if (xs[i] >= 0 && Math.abs(xs[i] - x) <= 6 && Math.abs(ys[i] - y) <= 6)
            {
                return i;
            }
        }
        return -1;
    }

    void draw(GuiGraphics g, Font font, CameraDraft draft, int w, int h)
    {
        Arrays.fill(xs, -1);
        float aspect = w / (float)h;
        clip.set(CameraDraft.projection(draft.eye, aspect)).mul(CameraDraft.view(draft.eye, 0));
        for (int i = 0; i < xs.length; i++)
        {
            Camera c = draft.at(i);
            if (c == null)
            {
                continue;
            }
            Vector4f origin = points[0].set((float)c.x(), (float)c.y(), (float)c.z(), 1).mul(clip);
            if (origin.w < .08f || Math.abs(origin.x) > origin.w || Math.abs(origin.y) > origin.w)
            {
                continue;
            }
            float depth = Math.clamp(origin.w * .1f, .3f, 12f);
            float top = depth * (float)Math.tan(Math.toRadians(c.fov() / 2));
            local.set(clip).mul(CameraDraft.view(c, 0).invert());
            for (int j = 0; j < 4; j++)
            {
                points[j + 1]
                    .set(j == 0 || j == 3 ? -top * aspect : top * aspect, j < 2 ? top : -top, -depth, 1)
                    .mul(local);
            }
            for (var v : points)
            {
                if (v.w > .05f)
                {
                    v.x = (1 + v.x / v.w) * w * .5f;
                    v.y = (1 - v.y / v.w) * h * .5f;
                }
            }
            int color = i == draft.slot ? 0xffffca70 : 0xff7be1d2;
            for (int j = 1; j <= 4; j++)
            {
                line(g, origin, points[j], color);
                line(g, points[j], points[j % 4 + 1], color);
            }
            int x = xs[i] = Math.round(origin.x), y = ys[i] = Math.round(origin.y);
            g.fill(x - 6, y - 6, x + 6, y + 6, 0xee0d1920);
            g.renderOutline(x - 6, y - 6, 12, 12, color);
            g.drawCenteredString(font, NUM[i], x, y - 4, color);
        }
    }

    static void line(GuiGraphics g, Vector4f a, Vector4f b, int color)
    {
        if (a.w <= .05f || b.w <= .05f)
        {
            return;
        }
        float dx = b.x - a.x, dy = b.y - a.y;
        g.pose().pushPose();
        g.pose().translate(a.x, a.y, 0);
        g.pose().mulPose(Axis.ZP.rotation((float)Math.atan2(dy, dx)));
        g.fill(0, 0, (int)Math.hypot(dx, dy), 1, color);
        g.pose().popPose();
    }
}
