package qfox.diagrameditor.arrange;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javafx.geometry.Point2D;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;

import qfox.diagrameditor.check.CheckRules;
import qfox.diagrameditor.elementShapes.ArrowShape;
import qfox.diagrameditor.elementShapes.ConnectorStyle;
import qfox.diagrameditor.elementShapes.LinkTextShape;
import qfox.diagrameditor.elementShapes.NotationShapes;
import qfox.diagrameditor.elementShapes.Shape;
import qfox.diagrameditor.elementShapes.ShapesFactory;
import qfox.diagrameditor.elementShapes.TextMetrics;
import qfox.diagrameditor.elementShapes.TextShape;
import qfox.diagrameditor.elements.ConnectorTrunks;
import qfox.diagrameditor.elements.Diagram;
import qfox.diagrameditor.elements.DiagramConnector;
import qfox.diagrameditor.elements.DiagramElement;
import qfox.diagrameditor.elements.DiagramNode;
import qfox.diagrameditor.imp.NodeFit;

/**
 * Упорядочивание диаграммы: расставляет части схемы по требованиям.
 * <ul>
 *   <li>фигуры подрастают, пока каждая надпись не поместится в своё поле (центр сохраняется);</li>
 *   <li>блоки раздвигаются: зазор между соединёнными блоками — не меньше двух голов наконечника
 *       (для встречных наконечников — их суммарная длина с запасом), между остальными — не меньше 24 px,
 *       надписи отодвигаются от блоков;</li>
 *   <li>рамки групп подстраиваются под свои узлы, группы раздвигаются как единое целое;</li>
 *   <li>концы связей переходят на обращённые друг к другу стороны и распределяются по стороне
 *       (шаг якорей — не меньше двух полуширин наконечника с запасом), у ромбов — на вершины;</li>
 *   <li>ортогональные связи прокладываются в обход чужих блоков (A* по сетке препятствий);</li>
 *   <li>подписи связей возвращаются в автоматическое положение и разводятся от блоков, наконечников
 *       и других подписей.</li>
 * </ul>
 */
public final class DiagramArrange {

    private static final Set<String> FRAME_TYPES = Set.of("Рамка", "Пунктирная рамка", "Фрагмент",
            "Раздел (горизонтальный)", "Раздел (вертикальный)", "Составное состояние");
    /** Фоновые контейнеры/линии, которые не раздвигаются как обычные блоки. */
    private static final Set<String> BACKGROUND_TYPES = Set.of("Пул BPMN", "Дорожка BPMN", "Линия жизни");
    private static final double PAD = 12;            // отступ от узлов до рамки группы
    private static final double TITLE = 30;          // полоса заголовка рамки
    private static final double STUB = 16;           // минимальный отступ линии от контура блока
    private static final double CLEARANCE = 16;      // минимальный зазор от линии до чужих блоков
    private static final double PARALLEL_LANE = 12;  // минимальный просвет между параллельными линиями
    private static final double LABEL_CLEARANCE = 4; // зазор от линии до надписей на холсте
    private static final double LABEL_GAP = 3;       // просвет между подписями связей
    private static final double MAX_SHIFT = 320;     // насколько может сдвинуться подпись при разводке
    private static final int ROUNDS = 6;
    private static final int SEPARATE_ITERATIONS = 150;

    private DiagramArrange() {
    }

    /** Упорядочивает диаграмму на месте; изменения обратимы (отмена через снимок модели). */
    public static void arrange(Diagram diagram) {
        arrange(diagram, 0);
    }

    /**
     * Упорядочивает диаграмму на месте; gridSize > 1 — блоки и рамки выравниваются по сетке
     * с этим шагом, но не грубее 16 px (при выбранной большей сетке раскладка использует 16 px;
     * при шаге 1 выравнивания нет). priority — выделенные пользователем связи, которые
     * прокладываются с повышенным приоритетом.
     */
    public static void arrange(Diagram diagram, double gridSize) {
        arrange(diagram, gridSize, List.of());
    }

    public static void arrange(Diagram diagram, double gridSize, Collection<DiagramConnector> priority) {
        LayoutPipeline.run(diagram, gridSize, priority);
    }

    /** Итоги одного прохода упорядочивания для журнала метрик. */
    static final class CoreStats {
        boolean layeredApplied;
        int iterations;
    }

    /** Основной проход раскладки; возвращает статистику раскладки и маршрутизации. */
    static CoreStats arrangeCore(Diagram diagram, Collection<DiagramConnector> priority,
                                 String kind, LayoutConstraints constraints) {
        CoreStats stats = new CoreStats();
        double grid = constraints.grid > 1 ? constraints.grid : 0;
        List<DiagramNode> nodes = new ArrayList<>();
        List<DiagramConnector> connectors = new ArrayList<>();
        for (DiagramElement el : diagram.getElements()) {
            if (el instanceof DiagramNode node) {
                nodes.add(node);
            } else if (el instanceof DiagramConnector connector) {
                connectors.add(connector);
            }
        }
        if (nodes.isEmpty()) {
            return stats;
        }
        // Для нотаций с профильной ортогонализацией по умолчанию прямые связи (ассоциации,
        // сообщения вариантов использования и т. п.) раскладываются ортогонально; явно
        // заданную пользователем прямую связь (orthogonalOverride == false) не меняем.
        if (NotationProfile.of(kind).orthogonalizeDefaultStraight) {
            for (DiagramConnector connector : connectors) {
                if (!connector.isOrthogonal() && connector.getOrthogonalOverride() == null) {
                    connector.setOrthogonal(true);
                }
            }
        }
        // 1. фигуры подрастают под текст
        for (DiagramNode node : nodes) {
            if (!FRAME_TYPES.contains(node.getType())) {
                fitNode(node);
            }
        }
        // 2. рамки-контейнеры и их состав
        List<DiagramNode> containers = new ArrayList<>();
        Map<DiagramNode, List<DiagramNode>> members = new IdentityHashMap<>();
        for (DiagramNode frame : nodes) {
            if (!FRAME_TYPES.contains(frame.getType())) {
                continue;
            }
            List<DiagramNode> list = new ArrayList<>();
            for (DiagramNode node : nodes) {
                if (node != frame && !FRAME_TYPES.contains(node.getType()) && contains(frame, node)) {
                    list.add(node);
                }
            }
            if (!list.isEmpty()) {
                containers.add(frame);
                members.put(frame, list);
            }
        }
        // Если рамки перекрываются (например, вырожденная схема со всеми фигурами сразу),
        // узел закрепляется только за самой маленькой объемлющей рамкой: иначе единицы
        // раздвижки и пересчёт рамок усиливают друг друга и координаты расходятся.
        Map<DiagramNode, DiagramNode> frameOwner = new IdentityHashMap<>();
        for (DiagramNode frame : containers) {
            for (DiagramNode member : members.get(frame)) {
                DiagramNode old = frameOwner.get(member);
                if (old == null || frameArea(frame) < frameArea(old)) {
                    frameOwner.put(member, frame);
                }
            }
        }
        for (int i = containers.size() - 1; i >= 0; i--) {
            DiagramNode frame = containers.get(i);
            List<DiagramNode> list = members.get(frame);
            list.removeIf(member -> frameOwner.get(member) != frame);
            if (list.isEmpty()) {
                containers.remove(i);
                members.remove(frame);
            }
        }
        // 3. выравнивание по сетке и раздвижка блоков и рамок
        double minBlockGap = constraints.minBlockGap;
        double labelBlockGap = constraints.labelBlockGap;
        if (grid > 0) {
            for (DiagramNode node : nodes) {
                snapNodeToGrid(node, grid);
            }
            refitFrames(members, grid);
        }
        stats.layeredApplied = LayeredLayout.apply(kind, nodes, connectors, containers, members, constraints);
        if (grid > 0) {
            for (DiagramNode node : nodes) {
                snapNodeToGrid(node, grid);
            }
            refitFrames(members, grid);
        }
        for (int round = 0; round < ROUNDS; round++) {
            stats.iterations++;
            boolean moved = separateBlocks(nodes, connectors, grid, minBlockGap, labelBlockGap);
            refitFrames(members, grid);
            boolean units = separateUnits(nodes, connectors, containers, members, grid, minBlockGap, labelBlockGap);
            if (!moved && !units) {
                break;
            }
            refitFrames(members, grid);
        }
        if (grid > 0) {
            alignToCanvas(nodes, grid);
        }
        // 4. якоря на сторонах, маршруты, подписи
        computeAnchors(nodes, connectors, kind);
        computeRoutes(nodes, connectors, priority);
        // 5. локальная оптимизация: освобождение коридоров и повторная маршрутизация
        stats.iterations += optimizeLayout(nodes, connectors, containers, members, grid, priority,
                constraints, kind);
        ConnectorTrunks.harmonize(diagram);
        resolveParallelRoutes(nodes, connectors, priority, constraints);
        // подписи разводятся с учётом тех же «мостиков», которые затем нарисует холст
        Map<DiagramConnector, List<Point2D>> hops = DiagramConnector.computeHops(connectors);
        for (DiagramConnector connector : connectors) {
            connector.setHops(hops.getOrDefault(connector, List.of()));
        }
        declutterLabels(nodes, connectors);
        diagram.setOrigin(null);        // раскладка больше не исходная: требования проверяются строго
        return stats;
    }

