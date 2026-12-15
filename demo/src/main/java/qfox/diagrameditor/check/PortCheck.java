package qfox.diagrameditor.check;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import javafx.geometry.Point2D;

import qfox.diagrameditor.elementShapes.ArrowShape;
import qfox.diagrameditor.elementShapes.NotationShapes;
import qfox.diagrameditor.elementShapes.ShapesFactory;

/**
 * К3. Коннекторы у одного блока: шаг и порядок якорей на стороне, непересекающиеся наконечники,
 * подход к стороне по нормали, параллельные участки разных связей, подписи у концов, вершины ромба.
 */
final class PortCheck {

    private PortCheck() {
    }

    private static final class End {
        final Geometry.LinkBox link;
        final boolean start;
        final Point2D anchor;
        final Point2D point;
        final String side;

        End(Geometry.LinkBox link, boolean start, Point2D anchor, Point2D point) {
            this.link = link;
            this.start = start;
            this.anchor = anchor;
            this.point = point;
            this.side = anchor == null ? "" : Geometry.sideOf(anchor.getX(), anchor.getY());
        }

        double[] headBox() {
            return start ? link.startHeadBox : link.endHeadBox;
        }

        ArrowShape.HEAD_TYPES head() {
            return start ? link.startHead : link.endHead;
        }

        double[] label() {
            return link.labels[start ? 1 : 2];
        }
    }

