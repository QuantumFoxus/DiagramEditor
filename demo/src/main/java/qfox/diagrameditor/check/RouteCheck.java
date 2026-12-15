package qfox.diagrameditor.check;

import java.util.List;

import javafx.geometry.Point2D;

/** К4. Маршруты рёбер: ортогональность участков, изгибы, линия не проходит сквозь чужие блоки и рамки. */
final class RouteCheck {

    private RouteCheck() {
    }

    static void run(Geometry g, List<Issue> issues) {
        for (Geometry.LinkBox lb : g.links) {
            List<Point2D> r = lb.route;
            if (r.size() < 2) {
                continue;
            }
            // К4.1: ортогональность
            if (lb.orthogonal) {
                for (int i = 1; i < r.size(); i++) {
                    double dx = Math.abs(r.get(i).getX() - r.get(i - 1).getX());
                    double dy = Math.abs(r.get(i).getY() - r.get(i - 1).getY());
                    if (dx > CheckRules.ORTHO_TOLERANCE && dy > CheckRules.ORTHO_TOLERANCE) {
                        issues.add(new Issue(Issue.Severity.WARNING, "К4.1", "У связи " + lb.name()
                                + " есть участок не по горизонтали и не по вертикали", lb.connector));
                        break;
                    }
                }
            }
            // К4.4: изгибы
            int bends = bends(r, lb.orthogonal);
            if (bends > CheckRules.BEND_LIMIT) {
                issues.add(new Issue(Issue.Severity.WARNING, "К4.4", "У связи " + lb.name() + " изгибов: " + bends
                        + " (допустимо не больше " + CheckRules.BEND_LIMIT + ")", lb.connector));
            }
            // К4.2: не проходит сквозь чужие блоки; прямую связь нельзя провести иначе — только замечание
            Issue.Severity through = g.lenient ? Issue.Severity.NOTE
                    : lb.orthogonal ? Issue.Severity.ERROR : Issue.Severity.WARNING;
            for (Geometry.NodeBox nb : g.nodes) {
                if (nb.frame || nb.textLabel || nb == lb.from || nb == lb.to || g.lifeline(nb)) {
                    continue;
                }
                for (int i = 1; i < r.size(); i++) {
                    if (Geometry.segmentCrossesRect(r.get(i - 1), r.get(i), nb.rect(), 1.5)) {
                        issues.add(new Issue(through, "К4.2", "Связь " + lb.name() + " проходит сквозь блок "
                                + nb.name(), lb.connector));
                        break;
                    }
                }
            }
            // К4.3: не проходит по области чужой рамки (предупреждение)
            for (Geometry.NodeBox frame : g.nodes) {
                if (!frame.frame) {
                    continue;
                }
                boolean own = (lb.from != null && frame.contains(lb.from)) || (lb.to != null && frame.contains(lb.to));
                if (own) {
                    continue;
                }
                for (int i = 1; i < r.size(); i++) {
                    if (Geometry.segmentCrossesRect(r.get(i - 1), r.get(i), frame.rect(), 2.0)) {
                        issues.add(new Issue(Issue.Severity.NOTE, "К4.3", "Связь " + lb.name() + " проходит по области рамки "
                                + frame.name(), lb.connector));
                        break;
                    }
                }
            }
        }
    }

    /** Число изгибов ломаной: смена направления между соседними участками. */
    static int bends(List<Point2D> r, boolean orthogonal) {
        int bends = 0;
        int prevDir = 0;
        for (int i = 1; i < r.size(); i++) {
            double dx = r.get(i).getX() - r.get(i - 1).getX();
            double dy = r.get(i).getY() - r.get(i - 1).getY();
            if (Math.abs(dx) < 1e-6 && Math.abs(dy) < 1e-6) {
                continue;
            }
            int dir;
            if (orthogonal || Math.abs(dx) < 1e-6 || Math.abs(dy) < 1e-6) {
                if (Math.abs(dx) >= Math.abs(dy)) {
                    dir = dx > 0 ? 1 : 2;          // вправо / влево
                } else {
                    dir = dy > 0 ? 3 : 4;          // вниз / вверх
                }
            } else {
                dir = (dx > 0 ? 1 : 2) + (dy > 0 ? 0 : 2) + 4;   // диагонали
            }
            if (prevDir != 0 && dir != prevDir) {
                bends++;
            }
            prevDir = dir;
        }
        return bends;
    }
}
