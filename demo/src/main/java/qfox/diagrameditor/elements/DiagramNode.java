package qfox.diagrameditor.elements;

import java.util.ArrayList;
import java.util.Arrays;

import qfox.diagrameditor.elementShapes.ShapesFactory;
import qfox.diagrameditor.elementShapes.Shape;
import qfox.diagrameditor.elementShapes.TextShape;

import javafx.geometry.Point2D;

public class DiagramNode implements DiagramElement {

    private String type;
    private String[] texts;
    private Point2D position;
    private Point2D size = new Point2D(0, 0);
    private Point2D baseSize = new Point2D(0, 0);
    private Shape[] shape;
    private boolean bold, italic;        // начертание текстов, выбранное для узла; в старых файлах его нет — обычное
    private ArrayList<DiagramElement> connectedElements = new ArrayList<>();

    private DiagramNode(String type, String[] texts, Point2D position, Point2D size, Point2D baseSize, ArrayList<DiagramElement> connectedElements) {
        this.type = type;
        this.position = position;
        this.shape = ShapesFactory.createShapeGroupByName(type);
        this.baseSize = baseSize;
        this.size = size;
        this.connectedElements = connectedElements != null ? connectedElements : new ArrayList<>();

        updateTexts(texts);

        updateShapes(this.size);
    }

    public DiagramNode(String type, Point2D position) {
        this.type = type;
        this.position = position;
        this.shape = ShapesFactory.createShapeGroupByName(type);
        this.size = this.shape[0].getSize();
        this.baseSize = size;
        updateTexts(null);
    }

    /** Тексты элемента: по одному на каждую текстовую фигуру; недостающие берутся из фигур по умолчанию. */
    private void updateTexts(String[] texts) {
        ArrayList<String> list = new ArrayList<>();
        for (Shape s : shape) {
            if (s instanceof TextShape t) {
                list.add(t.getText());
            }
        }
        if (texts != null) {
            for (int i = 0; i < Math.min(list.size(), texts.length); i++) {
                list.set(i, texts[i] != null ? texts[i] : "");
            }
        }
        this.texts = list.toArray(new String[0]);
    }

    private void updateShapes(Point2D newSize) {
        if (baseSize.getX() == 0 || baseSize.getY() == 0) {
            return;
        }

        double scaleX = newSize.getX() / baseSize.getX();
        double scaleY = newSize.getY() / baseSize.getY();

        int textIdx = 0;
        for (Shape s : shape) {
            if (s instanceof TextShape t && textIdx < texts.length) {
                t.setText(texts[textIdx++]);
            }
            s.reset();
            s.mult(new Point2D(scaleX, scaleY));
        }
    }

    public void addConnectedElement(DiagramElement element) {
        if (!connectedElements.contains(element)) {
            connectedElements.add(element);
        }
    }

    public void removeConnectedElement(DiagramElement element) {
        connectedElements.remove(element);
    }

    public void clearConnectedElements() {
        connectedElements.clear();
    }

    public ArrayList<DiagramElement> getConnectedElements() {
        return connectedElements;
    }

    public void notifyConnectedElements() {
        if (connectedElements == null) {
            return;
        }
        for (DiagramElement element : connectedElements) {
            if (element instanceof DiagramConnector dc) {
                dc.updateConnections();
            }
        }
    }

    // ------------------------------------------------------------------ точки присоединения связей

    /**
     * Точка на контуре узла по якорю (u, v), где u и v — доли ширины и высоты: якорь на левой стенке — (0, v),
     * на правой — (1, v), у верхней стороны — (u, 0), у нижней — (u, 1).
     * Для эллипса, ромба и фигуры актёра точка приводится к контуру фигуры.
     */
    public Point2D anchorPoint(Point2D anchor) {
        double x = position.getX(), y = position.getY(), w = size.getX(), h = size.getY();
        double u = anchor.getX(), v = anchor.getY();

        switch (ShapesFactory.outlineOf(type)) {
            case ELLIPSE: {
                double a = w / 2, b = h / 2, cx = x + a, cy = y + b;
                boolean side = Math.abs(u - 0.5) >= Math.abs(v - 0.5);
                if (side) {
                    double yy = y + v * h, k = Math.sqrt(Math.max(0, 1 - ((yy - cy) / b) * ((yy - cy) / b)));
                    return new Point2D(cx + Math.signum(u - 0.5) * a * k, yy);
                }
                double xx = x + u * w, k = Math.sqrt(Math.max(0, 1 - ((xx - cx) / a) * ((xx - cx) / a)));
                return new Point2D(xx, cy + Math.signum(v - 0.5) * b * k);
            }
            case DIAMOND: {
                boolean side = Math.abs(u - 0.5) >= Math.abs(v - 0.5);
                if (side) {
                    return new Point2D(x + w / 2 + Math.signum(u - 0.5) * (w / 2) * (1 - Math.abs(2 * v - 1)), y + v * h);
                }
                return new Point2D(x + u * w, y + h / 2 + Math.signum(v - 0.5) * (h / 2) * (1 - Math.abs(2 * u - 1)));
            }
            case ACTOR:
                // связи подходят к фигуре человечка, а не к подписи под ней
                return new Point2D(x + u * w, y + v * h * 0.8);
            default:
                return new Point2D(x + u * w, y + v * h);
        }
    }

