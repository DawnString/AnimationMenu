package cn.dawnstring.animationmenu.render;

import com.google.gson.Gson;
import com.mojang.logging.LogUtils;
import java.nio.file.*;
import org.joml.Vector3f;

public final class Lighting
{
    String quality = "balanced";
    float[] sunDirection = {.65f, .8f, .38f};
    String sunColor = "#FFD6A1";
    float sunIntensity = 0.91f;
    String ambientColor = "#BBCFF9";
    float ambientIntensity = 0.53f;
    float shadowStrength = 0.8f;
    float aoStrength = 0.48f;
    String blockLightColor = "#FF993F";
    float blockLightIntensity = 1.15f;
    String fogColor = "#E0B89C";
    float fogDensity = 0.018f;
    float windStrength = 0.046f;
    float windSpeed = 1f;
    float bloomIntensity = 0.42f;
    float bloomThreshold = 0.69f;
    float bloomRadius = 1.6f;

    public static Lighting read(Path file)
    {
        try
        {
            Lighting l = new Gson().fromJson(Files.readString(file), Lighting.class);
            l.validate();
            return l;
        }
        catch (Exception e)
        {
            LogUtils.getLogger().warn("Invalid lighting.json, using balanced defaults", e);
            return new Lighting();
        }
    }

    static Vector3f rgb(String value)
    {
        if (!value.matches("#[0-9a-fA-F]{6}"))
        {
            throw new IllegalArgumentException(value);
        }
        int n = Integer.parseInt(value.substring(1), 16);
        return new Vector3f(n >> 16, n >> 8 & 255, n & 255).div(255f);
    }

    int steps()
    {
        return switch (quality)
        {
            case "low" -> 0;
            case "balanced" -> 24;
            case "high" -> 64;
            default -> throw new IllegalArgumentException("quality");
        };
    }

    private void validate()
    {
        steps();
        rgb(sunColor);
        rgb(ambientColor);
        rgb(blockLightColor);
        rgb(fogColor);
        if (sunDirection.length != 3 || !(sunDirection[1] > .001f))
        {
            throw new IllegalArgumentException("sunDirection");
        }
        for (float f : sunDirection)
        {
            if (!(Math.abs(f) <= 100))
            {
                throw new IllegalArgumentException("direction");
            }
        }
        for (float f : new float[] {
                 sunIntensity, ambientIntensity, blockLightIntensity, windSpeed, bloomIntensity, bloomRadius})
        {
            if (!(f >= 0 && f <= 8))
            {
                throw new IllegalArgumentException("intensity");
            }
        }
        for (float f : new float[] {shadowStrength, aoStrength, fogDensity, windStrength, bloomThreshold})
        {
            if (!(f >= 0 && f <= 1))
            {
                throw new IllegalArgumentException("strength");
            }
        }
    }
}