    // ------------------------------------------------------------------ фигуры и текст

    private static void fitNode(DiagramNode node) {
        if (!TextMetrics.ready()) {
            return;
        }
        Point2D before = node.getSize();
        boolean label = isLabelNode(node);
        Point2D after = NodeFit.fit(node, !label);
        double dw = after.getX() - before.getX(), dh = after.getY() - before.getY();
        if (Math.abs(dw) > 0.01 || Math.abs(dh) > 0.01) {
            // центр фигуры остаётся на месте
            Point2D pos = node.getPosition();
            node.setPosition(new Point2D(pos.getX() - dw / 2, pos.getY() - dh / 2));
        }
    }

    /** Выравнивает блок по сетке: размер вверх до кратного шагу, положение — к ближайшему узлу сетки. */
    private static void snapNodeToGrid(DiagramNode node, double grid) {
        Point2D size = node.getSize(), pos = node.getPosition();
        if (!isLabelNode(node)) {
            double w = Math.ceil(size.getX() / grid - 1e-9) * grid;
            double h = Math.ceil(size.getY() / grid - 1e-9) * grid;
            if (Math.abs(w - size.getX()) > 0.01 || Math.abs(h - size.getY()) > 0.01) {
                node.setSize(new Point2D(w, h));
            }
        }
        double x = Math.round(pos.getX() / grid) * grid;
        double y = Math.round(pos.getY() / grid) * grid;
        if (Math.abs(x - pos.getX()) > 0.01 || Math.abs(y - pos.getY()) > 0.01) {
            node.setPosition(new Point2D(x, y));
        }
    }

    /** Сдвигает всю схему кратным шагу сетки, если после раздвижки что-то ушло в отрицательные координаты. */
    private static void alignToCanvas(List<DiagramNode> nodes, double grid) {
        double minX = Double.MAX_VALUE, minY = Double.MAX_VALUE;
        for (DiagramNode node : nodes) {
            minX = Math.min(minX, node.getPosition().getX());
            minY = Math.min(minY, node.getPosition().getY());
        }
        if (minX == Double.MAX_VALUE) {
            return;
        }
        double dx = minX < 0 ? Math.ceil(-minX / grid) * grid : 0;
        double dy = minY < 0 ? Math.ceil(-minY / grid) * grid : 0;
        if (dx == 0 && dy == 0) {
            return;
        }
        for (DiagramNode node : nodes) {
            Point2D p = node.getPosition();
            node.setPosition(new Point2D(p.getX() + dx, p.getY() + dy));
        }
    }

    // ------------------------------------------------------------------ раздвижка блоков

    private interface Item {
        double[] box();

        void move(double dx, double dy);

        boolean label();

        boolean holds(DiagramNode node);
    }

    private static final class NodeItem implements Item {
        final DiagramNode node;
        final boolean label;

        NodeItem(DiagramNode node) {
            this.node = node;
            this.label = isLabelNode(node);
        }

        @Override
        public double[] box() {
            return rect(node);
        }

        @Override
        public void move(double dx, double dy) {
            moveNode(node, dx, dy);
        }

        @Override
        public boolean label() {
            return label;
        }

        @Override
        public boolean holds(DiagramNode n) {
            return n == node;
        }
    }

    private static final class UnitItem implements Item {
        final List<DiagramNode> parts;

        UnitItem(List<DiagramNode> parts) {
            this.parts = parts;
        }

        @Override
        public double[] box() {
            double[] r = rect(parts.get(0));
            double x0 = r[0], y0 = r[1], x1 = r[0] + r[2], y1 = r[1] + r[3];
            for (int i = 1; i < parts.size(); i++) {
                double[] q = rect(parts.get(i));
                x0 = Math.min(x0, q[0]);
                y0 = Math.min(y0, q[1]);
                x1 = Math.max(x1, q[0] + q[2]);
                y1 = Math.max(y1, q[1] + q[3]);
            }
            return new double[]{x0, y0, x1 - x0, y1 - y0};
        }

        @Override
        public void move(double dx, double dy) {
            for (DiagramNode p : parts) {
                moveNode(p, dx, dy);
            }
        }

        @Override
        public boolean label() {
            return false;
        }

        @Override
        public boolean holds(DiagramNode n) {
            return parts.contains(n);
        }
    }

    private static boolean separateBlocks(List<DiagramNode> nodes, List<DiagramConnector> connectors,
                                          double grid, double minBlockGap, double labelBlockGap) {
        List<Item> items = new ArrayList<>();
        for (DiagramNode node : nodes) {
            if (!FRAME_TYPES.contains(node.getType()) && !BACKGROUND_TYPES.contains(node.getType())) {
                items.add(new NodeItem(node));
            }
        }
        return separate(items, connectors, grid, minBlockGap, labelBlockGap);
    }

    private static boolean separateUnits(List<DiagramNode> nodes, List<DiagramConnector> connectors,
                                         List<DiagramNode> containers, Map<DiagramNode, List<DiagramNode>> members,
                                         double grid, double minBlockGap, double labelBlockGap) {
        List<Item> units = new ArrayList<>();
        Set<DiagramNode> inUnit = Collections.newSetFromMap(new IdentityHashMap<>());
        for (DiagramNode frame : containers) {
            List<DiagramNode> parts = new ArrayList<>();
            parts.add(frame);
            parts.addAll(members.get(frame));
            inUnit.add(frame);
            inUnit.addAll(members.get(frame));
            units.add(new UnitItem(parts));
        }
        for (DiagramNode node : nodes) {
            if (FRAME_TYPES.contains(node.getType()) || BACKGROUND_TYPES.contains(node.getType()) || inUnit.contains(node)) {
                continue;
            }
            units.add(new NodeItem(node));
        }
        return separate(units, connectors, grid, minBlockGap, labelBlockGap);
    }

