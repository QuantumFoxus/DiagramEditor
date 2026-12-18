package qfox.diagrameditor.arrange;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import qfox.diagrameditor.elementShapes.ShapesFactory;
import qfox.diagrameditor.elements.DiagramConnector;
import qfox.diagrameditor.elements.DiagramNode;
import qfox.diagrameditor.elements.DiagramElement;

/**
 * Граф раскладки: активные блоки, ориентированные/неориентированные рёбра, роли и контейнеры.
 * Не включает рамки/пулы/дорожки как перемещаемые узлы и изолированные подписи.
 */
public final class LayoutGraph {

    public static final class Edge {
        public final DiagramConnector connector;
        public final DiagramNode from;
        public final DiagramNode to;
        public final boolean directed;

        Edge(DiagramConnector connector, DiagramNode from, DiagramNode to, boolean directed) {
            this.connector = connector;
            this.from = from;
            this.to = to;
            this.directed = directed;
        }
    }

    public final String kind;
    public final NotationProfile profile;
    private final List<DiagramNode> activeNodes = new ArrayList<>();
    private final List<DiagramNode> excludedNodes = new ArrayList<>();
    private final Map<DiagramNode, NotationProfile.Role> roles = new IdentityHashMap<>();
    private final List<Edge> edges = new ArrayList<>();
    private final Map<DiagramNode, List<Edge>> outgoing = new IdentityHashMap<>();
    private final Map<DiagramNode, List<Edge>> incoming = new IdentityHashMap<>();
    private final Map<DiagramNode, List<Edge>> incident = new IdentityHashMap<>();
    private final Map<DiagramNode, Integer> originalOrder = new IdentityHashMap<>();

    private LayoutGraph(String kind, NotationProfile profile) {
        this.kind = kind;
        this.profile = profile;
    }

    public static LayoutGraph build(String kind, List<DiagramNode> nodes, List<DiagramConnector> connectors) {
        NotationProfile profile = NotationProfile.of(kind);
        LayoutGraph graph = new LayoutGraph(kind, profile);
        int order = 0;
        for (DiagramNode node : nodes) {
            NotationProfile.Role role = profile.role(node);
            graph.roles.put(node, role);
            graph.originalOrder.put(node, order++);
            if (profile.isContainer(role)) {
                graph.excludedNodes.add(node);
            } else if (role == NotationProfile.Role.NOTE && !hasConnector(node, connectors)) {
                graph.excludedNodes.add(node);
            } else if (role == NotationProfile.Role.NOTE && hasConnector(node, connectors) && !kind.equals(DiagramKind.IDEF0)) {
                graph.excludedNodes.add(node);
            } else {
                graph.activeNodes.add(node);
                graph.outgoing.put(node, new ArrayList<>());
                graph.incoming.put(node, new ArrayList<>());
                graph.incident.put(node, new ArrayList<>());
            }
        }
        Set<DiagramNode> active = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
        active.addAll(graph.activeNodes);
        for (DiagramConnector c : connectors) {
            DiagramNode from = c.getFromElement() instanceof DiagramNode n ? n : null;
            DiagramNode to = c.getToElement() instanceof DiagramNode n ? n : null;
            if (from == null || to == null || !active.contains(from) || !active.contains(to) || from == to) {
                continue;
            }
            boolean directed = isDirected(c);
            Edge e = new Edge(c, from, to, directed);
            graph.edges.add(e);
            graph.outgoing.get(from).add(e);
            graph.incoming.get(to).add(e);
            graph.incident.get(from).add(e);
            graph.incident.get(to).add(e);
        }
        return graph;
    }

    private static boolean isDirected(DiagramConnector c) {
        qfox.diagrameditor.elementShapes.ConnectorStyle style = ShapesFactory.connectorStyle(c.getType());
        if (style == null) {
            return false;
        }
        return style.end() != qfox.diagrameditor.elementShapes.ArrowShape.HEAD_TYPES.NONE
                || style.start() != qfox.diagrameditor.elementShapes.ArrowShape.HEAD_TYPES.NONE;
    }

