package qfox.diagrameditor.imp;

import java.util.Arrays;

import javafx.geometry.Point2D;

import qfox.diagrameditor.elementShapes.NotationShapes;
import qfox.diagrameditor.elementShapes.Shape;
import qfox.diagrameditor.elementShapes.ShapesFactory;
import qfox.diagrameditor.elementShapes.TextMetrics;
import qfox.diagrameditor.elementShapes.TextShape;
import qfox.diagrameditor.elements.DiagramNode;

/**
 * Подгонка размера фигуры под её надписи: фигура растёт, пока каждая надпись не поместится
 * в своё текстовое поле. Размеры считаются по настоящей надписи редактора, поэтому результат
 * не зависит от гарнитуры.
 */
public final class NodeFit {

    /** Строка длиннее переносится по словам, а не растягивает фигуру дальше. */
    static final double MAX_TEXT_WIDTH = 360;

    /** Нижняя граница размера: половина исходной фигуры, но не меньше 16 px и не больше её самой. */
    private static final double MIN_SCALE = 0.5;
    private static final double MIN_SIDE = 16;

    private static final int PASSES = 8;

    private NodeFit() {
    }

    /** Наименьший размер, при котором фигура ещё не ломается: её части не выходят за габарит. */
    public static Point2D minimumSize(DiagramNode node) {
        Point2D base = node.getBaseSize();
        return new Point2D(minSide(base.getX()), minSide(base.getY()));
    }

    private static double minSide(double base) {
        if (!(base > 0) || !Double.isFinite(base)) {
            return MIN_SIDE;
        }
        return Math.min(base, Math.max(MIN_SIDE, base * MIN_SCALE));
    }

    /**
     * Размер блока под желаемые границы: не меньше минимального и не меньше нужного для всех надписей.
     * Учитывает начертание текста; если текст не помещается, блок растягивается вместо выхода текста за рамки.
     */
    public static Point2D fitSize(DiagramNode node, Point2D desired) {
        Point2D min = minimumSize(node);
        double w = Math.max(min.getX(), desired == null ? node.getSize().getX() : desired.getX());
        double h = Math.max(min.getY(), desired == null ? node.getSize().getY() : desired.getY());
        if (!Double.isFinite(w) || w <= 0) {
            w = min.getX();
        }
        if (!Double.isFinite(h) || h <= 0) {
            h = min.getY();
        }
        if (!TextMetrics.ready()) {
            return new Point2D(w, h);
        }
        DiagramNode probe = new DiagramNode(node.getType(), new Point2D(0, 0));
        probe.setTexts(node.getTexts());
        if (node.isBold() || node.isItalic()) {
            probe.setTextStyle(node.isBold(), node.isItalic());
        }
        probe.setSize(new Point2D(w, h));
        Point2D fitted = fit(probe, false);
        return new Point2D(Math.max(w, fitted.getX()), Math.max(h, fitted.getY()));
    }

    /** Размер фигуры с заданными надписями: не меньше минимального (0 — брать исходный размер фигуры). */
    static Point2D size(String type, String[] texts, double minWidth, double minHeight) {
        return size(type, texts, minWidth, minHeight, false, false, false);
    }

    /**
     * wrap = false — фигура подгоняется под текст: ширина растёт до самой длинной строки.
     * wrap = true — ширина задана источником: текст переносится по ширине поля, и фигура растёт
     * в высоту, а в ширину — только если в переносе текст не помещается и по высоте.
     * bold и italic — начертание надписей: жирный и курсивный текст шире обычного.
     */
    static Point2D size(String type, String[] texts, double minWidth, double minHeight, boolean wrap,
                        boolean bold, boolean italic) {
        DiagramNode node = new DiagramNode(type, new Point2D(0, 0));
        node.setTexts(texts);
        if (bold || italic) {
            node.setTextStyle(bold, italic);
        }
        node.setSize(new Point2D(
                minWidth > 0 ? minWidth : node.getSize().getX(),
                minHeight > 0 ? minHeight : node.getSize().getY()));
        return fit(node, wrap);
    }

    /** Размер фигуры, при котором все её надписи помещаются в свои поля. */
    static Point2D fit(DiagramNode node) {
        return fit(node, false);
    }

