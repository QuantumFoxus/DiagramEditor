package qfox.diagrameditor.elementShapes;

import javafx.geometry.Point2D;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.paint.Color;
import javafx.scene.shape.Ellipse;

/** Актёр UML — фигура человечка; имя подписывается под фигурой отдельным TextShape. */
public class ActorShape extends RectangleShape {

    public ActorShape(EditablePoint2D pos, EditablePoint2D size) {
        super(pos, size);
    }

    @Override
    public Node render(Point2D globalPos) {
        double x = pos.getX() + globalPos.getX();
        double y = pos.getY() + globalPos.getY();
        double w = Math.abs(size.getX());
        double h = Math.abs(size.getY());

        double f = Math.min(w, h);                 // масштаб фигуры
        double cx = x + w / 2;
        double yo = y + (h - f * 0.95) / 2;         // фигура центрируется по высоте
        double r = f * 0.14;

        Group g = new Group();
        Ellipse head = new Ellipse(cx, yo + r, r, r);
        Figures.style(head, Color.WHITE, Color.BLACK, strokeWidth);
        g.getChildren().add(head);
        g.getChildren().add(Figures.line(cx, yo + 2 * r, cx, yo + f * 0.6, strokeWidth));
        g.getChildren().add(Figures.line(cx - f * 0.3, yo + f * 0.36, cx + f * 0.3, yo + f * 0.36, strokeWidth));
        g.getChildren().add(Figures.line(cx, yo + f * 0.6, cx - f * 0.26, yo + f * 0.95, strokeWidth));
        g.getChildren().add(Figures.line(cx, yo + f * 0.6, cx + f * 0.26, yo + f * 0.95, strokeWidth));
        return g;
    }

    @Override
    public Shape clone() {
        ActorShape copy = new ActorShape(pos.copy(), size.copy());
        copy.strokeWidth = strokeWidth;
        copy.basePos = new Point2D(this.basePos.getX(), this.basePos.getY());
        copy.baseSize = new Point2D(this.baseSize.getX(), this.baseSize.getY());
        return copy;
    }

}
