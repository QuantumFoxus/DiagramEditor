package qfox.diagrameditor.elements;

import java.util.ArrayList;
import java.util.List;

import javafx.geometry.Point2D;

/**
 * Снимок формы связи (концы, привязка, промежуточные точки, сдвиги подписей) — для отмены и повтора
 * редактирования.
 */
public final class ConnectorState {

    final DiagramElement from;
    final DiagramElement to;
    final Point2D fromAnchor;
    final Point2D toAnchor;
    final Point2D fromPoint;
    final Point2D toPoint;
    final List<Point2D> points;
    final Point2D[] labelOffsets;

    ConnectorState(DiagramElement from, DiagramElement to, Point2D fromAnchor, Point2D toAnchor,
                   Point2D fromPoint, Point2D toPoint, List<Point2D> points, Point2D[] labelOffsets) {
        this.from = from;
        this.to = to;
        this.fromAnchor = fromAnchor == null ? null : new Point2D(fromAnchor.getX(), fromAnchor.getY());
        this.toAnchor = toAnchor == null ? null : new Point2D(toAnchor.getX(), toAnchor.getY());
        this.fromPoint = fromPoint == null ? null : new Point2D(fromPoint.getX(), fromPoint.getY());
        this.toPoint = toPoint == null ? null : new Point2D(toPoint.getX(), toPoint.getY());
        this.points = new ArrayList<>(points);
        this.labelOffsets = new Point2D[3];
        for (int i = 0; i < 3; i++) {
            this.labelOffsets[i] = new Point2D(labelOffsets[i].getX(), labelOffsets[i].getY());
        }
    }
}
