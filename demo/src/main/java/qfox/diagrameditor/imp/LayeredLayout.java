package qfox.diagrameditor.imp;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javafx.geometry.Point2D;

/**
 * Многослойная раскладка для схем без координат (Mermaid). Узлы распределяются по слоям вдоль потока:
 * узел стоит слоем ниже всех своих предшественников; внутри слоя порядок подбирается методом барицентра,
 * чтобы линии реже пересекались; группы узлов (subgraph) держатся вместе и обводятся рамкой.
 * Связи получают стороны узлов и точки излома: вперёд — через низ к верху следующего слоя,
 * возвратные и дальние — каналом сбоку от узлов. Раскладка всегда считается «сверху вниз»;
 * для схемы «слева направо» координаты транспонируются до и после.
 */
final class LayeredLayout {

    /** Ребро: номера узлов. */
    record Edge(int from, int to) {
    }

    static final double GAP_MAIN = 64;        // между слоями
    static final double GAP_CROSS = 40;       // между узлами одного слоя
    static final double MARGIN = 24;          // от края схемы до узлов
    static final double FRAME_PAD = 12;       // от узлов до рамки группы
    static final double FRAME_TITLE = 30;     // место под заголовок рамки

    private static final int SWEEPS = 4;
    private static final double CHANNEL = 16; // отступ канала от узла
    private static final List<String> DIAMONDS = List.of("Решение", "Condition", "Связь сущностей");

    private LayeredLayout() {
    }

    /** Группа узлов с рамкой. */
    private static final class Cluster {
        final String title;
        final List<Integer> members = new ArrayList<>();
        int min, max;
        double width;
        double x0 = Double.MAX_VALUE, x1 = -Double.MAX_VALUE;

        Cluster(String title) {
            this.title = title;
        }
    }

    /**
     * Раскладывает узлы, задаёт якоря и точки излома связей и возвращает рамки групп
     * (их нужно добавить в схему раньше узлов). groups — название группы для каждого узла или null.
     */
    static List<ImportNode> layout(List<ImportNode> nodes, List<int[]> edges, List<ImportLink> links,
                                   String[] groups, boolean topDown) {
        return layout(nodes, edges, links, groups, topDown, GAP_MAIN);
    }

    /**
     * Раскладывает узлы, задаёт якоря и точки излома связей и возвращает рамки групп
     * (их нужно добавить в схему раньше узлов). groups — название группы для каждого узла или null;
     * gapMain — промежуток между слоями вдоль потока.
     */
    static List<ImportNode> layout(List<ImportNode> nodes, List<int[]> edges, List<ImportLink> links,
                                   String[] groups, boolean topDown, double gapMain) {
        return layout(nodes, edges, links, groups, topDown, gapMain, null);
    }

    /**
     * Раскладывает узлы, задаёт якоря и точки излома связей и возвращает рамки групп
     * (их нужно добавить в схему раньше узлов). groups — название группы для каждого узла или null;
     * gapMain — промежуток между слоями вдоль потока; groupEdges — связи между группами целиком
     * (пары номеров групп в порядке их первого появления): группа-приёмник сдвигается на слой ниже
     * самой высокой группы-источника.
     */
    static List<ImportNode> layout(List<ImportNode> nodes, List<int[]> edges, List<ImportLink> links,
                                   String[] groups, boolean topDown, double gapMain, List<int[]> groupEdges) {
        ImportNode[] v = nodes.toArray(new ImportNode[0]);
        int n = v.length;
        if (n == 0) {
            return List.of();
        }
        boolean flip = !topDown;
        // сторона блока, на которую приходит много связей, удлиняется: наконечники не должны налезать друг на друга
        int[] degIn = new int[n], degOut = new int[n];
        double[] needStep = new double[n];
        for (int e = 0; e < edges.size(); e++) {
            int a = edges.get(e)[0], b = edges.get(e)[1];
            if (a == b) {
                continue;
            }
            degOut[a]++;
            degIn[b]++;
            String type = e < links.size() && links.get(e).type != null ? links.get(e).type : "";
            double step = type.startsWith("Воронья") ? 18 : 13;
            needStep[a] = Math.max(needStep[a], step);
            needStep[b] = Math.max(needStep[b], step);
        }
        for (int i = 0; i < n; i++) {
            int k = Math.max(degIn[i], degOut[i]);
            if (k <= 1 || needStep[i] <= 0) {
                continue;
            }
            double need = Math.ceil((k - 1) * needStep[i] / 0.7) + 12;
            if (flip) {
                v[i].h = Math.max(v[i].h, need);
            } else {
                v[i].w = Math.max(v[i].w, need);
            }
        }
        if (flip) {
            for (ImportNode node : v) {
                transpose(node);
            }
        }
        int[] rank = ranks(n, edges);
        int depth = 0;
        for (int r : rank) {
            depth = Math.max(depth, r + 1);
        }

        // группы и смежность; в схеме «слева направо» заголовок рамки занимает полосу слева от её узлов
        double lead = flip ? FRAME_TITLE : 0;
        List<Cluster> clusters = new ArrayList<>();
        Map<String, Cluster> byTitle = new HashMap<>();
        int[] group = new int[n];
        Arrays.fill(group, -1);
        for (int i = 0; i < n; i++) {
            if (groups == null || groups[i] == null) {
                continue;
            }
            Cluster c = byTitle.get(groups[i]);
            if (c == null) {
                c = new Cluster(groups[i]);
                byTitle.put(groups[i], c);
                clusters.add(c);
            }
            c.members.add(i);
            group[i] = clusters.size() - 1;
        }
        // связи между группами целиком сдвигают группу-приёмник ниже самой высокой группы-источника;
        // если группы связаны по кругу (дорожки деятельности, где действия возвращаются в прежнюю
        // группу), сдвигать их нельзя: сдвиги копились бы и раздували схему, поэтому рамки просто
        // охватывают свои слои
        if (groupEdges != null && !groupEdges.isEmpty() && !clusters.isEmpty()
                && !cyclicGroups(groupEdges, clusters.size())) {
            int k = clusters.size();
            int[] low = new int[k], high = new int[k];
            for (int c = 0; c < k; c++) {
                low[c] = Integer.MAX_VALUE;
                for (int i : clusters.get(c).members) {
                    low[c] = Math.min(low[c], rank[i]);
                    high[c] = Math.max(high[c], rank[i]);
                }
            }
            int[] shift = new int[k];
            for (int iteration = 0; iteration <= k; iteration++) {
                boolean changed = false;
                for (int[] ge : groupEdges) {
                    if (ge[0] >= 0 && ge[1] >= 0 && ge[0] < k && ge[1] < k && ge[0] != ge[1]) {
                        // группа-приёмник начинается на слой ниже самой низкой группы-источника
                        int want = Math.max(0, shift[ge[0]] + high[ge[0]] + 1 - low[ge[1]]);
                        if (shift[ge[1]] < want) {
                            shift[ge[1]] = want;
                            changed = true;
                        }
                    }
                }
                if (!changed) {
                    break;
                }
            }
            for (int i = 0; i < n; i++) {
                if (group[i] >= 0) {
                    rank[i] += shift[group[i]];
                }
            }
            depth = 0;
            for (int r : rank) {
                depth = Math.max(depth, r + 1);
            }
        }
        List<List<Integer>> nbrs = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            nbrs.add(new ArrayList<>());
        }
        for (int[] e : edges) {
            if (e[0] != e[1]) {
                nbrs.get(e[0]).add(e[1]);
                nbrs.get(e[1]).add(e[0]);
            }
        }
        for (Cluster c : clusters) {
            c.min = Integer.MAX_VALUE;
            for (int i : c.members) {
                c.min = Math.min(c.min, rank[i]);
                c.max = Math.max(c.max, rank[i]);
            }
            // ширина рамки — по самому широкому слою группы
            for (int r = c.min; r <= c.max; r++) {
                double w = -GAP_CROSS;
                for (int i : c.members) {
                    if (rank[i] == r) {
                        w += v[i].w + GAP_CROSS;
                    }
                }
                c.width = Math.max(c.width, w + 2 * FRAME_PAD + lead);
            }
        }

