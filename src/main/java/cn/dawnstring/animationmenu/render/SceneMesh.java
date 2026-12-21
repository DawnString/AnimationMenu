package cn.dawnstring.animationmenu.render;

import cn.dawnstring.animationmenu.studio.Camera;
import cn.dawnstring.animationmenu.studio.CameraDraft;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import java.io.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3f;

public final class SceneMesh implements AutoCloseable
{
    private final VertexBuffer buffer;
    private final Lighting cfg;
    private final MenuShaders effects = new MenuShaders();
    private final Vector3f fog;
    private final boolean custom;

    private static BlockPos position(ListTag xyz) throws IOException
    {
        if (xyz.size() != 3)
        {
            throw new IOException("Expected three coordinates");
        }
        return new BlockPos(xyz.getInt(0), xyz.getInt(1), xyz.getInt(2));
    }

    public SceneMesh(InputStream input, Lighting cfg) throws IOException
    {
        this.cfg = cfg;
        custom = MenuShaders.lit != null;
        fog = Lighting.rgb(cfg.fogColor);
        var root = NbtIo.readCompressed(input, NbtAccounter.create(96L << 20));
        var palette = new ArrayList<BlockState>();
        for (Tag entry : root.getList("palette", Tag.TAG_COMPOUND))
        {
            palette.add(NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), (CompoundTag)entry));
        }
        var blocks = new LinkedHashMap<BlockPos, BlockState>();
        var entries = root.getList("blocks", Tag.TAG_COMPOUND);
        if (entries.size() > 120000)
        {
            throw new IOException("Structure too large");
        }
        for (Tag entry : entries)
        {
            var block = (CompoundTag)entry;
            var state = palette.get(block.getInt("state"));
            if (state.getRenderShape() == RenderShape.MODEL)
            {
                blocks.put(position(block.getList("pos", Tag.TAG_INT)), state);
            }
        }
        var bake = new LightBake(position(root.getList("size", Tag.TAG_INT)), cfg);
        blocks.forEach(
            (pos, state)
                -> bake.put(pos,
                    state.is(BlockTags.LEAVES) ||
                        state.canOcclude() && state.isCollisionShapeFullBlock(
                                                  net.minecraft.world.level.EmptyBlockGetter.INSTANCE, pos),
                    state.getLightEmission()));
        bake.spread();
        try (var bytes = new ByteBufferBuilder(1 << 20))
        {
            var builder = new BufferBuilder(bytes, VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            var renderer = Minecraft.getInstance().getBlockRenderer();
            var random = RandomSource.create();
            int count = 0;
            for (var entry : blocks.entrySet())
            {
                var pos = entry.getKey();
                var state = entry.getValue();
                boolean leaves = state.is(BlockTags.LEAVES);
                boolean plant = state.is(BlockTags.FLOWERS) ||
                                state.is(net.minecraft.world.level.block.Blocks.SHORT_GRASS) ||
                                state.is(net.minecraft.world.level.block.Blocks.FERN);
                var model = renderer.getBlockModel(state);
                for (int i = 0; i <= 6; i++)
                {
                    Direction side = i == 6 ? null : Direction.from3DDataValue(i);
                    if (side != null)
                    {
                        var neighbor = blocks.get(pos.relative(side));
                        if (neighbor != null && neighbor.canOcclude() &&
                            neighbor.isCollisionShapeFullBlock(
                                net.minecraft.world.level.EmptyBlockGetter.INSTANCE, pos.relative(side)))
                        {
                            continue;
                        }
                    }
                    random.setSeed(state.getSeed(pos));
                    for (var quad : model.getQuads(state, side, random))
                    {
                        if (++count > 500000)
                        {
                            throw new IOException("Mesh too large");
                        }
                        bake.begin(pos, quad.getDirection());
                        int tint = quad.isTinted() ? Minecraft.getInstance().getBlockColors().getColor(
                                                         state, null, null, quad.getTintIndex())
                                                   : -1;
                        int[] data = quad.getVertices();
                        for (int j = 0; j < 4; j++)
                        {
                            int k = j * (data.length / 4);
                            float x = Float.intBitsToFloat(data[k]), y = Float.intBitsToFloat(data[k + 1]),
                                  z = Float.intBitsToFloat(data[k + 2]);
                            int wind = leaves ? 128 : plant && y > .1f ? 255 : 0;
                            int color = custom ? bake.color(x, y, z, tint, wind) : tint | 0xff000000;
                            builder.addVertex(pos.getX() + x, pos.getY() + y, pos.getZ() + z)
                                .setUv(Float.intBitsToFloat(data[k + 4]), Float.intBitsToFloat(data[k + 5]))
                                .setColor(color);
                        }
                    }
                }
            }
            if (count == 0)
            {
                throw new IOException("No model faces");
            }
            buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
            try
            {
                buffer.bind();
                buffer.upload(builder.buildOrThrow());
            }
            catch (RuntimeException e)
            {
                buffer.close();
                throw e;
            }
            finally
            {
                VertexBuffer.unbind();
            }
        }
    }

    public void draw(Camera c, float aspect, float drift)
    {
        var view = CameraDraft.view(c, drift);
        var projection = CameraDraft.projection(c, aspect);
        RenderSystem.clear(256, Minecraft.ON_OSX);
        RenderSystem.enableDepthTest();
        RenderSystem.setShaderColor(1, 1, 1, 1);
        RenderSystem.setShaderTexture(0, TextureAtlas.LOCATION_BLOCKS);
        try
        {
            buffer.bind();
            if (custom && MenuShaders.lit != null)
            {
                var shader = MenuShaders.lit;
                float phase = (float)((net.minecraft.Util.getMillis() * .001 * cfg.windSpeed) % (Math.PI * 2));
                shader.safeGetUniform("Wind").set(phase, cfg.windStrength, 0f, 0f);
                shader.safeGetUniform("Mist").set(fog.x, fog.y, fog.z, cfg.fogDensity);
                buffer.drawWithShader(view, projection, shader);
            }
            else
            {
                buffer.drawWithShader(view, projection, GameRenderer.getPositionTexColorShader());
            }
        }
        finally
        {
            VertexBuffer.unbind();
            RenderSystem.clear(256, Minecraft.ON_OSX);
            RenderSystem.disableDepthTest();
        }
        if (custom)
        {
            effects.composite(cfg);
        }
    }

    public void close()
    {
        effects.close();
        buffer.close();
    }
}
