package cn.dawnstring.animationmenu.scene;

import cn.dawnstring.animationmenu.AnimationMenu;
import cn.dawnstring.animationmenu.studio.Camera;
import com.google.gson.GsonBuilder;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.fml.loading.FMLPaths;

public final class Projects
{
    public static final com.google.gson.Gson JSON = new GsonBuilder().setPrettyPrinting().create();
    public static Path root()
    {
        return FMLPaths.CONFIGDIR.get().resolve("animationmenu");
    }

    static boolean valid(String id)
    {
        return id != null && id.matches("[\\p{L}0-9_-]{1,40}") &&
            !id.matches("(?i)CON|PRN|AUX|NUL|COM[0-9]|LPT[0-9]");
    }

    public static Path dir(String id)
    {
        if (!valid(id))
        {
            throw new IllegalArgumentException("名称限 1–40 个文字、数字、短横线或下划线");
        }

        return root().resolve("projects").resolve(id);
    }

    static Path active()
    {
        return root().resolve("active.txt");
    }

    public static final String VILLAGE = "village";

    public static void installVillage(Path root) throws IOException
    {
        Path folder = root.resolve("projects").resolve(VILLAGE);
        if (Files.exists(folder))
        {
            return;
        }
        Path staging = Files.createTempDirectory(Files.createDirectories(folder.getParent()), ".install-");
        for (String file : List.of("scene.json", "village.nbt"))
        {
            try (var data = Projects.class.getResourceAsStream("/assets/animationmenu/" + file))
            {
                if (data == null)
                {
                    throw new IOException("Missing village asset: " + file);
                }
                Files.copy(data, staging.resolve(file));
            }
        }
        Files.move(staging, folder);
    }

    static boolean hasLegacyScene()
    {
        return Files.isRegularFile(root().resolve("scene.json"));
    }

    public static String current()
    {
        try
        {
            String id = Files.readString(active()).strip();
            if (valid(id) && Files.isRegularFile(dir(id).resolve("scene.json")))
            {
                return id;
            }
        }
        catch (IOException ignored)
        {
        }

        return hasLegacyScene() ? "" : VILLAGE;
    }

    static List<String> list(boolean archived) throws IOException
    {
        try (var stream = Files.list(Files.createDirectories(root().resolve("projects"))))
        {
            return stream
                .filter(p
                    -> Files.isRegularFile(p.resolve("scene.json")) &&
                           Files.exists(p.resolve(".archived")) == archived)
                .map(p -> p.getFileName().toString())
                .filter(Projects::valid)
                .sorted()
                .toList();
        }
    }

    static void archive(String id, boolean value) throws IOException
    {
        if (id.equals(current()))
        {
            throw new IOException("请先启用其他场景");
        }
        Path marker = dir(id).resolve(".archived");
        if (value)
        {
            Files.createFile(marker);
        }
        else
        {
            Files.delete(marker);
        }
    }

