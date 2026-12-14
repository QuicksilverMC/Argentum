package dev.rdh.argentum.impl.compat;

import org.lwjgl.system.JNI;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.system.Platform;
import org.lwjgl.system.Pointer;
import org.lwjgl.system.linux.LinuxLibrary;
import org.lwjgl.system.windows.DISPLAY_DEVICE;
import org.lwjgl.system.windows.Kernel32;
import org.lwjgl.system.windows.User32;
import org.lwjgl.system.windows.WindowsLibrary;

import dev.rdh.argentum.impl.Argentum;

import java.nio.BufferOverflowException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.CharBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.regex.Pattern;

public final class NvidiaWorkarounds {
    private static final String WINDOWS_COMMAND_LINE = "dev.rdh.argentum";
    private static final Pattern NVIDIA_OPENGL_ICD = Pattern.compile("nvoglv(32|64)(\\.dll)?", Pattern.CASE_INSENSITIVE);

    private static final int MAX_ENUM_ADAPTERS = 16;
    private static final int ADAPTER_INFO_SIZE = 20;
    private static final int KMTQAITYPE_UMOPENGLINFO = 2;
    private static final int MAX_PATH = 260;
    private static final int OPENGL_INFO_SIZE = MAX_PATH * Character.BYTES + 2 * Integer.BYTES;

    private static String originalCommandLine;
    private static ByteBuffer commandLineBuffer;

    private NvidiaWorkarounds() {
    }

    public static void install() {
        if (!Boolean.parseBoolean(System.getProperty("argentum.nvidiaWorkarounds", "true"))) {
            return;
        }

        try {
            switch (Platform.get()) {
                case WINDOWS -> {
                    if (hasNvidiaAdapterWindows()) {
                        Argentum.LOGGER.warn("Applying workaround: hiding Minecraft from the NVIDIA driver so it does not enable Threaded Optimization");
                        setWindowsCommandLine(WINDOWS_COMMAND_LINE);
                        setWindowsEnvironmentVariable("SHIM_MCCOMPAT", "0x800000001");
                    }
                }
                case LINUX -> {
                    if (Files.exists(Path.of("/proc/driver/nvidia/version"))) {
                        Argentum.LOGGER.warn("Applying workaround: setting __GL_THREADED_OPTIMIZATIONS=0 for the NVIDIA driver");
                        setLinuxEnvironmentVariable("__GL_THREADED_OPTIMIZATIONS", "0");
                    }
                }
                default -> {}
            }
        } catch (Throwable t) {
            Argentum.LOGGER.error("Failed to apply the NVIDIA driver workaround; expect frame time spikes or crashes on this driver", t);
        }
    }

    public static void uninstall() {
        if (commandLineBuffer == null) {
            return;
        }

        MemoryUtil.memUTF16(originalCommandLine, true, commandLineBuffer);
        originalCommandLine = null;
        commandLineBuffer = null;
    }

    private static boolean hasNvidiaAdapterWindows() {
        if (hasNvidiaDisplayDevice()) {
            return true;
        }

        try {
            String icd = findNvidiaOpenGlDriver();
            if (icd != null) {
                Argentum.LOGGER.info("Found NVIDIA OpenGL driver {} on an adapter without a display", icd);
                return true;
            }
        } catch (Throwable t) {
            Argentum.LOGGER.warn("Failed to query graphics adapters for an NVIDIA OpenGL driver", t);
        }

        return false;
    }

    private static boolean hasNvidiaDisplayDevice() {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            DISPLAY_DEVICE device = DISPLAY_DEVICE.calloc(stack).cb(DISPLAY_DEVICE.SIZEOF);

            for (int i = 0; User32.nEnumDisplayDevices(0L, i, device.address(), 0) != 0; i++) {
                if (device.DeviceIDString().toUpperCase(Locale.ROOT).contains("VEN_10DE")
                        || device.DeviceStringString().toUpperCase(Locale.ROOT).contains("NVIDIA")) {
                    return true;
                }
            }
        }