    static void run(Geometry g, List<Issue> issues) {
        Map<Geometry.NodeBox, List<End>> byNode = new IdentityHashMap<>();
        for (Geometry.LinkBox lb : g.links) {
            if (lb.from != null) {
                byNode.computeIfAbsent(lb.from, k -> new ArrayList<>())
                        .add(new End(lb, true, lb.connector.getFromAnchor(), lb.connector.startPoint()));
            }
            if (lb.to != null) {
                byNode.computeIfAbsent(lb.to, k -> new ArrayList<>())
                        .add(new End(lb, false, lb.connector.getToAnchor(), lb.connector.endPoint()));
            }
        }
        for (Map.Entry<Geometry.NodeBox, List<End>> entry : byNode.entrySet()) {
            Geometry.NodeBox nb = entry.getKey();
            List<End> ends = entry.getValue();
            if (g.lifeline(nb)) {
                continue;               // у линии жизни якоря — уровни сообщений, а не стороны блока
            }
            boolean oval = ShapesFactory.outlineOf(nb.type) == NotationShapes.Outline.DIAMOND
                    || ShapesFactory.outlineOf(nb.type) == NotationShapes.Outline.ELLIPSE;
            for (String side : new String[]{"N", "S", "W", "E"}) {
                List<End> sideEnds = new ArrayList<>();
                for (End end : ends) {
                    if (end.side.equals(side)) {
                        sideEnds.add(end);
                    }
                }
                if (sideEnds.isEmpty()) {
                    continue;
                }
                boolean lateral = side.equals("W") || side.equals("E");
                sideEnds.sort((x, y) -> Double.compare(lateral ? x.point.getY() : x.point.getX(),
                        lateral ? y.point.getY() : y.point.getX()));
                // К3.1: шаг якорей на стороне (у ромба и овала якоря на диагоналях — их разнос проверяют К3.2 и К3.8)
                for (int i = 1; i < sideEnds.size() && !oval; i++) {
                    End a = sideEnds.get(i - 1), b = sideEnds.get(i);
                    double alongA = lateral ? a.point.getY() : a.point.getX();
                    double alongB = lateral ? b.point.getY() : b.point.getX();
                    double step = Math.abs(alongB - alongA);
                    double h = Math.max(CheckRules.headHalfWidth(a.head()), CheckRules.headHalfWidth(b.head()));
                    double need = Math.max(CheckRules.ANCHOR_STEP_MIN, 2 * h + CheckRules.ANCHOR_STEP_EXTRA);
                    if (step + 0.05 < need) {
                        issues.add(new Issue(g.lenient ? Issue.Severity.NOTE : Issue.Severity.WARNING, "К3.1",
                                "Якоря связей " + a.link.name() + " и " + b.link.name() + " на блоке " + nb.name()
                                        + " стоят слишком близко: шаг " + Geometry.fmt(step) + " px, нужно не меньше "
                                        + Geometry.fmt(need) + " px", nb.node));
                    }
                }
                // К3.6: порядок якорей соответствует порядку противоположных концов
                for (int i = 0; i < sideEnds.size() && !oval; i++) {
                    for (int j = i + 1; j < sideEnds.size(); j++) {
                        End a = sideEnds.get(i), b = sideEnds.get(j);
                        Geometry.NodeBox oa = a.start ? a.link.to : a.link.from;
                        Geometry.NodeBox ob = b.start ? b.link.to : b.link.from;
                        if (oa == null || ob == null) {
                            continue;
                        }
                        double alongA = lateral ? a.point.getY() : a.point.getX();
                        double alongB = lateral ? b.point.getY() : b.point.getX();
                        double otherA = lateral ? oa.cy() : oa.cx();
                        double otherB = lateral ? ob.cy() : ob.cx();
                        if (alongA < alongB - 1 && otherA > otherB + 12) {
                            issues.add(new Issue(Issue.Severity.NOTE, "К3.6", "Порядок якорей на стороне блока " + nb.name()
                                    + " не совпадает с порядком противоположных концов: " + a.link.name() + " и " + b.link.name(), nb.node));
                        }
                    }
                }
                // К3.7: подписи у концов
                List<double[]> endLabels = new ArrayList<>();
                for (End end : sideEnds) {
                    double[] box = end.label();
                    if (box != null) {
                        endLabels.add(box);
                    }
                }
                for (int i = 0; i < endLabels.size(); i++) {
                    for (int j = i + 1; j < endLabels.size(); j++) {
                        if (Geometry.rectGap(endLabels.get(i), endLabels.get(j)) < CheckRules.LABEL_GAP) {
                            issues.add(new Issue(g.lenient ? Issue.Severity.NOTE : Issue.Severity.WARNING, "К3.7",
                                    "Подписи у концов связей на блоке " + nb.name() + " накладываются друг на друга", nb.node));
                        }
                    }
                    for (End end : sideEnds) {
                        double[] head = end.headBox();
                        if (head != null && Geometry.rectsOverlap(endLabels.get(i), head, -1.0)) {
                            issues.add(new Issue(g.lenient ? Issue.Severity.NOTE : Issue.Severity.WARNING, "К3.7",
                                    "Подпись у конца связи накладывается на наконечник у блока " + nb.name(), nb.node));
                        }
                    }
                }
                // К3.8: вершины ромба
                if (ShapesFactory.outlineOf(nb.type) == NotationShapes.Outline.DIAMOND) {
                    for (int i = 0; i < sideEnds.size(); i++) {
                        for (int j = i + 1; j < sideEnds.size(); j++) {
                            End a = sideEnds.get(i), b = sideEnds.get(j);
                            if (a.point.distance(b.point) < 0.5) {
                                issues.add(new Issue(Issue.Severity.WARNING, "К3.8",
                                        "В одну вершину ромба " + nb.name() + " приходят несколько связей: "
                                                + a.link.name() + " и " + b.link.name(), nb.node));
                            }
                        }
                    }
                }
            }
        }
        // К3.2: наконечники разных связей не перекрываются
        for (int i = 0; i < g.links.size(); i++) {
            Geometry.LinkBox a = g.links.get(i);
            for (int j = i + 1; j < g.links.size(); j++) {
                Geometry.LinkBox b = g.links.get(j);
                if (a.from == b.from && a.to == b.to) {
                    continue;               // встречные связи одной пары разведены по разным якорям
                }
                double[][] sa = {a.startHeadShape, a.endHeadShape}, sb = {b.startHeadShape, b.endHeadShape};
                for (double[] ha : sa) {
                    if (ha == null) {
                        continue;
                    }
                    for (double[] hb : sb) {
                        if (Geometry.headsOverlap(ha, hb, -0.5)) {
                            issues.add(new Issue(g.lenient ? Issue.Severity.NOTE : Issue.Severity.ERROR, "К3.2",
                                    "Наконечники связей " + a.name() + " и " + b.name()
                                    + " перекрывают друг друга", a.connector));
                        }
                    }
                }
            }
        }
        // К3.3: подход к стороне
        for (Geometry.LinkBox lb : g.links) {
            if (lb.route.size() < 2) {
                continue;
            }
            approach(g, lb, true, issues);
            approach(g, lb, false, issues);
        }
        // К3.4: параллельные участки разных связей
        List<double[]> segs = new ArrayList<>();     // [номер связи, ось (0 — горизонталь, 1 — вертикаль), координата, начало, конец]
        for (Geometry.LinkBox lb : g.links) {
            for (int i = 1; i < lb.route.size(); i++) {
                Point2D p = lb.route.get(i - 1), q = lb.route.get(i);
                double dx = Math.abs(q.getX() - p.getX()), dy = Math.abs(q.getY() - p.getY());
                if (dy < CheckRules.ORTHO_TOLERANCE && dx > CheckRules.SEGMENT_OVERLAP_MIN) {
                    segs.add(new double[]{lb.index, 0, (p.getY() + q.getY()) / 2, Math.min(p.getX(), q.getX()), Math.max(p.getX(), q.getX())});
                } else if (dx < CheckRules.ORTHO_TOLERANCE && dy > CheckRules.SEGMENT_OVERLAP_MIN) {
                    segs.add(new double[]{lb.index, 1, (p.getX() + q.getX()) / 2, Math.min(p.getY(), q.getY()), Math.max(p.getY(), q.getY())});
                }
            }
        }
        List<String> reported = new ArrayList<>();
        for (int i = 0; i < segs.size(); i++) {
            for (int j = i + 1; j < segs.size(); j++) {
                double[] a = segs.get(i), b = segs.get(j);
                if (a[0] == b[0] || a[1] != b[1]) {
                    continue;
                }
                double dist = Math.abs(a[2] - b[2]);
                if (dist >= CheckRules.SEGMENT_PARALLEL) {
                    continue;
                }
                double overlap = Math.min(a[4], b[4]) - Math.max(a[3], b[3]);
                if (overlap <= CheckRules.SEGMENT_OVERLAP_MIN) {
                    continue;
                }
                String key = (int) Math.min(a[0], b[0]) + ":" + (int) Math.max(a[0], b[0]);
                if (reported.contains(key)) {
                    continue;
                }
                reported.add(key);
                Geometry.LinkBox first = a[0] < b[0] ? g.linksByIndex((int) a[0]) : g.linksByIndex((int) b[0]);
                Geometry.LinkBox second = a[0] < b[0] ? g.linksByIndex((int) b[0]) : g.linksByIndex((int) a[0]);
                issues.add(new Issue(g.lenient ? Issue.Severity.NOTE : Issue.Severity.WARNING, "К3.4",
                        "Участки связей " + first.name() + " и " + second.name() + " совпадают: расстояние "
                                + Geometry.fmt(dist) + " px на протяжении " + Geometry.fmt(overlap) + " px", first.connector));
            }
        }
    }

