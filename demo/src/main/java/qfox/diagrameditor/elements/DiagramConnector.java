package qfox.diagrameditor.elements;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import qfox.diagrameditor.elementShapes.ConnectorShape;
import qfox.diagrameditor.elementShapes.LinkTextShape;
import qfox.diagrameditor.elementShapes.NotationShapes;
import qfox.diagrameditor.elementShapes.Shape;
import qfox.diagrameditor.elementShapes.ShapesFactory;

import javafx.geometry.Point2D;

/**
 * Связь между элементами диаграммы. Концы привязаны к сторонам узлов (якоря) и следуют за ними,
 * между концами можно добавить промежуточные точки. У связи три подписи: на линии, у начала и у конца.
 *
 * Ортогональная связь прокладывается только по горизонтали и вертикали: между соседними точками,
 * не лежащими на одной прямой, автоматически вставляется угол. Прямая связь идёт отрезками
 * через все свои точки.
 */
public class DiagramConnector implements DiagramElement {

    private static final double EPS = 0.5;       // допуск: точки ближе считаются совпадающими
    private static final double LABEL_GAP = 5;   // отступ подписи от линии

    /** Типы связей из первой версии редактора: у них по умолчанию одна подпись «text». */
    private static final List<String> BASIC_TYPES = Arrays.asList(
            "Line", "Arrow", "UML Direct Association", "UML Aggregation", "UML Composition",
            "UML Generalization", "UML Realization", "UML Dependency", "Dashed Line");

    public static final int LABEL = 0;           // подпись на линии
    public static final int LABEL_START = 1;     // подпись у начала
    public static final int LABEL_END = 2;       // подпись у конца

    private String type;
    private DiagramElement fromElement;
    private DiagramElement toElement;
    private Point2D fromAnchor;                  // (u, v) — положение конца на узле-источнике в долях стороны; null — конец свободен
    private Point2D toAnchor;
    private Point2D fromPoint;                   // координаты свободного конца
    private Point2D toPoint;
    private ArrayList<Point2D> points = new ArrayList<>();    // промежуточные точки излома
    private String[] texts = {"", "", ""};
    private Point2D[] labelOffsets = {new Point2D(0, 0), new Point2D(0, 0), new Point2D(0, 0)};
    private Shape[] shape;
    private List<Point2D> route;                 // вычисленная ломаная (кэш)
    private Boolean orthogonalOverride;           // null — как у типа связи; true/false — выбрано в параметрах

    public DiagramConnector(String type, Point2D from, Point2D to) {
        this.type = type;
        this.shape = ShapesFactory.createConnectorShapes(type);
        if (shape == null) {
            throw new IllegalArgumentException("Неизвестный тип связи: " + type);
        }
        this.fromPoint = from;
        this.toPoint = to;
        if (BASIC_TYPES.contains(type)) {
            texts[LABEL] = "text";
        } else if (type.equals("Связь ERD")) {
            texts[LABEL_START] = "1";
            texts[LABEL_END] = "N";
        }
    }

    /** Положение и размер задают начало и конец линии, как в первой версии редактора. */
    public DiagramConnector(String type, String[] texts, DiagramElement fromElement, DiagramElement toElement, Point2D position, Point2D size) {
        this(type, position, position.add(size));
        this.fromElement = fromElement;
        this.toElement = toElement;
        setTexts(texts);
    }

    public DiagramConnector(String type, DiagramElement fromElement, DiagramElement toElement, Point2D position) {
        this(type, position, position.add(new Point2D(100, 0)));
        this.fromElement = fromElement;
        this.toElement = toElement;
    }

    public DiagramConnector(String type, DiagramElement fromElement, DiagramElement toElement) {
        this(type, fromElement, toElement, new Point2D(0, 0));
    }

    // ------------------------------------------------------------------ концы и привязка

    public DiagramElement getFromElement() {
        return fromElement;
    }

    public DiagramElement getToElement() {
        return toElement;
    }

    public Point2D getFromAnchor() {
        return fromAnchor;
    }

    public Point2D getToAnchor() {
        return toAnchor;
    }

    /** Начало линии: на контуре узла, если конец привязан, иначе свободная точка. */
    public Point2D startPoint() {
        if (fromElement instanceof DiagramNode node && fromAnchor != null) {
            return node.anchorPoint(fromAnchor);
        }
        return fromPoint;
    }

    public Point2D endPoint() {
        if (toElement instanceof DiagramNode node && toAnchor != null) {
            return node.anchorPoint(toAnchor);
        }
        return toPoint;
    }

    /** Привязать начало к узлу; anchor — (u, v), см. DiagramNode.anchorPoint. */
    public void attachFrom(DiagramElement element, Point2D anchor) {
        if (fromElement instanceof DiagramNode old) {
            old.removeConnectedElement(this);
        }
        fromElement = element;
        fromAnchor = anchor;
        if (element instanceof DiagramNode node) {
            node.addConnectedElement(this);
            fromPoint = node.anchorPoint(anchor);
        }
        invalidate();
    }

