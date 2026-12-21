package cn.dawnstring.animationmenu.ui;

import com.google.gson.Gson;
import com.mojang.logging.LogUtils;
import com.mojang.math.Axis;
import java.nio.file.*;
import java.util.*;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.PlainTextButton;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.network.chat.contents.TranslatableContents;

final class MenuLayout
{
    static final class Theme
    {
        boolean enabled = true, snap = true;
        String title = "ANIMATION MENU", accent = "#F2C780";
        String logo = "", font = "";
        Map<String, String> icons = new HashMap<>();
        Map<String, MenuEditor.Placement> positions = new HashMap<>();
        float shade = .92f;
        Map<String, String> labels = new HashMap<>();
        Map<String, Map<String, String>> translations = new HashMap<>();

        String raw(String key, String locale)
        {
            if (locale.isEmpty())
            {
                return key.equals("title") ? title : labels.getOrDefault(key, "");
            }
            return translations.getOrDefault(locale, Map.of()).getOrDefault(key, "");
        }

        String label(String key, String locale, String vanilla)
        {
            String value = raw(key, locale);
            if (value.isBlank())
            {
                value = raw(key, "");
            }
            return value.isBlank() ? vanilla : value;
        }

        void put(String key, String locale, String value)
        {
            if (locale.isEmpty() && key.equals("title"))
            {
                title = value.isBlank() ? "ANIMATION MENU" : value;
                return;
            }
            var values = locale.isEmpty() ? labels : translations.computeIfAbsent(locale, k -> new HashMap<>());
            if (value.isBlank())
            {
                values.remove(key);
            }
            else
            {
                values.put(key, value);
            }
            if (!locale.isEmpty() && values.isEmpty())
            {
                translations.remove(locale);
            }
        }
    }

    private record Item(Button button, String text, boolean primary, MenuEditor.Box box)
    {
    }

    private final List<Item> items = new ArrayList<>();
    private final Map<Button, Float> emphasis = new IdentityHashMap<>();
    final Font font;
    final String locale;
    private final Map<String, String> resolved = new HashMap<>();

    static String resolve(String value)
    {
        if (value.startsWith("@@"))
        {
            return value.substring(1);
        }
        if (value.startsWith("@") && net.minecraft.client.resources.language.I18n.exists(value.substring(1)))
        {
            return net.minecraft.client.resources.language.I18n.get(value.substring(1));
        }
        return value;
    }

    void updateLabels()
    {
        resolved.put("title", resolve(theme.label("title", locale, "ANIMATION MENU")));
        for (var item : items)
        {
            resolved.put(item.box.key, resolve(theme.label(item.box.key, locale, item.text)));
        }
    }

    String currentLabel(String key)
    {
        return resolved.getOrDefault(key, "");
    }

    private String display(String key, String vanilla)
    {
        String normal = resolved.get(key);
        return editor.textPanel == null ? normal : editor.textPanel.preview(key, vanilla, normal);
    }

    private final int width, height, left, span, accent;
    Theme theme;
    MenuArt art;
    final MenuEditor editor;
    private final Path root;
    private final MenuEditor.Box titleBox;
    private long last;

    static MenuLayout load(Path file, Font font, int width, int height, List<? extends GuiEventListener> children)
    {
        try
        {
            var t = new Gson().fromJson(Files.readString(file), Theme.class);
            if (!t.enabled)
            {
                return null;
            }
            if (t.translations == null ||
                t.translations.values().stream().anyMatch(m -> m == null || m.containsValue(null)) ||
                t.font == null || t.logo == null || t.icons == null || t.icons.containsValue(null) ||
                t.positions == null || t.title == null || t.labels == null || t.labels.containsValue(null) ||
                !t.accent.matches("#[0-9A-Fa-f]{6}") || !(t.shade >= 0 && t.shade <= 1))
            {
                throw new IllegalArgumentException("Invalid UI theme");
            }
            return new MenuLayout(file, t, font, width, height, children);
        }
        catch (Exception e)
        {
            LogUtils.getLogger().warn("Invalid ui.json, using default layout", e);
            return new MenuLayout(file, new Theme(), font, width, height, children);
        }
    }

