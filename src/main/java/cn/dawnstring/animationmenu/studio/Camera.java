package cn.dawnstring.animationmenu.studio;

public record Camera(double x, double y, double z, double yaw, double pitch, double fov)
{
    public Camera
    {
        if (!Double.isFinite(x + y + z + yaw + pitch + fov) || fov < 15 || fov > 120 || Math.abs(pitch) > 90)
        {
            throw new IllegalArgumentException("Invalid camera");
        }
    }

    public Camera blend(Camera end, double t)
    {
        double k = t * t * (3 - 2 * t);
        return new Camera(x + (end.x - x) * k, y + (end.y - y) * k, z + (end.z - z) * k,
            yaw + Math.IEEEremainder(end.yaw - yaw, 360) * k, pitch + (end.pitch - pitch) * k,
            fov + (end.fov - fov) * k);
    }

    Camera zoom()
    {
        return new Camera(x, y, z, yaw, pitch, Math.max(15, fov - 9));
    }
}
