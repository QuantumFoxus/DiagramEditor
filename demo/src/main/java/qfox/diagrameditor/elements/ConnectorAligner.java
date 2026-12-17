package qfox.diagrameditor.elements;

import javafx.geometry.Point2D;

/**
 * Выравнивание концов связей при перемещении блоков: привязанный конец каждый раз ставится
 * на пересечение сетки со стороной блока, обращённой к другому концу (или к центру соседнего блока).
 */
public final class ConnectorAligner {

    private static final double EPS = 1e-6;

    private ConnectorAligner() {
    }

    /**
     * Переставляет якоря связи на выровненные позиции. Для соседнего блока ориентиром служит его центр,
     * для свободного конца — сама точка конца. Возвращает true, если хотя бы один якорь изменился.
     */
    public static boolean align(DiagramConnector dc, double gridSize) {
        if (dc == null) {
            return false;
        }
        DiagramElement fromElement = dc.getFromElement();
        DiagramElement toElement = dc.getToElement();
        if (fromElement != null && fromElement == toElement) {
            return false;               // петля на том же блоке: оба конца должны двигаться вместе с ним без перекоса
        }
        boolean changed = false;
        if (fromElement instanceof DiagramNode from && dc.getFromAnchor() != null) {
            Point2D target = targetPoint(toElement, dc.endPoint());
            if (target != null) {
                Point2D anchor = from.anchorFor(target, target, gridSize);
                if (!sameAnchor(anchor, dc.getFromAnchor())) {
                    dc.attachFrom(from, anchor);
                    changed = true;
                }
            }
        }
        if (toElement instanceof DiagramNode to && dc.getToAnchor() != null) {
            Point2D target = targetPoint(fromElement, dc.startPoint());
            if (target != null) {
                Point2D anchor = to.anchorFor(target, target, gridSize);
                if (!sameAnchor(anchor, dc.getToAnchor())) {
                    dc.attachTo(to, anchor);
                    changed = true;
                }
            }
        }
        return changed;
    }

    private static Point2D targetPoint(DiagramElement other, Point2D freePoint) {
        if (other instanceof DiagramNode node) {
            Point2D pos = node.getPosition();
            Point2D size = node.getSize();
            return new Point2D(pos.getX() + size.getX() / 2, pos.getY() + size.getY() / 2);
        }
        return freePoint;
    }

    private static boolean sameAnchor(Point2D a, Point2D b) {
        return a != null && b != null
                && Math.abs(a.getX() - b.getX()) < EPS
                && Math.abs(a.getY() - b.getY()) < EPS;
    }
}
