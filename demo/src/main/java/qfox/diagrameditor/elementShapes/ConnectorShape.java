package qfox.diagrameditor.elementShapes;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import javafx.geometry.Point2D;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.paint.Color;
import javafx.scene.shape.ClosePath;
import javafx.scene.shape.MoveTo;
import javafx.scene.shape.Path;
import javafx.scene.shape.Polyline;

/**
 * Линия связи: ломаная с наконечниками на концах и «мостиками» там, где она пересекает
 * вертикальные участки других связей.
 */
public class ConnectorShape implements Shape {

    public static final double HOP = 5.0;          // радиус «мостика»
    private static final double LINE_WIDTH = 1.5;

    private final boolean dashed;
    private final boolean dotted;
    private final ArrowShape.HEAD_TYPES startHead;
    private final ArrowShape.HEAD_TYPES endHead;

    private List<Point2D> points = List.of();      // вся ломаная от начала к концу
    private List<Point2D> hops = List.of();        // точки пересечения с вертикальными участками других связей
    private boolean highlighted;                   // связь выбрана: рисуется цветом выделения

    public ConnectorShape(boolean dashed, boolean dotted, ArrowShape.HEAD_TYPES startHead, ArrowShape.HEAD_TYPES endHead) {
        this.dashed = dashed;
        this.dotted = dotted;
        this.startHead = startHead;
        this.endHead = endHead;
    }

    public void setPoints(List<Point2D> points) {
        this.points = points;
    }

    public void setHops(List<Point2D> hops) {
        this.hops = hops;
    }

    @Override
    public Node render(Point2D globalPos) {
        Group group = new Group();
        if (points.size() < 2) {
            return group;
        }

        // у концов линия укорачивается там, где её закрывает наконечник
        List<Point2D> pts = new ArrayList<>(points);
        int n = pts.size();
        if (headLength(endHead) > 0 && pts.get(n - 1).distance(pts.get(n - 2)) > headLength(endHead) + 2) {
            pts.set(n - 1, back(pts.get(n - 1), pts.get(n - 2), headLength(endHead)));
        }
        if (headLength(startHead) > 0 && pts.get(0).distance(pts.get(1)) > headLength(startHead) + 2) {
            pts.set(0, back(pts.get(0), pts.get(1), headLength(startHead)));
        }

        // линия, разорванная на «мостиках»
        ArrayList<Point2D> piece = new ArrayList<>();
        piece.add(pts.get(0));
        for (int i = 1; i < n; i++) {
            Point2D a = pts.get(i - 1), b = pts.get(i);
            if (Math.abs(a.getY() - b.getY()) < 0.5 && !hops.isEmpty()) {
                double dir = Math.signum(b.getX() - a.getX());
                for (Point2D hop : hopsBetween(a, b)) {
                    double hx = hop.getX();
                    piece.add(new Point2D(hx - HOP * dir, a.getY()));
                    group.getChildren().add(line(piece));
                    piece = new ArrayList<>();
                    piece.add(new Point2D(hx + HOP * dir, a.getY()));
                    group.getChildren().add(bridge(hx, a.getY()));
                }
            }
            piece.add(b);
        }
        group.getChildren().add(line(piece));

        // u — направление движения к концу линии: у начала линии оно идёт от следующей точки к началу
        Point2D startTip = points.get(0), endTip = points.get(points.size() - 1);
        addHead(group, startTip, direction(points.get(1), startTip), startHead);
        addHead(group, endTip, direction(points.get(n - 2), endTip), endHead);
        if (highlighted) {
            recolor(group, HIGHLIGHT);
        }
        return group;
    }

    /** Цвет выбранной связи — тот же, что у рамки выделения. */
    public static final Color HIGHLIGHT = Color.DODGERBLUE;

    /** Выбранная связь целиком рисуется цветом выделения: линия, наконечники и «мостики». */
    public void setHighlighted(boolean highlighted) {
        this.highlighted = highlighted;
    }

    /**
     * Перекрашивает уже нарисованную линию при выделении и снятии выделения —
     * без пересоздания узлов, чтобы подписи и маркеры не теряли связь с холстом.
     */
    public static void paintHighlight(Node node, boolean highlighted) {
        if (node instanceof Group group) {
            Color normal = CanvasPalette.ink();
            Color from = highlighted ? normal : HIGHLIGHT;
            Color to = highlighted ? HIGHLIGHT : normal;
            for (Node child : group.getChildren()) {
                if (child instanceof javafx.scene.shape.Shape shape) {
                    if (from.equals(shape.getStroke())) {
                        shape.setStroke(to);
                    }
                    if (from.equals(shape.getFill())) {
                        shape.setFill(to);
                    }
                } else {
                    paintHighlight(child, highlighted);
                }
            }
        }
    }

