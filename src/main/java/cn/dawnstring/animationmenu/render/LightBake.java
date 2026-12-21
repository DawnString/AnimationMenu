package cn.dawnstring.animationmenu.render;

import net.minecraft.core.*;
import org.joml.Vector3f;

final class LightBake
{
    private final Lighting cfg;
    private final Vector3f sun, sky, direct, lamp;
    private final int nx, ny, nz, plane;
    private final byte[] light;
    private final boolean[] opaque;
    private final int[] offsets;
    private int face, u, v, peak;

    private final Vector3f base = new Vector3f();

    LightBake(BlockPos size, Lighting cfg)
    {
        this.cfg = cfg;
        sky = Lighting.rgb(cfg.ambientColor).mul(cfg.ambientIntensity);
        direct = Lighting.rgb(cfg.sunColor).mul(cfg.sunIntensity);
        lamp = Lighting.rgb(cfg.blockLightColor).mul(cfg.blockLightIntensity);
        sun = new Vector3f(cfg.sunDirection).normalize();
        nx = size.getX() + 2;
        ny = size.getY() + 2;
        nz = size.getZ() + 2;
        if (nx < 3 || ny < 3 || nz < 3 || nx > 4096 || ny > 4096 || nz > 4096 || (long)nx * ny * nz > 4194304)
        {
            throw new IllegalArgumentException("Invalid lighting volume");
        }
        plane = nx * ny;
        offsets = new int[] {1, -1, nx, -nx, plane, -plane};
        light = new byte[plane * nz];
        opaque = new boolean[light.length];
    }

    void put(BlockPos p, boolean solid, int emission)
    {
        if (p.getX() < 0 || p.getX() >= nx - 2 || p.getY() < 0 || p.getY() >= ny - 2 || p.getZ() < 0 ||
            p.getZ() >= nz - 2)
        {
            throw new IllegalArgumentException("Block outside structure");
        }
        int i = index(p);
        opaque[i] = solid;
        light[i] = (byte)Math.clamp(emission, 0, 15);
        peak = Math.max(peak, light[i]);
    }

    private int index(BlockPos p)
    {
        return p.getX() + 1 + (p.getY() + 1) * nx + (p.getZ() + 1) * plane;
    }

    // Process each cell once in descending brightness. The outer shell catches boundary samples.
    void spread()
    {
        if (peak < 2 || cfg.blockLightIntensity == 0)
        {
            return;
        }
        int[] queue = new int[light.length];
        int head = 0, tail = 0, levels = 0;
        byte[] seeds = light.clone();
        for (byte b : light)
        {
            levels |= 1 << b;
        }
        for (int level = peak; level > 1; level--)
        {
            // Add sources of this brightness unless a stronger wave already reached them.
            if ((levels & (1 << level)) != 0)
            {
                for (int i = 0; i < light.length; i++)
                {
                    if (seeds[i] == level && light[i] == level)
                    {
                        queue[tail++] = i;
                    }
                }
            }
            int end = tail;
            while (head < end)
            {
                int cell = queue[head++];
                int x = cell % nx, y = cell / nx % ny, z = cell / plane;
                if (x == 0 || x == nx - 1 || y == 0 || y == ny - 1 || z == 0 || z == nz - 1)
                {
                    continue;
                }
                for (int d : offsets)
                {
                    int n = cell + d;
                    if (!opaque[n] && light[n] < level - 1)
                    {
                        light[n] = (byte)(level - 1);
                        queue[tail++] = n;
                    }
                }
            }
        }
    }

    private boolean shadow(BlockPos p, Direction d)
    {
        float x = p.getX() + 1.5f + d.getStepX() * .51f;
        float y = p.getY() + 1.5f + d.getStepY() * .51f;
        float z = p.getZ() + 1.5f + d.getStepZ() * .51f;
        for (int i = 0; i < cfg.steps(); i++)
        {
            if (x < 1 || y < 1 || z < 1 || x >= nx - 1 || y >= ny - 1 || z >= nz - 1)
            {
                break;
            }
            if (opaque[(int)x + (int)y * nx + (int)z * plane])
            {
                return true;
            }
            x += sun.x * .75f;
            y += sun.y * .75f;
            z += sun.z * .75f;
        }
        return false;
    }

    void begin(BlockPos p, Direction d)
    {
        int source = index(p);
        face = source + d.getStepX() + nx * d.getStepY() + plane * d.getStepZ();
        u = d.getStepX() == 0 ? 1 : nx;
        v = d.getStepZ() == 0 ? plane : nx;
        float incidence = Math.max(0, sun.x * d.getStepX() + sun.y * d.getStepY() + sun.z * d.getStepZ());
        if (cfg.steps() > 0 && incidence > 0 && cfg.shadowStrength > 0 && shadow(p, d))
        {
            incidence *= 1 - cfg.shadowStrength;
        }
        float glow = Math.max(light[source], light[face]) / 15f;
        base.set(sky).mul(.86f + .14f * d.getStepY()).fma(incidence, direct).fma(glow * glow, lamp);
    }

    int color(float x, float y, float z, int tint, int flags)
    {
        float ao = 1;
        if (cfg.aoStrength > 0 && cfg.steps() > 0)
        {
            int a = (u == 1 ? x : y) < .5f ? -u : u;
            int b = (v == plane ? z : y) < .5f ? -v : v;
            int sides = (opaque[face + a] ? 1 : 0) + (opaque[face + b] ? 1 : 0);
            ao -= cfg.aoStrength * (sides == 2 ? 3 : sides + (opaque[face + a + b] ? 1 : 0)) / 3f;
        }
        // Half range leaves room for highlights in the normalized byte vertex format.
        int r = Math.min(255, (int)((tint >> 16 & 255) * base.x * ao * .5f));
        int g = Math.min(255, (int)((tint >> 8 & 255) * base.y * ao * .5f));
        int b = Math.min(255, (int)((tint & 255) * base.z * ao * .5f));
        return flags << 24 | r << 16 | g << 8 | b;
    }
}
