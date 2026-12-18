package qfox.diagrameditor.arrange;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javafx.geometry.Point2D;

import qfox.diagrameditor.elements.DiagramConnector;
import qfox.diagrameditor.elements.DiagramNode;

/**
 * Нотационно-ориентированная расстановка блоков: слои по графу связей, минимизация пересечений
 * внутри слоёв (с фиктивными узлами для длинных рёбер), компактное размещение с учётом зазоров
 * и специальные стратегии нотаций.
 */
final class LayeredLayout {

    private LayeredLayout() {
    }

    static boolean apply(String kind, List<DiagramNode> nodes, List<DiagramConnector> connectors,
                         List<DiagramNode> containers, Map<DiagramNode, List<DiagramNode>> members,
                         LayoutConstraints constraints) {
        LayoutGraph graph = LayoutGraph.build(kind, nodes, connectors);
        if (graph.activeNodes().isEmpty()) {
            return false;
        }
        NotationProfile profile = graph.profile;
        Map<DiagramNode, Point2D> before = snapshotPositions(nodes);
        boolean applied;
        switch (kind) {
            case DiagramKind.USECASE -> applied = placeUseCases(graph, constraints);
            case DiagramKind.SEQUENCE -> applied = placeSequence(graph, connectors, constraints);
            case DiagramKind.IDEF0 -> applied = placeIdef0(graph, constraints, before);
            case DiagramKind.ER_CHEN -> applied = placeErChen(graph, constraints, before);
            case DiagramKind.ISHIKAWA -> applied = placeIshikawa(graph, constraints, before);
            case DiagramKind.BPMN -> applied = placeBpmn(graph, nodes, connectors, constraints, before)
                    || (profile.layered && placeGeneric(graph, constraints, profile.flow));
            case DiagramKind.TREE -> applied = placeGeneric(graph, constraints, NotationProfile.Flow.LR);
            default -> applied = profile.layered && placeGeneric(graph, constraints, profile.flow);
        }
        if (applied) {
            relocateExcluded(graph, nodes, before);
        }
        return applied;
    }

    // ------------------------------------------------------------------ общая слоистая раскладка

    private static final class LayerItem {
        final DiagramNode node;   // null для фиктивного узла длинного ребра
        final int edgeId;
        double key;

        LayerItem(DiagramNode node, int edgeId, double key) {
            this.node = node;
            this.edgeId = edgeId;
            this.key = key;
        }

        boolean real() {
            return node != null;
        }
    }

    private static final class Segment {
        final LayerItem upper;
        final LayerItem lower;

        Segment(LayerItem upper, LayerItem lower) {
            this.upper = upper;
            this.lower = lower;
        }
    }

    private static final class RankArc {
        final LayoutGraph.Edge edge;
        final DiagramNode from;
        final DiagramNode to;

        RankArc(LayoutGraph.Edge edge, DiagramNode from, DiagramNode to) {
            this.edge = edge;
            this.from = from;
            this.to = to;
        }
    }

    private static boolean placeGeneric(LayoutGraph graph, LayoutConstraints constraints, NotationProfile.Flow flow) {
        List<DiagramNode> active = graph.activeNodes();
        if (active.size() < 2 || graph.edges().isEmpty()) {
            return false;
        }
        Map<DiagramNode, Point2D> oldPos = snapshotPositions(active);
        Map<DiagramNode, Integer> rank = computeRanks(graph, oldPos);
        int maxRank = 0, minRank = Integer.MAX_VALUE;
        for (int r : rank.values()) {
            maxRank = Math.max(maxRank, r);
            minRank = Math.min(minRank, r);
        }
        if (minRank == Integer.MAX_VALUE) {
            return false;
        }
        Map<DiagramNode, Integer> norm = new IdentityHashMap<>();
        for (DiagramNode n : active) {
            norm.put(n, rank.getOrDefault(n, 0) - minRank);
        }
        maxRank -= minRank;
        boolean alongX = flow == NotationProfile.Flow.LR;
        List<List<LayerItem>> layers = new ArrayList<>();
        Map<DiagramNode, LayerItem> realItems = new IdentityHashMap<>();
        for (int r = 0; r <= maxRank; r++) {
            layers.add(new ArrayList<>());
        }
        for (DiagramNode n : active) {
            Point2D p = oldPos.getOrDefault(n, n.getPosition());
            LayerItem item = new LayerItem(n, -1, alongX ? p.getY() : p.getX());
            realItems.put(n, item);
            layers.get(norm.get(n)).add(item);
        }
        List<List<Segment>> segments = new ArrayList<>();
        for (int r = 0; r < maxRank; r++) {
            segments.add(new ArrayList<>());
        }
        Map<LayerItem, List<LayerItem>> neighbors = new IdentityHashMap<>();
        int edgeId = 0;
        for (LayoutGraph.Edge e : graph.edges()) {
            LayerItem a = realItems.get(e.from), b = realItems.get(e.to);
            if (a == null || b == null) {
                continue;
            }
            int ra = norm.get(e.from), rb = norm.get(e.to);
            if (ra == rb) {
                continue;
            }
            LayerItem lo = ra < rb ? a : b;
            LayerItem hi = ra < rb ? b : a;
            int rl = Math.min(ra, rb), rh = Math.max(ra, rb);
            if (rh - rl == 1) {
                addSegment(segments.get(rl), lo, hi, neighbors);
                continue;
            }
            Point2D pa = oldPos.getOrDefault(e.from, e.from.getPosition());
            Point2D pb = oldPos.getOrDefault(e.to, e.to.getPosition());
            double key = alongX ? (pa.getY() + pb.getY()) / 2 : (pa.getX() + pb.getX()) / 2;
            LayerItem prev = lo;
            int id = edgeId++;
            for (int r = rl + 1; r < rh; r++) {
                LayerItem dummy = new LayerItem(null, id, key);
                layers.get(r).add(dummy);
                addSegment(segments.get(r - 1), prev, dummy, neighbors);
                prev = dummy;
            }
            addSegment(segments.get(rh - 1), prev, hi, neighbors);
        }
        for (List<LayerItem> layer : layers) {
            layer.sort(Comparator.comparingDouble((LayerItem it) -> it.key)
                    .thenComparingInt(it -> it.real() ? graph.originalOrder(it.node) : 0));
        }
        minimizeCrossings(layers, segments, neighbors, maxRank);
        assignCoordinates(layers, graph, constraints, flow);
        return true;
    }

    private static void addSegment(List<Segment> list, LayerItem upper, LayerItem lower,
                                   Map<LayerItem, List<LayerItem>> neighbors) {
        list.add(new Segment(upper, lower));
        neighbors.computeIfAbsent(upper, k -> new ArrayList<>()).add(lower);
        neighbors.computeIfAbsent(lower, k -> new ArrayList<>()).add(upper);
    }

    /** Ранги узлов по направлению рёбер с разрывом циклов; для графа без направленных рёбер — BFS-уровни. */
    private static Map<DiagramNode, Integer> computeRanks(LayoutGraph graph, Map<DiagramNode, Point2D> oldPos) {
        List<DiagramNode> active = graph.activeNodes();
        Map<DiagramNode, Integer> rank = new IdentityHashMap<>();
        List<RankArc> arcs = new ArrayList<>();
        boolean classLike = graph.kind.equals(DiagramKind.CLASS);
        for (LayoutGraph.Edge e : graph.edges()) {
            if (!e.directed) {
                continue;
            }
            DiagramNode from = e.from, to = e.to;
            if (classLike) {
                String type = e.connector.getType();
                if (type != null && (type.contains("Generalization") || type.contains("Realization"))) {
                    from = e.to;          // родитель/интерфейс выше наследника/реализации
                    to = e.from;
                }
            }
            arcs.add(new RankArc(e, from, to));
        }
        if (arcs.isEmpty()) {
            return bfsRanks(graph);
        }
        Map<DiagramNode, List<RankArc>> out = new IdentityHashMap<>();
        for (RankArc a : arcs) {
            out.computeIfAbsent(a.from, k -> new ArrayList<>()).add(a);
            rank.putIfAbsent(a.from, 0);
            rank.putIfAbsent(a.to, 0);
        }
        for (DiagramNode n : active) {
            rank.putIfAbsent(n, 0);
        }
        Map<DiagramNode, Integer> color = new IdentityHashMap<>();
        List<DiagramNode> post = new ArrayList<>();
        Set<RankArc> ignored = Collections.newSetFromMap(new IdentityHashMap<>());
        for (DiagramNode n : active) {
            if (color.getOrDefault(n, 0) == 0) {
                dfsRank(n, out, color, post, ignored);
            }
        }
        Collections.reverse(post);
        for (DiagramNode u : post) {
            int ru = rank.get(u);
            for (RankArc a : out.getOrDefault(u, List.of())) {
                if (ignored.contains(a)) {
                    continue;
                }
                rank.put(a.to, Math.max(rank.get(a.to), ru + 1));
            }
        }
        boolean anyDifferent = false;
        int first = -1;
        for (int r : rank.values()) {
            if (first < 0) {
                first = r;
            } else if (r != first) {
                anyDifferent = true;
                break;
            }
        }
        if (!anyDifferent) {
            return bfsRanks(graph);
        }
        return rank;
    }