    public static void replace(Path temp, Path target) throws IOException
    {
        try
        {
            Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        }
        catch (AtomicMoveNotSupportedException e)
        {
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    static void activate(String id) throws IOException
    {
        if (!id.isEmpty())
        {
            var folder = dir(id);
            var cfg = JSON.fromJson(Files.readString(folder.resolve("scene.json")), AnimationMenu.Config.class);
            if (!Files.isRegularFile(folder.resolve(cfg.structure())))
            {
                throw new IOException("结构文件缺失");
            }
        }
        var tmp = Files.createTempFile(root(), "active-", ".tmp");
        Files.writeString(tmp, id);
        replace(tmp, active());
    }

    record Region(String world, String dimension, int x, int y, int z, int sx, int sy, int sz)
    {
        Region
        {
            if (sx < 1 || sy < 1 || sz < 1 || sx > 512 || sy > 512 || sz > 512 || (long)sx * sy * sz > 1048576)
            {
                throw new IllegalArgumentException("选区过大（每边 ≤512，总格数 ≤1048576）");
            }
        }

        static Region between(String world, String dim, BlockPos a, BlockPos b)
        {
            return new Region(world, dim, Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()),
                Math.min(a.getZ(), b.getZ()), Math.abs(a.getX() - b.getX()) + 1, Math.abs(a.getY() - b.getY()) + 1,
                Math.abs(a.getZ() - b.getZ()) + 1);
        }

        int volume()
        {
            return sx * sy * sz;
        }

        String size()
        {
            return sx + " × " + sy + " × " + sz;
        }
        AnimationMenu.Config config()
        {
            var cameras = new LinkedHashMap<String, Camera>();
            double r = Math.sqrt((double)sx * sx + sy * sy + sz * sz) * .5;
            String[] keys = {"default", "menu.singleplayer", "menu.multiplayer", "menu.online", "fml.menu.mods",
                "menu.options", "menu.quit"};
            double[] angles = {0, 14, -18, 26, -30, 8, 0};
            for (int i = 0; i < keys.length; i++)
            {
                double yaw = angles[i], angle = Math.toRadians(yaw);
                double dist = Math.max(3, r * (i == 0 ? 2.18 : i == 6 ? 2.45 : 1.84));
                cameras.put(keys[i], new Camera(sx * .5 - dist * Math.sin(angle), sy * .5 + dist * .36,
                                         sz * .5 + dist * Math.cos(angle), 180 + yaw, 19.8, 60));
            }
            return new AnimationMenu.Config("structure.nbt", 130, 850, 320, cameras);
        }
    }

    // Only the client tick touches the world. Hand compact local coordinates to the writer.
    static final class Capture
    {
        final Region region;
        final Map<BlockState, Integer> ids = new IdentityHashMap<>();
        final ListTag palette = new ListTag();
        int[] cells = new int[2048], states = new int[2048];
        int cursor, count;
        Capture(Region region)
        {
            this.region = region;
        }

        void add(int index, BlockState state)
        {
            if (count >= 120000)
            {
                throw new IllegalArgumentException("超过 120000 个模型方块，请缩小选区");
            }
            if (count == cells.length)
            {
                cells = Arrays.copyOf(cells, count * 2);
                states = Arrays.copyOf(states, count * 2);
            }
            cells[count] = index;
            states[count++] = ids.computeIfAbsent(state, s ->
            {
                palette.add(NbtUtils.writeBlockState(s));
                return palette.size() - 1;
            });
        }

        static ListTag xyz(int x, int y, int z)
        {
            var tag = new ListTag();
            tag.add(IntTag.valueOf(x));
            tag.add(IntTag.valueOf(y));
            tag.add(IntTag.valueOf(z));
            return tag;
        }

        CompoundTag encode(int version)
        {
            var root = new CompoundTag();
            root.putInt("DataVersion", version);
            root.put("size", xyz(region.sx, region.sy, region.sz));
            root.put("palette", palette);
            root.put("entities", new ListTag());
            var blocks = new ListTag();
            for (int i = 0; i < count; i++)
            {
                int n = cells[i];
                var block = new CompoundTag();
                block.put("pos", xyz(n % region.sx, n / region.sx / region.sz, n / region.sx % region.sz));
                block.putInt("state", states[i]);
                blocks.add(block);
            }
            root.put("blocks", blocks);
            return root;
        }

        void write(Path folder, boolean update, int version) throws IOException
        {
            if (count == 0)
            {
                throw new IOException("选区没有可绘制方块");
            }
            if (!update && Files.exists(folder))
            {
                throw new FileAlreadyExistsException(folder.toString());
            }
            var parent = Files.createDirectories(folder.getParent());
            var out = update ? folder : Files.createTempDirectory(parent, ".capture-");
            var target = out.resolve("structure.nbt");
            var tmp = Files.createTempFile(out, "capture-", ".tmp");
            NbtIo.writeCompressed(encode(version), tmp);
            if (update)
            {
                Files.copy(target, out.resolve("previous.nbt"), StandardCopyOption.REPLACE_EXISTING);
                replace(tmp, target);
            }
            else
            {
                Files.move(tmp, target);
                Files.writeString(out.resolve("source.json"), JSON.toJson(region));
                Files.writeString(out.resolve("scene.json"), JSON.toJson(region.config()));
                Files.move(out, folder);
            }
        }
    }
}