    /** Раздвигает элементы, пока зазор в каждой паре не станет не меньше требуемого. */
    private static boolean separate(List<Item> items, List<DiagramConnector> connectors, double grid,
                                    double minBlockGap, double labelBlockGap) {
        boolean any = false;
        for (int iter = 0; iter < SEPARATE_ITERATIONS; iter++) {
            boolean changed = false;
            for (int i = 0; i < items.size(); i++) {
                for (int j = i + 1; j < items.size(); j++) {
                    Item a = items.get(i), b = items.get(j);
                    double need = requiredGap(a, b, connectors, minBlockGap, labelBlockGap);
                    if (need <= 0) {
                        continue;
                    }
                    double[] ra = a.box(), rb = b.box();
                    if (Rects.gap(ra, rb) + 0.01 >= need) {
                        continue;
                    }
                    double gx = Math.max(0, Math.max(rb[0] - (ra[0] + ra[2]), ra[0] - (rb[0] + rb[2])));
                    double gy = Math.max(0, Math.max(rb[1] - (ra[1] + ra[3]), ra[1] - (rb[1] + rb[3])));
                    double caX = ra[0] + ra[2] / 2, caY = ra[1] + ra[3] / 2, cbX = rb[0] + rb[2] / 2, cbY = rb[1] + rb[3] / 2;
                    double dx, dy;
                    if (gx <= 0.001 && gy <= 0.001) {
                        // блоки перекрываются: раздвигаем по оси меньшего перекрытия
                        double penX = (ra[2] + rb[2]) / 2 - Math.abs(cbX - caX) + need;
                        double penY = (ra[3] + rb[3]) / 2 - Math.abs(cbY - caY) + need;
                        if (penX <= penY) {
                            dx = (cbX >= caX ? 1 : -1) * penX;
                            dy = 0;
                        } else {
                            dx = 0;
                            dy = (cbY >= caY ? 1 : -1) * penY;
                        }
                    } else {
                        double pushX = Math.sqrt(Math.max(0, need * need - gy * gy)) - gx;
                        double pushY = Math.sqrt(Math.max(0, need * need - gx * gx)) - gy;
                        if (pushX <= pushY) {
                            dx = (cbX >= caX ? 1 : -1) * Math.max(0, pushX);
                            dy = 0;
                        } else {
                            dx = 0;
                            dy = (cbY >= caY ? 1 : -1) * Math.max(0, pushY);
                        }
                    }
                    boolean aLabel = a.label(), bLabel = b.label();
                    if (grid > 1) {
                        // шаг раздвижки кратен сетке; правый сдвигается вправо, нижний — вниз:
                        // порядок элементов не нарушается, поэтому раздвижка сходится без колебаний
                        if (Math.abs(dx) > 1e-9) {
                            double q = Math.ceil(Math.abs(dx) / grid - 1e-9) * grid;
                            if (caX <= cbX) {
                                b.move(q, 0);
                            } else {
                                a.move(q, 0);
                            }
                        } else if (Math.abs(dy) > 1e-9) {
                            double q = Math.ceil(Math.abs(dy) / grid - 1e-9) * grid;
                            if (caY <= cbY) {
                                b.move(0, q);
                            } else {
                                a.move(0, q);
                            }
                        } else {
                            continue;
                        }
                    } else {
                        if (Math.abs(dx) + Math.abs(dy) < 1e-6) {
                            continue;
                        }
                        double wa = aLabel && !bLabel ? 1 : !aLabel && bLabel ? 0 : 0.5;
                        a.move(-dx * wa, -dy * wa);
                        b.move(dx * (1 - wa), dy * (1 - wa));
                    }
                    changed = true;
                    any = true;
                }
            }
            if (!changed) {
                break;
            }
        }
        return any;
    }

    /** Сдвиг, округлённый вверх до кратного шагу сетки (по знаку). */
    private static double quantize(double delta, double grid) {
        if (Math.abs(delta) < 1e-9) {
            return 0;
        }
        return Math.signum(delta) * Math.ceil(Math.abs(delta) / grid - 1e-9) * grid;
    }

    /** Требуемый зазор между элементами: для блоков — по наконечникам их связей, для надписей — небольшой. */
    private static double requiredGap(Item a, Item b, List<DiagramConnector> connectors,
                                      double minBlockGap, double labelBlockGap) {
        if (a.label() && b.label()) {
            return 4;
        }
        if (a.label() || b.label()) {
            return Math.max(8, labelBlockGap);
        }
        double need = Math.max(CheckRules.MIN_BLOCK_GAP, minBlockGap);
        for (DiagramConnector c : connectors) {
            DiagramNode from = c.getFromElement() instanceof DiagramNode n ? n : null;
            DiagramNode to = c.getToElement() instanceof DiagramNode n ? n : null;
            if (from == null || to == null || from == to) {
                continue;
            }
            if ((a.holds(from) && b.holds(to)) || (b.holds(from) && a.holds(to))) {
                need = Math.max(need, linkGap(c));
                // между соединёнными блоками должно хватить места на отступы линий от контуров
                // и на параллельные линии, иначе маршрут вынужденно прижимается к блокам
                need = Math.max(need, 2 * connectorClearance(c) + PARALLEL_LANE);
            }
        }
        return need;
    }

    /** Зазор, которого требует связь: 2 × голова наконечника; для встречных наконечников — их сумма с запасом. */
    private static double linkGap(DiagramConnector c) {
        ConnectorStyle style = ShapesFactory.connectorStyle(c.getType());
        if (style == null) {
            return 0;
        }
        double ls = CheckRules.headLength(style.start()), le = CheckRules.headLength(style.end());
        double big = Math.max(ls, le);
        if (big <= 0) {
            return 0;
        }
        return ls > 0 && le > 0
                ? Math.max(CheckRules.GAP_HEAD_FACTOR * big, ls + le + CheckRules.HEAD_SEPARATION)
                : CheckRules.GAP_HEAD_FACTOR * big;
    }

    // ------------------------------------------------------------------ рамки групп

    private static void refitFrames(Map<DiagramNode, List<DiagramNode>> members, double grid) {
        double pad = grid > 1 ? Math.ceil(PAD / grid) * grid : PAD;
        double titlePad = grid > 1 ? Math.ceil(TITLE / grid) * grid : TITLE;
        double minW = grid > 1 ? Math.ceil(40 / grid) * grid : 40;
        double minH = grid > 1 ? Math.ceil(60 / grid) * grid : 60;
        Font bold = TextShape.getDefaultFont() == null ? null
                : Font.font(TextShape.getDefaultFont().getFamily(), FontWeight.BOLD, TextShape.getDefaultFont().getSize());
        for (Map.Entry<DiagramNode, List<DiagramNode>> e : members.entrySet()) {
            DiagramNode frame = e.getKey();
            List<DiagramNode> list = e.getValue();
            if (list.isEmpty()) {
                continue;
            }
            double x0 = Double.MAX_VALUE, y0 = Double.MAX_VALUE, x1 = -Double.MAX_VALUE, y1 = -Double.MAX_VALUE;
            for (DiagramNode m : list) {
                double[] r = rect(m);
                x0 = Math.min(x0, r[0]);
                y0 = Math.min(y0, r[1]);
                x1 = Math.max(x1, r[0] + r[2]);
                y1 = Math.max(y1, r[1] + r[3]);
            }
            String title = firstText(frame);
            double titleW = 0;
            if (!title.isBlank() && TextMetrics.ready() && bold != null) {
                titleW = TextMetrics.width(title.replace('\n', ' '), bold, 6) + 4;
            }
            double w = Math.max(x1 - x0 + 2 * pad, titleW);
            double h = (y1 - y0) + titlePad + pad;
            if (grid > 1) {
                w = Math.ceil(w / grid - 1e-9) * grid;
                h = Math.ceil(h / grid - 1e-9) * grid;
            }
            frame.setPosition(new Point2D(x0 - pad, y0 - titlePad));
            frame.setSize(new Point2D(Math.max(w, minW), Math.max(h, minH)));
        }
    }

    // ------------------------------------------------------------------ якоря и стороны