        // элементы слоя: узел — его номер, группа — минус единица минус номер группы
        List<List<Integer>> layers = new ArrayList<>();
        List<List<Integer>> nodeLayers = new ArrayList<>();
        for (int r = 0; r < depth; r++) {
            List<Integer> items = new ArrayList<>();
            List<Integer> nodesHere = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                if (rank[i] != r) {
                    continue;
                }
                nodesHere.add(i);
                if (group[i] < 0) {                // узлы группы размещает сама группа
                    items.add(i);
                }
            }
            for (Cluster c : clusters) {
                if (c.min <= r && r <= c.max) {
                    items.add(-1 - clusters.indexOf(c));
                }
            }
            double[] key = new double[items.size()];
            for (int k = 0; k < items.size(); k++) {
                key[k] = initialKey(items.get(k), clusters);
            }
            sortItems(items, key);
            layers.add(items);
            nodeLayers.add(nodesHere);
        }

        // центры: несколько проходов сверху вниз и снизу вверх
        double[] xc = new double[n], cc = new double[clusters.size()];
        double[][] state = {xc, cc};
        for (int r = 0; r < depth; r++) {
            store(place(layers.get(r), state, v, clusters), layers.get(r), state, clusters, null);
        }
        for (int sweep = 0; sweep < SWEEPS; sweep++) {
            double[] sum = new double[clusters.size()], count = new double[clusters.size()];
            for (int s = 0; s < depth; s++) {
                int r = sweep % 2 == 0 ? s : depth - 1 - s;
                List<Integer> items = layers.get(r);
                double[] key = new double[items.size()];
                for (int k = 0; k < items.size(); k++) {
                    int item = items.get(k);
                    if (item >= 0) {
                        double sumKeys = 0;
                        for (int j : nbrs.get(item)) {
                            sumKeys += group[j] >= 0 ? cc[group[j]] : xc[j];
                        }
                        key[k] = nbrs.get(item).isEmpty() ? xc[item] : sumKeys / nbrs.get(item).size();
                    } else {
                        key[k] = cc[-1 - item];
                    }
                }
                sortItems(items, key);
                store(place(items, state, v, clusters), items, state, clusters, new double[][]{sum, count});
            }
            for (int c = 0; c < clusters.size(); c++) {
                if (count[c] > 0) {
                    cc[c] = sum[c] / count[c];
                }
            }
        }
        // узел, оттеснённый соседями по слою, возвращается к своим связям, пока место свободно
        for (int pass = 0; pass < 3; pass++) {
            for (int s = 0; s < depth; s++) {
                relax(layers.get(pass % 2 == 0 ? s : depth - 1 - s), nbrs, group, state, v, clusters);
            }
        }

        // толщина слоёв и координаты
        double[] thick = new double[depth], top = new double[depth];
        for (int r = 0; r < depth; r++) {
            for (int item : layers.get(r)) {
                thick[r] = Math.max(thick[r], mainSize(item, r, v, clusters, rank));
            }
            top[r] = r == 0 ? MARGIN : top[r - 1] + thick[r - 1] + gapMain;
        }
        for (int r = 0; r < depth; r++) {
            List<Integer> items = layers.get(r);
            for (int k = 0; k < items.size(); k++) {
                int item = items.get(k);
                double y = top[r] + (thick[r] - mainSize(item, r, v, clusters, rank)) / 2;
                double pos = center(item, state);
                if (item >= 0) {
                    v[item].x = pos - v[item].w / 2;
                    v[item].y = y;
                } else {
                    Cluster c = clusters.get(-1 - item);
                    List<Integer> here = new ArrayList<>();
                    for (int i : c.members) {
                        if (rank[i] == r) {
                            here.add(i);
                        }
                    }
                    here.sort(Comparator.comparingDouble(i -> xc[i]));
                    double x = pos - c.width / 2 + lead + FRAME_PAD + (packedFree(here, v, c.width - 2 * FRAME_PAD - lead)) / 2;
                    for (int i : here) {
                        v[i].x = x;
                        v[i].y = top[r] + (thick[r] - v[i].h) / 2;
                        x += v[i].w + GAP_CROSS;
                    }
                    c.x0 = Math.min(c.x0, pos - c.width / 2);
                    c.x1 = Math.max(c.x1, pos + c.width / 2);
                }
            }
        }

        List<ImportNode> frames = new ArrayList<>();
        for (Cluster c : clusters) {
            double y0 = top[c.min] - (flip ? FRAME_PAD : FRAME_TITLE);
            double y1 = top[c.max] + thick[c.max] + FRAME_PAD;
            ImportNode frame = new ImportNode(null, "Рамка", c.x0, y0, c.x1 - c.x0, y1 - y0);
            frame.texts = new String[]{c.title};
            frame.fit = false;
            frames.add(frame);
        }

        route(v, edges, links, rank, top, thick, nodeLayers, frames);

        if (flip) {
            for (ImportNode node : v) {
                transpose(node);
            }
            for (ImportNode frame : frames) {
                transpose(frame);
            }
            for (ImportLink link : links) {
                link.fromAnchor = turn(link.fromAnchor);
                link.toAnchor = turn(link.toAnchor);
                link.points.replaceAll(LayeredLayout::turn);
            }
        }
        // схема начинается у края холста, а не у произвольной отрицательной координаты
        double minX = Double.MAX_VALUE, minY = Double.MAX_VALUE;
        for (ImportNode node : v) {
            minX = Math.min(minX, node.x);
            minY = Math.min(minY, node.y);
        }
        for (ImportNode frame : frames) {
            minX = Math.min(minX, frame.x);
            minY = Math.min(minY, frame.y);
        }
        for (ImportLink link : links) {
            for (Point2D p : link.points) {
                minX = Math.min(minX, p.getX());
                minY = Math.min(minY, p.getY());
            }
        }
        double dx = Math.round(MARGIN - minX), dy = Math.round(MARGIN - minY);
        for (ImportNode node : v) {
            node.x = Math.round((node.x + dx) * 2) / 2.0;
            node.y = Math.round((node.y + dy) * 2) / 2.0;
        }
        for (ImportNode frame : frames) {
            frame.x = Math.round((frame.x + dx) * 2) / 2.0;
            frame.y = Math.round((frame.y + dy) * 2) / 2.0;
        }
        for (ImportLink link : links) {
            link.points.replaceAll(p -> new Point2D(Math.round((p.getX() + dx) * 2) / 2.0, Math.round((p.getY() + dy) * 2) / 2.0));
        }
        return frames;
    }

    /** Есть ли цикл в графе связей между группами (номера групп — вершины). */
    private static boolean cyclicGroups(List<int[]> groupEdges, int k) {
        int[] indeg = new int[k];
        boolean[][] edge = new boolean[k][k];
        for (int[] ge : groupEdges) {
            if (ge[0] >= 0 && ge[1] >= 0 && ge[0] < k && ge[1] < k && ge[0] != ge[1] && !edge[ge[0]][ge[1]]) {
                edge[ge[0]][ge[1]] = true;
                indeg[ge[1]]++;
            }
        }
        Deque<Integer> queue = new ArrayDeque<>();
        for (int c = 0; c < k; c++) {
            if (indeg[c] == 0) {
                queue.add(c);
            }
        }
        int seen = 0;
        while (!queue.isEmpty()) {
            int c = queue.poll();
            seen++;
            for (int d = 0; d < k; d++) {
                if (edge[c][d] && --indeg[d] == 0) {
                    queue.add(d);
                }
            }
        }
        return seen < k;
    }

    // ------------------------------------------------------------------ слои и порядок

    /** Номер слоя каждого узла: на единицу больше, чем у самого дальнего предшественника; циклы разрываются. */
    private static int[] ranks(int n, List<int[]> edges) {
        int[] deg = new int[n];
        for (int[] e : edges) {
            deg[e[0]]++;
        }
        int[][] adj = new int[n][];
        for (int i = 0; i < n; i++) {
            adj[i] = new int[2 * deg[i]];
            deg[i] = 0;
        }
        for (int e = 0; e < edges.size(); e++) {
            int[] edge = edges.get(e);
            adj[edge[0]][2 * deg[edge[0]]] = e;
            adj[edge[0]][2 * deg[edge[0]] + 1] = edge[1];
            deg[edge[0]]++;
        }
        boolean[] removed = new boolean[edges.size()];
        int[] state = new int[n], order = new int[n], stack = new int[n], ptr = new int[n];
        int count = 0;
        for (int s = 0; s < n; s++) {
            if (state[s] != 0) {
                continue;
            }
            int top = 0;
            stack[0] = s;
            state[s] = 1;
            ptr[top] = 0;
            while (top >= 0) {
                int u = stack[top];
                if (ptr[top] < adj[u].length / 2) {
                    int e = adj[u][2 * ptr[top]], w = adj[u][2 * ptr[top] + 1];
                    ptr[top]++;
                    if (state[w] == 1) {
                        removed[e] = true;          // ребро в вершину, из которой пришли: цикл разрывается здесь
                    } else if (state[w] == 0) {
                        state[w] = 1;
                        top++;
                        stack[top] = w;
                        ptr[top] = 0;
                    }
                } else {
                    state[u] = 2;
                    order[count++] = u;
                    top--;
                }
            }
        }
        int[] rank = new int[n];
        for (int i = count - 1; i >= 0; i--) {       // обратный порядок завершения — топологический
            int u = order[i];
            for (int k = 0; k < adj[u].length / 2; k++) {
                if (!removed[adj[u][2 * k]]) {
                    rank[adj[u][2 * k + 1]] = Math.max(rank[adj[u][2 * k + 1]], rank[u] + 1);
                }
            }
        }
        return rank;
    }

    private static double initialKey(int item, List<Cluster> clusters) {
        if (item >= 0) {
            return item;
        }
        return clusters.get(-1 - item).members.get(0) - 0.5;
    }

    private static double width(int item, ImportNode[] v, List<Cluster> clusters) {
        return item >= 0 ? v[item].w : clusters.get(-1 - item).width;
    }

    /** Размер узла вдоль потока; для группы — самый высокий её узел в этом слое. */
    private static double mainSize(int item, int r, ImportNode[] v, List<Cluster> clusters, int[] rank) {
        if (item >= 0) {
            return v[item].h;
        }
        double h = 0;
        for (int i : clusters.get(-1 - item).members) {
            if (rank[i] == r) {
                h = Math.max(h, v[i].h);
            }
        }
        return h;
    }

    private static double packed(List<Integer> nodes, ImportNode[] v) {
        double w = -GAP_CROSS;
        for (int i : nodes) {
            w += v[i].w + GAP_CROSS;
        }
        return Math.max(0, w);
    }

    /** Свободное место в полосе группы сверх занятого её узлами — чтобы узкие слои стояли по центру. */
    private static double packedFree(List<Integer> nodes, ImportNode[] v, double slot) {
        return Math.max(0, slot - packed(nodes, v));
    }

    /** Сортирует элементы слоя по ключу, сохраняя порядок при равных ключах. */
    private static void sortItems(List<Integer> items, double[] key) {
        Integer[] order = new Integer[items.size()];
        for (int k = 0; k < order.length; k++) {
            order[k] = k;
        }
        Arrays.sort(order, Comparator.<Integer>comparingDouble(k -> key[k]).thenComparingInt(k -> k));
        List<Integer> copy = new ArrayList<>(items);
        for (int k = 0; k < order.length; k++) {
            items.set(k, copy.get(order[k]));
        }
    }

    /**
     * Ставит элементы слоя по их ключам и разводит пересечения: каждый элемент не ближе зазора
     * к предыдущему; затем весь слой сдвигается так, чтобы типичное смещение от ключа было нулевым.
     */
    private static double[] place(List<Integer> items, double[][] state, ImportNode[] v, List<Cluster> clusters) {
        int m = items.size();
        if (m == 0) {
            return new double[0];
        }
        double[] pos = resolve(items, null, state, v, clusters, 0);
        if (m > 1) {
            double[] delta = new double[m];
            for (int k = 0; k < m; k++) {
                delta[k] = pos[k] - center(items.get(k), state);
            }
            Arrays.sort(delta);
            double median = delta[m / 2];
            if (Math.abs(median) > 1) {
                pos = resolve(items, pos, state, v, clusters, -median);
            }
        }
        return pos;
    }

    /**
     * Расставляет элементы слоя слева направо: каждый стремится к опорному положению (ключу), но стоит
     * не ближе зазора к предыдущему; base — прежние положения, которые нужно сдвинуть на shift.
     */
    private static double[] resolve(List<Integer> items, double[] base, double[][] state, ImportNode[] v,
                                    List<Cluster> clusters, double shift) {
        int m = items.size();
        double[] pos = new double[m];
        double right = Double.NEGATIVE_INFINITY;
        for (int k = 0; k < m; k++) {
            double half = width(items.get(k), v, clusters) / 2;
            double want = base == null ? center(items.get(k), state) : base[k] + shift;
            pos[k] = k == 0 ? want : Math.max(want, right + GAP_CROSS + half);
            right = pos[k] + half;
        }
        return pos;
    }

    /**
     * Подтягивает узлы слоя к среднему положению их соседей — но только в пределах свободного места
     * между соседями по слою: порядок и зазоры не меняются.
     */
    private static void relax(List<Integer> items, List<List<Integer>> nbrs, int[] group, double[][] state,
                              ImportNode[] v, List<Cluster> clusters) {
        int m = items.size();
        double[] pos = new double[m];
        for (int k = 0; k < m; k++) {
            pos[k] = center(items.get(k), state);
        }
        for (int k = 0; k < m; k++) {
            int item = items.get(k);
            if (item < 0 || nbrs.get(item).isEmpty()) {
                continue;                          // группы и одиночные узлы остаются на месте
            }
            double mean = 0;
            for (int j : nbrs.get(item)) {
                mean += group[j] >= 0 ? state[1][group[j]] : state[0][j];
            }
            mean /= nbrs.get(item).size();
            double half = width(item, v, clusters) / 2;
            double least = k == 0 ? Double.NEGATIVE_INFINITY
                    : pos[k - 1] + width(items.get(k - 1), v, clusters) / 2 + GAP_CROSS + half;
            double most = k == m - 1 ? Double.POSITIVE_INFINITY
                    : pos[k + 1] - width(items.get(k + 1), v, clusters) / 2 - GAP_CROSS - half;
            if (least <= most) {
                pos[k] = Math.max(least, Math.min(most, mean));
                state[0][item] = pos[k];
            }
        }
    }

    private static double center(int item, double[][] state) {
        return item >= 0 ? state[0][item] : state[1][-1 - item];
    }

    /** Запоминает вычисленные центры; для группы накапливает их, чтобы потом взять среднее по всем слоям. */
    private static void store(double[] pos, List<Integer> items, double[][] state, List<Cluster> clusters, double[][] acc) {
        for (int k = 0; k < items.size(); k++) {
            int item = items.get(k);
            if (item >= 0) {
                state[0][item] = pos[k];
            } else if (acc == null) {
                state[1][-1 - item] = pos[k];
            } else {
                acc[0][-1 - item] += pos[k];
                acc[1][-1 - item]++;
            }
        }
    }

    // ------------------------------------------------------------------ связи

    private static void route(ImportNode[] v, List<int[]> edges, List<ImportLink> links, int[] rank,
                              double[] top, double[] thick, List<List<Integer>> nodeLayers, List<ImportNode> frames) {
        int n = v.length, m = edges.size();
        if (m == 0) {
            return;
        }
        List<List<Integer>> out = new ArrayList<>(), in = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            out.add(new ArrayList<>());
            in.add(new ArrayList<>());
        }
        List<Integer> forward = new ArrayList<>(), same = new ArrayList<>(), around = new ArrayList<>(), loops = new ArrayList<>();
        for (int e = 0; e < m; e++) {
            int a = edges.get(e)[0], b = edges.get(e)[1];
            out.get(a).add(e);
            in.get(b).add(e);
            int d = rank[b] - rank[a];
            if (a == b) {
                loops.add(e);
            } else if (d == 1) {
                forward.add(e);
            } else if (d == 0) {
                same.add(e);
            } else {
                around.add(e);          // возвратная или дальняя: идёт каналом сбоку от узлов
            }
        }
        Point2D[] fa = new Point2D[m], ta = new Point2D[m];

        // вперёд: низ узла — верх следующего слоя; у ромба выходы расходятся по нижним рёбрам
        for (int a = 0; a < n; a++) {
            List<Integer> es = filter(out.get(a), forward);
            es.sort(Comparator.comparingDouble(e -> v[edges.get(e)[1]].cx()));
            for (int k = 0; k < es.size(); k++) {
                int b = edges.get(es.get(k))[1];
                fa[es.get(k)] = diamond(v[a]) ? lower(spreadGroup(es, k, e -> v[edges.get(e)[1]].cx(), v[a].cx())) : new Point2D(spread(k, es.size()), 1);
            }
            List<Integer> eb = filter(in.get(a), forward);
            eb.sort(Comparator.comparingDouble(e -> v[edges.get(e)[0]].cx()));
            for (int k = 0; k < eb.size(); k++) {
                int from = edges.get(eb.get(k))[0];
                ta[eb.get(k)] = diamond(v[a]) ? upper(spreadGroup(eb, k, e -> v[edges.get(e)[0]].cx(), v[a].cx())) : new Point2D(spread(k, eb.size()), 0);
            }
        }

        // возвратные и дальние: выходят сбоку, идут каналом слева или справа от узлов
        // и входят в цель сверху через горизонтальную полку над её слоем
        boolean[] leftSide = new boolean[m];
        double[] channelX = new double[m], shelfY = new double[m];
        List<double[]> channels = new ArrayList<>();    // занятые каналы: [сторона, x, y0, y1]
        List<double[]> shelves = new ArrayList<>();     // занятые полки: [слой, уровень, lo, hi]
        for (int e : around) {
            int a = edges.get(e)[0], b = edges.get(e)[1];
            ImportNode src = v[a];
            int rb = rank[b];
            double topShelf = top[rb] - 32;
            double y0 = Math.min(topShelf, src.y), y1 = Math.max(topShelf, src.bottom());
            double[] lx = {0}, rx = {0};
            double cl = channelCost(true, src, y0, y1, channels, v, a, b, frames, n, lx);
            double cr = channelCost(false, src, y0, y1, channels, v, a, b, frames, n, rx);
            boolean left = cl < cr - 0.5 || (Math.abs(cl - cr) <= 0.5 && v[b].cx() < v[a].cx());
            leftSide[e] = left;
            double x = left ? lx[0] : rx[0];
            channels.add(new double[]{left ? 1 : 0, x, y0, y1});
            channelX[e] = x;
            // полка над слоем цели: ближайший свободный уровень, не ниже чем 32 px над верхом слоя
            double prevBottom = rb == 0 ? -1e9 : top[rb - 1] + thick[rb - 1];
            int levels = Math.max(1, Math.min(3, (int) ((top[rb] - prevBottom - 38) / 8) + 1));
            double tx = v[b].x + v[b].w / 2;
            double lo = Math.min(x, tx), hi = Math.max(x, tx);
            int level = -1;
            for (int l = 0; l < levels && level < 0; l++) {
                boolean busy = false;
                for (double[] rec : shelves) {
                    if ((int) rec[0] == rb && (int) rec[1] == l && rec[2] <= hi + 4 && rec[3] >= lo - 4) {
                        busy = true;
                        break;
                    }
                }
                if (!busy) {
                    level = l;
                }
            }
            if (level < 0) {
                level = levels - 1;
            }
            shelves.add(new double[]{rb, level, lo, hi});
            shelfY[e] = topShelf - 8 * level;
        }
        assignSideAnchors(around, edges, v, fa, leftSide);
        // входы возвратных связей в цель — сверху, вместе со входящими вперёд, по порядку подхода
        for (int a = 0; a < n; a++) {
            List<Integer> aroundIn = filter(in.get(a), around);
            if (aroundIn.isEmpty()) {
                continue;
            }
            List<Integer> all = new ArrayList<>(filter(in.get(a), forward));
            all.addAll(aroundIn);
            java.util.function.IntToDoubleFunction key = e -> around.contains(e) ? channelX[e] : port(v, edges.get(e)[0], fa[e]).getX();
            all.sort(Comparator.comparingDouble(key::applyAsDouble));
            for (int k = 0; k < all.size(); k++) {
                int e = all.get(k);
                ta[e] = diamond(v[a]) ? upper(spreadGroup(all, k, key, v[a].cx())) : new Point2D(spread(k, all.size()), 0);
            }
        }

        // ступенька в промежутке между слоями: пересекающиеся по x участки одного направления идут на разной высоте
        for (int r = 0; r < top.length; r++) {
            List<int[]> used = new ArrayList<>();      // [направление, lo, hi, цвет]
            List<Integer> es = new ArrayList<>();
            for (int e : forward) {
                if (rank[edges.get(e)[0]] == r && needsJog(v, edges, fa, ta, e)) {
                    es.add(e);
                }
            }
            es.sort(Comparator.comparingDouble(e -> Math.min(port(v, edges.get(e)[0], fa[e]).getX(), port(v, edges.get(e)[1], ta[e]).getX())));
            // полка не должна выходить за промежуток между слоями: 26, 36, 46 px от низа слоя при зазоре 64
            double gap = r + 1 < top.length ? top[r + 1] - (top[r] + thick[r]) : GAP_MAIN;
            int colors = Math.max(1, Math.min(3, (int) ((gap - 40) / 10) + 1));
            for (int e : es) {
                Point2D s = port(v, edges.get(e)[0], fa[e]), t = port(v, edges.get(e)[1], ta[e]);
                double lo = Math.min(s.getX(), t.getX()), hi = Math.max(s.getX(), t.getX());
                int dir = t.getX() >= s.getX() ? 1 : 0, color = 0;
                for (int[] rec : used) {
                    if (rec[0] == dir && rec[1] <= hi + 4 && rec[2] >= lo - 4) {
                        color = Math.max(color, rec[3] + 1);
                    }
                }
                color = color % colors;
                used.add(new int[]{dir, (int) Math.round(lo), (int) Math.round(hi), color});
                double y = top[r] + thick[r] + 26 + 10 * color;
                links.get(e).points.addAll(List.of(new Point2D(s.getX(), y), new Point2D(t.getX(), y)));
            }
        }

        // в одном слое: соседние соединяются напрямую, остальные — объездом снизу
        for (int e : same) {
            int a = edges.get(e)[0], b = edges.get(e)[1];
            boolean direct = Math.abs(nodeLayers.get(rank[a]).indexOf((Integer) a) - nodeLayers.get(rank[a]).indexOf((Integer) b)) == 1
                    && Math.abs(v[a].cx() - v[b].cx()) > 1;
            if (direct) {
                double t = v[b].cx() > v[a].cx() ? 0.38 : 0.62;
                fa[e] = new Point2D(v[b].cx() > v[a].cx() ? 1 : 0, t);
                ta[e] = new Point2D(v[b].cx() > v[a].cx() ? 0 : 1, t);
            } else {
                fa[e] = new Point2D(0.5, 1);
                ta[e] = new Point2D(0.5, 1);
                double y = top[rank[a]] + thick[rank[a]] + 14;
                links.get(e).points.addAll(List.of(new Point2D(v[a].cx(), y), new Point2D(v[b].cx(), y)));
            }
        }

        // точки возвратных и дальних связей: выход сбоку → канал → полка над целью → вход сверху
        for (int e : around) {
            int a = edges.get(e)[0], b = edges.get(e)[1];
            Point2D s = port(v, a, fa[e]), t = port(v, b, ta[e]);
            links.get(e).points.addAll(List.of(new Point2D(channelX[e], s.getY()),
                    new Point2D(channelX[e], shelfY[e]), new Point2D(t.getX(), shelfY[e])));
        }

        // сама себе
        for (int e : loops) {
            ImportNode a = v[edges.get(e)[0]];
            fa[e] = new Point2D(1, 0.3);
            ta[e] = new Point2D(1, 0.7);
            double x = a.right() + 28;
            links.get(e).points.addAll(List.of(new Point2D(x, a.cy() - 0.2 * a.h), new Point2D(x, a.cy() + 0.2 * a.h)));
        }

        for (int e = 0; e < m; e++) {
            links.get(e).fromAnchor = fa[e];
            links.get(e).toAnchor = ta[e];
        }
    }

    /** Проходит ли горизонтальный участок от x = nodeX до x = x канала сквозь узел o. */
    private static boolean crosses(ImportNode o, double y, double nodeX, double x) {
        double lo = Math.min(nodeX, x) + 1, hi = Math.max(nodeX, x) - 1;
        return o.y - 3 <= y && y <= o.bottom() + 3 && o.x < hi && o.right() > lo;
    }

    /** Якоря выхода на боковых сторонах узлов: связи одной стороны разносятся по высоте соседнего конца. */
    private static void assignSideAnchors(List<Integer> around, List<int[]> edges, ImportNode[] v, Point2D[] fa, boolean[] leftSide) {
        for (int node = 0; node < v.length; node++) {
            for (boolean left : new boolean[]{true, false}) {
                List<int[]> ends = new ArrayList<>();        // [связь, y другого конца]
                for (int e : around) {
                    if (leftSide[e] != left) {
                        continue;
                    }
                    int a = edges.get(e)[0], b = edges.get(e)[1];
                    if (a == node) {
                        ends.add(new int[]{e, (int) Math.round(v[b].cy())});
                    }
                }
                ends.sort(Comparator.comparingInt(rec -> rec[1]));
                for (int k = 0; k < ends.size(); k++) {
                    double t = diamond(v[node]) && ends.size() > 1 ? 0.2 + 0.6 * k / (ends.size() - 1) : spread(k, ends.size());
                    fa[ends.get(k)[0]] = diamond(v[node]) ? new Point2D(left ? 0 : 1, 0.5) : new Point2D(left ? 0 : 1, t);
                }
            }
        }
    }

    /** Стоимость канала сбоку: пересечения соседних блоков на выходе (штраф), затем длина выхода; x[0] — координата канала. */
    private static double channelCost(boolean left, ImportNode src, double y0, double y1, List<double[]> channels,
                                      ImportNode[] v, int a, int b, List<ImportNode> frames, int n, double[] x) {
        double exit = left ? src.x : src.right(), cy = src.cy();
        double cx = channelX(exit, cy, y0, y1, left, channels, v, a, b, frames);
        x[0] = cx;
        int crossings = 0;
        for (int i = 0; i < n; i++) {
            ImportNode o = v[i];
            if (o == v[a] || o == v[b]) {
                continue;
            }
            if (crosses(o, cy, exit, cx)) {
                crossings++;
            }
        }
        return crossings * 10000 + Math.abs(cx - exit);
    }

    /** Координата канала сбоку от всех узлов на участке [y0, y1], с разводкой от уже занятых каналов. */
    private static double channelX(double exit, double cy, double y0, double y1, boolean left, List<double[]> channels,
                                   ImportNode[] v, int a, int b, List<ImportNode> frames) {
        double sign = left ? -1 : 1;
        double best = Double.NaN, bestScore = Double.MAX_VALUE;
        for (int k = 0; k < 70; k++) {
            double d = 4 + 4 * k;
            double cand = exit + sign * d;
            double x = clearX(v, v[a], v[b], cand, y0, y1, left, frames);
            if (Math.abs(x - cand) > 0.01) {
                continue;               // место занято блоком
            }
            boolean busy = false;
            for (double[] rec : channels) {
                if (rec[0] == (left ? 1 : 0) && rec[3] >= y0 - 6 && rec[2] <= y1 + 6 && Math.abs(rec[1] - x) < 10) {
                    busy = true;
                    break;
                }
            }
            if (busy) {
                continue;
            }
            int crossings = 0;
            for (ImportNode o : v) {
                if (o == v[a] || o == v[b]) {
                    continue;
                }
                if (crosses(o, cy, exit, x)) {
                    crossings++;
                }
            }
            double score = crossings * 10000 + d;
            if (score < bestScore) {
                bestScore = score;
                best = x;
            }
            if (crossings == 0 && d >= CHANNEL) {
                break;                  // ближайшее свободное место с нормальным отступом найдено
            }
        }
        if (!Double.isNaN(best)) {
            return best;
        }
        // запасной путь: отодвигаемся от уже занятых каналов в сторону от блока
        double x = clearX(v, v[a], v[b], exit + sign * CHANNEL, y0, y1, left, frames);
        for (int guard = 0; guard < 8; guard++) {
            double was = x;
            for (double[] rec : channels) {
                if (rec[0] == (left ? 1 : 0) && rec[3] >= y0 - 6 && rec[2] <= y1 + 6 && Math.abs(rec[1] - x) < 10) {
                    x = rec[1] + sign * 12;
                }
            }
            if (x == was) {
                break;
            }
            x = clearX(v, v[a], v[b], x, y0, y1, left, frames);
        }
        return x;
    }

    /** Прямая x канала: отодвигается от узлов, через которые прошла бы на своём участке по высоте. */
    private static double clearX(ImportNode[] v, ImportNode a, ImportNode b, double x, double y0, double y1, boolean left, List<ImportNode> frames) {
        List<ImportNode> obstacles = new ArrayList<>(Arrays.asList(v));
        for (ImportNode frame : frames) {
            boolean insideA = frame.x <= a.x && a.right() <= frame.right() && frame.y <= a.y && a.bottom() <= frame.bottom();
            boolean insideB = frame.x <= b.x && b.right() <= frame.right() && frame.y <= b.y && b.bottom() <= frame.bottom();
            if (!(insideA && insideB)) {
                obstacles.add(frame);
            }
        }
        boolean changed = true;
        for (int guard = 0; changed && guard <= obstacles.size(); guard++) {
            changed = false;
            for (ImportNode o : obstacles) {
                if (o == a || o.bottom() < y0 - 2 || o.y > y1 + 2) {
                    continue;
                }
                if (o.x <= x && x <= o.right()) {
                    x = left ? o.x - CHANNEL : o.right() + CHANNEL;
                    changed = true;
                }
            }
        }
        return x;
    }

    /** Нужна ли ступенька: концы на разных вертикалях и выход не из боковой вершины ромба. */
    private static boolean needsJog(ImportNode[] v, List<int[]> edges, Point2D[] fa, Point2D[] ta, int e) {
        ImportNode a = v[edges.get(e)[0]];
        Point2D s = port(a, fa[e]), t = port(v, edges.get(e)[1], ta[e]);
        boolean vertex = diamond(a) && Math.abs(s.getY() - a.cy()) < 0.5;
        return Math.abs(s.getX() - t.getX()) > 0.5 && !vertex;
    }

    /** Доля t для k-го элемента в группе: слева от центра — вдоль левого нижнего ребра ромба, справа — вдоль правого. */
    private static double spreadGroup(List<Integer> list, int k, java.util.function.IntToDoubleFunction coordinate, double center) {
        long left = list.stream().filter(e -> coordinate.applyAsDouble(e) < center - 8).count();
        long right = list.stream().filter(e -> coordinate.applyAsDouble(e) > center + 8).count();
        long mid = list.size() - left - right;
        double c = coordinate.applyAsDouble(list.get(k));
        if (c < center - 8) {
            long index = list.stream().filter(e -> coordinate.applyAsDouble(e) < center - 8 && coordinate.applyAsDouble(e) < c - 0.5).count();
            return left <= 1 ? 0.08 : 0.08 + 0.34 * index / (left - 1);
        }
        if (c > center + 8) {
            long index = list.stream().filter(e -> coordinate.applyAsDouble(e) > center + 8 && coordinate.applyAsDouble(e) < c - 0.5).count();
            return right <= 1 ? 0.92 : 0.58 + 0.34 * index / (right - 1);
        }
        long index = 0;
        for (int e : list) {
            if (coordinate.applyAsDouble(e) >= center - 8 && coordinate.applyAsDouble(e) <= center + 8 && coordinate.applyAsDouble(e) < c - 0.5) {
                index++;
            }
        }
        return mid <= 1 ? 0.5 : 0.44 + 0.12 * index / (mid - 1);
    }

    private static List<Integer> filter(List<Integer> all, List<Integer> part) {
        List<Integer> res = new ArrayList<>();
        for (int e : all) {
            if (part.contains(e)) {
                res.add(e);
            }
        }
        return res;
    }

    private static boolean diamond(ImportNode node) {
        return DIAMONDS.contains(node.type);
    }

    // ------------------------------------------------------------------ ER-модель Чена

    /**
     * Раскладка нотации Чена: сущности — по слоям графа сущностей (ромб связи соединяет две сущности,
     * как ребро между ними), а ромбы ставятся между своими сущностями; связи прямые. Схема сдвигается
     * к краю холста.
     */
    static void chen(ImportModel model, boolean topDown) {
        // все фигуры (сущности и ромбы) раскладываются слоями по графу связей: сущность — ромб — сущность
        ImportNode[] v = model.nodes.toArray(new ImportNode[0]);
        int n = v.length;
        if (n == 0) {
            return;
        }
        boolean flip = !topDown;
        if (flip) {
            for (ImportNode node : v) {
                transpose(node);
            }
        }
        Map<String, Integer> index = new HashMap<>();
        for (int i = 0; i < n; i++) {
            if (v[i].id != null) {
                index.put(v[i].id, i);
            }
        }
        List<int[]> edges = new ArrayList<>();
        for (ImportLink link : model.links) {
            Integer a = index.get(link.from), b = index.get(link.to);
            if (a != null && b != null && !a.equals(b)) {
                edges.add(new int[]{a, b});
            }
        }
        int[] rank = ranks(n, edges);
        int depth = 0;
        for (int r : rank) {
            depth = Math.max(depth, r + 1);
        }
        List<List<Integer>> layers = new ArrayList<>();
        for (int r = 0; r < depth; r++) {
            List<Integer> items = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                if (rank[i] == r) {
                    items.add(i);
                }
            }
            layers.add(items);
        }
        List<List<Integer>> nbrs = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            nbrs.add(new ArrayList<>());
        }
        for (int[] e : edges) {
            nbrs.get(e[0]).add(e[1]);
            nbrs.get(e[1]).add(e[0]);
        }
        List<Cluster> none = new ArrayList<>();
        int[] group = new int[n];
        Arrays.fill(group, -1);
        double[][] state = {new double[n], new double[0]};
        for (List<Integer> items : layers) {            // начальная расстановка — по порядку объявления
            double right = Double.NEGATIVE_INFINITY;
            for (int i : items) {
                double half = v[i].w / 2;
                state[0][i] = Math.max(right + GAP_CROSS + half, 0);
                right = state[0][i] + half;
            }
        }
        for (int sweep = 0; sweep < SWEEPS; sweep++) {
            for (int s = 0; s < depth; s++) {
                List<Integer> items = layers.get(sweep % 2 == 0 ? s : depth - 1 - s);
                double[] key = new double[items.size()];
                for (int k = 0; k < items.size(); k++) {
                    int item = items.get(k);
                    if (nbrs.get(item).isEmpty()) {
                        key[k] = state[0][item];
                    } else {
                        double sum = 0;
                        for (int j : nbrs.get(item)) {
                            sum += state[0][j];
                        }
                        key[k] = sum / nbrs.get(item).size();
                    }
                }
                sortItems(items, key);
                store(place(items, state, v, none), items, state, none, null);
            }
        }
        for (int pass = 0; pass < 3; pass++) {
            for (int s = 0; s < depth; s++) {
                relax(layers.get(pass % 2 == 0 ? s : depth - 1 - s), nbrs, group, state, v, none);
            }
        }
        double[] thick = new double[depth], top = new double[depth];
        for (int r = 0; r < depth; r++) {
            for (int i : layers.get(r)) {
                thick[r] = Math.max(thick[r], v[i].h);
            }
            top[r] = r == 0 ? MARGIN : top[r - 1] + thick[r - 1] + GAP_MAIN;
        }
        for (int r = 0; r < depth; r++) {
            for (int i : layers.get(r)) {
                v[i].x = state[0][i] - v[i].w / 2;
                v[i].y = top[r] + (thick[r] - v[i].h) / 2;
            }
        }
        if (flip) {
            for (ImportNode node : v) {
                transpose(node);
            }
        }
        // прямые связи: концы — на обращённых друг к другу сторонах
        face(model);
        // у ромба связи идут в разные вершины: каждая выбирает ближайшую к своей сущности
        List<ImportNode> diamonds = new ArrayList<>();
        for (ImportNode node : model.nodes) {
            if (node.type.equals("Связь сущностей")) {
                diamonds.add(node);
            }
        }
        Point2D[] vertexAnchor = {new Point2D(0.5, 1), new Point2D(0.5, 0), new Point2D(0, 0.5), new Point2D(1, 0.5)};
        double[][] vertexDir = {{0, 1}, {0, -1}, {-1, 0}, {1, 0}};
        for (ImportNode d : diamonds) {
            List<ImportLink> ls = new ArrayList<>();
            List<ImportNode> others = new ArrayList<>();
            for (ImportLink link : model.links) {
                boolean from = d.id != null && d.id.equals(link.from), to = d.id != null && d.id.equals(link.to);
                if (from == to) {
                    continue;
                }
                ImportNode other = model.node(from ? link.to : link.from);
                if (other == null || other == d) {
                    continue;
                }
                ls.add(link);
                others.add(other);
            }
            int count = Math.min(ls.size(), 4);
            if (count == 2) {
                ImportNode e1 = others.get(0), e2 = others.get(1);
                double dx1 = e1.cx() - d.cx(), dy1 = e1.cy() - d.cy(), dx2 = e2.cx() - d.cx(), dy2 = e2.cy() - d.cy();
                double[] sc1 = new double[4], sc2 = new double[4];
                for (int q = 0; q < 4; q++) {
                    sc1[q] = dx1 * vertexDir[q][0] + dy1 * vertexDir[q][1];
                    sc2[q] = dx2 * vertexDir[q][0] + dy2 * vertexDir[q][1];
                }
                int v1 = 0, v2 = 1;
                double best = -1e18;
                for (int a = 0; a < 4; a++) {
                    for (int b = 0; b < 4; b++) {
                        if (a != b && sc1[a] + sc2[b] > best) {
                            best = sc1[a] + sc2[b];
                            v1 = a;
                            v2 = b;
                        }
                    }
                }
                setAnchor(ls.get(0), d, vertexAnchor[v1]);
                setAnchor(ls.get(1), d, vertexAnchor[v2]);
            } else if (count > 2) {
                boolean[] used = new boolean[4];
                for (int k = 0; k < count; k++) {
                    ImportNode e = others.get(k);
                    double dx = e.cx() - d.cx(), dy = e.cy() - d.cy();
                    int pick = -1;
                    double best = -1e18;
                    for (int q = 0; q < 4; q++) {
                        if (!used[q] && dx * vertexDir[q][0] + dy * vertexDir[q][1] > best) {
                            best = dx * vertexDir[q][0] + dy * vertexDir[q][1];
                            pick = q;
                        }
                    }
                    used[pick] = true;
                    setAnchor(ls.get(k), d, vertexAnchor[pick]);
                }
            }
        }
        model.normalize();
    }

    private static void setAnchor(ImportLink link, ImportNode node, Point2D anchor) {
        if (node.id != null && node.id.equals(link.from)) {
            link.fromAnchor = anchor;
        } else {
            link.toAnchor = anchor;
        }
    }

    /** Точка на стороне узла, обращённой к другому узлу. */
    private static Point2D facing(ImportNode node, ImportNode other) {
        double dx = other.cx() - node.cx(), dy = other.cy() - node.cy();
        if (Math.abs(dx) / Math.max(1, node.w) >= Math.abs(dy) / Math.max(1, node.h)) {
            return new Point2D(dx >= 0 ? node.right() : node.x, node.cy());
        }
        return new Point2D(node.cx(), dy >= 0 ? node.bottom() : node.y);
    }

    private static boolean free(List<double[]> occupied, double x, double y, double w, double h) {
        for (double[] o : occupied) {
            if (x < o[2] && o[0] < x + w && y < o[3] && o[1] < y + h) {
                return false;
            }
        }
        return true;
    }

    // ------------------------------------------------------------------ прямые связи

    /**
     * Прямые (не ортогональные) связи: концы ставятся на обращённые друг к другу стороны узлов,
     * а у узла с несколькими связями одной стороны расходятся по ней. У ромбов — на вершины.
     */
    static void face(ImportModel model) {
        int m = model.links.size();
        if (m == 0) {
            return;
        }
        ImportNode[][] ends = new ImportNode[m][];
        Map<ImportNode, Integer> index = new IdentityHashMap<>();
        for (int i = 0; i < model.nodes.size(); i++) {
            index.put(model.nodes.get(i), i);
        }
        Map<String, List<Integer>> groups = new HashMap<>();
        for (int e = 0; e < m; e++) {
            ImportLink link = model.links.get(e);
            ImportNode a = model.node(link.from), b = model.node(link.to);
            ends[e] = new ImportNode[]{a, b};
            if (a == null || b == null || a == b) {
                continue;
            }
            // сторона выбирается по относительному (в долях размера) расположению узлов, чтобы широкие узлы соединялись бортами
            double dx = (b.cx() - a.cx()) / Math.max(a.w, b.w), dy = (b.cy() - a.cy()) / Math.max(a.h, b.h);
            boolean horizontal = Math.abs(dx) >= Math.abs(dy), forward = horizontal ? dx >= 0 : dy >= 0;
            // уже заданные сторонами концы (например, точками выхода в draw.io) не трогаются
            if (link.fromAnchor == null) {
                groups.computeIfAbsent(index.get(a) + side(horizontal, forward, true), k -> new ArrayList<>()).add(e);
            }
            if (link.toAnchor == null) {
                groups.computeIfAbsent(index.get(b) + side(horizontal, forward, false), k -> new ArrayList<>()).add(e);
            }
        }
        for (Map.Entry<String, List<Integer>> g : groups.entrySet()) {
            ImportNode node = model.nodes.get(Integer.parseInt(g.getKey().substring(0, g.getKey().length() - 1)));
            String side = g.getKey().substring(g.getKey().length() - 1);
            boolean lateral = side.equals("W") || side.equals("E");     // связь приходит сбоку: концы расходятся по высоте
            List<Integer> es = new ArrayList<>(g.getValue());
            es.sort(Comparator.comparingDouble(e -> other(ends[e], node, lateral)));
            for (int k = 0; k < es.size(); k++) {
                int e = es.get(k);
                double t = diamond(node) ? 0.5 : spread(k, es.size());
                Point2D anchor = switch (side) {
                    case "N" -> new Point2D(t, 0);
                    case "S" -> new Point2D(t, 1);
                    case "W" -> new Point2D(0, t);
                    default -> new Point2D(1, t);
                };
                if (node == ends[e][0]) {
                    model.links.get(e).fromAnchor = anchor;
                } else {
                    model.links.get(e).toAnchor = anchor;
                }
            }
        }
    }

    /** Координата другого конца связи — та, по которой концы на стороне узла упорядочиваются. */
    private static double other(ImportNode[] ends, ImportNode node, boolean lateral) {
        ImportNode other = node == ends[0] ? ends[1] : ends[0];
        return lateral ? other.cy() : other.cx();
    }

    private static String side(boolean horizontal, boolean forward, boolean start) {
        if (horizontal) {
            return start ? (forward ? "E" : "W") : (forward ? "W" : "E");
        }
        return start ? (forward ? "S" : "N") : (forward ? "N" : "S");
    }

    // ------------------------------------------------------------------ геометрия

    private static double spread(int k, int m) {
        return m <= 1 ? 0.5 : 0.15 + 0.7 * k / (m - 1);
    }

    /** Точка на нижней границе ромба: t = 0 — левая вершина, 0.5 — нижняя, 1 — правая. */
    private static Point2D lower(double t) {
        return new Point2D(t, 1 - Math.abs(2 * t - 1) / 2);
    }

    /** Точка на верхней границе ромба: t = 0 — левая вершина, 0.5 — верхняя, 1 — правая. */
    private static Point2D upper(double t) {
        return new Point2D(t, Math.abs(2 * t - 1) / 2);
    }

    /** Точка на фигуре по якорю (u, v) — так же, как её считает редактор. */
    static Point2D port(ImportNode[] v, int index, Point2D anchor) {
        return port(v[index], anchor);
    }

    static Point2D port(ImportNode node, Point2D anchor) {
        double u = anchor.getX(), v = anchor.getY();
        if (diamond(node)) {
            boolean side = Math.abs(u - 0.5) >= Math.abs(v - 0.5);
            if (side) {
                return new Point2D(node.cx() + Math.signum(u - 0.5) * node.w / 2 * (1 - Math.abs(2 * v - 1)), node.y + v * node.h);
            }
            return new Point2D(node.x + u * node.w, node.cy() + Math.signum(v - 0.5) * node.h / 2 * (1 - Math.abs(2 * u - 1)));
        }
        return new Point2D(node.x + u * node.w, node.y + v * node.h);
    }

    private static void transpose(ImportNode node) {
        double x = node.y, y = node.x, w = node.h, h = node.w;
        node.x = x;
        node.y = y;
        node.w = w;
        node.h = h;
    }

    private static Point2D turn(Point2D p) {
        return p == null ? null : new Point2D(p.getY(), p.getX());
    }
}
