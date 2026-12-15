package qfox.diagrameditor.check;

import java.util.List;

import javafx.geometry.Point2D;

/**
 * К5. Раскладка: блоки не накладываются друг на друга и не заходят на заголовки рамок, рамки не перекрываются
 * (кроме вложенных), число пересечений рёбер — предупреждение при избытке.
 */
final class LayoutCheck {

    private LayoutCheck() {
    }

    static void run(Geometry g, List<Issue> issues) {
        // К5.1: наложения блоков (линии жизни на схеме последовательности — не блоки)
        for (int i = 0; i < g.nodes.size(); i++) {
            Geometry.NodeBox a = g.nodes.get(i);
            if (!isBlock(g, a)) {
                continue;
            }
            for (int j = i + 1; j < g.nodes.size(); j++) {
                Geometry.NodeBox b = g.nodes.get(j);
                if (!isBlock(g, b)) {
                    continue;
                }
                if (Geometry.rectsOverlap(a.rect(), b.rect(), -CheckRules.OVERLAP_TOLERANCE)) {
                    issues.add(new Issue(g.lenient ? Issue.Severity.NOTE : Issue.Severity.ERROR, "К5.1",
                            "Блоки " + a.name() + " и " + b.name() + " перекрываются", a.node));
                }
            }
        }
        // блоки и рамки
        for (Geometry.NodeBox b : g.nodes) {
            if (!isBlock(g, b)) {
                continue;
            }
            for (Geometry.NodeBox f : g.nodes) {
                if (!f.frame) {
                    continue;
                }
                if (f.contains(b)) {
                    String title = firstText(f.node);
                    if (!title.isBlank()) {
                        double[] titleField = {f.x, f.y, f.w, Math.min(26.0, f.h)};
                        if (Geometry.rectsOverlap(b.rect(), titleField, -0.5)) {
                            issues.add(new Issue(Issue.Severity.NOTE, "К5.1",
                                    "Блок " + b.name() + " заходит на заголовок рамки " + f.name(), b.node));
                        }
                    }
                } else {
                    boolean centerIn = b.cx() >= f.x - 0.5 && b.cx() <= f.right() + 0.5 && b.cy() >= f.y - 0.5 && b.cy() <= f.bottom() + 0.5;
                    if (centerIn) {
                        issues.add(new Issue(g.lenient ? Issue.Severity.NOTE : Issue.Severity.WARNING, "К5.1",
                                "Блок " + b.name() + " выходит за рамку " + f.name(), b.node));
                    } else if (Geometry.rectsOverlap(b.rect(), f.rect(), -0.5)) {
                        issues.add(new Issue(g.lenient ? Issue.Severity.NOTE : Issue.Severity.WARNING, "К5.1",
                                "Блок " + b.name() + " пересекает рамку " + f.name(), b.node));
                    }
                }
            }
        }
        // рамки между собой
        for (int i = 0; i < g.nodes.size(); i++) {
            Geometry.NodeBox a = g.nodes.get(i);
            if (!a.frame) {
                continue;
            }
            for (int j = i + 1; j < g.nodes.size(); j++) {
                Geometry.NodeBox b = g.nodes.get(j);
                if (!b.frame || a.contains(b) || b.contains(a)) {
                    continue;
                }
                if (Geometry.rectsOverlap(a.rect(), b.rect(), -0.5)) {
                    issues.add(new Issue(g.lenient ? Issue.Severity.NOTE : Issue.Severity.WARNING, "К5.1",
                            "Рамки " + a.name() + " и " + b.name() + " перекрываются", a.node));
                }
            }
        }
        // К5.4: пересечения рёбер — предупреждение при избытке
        int crossings = crossings(g);
        if (crossings > Math.max(3, g.links.size() / 3)) {
            issues.add(new Issue(Issue.Severity.NOTE, "К5.4", "Пересечений рёбер: " + crossings + " при " + g.links.size() + " связях", null));
        }
    }

    /** Число пересечений горизонтальных и вертикальных участков разных связей (точка внутри обоих участков). */
    static int crossings(Geometry g) {
        int count = 0;
        for (int i = 0; i < g.links.size(); i++) {
            List<Point2D> ra = g.links.get(i).route;
            for (int j = i + 1; j < g.links.size(); j++) {
                List<Point2D> rb = g.links.get(j).route;
                for (int a = 1; a < ra.size(); a++) {
                    Point2D a0 = ra.get(a - 1), a1 = ra.get(a);
                    boolean aHorizontal = Math.abs(a1.getY() - a0.getY()) < CheckRules.ORTHO_TOLERANCE;
                    boolean aVertical = Math.abs(a1.getX() - a0.getX()) < CheckRules.ORTHO_TOLERANCE;
                    if (!aHorizontal && !aVertical) {
                        continue;
                    }
                    for (int b = 1; b < rb.size(); b++) {
                        Point2D b0 = rb.get(b - 1), b1 = rb.get(b);
                        boolean bHorizontal = Math.abs(b1.getY() - b0.getY()) < CheckRules.ORTHO_TOLERANCE;
                        boolean bVertical = Math.abs(b1.getX() - b0.getX()) < CheckRules.ORTHO_TOLERANCE;
                        if (!bHorizontal && !bVertical) {
                            continue;
                        }
                        if (aHorizontal == bHorizontal) {
                            continue;               // параллельные участки (совпадение) проверяет К3.4
                        }
                        double x = aHorizontal ? 0 : a0.getX();
                        double y = aHorizontal ? a0.getY() : 0;
                        double hx0 = aHorizontal ? a0.getX() : b0.getX(), hx1 = aHorizontal ? a1.getX() : b1.getX();
                        double vy0 = aHorizontal ? b0.getY() : a0.getY(), vy1 = aHorizontal ? b1.getY() : a1.getY();
                        if (!aHorizontal) {
                            x = b0.getX();
                            y = a0.getY();
                        }
                        if (x > Math.min(hx0, hx1) + 1.5 && x < Math.max(hx0, hx1) - 1.5
                                && y > Math.min(vy0, vy1) + 1.5 && y < Math.max(vy0, vy1) - 1.5) {
                            count++;
                        }
                    }
                }
            }
        }
        return count;
    }

    private static boolean isBlock(Geometry g, Geometry.NodeBox nb) {
        return !nb.frame && !nb.textLabel && !g.lifeline(nb);
    }

    private static String firstText(qfox.diagrameditor.elements.DiagramNode node) {
        String[] texts = node.getTexts();
        if (texts != null) {
            for (String t : texts) {
                if (t != null && !t.isBlank()) {
                    return t;
                }
            }
        }
        return "";
    }
}
