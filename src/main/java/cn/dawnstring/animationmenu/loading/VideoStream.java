package cn.dawnstring.animationmenu.loading;

import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.Channels;
import java.nio.file.Path;
import java.nio.file.Files;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;

// One pending frame. The decoder never waits on the render thread or touches OpenGL.
final class VideoStream implements AutoCloseable
{
    static final int WIDTH = 960, HEIGHT = 540;
    private final ArrayBlockingQueue<ByteBuffer> free = new ArrayBlockingQueue<>(2);
    private final ArrayBlockingQueue<ByteBuffer> ready = new ArrayBlockingQueue<>(1);
    private final Thread worker;
    private volatile Process process;
    private volatile boolean closed;
    private volatile boolean ended;
    private long lastFrame = System.nanoTime();

    VideoStream(Path path, boolean loop)
    {
        worker = Thread.ofPlatform().daemon().name("AnimationMenu video").start(() -> decode(path, loop));
    }

    private void decode(Path path, boolean loop)
    {
        try
        {
            ProcessBuilder builder = new ProcessBuilder(executable(), "-nostdin", "-loglevel", "error",
                "-protocol_whitelist", "file", "-f", "mov", "-stream_loop", loop ? "-1" : "0",
                "-i", path.toString(), "-an", "-sn", "-dn", "-vf",
                "fps=24,scale=960:540:force_original_aspect_ratio=increase,crop=960:540",
                "-pix_fmt", "rgba", "-f", "rawvideo", "pipe:1");
            process = builder.redirectError(ProcessBuilder.Redirect.DISCARD).start();
            if (closed) return;
            for (int i = 0; i < 2; i++) free.add(ByteBuffer.allocateDirect(WIDTH * HEIGHT * 4));
            try (var channel = Channels.newChannel(process.getInputStream()))
            {
                while (!closed)
                {
                    var frame = free.take().clear();
                    while (frame.hasRemaining())
                    {
                        if (channel.read(frame) < 0)
                        {
                            if (process.waitFor() != 0) throw new IOException("FFmpeg failed");
                            return;
                        }
                    }
                    ready.put(frame.flip());
                }
            }
        }
        catch (InterruptedException ignored)
        {
            Thread.currentThread().interrupt();
        }
        catch (IOException | RuntimeException e)
        {
            if (!closed) LogUtils.getLogger().warn("Cannot play {}", path, e);
        }
        finally
        {
            ended = true;
            if (process != null) process.destroyForcibly();
        }
    }

    // Avoid picking up an executable placed in the game directory by a modpack.
    private static String executable() throws IOException
    {
        String binary = java.io.File.separatorChar == '\\' ? "ffmpeg.exe" : "ffmpeg";
        String path = System.getenv("PATH");
        for (String dir : (path == null ? "" : path).split(java.io.File.pathSeparator))
        {
            if (dir.isBlank()) continue;
            Path file = Path.of(dir, binary);
            if (file.isAbsolute() && Files.isRegularFile(file) && Files.isExecutable(file))
                return file.toString();
        }
        throw new IOException("FFmpeg not found in PATH");
    }

    ByteBuffer poll()
    {
        long now = System.nanoTime();
        if (now - lastFrame < 1_000_000_000L / 24) return null;
        var frame = ready.poll();
        if (frame != null) lastFrame = Math.max(now - 20_000_000L, lastFrame + 1_000_000_000L / 24);
        return frame;
    }

    void recycle(ByteBuffer frame)
    {
        free.add(frame);
    }

    boolean finished()
    {
        return ended && ready.isEmpty() || System.nanoTime() - lastFrame > TimeUnit.SECONDS.toNanos(5);
    }

    public void close()
    {
        closed = true;
        worker.interrupt();
        if (process != null) process.destroyForcibly();
    }
}
