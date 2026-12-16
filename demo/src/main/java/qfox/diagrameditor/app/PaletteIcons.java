package qfox.diagrameditor.app;

import java.util.List;

import javafx.geometry.Bounds;
import javafx.geometry.Point2D;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.layout.Pane;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.paint.Paint;
import javafx.scene.shape.Rectangle;
import javafx.scene.transform.Scale;

import qfox.diagrameditor.elementShapes.ConnectorShape;
import qfox.diagrameditor.elementShapes.ConnectorStyle;
import qfox.diagrameditor.elementShapes.Shape;
import qfox.diagrameditor.elementShapes.ShapesFactory;
import qfox.diagrameditor.elementShapes.TextShape;

/**
 * Миниатюры элементов для палитры: рисуются теми же фигурами, что и на холсте,
 * и вписываются в небольшой белый жетон, читаемый в обеих темах.
 */
public final class PaletteIcons {

    private static final double WIDTH = 38;
    private static final double HEIGHT = 24;
    private static final double INNER_WIDTH = 32;
    private static final double INNER_HEIGHT = 18;

    private PaletteIcons() {
    }

    public static Node forType(String type) {
        StackPane tile = new StackPane();
        tile.getStyleClass().add("palette-icon");
        tile.setMinSize(WIDTH, HEIGHT);
        tile.setPrefSize(WIDTH, HEIGHT);
        tile.setMaxSize(WIDTH, HEIGHT);
        tile.setMouseTransparent(true);

        Node picture;
        boolean savedDark = qfox.diagrameditor.elementShapes.CanvasPalette.isDark();
        qfox.diagrameditor.elementShapes.CanvasPalette.setDark(false);   // миниатюры всегда рисуются для светлой темы
        try {
            picture = ShapesFactory.isConnectorType(type) ? connectorPicture(type) : nodePicture(type);
        } catch (RuntimeException ex) {
            picture = null;
        } finally {
            qfox.diagrameditor.elementShapes.CanvasPalette.setDark(savedDark);
        }
        if (picture == null) {
            picture = textPicture(type);
        }
        tile.getChildren().add(picture);
        return tile;
    }

    private static Node nodePicture(String type) {
        Shape[] shapes = ShapesFactory.createShapeGroupByName(type);
        if (shapes == null) {
            return null;
        }
        Group content = new Group();
        for (Shape shape : shapes) {
            if (shape instanceof TextShape) {
                continue;               // подписи в миниатюре не читаются — оставляем только контур
            }
            Node rendered = shape.render(Point2D.ZERO);
            if (rendered != null) {
                content.getChildren().add(rendered);
            }
        }
        if (content.getChildren().isEmpty()) {
            return null;
        }
        return fit(content);
    }

    private static Node connectorPicture(String type) {
        ConnectorStyle style = ShapesFactory.connectorStyle(type);
        if (style == null) {
            return null;
        }
        ConnectorShape line = new ConnectorShape(style.dashed(), style.dotted(), style.start(), style.end());
        List<Point2D> points = style.orthogonal()
                ? List.of(new Point2D(4, 20), new Point2D(28, 20), new Point2D(28, 8), new Point2D(70, 8))
                : List.of(new Point2D(4, 12), new Point2D(70, 12));
        line.setPoints(points);
        line.setHops(List.of());
        Node rendered = line.render(Point2D.ZERO);
        if (rendered == null) {
            return null;
        }
        return fit(new Group(rendered));
    }

    /** Вписывает группу фигур в область миниатюры, сохраняя пропорции и толщину обводки. */
    private static Node fit(Group content) {
        Bounds bounds = content.getBoundsInLocal();
        if (bounds.getWidth() <= 0 || bounds.getHeight() <= 0) {
            return null;
        }
        double scale = Math.min(INNER_WIDTH / bounds.getWidth(), INNER_HEIGHT / bounds.getHeight());
        scale = Math.min(scale, 1.0);
        if (scale <= 0) {
            return null;
        }
        restoreStroke(content, scale);

        double cx = bounds.getMinX() + bounds.getWidth() / 2;
        double cy = bounds.getMinY() + bounds.getHeight() / 2;
        content.getTransforms().add(new Scale(scale, scale, cx, cy));
        content.setTranslateX(INNER_WIDTH / 2 - cx);
        content.setTranslateY(INNER_HEIGHT / 2 - cy);

        Pane canvas = new Pane(content);
        canvas.setMinSize(INNER_WIDTH, INNER_HEIGHT);
        canvas.setPrefSize(INNER_WIDTH, INNER_HEIGHT);
        canvas.setMaxSize(INNER_WIDTH, INNER_HEIGHT);
        canvas.setMouseTransparent(true);
        return canvas;
    }

    /** При сильном уменьшении обводка становится тоньше пикселя — компенсируем её масштабом. */
    private static void restoreStroke(Node node, double scale) {
        if (node instanceof javafx.scene.shape.Shape shape) {
            Paint stroke = shape.getStroke();
            if (stroke != null && !Color.TRANSPARENT.equals(stroke) && shape.getStrokeWidth() > 0) {
                shape.setStrokeWidth(Math.max(shape.getStrokeWidth(), 1.05 / scale));
            }
        } else if (node instanceof Parent parent) {
            for (Node child : parent.getChildrenUnmodifiable()) {
                restoreStroke(child, scale);
            }
        }
    }

    /** Значок для текстовых элементов, у которых нет контура: строки текста. */
    private static Node textPicture(String type) {
        Pane pane = new Pane();
        pane.setMinSize(INNER_WIDTH, INNER_HEIGHT);
        pane.setPrefSize(INNER_WIDTH, INNER_HEIGHT);
        pane.setMaxSize(INNER_WIDTH, INNER_HEIGHT);
        Color ink = Color.web("#2b3440");
        boolean vertical = type != null && type.toLowerCase().contains("повёрн");
        boolean left = type != null && type.contains("слева");
        boolean right = type != null && type.contains("справа");
        if (vertical) {
            double[] heights = {12, 16, 10};
            for (int i = 0; i < heights.length; i++) {
                Rectangle bar = new Rectangle(8 + i * 6, (INNER_HEIGHT - heights[i]) / 2, 2.2, heights[i]);
                bar.setFill(ink);
                pane.getChildren().add(bar);
            }
        } else {
            double[] widths = {24, 28, 18};
            for (int i = 0; i < widths.length; i++) {
                double w = widths[i];
                double x = left ? 2 : right ? INNER_WIDTH - 2 - w : (INNER_WIDTH - w) / 2;
                Rectangle bar = new Rectangle(x, 4 + i * 4.5, w, 2.2);
                bar.setFill(ink);
                pane.getChildren().add(bar);
            }
        }
        pane.setMouseTransparent(true);
        return pane;
    }
}
