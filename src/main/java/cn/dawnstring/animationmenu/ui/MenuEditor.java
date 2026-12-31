package cn.dawnstring.animationmenu.ui;

import com.google.gson.GsonBuilder;
import com.mojang.logging.LogUtils;
import java.nio.file.*;
import java.util.*;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import static org.lwjgl.glfw.GLFW.*;

final class MenuEditor
{
    record Placement(double x, double y, double scale)
    {
    }

    static final class Box
    {
        final String key;
        final int x, y, w, h;
        int left, top, width, height;
        double scale;
        Box(String key, int x, int y, int w, int h)
        {
            this.key = key;
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
        }

        void apply(Placement p, int sw, int sh)
        {
            scale = p == null ? 1 : Math.clamp(p.scale, .5, 2);
            width = Math.min(sw, (int)Math.round(w * scale));
            height = Math.min(sh, (int)Math.round(h * scale));
            left = Math.clamp(p == null ? x : Math.round(p.x * sw), 0, sw - width);
            top = Math.clamp(p == null ? y : Math.round(p.y * sh), 0, sh - height);
        }

        boolean contains(double x, double y)
        {
            return x >= left && y >= top && x < left + width && y < top + height;
        }
    }

    private final MenuLayout layout;
    private final Path file;
    private final int w, h;
    final List<Box> boxes = new ArrayList<>();
    private final com.google.gson.Gson gson = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    TextPanel textPanel;
    private String snapshot;
    private int textX()
    {
        return onLeft ? 5 : w - 163;
    }

    private void openText()
    {
        release();
        textPanel = new TextPanel(this, layout, selected.key, textX(), null);
    }

    private Box selected;
    private boolean dragging, onLeft, failed;
    private double dx, dy;
    private int guideX = -1, guideY = -1;

    // Match centers to centers and edges to either edge. Compare unsnapped pointer
    // distances independently on each axis so the cursor can leave a guide.
    private record Match(double position, int guide)
    {
    }

    private Match snapAxis(double raw, boolean horizontal)
    {
        int limit = horizontal ? w : h;
        int size = horizontal ? selected.width : selected.height;
        double distance = Math.clamp(Math.min(w, h) / 70.0, 3, 8);
        Match best = new Match(raw, -1);
        for (int i = -1; i < boxes.size(); i++)
        {
            Box other = i < 0 ? null : boxes.get(i);
            if (other == selected)
            {
                continue;
            }
            int start = other == null ? 0 : horizontal ? other.left : other.top;
            int length = other == null ? limit : horizontal ? other.width : other.height;
            for (int anchor = 0; anchor < 5; anchor++)
            {
                if (other == null && anchor > 2)
                {
                    break;
                }
                int line = switch (anchor)
                {
                    case 0, 3 -> start;
                    case 1, 4 -> start + length;
                    default -> start + length / 2;
                };
                int pos = switch (anchor)
                {
                    case 0, 4 -> line;
                    case 1, 3 -> line - size;
                    default -> line - size / 2;
                };
                double delta = Math.abs(raw - pos);
                if (pos < 0 || pos + size > limit || delta > distance)
                {
                    continue;
                }
                if (delta == distance && best.guide >= 0)
                {
                    continue;
                }
                distance = delta;
                best = new Match(pos, Math.min(line, limit - 1));
            }
        }
        return best;
    }

    MenuEditor(MenuLayout layout, Path file, int w, int h)
    {
        this.layout = layout;
        this.file = file;
        this.w = w;
        this.h = h;
    }

    boolean active()
    {
        return snapshot != null;
    }

    void start()
    {
        snapshot = gson.toJson(layout.theme);
        selected = boxes.getFirst();
        failed = false;
        release();
    }

    void resume(MenuEditor old)
    {
        if (old == null || !old.active())
        {
            return;
        }
        snapshot = old.snapshot;
        onLeft = old.onLeft;
        selected = boxes.stream().filter(b -> b.key.equals(old.selected.key)).findFirst().orElse(boxes.getFirst());
        layout.theme = old.layout.theme;
        if (old.textPanel != null)
        {
            textPanel = new TextPanel(this, layout, selected.key, textX(), old.textPanel);
        }
        layout.refresh();
    }

    private void cancel()
    {
        layout.theme = gson.fromJson(snapshot, MenuLayout.Theme.class);
        layout.refresh();
        snapshot = null;
        dragging = false;
    }

    private void save()
    {
        try
        {
            var temp = Files.createTempFile(file.getParent(), "ui-", ".tmp");
            Files.writeString(temp, gson.toJson(layout.theme));
            try
            {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            }
            catch (AtomicMoveNotSupportedException e)
            {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
            }
            snapshot = null;
            dragging = false;
        }
        catch (Exception e)
        {
            failed = true;
            LogUtils.getLogger().error("Cannot save ui.json", e);
        }
    }

    private void move(double x, double y, double scale)
    {
        x = Math.clamp(x, 0, Math.max(0, w - selected.w * scale));
        y = Math.clamp(y, 0, Math.max(0, h - selected.h * scale));
        layout.theme.positions.put(selected.key, new Placement(x / w, y / h, scale));
        layout.place();
    }

    void key(int k)
    {
        if (k == GLFW_KEY_LEFT_SHIFT || k == GLFW_KEY_RIGHT_SHIFT)
        {
            return;
        }
        release();
        switch (k)
        {
            case GLFW_KEY_ESCAPE, GLFW_KEY_F8 -> cancel();
            case GLFW_KEY_ENTER, GLFW_KEY_KP_ENTER -> save();
            case GLFW_KEY_F4 -> openText();
            case GLFW_KEY_F6 -> openLoading();
            case GLFW_KEY_TAB -> onLeft = !onLeft;
            case GLFW_KEY_LEFT -> move(selected.left - 1, selected.top, selected.scale);
            case GLFW_KEY_RIGHT -> move(selected.left + 1, selected.top, selected.scale);
            case GLFW_KEY_UP -> move(selected.left, selected.top - 1, selected.scale);
            case GLFW_KEY_DOWN -> move(selected.left, selected.top + 1, selected.scale);
            case GLFW_KEY_SPACE -> selected = boxes.get((boxes.indexOf(selected) + 1) % boxes.size());
        }
    }

