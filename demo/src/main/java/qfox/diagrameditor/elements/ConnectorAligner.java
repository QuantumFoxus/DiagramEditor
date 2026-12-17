package qfox.diagrameditor.elements;

import java.util.Collection;

import javafx.geometry.Point2D;

/**
 * Выравнивание концов связей при перемещении блоков: привязанный к перемещаемому блоку конец остаётся
 * на своей стороне и притягивается к ближайшему к текущему месту подключения пересечению сетки с контуром.
 * Сторона выбирается по текущему якорю, а не по положению соседнего блока, поэтому связь не перескакивает
 * на другую сторону и не ломается при переносе. Концы на неподвижных блоках не трогаются.
 */
public final class ConnectorAligner {

    private static final double EPS = 1e-6;

    private ConnectorAligner() {
    }

    /** Притягивает к сетке оба привязанных конца связи (общий случай без списка перемещаемых блоков). */
    public static boolean align(DiagramConnector dc, double gridSize) {
        return align(dc, gridSize, null);
    }

    /**
     * Притягивает к ближайшим к текущим местам подключения пересечениям сетки якоря, лежащие на
     * перемещаемых блоках movedNodes (null — все привязанные концы). Свободные и неподвижные концы
     * не затрагиваются. Возвращает true, если хотя бы один якорь изменился.
     */
    public static boolean align(DiagramConnector dc, double gridSize, Collection<DiagramNode> movedNodes) {
        if (dc == null) {
            return false;
        }
        DiagramElement fromElement = dc.getFromElement();
        DiagramElement toElement = dc.getToElement();
        if (fromElement != null && fromElement == toElement) {
            return false;               // петля на том же блоке: оба конца должны двигаться вместе с ним без перекоса
        }
        boolean changed = false;
        if (fromElement instanceof DiagramNode from && dc.getFromAnchor() != null
                && (movedNodes == null || movedNodes.contains(from))) {
            Point2D anchor = from.snapAnchor(dc.getFromAnchor(), gridSize);
            if (!sameAnchor(anchor, dc.getFromAnchor())) {
                dc.attachFrom(from, anchor);
                changed = true;
            }
        }
        if (toElement instanceof DiagramNode to && dc.getToAnchor() != null
                && (movedNodes == null || movedNodes.contains(to))) {
            Point2D anchor = to.snapAnchor(dc.getToAnchor(), gridSize);
            if (!sameAnchor(anchor, dc.getToAnchor())) {
                dc.attachTo(to, anchor);
                changed = true;
            }
        }
        return changed;
    }

    private static boolean sameAnchor(Point2D a, Point2D b) {
        return a != null && b != null
                && Math.abs(a.getX() - b.getX()) < EPS
                && Math.abs(a.getY() - b.getY()) < EPS;
    }
}