    private static void computeAnchors(List<DiagramNode> nodes, List<DiagramConnector> connectors, String kind) {
        for (DiagramConnector c : connectors) {
            while (!c.getPoints().isEmpty()) {
                c.removePoint(0);
            }
            for (int i = 0; i < 3; i++) {
                c.setLabelOffset(i, new Point2D(0, 0));
            }
        }
        Set<DiagramConnector> sequenceHandled = Collections.newSetFromMap(new IdentityHashMap<>());
        if (kind.equals(DiagramKind.SEQUENCE)) {
            computeSequenceAnchors(nodes, connectors, sequenceHandled);
        }
        Map<DiagramNode, Integer> index = new IdentityHashMap<>();
        for (int i = 0; i < nodes.size(); i++) {
            index.put(nodes.get(i), i);
        }
        List<int[]> ends = new ArrayList<>();          // [номер узла, сторона, координата другого конца × 100, начало (1/0), номер связи]
        for (int i = 0; i < connectors.size(); i++) {
            DiagramConnector c = connectors.get(i);
            if (sequenceHandled.contains(c)) {
                continue;
            }
            DiagramNode a = c.getFromElement() instanceof DiagramNode n ? n : null;
            DiagramNode b = c.getToElement() instanceof DiagramNode n ? n : null;
            if (a == null || b == null || a == b) {
                continue;
            }
            double dx = centerX(b) - centerX(a), dy = centerY(b) - centerY(a);
            double rx = dx / Math.max(1, (a.getSize().getX() + b.getSize().getX()) / 2);
            double ry = dy / Math.max(1, (a.getSize().getY() + b.getSize().getY()) / 2);
            boolean horizontal = Math.abs(rx) >= Math.abs(ry);
            int fs = horizontal ? (dx >= 0 ? 3 : 2) : (dy >= 0 ? 1 : 0);
            int ts = horizontal ? (dx >= 0 ? 2 : 3) : (dy >= 0 ? 0 : 1);
            ends.add(new int[]{index.get(a), fs, (int) Math.round((horizontal ? centerY(b) : centerX(b)) * 100), 1, i});
            ends.add(new int[]{index.get(b), ts, (int) Math.round((horizontal ? centerY(a) : centerX(a)) * 100), 0, i});
        }
        Map<Long, List<int[]>> groups = new LinkedHashMap<>();
        for (int[] e : ends) {
            long key = ((long) e[0] << 4) | e[1];
            groups.computeIfAbsent(key, k -> new ArrayList<>()).add(e);
        }
        for (Map.Entry<Long, List<int[]>> g : groups.entrySet()) {
            List<int[]> list = g.getValue();
            DiagramNode node = nodes.get(list.get(0)[0]);
            int side = list.get(0)[1];
            list.sort(Comparator.comparingInt(e -> e[2]));
            int count = list.size();
            boolean diamond = ShapesFactory.outlineOf(node.getType()) == NotationShapes.Outline.DIAMOND;
            for (int k = 0; k < count; k++) {
                int[] e = list.get(k);
                Point2D anchor;
                if (diamond) {
                    anchor = switch (side) {
                        case 0 -> new Point2D(0.5, 0);
                        case 1 -> new Point2D(0.5, 1);
                        case 2 -> new Point2D(0, 0.5);
                        default -> new Point2D(1, 0.5);
                    };
                } else {
                    double t = count == 1 ? 0.5 : 0.15 + 0.7 * k / (count - 1);
                    anchor = switch (side) {
                        case 0 -> new Point2D(t, 0);
                        case 1 -> new Point2D(t, 1);
                        case 2 -> new Point2D(0, t);
                        default -> new Point2D(1, t);
                    };
                }
                DiagramConnector c = connectors.get(e[4]);
                if (e[3] == 1) {
                    c.attachFrom(node, anchor);
                } else {
                    c.attachTo(node, anchor);
                }
            }
        }
        // самосвязь: петля справа от блока
        for (DiagramConnector c : connectors) {
            DiagramNode a = c.getFromElement() instanceof DiagramNode n ? n : null;
            DiagramNode b = c.getToElement() instanceof DiagramNode n ? n : null;
            if (a != null && a == b) {
                c.attachFrom(a, new Point2D(1, 0.3));
                c.attachTo(a, new Point2D(1, 0.7));
            }
        }
    }

    /** Для диаграммы последовательности: линии жизни упорядочены по X, сообщения раскладываются по строкам сверху вниз. */
    private static void computeSequenceAnchors(List<DiagramNode> nodes, List<DiagramConnector> connectors,
                                               Set<DiagramConnector> handled) {
        List<DiagramNode> lifelines = new ArrayList<>();
        for (DiagramNode n : nodes) {
            if (n.getType().equals("Линия жизни")) {
                lifelines.add(n);
            }
        }
        if (lifelines.isEmpty()) {
            return;
        }
        lifelines.sort(Comparator.comparingDouble(DiagramArrange::centerX));
        double top = Double.MAX_VALUE;
        for (DiagramNode ll : lifelines) {
            top = Math.min(top, ll.getPosition().getY());
        }
        int row = 0;
        for (DiagramConnector c : connectors) {
            DiagramNode a = c.getFromElement() instanceof DiagramNode n ? n : null;
            DiagramNode b = c.getToElement() instanceof DiagramNode n ? n : null;
            if (a == null || b == null || a == b) {
                continue;
            }
            DiagramNode oa = sequenceOwner(a, lifelines);
            DiagramNode ob = sequenceOwner(b, lifelines);
            if (oa == null || ob == null) {
                continue;
            }
            double y = top + 72 + row * 32;
            boolean toRight = centerX(ob) >= centerX(oa);
            attachSequenceAnchor(c, a, toRight ? 1 : 0, y, true);
            attachSequenceAnchor(c, b, toRight ? 0 : 1, y, false);
            handled.add(c);
            row++;
        }
    }

    private static DiagramNode sequenceOwner(DiagramNode node, List<DiagramNode> lifelines) {
        if (node.getType().equals("Линия жизни")) {
            return node;
        }
        if (node.getType().equals("Активация")) {
            DiagramNode best = null;
            double bestD = Double.MAX_VALUE;
            double nx = centerX(node);
            for (DiagramNode ll : lifelines) {
                double d = Math.abs(centerX(ll) - nx);
                if (d < bestD) {
                    bestD = d;
                    best = ll;
                }
            }
            return best;
        }
        return null;
    }

    private static void attachSequenceAnchor(DiagramConnector c, DiagramNode node, double side, double y,
                                             boolean from) {
        double h = Math.max(1, node.getSize().getY());
        double v = Math.max(0.05, Math.min(0.95, (y - node.getPosition().getY()) / h));
        Point2D anchor = new Point2D(side, v);
        if (from) {
            c.attachFrom(node, anchor);
        } else {
            c.attachTo(node, anchor);
        }
    }

    // ------------------------------------------------------------------ локальная оптимизация

    private static final class Crossing {
        final Point2D point;
        final DiagramConnector first;
        final DiagramConnector second;

        Crossing(Point2D point, DiagramConnector first, DiagramConnector second) {
            this.point = point;
            this.first = first;
            this.second = second;
        }
    }

    private static final class ConnectorSnapshot {
        final DiagramElement fromElement;
        final DiagramElement toElement;
        final Point2D fromAnchor;
        final Point2D toAnchor;
        final Point2D fromPoint;
        final Point2D toPoint;
        final List<Point2D> points;
        final Point2D[] labelOffsets;

        ConnectorSnapshot(DiagramConnector c) {
            fromElement = c.getFromElement();
            toElement = c.getToElement();
            fromAnchor = c.getFromAnchor();
            toAnchor = c.getToAnchor();
            Point2D sp = c.startPoint(), ep = c.endPoint();
            fromPoint = new Point2D(sp.getX(), sp.getY());
            toPoint = new Point2D(ep.getX(), ep.getY());
            points = new ArrayList<>(c.getPoints());
            labelOffsets = c.getLabelOffsets();
        }