    private static void approach(Geometry g, Geometry.LinkBox lb, boolean start, List<Issue> issues) {
        Geometry.NodeBox node = start ? lb.from : lb.to;
        Point2D anchor = start ? lb.connector.getFromAnchor() : lb.connector.getToAnchor();
        if (node == null || anchor == null || g.lifeline(node)) {
            return;
        }
        Point2D tip = start ? lb.route.get(0) : lb.route.get(lb.route.size() - 1);
        Point2D prev = start ? lb.route.get(1) : lb.route.get(lb.route.size() - 2);
        double dx = tip.getX() - prev.getX(), dy = tip.getY() - prev.getY();
        double len = Math.hypot(dx, dy);
        if (len < 1e-6) {
            return;
        }
        double ux = dx / len, uy = dy / len;
        String side = Geometry.sideOf(anchor.getX(), anchor.getY());
        boolean lateral = side.equals("W") || side.equals("E");
        double ox = lateral ? (anchor.getX() >= 0.5 ? 1 : -1) : 0;
        double oy = lateral ? 0 : (anchor.getY() >= 0.5 ? 1 : -1);
        double dot = ux * ox + uy * oy;             // приход снаружи даёт отрицательное значение
        if (lb.orthogonal) {
            boolean perpendicular = lateral ? Math.abs(uy) < 0.05 : Math.abs(ux) < 0.05;
            if (!perpendicular || dot > -0.9) {
                issues.add(new Issue(g.lenient ? Issue.Severity.NOTE : Issue.Severity.WARNING, "К3.3",
                        "Связь " + lb.name() + " подходит к блоку "
                        + node.name() + " не перпендикулярно стороне", lb.connector));
            }
            double back = CheckRules.headLength(start ? lb.startHead : lb.endHead);
            if (back > 0 && len + 0.05 < back + 4) {
                issues.add(new Issue(Issue.Severity.NOTE, "К3.3", "Короткий прямой участок перед наконечником у связи "
                        + lb.name() + ": " + Geometry.fmt(len) + " px, нужно не меньше " + Geometry.fmt(back + 4) + " px", lb.connector));
            }
        } else if (dot > -0.05) {
            issues.add(new Issue(g.lenient ? Issue.Severity.NOTE : Issue.Severity.WARNING, "К3.3",
                    "Связь " + lb.name() + " подходит к блоку "
                    + node.name() + " не снаружи", lb.connector));
        }
    }
}