    private static void dfsRank(DiagramNode v, Map<DiagramNode, List<RankArc>> out, Map<DiagramNode, Integer> color,
                                List<DiagramNode> post, Set<RankArc> ignored) {
        color.put(v, 1);
        for (RankArc a : out.getOrDefault(v, List.of())) {
            int c = color.getOrDefault(a.to, 0);
            if (c == 0) {
                dfsRank(a.to, out, color, post, ignored);
            } else if (c == 1) {
                ignored.add(a);
            }
        }
        color.put(v, 2);
        post.add(v);
    }

    private static Map<DiagramNode, Integer> bfsRanks(LayoutGraph graph) {
        Map<DiagramNode, Integer> rank = new IdentityHashMap<>();
        for (DiagramNode n : graph.activeNodes()) {
            rank.put(n, -1);
        }
        DiagramNode start = graph.treeRoot();
        if (start == null) {
            start = graph.activeNodes().get(0);
            int bestDeg = -1;
            for (DiagramNode n : graph.activeNodes()) {
                if (graph.degree(n) > bestDeg) {
                    bestDeg = graph.degree(n);
                    start = n;
                }
            }
        }
        ArrayDeque<DiagramNode> q = new ArrayDeque<>();
        q.add(start);
        rank.put(start, 0);
        while (!q.isEmpty()) {
            DiagramNode v = q.poll();
            int r = rank.get(v);
            for (LayoutGraph.Edge e : graph.incident(v)) {
                DiagramNode other = e.from == v ? e.to : e.from;
                if (rank.get(other) < 0) {
                    rank.put(other, r + 1);
                    q.add(other);
                }
            }
        }
        int next = 0;
        for (DiagramNode n : graph.activeNodes()) {
            if (rank.get(n) < 0) {
                rank.put(n, next++);
            }
        }
        return rank;
    }

    /** Упорядочивание слоёв: barycenter-проходы и локальные перестановки соседних блоков. */
    private static void minimizeCrossings(List<List<LayerItem>> layers, List<List<Segment>> segments,
                                          Map<LayerItem, List<LayerItem>> neighbors, int maxRank) {
        for (int pass = 0; pass < 4; pass++) {
            if ((pass % 2) == 0) {
                for (int l = 1; l <= maxRank; l++) {
                    sortByBarycenter(layers.get(l), layers.get(l - 1), neighbors);
                }
            } else {
                for (int l = maxRank - 1; l >= 0; l--) {
                    sortByBarycenter(layers.get(l), layers.get(l + 1), neighbors);
                }
            }
        }
        for (int pass = 0; pass < 3; pass++) {
            boolean changed = false;
            for (int l = 0; l <= maxRank; l++) {
                List<LayerItem> layer = layers.get(l);
                for (int i = 0; i + 1 < layer.size(); i++) {
                    int before = localCrossings(layers, segments, l);
                    Collections.swap(layer, i, i + 1);
                    int after = localCrossings(layers, segments, l);
                    if (after > before) {
                        Collections.swap(layer, i, i + 1);
                    } else if (after < before) {
                        changed = true;
                    }
                }
            }
            if (!changed) {
                break;
            }
        }
    }

    private static void sortByBarycenter(List<LayerItem> layer, List<LayerItem> reference,
                                         Map<LayerItem, List<LayerItem>> neighbors) {
        Map<LayerItem, Double> index = new IdentityHashMap<>();
        for (int i = 0; i < reference.size(); i++) {
            index.put(reference.get(i), (double) i);
        }
        Map<LayerItem, Integer> oldIndex = new IdentityHashMap<>();
        for (int i = 0; i < layer.size(); i++) {
            oldIndex.put(layer.get(i), i);
        }
        Map<LayerItem, Double> bary = new IdentityHashMap<>();
        for (LayerItem item : layer) {
            double sum = 0;
            int count = 0;
            for (LayerItem other : neighbors.getOrDefault(item, List.of())) {
                Double pos = index.get(other);
                if (pos != null) {
                    sum += pos;
                    count++;
                }
            }
            if (count > 0) {
                bary.put(item, sum / count);
            }
        }
        layer.sort((a, b) -> {
            Double ba = bary.get(a), bb = bary.get(b);
            if (ba != null && bb != null) {
                int c = Double.compare(ba, bb);
                if (c != 0) {
                    return c;
                }
            } else if (ba != null) {
                return -1;
            } else if (bb != null) {
                return 1;
            }
            return Integer.compare(oldIndex.getOrDefault(a, 0), oldIndex.getOrDefault(b, 0));
        });
    }

    private static int localCrossings(List<List<LayerItem>> layers, List<List<Segment>> segments, int layerIndex) {
        int total = 0;
        if (layerIndex > 0) {
            total += crossingsBetween(layers.get(layerIndex - 1), layers.get(layerIndex), segments.get(layerIndex - 1));
        }
        if (layerIndex + 1 < layers.size()) {
            total += crossingsBetween(layers.get(layerIndex), layers.get(layerIndex + 1), segments.get(layerIndex));
        }
        return total;
    }

    private static int crossingsBetween(List<LayerItem> upper, List<LayerItem> lower, List<Segment> segmentList) {
        Map<LayerItem, Integer> posU = new IdentityHashMap<>(), posL = new IdentityHashMap<>();
        for (int i = 0; i < upper.size(); i++) {
            posU.put(upper.get(i), i);
        }
        for (int i = 0; i < lower.size(); i++) {
            posL.put(lower.get(i), i);
        }
        int[] eu = new int[segmentList.size()], el = new int[segmentList.size()];
        int n = 0;
        for (Segment s : segmentList) {
            Integer a = posU.get(s.upper), b = posL.get(s.lower);
            if (a != null && b != null) {
                eu[n] = a;
                el[n] = b;
                n++;
            }
        }
        int count = 0;
        for (int i = 0; i < n; i++) {
            for (int j = i + 1; j < n; j++) {
                if ((eu[i] < eu[j] && el[i] > el[j]) || (eu[i] > eu[j] && el[i] < el[j])) {
                    count++;
                }
            }
        }
        return count;
    }

    private static void assignCoordinates(List<List<LayerItem>> layers, LayoutGraph graph,
                                          LayoutConstraints constraints, NotationProfile.Flow flow) {
        double grid = constraints.grid;
        double gap = constraints.minBlockGap;
        if (grid > 1) {
            gap = Math.ceil(gap / grid - 1e-9) * grid;
        }
        double margin = grid > 1 ? grid * 2 : 64;
        boolean alongX = flow == NotationProfile.Flow.LR;
        if (alongX) {
            double maxCross = 0;
            for (List<LayerItem> layer : layers) {
                double h = 0;
                boolean first = true;
                for (LayerItem item : layer) {
                    if (!item.real()) {
                        continue;
                    }
                    if (!first) {
                        h += gap;
                    }
                    h += item.node.getSize().getY();
                    first = false;
                }
                maxCross = Math.max(maxCross, h);
            }
            double cursor = margin;
            for (List<LayerItem> layer : layers) {
                double colW = 0, layerH = 0;
                boolean first = true;
                for (LayerItem item : layer) {
                    if (!item.real()) {
                        continue;
                    }
                    DiagramNode n = item.node;
                    colW = Math.max(colW, n.getSize().getX());
                    if (!first) {
                        layerH += gap;
                    }
                    layerH += n.getSize().getY();
                    first = false;
                }
                double y = margin + quantizeDown((maxCross - layerH) / 2, grid);
                for (LayerItem item : layer) {
                    if (!item.real()) {
                        continue;
                    }
                    DiagramNode n = item.node;
                    double x = cursor + (colW - n.getSize().getX()) / 2;
                    if (grid > 1) {
                        x = Math.round(x / grid) * grid;
                        y = Math.round(y / grid) * grid;
                    }
                    n.setPosition(new Point2D(x, y));
                    y += n.getSize().getY() + gap;
                }
                cursor += colW + gap;
            }
        } else {
            double maxCross = 0;
            for (List<LayerItem> layer : layers) {
                double w = 0;
                boolean first = true;
                for (LayerItem item : layer) {
                    if (!item.real()) {
                        continue;
                    }
                    if (!first) {
                        w += gap;
                    }
                    w += item.node.getSize().getX();
                    first = false;
                }
                maxCross = Math.max(maxCross, w);
            }
            double cursor = margin;
            for (List<LayerItem> layer : layers) {
                double rowH = 0, layerW = 0;
                boolean first = true;
                for (LayerItem item : layer) {
                    if (!item.real()) {
                        continue;
                    }
                    DiagramNode n = item.node;
                    rowH = Math.max(rowH, n.getSize().getY());
                    if (!first) {
                        layerW += gap;
                    }
                    layerW += n.getSize().getX();
                    first = false;
                }
                double x = margin + quantizeDown((maxCross - layerW) / 2, grid);
                for (LayerItem item : layer) {
                    if (!item.real()) {
                        continue;
                    }
                    DiagramNode n = item.node;
                    double y = cursor + (rowH - n.getSize().getY()) / 2;
                    if (grid > 1) {
                        x = Math.round(x / grid) * grid;
                        y = Math.round(y / grid) * grid;
                    }
                    n.setPosition(new Point2D(x, y));
                    x += n.getSize().getX() + gap;
                }
                cursor += rowH + gap;
            }
        }
    }

