package dev.rdh.cera.modules.shaders;

public final class OldLightingControl {
    private OldLightingControl() {}

    public static int normalize(int value) { return value == 1 || value == 2 ? value : 0; }

    public static float resolve(float vanilla, float shaderDefault, int mode) {
        return switch (normalize(mode)) {
            case 1 -> vanilla;
            case 2 -> 1.0F;
            default -> shaderDefault;
        };
    }

    public static String message(double mode) {
        return "Old Lighting: " + switch (normalize((int) mode)) {
            case 1 -> "ON";
            case 2 -> "OFF";
            default -> "Default";
        };
    }
}
