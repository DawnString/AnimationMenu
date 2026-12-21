package cn.dawnstring.animationmenu.scene;

import cn.dawnstring.animationmenu.AnimationMenu;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.logging.LogUtils;
import java.nio.file.*;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.*;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.common.NeoForge;
import static org.lwjgl.glfw.GLFW.*;

public final class Selection
{
    private static Minecraft mc()
    {
        return Minecraft.getInstance();
    }

    private static ClientLevel level;
    private static String name;
    private static BlockPos a, b;
    private static Projects.Capture scan;
    private static boolean writing, update;
    private static String error = "";

    public static void register()
    {
        var bus = NeoForge.EVENT_BUS;
        bus.addListener(Selection::pause);
        bus.addListener(Selection::keys);
        bus.addListener(Selection::mouse);
        bus.addListener(Selection::wheel);
        bus.addListener(Selection::tick);
        bus.addListener(Selection::hud);
        bus.addListener(Selection::outline);
        bus.addListener(Selection::commands);
    }

    static boolean allowed()
    {
        return mc().player != null && mc().player.isCreative() && mc().hasSingleplayerServer();
    }

    static boolean busy()
    {
        return writing || scan != null;
    }

    static boolean selecting()
    {
        return level != null && level == mc().level;
    }

    private static void message(String s)
    {
        mc().gui.getChat().addMessage(Component.literal("[AnimationMenu] " + s));
    }

    private static void commands(RegisterClientCommandsEvent event)
    {
        event.getDispatcher().register(Commands.literal("animationmenu")
                .then(Commands.literal("create").then(
                    Commands.argument("name", StringArgumentType.greedyString()).executes(ctx ->
                    {
                        String id = StringArgumentType.getString(ctx, "name").strip();
                        mc().tell(() ->
                        {
                            try
                            {
                                start(id, false);
                            }
                            catch (Exception e)
                            {
                                message(e.getMessage());
                            }
                        });
                        return 1;
                    }))));
    }

    private static String world()
    {
        return mc()
            .getSingleplayerServer()
            .getWorldPath(LevelResource.ROOT)
            .toAbsolutePath()
            .normalize()
            .getFileName()
            .toString();
    }

    private static String dim()
    {
        return mc().level.dimension().location().toString();
    }

    static void start(String id, boolean refresh) throws Exception
    {
        if (!allowed() || busy())
        {
            throw new IllegalStateException("请在单人创造模式空闲时操作");
        }
        Path dir = Projects.dir(id);
        if (!refresh && Files.exists(dir))
        {
            throw new IllegalArgumentException("名称已存在，请换名");
        }
        Projects.Region r = null;
        if (refresh)
        {
            r = Projects.JSON.fromJson(Files.readString(dir.resolve("source.json")), Projects.Region.class);
            if (!world().equals(r.world()) || !dim().equals(r.dimension()))
            {
                throw new IllegalArgumentException("请返回 " + r.world() + " / " + r.dimension());
            }
        }
        level = mc().level;
        name = id;
        update = refresh;
        error = "";
        a = r == null ? null : new BlockPos(r.x(), r.y(), r.z());
        b = r == null ? null : a.offset(r.sx() - 1, r.sy() - 1, r.sz() - 1);
        mc().setScreen(null);
    }

    private static void reset()
    {
        level = null;
        a = b = null;
        scan = null;
        error = "";
    }

    private static Projects.Region region()
    {
        return Projects.Region.between(world(), dim(), a, b);
    }

    private static void pause(ScreenEvent.Opening event)
    {
        if (selecting() && !writing &&
            event.getNewScreen() instanceof net.minecraft.client.gui.screens.PauseScreen &&
            glfwGetKey(mc().getWindow().getWindow(), GLFW_KEY_ESCAPE) == GLFW_PRESS)
        {
            event.setCanceled(true);
            reset();
            message("已取消选区");
        }
    }

    private static void keys(InputEvent.Key e)
    {
        if (e.getAction() != GLFW_PRESS)
        {
            return;
        }
        if (selecting() && e.getKey() == GLFW_KEY_ESCAPE && !writing)
        {
            reset();
            message("已取消选区");
            return;
        }
        if (mc().screen != null || mc().level == null || busy())
        {
            return;
        }
        if (e.getKey() == GLFW_KEY_F9)
        {
            reset();
            mc().setScreen(new ProjectScreen(null));
        }
        else if (selecting() && e.getKey() == GLFW_KEY_ENTER && a != null && b != null)
        {
            try
            {
                scan = new Projects.Capture(region());
                error = "";
            }
            catch (Exception ex)
            {
                error = ex.getMessage();
            }
        }
    }

    private static void mouse(InputEvent.MouseButton.Pre e)
    {
        if (!selecting() || mc().screen != null || e.getButton() > 1 || e.getAction() != GLFW_PRESS)
        {
            return;
        }
        e.setCanceled(true);
        if (busy() || update)
        {
            return;
        }
        if (mc().hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK)
        {
            if (e.getButton() == 0)
            {
                a = hit.getBlockPos().immutable();
            }
            else
            {
                b = hit.getBlockPos().immutable();
            }
            error = "";
        }
    }

