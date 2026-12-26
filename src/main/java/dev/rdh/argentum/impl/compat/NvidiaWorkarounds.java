package dev.rdh.argentum.impl.compat;

import org.lwjgl.opengl.ARBDebugOutput;
import org.lwjgl.opengl.GL11;
import org.lwjgl.system.JNI;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.system.Platform;
import org.lwjgl.system.linux.LinuxLibrary;

import dev.rdh.argentum.impl.Argentum;

import java.nio.file.Files;
import java.nio.file.Path;

public final class NvidiaWorkarounds {
    private static final boolean ENABLED = Boolean.parseBoolean(System.getProperty("argentum.nvidiaWorkarounds", "true"));

    private NvidiaWorkarounds() {
    }

    public static void beforeContext() {
        if (!ENABLED || Platform.get() != Platform.LINUX || !Files.exists(Path.of("/proc/driver/nvidia/version"))) {
            return;
        }

        try {
            Argentum.LOGGER.warn("Applying workaround: setting __GL_THREADED_OPTIMIZATIONS=0 for the NVIDIA driver");
            setLinuxEnvironmentVariable("__GL_THREADED_OPTIMIZATIONS", "0");
        } catch (Throwable t) {
            Argentum.LOGGER.error("Failed to apply the NVIDIA driver workaround; expect frame time spikes or crashes on this driver", t);
        }
    }

    public static void afterContext() {
        if (!ENABLED || Platform.get() != Platform.WINDOWS || !GL11.glGetString(GL11.GL_VENDOR).contains("NVIDIA")) {
            return;
        }

        Argentum.LOGGER.warn("Applying workaround: enabling GL_DEBUG_OUTPUT_SYNCHRONOUS so the NVIDIA driver does not enable Threaded Optimization");
        // https://github.com/godotengine/godot/issues/33969#issuecomment-917846774
        GL11.glEnable(ARBDebugOutput.GL_DEBUG_OUTPUT_SYNCHRONOUS_ARB);
    }

    private static void setLinuxEnvironmentVariable(String name, String value) {
        long pfnSetenv = new LinuxLibrary("libc.so.6").getFunctionAddress("setenv");

        try (MemoryStack stack = MemoryStack.stackPush()) {
            if (JNI.invokePPI(MemoryUtil.memAddress(stack.UTF8(name)), MemoryUtil.memAddress(stack.UTF8(value)), 1, pfnSetenv) != 0) {
                throw new IllegalStateException("setenv failed for " + name);
            }
        }
    }
}
