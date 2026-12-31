package cn.dawnstring.animationmenu.loading;

import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

public final class LoadingEditor extends Screen
{
    private static final String[] SCENES = {"游戏启动", "单人世界", "多人连接", "维度切换", "开场动画"};
    private static final int GOLD = 0xffffce81;
    private final Screen parent;
    private final LoadingConfig draft = LoadingScreens.CONFIG.copy();
    private final Path root = LoadingScreens.FILE.getParent();
    private final List<String> files = new ArrayList<>();
    private final Button[] tabs = new Button[SCENES.length];
    private Button sparks, video;
    private int scene, left, top, right, bottom;
    private Backdrop preview;
    private String error = "";
    private boolean fullscreen;

    public LoadingEditor(Screen parent)
    {
        super(Component.literal("加载与开场"));
        this.parent = parent;
    }

    private Button button(int x, int y, int w, String label, Runnable action)
    {
        return addRenderableWidget(Button.builder(Component.literal(label), b -> action.run())
            .bounds(x, y, w, 18).build());
    }

    @Override
    protected void init()
    {
        if (fullscreen) return;
        left = 116;
        right = width - 10;
        top = 30;
        bottom = height - 90;
        for (int i = 0; i < tabs.length; i++)
        {
            int index = i;
            tabs[i] = button(9, 30 + 21 * i, 94, SCENES[i], () -> {
                scene = index;
                reload();
            });
        }
        sparks = button(9, 145, 94, "", () -> {
            draft.particles = !draft.particles;
            labels();
        });
        video = button(9, 166, 94, "", () -> {
            draft.video = !draft.video;
            reload();
        });
        button(9, height - 28, 45, "保存", this::save);
        button(58, height - 28, 45, "取消", this::onClose);
        button(left, bottom + 5, 22, "<", () -> cycle(-1));
        button(right - 22, bottom + 5, 22, ">", () -> cycle(1));
        button(left, bottom + 28, 64, "素材目录", () -> Util.getPlatform().openFile(root.toFile()));
        button(left + 67, bottom + 28, 42, "刷新", this::reload);
        button(left + 112, bottom + 28, right - left - 112, "全屏预览", this::toggle);
        reload();
    }

    private String selected()
    {
        return Objects.toString(switch (scene)
        {
            case 0 -> draft.startup;
            case 1 -> draft.world;
            case 2 -> draft.server;
            case 3 -> draft.dimension;
            default -> draft.intro;
        }, "");
    }

    private void choose(String name)
    {
        switch (scene)
        {
            case 0 -> draft.startup = name;
            case 1 -> draft.world = name;
            case 2 -> draft.server = name;
            case 3 -> draft.dimension = name;
            default -> draft.intro = name;
        }
        reload();
    }

    private void cycle(int step)
    {
        choose(files.get(Math.floorMod(files.indexOf(selected()) + step, files.size())));
    }

    private static boolean supported(Path path)
    {
        String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
        return name.endsWith(".png") || name.endsWith(".mp4");
    }

    private void labels()
    {
        for (int i = 0; i < tabs.length; i++) tabs[i].active = i != scene;
        sparks.setMessage(Component.literal("萤火粒子   " + (draft.particles ? "开" : "关")));
        video.setMessage(Component.literal("视频解码   " + (draft.video ? "开" : "关")));
    }

    private void reload()
    {
        labels();
        error = "";
        files.clear();
        files.add("");
        if (scene > 0 && scene < 4) files.add("@startup");
        try (var paths = Files.list(root))
        {
            paths.filter(Files::isRegularFile).filter(LoadingEditor::supported)
                .map(p -> p.getFileName().toString()).sorted(String.CASE_INSENSITIVE_ORDER).forEach(files::add);
        }
        catch (IOException | java.io.UncheckedIOException e)
        {
            error = "无法读取素材目录";
        }
        if (!files.contains(selected())) files.add(selected());
        if (preview != null) preview.close();
        preview = new Backdrop("preview", selected(), true, draft);
    }

    @Override
    public void onFilesDrop(List<Path> paths)
    {
        if (fullscreen || paths.isEmpty()) return;
        Path source = paths.getFirst();
        if (paths.size() != 1 || !Files.isRegularFile(source) || !supported(source))
        {
            error = "请拖入一个 PNG 或 MP4 文件";
            return;
        }
        try
        {
            Path target = root.resolve(source.getFileName());
            if (!Files.exists(target) || !Files.isSameFile(source, target)) Files.copy(source, target);
            choose(target.getFileName().toString());
        }
        catch (java.nio.file.FileAlreadyExistsException e)
        {
            error = "同名素材已存在，请先重命名";
        }
        catch (IOException e)
        {
            error = "复制素材失败";
        }
    }

