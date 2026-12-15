package qfox.diagrameditor.check;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import javafx.geometry.Point2D;

import qfox.diagrameditor.elementShapes.ArrowShape;
import qfox.diagrameditor.elementShapes.ConnectorStyle;
import qfox.diagrameditor.elementShapes.LinkTextShape;
import qfox.diagrameditor.elementShapes.Shape;
import qfox.diagrameditor.elementShapes.ShapesFactory;
import qfox.diagrameditor.elements.Diagram;
import qfox.diagrameditor.elements.DiagramConnector;
import qfox.diagrameditor.elements.DiagramElement;
import qfox.diagrameditor.elements.DiagramNode;

/** Снимок геометрии диаграммы для проверок: габариты узлов, маршруты, наконечники и подписи связей. */
final class Geometry {

    /** Рамки-контейнеры: группы, дорожки, фрагменты. Они могут содержать узлы и не считаются блоками. */
    static final Set<String> FRAME_TYPES = Set.of("Рамка", "Пунктирная рамка", "Фрагмент",
            "Раздел (горизонтальный)", "Раздел (вертикальный)", "Составное состояние");

    /** Узел диаграммы с габаритом. */
    static final class NodeBox {
        final DiagramNode node;
        final int index;
        final String type;
        final double x, y, w, h;
        final boolean frame;
        final boolean textLabel;       // отдельная надпись на холсте, а не блок

        NodeBox(DiagramNode node, int index) {
            this.node = node;
            this.index = index;
            this.type = node.getType();
            Point2D p = node.getPosition(), s = node.getSize();
            this.x = p.getX();
            this.y = p.getY();
            this.w = s.getX();
            this.h = s.getY();
            this.frame = FRAME_TYPES.contains(type);
            this.textLabel = type.equals("Text") || type.startsWith("Текст");
        }

        double cx() {
            return x + w / 2;
        }

        double cy() {
            return y + h / 2;
        }

        double right() {
            return x + w;
        }

        double bottom() {
            return y + h;
        }

        double[] rect() {
            return new double[]{x, y, w, h};
        }

        String name() {
            return shortName(node);
        }

        boolean contains(NodeBox other) {
            return other.x >= x - 0.5 && other.y >= y - 0.5 && other.right() <= right() + 0.5 && other.bottom() <= bottom() + 0.5;
        }
    }

    /** Связь с маршрутом, наконечниками и подписями. */
    static final class LinkBox {
        final DiagramConnector connector;
        final int index;
        final String type;
        final List<Point2D> route;
        final NodeBox from, to;                 // узлы на концах; null — конец свободен
        final boolean orthogonal;
        final ArrowShape.HEAD_TYPES startHead, endHead;
        final double[] startHeadBox, endHeadBox;    // [x, y, w, h]; null — наконечника нет
        final double[] startHeadShape, endHeadShape; // ориентированный габарит [cx, cy, ux, uy, halfBack, halfWidth]
        final double[][] labels = new double[3][];  // [x, y, w, h] для непустых подписей
        final String[] labelTexts = new String[3];

