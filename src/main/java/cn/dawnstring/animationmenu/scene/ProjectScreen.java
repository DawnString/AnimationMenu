package cn.dawnstring.animationmenu.scene;

import cn.dawnstring.animationmenu.AnimationMenu;
import cn.dawnstring.animationmenu.studio.CameraDraft;
import cn.dawnstring.animationmenu.studio.StudioScreen;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public final class ProjectScreen extends Screen
{
    private final Screen parent;
    private List<String> ids = List.of();
    private int page;
    private boolean archived;
    private String current = Projects.current(), selected = current, status = "";
    private EditBox name;

    public ProjectScreen(Screen parent)
    {
        super(Component.literal("AnimationMenu  /  场景管理"));
        this.parent = parent;
        try
        {
            ids = Projects.list(false);
            page = Math.max(0, ids.indexOf(selected)) / 4;
        }
        catch (Exception e)
        {
            status = "无法读取工程目录";
        }
    }

    private int x()
    {
        return width / 2 - 146;
    }

    private int y()
    {
        return height / 2 - 113;
    }

    private Button button(String text, int left, int top, int width, Runnable action)
    {
        return addRenderableWidget(Button
                .builder(Component.literal(text),
                    b ->
                    {
                        try
                        {
                            action.run();
                        }
                        catch (Exception ex)
                        {
                            status = ex.toString();
                        }
                    })
                .bounds(x() + left, y() + top, width, 18)
                .build());
    }

    @Override
    protected void init()
    {
        String value = name == null ? "" : name.getValue();
        int pages = Math.max(1, (ids.size() + 3) / 4);
        button(Projects.hasLegacyScene() ? "原有场景" : "village", 0, 18, 69,
            () -> choose(Projects.hasLegacyScene() ? "" : Projects.VILLAGE))
            .active = !archived;
        button(archived ? "返回列表" : "已归档", 72, 18, 74, () -> reload(!archived));
        button("<", 154, 18, 28, () ->
        {
            page--;
            rebuildWidgets();
        }).active = page > 0;
        button(">", 264, 18, 28, () ->
        {
            page++;
            rebuildWidgets();
        }).active = page + 1 < pages;
        for (int i = 0; i < 4 && page * 4 + i < ids.size(); i++)
        {
            String id = ids.get(page * 4 + i);
            button((id.equals(selected) ? "▶  " : "") + font.plainSubstrByWidth(id, 245), 0, 39 + i * 19, 292,
                () -> choose(id));
        }
        button(archived ? "恢复场景" : "启用场景", 0, 119, 72, () ->
        {
            if (archived)
            {
                archive(false);
                return;
            }
            try
            {
                Projects.activate(selected);
                onClose();
            }
            catch (Exception e)
            {
                status = "无法启用，请检查工程文件";
            }
        }).active = !Selection.busy() && (!archived || !selected.isEmpty());
        button("更新原选区", 75, 119, 87, () -> start(selected, true)).active =
            !archived && !selected.isEmpty() &&
            java.nio.file.Files.isRegularFile(Projects.dir(selected).resolve("source.json")) &&
            Selection.allowed() && !Selection.busy();
        button("归档", 165, 119, 60, () -> archive(true)).active =
            !archived && !selected.isEmpty() && !Selection.busy();
        button("返回", 228, 119, 64, this::onClose);
        button("3D 编辑器", 191, 169, 101, () ->
        {
            try
            {
                var folder = selected.isEmpty() ? Projects.root() : Projects.dir(selected);
                var draft = new CameraDraft(folder.resolve("scene.json"));
                minecraft.setScreen(new StudioScreen(this, folder, draft));
            }
            catch (Exception e)
            {
                com.mojang.logging.LogUtils.getLogger().error("Cannot open studio", e);
                status = "打开失败，请检查 scene.json";
            }
        }).active = !archived && !Selection.busy();
        name = addRenderableWidget(new EditBox(font, x() + 1, y() + 147, 186, 17, Component.literal("工程名称")));
        name.setMaxLength(40);
        name.setHint(Component.literal("输入新场景名称"));
        name.setValue(value);
        button("新建并框选", 192, 146, 100, () -> start(name.getValue().strip(), false)).active =
            Selection.allowed() && !Selection.busy();
    }

    private void reload(boolean showArchive)
    {
        try
        {
            ids = Projects.list(showArchive);
            archived = showArchive;
            page = 0;
            choose(archived ? (ids.isEmpty() ? "" : ids.getFirst()) : Projects.current());
        }
        catch (Exception ex)
        {
            status = "无法刷新列表";
        }
    }

    private void archive(boolean value)
    {
        try
        {
            Projects.archive(selected, value);
            reload(false);
            status = value ? "已归档，可在已归档列表恢复" : "已恢复到场景列表";
        }
        catch (Exception e)
        {
            status = e.getMessage();
        }
    }

    private void choose(String id)
    {
        selected = id;
        status = "";
        rebuildWidgets();
    }

    private void start(String id, boolean refresh)
    {
        try
        {
            Selection.start(id, refresh);
        }
        catch (Exception e)
        {
            status = e.getMessage() == null ? "无法读取选区" : e.getMessage();
        }
    }

    @Override
    public void onClose()
    {
        minecraft.setScreen(parent);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float dt)
    {
        super.render(g, mx, my, dt);
        int x = x(), y = y();
        g.drawString(font, title, x, y, 0xffffce81);
        String active = current;
        g.drawString(font, font.plainSubstrByWidth("当前：" + (active.isEmpty() ? "原有场景" : active), 143),
            x + 149, y, 0xffbdebdc);
        g.drawCenteredString(font, (page + 1) + " / " + Math.max(1, (ids.size() + 3) / 4), x + 223, y + 23, -1);
        g.drawString(font,
            font.plainSubstrByWidth(
                "选中：" + (selected.isEmpty() ? (archived ? "无" : "原有场景") : selected), 186),
            x, y + 174, -1);
        g.drawString(font,
            Selection.allowed() ? "启用后返回主菜单生效。更新前请靠近原选区。"
                                : "新建和更新需进入单人创造模式，按 F9 打开。",
            x, y + 190, 0xffbdebdc);
        g.drawString(font, font.plainSubstrByWidth(status, 290), x, y + 206, 0xffff9677);
    }
}
