package qfox.diagrameditor.elementShapes;

import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Label;
import javafx.scene.layout.Pane;
import javafx.scene.text.Font;

/**
 * Замер текста такой же надписью, какой оформляются тексты элементов.
 * Эталонная надпись должна лежать в сцене: без сцены у неё нет оформления и размеры равны нулю,
 * поэтому окно редактора подключает её к себе при запуске ({@link #attach}).
 */
public final class TextMetrics {

    private static final Label PROBE = new Label();

    static {
        PROBE.setWrapText(true);
        PROBE.setManaged(false);
        PROBE.setVisible(false);
        PROBE.setMouseTransparent(true);
    }

    private TextMetrics() {
    }

    /** Подключает эталонную надпись к корню окна (невидимой и без участия в раскладке). */
    public static void attach(Parent root) {
        if (PROBE.getParent() == null && root instanceof Pane pane) {
            pane.getChildren().add(PROBE);
        }
    }

    /** Можно ли мерить: эталонная надпись подключена к сцене. */
    public static boolean ready() {
        return PROBE.getSkin() != null;
    }

    private static void prepare(String text, Font font, double padding) {
        PROBE.setText(text == null ? "" : text);
        PROBE.setFont(font);
        PROBE.setPadding(new Insets(padding));
    }

    /** Ширина надписи без переноса строк вместе с отступами поля. */
    public static double width(String text, Font font, double padding) {
        prepare(text, font, padding);
        return PROBE.getSkin() == null ? 0 : PROBE.prefWidth(-1);
    }

    /** Высота надписи при ширине поля fieldWidth (вместе с отступами): текст переносится по этой ширине. */
    public static double height(String text, Font font, double padding, double fieldWidth) {
        prepare(text, font, padding);
        return PROBE.getSkin() == null ? 0 : PROBE.prefHeight(Math.max(1, fieldWidth));
    }

    /** Переносит текст по словам, пока строки укладываются в заданную ширину; явные переносы строк сохраняются. */
    public static String wrap(String text, Font font, double width) {
        if (text == null || width <= 0) {
            return text;
        }
        StringBuilder out = new StringBuilder();
        for (String para : text.split("\n", -1)) {
            if (out.length() > 0) {
                out.append('\n');
            }
            String line = "";
            for (String word : para.split(" ", -1)) {
                String candidate = line.isEmpty() ? word : line + " " + word;
                if (!line.isEmpty() && width(candidate, font, 0) > width) {
                    out.append(line).append('\n');
                    line = word;
                } else {
                    line = candidate;
                }
            }
            out.append(line);
        }
        return out.toString();
    }

    /** Число строк в тексте. */
    public static int lines(String text) {
        return text == null || text.isEmpty() ? 1 : (int) text.chars().filter(c -> c == '\n').count() + 1;
    }

    /** Ширина самой длинной строки (без переноса). */
    public static double longestLine(String text, Font font) {
        double best = 0;
        for (String line : (text == null ? "" : text).split("\n", -1)) {
            best = Math.max(best, width(line, font, 0));
        }
        return best;
    }

    /** Убирает из списка служебный узел-эталон. */
    public static boolean isProbe(Node node) {
        return node == PROBE;
    }
}