    /**
     * Размер фигуры, при котором все её надписи помещаются в свои поля.
     * wrap = true — ширина сохраняется, текст переносится по ней, фигура растёт в высоту
     * (и в ширину — только если строку нельзя перенести); wrap = false — ширина растёт под самую длинную строку.
     */
    public static Point2D fit(DiagramNode node, boolean wrap) {
        double w = node.getSize().getX(), h = node.getSize().getY();
        if (!TextMetrics.ready()) {
            return new Point2D(w, h);
        }
        int count = node.getShape().length;
        double[] fieldW = new double[count], fieldH = new double[count];
        boolean[] growX = new boolean[count], growY = new boolean[count];
        Arrays.fill(growX, true);
        Arrays.fill(growY, true);
        double measuredW = w, measuredH = h;      // размер узла, при котором поля измерялись в прошлый раз

        for (int pass = 0; pass < PASSES; pass++) {
            // getShape() выдаёт копии фигур: после каждого изменения размера поля читаются заново
            Shape[] shapes = node.getShape();
            double fx = 1, fy = 1;
            for (int i = 0; i < count; i++) {
                if (!(shapes[i] instanceof TextShape text)) {
                    continue;
                }
                double fw = Math.abs(shapes[i].getSize().getX()), fh = Math.abs(shapes[i].getSize().getY());
                if (pass > 0) {
                    // поле не масштабируется вместе с фигурой: увеличением фигуры его не расширить
                    growX[i] &= w == measuredW || fw > fieldW[i] + 0.01;
                    growY[i] &= h == measuredH || fh > fieldH[i] + 0.01;
                }
                fieldW[i] = fw;
                fieldH[i] = fh;
                String content = text.getText();
                if (content == null || content.isBlank() || fw <= 0 || fh <= 0) {
                    continue;
                }
                double pad = text.getPadding();
                double textW = TextMetrics.width(content, text.getFont(), pad);
                // одна строка: текст центрируется в поле и при больших отступах остаётся внутри него;
                // многострочный текст требует места с отступами целиком
                boolean single = TextMetrics.lines(content) == 1 && textW - 2 * pad <= Math.max(1, fw - 2 * pad);
                double hpad = single ? 0 : pad;
                double wantW, needH;
                if (wrap) {
                    // ширина задана источником: текст переносится по ширине поля
                    wantW = Math.min(fw - 2, MAX_TEXT_WIDTH);
                    needH = TextMetrics.height(content, text.getFont(), hpad, Math.max(1, fw - 2 * pad - 1)) + 1;
                    if (needH <= fh) {
                        continue;                  // в своём поле текст помещается с переносом — фигура не меняется
                    }
                    if (!growY[i] && growX[i] && textW <= MAX_TEXT_WIDTH) {
                        // высоту поля изменить нельзя (строка подписи): текст умещается пошире — одной строкой на абзац
                        wantW = textW;
                        needH = TextMetrics.height(content, text.getFont(), hpad, Math.max(1, textW - 2 * pad)) + 1;
                    }
                } else {
                    if (!growX[i] && !growY[i]) {
                        continue;                  // фигуру менять нельзя
                    }
                    wantW = growX[i] ? Math.min(textW, MAX_TEXT_WIDTH) : Math.min(fw - 2, MAX_TEXT_WIDTH);
                    needH = TextMetrics.height(content, text.getFont(), hpad, Math.max(1, wantW - 2 * pad)) + 1;
                }
                if (growX[i]) {
                    fx = Math.max(fx, (wantW + 2) / fw);
                }
                if (growY[i]) {
                    fy = Math.max(fy, needH / fh);
                }
            }
            if (fx <= 1.002 && fy <= 1.002) {
                break;
            }
            measuredW = w;
            measuredH = h;
            w = Math.ceil(w * fx);
            h = Math.ceil(h * fy);
            node.setSize(new Point2D(w, h));
        }
        // ромб и овал: надпись должна помещаться не только в поле, но и внутри контура фигуры
        NotationShapes.Outline outline = ShapesFactory.outlineOf(node.getType());
        if (outline == NotationShapes.Outline.DIAMOND || outline == NotationShapes.Outline.ELLIPSE) {
            for (int pass = 0; pass < 5; pass++) {
                Shape[] shapes = node.getShape();
                double worst = 0;
                for (int i = 0; i < count; i++) {
                    if (!(shapes[i] instanceof TextShape text)) {
                        continue;
                    }
                    String content = text.getText();
                    if (content == null || content.isBlank()) {
                        continue;
                    }
                    double fw = Math.abs(shapes[i].getSize().getX()), fh = Math.abs(shapes[i].getSize().getY());
                    if (fw <= 0 || fh <= 0) {
                        continue;
                    }
                    double pad = text.getPadding();
                    String wrapped = TextMetrics.wrap(content, text.getFont(), Math.max(1, fw - 2 * pad - 1));
                    double blockW = 0;
                    for (String line : wrapped.split("\n", -1)) {
                        blockW = Math.max(blockW, TextMetrics.width(line, text.getFont(), 0));
                    }
                    blockW += 2 * pad;
                    double blockH = TextMetrics.height(wrapped, text.getFont(), pad, fw);
                    double bw = blockW / w, bh = blockH / h;
                    double v = outline == NotationShapes.Outline.DIAMOND ? bw + bh : bw * bw + bh * bh;
                    worst = Math.max(worst, v);
                }
                if (worst <= 0.9) {
                    break;
                }
                double k = outline == NotationShapes.Outline.DIAMOND ? worst / 0.9 : Math.sqrt(worst / 0.9);
                w = Math.ceil(w * k);
                h = Math.ceil(h * k);
                node.setSize(new Point2D(w, h));
            }
        }
        return new Point2D(w, h);
    }
}