        void restore(DiagramConnector c) {
            if (fromElement instanceof DiagramNode node && fromAnchor != null) {
                c.attachFrom(node, fromAnchor);
            } else {
                c.detachFrom(fromPoint);
            }
            if (toElement instanceof DiagramNode node && toAnchor != null) {
                c.attachTo(node, toAnchor);
            } else {
                c.detachTo(toPoint);
            }
            c.clearPoints();
            for (Point2D p : points) {
                c.addPoint(p);
            }
            for (int i = 0; i < 3; i++) {
                c.setLabelOffset(i, labelOffsets[i]);
            }
        }
    }

    /**
     * Ограниченный цикл локальной оптимизации: при пересечении связей ищет ближайший блок,
     * сдвигает его на шаг в сторону от точки пересечения, перекладывает маршруты и принимает
     * изменение только если взвешенная стоимость (пересечения, длина, изгибы) улучшилась.
     */
    private static int optimizeLayout(List<DiagramNode> nodes, List<DiagramConnector> connectors,
                                      List<DiagramNode> containers, Map<DiagramNode, List<DiagramNode>> members,
                                      double grid, Collection<DiagramConnector> priority,
                                      LayoutConstraints constraints, String kind) {
        if (connectors.size() < 2 || constraints.maxOptimizationPasses <= 0) {
            return 0;
        }
        Set<DiagramConnector> prioritized = Collections.newSetFromMap(new IdentityHashMap<>());
        if (priority != null) {
            prioritized.addAll(priority);
        }
        int attempts = 0;
        int maxAttempts = Math.max(1, constraints.maxOptimizationPasses);
        double bestCost = layoutCost(connectors);
        if (LayoutResult.crossingsOf(connectors) == 0) {
            return 0;
        }
        for (int pass = 0; pass < constraints.maxOptimizationPasses && attempts < maxAttempts; pass++) {
            Crossing crossing = findCrossing(connectors, prioritized);
            if (crossing == null) {
                break;
            }
            List<DiagramNode> candidates = new ArrayList<>();
            for (DiagramNode node : nodes) {
                String type = node.getType();
                if (FRAME_TYPES.contains(type) || BACKGROUND_TYPES.contains(type) || isLabelNode(node)
                        || node == crossing.first.getFromElement() || node == crossing.first.getToElement()
                        || node == crossing.second.getFromElement() || node == crossing.second.getToElement()) {
                    continue;
                }
                double d = center(node.getPosition(), node.getSize()).distance(crossing.point);
                if (d <= 420) {
                    candidates.add(node);
                }
            }
            candidates.sort(Comparator.comparingDouble(n -> center(n.getPosition(), n.getSize()).distance(crossing.point)));
            int tried = 0;
            boolean accepted = false;
            for (DiagramNode candidate : candidates) {
                if (tried >= 2 || attempts >= maxAttempts) {
                    break;
                }
                double[] nodeState = new double[nodes.size() * 4];
                for (int i = 0; i < nodes.size(); i++) {
                    DiagramNode n = nodes.get(i);
                    nodeState[i * 4] = n.getPosition().getX();
                    nodeState[i * 4 + 1] = n.getPosition().getY();
                    nodeState[i * 4 + 2] = n.getSize().getX();
                    nodeState[i * 4 + 3] = n.getSize().getY();
                }
                Map<DiagramConnector, ConnectorSnapshot> snapshots = new IdentityHashMap<>();
                for (DiagramConnector c : connectors) {
                    snapshots.put(c, new ConnectorSnapshot(c));
                }
                Point2D nc = center(candidate.getPosition(), candidate.getSize());
                double dx = nc.getX() - crossing.point.getX();
                double dy = nc.getY() - crossing.point.getY();
                double step = Math.max(48, Math.min(96, constraints.minBlockGap));
                if (grid > 1) {
                    step = Math.ceil(step / grid - 1e-9) * grid;
                }
                double nx = candidate.getPosition().getX();
                double ny = candidate.getPosition().getY();
                if (Math.abs(dx) >= Math.abs(dy)) {
                    nx += (dx >= 0 ? 1 : -1) * step;
                } else {
                    ny += (dy >= 0 ? 1 : -1) * step;
                }
                if (grid > 1) {
                    nx = Math.round(nx / grid) * grid;
                    ny = Math.round(ny / grid) * grid;
                }
                candidate.setPosition(new Point2D(nx, ny));
                tried++;
                attempts++;
                // освобождаем коридор: раздвигаем блоки, сохраняя минимальные зазоры и сетку
                refitFrames(members, grid);
                separateBlocks(nodes, connectors, grid, constraints.minBlockGap, constraints.labelBlockGap);
                refitFrames(members, grid);
                separateUnits(nodes, connectors, containers, members, grid,
                        constraints.minBlockGap, constraints.labelBlockGap);
                refitFrames(members, grid);
                computeAnchors(nodes, connectors, kind);
                computeRoutes(nodes, connectors, priority);
                double cost = layoutCost(connectors);
                if (cost < bestCost - 1.0) {
                    bestCost = cost;
                    accepted = true;
                    break;
                }
                restoreNodes(nodes, nodeState);
                for (DiagramConnector c : connectors) {
                    snapshots.get(c).restore(c);
                }
            }
            if (!accepted) {
                break;
            }
        }
        return attempts;
    }

    private static void restoreNodes(List<DiagramNode> nodes, double[] state) {
        for (int i = 0; i < nodes.size(); i++) {
            DiagramNode n = nodes.get(i);
            n.setPosition(new Point2D(state[i * 4], state[i * 4 + 1]));
            n.setSize(new Point2D(state[i * 4 + 2], state[i * 4 + 3]));
        }
    }

    private static double layoutCost(List<DiagramConnector> connectors) {
        return LayoutResult.crossingsOf(connectors) * 10000.0
                + LayoutResult.totalLengthOf(connectors)
                + LayoutResult.totalBendsOf(connectors) * 16.0;
    }

    private static Crossing findCrossing(List<DiagramConnector> connectors, Set<DiagramConnector> prioritized) {
        Crossing fallback = null;
        for (int i = 0; i < connectors.size(); i++) {
            DiagramConnector ca = connectors.get(i);
            List<Point2D> ra = ca.route();
            for (int j = i + 1; j < connectors.size(); j++) {
                DiagramConnector cb = connectors.get(j);
                List<Point2D> rb = cb.route();
                for (int a = 1; a < ra.size(); a++) {
                    Point2D a0 = ra.get(a - 1), a1 = ra.get(a);
                    boolean ah = Math.abs(a1.getY() - a0.getY()) < 0.5 && Math.abs(a1.getX() - a0.getX()) > 0.5;
                    boolean av = Math.abs(a1.getX() - a0.getX()) < 0.5 && Math.abs(a1.getY() - a0.getY()) > 0.5;
                    if (!ah && !av) {
                        continue;
                    }
                    for (int b = 1; b < rb.size(); b++) {
                        Point2D b0 = rb.get(b - 1), b1 = rb.get(b);
                        boolean bh = Math.abs(b1.getY() - b0.getY()) < 0.5 && Math.abs(b1.getX() - b0.getX()) > 0.5;
                        boolean bv = Math.abs(b1.getX() - b0.getX()) < 0.5 && Math.abs(b1.getY() - b0.getY()) > 0.5;
                        if (!bh && !bv || ah == bh) {
                            continue;
                        }
                        Point2D h0 = ah ? a0 : b0, h1 = ah ? a1 : b1;
                        Point2D v0 = av ? a0 : b0, v1 = av ? a1 : b1;
                        double hx0 = Math.min(h0.getX(), h1.getX()), hx1 = Math.max(h0.getX(), h1.getX());
                        double hy = h0.getY(), vx = v0.getX();
                        double vy0 = Math.min(v0.getY(), v1.getY()), vy1 = Math.max(v0.getY(), v1.getY());
                        if (hx0 + 1.5 < vx && vx < hx1 - 1.5 && vy0 + 1.5 < hy && hy < vy1 - 1.5) {
                            Crossing c = new Crossing(new Point2D(vx, hy), ca, cb);
                            if (prioritized.contains(ca) || prioritized.contains(cb)) {
                                return c;
                            }
                            if (fallback == null) {
                                fallback = c;
                            }
                        }
                    }
                }
            }
        }
        return fallback;
    }

