package cn.dawnstring.animationmenu.studio;

import cn.dawnstring.animationmenu.AnimationMenu;
import cn.dawnstring.animationmenu.scene.Projects;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import org.joml.Matrix4f;

public final class CameraDraft
{
    static final List<String> KEYS = List.of("default", "menu.singleplayer", "menu.multiplayer", "menu.online",
        "fml.menu.mods", "menu.options", "menu.quit");
    private record Edit(String key, Camera before, Camera after, Motion.Binding oldRoute, Motion.Binding newRoute)
    {
    }

    private Map<String, Motion.Binding> savedRoutes;
    private final Deque<Edit> undo = new ArrayDeque<>(), redo = new ArrayDeque<>();
    private final Path file;
    private String original;
    private Map<String, Camera> saved;
    public final AnimationMenu.Config config;
    Camera eye;
    int slot;

    public CameraDraft(Path file) throws IOException
    {
        this.file = file;
        original = Files.readString(file);
        config = Projects.JSON.fromJson(original, AnimationMenu.Config.class);
        saved = Map.copyOf(config.cameras());
        savedRoutes = Map.copyOf(config.bindings());
        eye = saved.get("default");
    }

    boolean dirty()
    {
        return !saved.equals(config.cameras()) || !savedRoutes.equals(config.bindings());
    }

    Camera at(int i)
    {
        return config.cameras().get(KEYS.get(i));
    }

    void jump()
    {
        if (at(slot) != null)
        {
            eye = at(slot);
        }
    }

    void recordView()
    {
        if (eye.equals(at(slot)))
        {
            return;
        }
        undo.push(new Edit(KEYS.get(slot), at(slot), eye, null, null));
        if (undo.size() > 100)
        {
            undo.removeLast();
        }
        redo.clear();
        config.cameras().put(KEYS.get(slot), eye);
    }

    String key()
    {
        return KEYS.get(slot);
    }
    Motion.Binding route()
    {
        return Motion.get(config, key());
    }

    void change(Motion.Binding next)
    {
        if (slot == 0 || next.equals(route()))
        {
            return;
        }
        undo.push(new Edit(key(), null, null, config.bindings().get(key()), next));
        if (undo.size() > 100)
        {
            undo.removeLast();
        }
        redo.clear();
        config.bindings().put(key(), next);
    }

    void history(boolean forward)
    {
        var source = forward ? redo : undo;
        if (source.isEmpty())
        {
            return;
        }
        var edit = source.pop();
        slot = KEYS.indexOf(edit.key);
        if (edit.newRoute != null)
        {
            var binding = forward ? edit.newRoute : edit.oldRoute;
            if (binding == null)
            {
                config.bindings().remove(edit.key);
            }
            else
            {
                config.bindings().put(edit.key, binding);
            }
            (forward ? undo : redo).push(edit);
            return;
        }
        var c = forward ? edit.after : edit.before;
        if (c == null)
        {
            config.cameras().remove(edit.key);
        }
        else
        {
            config.cameras().put(edit.key, c);
        }
        (forward ? undo : redo).push(edit);
    }

    void save() throws IOException
    {
        if (!dirty())
        {
            return;
        }
        if (!Files.readString(file).equals(original))
        {
            throw new IOException("配置已被外部修改，请重新打开");
        }
        var json = com.google.gson.JsonParser.parseString(original).getAsJsonObject();
        var cameras = json.getAsJsonObject("cameras");
        for (var key : KEYS)
        {
            Camera camera = config.cameras().get(key);
            if (Objects.equals(saved.get(key), camera))
            {
                continue;
            }
            if (camera == null)
            {
                cameras.remove(key);
            }
            else
            {
                if (!cameras.has(key))
                {
                    cameras.add(key, new com.google.gson.JsonObject());
                }
                var target = cameras.getAsJsonObject(key);
                Projects.JSON.toJsonTree(camera).getAsJsonObject().entrySet().forEach(
                    e -> target.add(e.getKey(), e.getValue()));
            }
        }
        if (!savedRoutes.equals(config.bindings()))
        {
            if (!json.has("bindings") || json.get("bindings").isJsonNull())
            {
                json.add("bindings", new com.google.gson.JsonObject());
            }
            var bindings = json.getAsJsonObject("bindings");
            for (var key : KEYS)
            {
                if (Objects.equals(savedRoutes.get(key), config.bindings().get(key)))
                {
                    continue;
                }
                if (config.bindings().containsKey(key))
                {
                    bindings.add(key, Projects.JSON.toJsonTree(config.bindings().get(key)));
                }
                else
                {
                    bindings.remove(key);
                }
            }
        }
        String text = Projects.JSON.toJson(json);
        var tmp = Files.createTempFile(file.getParent(), "camera-", ".tmp");
        Files.writeString(tmp, text);
        Files.copy(file, file.resolveSibling("scene.previous.json"), StandardCopyOption.REPLACE_EXISTING);
        Projects.replace(tmp, file);
        original = text;
        saved = Map.copyOf(config.cameras());
        savedRoutes = Map.copyOf(config.bindings());
    }

    void rotate(double yaw, double pitch, double fov)
    {
        eye = new Camera(eye.x(), eye.y(), eye.z(), Math.IEEEremainder(eye.yaw() + yaw, 360),
            Math.clamp(eye.pitch() + pitch, -90, 90), Math.clamp(eye.fov() + fov, 15, 120));
    }

    void fly(int forward, int right, int up, double distance)
    {
        double len = Math.sqrt(forward * forward + right * right + up * up);
        if (len == 0 || distance <= 0)
        {
            return;
        }
        double yaw = Math.toRadians(eye.yaw()), pitch = Math.toRadians(eye.pitch()), step = distance / len;
        double f = forward * Math.cos(pitch);
        eye = new Camera(eye.x() - step * (Math.sin(yaw) * f + Math.cos(yaw) * right),
            eye.y() + step * (up - Math.sin(pitch) * forward),
            eye.z() + step * (Math.cos(yaw) * f - Math.sin(yaw) * right), eye.yaw(), eye.pitch(), eye.fov());
    }

    public static Matrix4f view(Camera c, float drift)
    {
        return new Matrix4f()
            .rotateX((float)Math.toRadians(c.pitch()))
            .rotateY((float)Math.toRadians(c.yaw() + 180))
            .translate(-(float)c.x() - drift, -(float)c.y(), -(float)c.z());
    }

    public static Matrix4f projection(Camera c, float aspect)
    {
        return new Matrix4f().perspective((float)Math.toRadians(c.fov()), aspect, .05f, 1536);
    }
}