        LinkBox(DiagramConnector connector, int index, Map<DiagramNode, NodeBox> nodeBoxes) {
            this.connector = connector;
            this.index = index;
            this.type = connector.getType();
            this.route = new ArrayList<>(connector.route());
            this.from = connector.getFromElement() instanceof DiagramNode n ? nodeBoxes.get(n) : null;
            this.to = connector.getToElement() instanceof DiagramNode n ? nodeBoxes.get(n) : null;
            ConnectorStyle style = ShapesFactory.connectorStyle(type);
            this.startHead = style == null ? ArrowShape.HEAD_TYPES.NONE : style.start();
            this.endHead = style == null ? ArrowShape.HEAD_TYPES.NONE : style.end();
            this.orthogonal = connector.isOrthogonal();
            int n = route.size();
            this.startHeadBox = n >= 2 ? headBox(startHead, route.get(0), route.get(1)) : null;
            this.endHeadBox = n >= 2 ? headBox(endHead, route.get(n - 1), route.get(n - 2)) : null;
            this.startHeadShape = n >= 2 ? headShape(startHead, route.get(0), route.get(1)) : null;
            this.endHeadShape = n >= 2 ? headShape(endHead, route.get(n - 1), route.get(n - 2)) : null;
            for (Shape s : connector.getShape()) {
                if (s instanceof LinkTextShape ts) {
                    int i = ts.getIndex();
                    if (i < 0 || i > 2) {
                        continue;
                    }
                    String text = ts.getText() == null ? "" : ts.getText();
                    labelTexts[i] = text;
                    if (!text.isBlank()) {
                        double tw = LinkTextShape.widthOf(text), th = LinkTextShape.heightOf(text);
                        Point2D a = ts.getAnchor();
                        double x0 = a.getX() - (ts.getHAlign() == LinkTextShape.HAlign.LEFT ? 0
                                : ts.getHAlign() == LinkTextShape.HAlign.CENTER ? tw / 2 : tw);
                        double y0 = a.getY() - (ts.getVAlign() == LinkTextShape.VAlign.TOP ? 0
                                : ts.getVAlign() == LinkTextShape.VAlign.CENTER ? th / 2 : th);
                        labels[i] = new double[]{x0, y0, tw, th};
                    }
                }
            }
        }

        String label(int i) {
            return labelTexts[i] == null ? "" : labelTexts[i];
        }

        String name() {
            String main = label(0);
            if (!main.isBlank()) {
                return "«" + shorten(main.replace('\n', ' '), 22) + "»";
            }
            if (from != null && to != null) {
                return from.name() + " → " + to.name();
            }
            return type;
        }
    }

    final Diagram diagram;
    final List<NodeBox> nodes = new ArrayList<>();
    final List<LinkBox> links = new ArrayList<>();
    private final Map<Integer, LinkBox> linkByElement = new java.util.HashMap<>();
    /** true — раскладка задана источником (draw.io, модель записки): зазоры и пересечения рёбер только в отчёте. */
    final boolean lenient;
    final String kind;                 // вид диаграммы: idef0, dfd, gost, class, er-chen, ...

    /** Линия жизни на диаграмме последовательности — вертикальная ось сообщений, а не блок. */
    boolean lifeline(NodeBox nb) {
        return "sequence".equals(kind) && nb.type.equals("Линия жизни");
    }

    /** Связь по номеру её элемента в диаграмме. */
    LinkBox linksByIndex(int elementIndex) {
        return linkByElement.get(elementIndex);
    }

    Geometry(Diagram diagram) {
        this.diagram = diagram;
        List<DiagramElement> elements = diagram.getElements();
        Map<DiagramNode, NodeBox> nodeBoxes = new IdentityHashMap<>();
        for (int i = 0; i < elements.size(); i++) {
            if (elements.get(i) instanceof DiagramNode node) {
                NodeBox box = new NodeBox(node, i);
                nodes.add(box);
                nodeBoxes.put(node, box);
            }
        }
        for (int i = 0; i < elements.size(); i++) {
            if (elements.get(i) instanceof DiagramConnector connector) {
                LinkBox box = new LinkBox(connector, i, nodeBoxes);
                links.add(box);
                linkByElement.put(i, box);
            }
        }
        this.lenient = "source".equals(diagram.getOrigin());
        this.kind = detectKind();
    }