    // ------------------------------------------------------------------ маршруты

    private static Map<DiagramConnector, Double> computeLaneExtra(List<DiagramConnector> connectors) {
        record SideKey(DiagramNode node, String side) {
        }
        record EndLane(double coord, int order, DiagramConnector connector) {
        }
        Map<DiagramConnector, Double> laneExtra = new IdentityHashMap<>();
        Map<SideKey, List<EndLane>> bySide = new LinkedHashMap<>();
        int order = 0;
        for (DiagramConnector c : connectors) {
            if (c.getFromElement() instanceof DiagramNode n && c.getFromAnchor() != null) {
                String side = anchorSide(c.getFromAnchor());
                double coord = side.equals("E") || side.equals("W") ? c.getFromAnchor().getY() : c.getFromAnchor().getX();
                bySide.computeIfAbsent(new SideKey(n, side), k -> new ArrayList<>())
                        .add(new EndLane(coord, order++, c));
            }
        }
        // Несколько связей, выходящих с одной стороны блока, получают разную длину первого отрезка,
        // чтобы их повороты не ложились на одну вертикальную/горизонтальную полосу.
        for (List<EndLane> group : bySide.values()) {
            group.sort(Comparator.comparingDouble(EndLane::coord).reversed().thenComparingInt(EndLane::order));
            for (int i = 0; i < group.size(); i++) {
                laneExtra.put(group.get(i).connector(), i * PARALLEL_LANE);
            }
        }
        return laneExtra;
    }

    private static void computeRoutes(List<DiagramNode> nodes, List<DiagramConnector> connectors,
                                      Collection<DiagramConnector> priority) {
        Map<DiagramConnector, Double> laneExtra = computeLaneExtra(connectors);
        Set<DiagramConnector> prioritized = Collections.newSetFromMap(new IdentityHashMap<>());
        if (priority != null) {
            prioritized.addAll(priority);
        }
        List<DiagramConnector> routeOrder = new ArrayList<>();
        if (!prioritized.isEmpty()) {
            for (DiagramConnector c : connectors) {
                if (prioritized.contains(c)) {
                    routeOrder.add(c);
                }
            }
            for (DiagramConnector c : connectors) {
                if (!prioritized.contains(c)) {
                    routeOrder.add(c);
                }
            }
        } else {
            routeOrder.addAll(connectors);
        }
        List<double[]> occupied = new ArrayList<>();     // уже проложенные участки: новые не идут поверх них
        for (DiagramConnector c : routeOrder) {
            routeConnector(c, nodes, laneExtra, 0, occupied, prioritized);
        }
    }

    /** Прокладывает одну связь заново по текущим якорям, блокам и занятым участкам. */
    private static boolean routeConnector(DiagramConnector c, List<DiagramNode> nodes,
                                          Map<DiagramConnector, Double> laneExtra, double extraAdd,
                                          List<double[]> occupied, Set<DiagramConnector> prioritized) {
        DiagramNode a = c.getFromElement() instanceof DiagramNode n ? n : null;
        DiagramNode b = c.getToElement() instanceof DiagramNode n ? n : null;
        if (a == null && b == null) {
            return false;
        }
        c.clearPoints();                    // маршрут строится заново по новым якорям и блокам
        double clearance = connectorClearance(c);
        if (a != null && a == b) {
            double x = a.getPosition().getX() + a.getSize().getX() + Math.max(28, clearance);
            double cy = centerY(a), h = a.getSize().getY();
            c.addPoint(new Point2D(x, cy - 0.2 * h));
            c.addPoint(new Point2D(x, cy + 0.2 * h));
            return true;
        }
        if (!c.isOrthogonal()) {
            return false;                   // прямая связь: один отрезок между якорями
        }
        Point2D start = c.startPoint(), end = c.endPoint();
        Point2D outA = a == null ? new Point2D(0, 0) : outward(c.getFromAnchor());
        Point2D outB = b == null ? new Point2D(0, 0) : outward(c.getToAnchor());
        if (start == null || end == null || outA == null || outB == null) {
            return false;
        }
        List<double[]> obstacles = new ArrayList<>();
        for (DiagramNode n : nodes) {
            if (FRAME_TYPES.contains(n.getType()) || BACKGROUND_TYPES.contains(n.getType())) {
                continue;
            }
            double gap = n == a || n == b ? clearance : isLabelNode(n) ? LABEL_CLEARANCE : clearance;
            obstacles.add(Rects.inflate(rect(n), gap));
        }
        Double extra = laneExtra.get(c);
        double stubA = endpointStub(a, start, outA, clearance)
                + (extra != null && a != null ? extra : 0) + (a != null ? extraAdd : 0);
        double stubB = endpointStub(b, end, outB, clearance);
        List<Point2D> path = OrthoRouter.route(start, outA, end, outB, obstacles, stubA, stubB, occupied);
        if (path == null) {
            return false;
        }
        for (int k = 1; k < path.size() - 1; k++) {
            c.addPoint(path.get(k));
        }
        rememberSegments(occupied, path, prioritized.contains(c));
        return true;
    }

    /**
     * Пост-проход против близких параллельных участков (К3.4): для пары связей ближе 12 px
     * пробует переложить одну связь с учётом всех остальных маршрутов; принимает только
     * уменьшение числа таких пар без роста пересечений.
     */
    private static void resolveParallelRoutes(List<DiagramNode> nodes, List<DiagramConnector> connectors,
                                              Collection<DiagramConnector> priority,
                                              LayoutConstraints constraints) {
        if (connectors.size() < 2) {
            return;
        }
        Set<DiagramConnector> prioritized = Collections.newSetFromMap(new IdentityHashMap<>());
        if (priority != null) {
            prioritized.addAll(priority);
        }
        Map<DiagramConnector, Double> laneExtra = computeLaneExtra(connectors);
        Set<DiagramConnector> skipped = Collections.newSetFromMap(new IdentityHashMap<>());
        int maxPasses = Math.max(1, Math.min(3, constraints.maxOptimizationPasses));
        for (int pass = 0; pass < maxPasses; pass++) {
            Map<DiagramConnector, Set<DiagramConnector>> pairs = parallelPairs(connectors);
            int totalBefore = pairCount(pairs);
            if (totalBefore == 0) {
                break;
            }
            List<DiagramConnector> candidates = new ArrayList<>(pairs.keySet());
            candidates.removeIf(c -> skipped.contains(c) || !c.isOrthogonal());
            if (candidates.isEmpty()) {
                break;
            }
            candidates.sort((a, b) -> {
                boolean pa = prioritized.contains(a), pb = prioritized.contains(b);
                if (pa != pb) {
                    return pa ? 1 : -1;
                }
                return Integer.compare(pairs.get(b).size(), pairs.get(a).size());
            });
            int crossingsBefore = LayoutResult.crossingsOf(connectors);
            boolean changed = false;
            for (DiagramConnector connector : candidates) {
                List<Point2D> oldPoints = new ArrayList<>(connector.getPoints());
                List<double[]> occupied = new ArrayList<>();
                for (DiagramConnector other : connectors) {
                    if (other == connector) {
                        continue;
                    }
                    List<Point2D> route = other.route();
                    for (int i = 1; i < route.size(); i++) {
                        Point2D a = route.get(i - 1), b = route.get(i);
                        double dx = Math.abs(b.getX() - a.getX()), dy = Math.abs(b.getY() - a.getY());
                        double high = prioritized.contains(other) ? 1 : 0;
                        if (dy < 0.5 && dx > 4) {
                            occupied.add(new double[]{0, a.getY(), Math.min(a.getX(), b.getX()),
                                    Math.max(a.getX(), b.getX()), high});
                        } else if (dx < 0.5 && dy > 4) {
                            occupied.add(new double[]{1, a.getX(), Math.min(a.getY(), b.getY()),
                                    Math.max(a.getY(), b.getY()), high});
                        }
                    }
                }
                boolean acceptedCandidate = false;
                for (double extraAdd : new double[]{0, 2 * PARALLEL_LANE, 4 * PARALLEL_LANE}) {
                    boolean routed = routeConnector(connector, nodes, laneExtra, extraAdd, occupied, prioritized);
                    if (!routed) {
                        restorePoints(connector, oldPoints);
                        continue;
                    }
                    int totalAfter = pairCount(parallelPairs(connectors));
                    int crossingsAfter = LayoutResult.crossingsOf(connectors);
                    if (totalAfter < totalBefore && crossingsAfter <= crossingsBefore) {
                        changed = true;
                        acceptedCandidate = true;
                        break;
                    }
                    restorePoints(connector, oldPoints);
                }
                if (acceptedCandidate) {
                    break;
                }
                skipped.add(connector);
            }
            if (!changed) {
                break;
            }
        }
    }

