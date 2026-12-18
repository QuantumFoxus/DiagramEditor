package qfox.diagrameditor.arrange;

import java.util.ArrayList;
import java.util.List;

import javafx.geometry.Point2D;

import qfox.diagrameditor.elements.Diagram;
import qfox.diagrameditor.elements.DiagramConnector;
import qfox.diagrameditor.elements.DiagramElement;

/** Результат упорядочивания и метрики для оценки качества раскладки. */
public final class LayoutResult {

    public final String kind;
    public final int crossingsBefore;
    public final int crossingsAfter;
    public final double totalLengthBefore;
    public final double totalLengthAfter;
    public final int bendsBefore;
    public final int bendsAfter;
    public final boolean layeredApplied;
    public final int movedBlocks;
    public final int iterations;

    public LayoutResult(String kind, int crossingsBefore, int crossingsAfter,
                        double totalLengthBefore, double totalLengthAfter,
                        int bendsBefore, int bendsAfter,
                        boolean layeredApplied, int movedBlocks, int iterations) {
        this.kind = kind;
        this.crossingsBefore = crossingsBefore;
        this.crossingsAfter = crossingsAfter;
        this.totalLengthBefore = totalLengthBefore;
        this.totalLengthAfter = totalLengthAfter;
        this.bendsBefore = bendsBefore;
        this.bendsAfter = bendsAfter;
        this.layeredApplied = layeredApplied;
        this.movedBlocks = movedBlocks;
        this.iterations = iterations;
    }

    /** Число пересечений горизонтальных и вертикальных участков разных связей (внутри обоих участков). */
    public static int crossings(Diagram diagram) {
        List<DiagramConnector> list = new ArrayList<>();
        for (DiagramElement el : diagram.getElements()) {
            if (el instanceof DiagramConnector c) {
                list.add(c);
            }
        }
        return crossingsOf(list);
    }

    public static int crossingsOf(List<DiagramConnector> connectors) {
        List<List<Point2D>> routes = new ArrayList<>();
        for (DiagramConnector c : connectors) {
            routes.add(new ArrayList<>(c.route()));
        }
        int count = 0;
        for (int i = 0; i < routes.size(); i++) {
            List<Point2D> ra = routes.get(i);
            for (int j = i + 1; j < routes.size(); j++) {
                List<Point2D> rb = routes.get(j);
                for (int a = 1; a < ra.size(); a++) {
                    Point2D a0 = ra.get(a - 1), a1 = ra.get(a);
                    boolean ah = Math.abs(a1.getY() - a0.getY()) < 0.5 && Math.abs(a1.getX() - a0.getX()) > 0.5;
                    boolean av = Math.abs(a1.getX() - a0.getX()) < 0.5 && Math.abs(a1.getY() - a0.getY()) > 0.5;
                    if (!ah && !av) {
                        continue;
                    }
                    for (int b = 1; b < rb.size(); b++) {
                        Point2D b0 = rb.get(b - 1), b1 = rb.get(b);
                        boolean bh = Math.abs(b1.getY() - b0.getY()) < 0.5 && Math.abs(b1.getX() - b0.getX()) > 0.5;
                        boolean bv = Math.abs(b1.getX() - b0.getX()) < 0.5 && Math.abs(b1.getY() - b0.getY()) > 0.5;
                        if (!bh && !bv || ah == bh) {
                            continue;
                        }
                        Point2D h0, h1, v0, v1;
                        if (ah) {
                            h0 = a0;
                            h1 = a1;
                            v0 = b0;
                            v1 = b1;
                        } else {
                            h0 = b0;
                            h1 = b1;
                            v0 = a0;
                            v1 = a1;
                        }
                        double hx0 = Math.min(h0.getX(), h1.getX()), hx1 = Math.max(h0.getX(), h1.getX());
                        double hy = h0.getY();
                        double vx = v0.getX();
                        double vy0 = Math.min(v0.getY(), v1.getY()), vy1 = Math.max(v0.getY(), v1.getY());
                        if (hx0 + 1.5 < vx && vx < hx1 - 1.5 && vy0 + 1.5 < hy && hy < vy1 - 1.5) {
                            count++;
                        }
                    }
                }
            }
        }
        return count;
    }

    public static double totalLength(Diagram diagram) {
        List<DiagramConnector> list = new ArrayList<>();
        for (DiagramElement el : diagram.getElements()) {
            if (el instanceof DiagramConnector c) {
                list.add(c);
            }
        }
        return totalLengthOf(list);
    }

    public static double totalLengthOf(List<DiagramConnector> connectors) {
        double total = 0;
        for (DiagramConnector c : connectors) {
            List<Point2D> route = c.route();
            for (int i = 1; i < route.size(); i++) {
                total += route.get(i - 1).distance(route.get(i));
            }
        }
        return total;
    }

    public static int totalBends(Diagram diagram) {
        List<DiagramConnector> list = new ArrayList<>();
        for (DiagramElement el : diagram.getElements()) {
            if (el instanceof DiagramConnector c) {
                list.add(c);
            }
        }
        return totalBendsOf(list);
    }

    public static int totalBendsOf(List<DiagramConnector> connectors) {
        int bends = 0;
        for (DiagramConnector c : connectors) {
            bends += bends(c.route());
        }
        return bends;
    }

    public static int bends(List<Point2D> route) {
        int bends = 0;
        int prev = 0;
        for (int i = 1; i < route.size(); i++) {
            double dx = route.get(i).getX() - route.get(i - 1).getX();
            double dy = route.get(i).getY() - route.get(i - 1).getY();
            if (Math.abs(dx) < 1e-6 && Math.abs(dy) < 1e-6) {
                continue;
            }
            int dir;
            if (Math.abs(dx) >= Math.abs(dy)) {
                dir = dx > 0 ? 1 : 2;
            } else {
                dir = dy > 0 ? 3 : 4;
            }
            if (prev != 0 && dir != prev) {
                bends++;
            }
            prev = dir;
        }
        return bends;
    }

}