    private static double quantizeDown(double v, double grid) {
        if (grid <= 1) {
            return v;
        }
        return Math.floor(v / grid + 1e-9) * grid;
    }

    private static double quantizeUp(double v, double grid) {
        if (grid <= 1) {
            return v;
        }
        return Math.ceil(v / grid - 1e-9) * grid;
    }

    private static double snap(double v, double grid) {
        if (grid <= 1) {
            return v;
        }
        return Math.round(v / grid) * grid;
    }

    // ------------------------------------------------------------------ UML варианты использования

    private static boolean placeUseCases(LayoutGraph graph, LayoutConstraints constraints) {
        List<DiagramNode> useCases = new ArrayList<>();
        List<DiagramNode> actors = new ArrayList<>();
        for (DiagramNode n : graph.activeNodes()) {
            NotationProfile.Role role = graph.role(n);
            if (role == NotationProfile.Role.USE_CASE) {
                useCases.add(n);
            } else if (role == NotationProfile.Role.ACTOR) {
                actors.add(n);
            }
        }
        if (useCases.isEmpty()) {
            return false;
        }
        Map<DiagramNode, Point2D> old = snapshotPositions(graph.activeNodes());
        double grid = constraints.grid;
        double gap = constraints.minBlockGap;
        if (grid > 1) {
            gap = quantizeUp(gap, grid);
        }
        double maxW = 0, maxH = 0, maxActorW = 0;
        double oldMinX = Double.MAX_VALUE, oldMaxX = -Double.MAX_VALUE, oldMinY = Double.MAX_VALUE, oldMaxY = -Double.MAX_VALUE;
        for (DiagramNode n : useCases) {
            maxW = Math.max(maxW, n.getSize().getX());
            maxH = Math.max(maxH, n.getSize().getY());
            Point2D c = center(old.getOrDefault(n, n.getPosition()), n.getSize());
            oldMinX = Math.min(oldMinX, c.getX());
            oldMaxX = Math.max(oldMaxX, c.getX());
            oldMinY = Math.min(oldMinY, c.getY());
            oldMaxY = Math.max(oldMaxY, c.getY());
        }
        for (DiagramNode a : actors) {
            maxActorW = Math.max(maxActorW, a.getSize().getX());
        }
        useCases.sort(Comparator.comparingDouble((DiagramNode n) -> old.getOrDefault(n, n.getPosition()).getX())
                .thenComparingDouble(n -> old.getOrDefault(n, n.getPosition()).getY()));
        int cols = Math.max(1, (int) Math.round(Math.sqrt(useCases.size() * maxH / Math.max(1, maxW))));
        cols = Math.max(Math.min(2, useCases.size()), Math.min(4, cols));
        int rows = (int) Math.ceil(useCases.size() / (double) cols);
        double cellW = maxW + gap, cellH = maxH + gap;
        double left = grid > 1 ? grid * 4 : 64;
        double top = grid > 1 ? grid * 4 : 64;
        double gridW = cols * maxW + (cols - 1) * gap;
        double gridH = rows * maxH + (rows - 1) * gap;
        for (int i = 0; i < useCases.size(); i++) {
            DiagramNode n = useCases.get(i);
            int col = i % cols, row = i / cols;
            // последний неполный ряд центрируется
            int rowCount = Math.min(cols, useCases.size() - row * cols);
            double rowOffset = (cols - rowCount) * cellW / 2;
            double x = left + rowOffset + col * cellW + (maxW - n.getSize().getX()) / 2;
            double y = top + row * cellH + (maxH - n.getSize().getY()) / 2;
            n.setPosition(new Point2D(snap(x, grid), snap(y, grid)));
        }
        // актёры вне системной рамки: сторона по исходному положению, вертикаль — по связям
        if (!actors.isEmpty()) {
            double oldMid = (oldMinX + oldMaxX) / 2;
            double framePad = 12;
            double actorGap = Math.max(CheckRulesMinGap, gap);
            double leftX = left - framePad - actorGap - maxActorW;
            double rightX = left + gridW + framePad + actorGap;
            List<DiagramNode> leftActors = new ArrayList<>(), rightActors = new ArrayList<>();
            for (DiagramNode a : actors) {
                Point2D oc = center(old.getOrDefault(a, a.getPosition()), a.getSize());
                if (oc.getX() <= oldMid) {
                    leftActors.add(a);
                } else {
                    rightActors.add(a);
                }
            }
            placeActorColumn(leftActors, graph, useCases, leftX, top, grid, gap);
            placeActorColumn(rightActors, graph, useCases, rightX, top, grid, gap);
        }
        // рамка системы будет подогнана под перемещённые варианты использования в основном проходе
        return true;
    }

    private static final double CheckRulesMinGap = 24;

    private static void placeActorColumn(List<DiagramNode> actors, LayoutGraph graph, List<DiagramNode> useCases,
                                         double x, double top, double grid, double gap) {
        if (actors.isEmpty()) {
            return;
        }
        Map<DiagramNode, Double> desired = new IdentityHashMap<>();
        for (DiagramNode actor : actors) {
            double sum = 0;
            int count = 0;
            for (LayoutGraph.Edge e : graph.incident(actor)) {
                DiagramNode other = e.from == actor ? e.to : e.from;
                if (useCases.contains(other)) {
                    sum += center(other.getPosition(), other.getSize()).getY();
                    count++;
                }
            }
            desired.put(actor, count == 0
                    ? top + actor.getSize().getY() / 2
                    : sum / count);
        }
        actors.sort(Comparator.comparingDouble(a -> desired.get(a)));
        // стек с минимальными зазорами; затем центрируем относительно желаемых позиций
        double cursor = -Double.MAX_VALUE / 4;
        double[] ys = new double[actors.size()];
        for (int i = 0; i < actors.size(); i++) {
            DiagramNode a = actors.get(i);
            double cy = desired.get(a);
            if (i == 0) {
                cy = Math.max(cy, top + a.getSize().getY() / 2);
            } else {
                DiagramNode prev = actors.get(i - 1);
                double minCenter = ys[i - 1] + prev.getSize().getY() / 2 + gap + a.getSize().getY() / 2;
                cy = Math.max(cy, minCenter);
            }
            ys[i] = cy;
        }
        for (int i = 0; i < actors.size(); i++) {
            DiagramNode a = actors.get(i);
            double y = ys[i] - a.getSize().getY() / 2;
            a.setPosition(new Point2D(snap(x, grid), snap(y, grid)));
        }
    }

    // ------------------------------------------------------------------ UML последовательность