    private static void restorePoints(DiagramConnector connector, List<Point2D> oldPoints) {
        connector.clearPoints();
        for (Point2D p : oldPoints) {
            connector.addPoint(p);
        }
    }

    private static final class RouteSegment {
        final DiagramConnector owner;
        final boolean horizontal;
        final double fixed;
        final double lo;
        final double hi;

        RouteSegment(DiagramConnector owner, boolean horizontal, double fixed, double lo, double hi) {
            this.owner = owner;
            this.horizontal = horizontal;
            this.fixed = fixed;
            this.lo = lo;
            this.hi = hi;
        }
    }

    private static Map<DiagramConnector, Set<DiagramConnector>> parallelPairs(List<DiagramConnector> connectors) {
        List<RouteSegment> segments = new ArrayList<>();
        for (DiagramConnector c : connectors) {
            List<Point2D> route = c.route();
            for (int i = 1; i < route.size(); i++) {
                Point2D a = route.get(i - 1), b = route.get(i);
                double dx = Math.abs(b.getX() - a.getX()), dy = Math.abs(b.getY() - a.getY());
                if (dy < 0.5 && dx > 4) {
                    segments.add(new RouteSegment(c, true, (a.getY() + b.getY()) / 2,
                            Math.min(a.getX(), b.getX()), Math.max(a.getX(), b.getX())));
                } else if (dx < 0.5 && dy > 4) {
                    segments.add(new RouteSegment(c, false, (a.getX() + b.getX()) / 2,
                            Math.min(a.getY(), b.getY()), Math.max(a.getY(), b.getY())));
                }
            }
        }
        Map<DiagramConnector, Set<DiagramConnector>> pairs = new IdentityHashMap<>();
        for (int i = 0; i < segments.size(); i++) {
            RouteSegment a = segments.get(i);
            for (int j = i + 1; j < segments.size(); j++) {
                RouteSegment b = segments.get(j);
                if (a.owner == b.owner || a.horizontal != b.horizontal) {
                    continue;
                }
                if (Math.abs(a.fixed - b.fixed) >= CheckRules.SEGMENT_PARALLEL) {
                    continue;
                }
                if (Math.min(a.hi, b.hi) - Math.max(a.lo, b.lo) <= CheckRules.SEGMENT_OVERLAP_MIN) {
                    continue;
                }
                pairs.computeIfAbsent(a.owner, k -> Collections.newSetFromMap(new IdentityHashMap<>())).add(b.owner);
                pairs.computeIfAbsent(b.owner, k -> Collections.newSetFromMap(new IdentityHashMap<>())).add(a.owner);
            }
        }
        return pairs;
    }

    private static int pairCount(Map<DiagramConnector, Set<DiagramConnector>> pairs) {
        int total = 0;
        for (Set<DiagramConnector> set : pairs.values()) {
            total += set.size();
        }
        return total / 2;
    }

    /** Запоминает горизонтальные и вертикальные участки проложенного маршрута. */
    private static void rememberSegments(List<double[]> occupied, List<Point2D> path, boolean priority) {
        for (int i = 1; i < path.size(); i++) {
            Point2D a = path.get(i - 1), b = path.get(i);
            double dx = Math.abs(b.getX() - a.getX()), dy = Math.abs(b.getY() - a.getY());
            double high = priority ? 1 : 0;
            if (dy < 0.5 && dx > 4) {
                occupied.add(new double[]{0, a.getY(), Math.min(a.getX(), b.getX()), Math.max(a.getX(), b.getX()), high});
            } else if (dx < 0.5 && dy > 4) {
                occupied.add(new double[]{1, a.getX(), Math.min(a.getY(), b.getY()), Math.max(a.getY(), b.getY()), high});
            }
        }
    }

    /**
     * Отступ от точки крепления до выхода из увеличенного габарита своего блока: у фигур
     * с закруглённым или наклонным контуром точка крепления может лежать внутри габарита.
     */
    private static double endpointStub(DiagramNode node, Point2D point, Point2D out, double clearance) {
        if (node == null || point == null || out == null) {
            return clearance;
        }
        double left = node.getPosition().getX(), top = node.getPosition().getY();
        double right = left + node.getSize().getX(), bottom = top + node.getSize().getY();
        double d = clearance;
        if (out.getX() > 0.5) {
            d = Math.max(d, right + clearance - point.getX());
        } else if (out.getX() < -0.5) {
            d = Math.max(d, point.getX() - (left - clearance));
        } else if (out.getY() > 0.5) {
            d = Math.max(d, bottom + clearance - point.getY());
        } else if (out.getY() < -0.5) {
            d = Math.max(d, point.getY() - (top - clearance));
        }
        return d;
    }

    /**
     * Минимальное расстояние от контура блока до поворота линии: не меньше STUB и не меньше
     * удвоенной длины самого длинного наконечника связи.
     */
    private static double connectorClearance(DiagramConnector connector) {
        return LayoutConstraints.connectorClearance(connector);
    }

    private static String anchorSide(Point2D anchor) {
        double u = anchor.getX(), v = anchor.getY();
        if (Math.abs(u - 0.5) >= Math.abs(v - 0.5)) {
            return u >= 0.5 ? "E" : "W";
        }
        return v >= 0.5 ? "S" : "N";
    }

    private static Point2D outward(Point2D anchor) {
        if (anchor == null) {
            return null;
        }
        double u = anchor.getX(), v = anchor.getY();
        if (Math.abs(u - 0.5) >= Math.abs(v - 0.5)) {
            return new Point2D(u >= 0.5 ? 1 : -1, 0);
        }
        return new Point2D(0, v >= 0.5 ? 1 : -1);
    }

    // ------------------------------------------------------------------ подписи связей

