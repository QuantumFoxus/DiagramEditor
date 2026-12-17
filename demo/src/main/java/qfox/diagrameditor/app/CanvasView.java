package qfox.diagrameditor.app;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

import qfox.diagrameditor.elementShapes.ConnectorShape;
import qfox.diagrameditor.elementShapes.LinkTextShape;
import qfox.diagrameditor.elementShapes.Shape;
import qfox.diagrameditor.elementShapes.ShapesFactory;
import qfox.diagrameditor.elementShapes.TextShape;
import qfox.diagrameditor.elements.ConnectorAligner;
import qfox.diagrameditor.elements.ConnectorState;
import qfox.diagrameditor.elements.DiagramConnector;
import qfox.diagrameditor.elements.DiagramElement;
import qfox.diagrameditor.elements.DiagramNode;
import qfox.diagrameditor.imp.NodeFit;
import javafx.application.Platform;
import javafx.geometry.Point2D;
import javafx.geometry.Pos;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.Pane;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Polyline;
import javafx.scene.shape.Rectangle;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.shape.StrokeLineJoin;

public class CanvasView {

    private static final double SELECTION_POLYGON_OFFSET = 10;
    private static final double SNAP_DISTANCE = 8;       // на таком расстоянии конец связи «прилипает» к узлу
    private static final double POINT_MERGE_DISTANCE = 6; // точка, отпущенная на другой точке излома, сливается с ней
    private static final double CONNECTOR_HIT_WIDTH = 20; // ширина полосы захвата связи на экране, px (не зависит от масштаба)
    private static final double MARQUEE_MIN = 4;          // с какого сдвига мыши начинается выделение областью
    private static final Color MARQUEE_BLUE_FILL = Color.rgb(47, 127, 209, 0.20);
    private static final Color MARQUEE_BLUE_STROKE = Color.rgb(47, 127, 209, 0.90);
    private static final Color MARQUEE_GREEN_FILL = Color.rgb(46, 160, 67, 0.22);
    private static final Color MARQUEE_GREEN_STROKE = Color.rgb(46, 160, 67, 0.90);

    /** Что редактируется перетаскиванием маркера. */
    private enum Edit { NONE, END_FROM, END_TO, POINT, LABEL }

    /** Угол, за который растягивается блок. */
    private enum Corner { TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT }

    private DiagramElement selectedElement;
    private final Set<DiagramElement> selectedElements = new LinkedHashSet<>();
    private final Map<DiagramElement, StackPane> selectionBadges = new LinkedHashMap<>();
    private final Map<DiagramNode, Rectangle> multiOutlines = new LinkedHashMap<>();
    private Group resizePreview;         // полупрозрачный предпросмотр растягиваемого элемента
    private javafx.scene.shape.Shape selectionRect;
    private Circle selectedFrom;
    private Circle selectedTo;
    private Circle selectedTopRight;
    private Circle selectedBottomLeft;
    private final List<Circle> pointHandles = new ArrayList<>();
    private long suppressContextMenuUntil;   // после ПКМ по точке излома меню не показывается
    private DiagramElement draggedElement;
    private final Map<DiagramElement, List<Node>> elementNodes = new HashMap<>();
    private final Set<Node> linkLabels = Collections.newSetFromMap(new IdentityHashMap<>());   // подписи связей: рисуются над узлами
    private final Set<Polyline> connectorHits = Collections.newSetFromMap(new IdentityHashMap<>()); // полосы захвата связей
    private double zoom = 1.0;             // масштаб холста: ширина полосы захвата задаётся в экранных пикселях
    private Pane canvasPane;
    private List<DiagramElement> elements = List.of();

    private Point2D dragOrigin;          // положение узла до перетаскивания
    private double dragTranslateX;       // накопленный сдвиг узла при перетаскивании
    private double dragTranslateY;
    private final Map<DiagramConnector, ConnectorState> dragConnectorOrigins = new IdentityHashMap<>();
    private double dragStartX;
    private double dragStartY;
    private double gridSize = 0;
    private boolean gridVisible = true;

    // групповое перетаскивание выбранных элементов
    private boolean groupDrag;
    private final Map<DiagramNode, Point2D> groupOrigins = new IdentityHashMap<>();
    private final Map<DiagramConnector, ConnectorState> groupConnectorOrigins = new IdentityHashMap<>();
    private final Map<DiagramConnector, Point2D> groupConnectorStarts = new IdentityHashMap<>();
    private final Map<DiagramConnector, ConnectorState> groupAlignedOrigins = new IdentityHashMap<>();
    private Point2D groupDelta = Point2D.ZERO;
    private DiagramNode groupRefNode;

    // выделение областью
    private boolean marqueeActive;
    private boolean marqueeDragging;
    private Point2D marqueeStart;
    private Point2D marqueeCurrent;
    private Rectangle marqueeRect;

    private CanvasListener listener;
    private Supplier<String> linkTool;   // тип связи, которую нужно провести мышью; null — инструмент не активен

    private DiagramConnector pendingLink;                  // связь, которую проводят мышью
    private Point2D linkStart;                             // точка холста, где связь начата
    private final List<Node> pendingLinkNodes = new ArrayList<>();

    private Edit edit = Edit.NONE;
    private DiagramConnector editedConnector;
    private ConnectorState editBefore;                     // состояние связи до редактирования (для отмены)
    private int editIndex;                                 // номер промежуточной точки или подписи

    // редактирование текста прямо на блоке
    private TextArea inlineEditor;
    private DiagramNode inlineNode;
    private int inlineTextIndex;
    private String[] inlineBeforeTexts;
    private Point2D inlineBeforeSize;
    private boolean inlineClosing;

    public CanvasView() {
    }

    public void setListener(CanvasListener listener) {
        this.listener = listener;
    }

    /** Пока поставщик возвращает тип связи, нажатие на холсте начинает проводить новую связь. */
    public void setLinkTool(Supplier<String> linkTool) {
        this.linkTool = linkTool;
    }

    /** Поглощает одно контекстное меню сразу после правого щелчка по точке излома. */
    public boolean consumeContextMenuSuppression() {
        if (System.nanoTime() < suppressContextMenuUntil) {
            suppressContextMenuUntil = 0;
            return true;
        }
        return false;
    }