    private static boolean placeSequence(LayoutGraph graph, List<DiagramConnector> connectors,
                                         LayoutConstraints constraints) {
        List<DiagramNode> lifelines = new ArrayList<>();
        List<DiagramNode> activations = new ArrayList<>();
        for (DiagramNode n : graph.activeNodes()) {
            NotationProfile.Role role = graph.role(n);
            if (role == NotationProfile.Role.LIFELINE) {
                lifelines.add(n);
            } else if (role == NotationProfile.Role.ACTIVATION) {
                activations.add(n);
            }
        }
        if (lifelines.isEmpty()) {
            return false;
        }
        Map<DiagramNode, Point2D> old = snapshotPositions(graph.activeNodes());
        double grid = constraints.grid;
        double gap = constraints.minBlockGap;
        if (grid > 1) {
            gap = quantizeUp(gap, grid);
        }
        // порядок линий жизни — по первому сообщению (порядок связей в модели), затем по исходному X
        List<DiagramNode> order = new ArrayList<>();
        Set<DiagramNode> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        for (DiagramConnector c : connectors) {
            DiagramNode a = c.getFromElement() instanceof DiagramNode n ? n : null;
            DiagramNode b = c.getToElement() instanceof DiagramNode n ? n : null;
            for (DiagramNode end : new DiagramNode[]{a, b}) {
                DiagramNode ll = lifelineOf(end, lifelines, old);
                if (ll != null && seen.add(ll)) {
                    order.add(ll);
                }
            }
        }
        List<DiagramNode> rest = new ArrayList<>();
        for (DiagramNode ll : lifelines) {
            if (!seen.contains(ll)) {
                rest.add(ll);
            }
        }
        rest.sort(Comparator.comparingDouble(ll -> old.getOrDefault(ll, ll.getPosition()).getX()));
        order.addAll(rest);
        if (order.size() != lifelines.size()) {
            for (DiagramNode ll : lifelines) {
                if (!order.contains(ll)) {
                    order.add(ll);
                }
            }
        }
        double maxW = 0;
        for (DiagramNode ll : lifelines) {
            maxW = Math.max(maxW, ll.getSize().getX());
        }
        double step = Math.max(maxW + gap, 180);
        if (grid > 1) {
            step = quantizeUp(step, grid);
        }
        double margin = grid > 1 ? grid * 4 : 64;
        int messageCount = 0;
        for (DiagramConnector c : connectors) {
            DiagramNode a = c.getFromElement() instanceof DiagramNode n ? n : null;
            DiagramNode b = c.getToElement() instanceof DiagramNode n ? n : null;
            if (lifelineOf(a, lifelines, old) != null && lifelineOf(b, lifelines, old) != null) {
                messageCount++;
            }
        }
        double height = Math.max(480, 150 + messageCount * 32);
        if (grid > 1) {
            height = quantizeUp(height, grid);
        }
        for (int i = 0; i < order.size(); i++) {
            DiagramNode ll = order.get(i);
            double w = ll.getSize().getX();
            double cx = margin + maxW / 2 + i * step;
            double x = snap(cx - w / 2, grid);
            double y = snap(margin, grid);
            ll.setSize(new Point2D(w, height));
            ll.setPosition(new Point2D(x, y));
        }
        // активации выравниваются по своей линии жизни, сохраняя относительное положение по вертикали
        for (DiagramNode act : activations) {
            DiagramNode owner = nearestLifeline(act, lifelines, old);
            if (owner == null) {
                continue;
            }
            Point2D oldOwner = old.getOrDefault(owner, owner.getPosition());
            Point2D oldAct = old.getOrDefault(act, act.getPosition());
            double relY = (oldAct.getY() + act.getSize().getY() / 2)
                    - (oldOwner.getY() + owner.getSize().getY() / 2);
            double w = act.getSize().getX();
            double cx = center(owner.getPosition(), owner.getSize()).getX();
            double cy = center(owner.getPosition(), owner.getSize()).getY() + relY;
            act.setPosition(new Point2D(snap(cx - w / 2, grid), snap(cy - act.getSize().getY() / 2, grid)));
        }
        return true;
    }

    private static DiagramNode lifelineOf(DiagramNode node, List<DiagramNode> lifelines,
                                          Map<DiagramNode, Point2D> old) {
        if (node == null) {
            return null;
        }
        if (lifelines.contains(node)) {
            return node;
        }
        if (node.getType().equals("Активация")) {
            return nearestLifeline(node, lifelines, old);
        }
        return null;
    }

    private static DiagramNode nearestLifeline(DiagramNode node, List<DiagramNode> lifelines,
                                               Map<DiagramNode, Point2D> old) {
        DiagramNode best = null;
        double bestD = Double.MAX_VALUE;
        Point2D np = old.getOrDefault(node, node.getPosition());
        Point2D nc = center(np, node.getSize());
        for (DiagramNode ll : lifelines) {
            Point2D lc = center(old.getOrDefault(ll, ll.getPosition()), ll.getSize());
            double d = Math.abs(nc.getX() - lc.getX());
            if (d < bestD) {
                bestD = d;
                best = ll;
            }
        }
        return best;
    }

    // ------------------------------------------------------------------ IDEF0

    private static boolean placeIdef0(LayoutGraph graph, LayoutConstraints constraints,
                                      Map<DiagramNode, Point2D> before) {
        List<DiagramNode> works = new ArrayList<>();
        List<DiagramNode> labels = new ArrayList<>();
        List<DiagramNode> branches = new ArrayList<>();
        for (DiagramNode n : graph.activeNodes()) {
            NotationProfile.Role role = graph.role(n);
            if (role == NotationProfile.Role.PROCESS) {
                works.add(n);
            } else if (role == NotationProfile.Role.IO_TEXT) {
                labels.add(n);
            } else if (role == NotationProfile.Role.JUNCTION) {
                branches.add(n);
            }
        }
        if (works.isEmpty()) {
            return false;
        }
        double grid = constraints.grid;
        double gap = constraints.minBlockGap;
        if (grid > 1) {
            gap = quantizeUp(gap, grid);
        }
        double labelGap = constraints.labelBlockGap;
        if (grid > 1) {
            labelGap = quantizeUp(labelGap, grid);
        }
        // порядок работ: номер A1..A6, если указан, иначе исходный порядок / ранг
        works.sort(Comparator.comparingInt(LayeredLayout::idef0Number)
                .thenComparingInt(graph::originalOrder));
        double maxW = 0, maxH = 0;
        for (DiagramNode w : works) {
            maxW = Math.max(maxW, w.getSize().getX());
            maxH = Math.max(maxH, w.getSize().getY());
        }
        // классифицируем надписи по стороне относительно исходной рамки работ
        Map<DiagramNode, List<DiagramNode>> targets = new IdentityHashMap<>();
        double oldMinX = Double.MAX_VALUE, oldMaxX = -Double.MAX_VALUE;
        double oldMinY = Double.MAX_VALUE, oldMaxY = -Double.MAX_VALUE;
        for (DiagramNode w : works) {
            Point2D p = before.getOrDefault(w, w.getPosition());
            oldMinX = Math.min(oldMinX, p.getX());
            oldMaxX = Math.max(oldMaxX, p.getX() + w.getSize().getX());
            oldMinY = Math.min(oldMinY, p.getY());
            oldMaxY = Math.max(oldMaxY, p.getY() + w.getSize().getY());
        }
        Map<DiagramNode, String> side = new IdentityHashMap<>();
        for (DiagramNode label : labels) {
            List<DiagramNode> linked = new ArrayList<>();
            Set<DiagramNode> workSet = Collections.newSetFromMap(new IdentityHashMap<>());
            workSet.addAll(works);
            for (LayoutGraph.Edge e : graph.incident(label)) {
                DiagramNode other = e.from == label ? e.to : e.from;
                if (workSet.contains(other) && !linked.contains(other)) {
                    linked.add(other);
                }
            }
            if (linked.isEmpty()) {
                // свободная надпись: ближайшая работа
                DiagramNode nearest = works.get(0);
                double best = Double.MAX_VALUE;
                for (DiagramNode w : works) {
                    double d = center(before.getOrDefault(label, label.getPosition()), label.getSize())
                            .distance(center(before.getOrDefault(w, w.getPosition()), w.getSize()));
                    if (d < best) {
                        best = d;
                        nearest = w;
                    }
                }
                linked.add(nearest);
            }
            targets.put(label, linked);
            Point2D lc = center(before.getOrDefault(label, label.getPosition()), label.getSize());
            String s;
            if (lc.getY() < oldMinY - 8) {
                s = "TOP";
            } else if (lc.getY() > oldMaxY + 8) {
                s = "BOTTOM";
            } else if (lc.getX() < oldMinX - 8) {
                s = "LEFT";
            } else if (lc.getX() > oldMaxX + 8) {
                s = "RIGHT";
            } else {
                double dx = lc.getX() - (oldMinX + oldMaxX) / 2;
                double dy = lc.getY() - (oldMinY + oldMaxY) / 2;
                if (Math.abs(dy) >= Math.abs(dx)) {
                    s = dy < 0 ? "TOP" : "BOTTOM";
                } else {
                    s = dx < 0 ? "LEFT" : "RIGHT";
                }
            }
            side.put(label, s);
        }
        // резервы под надписи и точки ветвления
        double reserveLeft = 0, reserveRight = 0, reserveTop = 0, reserveBottom = 0;
        double branchSize = 10;
        boolean hasBranches = !branches.isEmpty();
        if (hasBranches) {
            branchSize = gapsBranch(branches, grid);
        }
        for (DiagramNode lab : labels) {
            String s = side.get(lab);
            if (s.equals("LEFT")) {
                reserveLeft = Math.max(reserveLeft, lab.getSize().getX());
            } else if (s.equals("RIGHT")) {
                reserveRight = Math.max(reserveRight, lab.getSize().getX());
            } else if (s.equals("TOP")) {
                reserveTop = Math.max(reserveTop, lab.getSize().getY());
            } else {
                reserveBottom = Math.max(reserveBottom, lab.getSize().getY());
            }
        }
        double margin = grid > 1 ? grid * 2 : 32;
        double workLeft = margin + (reserveLeft > 0 ? reserveLeft + labelGap : 0)
                + (hasBranches ? branchSize + gap : 0);
        double workTop = margin + (reserveTop > 0 ? reserveTop + labelGap : 0);
        int cols = Math.min(3, works.size());
        int rows = (int) Math.ceil(works.size() / (double) cols);
        double cellW = maxW + gap, cellH = maxH + gap;
        double shift = (maxW + gap) / 2;
        double totalW = cols * maxW + (cols - 1) * gap + (rows > 1 ? shift : 0);
        double totalH = rows * maxH + (rows - 1) * gap;
        Map<DiagramNode, Point2D> newPos = new IdentityHashMap<>();
        for (int i = 0; i < works.size(); i++) {
            DiagramNode w = works.get(i);
            int row = i / cols, col = i % cols;
            int rowCount = Math.min(cols, works.size() - row * cols);
            double extra = row > 0 ? shift : 0;
            double x = workLeft + extra + col * cellW + (maxW - w.getSize().getX()) / 2;
            double y = workTop + row * cellH + (maxH - w.getSize().getY()) / 2;
            Point2D p = new Point2D(snap(x, grid), snap(y, grid));
            if (row > 0 && rowCount < cols) {
                p = new Point2D(snap(p.getX() + (cols - rowCount) * cellW / 2, grid), p.getY());
            }
            w.setPosition(p);
            newPos.put(w, p);
        }
        double gridLeft = workLeft, gridRight = workLeft + totalW;
        double gridTop = workTop, gridBottom = workTop + totalH;
        // надписи по сторонам
        placeIdef0Labels(labels, side, targets, newPos, gridLeft, gridRight, gridTop, gridBottom,
                widthOf(works), heightOf(works), gap, labelGap, grid, margin);
        // точки ветвления рядом с ближайшей работой на стороне выхода/входа
        for (DiagramNode b : branches) {
            DiagramNode nearest = works.get(0);
            double best = Double.MAX_VALUE;
            Point2D bp = before.getOrDefault(b, b.getPosition());
            for (DiagramNode w : works) {
                double d = center(bp, b.getSize()).distance(center(before.getOrDefault(w, w.getPosition()), w.getSize()));
                if (d < best) {
                    best = d;
                    nearest = w;
                }
            }
            Point2D oldW = before.getOrDefault(nearest, nearest.getPosition());
            Point2D nw = nearest.getPosition();
            double bx = nw.getX() + (bp.getX() - oldW.getX());
            double by = nw.getY() + (bp.getY() - oldW.getY());
            // отодвигаем от работы на минимальный зазор, чтобы раздвижка не меняла замысел
            Point2D wc = center(nw, nearest.getSize());
            double dx = bx + b.getSize().getX() / 2 - wc.getX();
            double dy = by + b.getSize().getY() / 2 - wc.getY();
            if (Math.abs(dx) >= Math.abs(dy)) {
                bx = dx >= 0 ? nw.getX() + nearest.getSize().getX() + gap
                        : nw.getX() - gap - b.getSize().getX();
                by = wc.getY() - b.getSize().getY() / 2;
            } else {
                by = dy >= 0 ? nw.getY() + nearest.getSize().getY() + gap
                        : nw.getY() - gap - b.getSize().getY();
                bx = wc.getX() - b.getSize().getX() / 2;
            }
            // правая сторона: ветвление перед надписями; левая — перед надписями
            if (dx >= 0 && Math.abs(dx) >= Math.abs(dy)) {
                reserveRight = Math.max(reserveRight, b.getSize().getX());
            }
            b.setPosition(new Point2D(snap(bx, grid), snap(by, grid)));
        }
        return true;
    }