    private static void declutterLabels(List<DiagramNode> nodes, List<DiagramConnector> connectors) {
        if (!TextMetrics.ready()) {
            return;
        }
        List<double[]> blocks = new ArrayList<>();
        for (DiagramNode n : nodes) {
            if (!FRAME_TYPES.contains(n.getType()) && !isLabelNode(n)) {
                blocks.add(rect(n));
            }
        }
        List<double[]> heads = new ArrayList<>();
        for (DiagramConnector c : connectors) {
            addHead(c, true, heads);
            addHead(c, false, heads);
        }
        List<Object[]> labels = new ArrayList<>();          // [связь, номер подписи, прямоугольник]
        for (DiagramConnector c : connectors) {
            for (Shape s : c.getShape()) {
                if (!(s instanceof LinkTextShape ts)) {
                    continue;
                }
                String text = ts.getText();
                if (text == null || text.isBlank()) {
                    continue;
                }
                double w = LinkTextShape.widthOf(text), h = LinkTextShape.heightOf(text);
                Point2D anchor = ts.getAnchor();
                double x0 = anchor.getX() - (ts.getHAlign() == LinkTextShape.HAlign.LEFT ? 0
                        : ts.getHAlign() == LinkTextShape.HAlign.CENTER ? w / 2 : w);
                double y0 = anchor.getY() - (ts.getVAlign() == LinkTextShape.VAlign.TOP ? 0
                        : ts.getVAlign() == LinkTextShape.VAlign.CENTER ? h / 2 : h);
                labels.add(new Object[]{c, ts.getIndex(), new double[]{x0, y0, w, h}});
            }
        }
        List<double[]> placed = new ArrayList<>();
        for (Object[] label : labels) {
            DiagramConnector c = (DiagramConnector) label[0];
            int index = (Integer) label[1];
            double[] box = (double[]) label[2];
            double dx = 0, dy = 0;
            if (!labelFree(box, blocks, placed, heads)) {
                double w = box[2], h = box[3];
                // Перебор сдвигов от ближайших к дальним: положения вплотную к краям препятствий
                // (с нужным зазором) и частая сетка вокруг исходного места подписи.
                List<double[]> candidates = new ArrayList<>();
                addEdgeCandidates(candidates, box, blocks, 2);
                addEdgeCandidates(candidates, box, placed, LABEL_GAP);
                addEdgeCandidates(candidates, box, heads, 1);
                final double step = 16;
                int radius = (int) Math.ceil(MAX_SHIFT / step);
                for (int iy = -radius; iy <= radius; iy++) {
                    for (int ix = -radius; ix <= radius; ix++) {
                        if (ix == 0 && iy == 0) {
                            continue;
                        }
                        candidates.add(new double[]{ix * step, iy * step});
                    }
                }
                candidates.sort(Comparator.comparingDouble(v -> Math.abs(v[0]) + Math.abs(v[1])));
                double lastDx = Double.NaN, lastDy = Double.NaN;
                for (double[] candidate : candidates) {
                    if (Math.abs(candidate[0]) > MAX_SHIFT || Math.abs(candidate[1]) > MAX_SHIFT) {
                        continue;
                    }
                    if (Math.abs(candidate[0] - lastDx) < 0.01 && Math.abs(candidate[1] - lastDy) < 0.01) {
                        continue;
                    }
                    lastDx = candidate[0];
                    lastDy = candidate[1];
                    double[] trial = {box[0] + candidate[0], box[1] + candidate[1], w, h};
                    if (labelFree(trial, blocks, placed, heads)) {
                        dx = candidate[0];
                        dy = candidate[1];
                        box = trial;
                        break;
                    }
                }
            }
            if (dx != 0 || dy != 0) {
                // сдвиг считается от текущего положения подписи, поэтому складывается с уже заданным
                Point2D old = c.getLabelOffset(index);
                c.setLabelOffset(index, new Point2D(old.getX() + dx, old.getY() + dy));
            }
            placed.add(box);
        }
    }

    /** Сдвиги, ставящие подпись вплотную к краю препятствия с заданным зазором. */
    private static void addEdgeCandidates(List<double[]> candidates, double[] box, List<double[]> rects, double margin) {
        for (double[] r : rects) {
            candidates.add(new double[]{r[0] - margin - (box[0] + box[2]), 0});
            candidates.add(new double[]{r[0] + r[2] + margin - box[0], 0});
            candidates.add(new double[]{0, r[1] - margin - (box[1] + box[3])});
            candidates.add(new double[]{0, r[1] + r[3] + margin - box[1]});
        }
    }

    private static boolean labelFree(double[] box, List<double[]> blocks, List<double[]> placed, List<double[]> heads) {
        for (double[] b : blocks) {
            if (Rects.overlap(box, b, -2)) {
                return false;
            }
        }
        for (double[] p : placed) {
            if (Rects.gap(box, p) < LABEL_GAP) {
                return false;
            }
        }
        for (double[] h : heads) {
            if (Rects.overlap(box, h, -1)) {
                return false;
            }
        }
        return true;
    }

    private static void addHead(DiagramConnector c, boolean start, List<double[]> heads) {
        ConnectorStyle style = ShapesFactory.connectorStyle(c.getType());
        if (style == null) {
            return;
        }
        ArrowShape.HEAD_TYPES type = start ? style.start() : style.end();
        double back = CheckRules.headLength(type), half = CheckRules.headHalfWidth(type);
        if (back <= 0) {
            return;
        }
        List<Point2D> r = c.route();
        if (r.size() < 2) {
            return;
        }
        Point2D tip = start ? r.get(0) : r.get(r.size() - 1);
        Point2D prev = start ? r.get(1) : r.get(r.size() - 2);
        double dx = tip.getX() - prev.getX(), dy = tip.getY() - prev.getY(), len = Math.hypot(dx, dy);
        if (len < 1e-6) {
            return;
        }
        double ux = dx / len, uy = dy / len, px = -uy, py = ux;
        double cx = tip.getX() - ux * back / 2, cy = tip.getY() - uy * back / 2;
        double hx = Math.abs(ux) * back / 2 + Math.abs(px) * half;
        double hy = Math.abs(uy) * back / 2 + Math.abs(py) * half;
        heads.add(new double[]{cx - hx, cy - hy, 2 * hx, 2 * hy});
    }

    // ------------------------------------------------------------------ вспомогательное

    private static boolean isLabelNode(DiagramNode node) {
        String type = node.getType();
        return type.equals("Text") || type.startsWith("Текст");
    }

    private static double[] rect(DiagramNode node) {
        Point2D p = node.getPosition(), s = node.getSize();
        return new double[]{p.getX(), p.getY(), s.getX(), s.getY()};
    }

    private static double frameArea(DiagramNode frame) {
        return frame.getSize().getX() * frame.getSize().getY();
    }

    private static boolean contains(DiagramNode frame, DiagramNode node) {
        double fx = frame.getPosition().getX(), fy = frame.getPosition().getY();
        double fw = frame.getSize().getX(), fh = frame.getSize().getY();
        double cx = centerX(node), cy = centerY(node);
        return cx >= fx && cx <= fx + fw && cy >= fy && cy <= fy + fh;
    }

    private static double centerX(DiagramNode node) {
        return node.getPosition().getX() + node.getSize().getX() / 2;
    }

    private static Point2D center(Point2D position, Point2D size) {
        return new Point2D(position.getX() + size.getX() / 2, position.getY() + size.getY() / 2);
    }

    private static double centerY(DiagramNode node) {
        return node.getPosition().getY() + node.getSize().getY() / 2;
    }

    private static void moveNode(DiagramNode node, double dx, double dy) {
        if (Math.abs(dx) < 1e-9 && Math.abs(dy) < 1e-9) {
            return;
        }
        node.setPosition(new Point2D(node.getPosition().getX() + dx, node.getPosition().getY() + dy));
    }

    private static String firstText(DiagramNode node) {
        String[] texts = node.getTexts();
        if (texts != null) {
            for (String t : texts) {
                if (t != null && !t.isBlank()) {
                    return t;
                }
            }
        }
        return "";
    }
}
