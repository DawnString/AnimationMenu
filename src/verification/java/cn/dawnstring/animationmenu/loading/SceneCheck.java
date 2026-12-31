package cn.dawnstring.animationmenu.loading;

import cn.dawnstring.animationmenu.AnimationMenu;
import cn.dawnstring.animationmenu.scene.Projects;
import java.nio.file.Files;
import java.nio.file.Path;

public final class SceneCheck
{
    public static void main(String[] args) throws Exception
    {
        Path assets = Path.of("resources/main/assets/animationmenu");
        var scene = Projects.JSON.fromJson(Files.readString(assets.resolve("scene.json")), AnimationMenu.Config.class);
        if (!Files.isRegularFile(assets.resolve(scene.structure()))) throw new AssertionError("Missing scene");

        Path root = Files.createTempDirectory(Path.of("."), "loading-test-");
        Path file = root.resolve("loading.json");
        var defaults = LoadingConfig.read(file);
        if (!Files.exists(file) || defaults.video || defaults.resolve(root, defaults.world) != null)
            throw new AssertionError("Defaults must preserve the original loading screen");

        Path image = Files.createFile(root.resolve("lake.png"));
        Files.writeString(file, """
            {"startup":"lake.png","server":"","dimension":"../outside.png"}
            """);
        var config = LoadingConfig.read(file);
        if (!image.toRealPath().equals(config.resolve(root, config.world)) ||
            config.resolve(root, config.server) != null || config.resolve(root, "../resources/main/icon.png") != null ||
            config.resolve(root, config.dimension) != null)
            throw new AssertionError("Unexpected background selection");
        var draft = config.copy();
        draft.world = "";
        draft.particles = false;
        if (!config.particles || !LoadingConfig.read(file).world.equals("@startup"))
            throw new AssertionError("Editing must not mutate live or saved settings");
        draft.save(file);
        var saved = LoadingConfig.read(file);
        if (saved.particles || !saved.world.isEmpty() || !"lake.png".equals(saved.startup))
            throw new AssertionError("Saved settings did not round trip");
        Files.writeString(file, "invalid {");
        var errors = new java.util.ArrayList<Exception>();
        var fallback = LoadingConfig.read(file, errors::add);
        if (errors.size() != 1 || !(errors.getFirst() instanceof com.google.gson.JsonSyntaxException))
            throw new AssertionError("Expected one JSON syntax error, got " + errors);
        if (fallback.video || !Files.readString(file).equals("invalid {"))
            throw new AssertionError("Invalid settings must be preserved");
        Files.delete(image);
        Files.delete(file);
        Files.delete(root);
    }
}