    private static int idef0Number(DiagramNode work) {
        String[] texts = work.getTexts();
        if (texts != null) {
            for (String t : texts) {
                if (t != null) {
                    String s = t.trim();
                    if (s.matches("(?i)A?\\d+")) {
                        String digits = s.replaceAll("\\D", "");
                        try {
                            return Integer.parseInt(digits);
                        } catch (NumberFormatException ignored) {
                            // без номера
                        }
                    }
                }
            }
        }
        return Integer.MAX_VALUE;
    }

    private static double gapsBranch(List<DiagramNode> branches, double grid) {
        double w = 0;
        for (DiagramNode b : branches) {
            w = Math.max(w, Math.max(b.getSize().getX(), b.getSize().getY()));
        }
        return grid > 1 ? quantizeUp(w, grid) : w;
    }

    private static double widthOf(List<DiagramNode> nodes) {
        double w = 0;
        for (DiagramNode n : nodes) {
            w = Math.max(w, n.getSize().getX());
        }
        return w;
    }

    private static double heightOf(List<DiagramNode> nodes) {
        double h = 0;
        for (DiagramNode n : nodes) {
            h = Math.max(h, n.getSize().getY());
        }
        return h;
    }

    private static void placeIdef0Labels(List<DiagramNode> labels, Map<DiagramNode, String> side,
                                         Map<DiagramNode, List<DiagramNode>> targets,
                                         Map<DiagramNode, Point2D> newPos, double gridLeft, double gridRight,
                                         double gridTop, double gridBottom, double blockW, double blockH,
                                         double gap, double labelGap, double grid, double margin) {
        // TOP/BOTTOM — надписи над/под работами; LEFT/RIGHT — колонки слева/справа
        List<DiagramNode> top = new ArrayList<>(), bottom = new ArrayList<>(),
                left = new ArrayList<>(), right = new ArrayList<>();
        for (DiagramNode lab : labels) {
            switch (side.get(lab)) {
                case "TOP" -> top.add(lab);
                case "BOTTOM" -> bottom.add(lab);
                case "LEFT" -> left.add(lab);
                default -> right.add(lab);
            }
        }
        double topY = gridTop - labelGap;
        // TOP: раскладываем в один/несколько рядов сверху вниз, при пересечении сдвигаем влево/вправо
        top.sort(Comparator.comparingDouble(lab -> desiredX(lab, targets.get(lab), newPos)));
        double prevRight = -Double.MAX_VALUE;
        double currentRowY = topY;
        double currentRowHeight = 0;
        for (DiagramNode lab : top) {
            double x = desiredX(lab, targets.get(lab), newPos) - lab.getSize().getX() / 2;
            x = Math.max(x, margin);
            if (x < prevRight + labelGap) {
                // переносим в следующий ряд выше
                currentRowY -= currentRowHeight + labelGap;
                currentRowHeight = 0;
                x = Math.max(margin, desiredX(lab, targets.get(lab), newPos) - lab.getSize().getX() / 2);
                prevRight = -Double.MAX_VALUE;
            }
            double y = currentRowY - lab.getSize().getY();
            lab.setPosition(new Point2D(snap(x, grid), snap(y, grid)));
            prevRight = x + lab.getSize().getX();
            currentRowHeight = Math.max(currentRowHeight, lab.getSize().getY());
        }
        // BOTTOM
        bottom.sort(Comparator.comparingDouble(lab -> desiredX(lab, targets.get(lab), newPos)));
        prevRight = -Double.MAX_VALUE;
        double bottomY = gridBottom + labelGap;
        for (DiagramNode lab : bottom) {
            double x = Math.max(margin, desiredX(lab, targets.get(lab), newPos) - lab.getSize().getX() / 2);
            if (x < prevRight + labelGap) {
                bottomY += 8;       // тесный перенос вниз
                x = Math.max(margin, desiredX(lab, targets.get(lab), newPos) - lab.getSize().getX() / 2);
                prevRight = -Double.MAX_VALUE;
            }
            lab.setPosition(new Point2D(snap(x, grid), snap(bottomY, grid)));
            prevRight = x + lab.getSize().getX();
        }
        // LEFT
        left.sort(Comparator.comparingDouble(lab -> desiredY(lab, targets.get(lab), newPos)));
        double leftX = gridLeft - labelGap;
        double prevBottom = -Double.MAX_VALUE;
        for (DiagramNode lab : left) {
            double y = Math.max(margin, desiredY(lab, targets.get(lab), newPos) - lab.getSize().getY() / 2);
            if (y < prevBottom + labelGap) {
                y = prevBottom + labelGap;
            }
            lab.setPosition(new Point2D(snap(leftX - lab.getSize().getX(), grid), snap(y, grid)));
            prevBottom = y + lab.getSize().getY();
        }
        // RIGHT
        right.sort(Comparator.comparingDouble(lab -> desiredY(lab, targets.get(lab), newPos)));
        double rightX = gridRight + labelGap;
        prevBottom = -Double.MAX_VALUE;
        for (DiagramNode lab : right) {
            double y = Math.max(margin, desiredY(lab, targets.get(lab), newPos) - lab.getSize().getY() / 2);
            if (y < prevBottom + labelGap) {
                y = prevBottom + labelGap;
            }
            lab.setPosition(new Point2D(snap(rightX, grid), snap(y, grid)));
            prevBottom = y + lab.getSize().getY();
        }
    }

    private static double desiredX(DiagramNode label, List<DiagramNode> targets, Map<DiagramNode, Point2D> newPos) {
        double min = Double.MAX_VALUE, max = -Double.MAX_VALUE;
        for (DiagramNode t : targets) {
            Point2D p = newPos.getOrDefault(t, t.getPosition());
            min = Math.min(min, p.getX());
            max = Math.max(max, p.getX() + t.getSize().getX());
        }
        if (min == Double.MAX_VALUE) {
            return label.getPosition().getX();
        }
        return (min + max) / 2;
    }

