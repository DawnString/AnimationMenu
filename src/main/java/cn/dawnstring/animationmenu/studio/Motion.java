package cn.dawnstring.animationmenu.studio;

import cn.dawnstring.animationmenu.AnimationMenu;
import java.util.Map;

public final class Motion
{
    public record Offset(double x, double y, double z)
    {
        public Offset
        {
            if (!(Math.abs(x) <= 8192 && Math.abs(y) <= 8192 && Math.abs(z) <= 8192))
            {
                throw new IllegalArgumentException("Invalid control point");
            }
        }
    }

    static final Offset ZERO = new Offset(0, 0, 0);
    // Offsets from the two trisection points keep a path usable after moving either camera.
    public record Curve(Offset a, Offset b)
    {
        public Curve
        {
            if (a == null || b == null)
            {
                throw new IllegalArgumentException("Missing handle");
            }
        }

        public Curve reverse()
        {
            return new Curve(b, a);
        }

        public Camera sample(Camera start, Camera end, double t)
        {
            if (t <= 0)
            {
                return start;
            }
            if (t >= 1)
            {
                return end;
            }
            Camera c = start.blend(end, t);
            if (equals(LINE))
            {
                return c;
            }
            double u = t * t * (3 - 2 * t), v = 1 - u, p = 3 * v * v * u, q = 3 * v * u * u;
            return new Camera(c.x() + p * a.x + q * b.x, c.y() + p * a.y + q * b.y, c.z() + p * a.z + q * b.z,
                c.yaw(), c.pitch(), c.fov());
        }
    }

    public static final Curve LINE = new Curve(ZERO, ZERO);
    public record Binding(String hover, Camera click, Curve travel, Curve push, int travelMs, int clickMs)
    {
        public Binding
        {
            if (travel == null)
            {
                travel = LINE;
            }
            if (push == null)
            {
                push = LINE;
            }
            if (travelMs < 0 || travelMs > 10000 || clickMs < 0 || clickMs > 2000)
            {
                throw new IllegalArgumentException("Invalid motion duration");
            }
        }

        Binding curve(boolean second, Curve c)
        {
            return new Binding(hover, click, second ? travel : c, second ? c : push, travelMs, clickMs);
        }

        Binding lens(Camera c)
        {
            return new Binding(hover, c, travel, push, travelMs, clickMs);
        }

        Binding bind(String key)
        {
            return new Binding(key, click, travel, push, travelMs, clickMs);
        }

        Binding time(boolean second, int ms)
        {
            return new Binding(hover, click, travel, push, second ? travelMs : ms, second ? ms : clickMs);
        }
    }

    static final Binding DEFAULT = new Binding(null, null, LINE, LINE, 0, 0);
    public static Binding get(AnimationMenu.Config cfg, String key)
    {
        return cfg.bindings().getOrDefault(key, DEFAULT);
    }

    public static Camera hover(AnimationMenu.Config cfg, String key)
    {
        Binding b = get(cfg, key);
        Map<String, Camera> cameras = cfg.cameras();
        return cameras.getOrDefault(b.hover == null ? key : b.hover, cameras.get("default"));
    }

    public static Camera click(AnimationMenu.Config cfg, String key)
    {
        Camera c = get(cfg, key).click;
        return c == null ? hover(cfg, key).zoom() : c;
    }

    public static int time(AnimationMenu.Config cfg, String key, boolean second)
    {
        Binding b = get(cfg, key);
        return second ? (b.clickMs == 0 ? cfg.clickMs() : b.clickMs)
                      : (b.travelMs == 0 ? cfg.travelMs() : b.travelMs);
    }
}
