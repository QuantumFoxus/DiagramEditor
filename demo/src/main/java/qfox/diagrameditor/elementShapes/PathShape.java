package qfox.diagrameditor.elementShapes;

import javafx.geometry.Point2D;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.scene.shape.ClosePath;
import javafx.scene.shape.LineTo;
import javafx.scene.shape.MoveTo;
import javafx.scene.shape.Path;
import javafx.scene.shape.Polygon;
import javafx.scene.shape.QuadCurveTo;
import javafx.scene.shape.Rectangle;

/**
 * Фигура, которая строится по габариту (положение и размер): параллелограмм, документ, цилиндр,
 * куб, начальный и конечный узлы UML и другие обозначения нотаций.
 */
public class PathShape extends RectangleShape {

    public enum Kind {
        RECT, ROUNDED, STADIUM, PARALLELOGRAM, DOCUMENT, HEXAGON, CYLINDER, PACKAGE, FOLDED, PENTAGON, CHEVRON,
        CUBE, LOLLIPOP, SOCKET, DOT, BULLSEYE, CIRCLE_X, SELF_MESSAGE, MANUAL_INPUT, DISPLAY, TRIANGLE
    }

    private final Kind kind;
    private boolean dashed = false;

    public PathShape(Kind kind, EditablePoint2D pos, EditablePoint2D size) {
        this(kind, pos, size, true, Color.WHITE);
    }

    public PathShape(Kind kind, EditablePoint2D pos, EditablePoint2D size, boolean hasStroke) {
        this(kind, pos, size, hasStroke, Color.WHITE);
    }

    public PathShape(Kind kind, EditablePoint2D pos, EditablePoint2D size, boolean hasStroke, Color fill) {
        super(pos, size, hasStroke);
        this.kind = kind;
        this.fill = fill;
    }

    public void setDashed(boolean dashed) {
        this.dashed = dashed;
    }

    @Override
    public Node render(Point2D globalPos) {
        double x = pos.getX() + globalPos.getX();
        double y = pos.getY() + globalPos.getY();
        double w = Math.abs(size.getX());
        double h = Math.abs(size.getY());

        Node node;
        switch (kind) {
            case RECT -> node = rect(x, y, w, h, 0);
            case ROUNDED -> node = rect(x, y, w, h, Math.min(14, Math.min(w, h) * 0.2));
            case STADIUM -> node = rect(x, y, w, h, Math.min(w, h) / 2);
            case PARALLELOGRAM -> {
                double k = Math.min(w * 0.18, h * 0.4);
                node = polygon(x + k, y, x + w, y, x + w - k, y + h, x, y + h);
            }
            case DOCUMENT -> node = document(x, y, w, h);
            case HEXAGON -> {
                double k = Math.min(w * 0.15, h / 2);
                node = polygon(x, y + h / 2, x + k, y, x + w - k, y, x + w, y + h / 2, x + w - k, y + h, x + k, y + h);
            }
            case CYLINDER -> node = cylinder(x, y, w, h);
            case PACKAGE -> {
                double t = Math.min(22, h * 0.2), tw = w * 0.5;
                node = polygon(x, y, x + tw - 6, y, x + tw, y + t, x + w, y + t, x + w, y + h, x, y + h);
            }
            case FOLDED -> node = folded(x, y, w, h);
            case PENTAGON -> {
                double k = Math.min(w * 0.3, h / 2);
                node = polygon(x, y, x + w - k, y, x + w, y + h / 2, x + w - k, y + h, x, y + h);
            }
            case CHEVRON -> {
                double k = Math.min(w * 0.25, h / 2);
                node = polygon(x, y, x + w - k, y, x + w, y + h / 2, x + w - k, y + h, x, y + h, x + k, y + h / 2);
            }
            case CUBE -> node = cube(x, y, w, h);
            case LOLLIPOP -> node = lollipop(x, y, w, h);
            case SOCKET -> node = socket(x, y, w, h);
            case DOT -> {
                Circle c = new Circle(x + w / 2, y + h / 2, Math.min(w, h) / 2);
                c.setFill(CanvasPalette.ink());
                c.setStroke(CanvasPalette.ink());
                node = c;
            }
            case BULLSEYE -> {
                double r = Math.min(w, h) / 2;
                Group g = new Group();
                Circle outer = new Circle(x + w / 2, y + h / 2, r);
                Figures.style(outer, Color.WHITE, Color.BLACK, strokeWidth);
                Circle inner = new Circle(x + w / 2, y + h / 2, r * 0.58);
                Figures.style(inner, Color.BLACK, Color.BLACK, 1);
                g.getChildren().addAll(outer, inner);
                node = g;
            }
            case CIRCLE_X -> {
                double r = Math.min(w, h) / 2;
                Group g = new Group();
                Circle c = new Circle(x + w / 2, y + h / 2, r);
                Figures.style(c, Color.WHITE, Color.BLACK, strokeWidth);
                double d = r * 0.7;
                g.getChildren().addAll(c,
                        Figures.line(x + w / 2 - d, y + h / 2 - d, x + w / 2 + d, y + h / 2 + d, 1.5),
                        Figures.line(x + w / 2 - d, y + h / 2 + d, x + w / 2 + d, y + h / 2 - d, 1.5));
                node = g;
            }
            case SELF_MESSAGE -> node = selfMessage(x, y, w, h);
            case MANUAL_INPUT -> node = polygon(x, y + h * 0.26, x + w, y, x + w, y + h, x, y + h);
            case DISPLAY -> node = display(x, y, w, h);
            case TRIANGLE -> node = polygon(x + w / 2, y, x + w, y + h, x, y + h);
            default -> node = rect(x, y, w, h, 0);
        }
        return node;
    }