    private static double desiredY(DiagramNode label, List<DiagramNode> targets, Map<DiagramNode, Point2D> newPos) {
        double min = Double.MAX_VALUE, max = -Double.MAX_VALUE;
        for (DiagramNode t : targets) {
            Point2D p = newPos.getOrDefault(t, t.getPosition());
            min = Math.min(min, p.getY());
            max = Math.max(max, p.getY() + t.getSize().getY());
        }
        if (min == Double.MAX_VALUE) {
            return label.getPosition().getY();
        }
        return (min + max) / 2;
    }

    // ------------------------------------------------------------------ ER (Чен)

    private static boolean placeErChen(LayoutGraph graph, LayoutConstraints constraints,
                                       Map<DiagramNode, Point2D> before) {
        List<DiagramNode> entities = new ArrayList<>(), attributes = new ArrayList<>(), relations = new ArrayList<>();
        for (DiagramNode n : graph.activeNodes()) {
            NotationProfile.Role role = graph.role(n);
            if (role == NotationProfile.Role.ENTITY) {
                entities.add(n);
            } else if (role == NotationProfile.Role.ATTRIBUTE) {
                attributes.add(n);
            } else if (role == NotationProfile.Role.RELATION) {
                relations.add(n);
            }
        }
        if (entities.isEmpty()) {
            return false;
        }
        double grid = constraints.grid;
        double gap = constraints.minBlockGap;
        if (grid > 1) {
            gap = quantizeUp(gap, grid);
        }
        Map<DiagramNode, DiagramNode> owner = new IdentityHashMap<>();
        for (DiagramNode attr : attributes) {
            DiagramNode best = null;
            double bestD = Double.MAX_VALUE;
            for (LayoutGraph.Edge e : graph.incident(attr)) {
                DiagramNode other = e.from == attr ? e.to : e.from;
                if (entities.contains(other)) {
                    double d = center(before.getOrDefault(attr, attr.getPosition()), attr.getSize())
                            .distance(center(before.getOrDefault(other, other.getPosition()), other.getSize()));
                    if (d < bestD) {
                        bestD = d;
                        best = other;
                    }
                }
            }
            if (best == null) {
                for (DiagramNode ent : entities) {
                    double d = center(before.getOrDefault(attr, attr.getPosition()), attr.getSize())
                            .distance(center(before.getOrDefault(ent, ent.getPosition()), ent.getSize()));
                    if (d < bestD) {
                        bestD = d;
                        best = ent;
                    }
                }
            }
            if (best != null) {
                owner.put(attr, best);
            }
        }
        Map<DiagramNode, List<DiagramNode>> attrsOf = new IdentityHashMap<>();
        for (DiagramNode attr : attributes) {
            DiagramNode o = owner.get(attr);
            if (o != null) {
                attrsOf.computeIfAbsent(o, k -> new ArrayList<>()).add(attr);
            }
        }
        Map<DiagramNode, Double> ringRadius = new IdentityHashMap<>();
        double maxCellRadius = 0;
        for (DiagramNode ent : entities) {
            List<DiagramNode> list = attrsOf.getOrDefault(ent, List.of());
            double maxAttrW = 0, maxAttrH = 0;
            for (DiagramNode a : list) {
                maxAttrW = Math.max(maxAttrW, a.getSize().getX());
                maxAttrH = Math.max(maxAttrH, a.getSize().getY());
            }
            double minR = Math.max(ent.getSize().getX(), ent.getSize().getY()) * 0.75
                    + Math.max(maxAttrW, maxAttrH) * 0.75 + 32;
            double r = minR;
            if (!list.isEmpty()) {
                double perimeter = list.size() * (Math.max(maxAttrW, maxAttrH) + gap * 0.5);
                r = Math.max(minR, perimeter / (2 * Math.PI));
            }
            ringRadius.put(ent, r);
            maxCellRadius = Math.max(maxCellRadius, r + Math.max(maxAttrW, maxAttrH) / 2 + 16);
        }
        int cols = Math.max(1, Math.min(3, (int) Math.ceil(Math.sqrt(entities.size()))));
        double cellW = Math.max(2 * maxCellRadius + gap + 40, 360);
        double cellH = Math.max(2 * maxCellRadius + gap + 120, 360);
        if (grid > 1) {
            cellW = quantizeUp(cellW, grid);
            cellH = quantizeUp(cellH, grid);
        }
        double margin = grid > 1 ? grid * 4 : 80;
        entities.sort(Comparator.comparingInt(graph::originalOrder));
        Map<DiagramNode, Point2D> centers = new IdentityHashMap<>();
        for (int i = 0; i < entities.size(); i++) {
            DiagramNode ent = entities.get(i);
            int col = i % cols, row = i / cols;
            Point2D c = new Point2D(margin + col * cellW + cellW / 2, margin + row * cellH + cellH / 2);
            centers.put(ent, c);
            ent.setPosition(new Point2D(snap(c.getX() - ent.getSize().getX() / 2, grid),
                    snap(c.getY() - ent.getSize().getY() / 2, grid)));
            List<DiagramNode> list = new ArrayList<>(attrsOf.getOrDefault(ent, List.of()));
            double r = ringRadius.getOrDefault(ent, 120.0);
            // угол по исходному взаимному расположению, чтобы сохранить привычный вид
            Point2D oldEnt = center(before.getOrDefault(ent, ent.getPosition()), ent.getSize());
            list.sort(Comparator.comparingDouble(a -> {
                Point2D ac = center(before.getOrDefault(a, a.getPosition()), a.getSize());
                return Math.atan2(ac.getY() - oldEnt.getY(), ac.getX() - oldEnt.getX());
            }));
            if (!list.isEmpty()) {
                double start = Math.atan2(center(before.getOrDefault(list.get(0), list.get(0).getPosition()), list.get(0).getSize()).getY() - oldEnt.getY(),
                        center(before.getOrDefault(list.get(0), list.get(0).getPosition()), list.get(0).getSize()).getX() - oldEnt.getX());
                for (int k = 0; k < list.size(); k++) {
                    DiagramNode a = list.get(k);
                    double angle = start + 2 * Math.PI * k / list.size();
                    double ax = c.getX() + Math.cos(angle) * r;
                    double ay = c.getY() + Math.sin(angle) * r;
                    a.setPosition(new Point2D(snap(ax - a.getSize().getX() / 2, grid),
                            snap(ay - a.getSize().getY() / 2, grid)));
                }
            }
        }
        // связи-ромбы между сущностями
        Map<DiagramNode, Integer> stack = new IdentityHashMap<>();
        for (DiagramNode rel : relations) {
            List<DiagramNode> linked = new ArrayList<>();
            for (LayoutGraph.Edge e : graph.incident(rel)) {
                DiagramNode other = e.from == rel ? e.to : e.from;
                if (entities.contains(other) && !linked.contains(other)) {
                    linked.add(other);
                }
            }
            if (linked.isEmpty()) {
                // владелец — ближайшая сущность по старой позиции
                DiagramNode nearest = entities.get(0);
                double best = Double.MAX_VALUE;
                for (DiagramNode ent : entities) {
                    double d = center(before.getOrDefault(rel, rel.getPosition()), rel.getSize())
                            .distance(center(before.getOrDefault(ent, ent.getPosition()), ent.getSize()));
                    if (d < best) {
                        best = d;
                        nearest = ent;
                    }
                }
                linked.add(nearest);
            }
            double cx = 0, cy = 0;
            for (DiagramNode ent : linked) {
                Point2D c = centers.getOrDefault(ent, center(ent.getPosition(), ent.getSize()));
                cx += c.getX();
                cy += c.getY();
            }
            cx /= linked.size();
            cy /= linked.size();
            int index = stack.merge(linked.size() == 2 ? linked.get(0) : rel, 1, Integer::sum) - 1;
            if (linked.size() == 2 && index > 0) {
                // несколько связей между одной парой — раздвигаем перпендикулярно
                Point2D c0 = centers.get(linked.get(0)), c1 = centers.get(linked.get(1));
                double dx = c1.getX() - c0.getX(), dy = c1.getY() - c0.getY();
                double len = Math.max(1, Math.hypot(dx, dy));
                double sign = (index % 2 == 1) ? 1 : -1;
                double k = (index + 1) / 2;
                cx += -dy / len * sign * k * (rel.getSize().getY() + 24);
                cy += dx / len * sign * k * (rel.getSize().getY() + 24);
            }
            rel.setPosition(new Point2D(snap(cx - rel.getSize().getX() / 2, grid),
                    snap(cy - rel.getSize().getY() / 2, grid)));
        }
        return true;
    }

    // ------------------------------------------------------------------ Исикава