    void scroll(double amount)
    {
        if (textPanel != null)
        {
            textPanel.scroll(amount);
            return;
        }
        guideX = guideY = -1;
        move(selected.left, selected.top, Math.clamp(selected.scale + amount * .05, .5, 2));
    }

    void drag(double x, double y, boolean bypass)
    {
        if (!dragging)
        {
            return;
        }
        guideX = guideY = -1;
        if (bypass || !layout.theme.snap)
        {
            move(x - dx, y - dy, selected.scale);
            return;
        }
        Match horizontal = snapAxis(x - dx, true), vertical = snapAxis(y - dy, false);
        guideX = horizontal.guide;
        guideY = vertical.guide;
        move(horizontal.position, vertical.position, selected.scale);
    }

    void release()
    {
        dragging = false;
        guideX = guideY = -1;
    }

    private int panel()
    {
        return onLeft ? 5 : w - 137;
    }

    private boolean title()
    {
        return selected == boxes.getFirst();
    }

    private String image()
    {
        return title() ? layout.theme.logo : layout.theme.icons.getOrDefault(selected.key, "");
    }

    void editAt(double x, double y)
    {
        if (textPanel != null || (x >= panel() && x < panel() + 132 && y >= 5 && y < 228))
        {
            return;
        }
        for (var box : boxes.reversed())
        {
            if (box.contains(x, y))
            {
                selected = box;
                openText();
                return;
            }
        }
    }

    void click(double x, double y)
    {
        if (textPanel != null)
        {
            textPanel.click(x, y);
            return;
        }
        release();
        if (x >= panel() && x < panel() + 132 && y >= 5 && y < 228)
        {
            var t = layout.theme;
            switch ((int)(y - 43) / 17)
            {
                case 0 ->
                {
                    if (y < 43)
                    {
                        return;
                    }
                    String next = layout.art.next(image(), false);
                    if (title())
                    {
                        t.logo = next;
                    }
                    else
                    {
                        t.icons.put(selected.key, next);
                    }
                    layout.refresh();
                }
                case 1 ->
                {
                    t.font = layout.art.next(t.font, true);
                    layout.refresh();
                }
                case 2 -> t.shade = Math.clamp(t.shade + (x - panel() < 66 ? -.05f : .05f), 0f, 1f);
                case 3 ->
                {
                    t.positions.remove(selected.key);
                    layout.place();
                }
                case 4 ->
                {
                    t.positions.clear();
                    layout.place();
                }
                case 5 ->
                {
                    if (x - panel() < 66)
                    {
                        save();
                    }
                    else
                    {
                        cancel();
                    }
                }
                case 6 -> t.snap = !t.snap;
                case 7 -> openText();
                case 8 -> openLoading();
                default ->
                {
                }
            }
            return;
        }
        for (var b : boxes.reversed())
        {
            if (b.contains(x, y))
            {
                selected = b;
                dx = x - b.left;
                dy = y - b.top;
                dragging = true;
                return;
            }
        }
    }

    private void openLoading()
    {
        var mc = net.minecraft.client.Minecraft.getInstance();
        mc.setScreen(new cn.dawnstring.animationmenu.loading.LoadingEditor(mc.screen));
    }

    void render(GuiGraphics g, Font font)
    {
        for (var b : boxes)
        {
            g.renderOutline(b.left, b.top, b.width, b.height, b == selected ? 0xffffcf78 : 0x709faab5);
        }
        if (guideX >= 0)
        {
            g.fill(guideX, 0, guideX + 1, h, 0xff69ecdf);
        }
        if (guideY >= 0)
        {
            g.fill(0, guideY, w, guideY + 1, 0xff69ecdf);
        }
        if (textPanel != null)
        {
            return;
        }
        int x = panel(), gold = 0xffffce81;
        g.fill(x, 5, x + 132, 228, 0xf211151c);
        g.drawString(font, "布局编辑   " + Math.round(selected.scale * 100) + "%", x + 6, 11, gold, false);
        g.drawString(font, font.plainSubstrByWidth(selected.key, 120), x + 6, 26, -1, false);
        String[] rows = {(title() ? "Logo" : "图标") + "  " + (image().isEmpty() ? "无" : image()),
            "字体  " + (layout.theme.font.isEmpty() ? "默认" : layout.theme.font),
            "−   遮罩 " + Math.round(layout.theme.shade * 100) + "%    +", "重置当前位置", "重置全部位置",
            "保存            取消", layout.theme.snap ? "自动对齐  开 · Shift 暂停" : "自动对齐  关",
            TextPanel.tr("edit") + "   F4", "加载与开场   F6"};
        for (int i = 0; i < rows.length; i++)
        {
            int y = 43 + i * 17;
            g.fill(x + 3, y, x + 129, y + 15, 0xff28313b);
            g.drawString(
                font, font.plainSubstrByWidth(rows[i], 118), x + 8, y + 3, i == 5 || i >= 7 ? gold : -1, false);
        }
        g.drawString(font, "拖动 · 滚轮缩放 · Tab 换边", x + 6, 197, -1, false);
        g.drawString(font,
            failed              ? "保存失败，请查看日志"
            : layout.art.failed ? "素材读取失败"
                                : "Enter 保存 · Esc 取消",
            x + 6, 211, gold, false);
    }
}
