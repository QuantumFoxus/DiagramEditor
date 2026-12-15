package qfox.diagrameditor.check;

import java.util.List;

import javafx.geometry.Point2D;

import qfox.diagrameditor.elementShapes.LineShape;
import qfox.diagrameditor.elementShapes.Shape;
import qfox.diagrameditor.elementShapes.TextShape;

/**
 * К1. Контуры и состав фигур: примитивы фигуры в пределах габарита блока, линии фигуры не пересекают её текст,
 * у накопителя данных открытая правая сторона (принятая нотация Гейна–Сарсона).
 */
final class ShapeCheck {

    private ShapeCheck() {
    }

    static void run(Geometry g, List<Issue> issues) {
        for (Geometry.NodeBox nb : g.nodes) {
            Shape[] shapes = nb.node.getShape();
            if (shapes == null || shapes.length == 0) {
                issues.add(new Issue(Issue.Severity.ERROR, "К1.1", "У блока " + nb.name() + " нет фигуры", nb.node));
                continue;
            }
            boolean rightWall = false;
            boolean outside = false;
            for (Shape s : shapes) {
                if (s instanceof TextShape) {
                    continue;
                }
                Point2D pos = s.getPos(), size = s.getSize();
                if (pos == null || size == null) {
                    continue;
                }
                double x0 = Math.min(pos.getX(), pos.getX() + size.getX());
                double x1 = Math.max(pos.getX(), pos.getX() + size.getX());
                double y0 = Math.min(pos.getY(), pos.getY() + size.getY());
                double y1 = Math.max(pos.getY(), pos.getY() + size.getY());
                if (!outside && (x0 < -1.5 || y0 < -1.5 || x1 > nb.w + 1.5 || y1 > nb.h + 1.5)) {
                    outside = true;
                    issues.add(new Issue(Issue.Severity.WARNING, "К1.1", "Часть фигуры блока " + nb.name() + " выходит за его габарит", nb.node));
                }
                // правая стенка накопителя: вертикальная линия во всю высоту у правого края
                if (nb.type.equals("Накопитель данных") && s instanceof LineShape
                        && Math.abs(x1 - x0) < 0.5 && y1 - y0 > nb.h - 2 && y0 < 1 && nb.w > 4
                        && Math.abs(x0 - nb.w) < Math.max(2.5, nb.w * 0.08)) {
                    rightWall = true;
                }
            }
            if (rightWall) {
                issues.add(new Issue(Issue.Severity.WARNING, "К1.2",
                        "У накопителя данных " + nb.name() + " появилась правая стенка: принята нотация с открытой правой стороной", nb.node));
            }
            // К1.5: линии фигуры не пересекают её текст
            for (Shape s : shapes) {
                if (!(s instanceof LineShape line)) {
                    continue;
                }
                Point2D lp = line.getPos(), ls = line.getSize();
                if (lp == null || ls == null) {
                    continue;
                }
                Point2D a = lp, b = lp.add(ls);
                if (a.distance(b) < 0.5) {
                    continue;
                }
                for (Shape t : shapes) {
                    if (!(t instanceof TextShape ts)) {
                        continue;
                    }
                    String text = ts.getText();
                    if (text == null || text.isBlank()) {
                        continue;
                    }
                    Point2D tp = ts.getPos(), tsz = ts.getSize();
                    if (tp == null || tsz == null) {
                        continue;
                    }
                    double[] rect = {Math.min(tp.getX(), tp.getX() + tsz.getX()), Math.min(tp.getY(), tp.getY() + tsz.getY()),
                            Math.abs(tsz.getX()), Math.abs(tsz.getY())};
                    if (Geometry.segmentCrossesRect(a, b, rect, 1.5)) {
                        issues.add(new Issue(Issue.Severity.WARNING, "К1.5", "Линия фигуры пересекает её текст «"
                                + Geometry.shorten(text.replace('\n', ' '), 24) + "» у блока " + nb.name(), nb.node));
                    }
                }
            }
        }
    }
}