    private static boolean placeIshikawa(LayoutGraph graph, LayoutConstraints constraints,
                                         Map<DiagramNode, Point2D> before) {
        List<DiagramNode> effects = new ArrayList<>(), categories = new ArrayList<>(), causes = new ArrayList<>();
        for (DiagramNode n : graph.activeNodes()) {
            NotationProfile.Role role = graph.role(n);
            if (role == NotationProfile.Role.EFFECT) {
                effects.add(n);
            } else if (role == NotationProfile.Role.CATEGORY) {
                categories.add(n);
            } else if (role == NotationProfile.Role.CAUSE) {
                causes.add(n);
            }
        }
        if (effects.isEmpty() || categories.isEmpty()) {
            return false;
        }
        double grid = constraints.grid;
        double gap = constraints.minBlockGap;
        if (grid > 1) {
            gap = quantizeUp(gap, grid);
        }
        DiagramNode effect = effects.get(0);
        double maxCatW = 0, maxCauseW = 0, maxCauseH = 0, maxCatH = 0;
        for (DiagramNode c : categories) {
            maxCatW = Math.max(maxCatW, c.getSize().getX());
            maxCatH = Math.max(maxCatH, c.getSize().getY());
        }
        for (DiagramNode c : causes) {
            maxCauseW = Math.max(maxCauseW, c.getSize().getX());
            maxCauseH = Math.max(maxCauseH, c.getSize().getY());
        }
        // причины группируются по ближайшей категории (по связям, иначе по исходной позиции)
        Map<DiagramNode, List<DiagramNode>> causesOf = new IdentityHashMap<>();
        Set<DiagramNode> cats = Collections.newSetFromMap(new IdentityHashMap<>());
        cats.addAll(categories);
        for (DiagramNode cause : causes) {
            DiagramNode owner = null;
            for (LayoutGraph.Edge e : graph.incident(cause)) {
                DiagramNode other = e.from == cause ? e.to : e.from;
                if (cats.contains(other)) {
                    owner = other;
                    break;
                }
            }
            if (owner == null) {
                double best = Double.MAX_VALUE;
                for (DiagramNode cat : categories) {
                    double d = center(before.getOrDefault(cause, cause.getPosition()), cause.getSize())
                            .distance(center(before.getOrDefault(cat, cat.getPosition()), cat.getSize()));
                    if (d < best) {
                        best = d;
                        owner = cat;
                    }
                }
            }
            if (owner != null) {
                causesOf.computeIfAbsent(owner, k -> new ArrayList<>()).add(cause);
            }
        }
        categories.sort(Comparator.comparingInt(graph::originalOrder));
        double clusterW = Math.max(maxCatW, maxCauseW);
        double margin = grid > 1 ? grid * 4 : 80;
        double spineY = margin + 120 + 5 * maxCauseH;
        double maxStack = 0;
        for (DiagramNode cat : categories) {
            int count = causesOf.getOrDefault(cat, List.of()).size();
            maxStack = Math.max(maxStack, (count + 1) * (maxCauseH + gap));
        }
        spineY = Math.max(spineY, margin + maxStack + 60);
        double xCursor = margin + clusterW / 2;
        for (int i = 0; i < categories.size(); i++) {
            DiagramNode cat = categories.get(i);
            List<DiagramNode> list = causesOf.getOrDefault(cat, List.of());
            boolean upper = (i % 2 == 0);
            double catX = xCursor;
            double outer = (list.size() + 1) * (maxCauseH + gap * 0.5);
            double catY = upper ? spineY - 60 - outer - cat.getSize().getY() / 2
                    : spineY + 60 + outer + cat.getSize().getY() / 2;
            cat.setPosition(new Point2D(snap(catX - cat.getSize().getX() / 2, grid),
                    snap(catY - cat.getSize().getY() / 2, grid)));
            // причины вдоль кости: столбцом над/под категорией
            double causeX = catX - maxCauseW / 2;
            double startY;
            if (upper) {
                startY = catY - cat.getSize().getY() / 2 - gap * 0.5;
                for (int k = list.size() - 1; k >= 0; k--) {
                    DiagramNode cause = list.get(k);
                    startY -= cause.getSize().getY();
                    cause.setPosition(new Point2D(snap(causeX + (maxCauseW - cause.getSize().getX()) / 2, grid),
                            snap(startY, grid)));
                    startY -= gap * 0.5;
                }
            } else {
                startY = catY + cat.getSize().getY() / 2 + gap * 0.5;
                for (DiagramNode cause : list) {
                    cause.setPosition(new Point2D(snap(causeX + (maxCauseW - cause.getSize().getX()) / 2, grid),
                            snap(startY, grid)));
                    startY += cause.getSize().getY() + gap * 0.5;
                }
            }
            xCursor += clusterW + gap;
        }
        double effectX = xCursor - clusterW / 2 + effect.getSize().getX() / 2 + gap;
        effect.setPosition(new Point2D(snap(effectX, grid), snap(spineY - effect.getSize().getY() / 2, grid)));
        return true;
    }

    // ------------------------------------------------------------------ BPMN