    private String detectKind() {
        Set<String> types = new HashSet<>();
        for (NodeBox box : nodes) {
            types.add(box.type);
        }
        if (types.contains("Линия жизни") || types.contains("Самовызов") || types.contains("Фрагмент")) {
            return "sequence";
        }
        if (types.contains("Актёр") || types.contains("Вариант использования")) {
            return "usecase";
        }
        if (types.contains("Работа IDEF0")) {
            return "idef0";
        }
        if (types.contains("Работа IDEF3") || types.contains("Узел IDEF3") || types.contains("Узел IDEF3 (чёрный)") || types.contains("Референт")) {
            return "idef3";
        }
        if (types.contains("Процесс DFD") || types.contains("Накопитель данных") || types.contains("Внешняя сущность")) {
            return "dfd";
        }
        if (types.contains("Действие") || types.contains("Синхронизация") || types.contains("Завершение потока")
                || types.contains("Передача сигнала") || types.contains("Приём сигнала")) {
            return "activity";
        }
        if (types.contains("Состояние") || types.contains("Составное состояние")) {
            return "state";
        }
        if (types.contains("UML Class 2 fields") || types.contains("UML Interface") || types.contains("UML Class 1 field")
                || types.contains("UML Abstract class") || types.contains("UML Enumeration")) {
            return "class";
        }
        if (types.contains("Сущность") || types.contains("Сущность с атрибутами") || types.contains("Связь сущностей") || types.contains("Атрибут")) {
            return types.contains("Связь сущностей") || types.contains("Атрибут") ? "er-chen" : "er-foot";
        }
        if (types.contains("Терминатор") || types.contains("Процесс") || types.contains("Данные") || types.contains("Документ")
                || types.contains("Подпрограмма") || types.contains("Соединитель") || types.contains("Подготовка") || types.contains("Решение")) {
            return "gost";
        }
        if (types.contains("Компонент") || types.contains("Узел") || types.contains("Узел (3D)") || types.contains("Артефакт")
                || types.contains("Предоставляемый интерфейс") || types.contains("Требуемый интерфейс")) {
            return "component";
        }
        return "generic";
    }

    // ------------------------------------------------------------------ геометрия

    private static double[] headBox(ArrowShape.HEAD_TYPES type, Point2D tip, Point2D prev) {
        double back = CheckRules.headLength(type), half = CheckRules.headHalfWidth(type);
        if (back <= 0 || tip == null || prev == null) {
            return null;
        }
        double dx = tip.getX() - prev.getX(), dy = tip.getY() - prev.getY();
        double len = Math.hypot(dx, dy);
        if (len < 1e-6) {
            return null;
        }
        double ux = dx / len, uy = dy / len, px = -uy, py = ux;
        double cx = tip.getX() - ux * back / 2, cy = tip.getY() - uy * back / 2;
        double hx = Math.abs(ux) * back / 2 + Math.abs(px) * half;
        double hy = Math.abs(uy) * back / 2 + Math.abs(py) * half;
        return new double[]{cx - hx, cy - hy, 2 * hx, 2 * hy};
    }

    /** Ориентированный прямоугольник наконечника: [cx, cy, ux, uy, половина длины назад, полуширина]. */
    private static double[] headShape(ArrowShape.HEAD_TYPES type, Point2D tip, Point2D prev) {
        double back = CheckRules.headLength(type), half = CheckRules.headHalfWidth(type);
        if (back <= 0 || tip == null || prev == null) {
            return null;
        }
        double dx = tip.getX() - prev.getX(), dy = tip.getY() - prev.getY();
        double len = Math.hypot(dx, dy);
        if (len < 1e-6) {
            return null;
        }
        double ux = dx / len, uy = dy / len;
        return new double[]{tip.getX() - ux * back / 2, tip.getY() - uy * back / 2, ux, uy, back / 2, half};
    }

    /** Пересекаются ли ориентированные габариты наконечников (просвет меньше gap, px). */
    static boolean headsOverlap(double[] a, double[] b, double gap) {
        if (a == null || b == null) {
            return false;
        }
        double dx = a[0] - b[0], dy = a[1] - b[1];
        double[][] axes = {
                {a[2], a[3]}, {-a[3], a[2]},
                {b[2], b[3]}, {-b[3], b[2]}
        };
        for (double[] ax : axes) {
            double proj = Math.abs(dx * ax[0] + dy * ax[1]);
            double ea = a[4] * Math.abs(a[2] * ax[0] + a[3] * ax[1]) + a[5] * Math.abs(-a[3] * ax[0] + a[2] * ax[1]);
            double eb = b[4] * Math.abs(b[2] * ax[0] + b[3] * ax[1]) + b[5] * Math.abs(-b[3] * ax[0] + b[2] * ax[1]);
            if (proj >= ea + eb + gap) {
                return false;
            }
        }
        return true;
    }

