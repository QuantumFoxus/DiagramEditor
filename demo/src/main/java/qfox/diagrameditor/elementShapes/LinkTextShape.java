package qfox.diagrameditor.elementShapes;

import javafx.geometry.Bounds;
import javafx.geometry.Point2D;
import javafx.geometry.VPos;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;
import javafx.scene.text.Text;
import javafx.scene.text.TextAlignment;

/**
 * Подпись связи: располагается относительно опорной точки (не по габариту, как TextShape),
 * поэтому может стоять у начала, у конца и на середине линии. Размещение считается по размеру
 * текста, а не по свойствам элемента управления, и работает до добавления в сцену.
 */
public class LinkTextShape implements Shape {

    public enum HAlign { LEFT, CENTER, RIGHT }
    public enum VAlign { TOP, CENTER, BOTTOM }

    private static final double PAD = 2;

    private final int index;              // 0 — подпись на линии, 1 — у начала, 2 — у конца
    private String text = "";
    private Point2D anchor = new Point2D(0, 0);
    private HAlign hAlign = HAlign.CENTER;
    private VAlign vAlign = VAlign.BOTTOM;

    public LinkTextShape(int index) {
        this.index = index;
    }

    public int getIndex() {
        return index;
    }

    public void setText(String text) {
        this.text = text;
    }

    public void setAnchor(Point2D anchor) {
        this.anchor = anchor;
    }

    public void setAlign(HAlign hAlign, VAlign vAlign) {
        this.hAlign = hAlign;
        this.vAlign = vAlign;
    }

    /** Опорная точка подписи в координатах холста: угол или середина, смотря по выравниванию. */
    public Point2D getAnchor() {
        return anchor;
    }

    public HAlign getHAlign() {
        return hAlign;
    }

    public VAlign getVAlign() {
        return vAlign;
    }

    public String getText() {
        return text;
    }

    @Override
    public Node render(Point2D globalPos) {
        if (text == null || text.isEmpty()) {
            return null;
        }

        Text label = new Text(text);
        label.setFont(TextShape.getDefaultFont());
        Bounds b = label.getLayoutBounds();

        double x = anchor.getX() - switch (hAlign) {
            case LEFT -> 0;
            case CENTER -> b.getWidth() / 2;
            case RIGHT -> b.getWidth();
        };
        double y = anchor.getY() - switch (vAlign) {
            case TOP -> 0;
            case CENTER -> b.getHeight() / 2;
            case BOTTOM -> b.getHeight();
        };

        Rectangle background = new Rectangle(x - PAD, y - PAD / 2, b.getWidth() + 2 * PAD, b.getHeight() + PAD);
        background.setFill(CanvasPalette.background());
        label.setFill(CanvasPalette.text());
        label.setX(x);
        label.setY(y);
        label.setTextOrigin(VPos.TOP);
        label.setTextAlignment(hAlign == HAlign.LEFT ? TextAlignment.LEFT : hAlign == HAlign.RIGHT ? TextAlignment.RIGHT : TextAlignment.CENTER);

        return new Group(background, label);
    }

    private static final Text RULER = new Text();

    /** Ширина текста шрифтом по умолчанию (без переноса строк). */
    public static double widthOf(String text) {
        RULER.setFont(TextShape.getDefaultFont());
        RULER.setText(text);
        return RULER.getLayoutBounds().getWidth();
    }

    /** Высота текста шрифтом по умолчанию (без переноса строк). */
    public static double heightOf(String text) {
        RULER.setFont(TextShape.getDefaultFont());
        RULER.setText(text);
        return RULER.getLayoutBounds().getHeight();
    }

    // подпись строится по опорной точке, поэтому эти методы ничего не меняют

    @Override
    public Shape clone() {
        return this;
    }

    @Override
    public Point2D getSize() {
        return Point2D.ZERO;
    }

    @Override
    public void setSize(EditablePoint2D newSize) {
    }

    @Override
    public EditablePoint2D getPos() {
        return null;
    }

    @Override
    public void setPos(EditablePoint2D newPos) {
    }

    @Override
    public void mult(Point2D multipler) {
    }

    @Override
    public void reset() {
    }

    @Override
    public void setBaseSize(Point2D baseSize) {
    }
}