    private static boolean hasConnector(DiagramNode node, List<DiagramConnector> connectors) {
        for (DiagramConnector c : connectors) {
            if (c.getFromElement() == node || c.getToElement() == node) {
                return true;
            }
        }
        return false;
    }

    public List<DiagramNode> activeNodes() {
        return activeNodes;
    }

    public List<DiagramNode> excludedNodes() {
        return excludedNodes;
    }

    public List<Edge> edges() {
        return edges;
    }

    public NotationProfile.Role role(DiagramNode node) {
        return roles.getOrDefault(node, NotationProfile.Role.GENERIC);
    }

    public int originalOrder(DiagramNode node) {
        return originalOrder.getOrDefault(node, 0);
    }

    public List<Edge> outgoing(DiagramNode node) {
        return outgoing.getOrDefault(node, List.of());
    }

    public List<Edge> incoming(DiagramNode node) {
        return incoming.getOrDefault(node, List.of());
    }

    public List<Edge> incident(DiagramNode node) {
        return incident.getOrDefault(node, List.of());
    }

    public int degree(DiagramNode node) {
        return incident(node).size();
    }

    /** Связные компоненты по неориентированным рёбрам (изолированные узлы — отдельные компоненты). */
    public List<List<DiagramNode>> components() {
        Set<DiagramNode> seen = new LinkedHashSet<>();
        List<List<DiagramNode>> result = new ArrayList<>();
        for (DiagramNode start : activeNodes) {
            if (!seen.add(start)) {
                continue;
            }
            List<DiagramNode> comp = new ArrayList<>();
            ArrayDeque<DiagramNode> queue = new ArrayDeque<>();
            queue.add(start);
            while (!queue.isEmpty()) {
                DiagramNode v = queue.poll();
                comp.add(v);
                for (Edge e : incident(v)) {
                    DiagramNode other = e.from == v ? e.to : e.from;
                    if (seen.add(other)) {
                        queue.add(other);
                    }
                }
            }
            result.add(comp);
        }
        return result;
    }

    /** Является ли граф деревом (одна связная компонента без циклов; изолированные подписи не учитываются). */
    public boolean isTree() {
        List<DiagramNode> connected = new ArrayList<>();
        for (DiagramNode n : activeNodes) {
            if (degree(n) > 0) {
                connected.add(n);
            }
        }
        if (connected.size() < 2) {
            return false;
        }
        Set<DiagramNode> seen = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
        ArrayDeque<DiagramNode> queue = new ArrayDeque<>();
        queue.add(connected.get(0));
        seen.add(connected.get(0));
        int visited = 0;
        int edgeCount = 0;
        while (!queue.isEmpty()) {
            DiagramNode v = queue.poll();
            visited++;
            edgeCount += incident(v).size();
            for (Edge e : incident(v)) {
                DiagramNode other = e.from == v ? e.to : e.from;
                if (seen.add(other)) {
                    queue.add(other);
                }
            }
        }
        edgeCount /= 2;
        return visited == connected.size() && edgeCount == visited - 1;
    }

    /** Дерево с корнем: самый связанный/центральный узел, при равенстве — ближайший к исходному центру. */
    public DiagramNode treeRoot() {
        if (!isTree()) {
            return null;
        }
        List<DiagramNode> connected = new ArrayList<>();
        for (DiagramNode n : activeNodes) {
            if (degree(n) > 0) {
                connected.add(n);
            }
        }
        DiagramNode root = connected.get(0);
        int bestDeg = degree(root), bestIn = incoming(root).size();
        for (DiagramNode n : connected) {
            int deg = degree(n);
            int in = incoming(n).size();
            if (deg > bestDeg || (deg == bestDeg && in > bestIn)) {
                root = n;
                bestDeg = deg;
                bestIn = in;
            }
        }
        return root;
    }
}