    /** Пересекаются ли прямоугольники [x, y, w, h] с допуском tol (отрицательный — с зазором). */
    static boolean rectsOverlap(double[] a, double[] b, double tol) {
        return a[0] + tol < b[0] + b[2] && b[0] + tol < a[0] + a[2] && a[1] + tol < b[1] + b[3] && b[1] + tol < a[1] + a[3];
    }

    /** Расстояние между прямоугольниками (0, если они пересекаются). */
    static double rectGap(double[] a, double[] b) {
        double dx = Math.max(0, Math.max(b[0] - (a[0] + a[2]), a[0] - (b[0] + b[2])));
        double dy = Math.max(0, Math.max(b[1] - (a[1] + a[3]), a[1] - (b[1] + b[3])));
        return Math.hypot(dx, dy);
    }

    /** Расстояние от точки до прямоугольника (0, если точка внутри). */
    static double pointRectDistance(double px, double py, double[] r) {
        double dx = Math.max(0, Math.max(r[0] - px, px - (r[0] + r[2])));
        double dy = Math.max(0, Math.max(r[1] - py, py - (r[1] + r[3])));
        return Math.hypot(dx, dy);
    }

    /** Проходит ли отрезок a–b сквозь внутренность прямоугольника, сжатого с каждой стороны на shrink. */
    static boolean segmentCrossesRect(Point2D a, Point2D b, double[] r, double shrink) {
        double x0 = r[0] + shrink, x1 = r[0] + r[2] - shrink;
        double y0 = r[1] + shrink, y1 = r[1] + r[3] - shrink;
        if (x0 >= x1 || y0 >= y1) {
            return false;
        }
        double dx = b.getX() - a.getX(), dy = b.getY() - a.getY();
        double[] p = {-dx, dx, -dy, dy};
        double[] q = {a.getX() - x0, x1 - a.getX(), a.getY() - y0, y1 - a.getY()};
        double t0 = 0, t1 = 1;
        for (int i = 0; i < 4; i++) {
            if (Math.abs(p[i]) < 1e-12) {
                if (q[i] < 0) {
                    return false;
                }
            } else {
                double t = q[i] / p[i];
                if (p[i] < 0) {
                    if (t > t1) {
                        return false;
                    }
                    t0 = Math.max(t0, t);
                } else {
                    if (t < t0) {
                        return false;
                    }
                    t1 = Math.min(t1, t);
                }
            }
        }
        return t0 <= t1;
    }

    /** Длина отрезка a–b. */
    static double length(Point2D a, Point2D b) {
        return a.distance(b);
    }

    // ------------------------------------------------------------------ подписи и форматирование

    static String shortName(DiagramNode node) {
        String[] texts = node.getTexts();
        if (texts != null) {
            for (String t : texts) {
                if (t != null && !t.isBlank()) {
                    return "«" + shorten(t.replace('\n', ' ').trim(), 26) + "»";
                }
            }
        }
        return node.getType();
    }

    static String shorten(String text, int max) {
        return text.length() > max ? text.substring(0, max - 1) + "…" : text;
    }

    static String fmt(double value) {
        if (Math.abs(value - Math.rint(value)) < 0.05) {
            return String.valueOf(Math.round(value));
        }
        return String.format(Locale.ROOT, "%.1f", value);
    }

    /** Сторона узла, к которой относится якорь (u, v): N, S, W, E. */
    static String sideOf(double u, double v) {
        if (Math.abs(u - 0.5) >= Math.abs(v - 0.5)) {
            return u >= 0.5 ? "E" : "W";
        }
        return v >= 0.5 ? "S" : "N";
    }
}
