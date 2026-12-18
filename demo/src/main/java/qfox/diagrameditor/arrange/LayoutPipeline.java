package qfox.diagrameditor.arrange;

import java.util.ArrayList;
import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javafx.geometry.Point2D;

import qfox.diagrameditor.elements.Diagram;
import qfox.diagrameditor.elements.DiagramConnector;
import qfox.diagrameditor.elements.DiagramElement;
import qfox.diagrameditor.elements.DiagramNode;

/**
 * Конвейер автоматического упорядочивания: фиксирует исходные метрики, определяет нотацию,
 * строит граф и ограничения, применяет подходящую стратегию размещения и запускает маршрутизацию.
 */
public final class LayoutPipeline {

    private static volatile LayoutResult lastResult;

    private LayoutPipeline() {
    }

    /** Результат последнего упорядочивания (метрики и число итераций); может быть null. */
    public static LayoutResult lastResult() {
        return lastResult;
    }

    public static LayoutResult run(Diagram diagram, double gridSize, Collection<DiagramConnector> priority) {
        int crossingsBefore = LayoutResult.crossings(diagram);
        double lengthBefore = LayoutResult.totalLength(diagram);
        int bendsBefore = LayoutResult.totalBends(diagram);
        List<DiagramNode> nodes = nodes(diagram);
        List<DiagramConnector> connectors = connectors(diagram);
        Map<DiagramNode, Point2D> before = new IdentityHashMap<>();
        for (DiagramNode node : nodes) {
            before.put(node, node.getPosition());
        }
        Set<String> types = new java.util.HashSet<>();
        for (DiagramNode node : nodes) {
            types.add(node.getType());
        }
        String kind = DiagramKind.detect(types);
        if (kind.equals(DiagramKind.GENERIC) && looksLikeTree(nodes, connectors)) {
            kind = DiagramKind.TREE;
        }
        LayoutConstraints constraints = LayoutConstraints.of(connectors, gridSize);
        DiagramArrange.CoreStats stats = DiagramArrange.arrangeCore(diagram, gridSize, priority, kind, constraints);
        int moved = 0;
        for (DiagramNode node : nodes) {
            if (isBlock(node) && before.get(node).distance(node.getPosition()) > 1.0) {
                moved++;
            }
        }
        LayoutResult result = new LayoutResult(kind, crossingsBefore, LayoutResult.crossings(diagram),
                lengthBefore, LayoutResult.totalLength(diagram),
                bendsBefore, LayoutResult.totalBends(diagram),
                stats.layeredApplied, moved, stats.iterations);
        lastResult = result;
        return result;
    }

    private static boolean isBlock(DiagramNode node) {
        String type = node.getType();
        return !(type.equals("Text") || type.startsWith("Текст") || type.equals("Заметка")
                || type.equals("Рамка") || type.equals("Пунктирная рамка") || type.equals("Фрагмент")
                || type.equals("Раздел (горизонтальный)") || type.equals("Раздел (вертикальный)")
                || type.equals("Составное состояние") || type.equals("Пул BPMN") || type.equals("Дорожка BPMN"));
    }

    private static boolean looksLikeTree(List<DiagramNode> nodes, List<DiagramConnector> connectors) {
        // дерево из однотипных прямоугольных блоков без рамок и линий жизни; подписи не учитываются
        boolean hasBox = false;
        for (DiagramNode n : nodes) {
            if (isBlock(n)) {
                String t = n.getType();
                if (!(t.equals("Box") || t.equals("Прямоугольник") || t.equals("Скруглённый прямоугольник")
                        || t.equals("Блок") || t.equals("Процесс"))) {
                    return false;
                }
                hasBox = true;
            }
        }
        if (!hasBox) {
            return false;
        }
        return LayoutGraph.build(DiagramKind.GENERIC, nodes, connectors).isTree();
    }

    private static List<DiagramNode> nodes(Diagram diagram) {
        List<DiagramNode> list = new ArrayList<>();
        for (DiagramElement el : diagram.getElements()) {
            if (el instanceof DiagramNode n) {
                list.add(n);
            }
        }
        return list;
    }

    private static List<DiagramConnector> connectors(Diagram diagram) {
        List<DiagramConnector> list = new ArrayList<>();
        for (DiagramElement el : diagram.getElements()) {
            if (el instanceof DiagramConnector c) {
                list.add(c);
            }
        }
        return list;
    }
}