    private MenuLayout(
        Path file, Theme t, Font font, int width, int height, List<? extends GuiEventListener> children)
    {
        this.font = font;
        locale = font == null ? "en_us"
                              : net.minecraft.client.Minecraft.getInstance().getLanguageManager().getSelected();
        this.width = width;
        this.height = height;
        theme = t;
        root = file.getParent();
        editor = new MenuEditor(this, file, width, height);
        accent = 0xff000000 | Integer.parseInt(t.accent.substring(1), 16);
        left = width / 14;
        span = Math.min(width * 43 / 100, height * 3 / 4);
        titleBox = new MenuEditor.Box("title", left, height / 10, span, height / 5);
        editor.boxes.add(titleBox);
        int row = height / 10, small = height / 14;
        int primary = 0;
        for (var child : children)
        {
            if (!(child instanceof Button b))
            {
                continue;
            }
            String key = b.getMessage().getContents() instanceof TranslatableContents tr ? tr.getKey() : "";
            String label = b.getMessage().getString();
            int slot = switch (key)
            {
                case "menu.options" -> 0;
                case "fml.menu.mods" -> 1;
                case "options.language" -> 2;
                case "options.accessibility" -> 3;
                case "menu.quit" -> 4;
                default -> -1;
            };
            boolean main = slot < 0 && !(b instanceof PlainTextButton);
            if (main)
            {
                b.setPosition(left - 8, height * 36 / 100 + primary++ * row);
                b.setSize(span, row);
            }
            else if (slot >= 0)
            {
                b.setPosition(left - 4 + slot % 2 * (span / 2), height * 72 / 100 + slot / 2 * small);
                b.setSize(span / 2 - 2, small);
            }
            else
            {
                int w = Math.min(width / 2 - 8, font.width(label) + 6);
                b.setPosition(width - w - 5, height - 16);
                b.setSize(w, 14);
            }
            var box = new MenuEditor.Box(
                key.isEmpty() ? "credits" : key, b.getX(), b.getY(), b.getWidth(), b.getHeight());
            editor.boxes.add(box);
            items.add(new Item(b, label, main, box));
        }
        refresh();
    }

    void place()
    {
        for (var box : editor.boxes)
        {
            box.apply(theme.positions.get(box.key), width, height);
        }
        for (var item : items)
        {
            var box = item.box;
            item.button.setPosition(box.left, box.top);
            item.button.setSize(box.width, box.height);
        }
    }

    void refresh()
    {
        if (art != null)
        {
            art.close();
        }
        art = new MenuArt(root, theme.font);
        updateLabels();
        place();
    }

    private float measure(String label)
    {
        var p = art.label(label);
        return p == null ? font.width(label) : 8f * p.w() / p.h();
    }

    private void text(GuiGraphics g, String label, float x, float center, float scale, int color)
    {
        var p = art.label(label);
        if (p != null)
        {
            p.draw(g, Math.round(x), Math.round(center - 4 * scale),
                Math.max(1, Math.round(scale * measure(label))), Math.max(1, Math.round(8 * scale)), color);
            return;
        }
        g.pose().pushPose();
        g.pose().translate(x, center - 4 * scale, 0);
        g.pose().scale(scale, scale, 1);
        g.drawString(font, label, 0, 0, color, false);
        g.pose().popPose();
    }

    private void diamond(GuiGraphics g, int x, int y, int color)
    {
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().mulPose(Axis.ZP.rotationDegrees(45));
        g.fill(-2, -2, 2, 2, color);
        g.pose().popPose();
    }