    /** Цель события — маркер выделения/точка/угол, а не элемент схемы. */
    public boolean isCanvasMarkerTarget(Object target) {
        if (!(target instanceof Node node)) {
            return false;
        }
        for (Node n = node; n != null; n = n.getParent()) {
            if ("canvas-marker".equals(n.getUserData())) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ отрисовка

    public void render(Pane pane, List<DiagramElement> elements) {
        if (canvasPane != pane) {
            attach(pane);
        }
        discardInlineEdit();
        this.elements = elements;
        removeResizePreview();
        canvasPane.getChildren().clear();
        elementNodes.clear();
        linkLabels.clear();
        connectorHits.clear();
        pendingLinkNodes.clear();
        drawGrid();

        List<DiagramConnector> connectors = new ArrayList<>();
        for (DiagramElement element : elements) {
            if (element instanceof DiagramConnector dc) {
                dc.invalidate();                // положение узлов могло измениться
                connectors.add(dc);
            }
        }

        Map<DiagramConnector, List<Point2D>> hops = computeHops(connectors);
        for (DiagramConnector dc : connectors) {
            addNodes(dc, buildConnectorNodes(dc, hops.getOrDefault(dc, List.of())), canvasPane.getChildren().size());
        }
        for (DiagramElement element : elements) {
            if (!(element instanceof DiagramConnector)) {
                renderNode(element);
            }
        }
        for (DiagramConnector dc : connectors) {
            raiseLabels(elementNodes.get(dc));
        }
        if (pendingLink != null) {
            drawPendingLink();
        }

        updateSelection();
    }

    private void attach(Pane pane) {
        canvasPane = pane;

        // щелчок мимо редактора текста на блоке завершает правку
        canvasPane.addEventFilter(MouseEvent.MOUSE_PRESSED, e -> {
            if (inlineEditor != null) {
                Node pick = e.getPickResult() == null ? null : e.getPickResult().getIntersectedNode();
                if (!isEditorTarget(pick)) {
                    finishInlineEdit();
                    e.consume();
                }
            }
        });

        // проведение связи: нажать в начале (на узле или на холсте) и отпустить в конце
        canvasPane.addEventFilter(MouseEvent.MOUSE_PRESSED, e -> {
            String type = linkTool == null ? null : linkTool.get();
            if (e.getButton() == MouseButton.PRIMARY && type != null && ShapesFactory.isConnectorType(type)) {
                beginLink(e, type);
                e.consume();
            }
        });
        canvasPane.addEventFilter(MouseEvent.MOUSE_DRAGGED, e -> {
            if (pendingLink != null) {
                updateLink(e);
                e.consume();
            }
        });
        canvasPane.addEventFilter(MouseEvent.MOUSE_RELEASED, e -> {
            if (pendingLink != null) {
                finishLink(e);
                e.consume();
            }
        });

        // выделение областью: протяжка мышью по пустому месту холста без активного инструмента
        canvasPane.addEventFilter(MouseEvent.MOUSE_PRESSED, e -> {
            if (e.getButton() != MouseButton.PRIMARY || e.getTarget() != canvasPane || toolActive()) {
                return;
            }
            marqueeActive = true;
            marqueeDragging = false;
            marqueeStart = canvasPoint(e);
            marqueeCurrent = marqueeStart;
        });
        canvasPane.addEventFilter(MouseEvent.MOUSE_DRAGGED, e -> {
            if (!marqueeActive) {
                return;
            }
            Point2D p = canvasPoint(e);
            marqueeCurrent = p;
            if (!marqueeDragging) {
                if (marqueeStart.distance(p) < MARQUEE_MIN) {
                    return;
                }
                marqueeDragging = true;
                marqueeRect = new Rectangle();
                marqueeRect.setMouseTransparent(true);
                marqueeRect.setManaged(false);
                canvasPane.getChildren().add(marqueeRect);
            }
            updateMarqueeRect();
            e.consume();
        });
        canvasPane.addEventFilter(MouseEvent.MOUSE_RELEASED, e -> {
            if (!marqueeActive) {
                return;
            }
            marqueeActive = false;
            if (e.getButton() != MouseButton.PRIMARY) {
                removeMarquee();
                marqueeDragging = false;
                return;
            }
            if (!marqueeDragging) {
                unselect();                 // простой щелчок по пустому месту снимает выделение
                return;
            }
            Point2D end = canvasPoint(e);
            marqueeCurrent = end;
            updateMarqueeRect();
            // влево (справа налево) — зелёное выделение касанием; вправо (слева направо) — синее, только целиком внутри
            boolean crossing = end.getX() < marqueeStart.getX();
            List<DiagramElement> found = elementsInMarquee(crossing);
            removeMarquee();
            marqueeDragging = false;
            if (found.isEmpty()) {
                unselect();
            } else {
                selectMultiple(found);
            }
            e.consume();
        });
    }

    private boolean toolActive() {
        return linkTool != null && linkTool.get() != null;
    }

    private void updateMarqueeRect() {
        if (marqueeRect == null || marqueeStart == null || marqueeCurrent == null) {
            return;
        }
        double left = Math.min(marqueeStart.getX(), marqueeCurrent.getX());
        double top = Math.min(marqueeStart.getY(), marqueeCurrent.getY());
        double width = Math.abs(marqueeCurrent.getX() - marqueeStart.getX());
        double height = Math.abs(marqueeCurrent.getY() - marqueeStart.getY());
        boolean leftward = marqueeCurrent.getX() < marqueeStart.getX();
        marqueeRect.setX(left);
        marqueeRect.setY(top);
        marqueeRect.setWidth(width);
        marqueeRect.setHeight(height);
        marqueeRect.setFill(leftward ? MARQUEE_GREEN_FILL : MARQUEE_BLUE_FILL);
        marqueeRect.setStroke(leftward ? MARQUEE_GREEN_STROKE : MARQUEE_BLUE_STROKE);
        marqueeRect.setStrokeWidth(1.5 / Math.max(0.05, zoom));
    }

    private void removeMarquee() {
        if (marqueeRect != null) {
            canvasPane.getChildren().remove(marqueeRect);
            marqueeRect = null;
        }
    }

    /** Элементы, попавшие в рамку: crossing — всё, чего коснулась рамка; иначе — только целиком внутри. */
    private List<DiagramElement> elementsInMarquee(boolean crossing) {
        double left = Math.min(marqueeStart.getX(), marqueeCurrent.getX());
        double right = Math.max(marqueeStart.getX(), marqueeCurrent.getX());
        double top = Math.min(marqueeStart.getY(), marqueeCurrent.getY());
        double bottom = Math.max(marqueeStart.getY(), marqueeCurrent.getY());
        double eps = 0.01;
        List<DiagramElement> found = new ArrayList<>();
        for (DiagramElement element : elements) {
            if (element instanceof DiagramNode node) {
                Point2D pos = node.getPosition();
                Point2D size = node.getSize();
                double x1 = pos.getX(), y1 = pos.getY();
                double x2 = x1 + size.getX(), y2 = y1 + size.getY();
                boolean inside = x1 >= left - eps && y1 >= top - eps && x2 <= right + eps && y2 <= bottom + eps;
                boolean touches = !(x2 < left - eps || x1 > right + eps || y2 < top - eps || y1 > bottom + eps);
                if (crossing ? touches : inside) {
                    found.add(node);
                }
            } else if (element instanceof DiagramConnector dc) {
                List<Point2D> pts = dc.route();
                boolean inside = !pts.isEmpty();
                for (Point2D p : pts) {
                    if (p.getX() < left - eps || p.getX() > right + eps
                            || p.getY() < top - eps || p.getY() > bottom + eps) {
                        inside = false;
                        break;
                    }
                }
                boolean touches = false;
                if (crossing) {
                    if (pts.size() == 1) {
                        Point2D p = pts.get(0);
                        touches = p.getX() >= left - eps && p.getX() <= right + eps
                                && p.getY() >= top - eps && p.getY() <= bottom + eps;
                    }
                    for (int i = 1; i < pts.size() && !touches; i++) {
                        touches = segmentIntersectsRect(pts.get(i - 1), pts.get(i), left, top, right, bottom);
                    }
                }
                if (crossing ? touches : inside) {
                    found.add(dc);
                }
            }
        }
        return found;
    }

    private static boolean segmentIntersectsRect(Point2D a, Point2D b, double left, double top, double right, double bottom) {
        double x0 = a.getX(), y0 = a.getY();
        double dx = b.getX() - x0, dy = b.getY() - y0;
        double t0 = 0, t1 = 1;
        double[] p = {-dx, dx, -dy, dy};
        double[] q = {x0 - left, right - x0, y0 - top, bottom - y0};
        for (int i = 0; i < 4; i++) {
            if (p[i] == 0) {
                if (q[i] < 0) {
                    return false;
                }
            } else {
                double r = q[i] / p[i];
                if (p[i] < 0) {
                    if (r > t1) {
                        return false;
                    }
                    if (r > t0) {
                        t0 = r;
                    }
                } else {
                    if (r < t0) {
                        return false;
                    }
                    if (r < t1) {
                        t1 = r;
                    }
                }
            }
        }
        return true;
    }

    private void renderNode(DiagramElement element) {
        ArrayList<Node> nodes = buildNodeNodes(element);
        canvasPane.getChildren().addAll(nodes);
        elementNodes.put(element, nodes);
    }

    /** Фигуры узла с обработчиками мыши; номер фигуры нужен для выбора редактируемого поля текста. */
    private ArrayList<Node> buildNodeNodes(DiagramElement element) {
        ArrayList<Node> nodes = new ArrayList<>();
        Shape[] shapes = element.getShape();
        for (int shapeIndex = 0; shapeIndex < shapes.length; shapeIndex++) {
            Node node = shapes[shapeIndex].render(element.getPosition());
            if (node == null) {
                continue;
            }
            node.setPickOnBounds(false);
            nodes.add(node);
            makeInteractive(node, element, shapeIndex);
        }
        return nodes;
    }

    /** Узлы одной связи: невидимая полоса для выбора щелчком, линия с наконечниками и подписи. */
    private List<Node> buildConnectorNodes(DiagramConnector dc, List<Point2D> hops) {
        dc.setHops(hops);                   // основная подпись не должна закрывать «мостики»
        ArrayList<Node> nodes = new ArrayList<>();
        List<Point2D> pts = dc.route();

        Polyline hit = new Polyline(coords(pts));
        hit.setFill(null);
        hit.setStroke(Color.TRANSPARENT);
        hit.setStrokeWidth(hitWidth());
        hit.setStrokeLineJoin(StrokeLineJoin.ROUND);
        hit.setStrokeLineCap(StrokeLineCap.ROUND);
        hit.setPickOnBounds(false);
        hit.setUserData(dc);
        connectorHits.add(hit);
        hit.setOnMouseClicked(e -> {
            if (e.getButton() != MouseButton.PRIMARY) {
                return;
            }
            if (e.isControlDown()) {
                toggleSelection(dc);
                e.consume();
                return;
            }
            if (e.getClickCount() == 2) {
                // двойной щелчок по линии ставит точку излома — на самой линии, форма линии не меняется
                ConnectorState before = dc.saveState();
                dc.insertPointAt(canvasPoint(e));
                if (listener != null) {
                    listener.onConnectorEdited(dc, before);
                }
            } else {
                select(dc);
            }
            e.consume();
        });
        nodes.add(hit);

        for (Shape s : dc.getShape()) {
            if (s instanceof ConnectorShape cs) {
                cs.setHops(hops);
                cs.setHighlighted(isSelected(dc));
            }
            Node node = s.render(dc.getPosition());
            if (node == null) {
                continue;
            }
            if (s instanceof ConnectorShape) {
                // видимая линия и наконечники не ловят мышь: щелчок по ним доходит до полосы захвата
                node.setMouseTransparent(true);
            }
            node.setPickOnBounds(false);
            nodes.add(node);
            if (s instanceof LinkTextShape ts) {
                linkLabels.add(node);
                makeLabelDraggable(node, dc, ts.getIndex());
            }
        }
        return nodes;
    }

    private void addNodes(DiagramConnector dc, List<Node> nodes, int index) {
        canvasPane.getChildren().addAll(index, nodes);
        elementNodes.put(dc, nodes);        // иначе при перетаскивании старая линия не будет снята с холста
    }

    /** Перерисовывает одну связь на прежнем месте (под узлами) — при перетаскивании узла или маркера. */
    private void redrawConnector(DiagramConnector dc) {
        List<Node> old = elementNodes.get(dc);
        if (old != null) {
            canvasPane.getChildren().removeAll(old);
            linkLabels.removeAll(old);
            connectorHits.removeAll(old);
        }
        if (!elements.contains(dc)) {
            elementNodes.remove(dc);        // связь удалена из модели — старые узлы сняты, новую не рисуем
            return;
        }
        // «мостики» пересчитываются: при переносе узлов и концов пересечения с другими связями меняются
        List<DiagramConnector> all = new ArrayList<>();
        for (DiagramElement element : elements) {
            if (element instanceof DiagramConnector other) {
                all.add(other);
            }
        }
        List<Node> nodes = buildConnectorNodes(dc, computeHops(all).getOrDefault(dc, List.of()));
        int index = firstNodeIndex();
        for (Node node : nodes) {
            canvasPane.getChildren().add(index++, node);
        }
        raiseLabels(nodes);
        elementNodes.put(dc, nodes);
    }

    /** Подписи связи — над узлами диаграммы (но под маркерами выделения): занесённая на фигуру подпись остаётся читаемой. */
    private void raiseLabels(List<Node> nodes) {
        for (Node node : nodes) {
            if (linkLabels.contains(node)) {
                canvasPane.getChildren().remove(node);
                canvasPane.getChildren().add(firstHandleIndex(), node);
            }
        }
    }

    /** Индекс, начиная с которого в холсте идут маркеры выделения. */
    private int firstHandleIndex() {
        List<Node> children = canvasPane.getChildren();
        for (int i = 0; i < children.size(); i++) {
            if (isHandle(children.get(i))) {
                return i;
            }
        }
        return children.size();
    }

    private boolean isHandle(Node node) {
        return node == selectionRect || node == selectedFrom || node == selectedTo
                || node == selectedTopRight || node == selectedBottomLeft || node == inlineEditor
                || pointHandles.contains(node) || multiOutlines.containsValue(node);
    }

    /** Индекс, начиная с которого в холсте идут узлы и маркеры выделения: связи вставляются перед ними. */
    private int firstNodeIndex() {
        List<Node> children = canvasPane.getChildren();
        for (int i = 0; i < children.size(); i++) {
            Object data = children.get(i).getUserData();
            if (data instanceof DiagramElement && !(data instanceof DiagramConnector)) {
                return i;                         // узел диаграммы
            }
            if (!(data instanceof DiagramElement) && !"grid".equals(data)) {
                return i;                         // маркер выделения
            }
        }
        return children.size();
    }

    /** «Мостики»: места, где горизонтальный участок одной связи пересекает вертикальный участок другой. */
    private Map<DiagramConnector, List<Point2D>> computeHops(List<DiagramConnector> connectors) {
        record Segment(DiagramConnector owner, boolean horizontal, double fixed, double min, double max) {
        }
        ArrayList<Segment> horizontal = new ArrayList<>();
        ArrayList<Segment> vertical = new ArrayList<>();
        for (DiagramConnector dc : connectors) {
            List<Point2D> pts = dc.route();
            for (int i = 1; i < pts.size(); i++) {
                Point2D a = pts.get(i - 1), b = pts.get(i);
                if (Math.abs(a.getY() - b.getY()) < 0.5 && Math.abs(a.getX() - b.getX()) > 1) {
                    horizontal.add(new Segment(dc, true, a.getY(), Math.min(a.getX(), b.getX()), Math.max(a.getX(), b.getX())));
                } else if (Math.abs(a.getX() - b.getX()) < 0.5 && Math.abs(a.getY() - b.getY()) > 1) {
                    vertical.add(new Segment(dc, false, a.getX(), Math.min(a.getY(), b.getY()), Math.max(a.getY(), b.getY())));
                }
            }
        }

        Map<DiagramConnector, List<Point2D>> hops = new HashMap<>();
        double margin = ConnectorShape.HOP + 3;
        for (Segment h : horizontal) {
            for (Segment v : vertical) {
                if (h.owner == v.owner) {
                    continue;
                }
                // точка пересечения должна отстоять от концов обоих участков: стыки линий мостиком не отмечаются
                if (v.fixed > h.min + margin && v.fixed < h.max - margin && h.fixed > v.min + margin && h.fixed < v.max - margin) {
                    hops.computeIfAbsent(h.owner, k -> new ArrayList<>()).add(new Point2D(v.fixed, h.fixed));
                }
            }
        }
        return hops;
    }

    // ------------------------------------------------------------------ проведение связи мышью

    private void beginLink(MouseEvent e, String type) {
        Point2D p = canvasPoint(e);
        linkStart = p;
        pendingLink = new DiagramConnector(type, p, p);
        DiagramNode node = findNodeNear(e.getSceneX(), e.getSceneY(), null);
        if (node != null) {
            pendingLink.attachFrom(node, node.anchorFor(p, null, gridSize));
        }
        drawPendingLink();
    }

    private void updateLink(MouseEvent e) {
        Point2D p = canvasPoint(e);
        if (pendingLink.getFromElement() instanceof DiagramNode from) {
            // сторона узла-источника выбирается заново: теперь видно, где окажется конец
            pendingLink.attachFrom(from, from.anchorFor(linkStart, p, gridSize));
        }
        DiagramNode node = findNodeNear(e.getSceneX(), e.getSceneY(), pendingLink);
        if (node != null && node != pendingLink.getFromElement()) {
            pendingLink.attachTo(node, node.anchorFor(p, pendingLink.startPoint(), gridSize));
        } else {
            pendingLink.detachTo(snap(p, gridSize));
        }
        drawPendingLink();
    }

    private void finishLink(MouseEvent e) {
        DiagramConnector link = pendingLink;
        pendingLink = null;
        if (link.getFromElement() == null && link.getToElement() == null && link.startPoint().distance(link.endPoint()) < 1) {
            // щелчок без протягивания: горизонтальная связь вправо, начальная длина равна шагу сетки
            double length = gridSize > 1 ? gridSize : 32;
            link.detachTo(new Point2D(link.startPoint().getX() + length, link.startPoint().getY()));
        }
        if (listener != null) {
            listener.onLinkCreated(link);
        }
    }

    /** Прерывает проведение связи (Esc или смена инструмента). */
    public void cancelLink() {
        pendingLink = null;
        if (canvasPane == null) {
            return;
        }
        canvasPane.getChildren().removeAll(pendingLinkNodes);
        connectorHits.removeAll(pendingLinkNodes);
        pendingLinkNodes.clear();
    }

    private void drawPendingLink() {
        canvasPane.getChildren().removeAll(pendingLinkNodes);
        connectorHits.removeAll(pendingLinkNodes);
        pendingLinkNodes.clear();
        pendingLinkNodes.addAll(buildConnectorNodes(pendingLink, List.of()));
        canvasPane.getChildren().addAll(pendingLinkNodes);
    }

    /** Ширина полосы захвата связи в координатах холста: на экране она всегда около CONNECTOR_HIT_WIDTH. */
    private double hitWidth() {
        return CONNECTOR_HIT_WIDTH / Math.max(0.05, zoom);
    }

    /** Масштаб холста влияет только на экранный размер зоны захвата связей, не на вид линии. */
    public void setZoom(double zoom) {
        if (!(zoom > 0) || !Double.isFinite(zoom)) {
            return;
        }
        this.zoom = zoom;
        double width = hitWidth();
        for (Polyline hit : connectorHits) {
            hit.setStrokeWidth(width);
        }
    }

    private Point2D canvasPoint(MouseEvent e) {
        return canvasPane.sceneToLocal(e.getSceneX(), e.getSceneY());
    }

    // ------------------------------------------------------------------ работа мышью с узлами

    private void makeInteractive(Node node, DiagramElement element, int shapeIndex) {
        node.setUserData(element);

        node.setOnMouseClicked(e -> {
            if (e.getButton() != MouseButton.PRIMARY) {
                return;
            }
            if (e.isControlDown()) {
                toggleSelection(element);   // Ctrl+щелчок добавляет элемент в выделение или убирает его
                e.consume();
                return;
            }
            if (e.getClickCount() == 2) {
                select(element);
                if (listener != null) {
                    listener.onElementDoubleClicked(element);
                }
                if (element instanceof DiagramNode diagramNode) {
                    startInlineEdit(diagramNode, shapeIndex, canvasPoint(e));
                }
            } else if (!(selectedElements.contains(element) && selectedElements.size() > 1)) {
                select(element);            // щелчок по одному из группы сохраняет групповое выделение
            }
            e.consume();
        });

        node.setOnMousePressed(e -> {
            if (e.getButton() != MouseButton.PRIMARY) {
                return;
            }
            if (inlineEditor != null) {
                finishInlineEdit();
                e.consume();
                return;
            }
            if (e.isControlDown()) {
                return;                     // выделение переключит щелчок, перетаскивание не начинается
            }
            dragStartX = e.getSceneX();
            dragStartY = e.getSceneY();
            if (element instanceof DiagramNode diagramNode) {
                if (selectedElements.contains(diagramNode) && selectedElements.size() > 1) {
                    beginGroupDrag(diagramNode);
                } else {
                    select(diagramNode);
                    groupDrag = false;
                    draggedElement = diagramNode;
                    dragOrigin = diagramNode.getPosition();
                    dragTranslateX = 0;
                    dragTranslateY = 0;
                    dragConnectorOrigins.clear();
                    for (DiagramElement connected : diagramNode.getConnectedElements()) {
                        if (connected instanceof DiagramConnector dc) {
                            dragConnectorOrigins.put(dc, dc.saveState());
                        }
                    }
                }
            }
            e.consume();
        });

        node.setOnMouseDragged(e -> {
            if (draggedElement != element) {
                return;
            }
            Point2D d = dragDelta(e);
            if (groupDrag) {
                moveGroupView(d);
            } else {
                moveNodeView(element, d.getX(), d.getY());
            }
            e.consume();
        });

        node.setOnMouseReleased(e -> {
            if (draggedElement != element) {
                return;
            }
            draggedElement = null;
            if (groupDrag) {
                finishGroupDrag();
            } else {
                finishNodeMove(element);
            }
            e.consume();
        });
    }

    // ------------------------------------------------------------------ редактирование текста на блоке

    private int textIndexForShape(DiagramNode node, int shapeIndex) {
        Shape[] shapes = node.getShape();
        int textIndex = 0;
        int firstText = -1;
        for (int i = 0; i < shapes.length; i++) {
            if (shapes[i] instanceof TextShape) {
                if (firstText < 0) {
                    firstText = textIndex;
                }
                if (i == shapeIndex) {
                    return textIndex;
                }
                textIndex++;
            }
        }
        return firstText;
    }

    /** Поле текста под точкой щелчка: при клике по пустому месту поля выбирается именно оно, а не первое. */
    private int textIndexAtPoint(DiagramNode node, int shapeIndex, Point2D clickPoint) {
        if (clickPoint != null) {
            int bestIndex = -1;
            double bestArea = Double.MAX_VALUE;
            int textIndex = 0;
            Point2D nodePos = node.getPosition();
            for (Shape shape : node.getShape()) {
                if (shape instanceof TextShape text) {
                    double w = Math.abs(text.getSize().getX());
                    double h = Math.abs(text.getSize().getY());
                    double x = nodePos.getX() + text.getPos().getX();
                    double y = nodePos.getY() + text.getPos().getY();
                    double left = x, top = y, right = x + w, bottom = y + h;
                    if (Math.abs(Math.abs(text.getRotate()) - 90) < 1e-6) {
                        double cx = x + w / 2, cy = y + h / 2;
                        left = cx - h / 2;
                        right = cx + h / 2;
                        top = cy - w / 2;
                        bottom = cy + w / 2;
                    }
                    if (left < right && top < bottom && clickPoint.getX() >= left - 0.5
                            && clickPoint.getX() <= right + 0.5 && clickPoint.getY() >= top - 0.5
                            && clickPoint.getY() <= bottom + 0.5) {
                        double area = w * h;
                        if (area < bestArea) {
                            bestArea = area;
                            bestIndex = textIndex;
                        }
                    }
                    textIndex++;
                }
            }
            if (bestIndex >= 0) {
                return bestIndex;
            }
        }
        int byShape = textIndexForShape(node, shapeIndex);
        return byShape >= 0 ? byShape : 0;
    }

    private TextShape textShapeFor(DiagramNode node, int textIndex) {
        if (textIndex < 0) {
            return null;
        }
        int index = 0;
        for (Shape shape : node.getShape()) {
            if (shape instanceof TextShape text) {
                if (index == textIndex) {
                    return text;
                }
                index++;
            }
        }
        return null;
    }

    private boolean isEditorTarget(Node target) {
        for (Node n = target; n != null; n = n.getParent()) {
            if (n == inlineEditor) {
                return true;
            }
        }
        return false;
    }

    private void raiseInlineEditor() {
        if (inlineEditor != null && canvasPane != null) {
            canvasPane.getChildren().remove(inlineEditor);
            canvasPane.getChildren().add(inlineEditor);
        }
    }

    private void positionInlineEditor() {
        if (inlineEditor == null || inlineNode == null) {
            return;
        }
        Point2D nodePos = inlineNode.getPosition();
        double x = nodePos.getX(), y = nodePos.getY();
        double w = Math.max(24, inlineNode.getSize().getX());
        double h = Math.max(20, inlineNode.getSize().getY());
        double rotate = 0;
        TextShape text = textShapeFor(inlineNode, inlineTextIndex);
        if (text != null) {
            x += text.getPos().getX();
            y += text.getPos().getY();
            double tw = Math.max(1, Math.abs(text.getSize().getX()));
            double th = Math.max(1, Math.abs(text.getSize().getY()));
            rotate = text.getRotate();
            if (Math.abs(rotate) == 90) {
                // повёрнутая надпись занимает габарит с переставленными сторонами
                double cx = x + tw / 2, cy = y + th / 2;
                w = Math.max(24, th);
                h = Math.max(20, tw);
                x = cx - w / 2;
                y = cy - h / 2;
            } else {
                w = Math.max(24, tw);
                h = Math.max(20, th);
            }
        }
        inlineEditor.setRotate(rotate);
        inlineEditor.setLayoutX(x);
        inlineEditor.setLayoutY(y);
        inlineEditor.setPrefWidth(w);
        inlineEditor.setPrefHeight(h);
        inlineEditor.setMaxSize(w, h);
    }

    private void startInlineEdit(DiagramNode node, int shapeIndex) {
        startInlineEdit(node, shapeIndex, null);
    }

    private void startInlineEdit(DiagramNode node, int shapeIndex, Point2D clickPoint) {
        if (inlineEditor != null) {
            finishInlineEdit();
        }
        String[] texts = node.getTexts();
        if (texts == null || texts.length == 0) {
            return;
        }
        int textIndex = textIndexAtPoint(node, shapeIndex, clickPoint);
        if (textIndex < 0 || textIndex >= texts.length) {
            textIndex = 0;
        }
        inlineNode = node;
        inlineTextIndex = textIndex;
        inlineBeforeTexts = texts.clone();
        inlineBeforeSize = node.getSize();
        inlineClosing = false;

        TextArea area = new TextArea(texts[textIndex] == null ? "" : texts[textIndex]);
        inlineEditor = area;
        area.getStyleClass().add("inline-editor");
        area.setWrapText(true);
        area.setMinSize(0, 0);
        TextShape textShape = textShapeFor(node, textIndex);
        if (textShape != null) {
            area.setFont(textShape.getFont());
        }
        area.textProperty().addListener((obs, oldText, newText) -> {
            if (inlineEditor == area && !inlineClosing) {
                applyInlineText(newText);
            }
        });
        area.addEventFilter(KeyEvent.KEY_PRESSED, ev -> {
            if (inlineEditor != area) {
                return;
            }
            if (ev.getCode() == KeyCode.ESCAPE) {
                cancelInlineEdit();
                ev.consume();
            } else if (ev.isControlDown() && ev.getCode() == KeyCode.ENTER) {
                finishInlineEdit();
                ev.consume();
            }
        });
        area.focusedProperty().addListener((obs, was, now) -> {
            if (!now && inlineEditor == area && !inlineClosing) {
                Platform.runLater(() -> {
                    if (inlineEditor == area) {
                        finishInlineEdit();
                    }
                });
            }
        });
        canvasPane.getChildren().add(area);
        positionInlineEditor();
        area.toFront();
        Platform.runLater(() -> {
            if (inlineEditor == area) {
                area.requestFocus();
                area.selectAll();
            }
        });
    }

    /** Живое изменение текста: блок сразу подстраивается под надпись при каждом вводе. */
    private void applyInlineText(String value) {
        if (inlineNode == null || inlineEditor == null || inlineClosing) {
            return;
        }
        String[] current = inlineBeforeTexts.clone();
        current[inlineTextIndex] = value == null ? "" : value;
        inlineNode.setSize(inlineBeforeSize);
        inlineNode.setTexts(current);
        Point2D fitted = NodeFit.fitSize(inlineNode, inlineBeforeSize);
        inlineNode.setSize(fitted);
        refreshNodeView(inlineNode);
    }

    /** Перерисовывает один узел и его связи, не трогая открытый поверх блока редактор текста. */
    private void refreshNodeView(DiagramNode node) {
        List<Node> old = elementNodes.get(node);
        int index = -1;
        if (old != null && !old.isEmpty()) {
            index = canvasPane.getChildren().indexOf(old.get(0));
            canvasPane.getChildren().removeAll(old);
        }
        ArrayList<Node> fresh = buildNodeNodes(node);
        if (index < 0 || index > canvasPane.getChildren().size()) {
            index = firstNodeIndex();
        }
        canvasPane.getChildren().addAll(index, fresh);
        elementNodes.put(node, fresh);
        for (DiagramElement connected : new ArrayList<>(node.getConnectedElements())) {
            if (connected instanceof DiagramConnector dc && elements.contains(dc)) {
                redrawConnector(dc);
            }
        }
        updateSelection();
        raiseInlineEditor();
        positionInlineEditor();
    }

    private void finishInlineEdit() {
        if (inlineEditor == null) {
            return;
        }
        TextArea editor = inlineEditor;
        DiagramNode node = inlineNode;
        String[] beforeTexts = inlineBeforeTexts;
        Point2D beforeSize = inlineBeforeSize;
        String[] finalTexts = node.getTexts().clone();
        Point2D finalSize = node.getSize();
        boolean changed = !Arrays.equals(finalTexts, beforeTexts)
                || finalSize.getX() != beforeSize.getX() || finalSize.getY() != beforeSize.getY();
        inlineClosing = true;
        inlineEditor = null;
        inlineNode = null;
        inlineBeforeTexts = null;
        inlineBeforeSize = null;
        canvasPane.getChildren().remove(editor);
        inlineClosing = false;
        if (changed && listener != null) {
            // команда запоминает состояние «до», поэтому возвращаем его и передаём итог
            node.setSize(beforeSize);
            node.setTexts(beforeTexts);
            listener.onElementUpdated(node, null, finalSize, finalTexts);
        } else {
            refreshNodeView(node);
        }
    }

    private void cancelInlineEdit() {
        if (inlineEditor == null) {
            return;
        }
        TextArea editor = inlineEditor;
        DiagramNode node = inlineNode;
        String[] beforeTexts = inlineBeforeTexts;
        Point2D beforeSize = inlineBeforeSize;
        inlineClosing = true;
        inlineEditor = null;
        inlineNode = null;
        inlineBeforeTexts = null;
        inlineBeforeSize = null;
        canvasPane.getChildren().remove(editor);
        inlineClosing = false;
        if (node != null) {
            node.setSize(beforeSize);
            node.setTexts(beforeTexts);
            refreshNodeView(node);
        }
    }

    /** Убирает редактор при полной перерисовке холста и возвращает исходный вид блока. */
    private void discardInlineEdit() {
        if (inlineEditor == null) {
            return;
        }
        TextArea editor = inlineEditor;
        DiagramNode node = inlineNode;
        String[] beforeTexts = inlineBeforeTexts;
        Point2D beforeSize = inlineBeforeSize;
        inlineClosing = true;
        inlineEditor = null;
        inlineNode = null;
        inlineBeforeTexts = null;
        inlineBeforeSize = null;
        inlineClosing = false;
        if (canvasPane != null) {
            canvasPane.getChildren().remove(editor);
        }
        if (node != null) {
            node.setSize(beforeSize);
            node.setTexts(beforeTexts);
        }
    }

    /** Сдвиг мыши в координатах холста (с учётом масштаба). */
    private Point2D dragDelta(MouseEvent e) {
        Point2D start = canvasPane.sceneToLocal(dragStartX, dragStartY);
        Point2D current = canvasPane.sceneToLocal(e.getSceneX(), e.getSceneY());
        dragStartX = e.getSceneX();
        dragStartY = e.getSceneY();
        return current.subtract(start);
    }

    /** Сдвигает узел на экране вместе со связями, не перерисовывая всю диаграмму. */
    private void moveNodeView(DiagramElement element, double dx, double dy) {
        Point2D size = element.getSize();
        double canvasWidth = canvasPane.getWidth();
        double canvasHeight = canvasPane.getHeight();

        double tx = dragTranslateX + dx;
        double ty = dragTranslateY + dy;
        double ox = dragOrigin.getX();
        double oy = dragOrigin.getY();

        if (ox + tx < 0) {
            tx = -ox;
        } else if (ox + tx + size.getX() > canvasWidth) {
            tx = canvasWidth - size.getX() - ox;
        }
        if (oy + ty < 0) {
            ty = -oy;
        } else if (oy + ty + size.getY() > canvasHeight) {
            ty = canvasHeight - size.getY() - oy;
        }
        dragTranslateX = tx;
        dragTranslateY = ty;

        List<Node> nodes = elementNodes.get(element);
        if (nodes != null) {
            for (Node node : nodes) {
                node.setTranslateX(tx);
                node.setTranslateY(ty);
            }
        }
        if (selectionRect != null) {
            selectionRect.setTranslateX(tx);
            selectionRect.setTranslateY(ty);
            for (Circle handle : allCornerHandles()) {
                if (handle != null) {
                    handle.setTranslateX(tx);
                    handle.setTranslateY(ty);
                }
            }
        }
        StackPane selectedBadge = selectionBadges.get(element);
        if (selectedBadge != null) {
            selectedBadge.setTranslateX(tx);
            selectedBadge.setTranslateY(ty);
        }

        // модель сдвигается сразу, чтобы связи следовали за узлом; при отпускании положение зафиксирует команда
        element.setPosition(dragOrigin.add(tx, ty));
        if (element instanceof DiagramNode node) {
            // концы связей выравниваются на лету: остаются на своей стороне у ближайшего пересечения сетки
            for (DiagramConnector dc : dragConnectorOrigins.keySet()) {
                ConnectorAligner.align(dc, gridSize, Collections.singleton(node));
            }
            for (DiagramConnector dc : dragConnectorOrigins.keySet()) {
                redrawConnector(dc);
            }
        }
    }

    private void finishNodeMove(DiagramElement element) {
        Point2D origin = dragOrigin;
        if (dragTranslateX == 0 && dragTranslateY == 0) {
            element.setPosition(origin);
            restoreDragConnectors();
            dragConnectorOrigins.clear();
            return;
        }
        Point2D newPos = snap(origin.add(dragTranslateX, dragTranslateY), gridSize);
        dragTranslateX = 0;
        dragTranslateY = 0;

        Map<DiagramConnector, ConnectorState> newStates = new IdentityHashMap<>();
        if (element instanceof DiagramNode node) {
            // временно фиксируем конечное положение, чтобы снять выровненные состояния связей для команды
            element.setPosition(newPos);
            for (DiagramConnector dc : dragConnectorOrigins.keySet()) {
                ConnectorAligner.align(dc, gridSize, Collections.singleton(node));
            }
            for (DiagramConnector dc : dragConnectorOrigins.keySet()) {
                newStates.put(dc, dc.saveState());
            }
        }
        // возвращаем исходную геометрию: команда запомнит её как состояние «до»
        element.setPosition(origin);
        restoreDragConnectors();
        dragConnectorOrigins.clear();
        if (listener == null) {
            return;
        }
        if (element instanceof DiagramNode node && !newStates.isEmpty()) {
            List<DiagramElement> moved = new ArrayList<>();
            moved.add(node);
            moved.addAll(newStates.keySet());
            Map<DiagramNode, Point2D> newPositions = new IdentityHashMap<>();
            newPositions.put(node, newPos);
            listener.onElementsMoved(moved, newPositions, newStates);
        } else {
            listener.onElementMoveFinished(element, newPos);
        }
    }

    private void restoreDragConnectors() {
        for (Map.Entry<DiagramConnector, ConnectorState> entry : dragConnectorOrigins.entrySet()) {
            entry.getKey().applyState(entry.getValue());
        }
    }

    /** Начало перетаскивания всей группы выделенных элементов за один из её узлов. */
    private void beginGroupDrag(DiagramNode pressed) {
        groupDrag = true;
        draggedElement = pressed;
        groupOrigins.clear();
        groupConnectorOrigins.clear();
        groupConnectorStarts.clear();
        groupAlignedOrigins.clear();
        groupDelta = Point2D.ZERO;
        groupRefNode = null;
        for (DiagramElement element : selectedElements) {
            if (element instanceof DiagramNode node) {
                groupOrigins.put(node, node.getPosition());
                if (groupRefNode == null) {
                    groupRefNode = node;
                }
            } else if (element instanceof DiagramConnector dc) {
                groupConnectorOrigins.put(dc, dc.saveState());
                groupConnectorStarts.put(dc, dc.startPoint());
            }
        }
        for (DiagramNode node : groupOrigins.keySet()) {
            for (DiagramElement connected : node.getConnectedElements()) {
                if (connected instanceof DiagramConnector dc) {
                    ConnectorState origin = groupConnectorOrigins.get(dc);
                    if (origin == null) {
                        origin = dc.saveState();
                    }
                    groupAlignedOrigins.putIfAbsent(dc, origin);
                }
            }
        }
        if (groupOrigins.containsKey(pressed)) {
            groupRefNode = pressed;
        }
    }

    private void moveGroupView(Point2D incremental) {
        Point2D proposed = groupDelta.add(incremental);
        if (!groupOrigins.isEmpty()) {
            double minX = Double.POSITIVE_INFINITY, minY = Double.POSITIVE_INFINITY;
            double maxX = Double.NEGATIVE_INFINITY, maxY = Double.NEGATIVE_INFINITY;
            for (Map.Entry<DiagramNode, Point2D> entry : groupOrigins.entrySet()) {
                Point2D origin = entry.getValue();
                Point2D size = entry.getKey().getSize();
                minX = Math.min(minX, origin.getX());
                minY = Math.min(minY, origin.getY());
                maxX = Math.max(maxX, origin.getX() + size.getX());
                maxY = Math.max(maxY, origin.getY() + size.getY());
            }
            double dx = proposed.getX(), dy = proposed.getY();
            if (minX + dx < 0) {
                dx = -minX;
            } else if (maxX + dx > canvasPane.getWidth()) {
                dx = canvasPane.getWidth() - maxX;
            }
            if (minY + dy < 0) {
                dy = -minY;
            } else if (maxY + dy > canvasPane.getHeight()) {
                dy = canvasPane.getHeight() - maxY;
            }
            proposed = new Point2D(dx, dy);
        }
        groupDelta = proposed;
        applyGroupDelta(groupDelta);
    }

    /** Показывает группу сдвинутой на delta: узлы сдвигаются, у связей смещаются свободные концы и точки излома. */
    private void applyGroupDelta(Point2D delta) {
        for (Map.Entry<DiagramNode, Point2D> entry : groupOrigins.entrySet()) {
            DiagramNode node = entry.getKey();
            node.setPosition(entry.getValue().add(delta));
            List<Node> viewNodes = elementNodes.get(node);
            if (viewNodes != null) {
                for (Node viewNode : viewNodes) {
                    viewNode.setTranslateX(delta.getX());
                    viewNode.setTranslateY(delta.getY());
                }
            }
            Rectangle outline = multiOutlines.get(node);
            if (outline != null) {
                outline.setTranslateX(delta.getX());
                outline.setTranslateY(delta.getY());
            }
        }
        for (Map.Entry<DiagramConnector, ConnectorState> entry : groupAlignedOrigins.entrySet()) {
            entry.getKey().applyState(entry.getValue());
        }
        for (Map.Entry<DiagramConnector, ConnectorState> entry : groupConnectorOrigins.entrySet()) {
            DiagramConnector dc = entry.getKey();
            dc.applyState(entry.getValue());
            dc.setPosition(dc.startPoint().add(delta));
        }
        for (DiagramConnector dc : groupAlignedOrigins.keySet()) {
            ConnectorAligner.align(dc, gridSize, groupOrigins.keySet());
        }
        for (Map.Entry<DiagramElement, StackPane> entry : selectionBadges.entrySet()) {
            DiagramElement selected = entry.getKey();
            if (groupOrigins.containsKey(selected) || groupConnectorOrigins.containsKey(selected)) {
                entry.getValue().setTranslateX(delta.getX());
                entry.getValue().setTranslateY(delta.getY());
            }
        }
        Set<DiagramConnector> toRedraw = new LinkedHashSet<>(groupConnectorOrigins.keySet());
        toRedraw.addAll(groupAlignedOrigins.keySet());
        for (DiagramConnector dc : toRedraw) {
            redrawConnector(dc);
        }
    }

    private void finishGroupDrag() {
        if (groupDelta.magnitude() < 0.01) {
            applyGroupDelta(Point2D.ZERO);
            resetGroupDrag();
            return;
        }
        Point2D finalDelta;
        if (groupRefNode != null && groupOrigins.containsKey(groupRefNode)) {
            Point2D origin = groupOrigins.get(groupRefNode);
            finalDelta = snap(origin.add(groupDelta), gridSize).subtract(origin);
        } else if (!groupConnectorStarts.isEmpty()) {
            DiagramConnector first = groupConnectorOrigins.keySet().iterator().next();
            Point2D start = groupConnectorStarts.get(first);
            finalDelta = snap(start.add(groupDelta), gridSize).subtract(start);
        } else {
            finalDelta = groupDelta;
        }
        if (finalDelta.magnitude() < 0.01) {
            applyGroupDelta(Point2D.ZERO);
            resetGroupDrag();
            return;
        }
        applyGroupDelta(finalDelta);
        Map<DiagramNode, Point2D> newPositions = new IdentityHashMap<>();
        for (DiagramNode node : groupOrigins.keySet()) {
            newPositions.put(node, node.getPosition());
        }
        Map<DiagramConnector, ConnectorState> newStates = new IdentityHashMap<>();
        Set<DiagramConnector> tracked = Collections.newSetFromMap(new IdentityHashMap<>());
        tracked.addAll(groupConnectorOrigins.keySet());
        tracked.addAll(groupAlignedOrigins.keySet());
        for (DiagramConnector dc : tracked) {
            newStates.put(dc, dc.saveState());
        }
        List<DiagramElement> moved = new ArrayList<>();
        Set<DiagramElement> movedSet = Collections.newSetFromMap(new IdentityHashMap<>());
        for (DiagramElement element : selectedElements) {
            if (groupOrigins.containsKey(element) || groupConnectorOrigins.containsKey(element)) {
                if (movedSet.add(element)) {
                    moved.add(element);
                }
            }
        }
        for (DiagramConnector dc : groupAlignedOrigins.keySet()) {
            if (movedSet.add(dc)) {
                moved.add(dc);
            }
        }
        // возвращаем исходную геометрию: команда запомнит её как состояние «до»
        for (Map.Entry<DiagramNode, Point2D> entry : groupOrigins.entrySet()) {
            entry.getKey().setPosition(entry.getValue());
            List<Node> viewNodes = elementNodes.get(entry.getKey());
            if (viewNodes != null) {
                for (Node viewNode : viewNodes) {
                    viewNode.setTranslateX(0);
                    viewNode.setTranslateY(0);
                }
            }
            Rectangle outline = multiOutlines.get(entry.getKey());
            if (outline != null) {
                outline.setTranslateX(0);
                outline.setTranslateY(0);
            }
        }
        for (Map.Entry<DiagramConnector, ConnectorState> entry : groupConnectorOrigins.entrySet()) {
            entry.getKey().applyState(entry.getValue());
        }
        for (Map.Entry<DiagramConnector, ConnectorState> entry : groupAlignedOrigins.entrySet()) {
            entry.getKey().applyState(entry.getValue());
        }
        for (StackPane badge : selectionBadges.values()) {
            badge.setTranslateX(0);
            badge.setTranslateY(0);
        }
        resetGroupDrag();
        if (listener != null && !moved.isEmpty()) {
            listener.onElementsMoved(moved, newPositions, newStates);
        }
    }

    private void resetGroupDrag() {
        groupDrag = false;
        groupOrigins.clear();
        groupConnectorOrigins.clear();
        groupConnectorStarts.clear();
        groupAlignedOrigins.clear();
        groupDelta = Point2D.ZERO;
        groupRefNode = null;
    }

    // ------------------------------------------------------------------ работа мышью со связями

    private void beginEdit(DiagramConnector dc, Edit what, int index) {
        edit = what;
        editedConnector = dc;
        editIndex = index;
        editBefore = dc.saveState();
    }

    private void endEdit(DiagramConnector dc) {
        ConnectorState before = editBefore;
        edit = Edit.NONE;
        editedConnector = null;
        editBefore = null;
        if (listener != null) {
            listener.onConnectorEdited(dc, before);
        }
    }

    private boolean editing(DiagramConnector dc, Edit what) {
        return editedConnector == dc && edit == what;
    }

    /** Маркер конца связи: перетаскиванием конец переносится и привязывается к узлу. */
    private Circle endHandle(DiagramConnector dc, boolean from) {
        Point2D at = from ? dc.startPoint() : dc.endPoint();
        Circle handle = new Circle(at.getX(), at.getY(), 6, Color.WHITE);
        handle.setStroke(Color.DODGERBLUE);
        handle.setStrokeWidth(2);
        handle.setUserData("canvas-marker");

        handle.setOnMousePressed(e -> {
            if (e.getButton() != MouseButton.PRIMARY) {
                return;
            }
            beginEdit(dc, from ? Edit.END_FROM : Edit.END_TO, -1);
            dragStartX = e.getSceneX();
            dragStartY = e.getSceneY();
            e.consume();
        });

        handle.setOnMouseDragged(e -> {
            if (!editing(dc, from ? Edit.END_FROM : Edit.END_TO)) {
                return;
            }
            Point2D p = canvasPoint(e);
            DiagramNode node = findNodeNear(e.getSceneX(), e.getSceneY(), dc);
            if (from) {
                if (node != null && node != dc.getToElement()) {
                    dc.attachFrom(node, node.anchorFor(p, dc.endPoint(), gridSize));
                } else {
                    dc.detachFrom(snap(p, gridSize));
                }
            } else {
                if (node != null && node != dc.getFromElement()) {
                    dc.attachTo(node, node.anchorFor(p, dc.startPoint(), gridSize));
                } else {
                    dc.detachTo(snap(p, gridSize));
                }
            }
            redrawConnector(dc);
            refreshConnectorSelection(dc);
            e.consume();
        });

        handle.setOnMouseReleased(e -> {
            if (editing(dc, from ? Edit.END_FROM : Edit.END_TO)) {
                endEdit(dc);
            }
            e.consume();
        });
        return handle;
    }

    /** Маркер промежуточной точки: перетаскивается мышью, двойной щелчок или правая кнопка убирает точку. */
    private Circle pointHandle(DiagramConnector dc, int index) {
        Point2D at = dc.getPoints().get(index);
        Circle handle = new Circle(at.getX(), at.getY(), 5, Color.DODGERBLUE);
        handle.setStroke(Color.WHITE);
        handle.setStrokeWidth(1.5);
        handle.setUserData("canvas-marker");

        handle.setOnMouseClicked(e -> {
            boolean remove = (e.getButton() == MouseButton.PRIMARY && e.getClickCount() == 2)
                    || e.getButton() == MouseButton.SECONDARY;
            if (remove && index < dc.getPoints().size()) {
                if (e.getButton() == MouseButton.SECONDARY) {
                    suppressContextMenuUntil = System.nanoTime() + 500_000_000L;
                }
                ConnectorState before = dc.saveState();
                dc.removePoint(index);
                if (listener != null) {
                    listener.onConnectorEdited(dc, before);
                }
            }
            e.consume();
        });

        handle.setOnMousePressed(e -> {
            if (e.getButton() != MouseButton.PRIMARY) {
                if (e.getButton() == MouseButton.SECONDARY) {
                    suppressContextMenuUntil = System.nanoTime() + 500_000_000L;
                }
                e.consume();                // правая кнопка по точке — удаление точки, событие дальше не идёт
                return;
            }
            beginEdit(dc, Edit.POINT, index);
            dragStartX = e.getSceneX();
            dragStartY = e.getSceneY();
            e.consume();
        });

        handle.setOnMouseDragged(e -> {
            if (!editing(dc, Edit.POINT) || editIndex != index) {
                return;
            }
            dc.setPoint(index, snap(canvasPoint(e), gridSize));
            redrawConnector(dc);
            refreshConnectorSelection(dc);
            e.consume();
        });

        handle.setOnMouseReleased(e -> {
            if (editing(dc, Edit.POINT) && editIndex == index) {
                mergeCoincidentPoint(dc, index);
                endEdit(dc);
            }
            e.consume();
        });
        return handle;
    }

    /** Точка, отпущенная на другой промежуточной точке, сливается с ней — лишняя точка удаляется. */
    private static void mergeCoincidentPoint(DiagramConnector dc, int index) {
        List<Point2D> points = dc.getPoints();
        if (index >= points.size()) {
            return;
        }
        Point2D current = points.get(index);
        for (int i = 0; i < points.size(); i++) {
            if (i != index && points.get(i).distance(current) <= POINT_MERGE_DISTANCE) {
                dc.setPoint(index, points.get(i));
                dc.removeDuplicatePoints();
                return;
            }
        }
    }

    /** Подпись связи перетаскивается мышью; её сдвиг запоминается относительно автоматического положения. */
    private void makeLabelDraggable(Node node, DiagramConnector dc, int index) {
        node.setUserData(dc);

        node.setOnMouseClicked(e -> {
            if (e.getButton() == MouseButton.PRIMARY) {
                if (e.isControlDown()) {
                    toggleSelection(dc);
                } else {
                    select(dc);
                }
                e.consume();
            }
        });

        node.setOnMousePressed(e -> {
            if (e.getButton() != MouseButton.PRIMARY) {
                return;
            }
            if (e.isControlDown()) {
                return;
            }
            select(dc);
            beginEdit(dc, Edit.LABEL, index);
            dragStartX = e.getSceneX();
            dragStartY = e.getSceneY();
            e.consume();
        });

        node.setOnMouseDragged(e -> {
            if (!editing(dc, Edit.LABEL) || editIndex != index) {
                return;
            }
            Point2D d = dragDelta(e);
            node.setTranslateX(node.getTranslateX() + d.getX());
            node.setTranslateY(node.getTranslateY() + d.getY());
            e.consume();
        });

        node.setOnMouseReleased(e -> {
            if (editing(dc, Edit.LABEL) && editIndex == index) {
                dc.setLabelOffset(index, dc.getLabelOffset(index).add(node.getTranslateX(), node.getTranslateY()));
                endEdit(dc);
            }
            e.consume();
        });
    }

    /** Узел, находящийся в точке (или вплотную к ней); ignore — связь, для которой ищется узел. */
    private DiagramNode findNodeNear(double sceneX, double sceneY, DiagramElement ignore) {
        Point2D local = canvasPane.sceneToLocal(sceneX, sceneY);
        DiagramNode nearest = null;
        double best = SNAP_DISTANCE;
        // узлы перебираются с верхних: именно они получают щелчок
        for (int i = elements.size() - 1; i >= 0; i--) {
            DiagramElement element = elements.get(i);
            if (element == ignore || !(element instanceof DiagramNode node)) {
                continue;
            }
            List<Node> nodes = elementNodes.get(element);
            if (nodes == null) {
                continue;
            }
            for (Node n : nodes) {
                if (nodeContains(n, sceneX, sceneY)) {
                    return node;
                }
            }
            // рядом с габаритом узла конец связи тоже «прилипает» к нему
            Point2D pos = element.getPosition(), size = element.getSize();
            double dx = Math.max(Math.max(pos.getX() - local.getX(), local.getX() - (pos.getX() + size.getX())), 0);
            double dy = Math.max(Math.max(pos.getY() - local.getY(), local.getY() - (pos.getY() + size.getY())), 0);
            double dist = Math.hypot(dx, dy);
            if (dist <= best) {
                best = dist;
                nearest = node;
            }
        }
        return nearest;
    }

    /** Попадание точки (в координатах сцены) в фигуру: рамки без заливки реагируют только на свою границу. */
    private boolean nodeContains(Node node, double sceneX, double sceneY) {
        if (node.isMouseTransparent() || node.getScene() == null) {
            return false;
        }
        if (node instanceof Parent parent) {
            for (Node child : parent.getChildrenUnmodifiable()) {
                if (nodeContains(child, sceneX, sceneY)) {
                    return true;
                }
            }
            return false;
        }
        Point2D local = node.sceneToLocal(sceneX, sceneY);
        return node.contains(local.getX(), local.getY());
    }

    // ------------------------------------------------------------------ выделение

    public void select(DiagramElement element) {
        if (inlineEditor != null) {
            finishInlineEdit();
        }
        applySelection(List.of(element));
        if (listener != null) {
            listener.onElementSelected(element);
        }
    }

    /** Ctrl+щелчок: добавляет элемент в выделение или убирает его; порядок выделения сохраняется. */
    public void toggleSelection(DiagramElement element) {
        if (inlineEditor != null) {
            finishInlineEdit();
        }
        if (selectedElements.contains(element)) {
            selectedElements.remove(element);
        } else {
            selectedElements.add(element);
        }
        selectedElement = selectedElements.size() == 1 ? selectedElements.iterator().next() : null;
        applyConnectorHighlights();
        updateSelection();
        if (listener != null) {
            if (selectedElements.isEmpty()) {
                listener.onElementUnselected();
            } else if (selectedElements.size() == 1) {
                listener.onElementSelected(selectedElements.iterator().next());
            } else {
                listener.onElementsSelected(new ArrayList<>(selectedElements));
            }
        }
    }

    /** Заменяет выделение группой элементов (область) и сообщает панели параметров. */
    public void selectMultiple(Collection<DiagramElement> elements) {
        if (inlineEditor != null) {
            finishInlineEdit();
        }
        if (elements == null || elements.isEmpty()) {
            unselect();
            return;
        }
        List<DiagramElement> list = new ArrayList<>(elements);
        applySelection(list);
        if (listener != null) {
            if (list.size() == 1) {
                listener.onElementSelected(list.get(0));
            } else {
                listener.onElementsSelected(new ArrayList<>(selectedElements));
            }
        }
    }

    /** Сдвигает всё выделение на dx, dy (стрелки клавиатуры) одной командой. */
    public boolean nudgeSelection(double dx, double dy) {
        if (selectedElements.isEmpty() || listener == null) {
            return false;
        }
        List<DiagramNode> movedNodes = new ArrayList<>();
        List<DiagramConnector> selectedConnectors = new ArrayList<>();
        Map<DiagramNode, Point2D> oldPositions = new IdentityHashMap<>();
        Map<DiagramNode, Point2D> newPositions = new IdentityHashMap<>();
        for (DiagramElement element : selectedElements) {
            if (element instanceof DiagramNode node) {
                movedNodes.add(node);
                oldPositions.put(node, node.getPosition());
                newPositions.put(node, node.getPosition().add(dx, dy));
            } else if (element instanceof DiagramConnector dc) {
                selectedConnectors.add(dc);
            }
        }
        Set<DiagramConnector> aligned = Collections.newSetFromMap(new IdentityHashMap<>());
        for (DiagramNode node : movedNodes) {
            for (DiagramElement connected : node.getConnectedElements()) {
                if (connected instanceof DiagramConnector dc) {
                    aligned.add(dc);
                }
            }
        }
        Set<DiagramConnector> affected = Collections.newSetFromMap(new IdentityHashMap<>());
        affected.addAll(selectedConnectors);
        affected.addAll(aligned);
        if (movedNodes.isEmpty() && affected.isEmpty()) {
            return false;
        }
        Map<DiagramConnector, ConnectorState> origins = new IdentityHashMap<>();
        Map<DiagramConnector, Point2D> starts = new IdentityHashMap<>();
        for (DiagramConnector dc : affected) {
            origins.put(dc, dc.saveState());
            starts.put(dc, dc.startPoint());
        }
        // временно применяем сдвиг, чтобы снять новые состояния связей для одной команды отмены
        for (DiagramNode node : movedNodes) {
            node.setPosition(newPositions.get(node));
        }
        for (DiagramConnector dc : selectedConnectors) {
            dc.applyState(origins.get(dc));
            dc.setPosition(starts.get(dc).add(dx, dy));
        }
        for (DiagramConnector dc : aligned) {
            if (!selectedConnectors.contains(dc)) {
                dc.applyState(origins.get(dc));
            }
            ConnectorAligner.align(dc, gridSize, movedNodes);
        }
        List<DiagramElement> moved = new ArrayList<>();
        moved.addAll(movedNodes);
        Map<DiagramConnector, ConnectorState> newStates = new IdentityHashMap<>();
        for (DiagramConnector dc : affected) {
            moved.add(dc);
            newStates.put(dc, dc.saveState());
        }
        // возвращаем исходную геометрию: команда запомнит её как состояние «до»
        for (DiagramNode node : movedNodes) {
            node.setPosition(oldPositions.get(node));
        }
        for (DiagramConnector dc : affected) {
            dc.applyState(origins.get(dc));
        }
        listener.onElementsMoved(moved, newPositions, newStates);
        return true;
    }

    /** Заменяет выделение набором элементов (область, группа). */
    private void applySelection(Collection<DiagramElement> selection) {
        selectedElements.clear();
        selectedElements.addAll(selection);
        selectedElement = selectedElements.size() == 1 ? selectedElements.iterator().next() : null;
        applyConnectorHighlights();
        updateSelection();
    }

    public void unselect() {
        if (inlineEditor != null) {
            finishInlineEdit();
        }
        selectedElements.clear();
        selectedElement = null;
        draggedElement = null;
        resetGroupDrag();
        removeResizePreview();
        applyConnectorHighlights();
        removeSelection();
        if (listener != null) {
            listener.onElementUnselected();
        }
    }

    /** Перекрашивает линии всех выбранных связей, не пересоздавая узлы и не трогая подписи. */
    private void applyConnectorHighlights() {
        for (DiagramElement element : elementNodes.keySet()) {
            if (element instanceof DiagramConnector dc) {
                setConnectorHighlight(dc, isSelected(dc));
            }
        }
    }

    /** Перекрашивает линию выбранной/освобождённой связи, не трогая её подписи и маркеры. */
    private void setConnectorHighlight(DiagramConnector dc, boolean highlighted) {
        List<Node> nodes = elementNodes.get(dc);
        if (nodes == null) {
            return;
        }
        for (Node node : nodes) {
            if (!linkLabels.contains(node)) {
                ConnectorShape.paintHighlight(node, highlighted);
            }
        }
    }

    private boolean isSelected(DiagramElement element) {
        return selectedElements.contains(element);
    }

    public DiagramElement getSelectedElement() {
        return selectedElement;
    }

    public List<DiagramElement> getSelectedElements() {
        return List.copyOf(selectedElements);
    }

    public boolean hasSelection() {
        return !selectedElements.isEmpty();
    }

    private void updateSelection() {
        removeSelection();

        if (selectedElements.isEmpty()) {
            return;
        }

        if (selectedElements.size() > 1) {
            // групповое выделение: пунктирная рамка вокруг каждого выбранного узла, связи подсвечены линией
            for (DiagramElement element : selectedElements) {
                if (element instanceof DiagramNode node && elementNodes.containsKey(node)) {
                    Point2D pos = node.getPosition();
                    Point2D size = node.getSize();
                    Rectangle outline = new Rectangle(pos.getX(), pos.getY(), size.getX(), size.getY());
                    outline.setFill(Color.TRANSPARENT);
                    outline.setStroke(Color.DODGERBLUE);
                    outline.setStrokeWidth(3);
                    outline.getStrokeDashArray().setAll(6.0);
                    outline.setMouseTransparent(true);
                    multiOutlines.put(node, outline);
                    canvasPane.getChildren().add(outline);
                }
            }
            if (selectedElements.size() == 2) {
                addSelectionBadges();
            }
            return;
        }

        DiagramElement single = selectedElements.iterator().next();
        if (single instanceof DiagramConnector dc) {
            // мягкое свечение вдоль линии: сама линия остаётся видимой (она рисуется цветом выделения)
            Polyline band = new Polyline(coords(dc.route()));
            band.setStroke(Color.DODGERBLUE);
            band.setStrokeWidth(9);
            band.setOpacity(0.25);
            band.setStrokeLineJoin(StrokeLineJoin.ROUND);
            band.setStrokeLineCap(StrokeLineCap.ROUND);
            band.setMouseTransparent(true);
            selectionRect = band;

            selectedFrom = endHandle(dc, true);
            selectedTo = endHandle(dc, false);
            for (int i = 0; i < dc.getPoints().size(); i++) {
                pointHandles.add(pointHandle(dc, i));
            }
            canvasPane.getChildren().add(selectionRect);
            canvasPane.getChildren().addAll(selectedFrom, selectedTo);
            canvasPane.getChildren().addAll(pointHandles);
            addSelectionBadges();
            return;
        }

        Point2D pos = single.getPosition();
        Point2D size = single.getSize();
        selectionRect = new Rectangle(pos.getX(), pos.getY(), size.getX(), size.getY());
        selectionRect.setFill(Color.TRANSPARENT);
        selectionRect.setStroke(Color.DODGERBLUE);
        selectionRect.setStrokeWidth(3);
        selectionRect.getStrokeDashArray().setAll(6.0);
        selectionRect.setMouseTransparent(true);

        selectedFrom = cornerHandle(pos, single, Corner.TOP_LEFT);
        selectedTo = cornerHandle(pos.add(size), single, Corner.BOTTOM_RIGHT);
        selectedTopRight = cornerHandle(new Point2D(pos.getX() + size.getX(), pos.getY()), single, Corner.TOP_RIGHT);
        selectedBottomLeft = cornerHandle(new Point2D(pos.getX(), pos.getY() + size.getY()), single, Corner.BOTTOM_LEFT);
        canvasPane.getChildren().addAll(selectionRect, selectedFrom, selectedTo, selectedTopRight, selectedBottomLeft);
        addSelectionBadges();
    }

    /** Номера в углах выбранных элементов (1, 2), пока выделено меньше трёх элементов. */
    private void addSelectionBadges() {
        if (selectedElements.size() >= 3) {
            return;
        }
        int number = 1;
        for (DiagramElement element : selectedElements) {
            if (!(element instanceof DiagramNode)) {
                continue;                   // номера — только у блоков, не у соединителей
            }
            StackPane badge = createSelectionBadge(number++);
            selectionBadges.put(element, badge);
            positionSelectionBadge(element, badge);
            canvasPane.getChildren().add(badge);
        }
    }

    private StackPane createSelectionBadge(int number) {
        Label label = new Label(String.valueOf(number));
        StackPane badge = new StackPane(label);
        badge.getStyleClass().add("selection-badge");
        badge.setAlignment(Pos.CENTER);
        badge.setMinSize(22, 22);
        badge.setPrefSize(22, 22);
        badge.setMaxSize(22, 22);
        badge.setMouseTransparent(true);
        return badge;
    }

    private void positionSelectionBadge(DiagramElement element, StackPane badge) {
        Point2D corner = elementCorner(element);
        badge.setLayoutX(Math.max(0, corner.getX() - 11));
        badge.setLayoutY(Math.max(0, corner.getY() - 11));
    }

    private Point2D elementCorner(DiagramElement element) {
        if (element instanceof DiagramConnector dc) {
            List<Point2D> pts = dc.route();
            if (!pts.isEmpty()) {
                double minX = Double.MAX_VALUE, minY = Double.MAX_VALUE;
                for (Point2D p : pts) {
                    minX = Math.min(minX, p.getX());
                    minY = Math.min(minY, p.getY());
                }
                return new Point2D(minX, minY);
            }
        }
        Point2D pos = element.getPosition();
        return pos == null ? new Point2D(0, 0) : pos;
    }

    /** Обновляет положение рамки и маркеров выбранной связи, не пересоздая маркер, который перетаскивают. */
    private void refreshConnectorSelection(DiagramConnector dc) {
        List<Point2D> pts = dc.route();
        if (selectionRect instanceof Polyline band) {
            band.getPoints().clear();
            for (Point2D p : pts) {
                band.getPoints().addAll(p.getX(), p.getY());
            }
        }
        Point2D s = pts.get(0), e = pts.get(pts.size() - 1);
        selectedFrom.setCenterX(s.getX());
        selectedFrom.setCenterY(s.getY());
        selectedTo.setCenterX(e.getX());
        selectedTo.setCenterY(e.getY());
        for (int i = 0; i < pointHandles.size() && i < dc.getPoints().size(); i++) {
            Point2D p = dc.getPoints().get(i);
            pointHandles.get(i).setCenterX(p.getX());
            pointHandles.get(i).setCenterY(p.getY());
        }
        StackPane badge = selectionBadges.get(dc);
        if (badge != null) {
            badge.setTranslateX(0);
            badge.setTranslateY(0);
            positionSelectionBadge(dc, badge);
        }
    }

    private List<Circle> allCornerHandles() {
        List<Circle> list = new ArrayList<>(4);
        if (selectedFrom != null) list.add(selectedFrom);
        if (selectedTo != null) list.add(selectedTo);
        if (selectedTopRight != null) list.add(selectedTopRight);
        if (selectedBottomLeft != null) list.add(selectedBottomLeft);
        return list;
    }

    /** Угловой маркер узла: перетаскиванием узел растягивается; во время протяжки виден прозрачный предпросмотр. */
    private Circle cornerHandle(Point2D at, DiagramElement element, Corner corner) {
        Circle handle = new Circle(at.getX(), at.getY(), SELECTION_POLYGON_OFFSET, Color.DODGERBLUE);
        handle.setFill(Color.TRANSPARENT);
        handle.setStroke(Color.DODGERBLUE);
        handle.setUserData("canvas-marker");

        handle.setOnMousePressed(e -> {
            dragStartX = e.getSceneX();
            dragStartY = e.getSceneY();
            e.consume();
        });

        handle.setOnMouseDragged(e -> {
            Point2D d = dragDelta(e);
            handle.setCenterX(handle.getCenterX() + d.getX());
            handle.setCenterY(handle.getCenterY() + d.getY());
            Point2D[] bounds = resizeBounds(element, corner,
                    new Point2D(handle.getCenterX(), handle.getCenterY()));
            showResizePreview(element, bounds[0], bounds[1]);
            e.consume();
        });

        handle.setOnMouseReleased(e -> {
            Point2D[] bounds = resizeBounds(element, corner,
                    new Point2D(handle.getCenterX(), handle.getCenterY()));
            removeResizePreview();
            if (listener != null) {
                if (corner == Corner.BOTTOM_RIGHT) {
                    listener.onElementResized(element, bounds[1]);
                } else {
                    listener.onElementUpdated(element, bounds[0], bounds[1], null);
                }
            }
            e.consume();
        });
        return handle;
    }

    /** Новые положение и размер при растягивании любым угловым маркером (привязка к сетке, минимум и текст). */
    private Point2D[] resizeBounds(DiagramElement element, Corner corner, Point2D p) {
        Point2D pos = element.getPosition(), size = element.getSize();
        double left = pos.getX(), top = pos.getY();
        double right = left + size.getX(), bottom = top + size.getY();
        double minW = Math.max(8, gridSize > 1 ? gridSize : 8);
        double minH = minW;
        if (element instanceof DiagramNode node) {
            Point2D min = NodeFit.minimumSize(node);
            minW = Math.max(8, min.getX());
            minH = Math.max(8, min.getY());
        }
        boolean leftMoving = corner == Corner.TOP_LEFT || corner == Corner.BOTTOM_LEFT;
        boolean topMoving = corner == Corner.TOP_LEFT || corner == Corner.TOP_RIGHT;
        Point2D target = snap(p, gridSize);
        double rawW, rawH;
        if (leftMoving) {
            double nx = Math.min(target.getX(), right - minW);
            rawW = snap(right - nx, gridSize);
            if (rawW < minW) {
                rawW = minW;
            }
        } else {
            rawW = snap(p.getX() - left, gridSize);
            if (rawW < minW) {
                rawW = minW;
            }
        }
        if (topMoving) {
            double ny = Math.min(target.getY(), bottom - minH);
            rawH = snap(bottom - ny, gridSize);
            if (rawH < minH) {
                rawH = minH;
            }
        } else {
            rawH = snap(p.getY() - top, gridSize);
            if (rawH < minH) {
                rawH = minH;
            }
        }
        // блок не может стать меньше текста: растягиваем его, а не выпускаем надпись за рамки
        if (element instanceof DiagramNode node) {
            Point2D fitted = NodeFit.fitSize(node, new Point2D(rawW, rawH));
            rawW = fitted.getX();
            rawH = fitted.getY();
        }
        double nx = leftMoving ? right - rawW : left;
        double ny = topMoving ? bottom - rawH : top;
        return new Point2D[]{new Point2D(nx, ny), new Point2D(rawW, rawH)};
    }

    /** Полупрозрачный предпросмотр элемента в новых границах во время растягивания. */
    private void showResizePreview(DiagramElement element, Point2D newPos, Point2D newSize) {
        if (resizePreview == null) {
            resizePreview = new Group();
            resizePreview.setMouseTransparent(true);
            resizePreview.setOpacity(0.45);
            canvasPane.getChildren().add(firstHandleIndex(), resizePreview);
        }
        resizePreview.getChildren().clear();
        if (element instanceof DiagramNode node) {
            DiagramNode ghost = new DiagramNode(node.getType(), newPos);
            ghost.setTexts(node.getTexts());
            ghost.setTextStyle(node.isBold(), node.isItalic());
            ghost.setSize(newSize);
            for (Shape s : ghost.getShape()) {
                Node rendered = s.render(ghost.getPosition());
                if (rendered != null) {
                    resizePreview.getChildren().add(rendered);
                }
            }
        } else {
            Rectangle rect = new Rectangle(newPos.getX(), newPos.getY(), newSize.getX(), newSize.getY());
            rect.setFill(Color.rgb(47, 127, 209, 0.25));
            rect.setStroke(Color.DODGERBLUE);
            rect.setStrokeWidth(1.5 / Math.max(0.05, zoom));
            resizePreview.getChildren().add(rect);
        }
    }

    private void removeResizePreview() {
        if (resizePreview != null) {
            if (canvasPane != null) {
                canvasPane.getChildren().remove(resizePreview);
            }
            resizePreview = null;
        }
    }

    private void removeSelection() {
        if (canvasPane == null) {
            selectionRect = null;
            selectedFrom = null;
            selectedTo = null;
            selectedTopRight = null;
            selectedBottomLeft = null;
            pointHandles.clear();
            multiOutlines.clear();
            selectionBadges.clear();
            return;
        }
        if (selectionRect != null) {
            canvasPane.getChildren().remove(selectionRect);
            selectionRect = null;
        }
        canvasPane.getChildren().removeAll(allCornerHandles());
        selectedFrom = null;
        selectedTo = null;
        selectedTopRight = null;
        selectedBottomLeft = null;
        canvasPane.getChildren().removeAll(pointHandles);
        pointHandles.clear();
        canvasPane.getChildren().removeAll(multiOutlines.values());
        multiOutlines.clear();
        canvasPane.getChildren().removeAll(selectionBadges.values());
        selectionBadges.clear();
    }

    // ------------------------------------------------------------------ вспомогательное

    private static double[] coords(List<Point2D> pts) {
        double[] coords = new double[pts.size() * 2];
        for (int i = 0; i < pts.size(); i++) {
            coords[2 * i] = pts.get(i).getX();
            coords[2 * i + 1] = pts.get(i).getY();
        }
        return coords;
    }

    public static List<Point2D> getPointsAroundLine(Point2D a, Point2D b, double distance) {
        Point2D dir = b.subtract(a);
        if (dir.magnitude() == 0) {
            return null;
        }

        Point2D n = dir.normalize();

        double cos45 = Math.cos(Math.toRadians(45));
        double sin45 = Math.sin(Math.toRadians(45));
        double cos_45 = Math.cos(Math.toRadians(-45));
        double sin_45 = Math.sin(Math.toRadians(-45));

        Point2D rotPlus = new Point2D(
                n.getX() * cos45 - n.getY() * sin45,
                n.getX() * sin45 + n.getY() * cos45
        ).multiply(distance);

        Point2D rotMinus = new Point2D(
                n.getX() * cos_45 - n.getY() * sin_45,
                n.getX() * sin_45 + n.getY() * cos_45
        ).multiply(distance);

        Point2D a1 = a.subtract(rotPlus);
        Point2D a2 = a.subtract(rotMinus);
        Point2D b1 = b.add(rotPlus);
        Point2D b2 = b.add(rotMinus);

        return List.of(a1, a2, b1, b2);
    }

    private static double snap(double value, double grid) {
        if (grid <= 1) {
            return value;
        }
        return Math.round(value / grid) * grid;
    }

    private static Point2D snap(Point2D p, double grid) {
        return new Point2D(
                snap(p.getX(), grid),
                snap(p.getY(), grid)
        );
    }

    /** Показывать ли сетку на холсте (на экспорт PNG и проверки не влияет). */
    public void setGridVisible(boolean visible) {
        gridVisible = visible;
    }

    private void drawGrid() {
        if (gridSize <= 1 || !gridVisible) {
            return;
        }

        double width = canvasPane.getWidth();
        double height = canvasPane.getHeight();

        for (int x = 0; x <= width; x += gridSize) {
            javafx.scene.shape.Line line = new javafx.scene.shape.Line(x, 0, x, height);
            line.setStroke(qfox.diagrameditor.elementShapes.CanvasPalette.grid());
            line.setStrokeWidth(0.5);
            line.setMouseTransparent(true);
            line.setUserData("grid");
            canvasPane.getChildren().add(line);
        }

        for (int y = 0; y <= height; y += gridSize) {
            javafx.scene.shape.Line line = new javafx.scene.shape.Line(0, y, width, y);
            line.setStroke(qfox.diagrameditor.elementShapes.CanvasPalette.grid());
            line.setStrokeWidth(0.5);
            line.setMouseTransparent(true);
            line.setUserData("grid");
            canvasPane.getChildren().add(line);
        }
    }

    public double getGridSize() {
        return gridSize;
    }

    public void setGridSize(double gridSize) {
        this.gridSize = gridSize;
    }
}