        return false;
    }

    private static String findNvidiaOpenGlDriver() {
        try (WindowsLibrary gdi32 = new WindowsLibrary("gdi32"); MemoryStack stack = MemoryStack.stackPush()) {
            long enumAdapters = gdi32.getFunctionAddress("D3DKMTEnumAdapters");
            long queryAdapterInfo = gdi32.getFunctionAddress("D3DKMTQueryAdapterInfo");
            long closeAdapter = gdi32.getFunctionAddress("D3DKMTCloseAdapter");
            if (enumAdapters == MemoryUtil.NULL || queryAdapterInfo == MemoryUtil.NULL || closeAdapter == MemoryUtil.NULL) {
                return null;
            }

            long adapters = stack.ncalloc(Integer.BYTES, 1, Integer.BYTES + MAX_ENUM_ADAPTERS * ADAPTER_INFO_SIZE);
            checkStatus("D3DKMTEnumAdapters", JNI.invokePI(adapters, enumAdapters));

            int count = Math.min(MemoryUtil.memGetInt(adapters), MAX_ENUM_ADAPTERS);
            String found = null;
            for (int i = 0; i < count; i++) {
                int adapter = MemoryUtil.memGetInt(adapters + Integer.BYTES + (long) i * ADAPTER_INFO_SIZE);
                try {
                    if (found == null) {
                        String icd = queryOpenGlDriver(stack, queryAdapterInfo, adapter);
                        if (isNvidiaOpenGlDriver(icd)) {
                            found = icd;
                        }
                    }
                } finally {
                    long close = stack.ncalloc(Integer.BYTES, 1, Integer.BYTES);
                    MemoryUtil.memPutInt(close, adapter);
                    JNI.invokePI(close, closeAdapter);
                }
            }

            return found;
        }
    }

    private static String queryOpenGlDriver(MemoryStack stack, long queryAdapterInfo, int adapter) {
        long info = stack.ncalloc(Short.BYTES, 1, OPENGL_INFO_SIZE);

        int pointerOffset = 2 * Integer.BYTES;
        int sizeOffset = pointerOffset + Pointer.POINTER_SIZE;
        long query = stack.ncalloc(Pointer.POINTER_SIZE, 1, sizeOffset + Pointer.POINTER_SIZE);
        MemoryUtil.memPutInt(query, adapter);
        MemoryUtil.memPutInt(query + Integer.BYTES, KMTQAITYPE_UMOPENGLINFO);
        MemoryUtil.memPutAddress(query + pointerOffset, info);
        MemoryUtil.memPutInt(query + sizeOffset, OPENGL_INFO_SIZE);

        if (JNI.invokePI(query, queryAdapterInfo) != 0) {
            return null;
        }

        return readWideString(MemoryUtil.memByteBuffer(info, MAX_PATH * Character.BYTES));
    }

    static String readWideString(ByteBuffer buffer) {
        CharBuffer chars = buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN).asCharBuffer();
        int length = 0;
        while (length < chars.limit() && chars.get(length) != 0) {
            length++;
        }
        return chars.limit(length).toString();
    }

    static boolean isNvidiaOpenGlDriver(String path) {
        if (path == null) {
            return false;
        }
        String fileName = path.substring(Math.max(path.lastIndexOf('\\'), path.lastIndexOf('/')) + 1);
        return NVIDIA_OPENGL_ICD.matcher(fileName).matches();
    }

    private static void checkStatus(String function, int status) {
        if (status != 0) {
            throw new IllegalStateException(function + " failed with NTSTATUS 0x" + Integer.toHexString(status));
        }
    }

    private static void setWindowsCommandLine(String replacement) {
        if (commandLineBuffer != null) {
            throw new IllegalStateException("Command line is already modified");
        }

        long pfnGetCommandLineW = Kernel32.getLibrary().getFunctionAddress("GetCommandLineW");

        long pCommandLine = JNI.invokeP(pfnGetCommandLineW);
        String commandLine = MemoryUtil.memUTF16(pCommandLine);
        int commandLineLength = MemoryUtil.memLengthUTF16(commandLine, true);

        if (MemoryUtil.memLengthUTF16(replacement, true) > commandLineLength) {
            throw new BufferOverflowException();
        }

        ByteBuffer buffer = MemoryUtil.memByteBuffer(pCommandLine, commandLineLength);
        MemoryUtil.memUTF16(replacement, true, buffer);

        if (!replacement.equals(MemoryUtil.memUTF16(pCommandLine))) {
            throw new IllegalStateException("Sanity check failed, the command line did not change");
        }

        originalCommandLine = commandLine;
        commandLineBuffer = buffer;
    }

    private static void setWindowsEnvironmentVariable(String name, String value) {
        long pfnSetEnvironmentVariableW = Kernel32.getLibrary().getFunctionAddress("SetEnvironmentVariableW");

        try (MemoryStack stack = MemoryStack.stackPush()) {
            if (JNI.invokePPI(MemoryUtil.memAddress(stack.UTF16(name)), MemoryUtil.memAddress(stack.UTF16(value)), pfnSetEnvironmentVariableW) == 0) {
                throw new IllegalStateException("SetEnvironmentVariableW failed for " + name);
            }
        }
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
