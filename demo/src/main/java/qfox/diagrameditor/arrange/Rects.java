package qfox.diagrameditor.arrange;

import javafx.geometry.Point2D;

/** Прямоугольники [x, y, ширина, высота]: пересечения, зазоры, пересечение отрезка с прямоугольником. */
final class Rects {

    private Rects() {
    }

    static boolean overlap(double[] a, double[] b, double tol) {
        return a[0] + tol < b[0] + b[2] && b[0] + tol < a[0] + a[2] && a[1] + tol < b[1] + b[3] && b[1] + tol < a[1] + a[3];
    }

    /** Расстояние между прямоугольниками (0, если пересекаются). */
    static double gap(double[] a, double[] b) {
        double dx = Math.max(0, Math.max(b[0] - (a[0] + a[2]), a[0] - (b[0] + b[2])));
        double dy = Math.max(0, Math.max(b[1] - (a[1] + a[3]), a[1] - (b[1] + b[3])));
        return Math.hypot(dx, dy);
    }

    static boolean pointInside(double x, double y, double[] r, double shrink) {
        return x > r[0] + shrink && x < r[0] + r[2] - shrink && y > r[1] + shrink && y < r[1] + r[3] - shrink;
    }

    /** Проходит ли отрезок a–b сквозь внутренность прямоугольника, сжатого на shrink с каждой стороны. */
    static boolean segmentCrosses(Point2D a, Point2D b, double[] r, double shrink) {
        double x0 = r[0] + shrink, x1 = r[0] + r[2] - shrink;
        double y0 = r[1] + shrink, y1 = r[1] + r[3] - shrink;
        if (x0 >= x1 || y0 >= y1) {
            return false;
        }
        double dx = b.getX() - a.getX(), dy = b.getY() - a.getY();
        double[] p = {-dx, dx, -dy, dy};
        double[] q = {a.getX() - x0, x1 - a.getX(), a.getY() - y0, y1 - a.getY()};
        double t0 = 0, t1 = 1;
        for (int i = 0; i < 4; i++) {
            if (Math.abs(p[i]) < 1e-12) {
                if (q[i] < 0) {
                    return false;
                }
            } else {
                double t = q[i] / p[i];
                if (p[i] < 0) {
                    if (t > t1) {
                        return false;
                    }
                    t0 = Math.max(t0, t);
                } else {
                    if (t < t0) {
                        return false;
                    }
                    t1 = Math.min(t1, t);
                }
            }
        }
        return t0 <= t1;
    }

    static double[] inflate(double[] r, double d) {
        return new double[]{r[0] - d, r[1] - d, r[2] + 2 * d, r[3] + 2 * d};
    }
}
