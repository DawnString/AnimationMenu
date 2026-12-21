package cn.dawnstring.animationmenu.ui;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import static org.lwjgl.glfw.GLFW.*;

final class TextPanel
{
    private final MenuEditor editor;
    private final Font font;
    private final EditBox input;
    private final MenuLayout layout;
    private final List<String> locales;
    private final Map<String, String> draft = new HashMap<>();
    private final String key;
    private int x, index, first, mx, my;
    private boolean picking;

    static String tr(String id)
    {
        return Component.translatable("animationmenu.text." + id).getString();
    }
    TextPanel(MenuEditor editor, MenuLayout layout, String key, int x, TextPanel previous)
    {
        this.editor = editor;
        this.layout = layout;
        this.key = key;
        this.x = x;
        font = layout.font;
        var languages = new LinkedHashSet<String>();
        languages.add(layout.locale);
        languages.add("");
        languages.addAll(layout.theme.translations.keySet());
        languages.addAll(List.of("zh_cn", "en_us", "zh_tw", "ja_jp", "ko_kr"));
        languages.addAll(Minecraft.getInstance().getLanguageManager().getLanguages().keySet());
        locales = List.copyOf(languages);
        input = new EditBox(font, x + 7, 75, 144, 19, Component.literal(tr("edit")));
        input.setMaxLength(256);
        if (previous != null)
        {
            draft.putAll(previous.draft);
            index = Math.max(0, locales.indexOf(previous.locale()));
        }
        load();
        input.setResponder(value -> draft.put(locale(), value));
    }

    private String locale()
    {
        return locales.get(index);
    }

    private void load()
    {
        String value = draft.getOrDefault(locale(), layout.theme.raw(key, locale()));
        input.setMaxLength(Math.max(256, value.length()));
        input.setValue(value);
        input.setHint(Component.literal(layout.currentLabel(key)));
        input.setFocused(true);
        input.setHighlightPos(0);
    }

    String preview(String id, String vanilla, String normal)
    {
        if (!key.equals(id))
        {
            return normal;
        }
        String value = input.getValue();
        if (value.isBlank() && !locale().isEmpty())
        {
            value = draft.getOrDefault("", layout.theme.raw(key, ""));
        }
        return MenuLayout.resolve(value.isBlank() ? vanilla : value);
    }

    private void done(boolean apply)
    {
        if (apply)
        {
            draft.forEach((locale, value) -> layout.theme.put(key, locale, value));
            layout.updateLabels();
        }
        editor.textPanel = null;
    }

    void key(int code, int scan, int mods)
    {
        if (code == GLFW_KEY_ESCAPE || code == GLFW_KEY_F8)
        {
            if (picking)
            {
                picking = false;
            }
            else
            {
                done(false);
            }
        }
        else if (code == GLFW_KEY_ENTER || code == GLFW_KEY_KP_ENTER)
        {
            if (!picking)
            {
                done(true);
            }
        }
        else if (!picking)
        {
            input.keyPressed(code, scan, mods);
        }
    }

    void type(char c, int mods)
    {
        if (!picking)
        {
            input.charTyped(c, mods);
        }
    }

    void scroll(double amount)
    {
        if (picking)
        {
            first = Math.clamp(first - (int)Math.signum(amount) * 3, 0, Math.max(0, locales.size() - 8));
        }
    }

    private String name(int n)
    {
        String id = locales.get(n);
        if (id.isEmpty())
        {
            return tr("common");
        }
        var lang = Minecraft.getInstance().getLanguageManager().getLanguage(id);
        return id + (lang == null ? "" : "  " + lang.name());
    }

    void click(double px, double py)
    {
        if (px < x || px >= x + 158)
        {
            return;
        }
        if (picking)
        {
            if (py >= 43 && py < 171)
            {
                int i = first + (int)(py - 43) / 16;
                if (i < locales.size())
                {
                    index = i;
                    load();
                }
            }
            else if (py >= 174 && py < 191)
            {
                first = Math.clamp(first + (px < x + 79 ? -8 : 8), 0, Math.max(0, locales.size() - 8));
                return;
            }
            picking = false;
        }
        else if (py >= 43 && py < 61)
        {
            first = Math.clamp(index - 2, 0, Math.max(0, locales.size() - 8));
            picking = true;
        }
        else if (py >= 101 && py < 118)
        {
            input.setValue("");
        }
        else if (py >= 160 && py < 179)
        {
            done(px < x + 79);
        }
        else
        {
            input.mouseClicked(px, py, 0);
            input.setFocused(true);
        }
    }

    private void row(GuiGraphics g, int left, int y, int width, String text, boolean accent)
    {
        int l = x + left;
        boolean hot = mx >= l && mx < l + width && my >= y && my < y + 16;
        g.fill(l, y, l + width, y + 15, hot ? 0xff425466 : 0xff28313b);
        g.drawString(font, font.plainSubstrByWidth(text, width - 7), l + 4, y + 3, accent ? 0xffffce81 : -1, false);
    }

    void render(GuiGraphics g, int mouseX, int mouseY, float delta)
    {
        mx = mouseX;
        my = mouseY;
        g.fill(x, 5, x + 158, 208, 0xfa11151c);
        g.drawString(font, tr("edit"), x + 6, 11, 0xffffce81, false);
        g.drawString(font, font.plainSubstrByWidth(key, 146), x + 6, 27, -1, false);
        if (picking)
        {
            for (int i = 0; i < 8 && first + i < locales.size(); i++)
            {
                row(g, 5, 43 + i * 16, 148, name(first + i), index == first + i);
            }
            row(g, 5, 174, 73, "<", false);
            row(g, 80, 174, 73, ">", false);
            g.drawString(font, tr("pick"), x + 6, 194, -1, false);
            return;
        }
        row(g, 5, 43, 148, "> " + name(index), true);
        g.drawString(font, tr("value"), x + 6, 63, 0xffcfdae3, false);
        input.render(g, mx, my, delta);
        row(g, 5, 101, 148, tr("reset"), false);
        g.drawString(font, tr("fallback"), x + 6, 123, -1, false);
        g.drawString(font, key.equals("title") && !layout.theme.logo.isBlank() ? tr("logo") : tr("resource"), x + 6,
            139, 0xffcfdae3, false);
        row(g, 5, 160, 73, tr("apply"), true);
        row(g, 80, 160, 73, tr("cancel"), false);
        g.drawString(font, tr("save"), x + 6, 188, 0xffffce81, false);
    }
}