    private static boolean placeBpmn(LayoutGraph graph, List<DiagramNode> allNodes,
                                     List<DiagramConnector> connectors, LayoutConstraints constraints,
                                     Map<DiagramNode, Point2D> before) {
        List<DiagramNode> pools = new ArrayList<>(), lanes = new ArrayList<>();
        for (DiagramNode n : allNodes) {
            NotationProfile.Role role = graph.profile.role(n);
            if (role == NotationProfile.Role.POOL) {
                if (n.getType().equals("Пул BPMN")) {
                    pools.add(n);
                } else {
                    lanes.add(n);
                }
            }
        }
        if (pools.isEmpty() && lanes.isEmpty()) {
            return false;
        }
        if (graph.activeNodes().size() < 2) {
            return true;
        }
        double grid = constraints.grid;
        double gap = constraints.minBlockGap;
        if (grid > 1) {
            gap = quantizeUp(gap, grid);
        }
        double lanePad = Math.max(20, gap / 2);
        if (grid > 1) {
            lanePad = quantizeUp(lanePad, grid);
        }
        double margin = grid > 1 ? grid * 4 : 80;
        Map<DiagramNode, Point2D> old = before;
        lanes.sort(Comparator.comparingDouble(l -> old.getOrDefault(l, l.getPosition()).getY()));
        pools.sort(Comparator.comparingDouble(p -> old.getOrDefault(p, p.getPosition()).getY()));
        // принадлежность узлов дорожкам/пулам: по исходному положению, при неопределённости — ближайший контейнер
        Map<DiagramNode, DiagramNode> ownerLane = new IdentityHashMap<>();
        Map<DiagramNode, DiagramNode> ownerPool = new IdentityHashMap<>();
        for (DiagramNode n : graph.activeNodes()) {
            Point2D nc = center(old.getOrDefault(n, n.getPosition()), n.getSize());
            DiagramNode lane = null, pool = null;
            for (DiagramNode l : lanes) {
                Point2D lp = old.getOrDefault(l, l.getPosition());
                if (nc.getX() >= lp.getX() && nc.getX() <= lp.getX() + l.getSize().getX()
                        && nc.getY() >= lp.getY() && nc.getY() <= lp.getY() + l.getSize().getY()) {
                    lane = l;
                    break;
                }
            }
            for (DiagramNode p : pools) {
                Point2D pp = old.getOrDefault(p, p.getPosition());
                if (nc.getX() >= pp.getX() && nc.getX() <= pp.getX() + p.getSize().getX()
                        && nc.getY() >= pp.getY() && nc.getY() <= pp.getY() + p.getSize().getY()) {
                    pool = p;
                    break;
                }
            }
            if (lane == null && pool == null) {
                if (pools.size() == 1 && lanes.isEmpty()) {
                    pool = pools.get(0);
                } else if (!lanes.isEmpty()) {
                    double best = Double.MAX_VALUE;
                    for (DiagramNode l : lanes) {
                        double d = nc.distance(center(old.getOrDefault(l, l.getPosition()), l.getSize()));
                        if (d < best) {
                            best = d;
                            lane = l;
                        }
                    }
                } else if (!pools.isEmpty()) {
                    double best = Double.MAX_VALUE;
                    for (DiagramNode p : pools) {
                        double d = nc.distance(center(old.getOrDefault(p, p.getPosition()), p.getSize()));
                        if (d < best) {
                            best = d;
                            pool = p;
                        }
                    }
                }
            }
            if (lane != null) {
                ownerLane.put(n, lane);
            } else if (pool != null) {
                ownerPool.put(n, pool);
            }
        }
        Map<DiagramNode, DiagramNode> lanePool = new IdentityHashMap<>();
        for (DiagramNode lane : lanes) {
            Point2D lc = center(old.getOrDefault(lane, lane.getPosition()), lane.getSize());
            DiagramNode parent = null;
            for (DiagramNode p : pools) {
                Point2D pp = old.getOrDefault(p, p.getPosition());
                if (lc.getX() >= pp.getX() && lc.getX() <= pp.getX() + p.getSize().getX()
                        && lc.getY() >= pp.getY() && lc.getY() <= pp.getY() + p.getSize().getY()) {
                    parent = p;
                    break;
                }
            }
            if (parent == null && !pools.isEmpty()) {
                if (pools.size() == 1) {
                    parent = pools.get(0);
                } else {
                    double best = Double.MAX_VALUE;
                    for (DiagramNode p : pools) {
                        double d = lc.distance(center(old.getOrDefault(p, p.getPosition()), p.getSize()));
                        if (d < best) {
                            best = d;
                            parent = p;
                        }
                    }
                }
            }
            lanePool.put(lane, parent);
        }
        // ранги и ширины колонок для потока слева направо
        Map<DiagramNode, Integer> rank = computeRanks(graph, old);
        int minRank = Integer.MAX_VALUE, maxRank = 0;
        for (int r : rank.values()) {
            minRank = Math.min(minRank, r);
            maxRank = Math.max(maxRank, r);
        }
        if (minRank == Integer.MAX_VALUE) {
            minRank = 0;
        }
        int layersCount = Math.max(1, maxRank - minRank + 1);
        double[] colW = new double[layersCount];
        for (DiagramNode n : graph.activeNodes()) {
            int r = Math.max(0, Math.min(layersCount - 1, rank.getOrDefault(n, 0) - minRank));
            colW[r] = Math.max(colW[r], n.getSize().getX());
        }
        double[] colX = new double[layersCount];
        double cursor = 0;
        for (int r = 0; r < layersCount; r++) {
            colX[r] = cursor;
            cursor += colW[r] + gap;
        }
        double contentWidth = Math.max(300, cursor - gap);
        if (grid > 1) {
            contentWidth = quantizeUp(contentWidth, grid);
        }
        double yCursor = margin;
        double poolHeader = 40;
        if (grid > 1) {
            poolHeader = quantizeUp(poolHeader, grid);
        }
        // пулы с дорожками и непосредственным содержимым
        for (DiagramNode pool : pools) {
            List<DiagramNode> poolLanes = new ArrayList<>();
            for (DiagramNode lane : lanes) {
                if (lanePool.get(lane) == pool) {
                    poolLanes.add(lane);
                }
            }
            double poolX = margin;
            double poolTop = yCursor;
            double innerX = poolX + 16;
            double y = poolTop + poolHeader;
            for (DiagramNode lane : poolLanes) {
                List<DiagramNode> inside = new ArrayList<>();
                for (Map.Entry<DiagramNode, DiagramNode> en : ownerLane.entrySet()) {
                    if (en.getValue() == lane) {
                        inside.add(en.getKey());
                    }
                }
                double contentTop = y + lanePad;
                placeBpmnLaneContent(inside, rank, minRank, colX, colW, innerX, contentTop, gap, grid);
                double bottom = contentTop + 60;
                for (DiagramNode n : inside) {
                    bottom = Math.max(bottom, n.getPosition().getY() + n.getSize().getY());
                }
                double laneH = bottom + lanePad - y;
                lane.setPosition(new Point2D(snap(innerX, grid), snap(y, grid)));
                lane.setSize(new Point2D(contentWidth, snap(laneH, grid)));
                y += laneH;
            }
            List<DiagramNode> direct = new ArrayList<>();
            for (Map.Entry<DiagramNode, DiagramNode> en : ownerPool.entrySet()) {
                if (en.getValue() == pool) {
                    direct.add(en.getKey());
                }
            }
            if (!direct.isEmpty()) {
                double contentTop = y + lanePad;
                placeBpmnLaneContent(direct, rank, minRank, colX, colW, innerX, contentTop, gap, grid);
                double bottom = contentTop + 60;
                for (DiagramNode n : direct) {
                    bottom = Math.max(bottom, n.getPosition().getY() + n.getSize().getY());
                }
                y = bottom + lanePad;
            }
            if (poolLanes.isEmpty() && direct.isEmpty()) {
                y = poolTop + poolHeader + 120;
            }
            double poolH = Math.max(140, y - poolTop);
            if (grid > 1) {
                poolH = quantizeUp(poolH, grid);
            }
            pool.setPosition(new Point2D(snap(poolX, grid), snap(poolTop, grid)));
            pool.setSize(new Point2D(snap(contentWidth + 32, grid), poolH));
            yCursor = poolTop + poolH + gap;
        }
        // дорожки без пула
        for (DiagramNode lane : lanes) {
            if (lanePool.get(lane) != null) {
                continue;
            }
            List<DiagramNode> inside = new ArrayList<>();
            for (Map.Entry<DiagramNode, DiagramNode> en : ownerLane.entrySet()) {
                if (en.getValue() == lane) {
                    inside.add(en.getKey());
                }
            }
            double contentTop = yCursor + lanePad;
            placeBpmnLaneContent(inside, rank, minRank, colX, colW, margin, contentTop, gap, grid);
            double bottom = contentTop + 60;
            for (DiagramNode n : inside) {
                bottom = Math.max(bottom, n.getPosition().getY() + n.getSize().getY());
            }
            double laneH = bottom + lanePad - yCursor;
            lane.setPosition(new Point2D(snap(margin, grid), snap(yCursor, grid)));
            lane.setSize(new Point2D(snap(contentWidth, grid), snap(laneH, grid)));
            yCursor += laneH + gap;
        }
        // узлы вне контейнеров
        List<DiagramNode> loose = new ArrayList<>();
        for (DiagramNode n : graph.activeNodes()) {
            if (!ownerLane.containsKey(n) && !ownerPool.containsKey(n)) {
                loose.add(n);
            }
        }
        if (!loose.isEmpty()) {
            placeBpmnLaneContent(loose, rank, minRank, colX, colW, margin, yCursor + lanePad, gap, grid);
        }
        return true;
    }

    private static void placeBpmnLaneContent(List<DiagramNode> nodes, Map<DiagramNode, Integer> rank,
                                             int minRank, double[] colX, double[] colW,
                                             double baseX, double topY, double gap, double grid) {
        Map<Integer, List<DiagramNode>> byRank = new LinkedHashMap<>();
        for (DiagramNode n : nodes) {
            int r = Math.max(0, Math.min(colX.length - 1,
                    rank.getOrDefault(n, 0) - (minRank == Integer.MAX_VALUE ? 0 : minRank)));
            byRank.computeIfAbsent(r, k -> new ArrayList<>()).add(n);
        }
        for (Map.Entry<Integer, List<DiagramNode>> en : byRank.entrySet()) {
            int r = en.getKey();
            double y = topY;
            for (DiagramNode n : en.getValue()) {
                double x = baseX + colX[r] + (colW[r] - n.getSize().getX()) / 2;
                n.setPosition(new Point2D(snap(x, grid), snap(y, grid)));
                y += n.getSize().getY() + gap;
            }
        }
    }

    // ------------------------------------------------------------------ вспомогательное

    private static Map<DiagramNode, Point2D> snapshotPositions(List<DiagramNode> nodes) {
        Map<DiagramNode, Point2D> map = new IdentityHashMap<>();
        for (DiagramNode n : nodes) {
            map.put(n, n.getPosition());
        }
        return map;
    }

    /** Неактивные подписи/заметки переносятся вместе с ближайшим активным блоком, сохраняя смещение. */
    private static void relocateExcluded(LayoutGraph graph, List<DiagramNode> allNodes,
                                         Map<DiagramNode, Point2D> before) {
        List<DiagramNode> active = graph.activeNodes();
        if (active.isEmpty()) {
            return;
        }
        for (DiagramNode note : graph.excludedNodes()) {
            if (graph.profile.isContainer(graph.role(note))) {
                continue;
            }
            DiagramNode nearest = null;
            double best = Double.MAX_VALUE;
            Point2D oldPos = before.getOrDefault(note, note.getPosition());
            Point2D oldCenter = center(oldPos, note.getSize());
            for (DiagramNode n : active) {
                Point2D oldActive = before.getOrDefault(n, n.getPosition());
                double d = oldCenter.distance(center(oldActive, n.getSize()));
                if (d < best) {
                    best = d;
                    nearest = n;
                }
            }
            if (nearest != null) {
                Point2D oldActive = before.getOrDefault(nearest, nearest.getPosition());
                Point2D newActive = nearest.getPosition();
                double dx = newActive.getX() - oldActive.getX();
                double dy = newActive.getY() - oldActive.getY();
                note.setPosition(new Point2D(oldPos.getX() + dx, oldPos.getY() + dy));
            }
        }
    }

    private static Point2D center(DiagramNode n) {
        return center(n.getPosition(), n.getSize());
    }

    private static Point2D center(Point2D p, Point2D size) {
        return new Point2D(p.getX() + size.getX() / 2, p.getY() + size.getY() / 2);
    }
}
