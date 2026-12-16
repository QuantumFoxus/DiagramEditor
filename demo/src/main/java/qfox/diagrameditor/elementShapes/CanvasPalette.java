package qfox.diagrameditor.elementShapes;

import javafx.scene.paint.Color;

/**
 * Цвета элементов холста для светлой и тёмной темы.
 * При экспорте в PNG палитра временно переключается на светлую.
 */
public final class CanvasPalette {

    private static final Color DARK_BG = Color.web("#1c2129");
    private static final Color DARK_SURFACE = Color.web("#2b333f");
    private static final Color DARK_INK = Color.web("#e6edf3");
    private static final Color DARK_GRAY = Color.web("#3d4756");
    private static final Color DARK_LIGHT = Color.web("#343d4a");
    private static final Color DARK_GRID = Color.web("#394252");
    private static final Color GRAY_FILL = Color.web("#e6e6e6");
    private static final Color LIGHT_FILL = Color.web("#f0f0f0");

    private static boolean dark;

    private CanvasPalette() {
    }

    public static void setDark(boolean value) {
        dark = value;
    }

    public static boolean isDark() {
        return dark;
    }

    /** Фон листа холста. */
    public static Color background() {
        return dark ? DARK_BG : Color.WHITE;
    }

    /** Заливка фигур (белая в светлой теме, тёмная в тёмной). */
    public static Color surface() {
        return dark ? DARK_SURFACE : Color.WHITE;
    }

    /** Контур, линии и надписи. */
    public static Color ink() {
        return dark ? DARK_INK : Color.BLACK;
    }

    public static Color text() {
        return ink();
    }

    public static Color grid() {
        return dark ? DARK_GRID : Color.LIGHTGRAY;
    }

    /** Перекрашивает заданную фигурой заливку под текущую тему. */
    public static Color fill(Color requested) {
        if (requested == null || !dark || requested.getOpacity() == 0) {
            return requested;
        }
        if (Color.WHITE.equals(requested)) {
            return DARK_SURFACE;
        }
        if (Color.BLACK.equals(requested)) {
            return DARK_INK;
        }
        if (GRAY_FILL.equals(requested)) {
            return DARK_GRAY;
        }
        if (LIGHT_FILL.equals(requested)) {
            return DARK_LIGHT;
        }
        return requested;
    }

    /** Перекрашивает заданную фигурой обводку под текущую тему. */
    public static Color stroke(Color requested) {
        if (requested == null || !dark) {
            return requested;
        }
        if (Color.BLACK.equals(requested)) {
            return DARK_INK;
        }
        return requested;
    }
}