    void render(GuiGraphics g, Button focus, long now)
    {
        float step = Math.clamp((now - last) / 145f, 0f, 1f);
        last = now;
        g.pose().pushPose();
        g.pose().translate(0, height, 0);
        g.pose().mulPose(Axis.ZP.rotationDegrees(-90));
        int shade = (int)(theme.shade * 255) << 24 | 0x080b10;
        g.fillGradient(0, 0, height, left + span / 2, shade, (int)(theme.shade * 207) << 24 | 0x080b10);
        g.fillGradient(
            0, left + span / 2, height, left + span * 3 / 2, (int)(theme.shade * 207) << 24 | 0x080b10, 0x00080b10);
        g.pose().popPose();

        var logo = art.png(theme.logo);
        if (logo != null)
        {
            float fit = Math.min(titleBox.width / (float)logo.w(), titleBox.height / (float)logo.h());
            int h = Math.max(1, Math.round(logo.h() * fit));
            logo.draw(g, titleBox.left, titleBox.top + (titleBox.height - h) / 2,
                Math.max(1, Math.round(logo.w() * fit)), h, -1);
        }
        else
        {
            drawTitle(g);
        }
        g.fill(left, height * 69 / 100, left + span - 12, height * 69 / 100 + 1, 0x48ffefd6);

        for (var item : items)
        {
            Button b = item.button;
            if (!b.visible)
            {
                continue;
            }
            float a = Math.clamp(emphasis.getOrDefault(b, 0f) + (focus == b ? step : -step), 0f, 1f);
            emphasis.put(b, a);
            boolean credit = b instanceof PlainTextButton;
            int x = b.getX() + (item.primary ? 8 : credit ? 0 : 4);
            int cy = b.getY() + b.getHeight() / 2;
            float normal = (float)item.box.scale * (item.primary ? height / 205f : Math.min(1.25f, height / 260f));
            int color = !b.active ? 0xff999999 : focus == b ? accent : item.primary ? 0xfffaf4e9 : 0xffddd8cd;
            if (item.primary && a > .02f)
            {
                diamond(g, x - 5, cy, ((int)(a * 255) << 24) | (accent & 0xffffff));
            }
            x += Math.round(item.primary ? 7 * a : 0);
            var icon = art.png(theme.icons.get(item.box.key));
            if (icon != null)
            {
                int d = Math.min(b.getWidth() / 4, Math.round(b.getHeight() * .62f));
                float fit = (float)d / Math.max(icon.w(), icon.h());
                int iw = Math.max(1, Math.round(icon.w() * fit)), ih = Math.max(1, Math.round(icon.h() * fit));
                icon.draw(g, x + (d - iw) / 2, cy - ih / 2, iw, ih, -1);
                x += d + 3;
            }
            String text = display(item.box.key, item.text);
            float size =
                Math.min(normal * (1 + .11f * a), Math.max(1, b.getRight() - x - 2) / Math.max(1, measure(text)));
            text(g, text, x, cy, size, color);
        }
        if (editor.active())
        {
            editor.render(g, font);
        }
    }

    private void drawTitle(GuiGraphics g)
    {
        g.pose().pushPose();
        g.pose().translate(titleBox.left, titleBox.top, 0);
        g.pose().scale(titleBox.width / (float)span, titleBox.height / (float)(height / 5), 1);
        g.pose().translate(-left, -height / 10, 0);
        int y = height / 5;
        // A small stepped ridge and rising sun above the wordmark.
        g.pose().pushPose();
        g.pose().translate(left, y - height * .062f, 0);
        float unit = height / 300f;
        g.pose().scale(unit, unit, 1);
        for (int i = 0; i < 19; i++)
        {
            int ridge = Math.min(Math.abs(i - 6) - 6, Math.abs(i - 13) - 5);
            g.fill(i, ridge - 1, i + 1, ridge, accent);
        }
        diamond(g, 15, -10, accent);
        g.pose().popPose();
        String title = display("title", "ANIMATION MENU");
        float scale = Math.min(height / 130f, (float)span / Math.max(1, measure(title)));
        text(g, title, left, y, scale, 0xfffff3dc);
        int line = y + height / 13;
        g.fill(left, line, left + span / 3, line + 1, accent);
        diamond(g, left + span / 3 + 6, line, accent);
        g.pose().popPose();
    }
}