    /**
     * Якорь для точки, в которую пользователь «отпустил» конец связи. Берётся ближайшая к точке сторона узла,
     * а если точка близка и к стороне, обращённой к другому концу связи (other), — эта сторона.
     */
    public Point2D anchorFor(Point2D point, Point2D other) {
        double w = size.getX(), h = size.getY();
        double lu = clamp((point.getX() - position.getX()) / w);
        double lv = clamp((point.getY() - position.getY()) / h);

        double[] dist = {lu, 1 - lu, lv, 1 - lv};            // расстояния до сторон W, E, N, S в долях размера
        int side = 0;
        for (int i = 1; i < 4; i++) {
            if (dist[i] < dist[side]) {
                side = i;
            }
        }
        if (other != null) {
            double dx = other.getX() - point.getX(), dy = other.getY() - point.getY();
            int facing = Math.abs(dx) >= Math.abs(dy) ? (dx > 0 ? 1 : 0) : (dy > 0 ? 3 : 2);
            if (dist[facing] <= dist[side] + 0.2) {
                side = facing;
            }
        }

        double along = clamp((side < 2 ? lv : lu), 0.03, 0.97);
        return switch (side) {
            case 0 -> new Point2D(0, along);
            case 1 -> new Point2D(1, along);
            case 2 -> new Point2D(along, 0);
            default -> new Point2D(along, 1);
        };
    }

    private static double clamp(double value) {
        return Math.max(0, Math.min(1, value));
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    @Override
    public String getType() {
        return type;
    }

    @Override
    public String[] getTexts() {
        return texts;
    }

    /** Жирное ли начертание текстов узла (выбранное пользователем; начертание самой фигуры здесь не учитывается). */
    public boolean isBold() {
        return bold;
    }

    public boolean isItalic() {
        return italic;
    }

    /** Начертание всех текстов узла: жирное и (или) курсивное. */
    public void setTextStyle(boolean bold, boolean italic) {
        this.bold = bold;
        this.italic = italic;
        for (Shape s : shape) {
            if (s instanceof TextShape t) {
                t.setUserStyle(bold, italic);
            }
        }
    }

    @Override
    public void setTexts(String[] texts) {
        updateTexts(texts);
        updateShapes(size);
        notifyConnectedElements();
    }

    @Override
    public Point2D getPosition() {
        return position;
    }

    @Override
    public void setPosition(Point2D position) {
        this.position = position;
        notifyConnectedElements();
    }

    @Override
    public Point2D getSize() {
        return size;
    }

    @Override
    public void setSize(Point2D size) {
        updateShapes(size);
        this.size = size;
        notifyConnectedElements();
    }

    @Override
    public String toString() {
        return "DiagramNode{"
                + "type='" + type + '\''
                + ", text='" + Arrays.deepToString(texts) + '\''
                + ", position=" + position
                + ", size=" + size
                + ", connectedElements Size=" + connectedElements.size()
                + '}';
    }

    @Override
    public DiagramElement clone() {
        ArrayList<DiagramElement> connectedCopy = null;
        if (connectedElements != null) {
            connectedCopy = new ArrayList<>();
            for (DiagramElement element : connectedElements) {
                connectedCopy.add(element != null ? element.clone() : null);
            }
        }
        DiagramNode copy = new DiagramNode(
                this.type,
                this.texts,
                new Point2D(this.position.getX(), this.position.getY()),
                new Point2D(this.size.getX(), this.size.getY()),
                new Point2D(this.baseSize.getX(), this.baseSize.getY()),
                connectedCopy
        );
        if (bold || italic) {
            copy.setTextStyle(bold, italic);
        }
        return copy;
    }

    @Override
    public Shape[] getShape() {
        Shape[] copy = new Shape[shape.length];
        for (int i = 0; i < shape.length; i++) {
            copy[i] = shape[i].clone();
        }
        return copy;
    }

}