    /** Дисплей: левая сторона выгнута полукругом, остальные стороны прямые. */
    private Path display(double x, double y, double w, double h) {
        double a = Math.min(h * 0.5, w * 0.3);
        Path p = new Path();
        p.getElements().addAll(
                new MoveTo(x + a, y),
                new LineTo(x + w, y),
                new LineTo(x + w, y + h),
                new LineTo(x + a, y + h),
                new QuadCurveTo(x - a * 0.5, y + h, x - a * 0.5, y + h / 2),
                new QuadCurveTo(x - a * 0.5, y, x + a, y),
                new ClosePath());
        return (Path) style(p);
    }

    /** Самовызов на диаграмме последовательности: петля со стрелкой, возвращающейся к линии жизни. */
    private Group selfMessage(double x, double y, double w, double h) {
        double a = Math.min(16, w / 4), yt = y + h * 0.15, yb = y + h * 0.85;
        Group g = new Group();
        g.getChildren().add(Figures.polyline(x, yt, x + w - a, yt, x + w - a, yb, x + a, yb));
        g.getChildren().add(Figures.polygon(Color.BLACK, x, yb, x + a, yb - 5, x + a, yb + 5));
        return g;
    }

    private javafx.scene.shape.Shape style(javafx.scene.shape.Shape shape) {
        Figures.style(shape, fill, hasStroke ? Color.BLACK : null, strokeWidth);
        if (dashed && hasStroke) {
            shape.getStrokeDashArray().setAll(8.0, 5.0);
        }
        return shape;
    }

    private Rectangle rect(double x, double y, double w, double h, double r) {
        Rectangle rect = new Rectangle(x, y, w, h);
        rect.setArcWidth(2 * r);
        rect.setArcHeight(2 * r);
        return (Rectangle) style(rect);
    }

    private Polygon polygon(double... coords) {
        return (Polygon) style(new Polygon(coords));
    }

    /** Документ: нижний край волнистый. */
    private Path document(double x, double y, double w, double h) {
        double k = h * 0.28;
        double yb = y + h - k;
        Path p = new Path();
        p.getElements().addAll(
                new MoveTo(x, y),
                new LineTo(x + w, y),
                new LineTo(x + w, yb),
                new QuadCurveTo(x + w * 0.75, y + h + k * 0.3, x + w / 2, yb),
                new QuadCurveTo(x + w * 0.25, yb - k * 0.8, x, yb),
                new ClosePath());
        return (Path) style(p);
    }