    public void attachTo(DiagramElement element, Point2D anchor) {
        if (toElement instanceof DiagramNode old) {
            old.removeConnectedElement(this);
        }
        toElement = element;
        toAnchor = anchor;
        if (element instanceof DiagramNode node) {
            node.addConnectedElement(this);
            toPoint = node.anchorPoint(anchor);
        }
        invalidate();
    }

    /** Отвязать начало и поставить его в заданную точку. */
    public void detachFrom(Point2D point) {
        if (fromElement instanceof DiagramNode old) {
            old.removeConnectedElement(this);
        }
        fromElement = null;
        fromAnchor = null;
        fromPoint = point;
        invalidate();
    }

    public void detachTo(Point2D point) {
        if (toElement instanceof DiagramNode old) {
            old.removeConnectedElement(this);
        }
        toElement = null;
        toAnchor = null;
        toPoint = point;
        invalidate();
    }

    public void setFromElement(DiagramElement element) {
        if (element == null) {
            detachFrom(startPoint());
        } else {
            attachFrom(element, anchorOn(element, startPoint()));
        }
    }

    public void setToElement(DiagramElement element) {
        if (element == null) {
            detachTo(endPoint());
        } else {
            attachTo(element, anchorOn(element, endPoint()));
        }
    }

    /** Якорь на узле, ближайший к точке (для привязки без указания якоря). */
    private static Point2D anchorOn(DiagramElement element, Point2D point) {
        if (element instanceof DiagramNode node) {
            return node.anchorFor(point, null);
        }
        return new Point2D(0.5, 0.5);
    }

    // ------------------------------------------------------------------ промежуточные точки

    public List<Point2D> getPoints() {
        return points;
    }

    public void addPoint(Point2D point) {
        points.add(point);
        invalidate();
    }

    /** Убирает все промежуточные точки (маршрут снова строится автоматически). */
    public void clearPoints() {
        if (!points.isEmpty()) {
            points.clear();
            invalidate();
        }
    }

    /** Вставляет промежуточную точку на линию: ближе всего к заданной точке и по порядку вдоль линии. */
    public int insertPointAt(Point2D point) {
        List<Point2D> pts = route();
        Point2D onLine = point;
        double bestDistance = Double.MAX_VALUE;
        double travelled = 0, at = 0;
        for (int i = 1; i < pts.size(); i++) {
            Point2D a = pts.get(i - 1), b = pts.get(i);
            Point2D d = b.subtract(a);
            double len2 = d.getX() * d.getX() + d.getY() * d.getY();
            double k = len2 < 1e-12 ? 0 : Math.max(0, Math.min(1, point.subtract(a).dotProduct(d) / len2));
            Point2D candidate = a.add(d.multiply(k));
            double dist = candidate.distance(point);
            if (dist < bestDistance) {
                bestDistance = dist;
                onLine = candidate;
                at = travelled + Math.sqrt(len2) * k;
            }
            travelled += Math.sqrt(len2);
        }
        // Промежуточные точки нумеруются строго по порядку пути вдоль линии.
        // Проекция каждой точки ищется только начиная с места предыдущей: даже если
        // ортогональная прокладка слегка сдвинула точку с ломаной, порядок не ломается.
        int index = 0;
        double previousArc = 0;
        for (Point2D waypoint : points) {
            double position = routeArcAtOrAfter(pts, waypoint, previousArc);
            previousArc = position;
            if (position <= at + EPS) {
                index++;
            }
        }
        points.add(index, onLine);
        invalidate();
        return index;
    }

    /** Ближайшая к точке позиция на ломаной, не раньше minArc (в единицах пройденного пути). */
    private static double routeArcAtOrAfter(List<Point2D> pts, Point2D point, double minArc) {
        double bestDistance = Double.MAX_VALUE;
        double bestArc = minArc;
        double travelled = 0;
        for (int i = 1; i < pts.size(); i++) {
            Point2D a = pts.get(i - 1), b = pts.get(i);
            Point2D d = b.subtract(a);
            double len2 = d.getX() * d.getX() + d.getY() * d.getY();
            if (len2 <= 1e-12) {
                continue;
            }
            double len = Math.sqrt(len2);
            double segStart = travelled, segEnd = travelled + len;
            travelled = segEnd;
            if (segEnd < minArc - EPS) {
                continue;
            }
            double k = Math.max(0, Math.min(1, point.subtract(a).dotProduct(d) / len2));
            double arc = Math.max(minArc, Math.min(segEnd, segStart + len * k));
            double kk = (arc - segStart) / len;
            Point2D candidate = a.add(d.multiply(kk));
            double distance = candidate.distance(point);
            if (distance < bestDistance) {
                bestDistance = distance;
                bestArc = arc;
            }
        }
        return bestArc;
    }

