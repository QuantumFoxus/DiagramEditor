package qfox.diagrameditor.check;

import java.util.List;

import javafx.geometry.Point2D;

/**
 * К2. Зазоры между блоками и наконечники: зазор между соединёнными блоками не меньше двух голов наконечника,
 * наконечник не заходит на чужие блоки и подписи, петля самосвязи отходит от блока, небольшой зазор между
 * блоками без связи — предупреждение.
 */
final class GapCheck {

    private GapCheck() {
    }

    static void run(Geometry g, List<Issue> issues) {
        for (Geometry.LinkBox lb : g.links) {
            // К2.1: зазор между соединёнными блоками
            if (lb.from != null && lb.to != null && lb.from != lb.to) {
                double ls = CheckRules.headLength(lb.startHead), le = CheckRules.headLength(lb.endHead);
                double big = Math.max(ls, le);
                if (big > 0) {
                    double need = ls > 0 && le > 0
                            ? Math.max(CheckRules.GAP_HEAD_FACTOR * big, ls + le + CheckRules.HEAD_SEPARATION)
                            : CheckRules.GAP_HEAD_FACTOR * big;
                    double gap = Geometry.rectGap(lb.from.rect(), lb.to.rect());
                    if (gap + 0.05 < need) {
                        Issue.Severity severity = g.lenient ? Issue.Severity.NOTE : Issue.Severity.ERROR;
                        issues.add(new Issue(severity, "К2.1", "Зазор между блоками " + lb.from.name() + " и " + lb.to.name()
                                + " — " + Geometry.fmt(gap) + " px, меньше " + Geometry.fmt(need)
                                + " px (2 × голова наконечника " + Geometry.fmt(big) + " px)", lb.connector));
                    }
                }
            }
            // К2.3: наконечники не заходят на другие блоки и подписи
            checkHead(g, issues, lb, lb.startHeadBox);
            checkHead(g, issues, lb, lb.endHeadBox);
            // К2.4: петля самосвязи
            if (lb.from != null && lb.from == lb.to && lb.route.size() >= 2) {
                double big = Math.max(CheckRules.headLength(lb.startHead), CheckRules.headLength(lb.endHead));
                double[] rect = lb.from.rect();
                double excursion = 0;
                for (int i = 1; i < lb.route.size() - 1; i++) {
                    Point2D p = lb.route.get(i);
                    excursion = Math.max(excursion, Geometry.pointRectDistance(p.getX(), p.getY(), rect));
                }
                if (excursion + 0.05 < big + 8) {
                    issues.add(new Issue(g.lenient ? Issue.Severity.NOTE : Issue.Severity.WARNING, "К2.4",
                            "Петля связи " + lb.name() + " проходит слишком близко к блоку "
                            + lb.from.name() + ": вынос " + Geometry.fmt(excursion) + " px, нужно не меньше "
                            + Geometry.fmt(big + 8) + " px", lb.connector));
                }
            }
        }
        // К2.1 (дополнение): небольшой зазор между любыми двумя блоками без связи — только для авто-раскладки и редактора
        if (!g.lenient) {
            for (int i = 0; i < g.nodes.size(); i++) {
                Geometry.NodeBox a = g.nodes.get(i);
                if (a.frame || a.textLabel) {
                    continue;
                }
                for (int j = i + 1; j < g.nodes.size(); j++) {
                    Geometry.NodeBox b = g.nodes.get(j);
                    if (b.frame || b.textLabel || a.contains(b) || b.contains(a)) {
                        continue;
                    }
                    double gap = Geometry.rectGap(a.rect(), b.rect());
                    if (gap > CheckRules.OVERLAP_TOLERANCE && gap + 0.5 < CheckRules.MIN_BLOCK_GAP) {
                        issues.add(new Issue(Issue.Severity.NOTE, "К2.1", "Небольшой зазор между блоками " + a.name() + " и " + b.name()
                                + " — " + Geometry.fmt(gap) + " px (нужно не меньше " + Geometry.fmt(CheckRules.MIN_BLOCK_GAP) + " px)", a.node));
                    }
                }
            }
        }
    }

    private static void checkHead(Geometry g, List<Issue> issues, Geometry.LinkBox lb, double[] head) {
        if (head == null) {
            return;
        }
        for (Geometry.NodeBox nb : g.nodes) {
            if (nb == lb.from || nb == lb.to || nb.frame || nb.textLabel) {
                continue;
            }
            if (Geometry.rectsOverlap(head, nb.rect(), -0.5)) {
                issues.add(new Issue(g.lenient ? Issue.Severity.NOTE : Issue.Severity.ERROR, "К2.3",
                        "Наконечник связи " + lb.name() + " заходит на блок " + nb.name(), lb.connector));
            }
        }
        for (Geometry.LinkBox other : g.links) {
            for (int i = 0; i < 3; i++) {
                double[] label = other.labels[i];
                if (label != null && Geometry.rectsOverlap(head, label, -1.0)) {
                    issues.add(new Issue(g.lenient ? Issue.Severity.NOTE : Issue.Severity.WARNING, "К2.3",
                            "Наконечник связи " + lb.name() + " накладывается на подпись «"
                            + Geometry.shorten(other.label(i).replace('\n', ' '), 20) + "»", lb.connector));
                }
            }
        }
    }
}