    private void save()
    {
        try
        {
            draft.save(LoadingScreens.FILE);
            LoadingScreens.CONFIG = draft;
        }
        catch (IOException e)
        {
            LogUtils.getLogger().error("Cannot save loading.json", e);
            error = "保存失败，请检查目录权限";
            return;
        }
        onClose();
    }

    private void toggle()
    {
        fullscreen = !fullscreen;
        rebuildWidgets();
    }

    @Override
    public void onClose()
    {
        if (fullscreen) toggle();
        else minecraft.setScreen(parent);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods)
    {
        if (fullscreen && (key == GLFW.GLFW_KEY_SPACE || key == GLFW.GLFW_KEY_ESCAPE))
        {
            toggle();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public void removed()
    {
        if (preview != null) preview.close();
    }

    @Override
    public void renderBackground(GuiGraphics g, int x, int y, float delta)
    {
        g.fill(0, 0, width, height, 0xff11151c);
        if (fullscreen)
        {
            drawPreview(g, 0, 0, width, height);
            g.drawString(font, "Esc 返回", 8, 8, -1);
            return;
        }
        g.fill(0, 0, 110, height, 0xff1c232d);
        g.drawString(font, title, 10, 11, GOLD, false);
        g.fill(4, 32 + scene * 21, 6, 46 + scene * 21, GOLD);
        g.drawString(font, SCENES[scene] + "  /  预览", left, 11, GOLD, false);
        drawPreview(g, left, top, right, bottom);
        String name = switch (selected())
        {
            case "" -> scene == 4 ? "不开启" : "原版背景";
            case "@startup" -> "共用启动背景";
            default -> selected();
        };
        g.drawCenteredString(font, font.plainSubstrByWidth(name, right - left - 48), (left + right) / 2, bottom + 10, -1);
        g.drawString(font, "拖入 PNG / MP4 可复制到素材目录", left, height - 36, 0xffbac5d4, false);
        String hint = scene == 0 || scene == 4 ? "保存后下次启动生效" : "保存后下次加载生效";
        g.drawString(font, error.isEmpty() ? hint : error, left, height - 19, error.isEmpty() ? GOLD : 0xffff8477, false);
    }

    private void drawPreview(GuiGraphics g, int x, int y, int r, int b)
    {
        g.fill(x, y, r, b, 0xff070b11);
        String file = "@startup".equals(selected()) ? Objects.toString(draft.startup, "") : selected();
        if (!preview.ready())
        {
            String message = file.isBlank() ? (scene == 4 ? "已关闭开场动画" : "使用原版画面")
                : file.toLowerCase(Locale.ROOT).endsWith(".mp4") && !draft.video ? "请开启视频解码"
                : preview.playing() ? "正在解码…" : "无法预览，请检查素材或 FFmpeg";
            g.drawCenteredString(font, message, (x + r) / 2, (y + b) / 2 - 4, -1);
            return;
        }
        float scale = Math.min((float) (r - x) / width, (float) (b - y) / height);
        int w = Math.round(width * scale), h = Math.round(height * scale);
        x += (r - x - w) / 2;
        y += (b - y - h) / 2;
        g.enableScissor(x, y, x + w, y + h);
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(scale, scale, 1);
        preview.draw(g);
        if (scene > 0 && scene < 4)
        {
            g.fill(0, 0, width, height, 0x65000000);
            g.drawCenteredString(font, scene == 1 ? "生成世界  63%" : scene == 2 ? "正在连接服务器…" : "正在加载地形…",
                width / 2, height / 2 - 5, -1);
        }
        if (scene < 4 && draft.particles) LoadingScreens.particles(g, x, y, scale);
        if (scene == 0)
        {
            int margin = width / 10, line = height - height / 8;
            g.fill(margin, line, width - margin, line + 4, 0x99000000);
            g.fill(margin, line, margin + (int) ((width - 2 * margin) * (Util.getMillis() % 5000) / 5000), line + 4, GOLD);
        }
        g.pose().popPose();
        g.disableScissor();
    }
}