    public void setPoint(int index, Point2D point) {
        points.set(index, point);
        invalidate();
    }

    public void removePoint(int index) {
        points.remove(index);
        invalidate();
    }

    /** Убирает промежуточные точки, совпавшие с другой промежуточной точкой (при переносе точки на точку). */
    public void removeDuplicatePoints() {
        boolean changed = false;
        for (int i = 0; i < points.size(); i++) {
            for (int j = points.size() - 1; j > i; j--) {
                if (points.get(i).distance(points.get(j)) < 0.01) {
                    points.remove(j);
                    changed = true;
                }
            }
        }
        if (changed) {
            invalidate();
        }
    }

    /** Расстояние от точки до ломаной. */
    public double distanceToRoute(Point2D point) {
        List<Point2D> pts = route();
        double best = Double.MAX_VALUE;
        for (int i = 1; i < pts.size(); i++) {
            Point2D a = pts.get(i - 1), b = pts.get(i);
            Point2D d = b.subtract(a);
            double len2 = d.getX() * d.getX() + d.getY() * d.getY();
            double t = len2 < 1e-9 ? 0 : Math.max(0, Math.min(1, point.subtract(a).dotProduct(d) / len2));
            best = Math.min(best, a.add(d.multiply(t)).distance(point));
        }
        return best;
    }

    // ------------------------------------------------------------------ подписи

    public Point2D getLabelOffset(int index) {
        return labelOffsets[index];
    }

    public void setLabelOffset(int index, Point2D offset) {
        labelOffsets[index] = offset;
        invalidate();
    }

    /** Сдвиги подписей относительно автоматического положения (по одному на каждую подпись). */
    public Point2D[] getLabelOffsets() {
        return new Point2D[]{labelOffsets[0], labelOffsets[1], labelOffsets[2]};
    }

    // ------------------------------------------------------------------ прокладка

    public boolean isOrthogonal() {
        return orthogonalOverride != null ? orthogonalOverride : ShapesFactory.isOrthogonal(type);
    }

    /** Явное переключение ортогональности (null — вернуть поведение типа связи). */
    public void setOrthogonalOverride(Boolean orthogonal) {
        this.orthogonalOverride = orthogonal;
        invalidate();
    }

    /** Сделать связь прямой (orthogonal=false) или ортогональной (true). */
    public void setOrthogonal(boolean orthogonal) {
        setOrthogonalOverride(orthogonal);
    }

    /** Сохранённое переопределение ортогональности; null — как у типа связи. */
    public Boolean getOrthogonalOverride() {
        return orthogonalOverride;
    }

    /** Вся ломаная от начала к концу, включая автоматические углы. */
    public List<Point2D> route() {
        if (route == null) {
            ArrayList<Point2D> base = new ArrayList<>();
            base.add(startPoint());
            base.addAll(points);
            base.add(endPoint());
            route = isOrthogonal() ? ortho(base) : clean(base);
        }
        return route;
    }

    /** Сбрасывает вычисленную ломаную; вызывается после любого изменения концов или точек. */
    public void invalidate() {
        route = null;
    }

    /** Вызывается узлом, к которому привязана связь, когда он перемещается или меняет размер. */
    public void updateConnections() {
        invalidate();
    }

    /** Ось стороны узла: true — горизонталь (сторона E или W), false — вертикаль; null — конец свободен. */
    private static Boolean sideAxis(DiagramElement element, Point2D anchor) {
        if (!(element instanceof DiagramNode node) || anchor == null) {
            return null;
        }
        if (ShapesFactory.outlineOf(node.getType()) == NotationShapes.Outline.DIAMOND) {
            // у ромба левая и правая вершины — горизонтальные стороны, точки верхних и нижних граней — вертикальные
            return Math.abs(anchor.getY() - 0.5) < 1e-6;
        }
        return Math.abs(anchor.getX() - 0.5) >= Math.abs(anchor.getY() - 0.5);
    }

    /** Знак направления от узла наружу вдоль оси. */
    private static double outward(Point2D anchor, boolean horizontal) {
        return horizontal ? (anchor.getX() >= 0.5 ? 1 : -1) : (anchor.getY() >= 0.5 ? 1 : -1);
    }

    /** Отступ, на который линия отходит от узла при обходе и от точки при развороте. */
    private static final double MARGIN = 20;

    /** Габарит узла начала или конца связи с отступом: линия не должна проходить внутри него. */
    private record Box(double minX, double maxX, double minY, double maxY) {

        double alongMin(boolean alongX) {
            return alongX ? minX : minY;
        }

        double alongMax(boolean alongX) {
            return alongX ? maxX : maxY;
        }

        double acrossMin(boolean alongX) {
            return alongX ? minY : minX;
        }