    private static void wheel(InputEvent.MouseScrollingEvent e)
    {
        if (!selecting() || mc().screen != null || update || busy() || b == null ||
            !net.minecraft.client.gui.screens.Screen.hasShiftDown())
        {
            return;
        }
        e.setCanceled(true);
        b = new BlockPos(b.getX(),
            Math.clamp(b.getY() + (int)Math.signum(e.getScrollDeltaY()), level.getMinBuildHeight(),
                level.getMaxBuildHeight() - 1),
            b.getZ());
        error = "";
    }

    private static void tick(ClientTickEvent.Post e)
    {
        if (level == null || writing)
        {
            return;
        }
        if (!selecting() || !allowed())
        {
            reset();
            return;
        }
        if (scan == null)
        {
            return;
        }
        var job = scan;
        var r = job.region;
        var pos = new BlockPos.MutableBlockPos();
        long deadline = System.nanoTime() + 1500000;
        try
        {
            int end = Math.min(job.cursor + 8192, r.volume());
            while (job.cursor < end)
            {
                int n = job.cursor++;
                pos.set(r.x() + n % r.sx(), r.y() + n / r.sx() / r.sz(), r.z() + n / r.sx() % r.sz());
                if (!level.hasChunkAt(pos) || level.isOutsideBuildHeight(pos))
                {
                    throw new IllegalArgumentException("区块未加载或越界：" + pos.toShortString() + "，靠近后重试");
                }
                var state = level.getBlockState(pos);
                if (!state.isAir() && state.getRenderShape() == RenderShape.MODEL)
                {
                    job.add(n, state);
                }
                if ((n & 63) == 63 && System.nanoTime() >= deadline)
                {
                    break;
                }
            }
            if (job.cursor < r.volume())
            {
                return;
            }
            if (job.count == 0)
            {
                throw new IllegalArgumentException("没有可绘制方块，请重新选取");
            }
            Path dir = Projects.dir(name);
            boolean refresh = update;
            int version = net.minecraft.SharedConstants.getCurrentVersion().getDataVersion().getVersion();
            writing = true;
            scan = null;
            CompletableFuture
                .runAsync(
                    () ->
                    {
                        try
                        {
                            job.write(dir, refresh, version);
                        }
                        catch (Exception ex)
                        {
                            throw new java.util.concurrent.CompletionException(ex);
                        }
                    },
                    net.minecraft.Util.ioPool())
                .whenCompleteAsync((result, ex) ->
                {
                    writing = false;
                    if (ex != null)
                    {
                        LogUtils.getLogger().error("Scene export failed", ex);
                        error = "写入失败，请检查文件权限和日志";
                        message(error);
                    }
                    else
                    {
                        reset();
                        message(name + " 已保存，" + job.count + " 个方块。按 F9 选择并启用");
                    }
                }, mc());
        }
        catch (Exception ex)
        {
            scan = null;
            error = ex.getMessage();
        }
    }

    private static String coord(BlockPos p)
    {
        return p == null ? "—" : p.toShortString();
    }

    private static void hud(RenderGuiEvent.Post e)
    {
        if (!selecting() || mc().screen != null)
        {
            return;
        }
        var g = e.getGuiGraphics();
        String size = a == null || b == null
                          ? ""
                          : (Math.abs(a.getX() - b.getX()) + 1) + " × " + (Math.abs(a.getY() - b.getY()) + 1) +
                                " × " + (Math.abs(a.getZ() - b.getZ()) + 1);
        String hint = writing ? "正在压缩并保存…"
                      : scan != null
                          ? "读取 " + scan.cursor * 100 / scan.region.volume() + "%   模型方块 " + scan.count
                      : update ? "Enter 更新原选区 · Esc 取消"
                               : "左键 A · 右键 B · Shift 滚轮调 B 高度 · Enter 导出 · Esc 取消";
        g.fill(5, 5, Math.min(g.guiWidth() - 5, 310), 58, 0xce10151b);
        g.drawString(mc().font, name + "   " + size, 10, 10, 0xffffce81);
        g.drawString(mc().font, "A " + coord(a) + "    B " + coord(b), 10, 26, -1);
        g.drawString(mc().font, mc().font.plainSubstrByWidth(error.isEmpty() ? hint : error, g.guiWidth() - 20), 10,
            42, error.isEmpty() ? -1 : 0xffff8977);
    }

    private static void outline(RenderLevelStageEvent e)
    {
        if (!selecting() || e.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || (a == null && b == null))
        {
            return;
        }
        var p = e.getCamera().getPosition();
        var buffers = mc().renderBuffers().bufferSource();
        var type = RenderType.lines();
        var bounds =
            AABB.encapsulatingFullBlocks(a == null ? b : a, b == null ? a : b).inflate(.003).move(-p.x, -p.y, -p.z);
        LevelRenderer.renderLineBox(e.getPoseStack(), buffers.getBuffer(type), bounds, .25f, 1f, .82f, 1f);
        buffers.endBatch(type);
    }
}
