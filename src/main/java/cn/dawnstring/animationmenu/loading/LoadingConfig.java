package cn.dawnstring.animationmenu.loading;

import cn.dawnstring.animationmenu.scene.Projects;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.AtomicMoveNotSupportedException;

public final class LoadingConfig
{
    public String startup = "";
    public String world = "@startup";
    public String server = "@startup";
    public String dimension = "@startup";
    public String intro = "";
    public boolean particles = true;
    public boolean video = false;

    LoadingConfig copy()
    {
        return Projects.JSON.fromJson(Projects.JSON.toJson(this), LoadingConfig.class);
    }

    void save(Path file) throws IOException
    {
        Files.createDirectories(file.getParent());
        Path temp = Files.createTempFile(file.getParent(), "loading-", ".tmp");
        try
        {
            Files.writeString(temp, Projects.JSON.toJson(this));
            try
            {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            }
            catch (AtomicMoveNotSupportedException e)
            {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        }
        finally
        {
            Files.deleteIfExists(temp);
        }
    }

    static LoadingConfig read(Path path)
    {
        return read(path, e -> LogUtils.getLogger().warn("Cannot load {}", path, e));
    }

    static LoadingConfig read(Path path, java.util.function.Consumer<Exception> onError)
    {
        var defaults = new LoadingConfig();
        try
        {
            if (Files.notExists(path))
            {
                Files.createDirectories(path.getParent());
                Files.writeString(path, Projects.JSON.toJson(defaults), java.nio.file.StandardOpenOption.CREATE_NEW);
                return defaults;
            }
            var config = Projects.JSON.fromJson(Files.readString(path), LoadingConfig.class);
            if (config != null) return config;
        }
        catch (IOException | RuntimeException e)
        {
            onError.accept(e);
        }
        return defaults;
    }

    Path resolve(Path directory, String name)
    {
        if ("@startup".equals(name)) name = startup;
        if (name == null || name.isBlank()) return null;
        try
        {
            Path root = directory.toRealPath();
            Path path = root.resolve(name).toRealPath();
            if (path.startsWith(root) && Files.isRegularFile(path)) return path;
        }
        catch (IOException | RuntimeException e)
        {
            LogUtils.getLogger().warn("Missing loading media: {}", name);
        }
        return null;
    }
}