    private static void recolor(Group group, Color color) {
        Color normal = CanvasPalette.ink();
        for (Node node : group.getChildren()) {
            if (node instanceof javafx.scene.shape.Shape shape) {
                if (normal.equals(shape.getStroke())) {
                    shape.setStroke(color);
                }
                if (normal.equals(shape.getFill())) {
                    shape.setFill(color);
                }
            } else if (node instanceof Group inner) {
                recolor(inner, color);
            }
        }
    }

    /** Насколько наконечник отступает от конца линии. */
    public static double headLength(ArrowShape.HEAD_TYPES type) {
        return switch (type) {
            case DEFAULT -> 12;
            case DIAMOND, DIAMOND_EMPTY -> 18;
            case CROWS_FOOT -> 16;
            default -> 0;
        };
    }

    /** Наконечник в точке tip; u — единичный вектор направления движения к концу, p — перпендикуляр. */
    public static void addHead(Group group, Point2D tip, Point2D u, ArrowShape.HEAD_TYPES type) {
        Point2D p = new Point2D(-u.getY(), u.getX());
        switch (type) {
            case NONE -> {
            }
            case CROSS -> {
                // крестик из двух штрихов в точке конца
                Point2D c = tip.subtract(u.multiply(6));
                Point2D d = tip.add(u.multiply(6));
                group.getChildren().add(Figures.polyline(
                        c.getX() + 6 * p.getX(), c.getY() + 6 * p.getY(), d.getX() - 6 * p.getX(), d.getY() - 6 * p.getY(),
                        d.getX() + 6 * p.getX(), d.getY() + 6 * p.getY(), c.getX() - 6 * p.getX(), c.getY() - 6 * p.getY()));
            }
            case DEFAULT -> group.getChildren().add(Figures.polygon(Color.BLACK,
                    tip.getX(), tip.getY(),
                    tip.getX() - 12 * u.getX() + 4.5 * p.getX(), tip.getY() - 12 * u.getY() + 4.5 * p.getY(),
                    tip.getX() - 12 * u.getX() - 4.5 * p.getX(), tip.getY() - 12 * u.getY() - 4.5 * p.getY()));
            case TICK -> group.getChildren().add(Figures.polyline(
                    tip.getX() - 12 * u.getX() + 5 * p.getX(), tip.getY() - 12 * u.getY() + 5 * p.getY(),
                    tip.getX(), tip.getY(),
                    tip.getX() - 12 * u.getX() - 5 * p.getX(), tip.getY() - 12 * u.getY() - 5 * p.getY()));
            case EMPTY -> group.getChildren().add(Figures.polygon(CanvasPalette.background(),
                    tip.getX(), tip.getY(),
                    tip.getX() - 14 * u.getX() + 7 * p.getX(), tip.getY() - 14 * u.getY() + 7 * p.getY(),
                    tip.getX() - 14 * u.getX() - 7 * p.getX(), tip.getY() - 14 * u.getY() - 7 * p.getY()));
            case DIAMOND, DIAMOND_EMPTY -> group.getChildren().add(Figures.polygon(
                    type == ArrowShape.HEAD_TYPES.DIAMOND ? CanvasPalette.ink() : CanvasPalette.background(),
                    tip.getX(), tip.getY(),
                    tip.getX() - 9 * u.getX() + 5.5 * p.getX(), tip.getY() - 9 * u.getY() + 5.5 * p.getY(),
                    tip.getX() - 18 * u.getX(), tip.getY() - 18 * u.getY(),
                    tip.getX() - 9 * u.getX() - 5.5 * p.getX(), tip.getY() - 9 * u.getY() - 5.5 * p.getY()));
            case DOT -> group.getChildren().add(Figures.circle(tip.getX() - 4 * u.getX(), tip.getY() - 4 * u.getY(), 4, Color.BLACK));
            // у сущности стоит «лапка» или чёрточка, кружок — дальше от неё
            case CROWS_FOOT -> foot(group, tip, u, p, 16);
            case ONE -> {
                bar(group, tip, u, p, 5);
                bar(group, tip, u, p, 11);
            }
            case ZERO_ONE -> {
                bar(group, tip, u, p, 6);
                circleBefore(group, tip, u, 15);
            }
            case ZERO_MANY -> {
                foot(group, tip, u, p, 16);
                circleBefore(group, tip, u, 24.5);
            }
            case ONE_MANY -> {
                foot(group, tip, u, p, 16);
                bar(group, tip, u, p, 21);
                bar(group, tip, u, p, 27);
            }
        }
    }

