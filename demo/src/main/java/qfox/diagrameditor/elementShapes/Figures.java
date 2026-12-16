package qfox.diagrameditor.elementShapes;

import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.scene.shape.CubicCurveTo;
import javafx.scene.shape.Line;
import javafx.scene.shape.Path;
import javafx.scene.shape.Polygon;
import javafx.scene.shape.Polyline;
import javafx.scene.shape.StrokeLineCap;

/**
 * Вспомогательное построение фигур по абсолютным координатам.
 */
public class Figures {

    private Figures() {
    }

    /** Заливка и обводка фигуры. */
    public static void style(javafx.scene.shape.Shape shape, Color fill, Color stroke, double strokeWidth) {
        shape.setFill(CanvasPalette.fill(fill));
        shape.setStroke(CanvasPalette.stroke(stroke));
        shape.setStrokeWidth(strokeWidth);
    }

    /** Отрезок (x1, y1) – (x2, y2). */
    public static Line line(double x1, double y1, double x2, double y2, double strokeWidth) {
        Line line = new Line(x1, y1, x2, y2);
        line.setStroke(CanvasPalette.ink());
        line.setStrokeWidth(strokeWidth);
        line.setStrokeLineCap(StrokeLineCap.BUTT);
        return line;
    }

    /** Многоугольник по списку координат x0, y0, x1, y1, ... */
    public static Polygon polygon(Color fill, double... coords) {
        Polygon polygon = new Polygon(coords);
        style(polygon, fill, Color.BLACK, 1.5);
        return polygon;
    }

    /** Незамкнутая ломаная по списку координат. */
    public static Polyline polyline(double... coords) {
        Polyline polyline = new Polyline(coords);
        style(polyline, null, Color.BLACK, 1.5);
        polyline.setStrokeLineCap(StrokeLineCap.BUTT);
        return polyline;
    }

    public static Circle circle(double cx, double cy, double r, Color fill) {
        Circle circle = new Circle(cx, cy, r);
        style(circle, fill, Color.BLACK, 1.5);
        return circle;
    }

    /**
     * Добавляет к контуру дугу эллипса с центром (cx, cy) и полуосями a, b.
     * Углы в градусах: 0 — вправо, 90 — вниз (ось y направлена вниз), убывание угла — против часовой стрелки.
     * Каждый квадрант заменяется кубической кривой Безье.
     */
    public static void arc(Path path, double cx, double cy, double a, double b, double from, double to) {
        double t = Math.toRadians(from);
        double rest = to - from;
        while (Math.abs(rest) > 1e-9) {
            double step = Math.max(-90, Math.min(90, rest));
            double t1 = t + Math.toRadians(step);
            double k = 4.0 / 3.0 * Math.tan(Math.abs(Math.toRadians(step)) / 4) * Math.signum(step);
            double x0 = cx + a * Math.cos(t), y0 = cy + b * Math.sin(t);
            double x1 = cx + a * Math.cos(t1), y1 = cy + b * Math.sin(t1);
            // касательная в точке t равна (-a·sin t, b·cos t)
            path.getElements().add(new CubicCurveTo(
                    x0 - a * Math.sin(t) * k, y0 + b * Math.cos(t) * k,
                    x1 + a * Math.sin(t1) * k, y1 - b * Math.cos(t1) * k,
                    x1, y1));
            t = t1;
            rest -= step;
        }
    }
}