    /** Цилиндр (база данных, хранилище). */
    private Path cylinder(double x, double y, double w, double h) {
        double ry = Math.min(h * 0.12, w * 0.3);
        Path p = new Path();
        p.getElements().addAll(new MoveTo(x, y + ry), new LineTo(x, y + h - ry));
        Figures.arc(p, x + w / 2, y + h - ry, w / 2, ry, 180, 0);     // нижняя дуга
        p.getElements().add(new LineTo(x + w, y + ry));
        Figures.arc(p, x + w / 2, y + ry, w / 2, ry, 0, -180);        // верхняя дуга
        p.getElements().add(new ClosePath());
        return (Path) style(p);
    }

    /** Прямоугольник с загнутым уголком (заметка, артефакт). */
    private Path folded(double x, double y, double w, double h) {
        double c = Math.min(12, w / 4);
        Path p = new Path();
        p.getElements().addAll(
                new MoveTo(x, y), new LineTo(x + w - c, y), new LineTo(x + w, y + c),
                new LineTo(x + w, y + h), new LineTo(x, y + h), new ClosePath(),
                new MoveTo(x + w - c, y), new LineTo(x + w - c, y + c), new LineTo(x + w, y + c));
        return (Path) style(p);
    }

    /** Параллелепипед (узел диаграммы развёртывания). */
    private Path cube(double x, double y, double w, double h) {
        double d = Math.min(12, w / 5);
        Path p = new Path();
        p.getElements().addAll(
                new MoveTo(x, y), new LineTo(x + w - d, y), new LineTo(x + w, y + d), new LineTo(x + w, y + h),
                new LineTo(x + d, y + h), new LineTo(x + d, y + d), new ClosePath(),
                new MoveTo(x + d, y + d), new LineTo(x + w, y + d),
                new MoveTo(x + d, y + d), new LineTo(x, y));
        return (Path) style(p);
    }

    /** Предоставляемый интерфейс («шарик на палочке»). */
    private Group lollipop(double x, double y, double w, double h) {
        double r = Math.min(w, h) / 2, cy = y + h / 2, cx = x + w - r;
        Group g = new Group();
        g.getChildren().add(Figures.line(x, cy, cx, cy, strokeWidth));
        g.getChildren().add(Figures.circle(cx, cy, r, fill == null ? Color.WHITE : fill));
        return g;
    }

    /** Требуемый интерфейс («гнездо» — полукруг). */
    private Group socket(double x, double y, double w, double h) {
        double a = w / 2, b = h / 2, cx = x + a, cy = y + b;
        Path fillPath = new Path();
        fillPath.getElements().add(new MoveTo(cx, y));
        Figures.arc(fillPath, cx, cy, a, b, -90, -270);
        fillPath.getElements().add(new ClosePath());
        Figures.style(fillPath, fill == null ? Color.WHITE : fill, null, 0);

        Path outline = new Path();
        outline.getElements().add(new MoveTo(cx, y));
        Figures.arc(outline, cx, cy, a, b, -90, -270);
        Figures.style(outline, null, hasStroke ? Color.BLACK : null, strokeWidth);

        Group g = new Group();
        g.getChildren().addAll(fillPath, Figures.line(cx, cy, x + w, cy, strokeWidth), outline);
        return g;
    }

    @Override
    public Shape clone() {
        PathShape copy = new PathShape(kind, pos.copy(), size.copy(), hasStroke, fill);
        copy.dashed = dashed;
        copy.strokeWidth = strokeWidth;
        copy.basePos = new Point2D(this.basePos.getX(), this.basePos.getY());
        copy.baseSize = new Point2D(this.baseSize.getX(), this.baseSize.getY());
        return copy;
    }

}