    /** Поперечная черта на расстоянии d от конца. */
    private static void bar(Group group, Point2D tip, Point2D u, Point2D p, double d) {
        Point2D c = tip.subtract(u.multiply(d));
        group.getChildren().add(Figures.line(c.getX() + 6 * p.getX(), c.getY() + 6 * p.getY(),
                c.getX() - 6 * p.getX(), c.getY() - 6 * p.getY(), LINE_WIDTH));
    }

    /** «Воронья лапка»: три луча, расходящиеся из точки на расстоянии d от конца к краю сущности. */
    private static void foot(Group group, Point2D tip, Point2D u, Point2D p, double d) {
        Point2D b = tip.subtract(u.multiply(d));
        group.getChildren().add(Figures.polyline(
                tip.getX() + 7 * p.getX(), tip.getY() + 7 * p.getY(),
                b.getX(), b.getY(),
                tip.getX() - 7 * p.getX(), tip.getY() - 7 * p.getY()));
        group.getChildren().add(Figures.line(b.getX(), b.getY(), tip.getX(), tip.getY(), LINE_WIDTH));
    }

    private static void circleBefore(Group group, Point2D tip, Point2D u, double d) {
        Point2D c = tip.subtract(u.multiply(d));
        group.getChildren().add(Figures.circle(c.getX(), c.getY(), 4.5, CanvasPalette.background()));
    }

    private static Point2D back(Point2D point, Point2D toward, double d) {
        Point2D u = direction(point, toward);
        return point.add(u.multiply(d));
    }

    private static Point2D direction(Point2D from, Point2D to) {
        Point2D d = to.subtract(from);
        return d.magnitude() < 1e-9 ? new Point2D(1, 0) : d.normalize();
    }

    /** «Мостики», попадающие на горизонтальный участок a – b, в порядке следования по участку. */
    private List<Point2D> hopsBetween(Point2D a, Point2D b) {
        double lo = Math.min(a.getX(), b.getX()) + HOP + 3, hi = Math.max(a.getX(), b.getX()) - HOP - 3;
        ArrayList<Point2D> res = new ArrayList<>();
        for (Point2D hop : hops) {
            if (hop.getX() > lo && hop.getX() < hi && Math.abs(hop.getY() - a.getY()) < 0.5) {
                res.add(hop);
            }
        }
        res.sort(Comparator.comparingDouble(Point2D::getX));
        if (b.getX() < a.getX()) {
            java.util.Collections.reverse(res);
        }
        return res;
    }

    private Polyline line(List<Point2D> pts) {
        double[] coords = new double[pts.size() * 2];
        for (int i = 0; i < pts.size(); i++) {
            coords[2 * i] = pts.get(i).getX();
            coords[2 * i + 1] = pts.get(i).getY();
        }
        Polyline line = new Polyline(coords);
        Figures.style(line, null, Color.BLACK, LINE_WIDTH);
        if (dotted) {
            line.getStrokeDashArray().setAll(2.0, 4.0);
        } else if (dashed) {
            line.getStrokeDashArray().setAll(8.0, 5.0);
        }
        return line;
    }

    /** «Мостик» в точке (x, y): белая заслонка под дугой и сама дуга. */
    private static Group bridge(double x, double y) {
        Path cover = new Path();
        cover.getElements().add(new MoveTo(x + HOP, y));
        Figures.arc(cover, x, y, HOP, HOP, 0, -180);
        cover.getElements().add(new ClosePath());
        Figures.style(cover, CanvasPalette.background(), null, 0);

        Path arc = new Path();
        arc.getElements().add(new MoveTo(x + HOP, y));
        Figures.arc(arc, x, y, HOP, HOP, 0, -180);
        Figures.style(arc, null, Color.BLACK, LINE_WIDTH);

        Group g = new Group();
        g.getChildren().addAll(cover, arc);
        return g;
    }

    // фигура связи строится по точкам, а не по положению и размеру, поэтому эти методы ничего не меняют

    @Override
    public Shape clone() {
        return this;
    }

    @Override
    public Point2D getSize() {
        return Point2D.ZERO;
    }

    @Override
    public void setSize(EditablePoint2D newSize) {
    }

    @Override
    public EditablePoint2D getPos() {
        return null;
    }

    @Override
    public void setPos(EditablePoint2D newPos) {
    }

    @Override
    public void mult(Point2D multipler) {
    }

    @Override
    public void reset() {
    }

    @Override
    public void setBaseSize(Point2D baseSize) {
    }
}
