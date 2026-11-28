package top.yukonga.miuix.view.theme;

import android.graphics.Color;

/**
 * Miuix 色彩体系（移植自 miuix-0.9.4 Colors.kt，light/dark 双方案）
 */
public final class MiuixColors {

    public int primary;
    public int onPrimary;
    public int primaryVariant;
    public int onPrimaryVariant;
    public int error;
    public int onError;
    public int errorContainer;
    public int onErrorContainer;
    public int disabledPrimary;
    public int disabledOnPrimary;
    public int disabledPrimaryButton;
    public int disabledOnPrimaryButton;
    public int disabledPrimarySlider;
    public int primaryContainer;
    public int onPrimaryContainer;
    public int secondary;
    public int onSecondary;
    public int secondaryVariant;
    public int onSecondaryVariant;
    public int disabledSecondary;
    public int disabledOnSecondary;
    public int disabledSecondaryVariant;
    public int disabledOnSecondaryVariant;
    public int secondaryContainer;
    public int onSecondaryContainer;
    public int secondaryContainerVariant;
    public int onSecondaryContainerVariant;
    public int tertiaryContainer;
    public int onTertiaryContainer;
    public int tertiaryContainerVariant;
    public int background;
    public int onBackground;
    public int onBackgroundVariant;
    public int surface;
    public int onSurface;
    public int surfaceVariant;
    public int onSurfaceSecondary;
    public int onSurfaceVariantSummary;
    public int onSurfaceVariantActions;
    public int disabledOnSurface;
    public int outline;
    public int dividerLine;
    public int surfaceContainer;
    public int onSurfaceContainer;
    public int onSurfaceContainerVariant;
    public int surfaceContainerHigh;
    public int onSurfaceContainerHigh;
    public int surfaceContainerHighest;
    public int onSurfaceContainerHighest;
    public int windowDimming;
    public int sliderKeyPoint;
    public int sliderKeyPointForeground;
    public int sliderBackground;

    private MiuixColors() {
    }

    public static MiuixColors light() {
        MiuixColors c = new MiuixColors();
        c.primary = color(0xFF3482FF);
        c.onPrimary = Color.WHITE;
        c.primaryVariant = color(0xFF3482FF);
        c.onPrimaryVariant = color(0xFFAECDFF);
        c.error = color(0xFFE94634);
        c.onError = Color.WHITE;
        c.errorContainer = color(0xFFFDF6F4);
        c.onErrorContainer = color(0xFF410002);
        c.disabledPrimary = color(0xFFC2D9FF);
        c.disabledOnPrimary = color(0xFFF3F8FF);
        c.disabledPrimaryButton = color(0xFFC2D9FF);
        c.disabledOnPrimaryButton = Color.WHITE;
        c.disabledPrimarySlider = color(0xFFB8CFF5);
        c.primaryContainer = color(0xFF5D9BFF);
        c.onPrimaryContainer = Color.WHITE;
        c.secondary = color(0xFFE6E6E6);
        c.onSecondary = Color.BLACK;
        c.secondaryVariant = color(0xFFF0F0F0);
        c.onSecondaryVariant = color(0xFF303030);
        c.disabledSecondary = color(0xFFF0F0F0);
        c.disabledOnSecondary = color(0xFFFCFCFC);
        c.disabledSecondaryVariant = color(0xFFF2F2F2);
        c.disabledOnSecondaryVariant = color(0xFFB2B2B2);
        c.secondaryContainer = color(0xFFF0F0F0);
        c.onSecondaryContainer = color(0xFFA9A9A9);
        c.secondaryContainerVariant = color(0xFFF0F0F0);
        c.onSecondaryContainerVariant = color(0xFFA8A8A8);
        c.tertiaryContainer = color(0xFFEAF2FF);
        c.onTertiaryContainer = color(0xFF3482FF);
        c.tertiaryContainerVariant = color(0xFFEAF2FF);
        c.background = Color.WHITE;
        c.onBackground = Color.BLACK;
        c.onBackgroundVariant = color(0xFF8C93B0);
        c.surface = color(0xFFF7F7F7);
        c.onSurface = Color.BLACK;
        c.surfaceVariant = Color.WHITE;
        c.onSurfaceSecondary = 0xCC000000;
        c.onSurfaceVariantSummary = 0x99000000;
        c.onSurfaceVariantActions = 0x66000000;
        c.disabledOnSurface = color(0xFFB2B2B2);
        c.outline = color(0xFFD9D9D9);
        c.dividerLine = color(0xFFE0E0E0);
        c.surfaceContainer = Color.WHITE;
        c.onSurfaceContainer = Color.BLACK;
        c.onSurfaceContainerVariant = color(0xFF959595);
        c.surfaceContainerHigh = color(0xFFE8E8E8);
        c.onSurfaceContainerHigh = color(0xFFA2A2A2);
        c.surfaceContainerHighest = color(0xFFE8E8E8);
        c.onSurfaceContainerHighest = Color.BLACK;
        c.windowDimming = Color.argb((int) (255 * 0.3f), 0, 0, 0);
        c.sliderKeyPoint = 0x4DA3B3CD;
        c.sliderKeyPointForeground = color(0xFF6EB5FF);
        c.sliderBackground = 0x0F000000;
        return c;
    }

