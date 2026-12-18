package qfox.diagrameditor.arrange;

import java.util.List;

/**
 * Числовые ограничения раскладки. Единый источник отступов для размещения блоков,
 * прокладки связей и проверки результата.
 */
public final class LayoutConstraints {

    public static final double BASE_STUB = 16;
    public static final double PARALLEL_LANE = 12;
    public static final double LABEL_CLEARANCE = 4;
    /** Наибольший шаг, по которому выравниваются блоки при автоматическом упорядочивании. */
    public static final double MAX_ARRANGE_GRID = 16;

    public final double grid;
    public final double maxConnectorClearance;
    public final double minBlockGap;
    public final double labelBlockGap;
    public final double laneGap;
    public final int maxSeparateIterations;
    public final int maxRounds;
    public final int maxOptimizationPasses;

    public LayoutConstraints(double grid, double maxConnectorClearance,
                             double minBlockGap, double labelBlockGap, double laneGap) {
        // Автоматическая раскладка не становится грубее сетки 16 px, даже если для холста
        // выбрана более крупная сетка; более мелкая сетка (например, 8 px) сохраняется.
        this.grid = grid > 1 && Double.isFinite(grid) ? Math.min(grid, MAX_ARRANGE_GRID) : 0;
        this.maxConnectorClearance = maxConnectorClearance;
        this.minBlockGap = minBlockGap;
        this.labelBlockGap = labelBlockGap;
        this.laneGap = laneGap;
        this.maxSeparateIterations = 150;
        this.maxRounds = 6;
        this.maxOptimizationPasses = 3;
    }

    public static LayoutConstraints of(List<qfox.diagrameditor.elements.DiagramConnector> connectors, double grid) {
        double maxClearance = BASE_STUB;
        if (connectors != null) {
            for (qfox.diagrameditor.elements.DiagramConnector connector : connectors) {
                maxClearance = Math.max(maxClearance, connectorClearance(connector));
            }
        }
        return new LayoutConstraints(grid,
                maxClearance,
                2 * maxClearance + 2 * PARALLEL_LANE + BASE_STUB,
                maxClearance + LABEL_CLEARANCE,
                PARALLEL_LANE);
    }

    /**
     * Минимальное расстояние от контура блока до поворота линии: не меньше 16 px и не меньше
     * удвоенной длины самого длинного наконечника связи.
     */
    public static double connectorClearance(qfox.diagrameditor.elements.DiagramConnector connector) {
        if (connector == null) {
            return BASE_STUB;
        }
        qfox.diagrameditor.elementShapes.ConnectorStyle style =
                qfox.diagrameditor.elementShapes.ShapesFactory.connectorStyle(connector.getType());
        if (style == null) {
            return BASE_STUB;
        }
        double head = Math.max(qfox.diagrameditor.check.CheckRules.headLength(style.start()),
                qfox.diagrameditor.check.CheckRules.headLength(style.end()));
        return Math.max(BASE_STUB, 2 * head);
    }
}
