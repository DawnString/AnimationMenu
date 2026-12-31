package cn.dawnstring.animationmenu;

import cn.dawnstring.animationmenu.render.MenuShaders;
import cn.dawnstring.animationmenu.scene.Selection;
import cn.dawnstring.animationmenu.studio.Camera;
import cn.dawnstring.animationmenu.studio.Motion;
import cn.dawnstring.animationmenu.loading.IntroScreen;
import cn.dawnstring.animationmenu.loading.LoadingScreens;
import java.util.Map;
import net.minecraft.client.gui.screens.TitleScreen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;

@Mod(value = "animationmenu", dist = Dist.CLIENT)
public final class AnimationMenu
{
    public AnimationMenu(net.neoforged.bus.api.IEventBus bus)
    {
        bus.addListener(MenuShaders::register);
        Selection.register();
        NeoForge.EVENT_BUS.addListener(AnimationMenu::opening);
        NeoForge.EVENT_BUS.addListener(LoadingScreens::background);
        NeoForge.EVENT_BUS.addListener(LoadingScreens::closing);
        NeoForge.EVENT_BUS.addListener(IntroScreen::fadeMenu);
    }

    private static void opening(ScreenEvent.Opening event)
    {
        if (event.getNewScreen() != null && event.getNewScreen().getClass() == TitleScreen.class)
        {
            event.setNewScreen(IntroScreen.title());
        }
    }

    public record Config(String structure, int hoverMs, int travelMs, int clickMs, Map<String, Camera> cameras,
        Map<String, Motion.Binding> bindings)
    {
        public Config(String structure, int hoverMs, int travelMs, int clickMs, Map<String, Camera> cameras)
        {
            this(structure, hoverMs, travelMs, clickMs, cameras, null);
        }

        public Config
        {
            bindings = bindings == null ? new java.util.LinkedHashMap<>() : new java.util.LinkedHashMap<>(bindings);
            if (bindings.containsValue(null))
            {
                throw new IllegalArgumentException("Invalid binding");
            }
            if (!structure.matches("[a-zA-Z0-9_.-]+\\.nbt") || cameras.get("default") == null ||
                cameras.containsValue(null) || hoverMs < 0 || hoverMs > 2000 || travelMs < 1 || travelMs > 10000 ||
                clickMs < 1 || clickMs > 2000)
            {
                throw new IllegalArgumentException("Invalid scene.json");
            }
        }
    }
}