        double acrossMax(boolean alongX) {
            return alongX ? maxY : maxX;
        }

        boolean holds(double value, double min, double max) {
            return min + EPS < value && value < max - EPS;
        }

        boolean holdsAlong(double value, boolean alongX) {
            return holds(value, alongMin(alongX), alongMax(alongX));
        }

        boolean holdsAcross(double value, boolean alongX) {
            return holds(value, acrossMin(alongX), acrossMax(alongX));
        }
    }

    /** Условия на конце перегона: ось (true — горизонталь, null — свободно), направление вдоль неё и габарит узла. */
    private record Port(Boolean axis, Double dir, Box box) {
    }

    private static final Port FREE = new Port(null, null, null);

    /**
     * Ортогональная прокладка: конец отходит от своей стороны узла, каждая промежуточная точка становится
     * поворотом маршрута (линия входит в неё по одной оси и выходит по другой), а между соседними опорными
     * точками при необходимости вставляются углы.
     */
    private List<Point2D> ortho(ArrayList<Point2D> base) {
        int n = base.size();
        if (n < 2) {
            return base;
        }
        ArrayList<Port> enter = new ArrayList<>();
        ArrayList<Port> leave = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            enter.add(null);
            leave.add(null);
        }
        for (int i = 0; i < n; i++) {
            if (i == 0 || i == n - 1) {
                boolean start = i == 0;
                Port fixed = port(start ? fromElement : toElement, start ? fromAnchor : toAnchor, start);
                if (start) {
                    leave.set(0, fixed);
                } else {
                    enter.set(n - 1, fixed);
                }
            } else {
                // Точка излома задаёт сам поворот: оси подхода и отхода выбираются по соседним точкам
                // и делаются разными, если точка не лежит на одной прямой с соседями.
                Point2D prev = base.get(i - 1), cur = base.get(i), next = base.get(i + 1);
                double dxIn = cur.getX() - prev.getX(), dyIn = cur.getY() - prev.getY();
                double dxOut = next.getX() - cur.getX(), dyOut = next.getY() - cur.getY();
                boolean straightX = Math.abs(dyIn) < EPS && Math.abs(dyOut) < EPS;
                boolean straightY = Math.abs(dxIn) < EPS && Math.abs(dxOut) < EPS;
                boolean alongIn;
                boolean alongOut;
                if (straightX) {
                    alongIn = true;
                    alongOut = true;
                } else if (straightY) {
                    alongIn = false;
                    alongOut = false;
                } else {
                    alongIn = Math.abs(dxIn) >= Math.abs(dyIn);
                    alongOut = Math.abs(dxOut) >= Math.abs(dyOut);
                    if (alongIn == alongOut) {
                        alongOut = !alongIn;        // в точке излома направление меняется на перпендикулярное
                    }
                }
                enter.set(i, new Port(alongIn, null, null));
                leave.set(i, new Port(alongOut, null, null));
            }
        }
        ArrayList<Point2D> out = new ArrayList<>();
        out.add(base.get(0));
        for (int i = 1; i < n; i++) {
            routeLeg(out, base.get(i - 1), leave.get(i - 1), base.get(i), enter.get(i));
        }
        return clean(out);
    }

    /** Почти совпадающие координаты опорных точек (ближе SNAP) считаются одной линией — без мелких уступов. */
    private static final double SNAP = 8;

    /** Конец на стороне узла: ось стороны, направление (из узла — для начала, в узел — для конца) и габарит узла. */
    private static Port port(DiagramElement element, Point2D anchor, boolean start) {
        Boolean axis = sideAxis(element, anchor);
        if (axis == null || !(element instanceof DiagramNode node)) {
            return FREE;
        }
        boolean alongX = axis;
        Point2D pos = node.getPosition(), size = node.getSize();
        double along = coord(pos, alongX), across = coord(pos, !alongX);
        double alongTo = along + coord(size, alongX), acrossTo = across + coord(size, !alongX);
        double dir = outward(anchor, alongX);
        Box box = alongX
                ? new Box(along, alongTo, across, acrossTo)
                : new Box(across, acrossTo, along, alongTo);
        return new Port(axis, start ? dir : -dir, box);
    }

    private static double coord(Point2D point, boolean x) {
        return x ? point.getX() : point.getY();
    }

    /** Координаты перегона: (p, q) — начало, (r, s) — конец; p и r отсчитываются вдоль оси, q и s — поперёк. */
    private static void addCorner(List<Point2D> out, double along, double across, boolean alongX) {
        out.add(alongX ? new Point2D(along, across) : new Point2D(across, along));
    }

    /** Прокладывает перегон от a к b: добавляет к маршруту углы перегона и точку b. */
    private static void routeLeg(List<Point2D> out, Point2D a, Port from, Point2D b, Port to) {
        double dx = b.getX() - a.getX(), dy = b.getY() - a.getY();
        if (Math.abs(dx) < EPS && Math.abs(dy) < EPS) {
            out.add(b);
            return;
        }
        // свободный конец получает ось другого конца; если свободны оба — вдоль более длинной стороны перегона
        boolean exitX = from.axis() != null ? from.axis() : to.axis() != null ? !to.axis() : Math.abs(dx) >= Math.abs(dy);
        boolean entryX = to.axis() != null ? to.axis() : !exitX;
        boolean alongX = exitX;
        double p = coord(a, alongX), q = coord(a, !alongX), r = coord(b, alongX), s = coord(b, !alongX);
        if (exitX == entryX) {
            sameAxisLeg(out, p, q, from.dir(), from.box(), r, s, to.dir(), to.box(), alongX);
        } else {
            crossAxisLeg(out, p, q, from.dir(), from.box(), r, s, to.dir(), to.box(), alongX);
        }
        out.add(b);
    }

    /** Перегон вдоль одной оси: прямая, ступенька из двух углов или объезд, если направления концов не дают пройти прямо. */
    private static void sameAxisLeg(List<Point2D> out, double p, double q, Double u, Box start,
                                    double r, double s, Double v, Box end, boolean alongX) {
        if (Math.abs(r - p) < EPS) {
            return;                         // вдоль оси перегона нет: линия сразу идёт к точке поперёк
        }
        if (Math.abs(s - q) < SNAP) {
            // почти на одной прямой: прямая годится, если оба направления совпадают с ней;
            // остаточный поперечный сдвиг меньше SNAP делается ступенькой у самого конца
            int forward = r > p ? 1 : -1;
            if ((u == null || u == forward) && (v == null || v == forward)) {
                if (Math.abs(s - q) >= EPS) {
                    double m = (p + r) / 2;
                    addCorner(out, m, q, alongX);
                    addCorner(out, m, s, alongX);
                }
                return;
            }
            double ud = u != null ? u : (v != null ? -v : 1), vd = v != null ? v : -ud;
            double across = clearAcross(q + MARGIN, p + ud * MARGIN, r - vd * MARGIN, start, end, alongX);
            addCorner(out, p + ud * MARGIN, q, alongX);
            addCorner(out, p + ud * MARGIN, across, alongX);
            addCorner(out, r - vd * MARGIN, across, alongX);
            addCorner(out, r - vd * MARGIN, s, alongX);
            return;
        }
        double lower = Double.NEGATIVE_INFINITY, upper = Double.POSITIVE_INFINITY;
        // отступ от концов не больше половины перегона: иначе короткий перегон не уложить без петли
        double mrg = Math.min(MARGIN, Math.abs(r - p) / 2);
        if (u != null) {
            if (u > 0) {
                lower = p + mrg;
            } else {
                upper = p - mrg;
            }
        }
        if (v != null) {
            if (v > 0) {
                upper = Math.min(upper, r - mrg);
            } else {
                lower = Math.max(lower, r + mrg);
            }
        }
        if (lower <= upper) {
            // ступенька: поперечный участок посередине, но не ближе отступа к точке с заданным направлением
            double m = Math.max(Math.min((p + r) / 2, upper), lower);
            addCorner(out, m, q, alongX);
            addCorner(out, m, s, alongX);
            return;
        }
        // направления концов несовместимы: объезд с двумя поперечными участками
        double side = r >= p ? 1 : -1;
        double ud = u != null ? u : side, vd = v != null ? v : side;
        double across = clearAcross((q + s) / 2, p + ud * MARGIN, r - vd * MARGIN, start, end, alongX);
        addCorner(out, p + ud * MARGIN, q, alongX);
        addCorner(out, p + ud * MARGIN, across, alongX);
        addCorner(out, r - vd * MARGIN, across, alongX);
        addCorner(out, r - vd * MARGIN, s, alongX);
    }

    /** Поперечная координата участка разворота: уводится за габарит узла, если участок прошёл бы сквозь узел. */
    private static double clearAcross(double across, double from, double to, Box start, Box end, boolean alongX) {
        double lo = Math.min(from, to), hi = Math.max(from, to);
        for (Box box : new Box[]{start, end}) {
            if (box == null) {
                continue;
            }
            boolean alongside = lo < box.alongMax(alongX) - EPS && box.alongMin(alongX) + EPS < hi;
            if (alongside && box.holdsAcross(across, alongX)) {
                double min = box.acrossMin(alongX), max = box.acrossMax(alongX);
                across = across > (min + max) / 2 ? max + MARGIN : min - MARGIN;
            }
        }
        return across;
    }

    /**
     * Перегон между перпендикулярными осями: (p, q) — начало, линия уходит из него вдоль первой координаты;
     * (r, s) — конец, линия приходит в него вдоль второй координаты.
     */
    private static void crossAxisLeg(List<Point2D> out, double p, double q, Double u, Box start,
                                     double r, double s, Double v, Box end, boolean alongX) {
        boolean exitOk = u == null || u * (r - p) > EPS;
        double p1 = p, q1 = q;              // точка, от которой остаётся дойти до конца
        if (!exitOk) {
            // конец не с той стороны, куда уходит линия из начала: отступить наружу и обойти узел начала
            double ud = u != null ? u : (r >= p ? 1 : -1);
            p1 = p + ud * MARGIN;
            q1 = s >= q ? start.acrossMax(alongX) + MARGIN : start.acrossMin(alongX) - MARGIN;
            addCorner(out, p1, q, alongX);
            addCorner(out, p1, q1, alongX);
        }
        // угол перед концом — (r, q1); если бы так линия вошла в узел конца не с той стороны — подойти сбоку
        boolean insideEnd = end != null && end.holdsAlong(r, alongX) && end.holdsAcross(q1, alongX);
        boolean simple = (v == null || v * (s - q1) > -EPS) && !insideEnd;
        if (simple) {
            if (v == null && Math.abs(q1 - q) < EPS && Math.abs(s - q1) >= EPS && Math.abs(r - p) > EPS
                    && Math.abs(r - p) >= Math.abs(s - q1) - EPS) {
                double m = (p + r) / 2;
                if (Math.abs(m - p) > EPS && Math.abs(m - r) > EPS) {
                    addCorner(out, m, q1, alongX);
                    addCorner(out, m, s, alongX);
                    return;
                }
            }
            addCorner(out, r, q1, alongX);
            return;
        }
        double vd = v != null ? v : (s >= q1 ? 1 : -1);
        double s1 = s - vd * MARGIN;
        double x1 = r;
        if (end != null) {
            double min = end.alongMin(alongX), max = end.alongMax(alongX);
            x1 = p1 < min ? min - MARGIN : p1 > max ? max + MARGIN : (p1 - min < max - p1 ? min - MARGIN : max + MARGIN);
        }
        addCorner(out, x1, q1, alongX);
        addCorner(out, x1, s1, alongX);
        addCorner(out, r, s1, alongX);
    }

    /** Убирает совпадающие точки и точки, лежащие на прямой между соседними. */
    private static List<Point2D> clean(List<Point2D> pts) {
        ArrayList<Point2D> res = new ArrayList<>();
        for (Point2D p : pts) {
            if (res.isEmpty() || res.get(res.size() - 1).distance(p) >= EPS) {
                res.add(p);
            } else {
                res.set(res.size() - 1, p);
            }
        }
        for (int i = 1; i < res.size() - 1; ) {
            Point2D a = res.get(i - 1), b = res.get(i), c = res.get(i + 1);
            boolean collinear = (Math.abs(a.getX() - b.getX()) < EPS && Math.abs(b.getX() - c.getX()) < EPS)
                    || (Math.abs(a.getY() - b.getY()) < EPS && Math.abs(b.getY() - c.getY()) < EPS);
            if (collinear) {
                res.remove(i);
            } else {
                i++;
            }
        }
        if (res.size() == 1) {
            res.add(res.get(0).add(new Point2D(EPS, 0)));
        }
        return res;
    }

    // ------------------------------------------------------------------ положение подписей

    private List<Point2D> hops = List.of();        // «мостики»: задаются холстом перед отрисовкой

    /** «Мостики» — точки, где эту связь пересекают вертикальные участки других; подпись их обходит. */
    public void setHops(List<Point2D> hops) {
        this.hops = hops;
    }

    /**
     * «Мостики» всех связей: места, где горизонтальный участок одной связи пересекает вертикальный
     * участок другой. Общий расчёт для холста и автоматического упорядочивания, чтобы подписи
     * разводились с учётом тех же мостиков, которые затем будут нарисованы.
     */
    public static Map<DiagramConnector, List<Point2D>> computeHops(List<DiagramConnector> connectors) {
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


    /** Опорная точка подписи: у начала и у конца — на линии рядом с концом, основная — на середине самого длинного участка. */
    public Point2D labelAnchor(int index) {
        List<Point2D> pts = route();
        Point2D a, b;
        if (index == LABEL_START) {
            a = pts.get(0);
            b = pts.get(1);
        } else if (index == LABEL_END) {
            a = pts.get(pts.size() - 1);
            b = pts.get(pts.size() - 2);
        } else {
            int k = longestSegment(pts, true);
            a = pts.get(k);
            b = pts.get(k + 1);
            return new Point2D((a.getX() + b.getX()) / 2, (a.getY() + b.getY()) / 2);
        }
        Point2D u = direction(a, b);
        return a.add(u.multiply(Math.min(10, a.distance(b) / 2)));
    }

    /**
     * Опорная точка основной подписи: середина самого широкого свободного промежутка самого длинного
     * горизонтального участка (заняты подписи у концов и «мостики»); когда подпись не помещается,
     * она поднимается строкой выше линии.
     */
    private Point2D mainLabelAnchor() {
        List<Point2D> pts = route();
        int k = longestSegment(pts, true);
        Point2D a = pts.get(k), b = pts.get(k + 1);
        Point2D u = direction(a, b);
        double len = a.distance(b);
        Point2D mid = new Point2D((a.getX() + b.getX()) / 2, (a.getY() + b.getY()) / 2);
        double width = LinkTextShape.widthOf(text(LABEL));
        if (Math.abs(u.getY()) > Math.abs(u.getX())) {
            return mid;
        }

        // занятые промежутки вдоль участка: подписи у концов и «мостики»
        ArrayList<double[]> blocked = new ArrayList<>();
        if (k == 0 && !text(LABEL_START).isEmpty()) {
            blocked.add(new double[]{0, 15 + LinkTextShape.widthOf(text(LABEL_START)) + 6});
        }
        if (k == pts.size() - 2 && !text(LABEL_END).isEmpty()) {
            blocked.add(new double[]{len - 15 - LinkTextShape.widthOf(text(LABEL_END)) - 6, len});
        }
        for (Point2D hop : hops) {
            double at = (hop.getX() - a.getX()) * Math.signum(b.getX() - a.getX());
            if (Math.abs(hop.getY() - a.getY()) < 1 && at > 0 && at < len) {
                blocked.add(new double[]{at - ConnectorShape.HOP - 5, at + ConnectorShape.HOP + 5});
            }
        }
        blocked.sort(Comparator.comparingDouble(interval -> interval[0]));

        double lo = 0, hi = len, best = -1, cursor = 0;
        for (double[] interval : blocked) {
            if (interval[0] - cursor > best) {
                lo = cursor;
                hi = interval[0];
                best = interval[0] - cursor;
            }
            cursor = Math.max(cursor, interval[1]);
        }
        if (len - cursor > best) {
            lo = cursor;
            hi = len;
            best = len - cursor;
        }

        if (best >= width + 4) {
            // подпись целиком внутри свободного промежутка
            double centre = Math.max(Math.min((lo + hi) / 2, hi - width / 2 - 2), lo + width / 2 + 2);
            return a.add(u.multiply(centre));
        }

        // строкой выше: линия и «мостик» остаются видны
        double lift = LinkTextShape.heightOf(text(LABEL)) + 4;
        return mid.subtract(0, lift);
    }

    private String text(int index) {
        return index < texts.length && texts[index] != null ? texts[index] : "";
    }

    /** Единичный вектор движения вдоль линии у опорной точки подписи (у конца — по направлению к концу). */
    private Point2D labelDirection(int index) {
        List<Point2D> pts = route();
        if (index == LABEL_START) {
            return direction(pts.get(0), pts.get(1));
        }
        if (index == LABEL_END) {
            return direction(pts.get(pts.size() - 2), pts.get(pts.size() - 1));
        }
        int k = longestSegment(pts, true);
        return direction(pts.get(k), pts.get(k + 1));
    }

    public LinkTextShape.HAlign labelHAlign(int index) {
        Point2D u = labelDirection(index);
        boolean horizontal = Math.abs(u.getX()) >= Math.abs(u.getY());
        if (index == LABEL_START) {
            return !horizontal || u.getX() > 0 ? LinkTextShape.HAlign.LEFT : LinkTextShape.HAlign.RIGHT;
        }
        if (index == LABEL_END) {
            return horizontal && u.getX() > 0 ? LinkTextShape.HAlign.RIGHT : LinkTextShape.HAlign.LEFT;
        }
        return horizontal ? LinkTextShape.HAlign.CENTER : LinkTextShape.HAlign.LEFT;
    }

    public LinkTextShape.VAlign labelVAlign(int index) {
        Point2D u = labelDirection(index);
        boolean horizontal = Math.abs(u.getX()) >= Math.abs(u.getY());
        if (horizontal) {
            return LinkTextShape.VAlign.BOTTOM;
        }
        return index == LABEL_START && u.getY() > 0 ? LinkTextShape.VAlign.TOP : LinkTextShape.VAlign.CENTER;
    }

    /** Самый длинный участок; при horizontalFirst горизонтальные участки предпочтительнее — на них читается подпись. */
    private static int longestSegment(List<Point2D> pts, boolean horizontalFirst) {
        int best = 0, bestHorizontal = -1;
        double bestLength = -1, bestHorizontalLength = -1;
        for (int i = 1; i < pts.size(); i++) {
            Point2D a = pts.get(i - 1), b = pts.get(i);
            double len = a.distance(b);
            boolean horizontal = Math.abs(a.getX() - b.getX()) >= Math.abs(a.getY() - b.getY());
            if (len > bestLength) {
                bestLength = len;
                best = i - 1;
            }
            if (horizontal && len > bestHorizontalLength) {
                bestHorizontalLength = len;
                bestHorizontal = i - 1;
            }
        }
        return horizontalFirst && bestHorizontal >= 0 ? bestHorizontal : best;
    }

    private static Point2D direction(Point2D from, Point2D to) {
        Point2D d = to.subtract(from);
        return d.magnitude() < 1e-9 ? new Point2D(1, 0) : d.normalize();
    }

    /** Пересчитывает подпись: опорная точка, отступ от линии и сдвиг, заданный пользователем. */
    private void placeLabel(LinkTextShape ts, int i) {
        ts.setText(i < texts.length && texts[i] != null ? texts[i] : "");
        Point2D a = i == LABEL ? mainLabelAnchor() : labelAnchor(i);
        LinkTextShape.HAlign h = labelHAlign(i);
        LinkTextShape.VAlign v = labelVAlign(i);
        double x = a.getX() + (h == LinkTextShape.HAlign.LEFT ? LABEL_GAP : h == LinkTextShape.HAlign.RIGHT ? -LABEL_GAP : 0);
        double y = a.getY() + (v == LinkTextShape.VAlign.BOTTOM ? -3 : v == LinkTextShape.VAlign.TOP ? 3 : 0);
        Point2D off = labelOffsets[i];
        ts.setAnchor(new Point2D(x + off.getX(), y + off.getY()));
        ts.setAlign(h, v);
    }

    private void updateShapes() {
        List<Point2D> pts = route();
        for (Shape s : shape) {
            if (s instanceof ConnectorShape cs) {
                cs.setPoints(pts);
            } else if (s instanceof LinkTextShape ts) {
                placeLabel(ts, ts.getIndex());
            }
        }
    }

    // ------------------------------------------------------------------ состояние (отмена и повтор)

    /** Снимок формы связи для отмены редактирования. */
    public ConnectorState saveState() {
        return new ConnectorState(fromElement, toElement, fromAnchor, toAnchor, fromPoint, toPoint, points, labelOffsets);
    }

    public void applyState(ConnectorState state) {
        detachFrom(state.fromPoint);
        detachTo(state.toPoint);
        points = new ArrayList<>(state.points);
        for (int i = 0; i < 3; i++) {
            labelOffsets[i] = state.labelOffsets[i];
        }
        if (state.from != null) {
            attachFrom(state.from, state.fromAnchor);
        }
        if (state.to != null) {
            attachTo(state.to, state.toAnchor);
        }
        invalidate();
    }

    // ------------------------------------------------------------------ DiagramElement

    @Override
    public String getType() {
        return type;
    }

    /** Начало линии. */
    @Override
    public Point2D getPosition() {
        return startPoint();
    }

    /** Конец минус начало. */
    @Override
    public Point2D getSize() {
        return endPoint().subtract(startPoint());
    }

    /** Сдвигает всю связь так, чтобы её начало оказалось в заданной точке. */
    @Override
    public void setPosition(Point2D position) {
        Point2D d = position.subtract(startPoint());
        if (fromElement == null) {
            fromPoint = fromPoint.add(d);
        }
        if (toElement == null) {
            toPoint = toPoint.add(d);
        }
        for (int i = 0; i < points.size(); i++) {
            points.set(i, points.get(i).add(d));
        }
        invalidate();
    }

    /** Задаёт новый конец линии (для свободного конца). */
    @Override
    public void setSize(Point2D size) {
        if (toElement == null) {
            toPoint = startPoint().add(size);
        }
        invalidate();
    }

    @Override
    public String[] getTexts() {
        return texts;
    }

    @Override
    public void setTexts(String[] texts) {
        String[] merged = {"", "", ""};
        if (texts != null) {
            for (int i = 0; i < Math.min(3, texts.length); i++) {
                merged[i] = texts[i] != null ? texts[i] : "";
            }
        }
        this.texts = merged;
        invalidate();
    }

    /** Фигуры связи, готовые к отрисовке: линия и подписи. */
    @Override
    public Shape[] getShape() {
        updateShapes();
        return shape;
    }

    @Override
    public String toString() {
        return "DiagramConnector{"
                + "type='" + type + '\''
                + ", fromElement='" + (fromElement != null ? fromElement.toString() : "none") + '\''
                + ", toElement='" + (toElement != null ? toElement.toString() : "none") + '\''
                + ", position=" + getPosition()
                + ", size=" + getSize()
                + '}';
    }

    @Override
    public DiagramElement clone() {
        DiagramConnector copy = new DiagramConnector(this.type, this.texts, this.fromElement, this.toElement, getPosition(), getSize());
        copy.orthogonalOverride = this.orthogonalOverride;
        return copy;
    }
}
