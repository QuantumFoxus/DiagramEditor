package qfox.diagrameditor.check;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** К9. Стиль и целостность: координаты в пределах холста, блоки без связей, связи со свободными концами. */
final class StyleCheck {

    private StyleCheck() {
    }

    static void run(Geometry g, List<Issue> issues) {
        for (Geometry.NodeBox nb : g.nodes) {
            if (nb.x < -0.5 || nb.y < -0.5) {
                issues.add(new Issue(Issue.Severity.NOTE, "К9.1", "Блок " + nb.name() + " выходит за левый или верхний край холста", nb.node));
            }
        }
        Map<Geometry.NodeBox, Integer> degree = new IdentityHashMap<>();
        for (Geometry.LinkBox lb : g.links) {
            if (lb.from != null) {
                degree.merge(lb.from, 1, Integer::sum);
            }
            if (lb.to != null) {
                degree.merge(lb.to, 1, Integer::sum);
            }
        }
        for (Geometry.NodeBox nb : g.nodes) {
            if (nb.frame || nb.textLabel) {
                continue;
            }
            if (degree.getOrDefault(nb, 0) == 0) {
                issues.add(new Issue(Issue.Severity.NOTE, "К9.3", "Блок " + nb.name() + " не связан ни с одним элементом", nb.node));
            }
        }
        int free = 0;
        for (Geometry.LinkBox lb : g.links) {
            if (lb.from == null || lb.to == null) {
                free++;
            }
        }
        if (free > 0 && !g.kind.equals("idef0") && !g.kind.equals("dfd")) {
            issues.add(new Issue(Issue.Severity.NOTE, "К9.3", "Связей со свободным концом: " + free + " (конец не привязан к блоку)", null));
        }
    }
}