    public static MiuixColors dark() {
        MiuixColors c = new MiuixColors();
        c.primary = color(0xFF277AF7);
        c.onPrimary = Color.WHITE;
        c.primaryVariant = color(0xFF0073DD);
        c.onPrimaryVariant = color(0xFF99C7F1);
        c.error = color(0xFFF12522);
        c.onError = Color.WHITE;
        c.errorContainer = color(0xFF2E0603);
        c.onErrorContainer = color(0xFFFFDAD6);
        c.disabledPrimary = color(0xFF253E64);
        c.disabledOnPrimary = color(0xFF677993);
        c.disabledPrimaryButton = color(0xFF253E64);
        c.disabledOnPrimaryButton = color(0xFF677893);
        c.disabledPrimarySlider = color(0xFF44587C);
        c.primaryContainer = color(0xFF338FE4);
        c.onPrimaryContainer = Color.WHITE;
        c.secondary = color(0xFF505050);
        c.onSecondary = Color.BLACK;
        c.secondaryVariant = color(0xFF434343);
        c.onSecondaryVariant = color(0xFFD9D9D9);
        c.disabledSecondary = color(0xFF3F3F3F);
        c.disabledOnSecondary = color(0xFF797979);
        c.disabledSecondaryVariant = color(0xFF404040);
        c.disabledOnSecondaryVariant = color(0xFF707170);
        c.secondaryContainer = color(0xFF434343);
        c.onSecondaryContainer = color(0xFF7C7C7C);
        c.secondaryContainerVariant = color(0xFF4F4F4F);
        c.onSecondaryContainerVariant = color(0xFF959595);
        c.tertiaryContainer = color(0xFF2B3B54);
        c.onTertiaryContainer = color(0xFF4788ff);
        c.tertiaryContainerVariant = color(0xFF505050);
        c.background = color(0xFF242424);
        c.onBackground = color(0xE6FFFFFF);
        c.onBackgroundVariant = color(0xFF787E96);
        c.surface = color(0xFF242424);
        c.onSurface = color(0xFFF2F2F2);
        c.surfaceVariant = color(0xFF242424);
        c.onSurfaceSecondary = 0xCCFFFFFF;
        c.onSurfaceVariantSummary = 0x80FFFFFF;
        c.onSurfaceVariantActions = 0x66FFFFFF;
        c.disabledOnSurface = color(0xFF666666);
        c.outline = color(0xFF404040);
        c.dividerLine = color(0xFF393939);
        c.surfaceContainer = color(0xFF242424);
        c.onSurfaceContainer = color(0xE6FFFFFF);
        c.onSurfaceContainerVariant = color(0xFF737373);
        c.surfaceContainerHigh = color(0xFF242424);
        c.onSurfaceContainerHigh = color(0xFF666666);
        c.surfaceContainerHighest = color(0xFF2D2D2D);
        c.onSurfaceContainerHighest = color(0xFFE9E9E9);
        c.windowDimming = Color.argb((int) (255 * 0.6f), 0, 0, 0);
        c.sliderKeyPoint = 0x4D7A8AA6;
        c.sliderKeyPointForeground = color(0xFF5DAAFF);
        c.sliderBackground = 0x26FFFFFF;
        return c;
    }

    private static int color(int argb) {
        return argb;
    }
}