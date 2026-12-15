package qfox.diagrameditor.imp;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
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
        // связи между группами целиком сдвигают группу-приёмник ниже самой высокой группы-источника
        if (groupEdges != null && !groupEdges.isEmpty() && !clusters.isEmpty()) {
            int k = clusters.size();
            int[] span = new int[k];
            for (int c = 0; c < k; c++) {
                int lowest = 0;
                for (int i : clusters.get(c).members) {
                    lowest = Math.max(lowest, rank[i]);
                }
                span[c] = lowest + 1;
            }
            int[] shift = new int[k];
            for (int iteration = 0; iteration <= k; iteration++) {
                boolean changed = false;
                for (int[] ge : groupEdges) {
                    if (ge[0] >= 0 && ge[1] >= 0 && ge[0] < k && ge[1] < k && ge[0] != ge[1]
                            && shift[ge[1]] < shift[ge[0]] + span[ge[0]]) {
                        shift[ge[1]] = shift[ge[0]] + span[ge[0]];
                        changed = true;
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
            for (int e : es) {
                Point2D s = port(v, edges.get(e)[0], fa[e]), t = port(v, edges.get(e)[1], ta[e]);
                double lo = Math.min(s.getX(), t.getX()), hi = Math.max(s.getX(), t.getX());
                int dir = t.getX() >= s.getX() ? 1 : 0, color = 0;
                for (int[] rec : used) {
                    if (rec[0] == dir && rec[1] <= hi + 4 && rec[2] >= lo - 4) {
                        color = Math.max(color, rec[3] + 1);
                    }
                }
                used.add(new int[]{dir, (int) Math.round(lo), (int) Math.round(hi), color});
                double y = top[r] + thick[r] + 34 + 11 * color;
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
                double y = top[rank[a]] + thick[rank[a]] + 18;
                links.get(e).points.addAll(List.of(new Point2D(v[a].cx(), y), new Point2D(v[b].cx(), y)));
            }
        }

        // возвратные и дальние: канал слева или справа от всех узлов между слоями концов
        Map<Integer, List<Integer>> atNode = new LinkedHashMap<>();
        for (int e : around) {
            atNode.computeIfAbsent(edges.get(e)[0], k -> new ArrayList<>()).add(e);
            atNode.computeIfAbsent(edges.get(e)[1], k -> new ArrayList<>()).add(e);
        }
        boolean[] leftSide = new boolean[m];
        for (int e : around) {
            int a = edges.get(e)[0], b = edges.get(e)[1];
            leftSide[e] = v[b].cx() < v[a].cx() - 1 || (Math.abs(v[b].cx() - v[a].cx()) <= 1 && v[b].x < v[a].x);
        }
        assignSideAnchors(around, edges, v, fa, ta, leftSide);
        List<double[]> channels = new ArrayList<>();    // уже занятые каналы: [сторона, x, y0, y1]
        for (int e : around) {
            int a = edges.get(e)[0], b = edges.get(e)[1];
            Point2D s = port(v, a, fa[e]), t = port(v, b, ta[e]);
            double y0 = Math.min(s.getY(), t.getY()), y1 = Math.max(s.getY(), t.getY());
            double[] best = null;
            for (boolean left : new boolean[]{true, false}) {
                double x = clearX(v, v[a], v[b], left ? Math.min(s.getX(), t.getX()) - CHANNEL : Math.max(s.getX(), t.getX()) + CHANNEL, y0, y1, left, frames);
                int crossings = 0;
                for (int i = 0; i < n; i++) {
                    ImportNode o = v[i];
                    if (o == v[a] || o == v[b]) {
                        continue;
                    }
                    if (crosses(o, s.getY(), s.getX(), x)) {
                        crossings++;
                    }
                    if (crosses(o, t.getY(), t.getX(), x)) {
                        crossings++;
                    }
                }
                double cost = crossings * 10000 + (left ? Math.min(s.getX(), t.getX()) - x : x - Math.max(s.getX(), t.getX()));
                if (best == null || cost < best[0]) {
                    best = new double[]{cost, left ? 1 : 0, x};
                }
            }
            boolean left = best[1] == 1;
            leftSide[e] = left;
            double x = best[2];
            // параллельные каналы с общим диапазоном по высоте разводятся на шаг
            for (double[] rec : channels.toArray(new double[0][])) {
                if (rec[0] == best[1] && rec[3] >= y0 - 2 && rec[2] <= y1 + 2 && Math.abs(rec[1] - x) < 10) {
                    x = rec[1] + (left ? -12 : 12);
                }
            }
            channels.add(new double[]{best[1], x, y0, y1});
            links.get(e).points.addAll(List.of(new Point2D(x, s.getY()), new Point2D(x, t.getY())));
        }
        assignSideAnchors(around, edges, v, fa, ta, leftSide);
        refreshPoints(around, edges, links, v, fa, ta);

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

    /** После окончательного выбора сторон и якорей точки канала пересчитываются по новым высотам концов. */
    private static void refreshPoints(List<Integer> around, List<int[]> edges, List<ImportLink> links, ImportNode[] v, Point2D[] fa, Point2D[] ta) {
        for (int e : around) {
            ImportLink link = links.get(e);
            if (link.points.size() != 2) {
                continue;
            }
            Point2D s = port(v, edges.get(e)[0], fa[e]), t = port(v, edges.get(e)[1], ta[e]);
            double x = link.points.get(0).getX();
            link.points.set(0, new Point2D(x, s.getY()));
            link.points.set(1, new Point2D(x, t.getY()));
        }
    }

    /** Якоря на боковых сторонах узлов: концы связей одной стороны разносятся по высоте соседнего конца. */
    private static void assignSideAnchors(List<Integer> around, List<int[]> edges, ImportNode[] v, Point2D[] fa, Point2D[] ta, boolean[] leftSide) {
        for (int node = 0; node < v.length; node++) {
            for (boolean left : new boolean[]{true, false}) {
                List<int[]> ends = new ArrayList<>();        // [связь, 0 — начало или 1 — конец, y другого конца]
                for (int e : around) {
                    if (leftSide[e] != left) {
                        continue;
                    }
                    int a = edges.get(e)[0], b = edges.get(e)[1];
                    if (a == node) {
                        ends.add(new int[]{e, 0, (int) Math.round(v[b].cy())});
                    }
                    if (b == node) {
                        ends.add(new int[]{e, 1, (int) Math.round(v[a].cy())});
                    }
                }
                ends.sort(Comparator.comparingInt(rec -> rec[2]));
                for (int k = 0; k < ends.size(); k++) {
                    double t = diamond(v[node]) && ends.size() > 1 ? 0.2 + 0.6 * k / (ends.size() - 1) : spread(k, ends.size());
                    Point2D anchor = diamond(v[node]) ? new Point2D(left ? 0 : 1, 0.5) : new Point2D(left ? 0 : 1, t);
                    if (ends.get(k)[1] == 0) {
                        fa[ends.get(k)[0]] = anchor;
                    } else {
                        ta[ends.get(k)[0]] = anchor;
                    }
                }
            }
        }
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
                if (o == a || o == b || o.bottom() < y0 - 2 || o.y > y1 + 2) {
                    continue;
                }
                if (o.x < x + (left ? -1 : 1) && o.right() > x + (left ? -1 : 1)) {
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
        List<ImportNode> entities = new ArrayList<>(), diamonds = new ArrayList<>();
        for (ImportNode node : model.nodes) {
            (node.type.equals("Связь сущностей") ? diamonds : entities).add(node);
        }
        if (entities.isEmpty()) {
            return;
        }
        boolean flip = !topDown;
        if (flip) {
            for (ImportNode node : model.nodes) {
                transpose(node);
            }
        }
        Map<ImportNode, Integer> index = new IdentityHashMap<>();
        for (int i = 0; i < entities.size(); i++) {
            index.put(entities.get(i), i);
        }
        // сущности по обе стороны каждого ромба
        Map<ImportNode, List<ImportNode>> ends = new IdentityHashMap<>();
        for (ImportNode d : diamonds) {
            ends.put(d, new ArrayList<>());
        }
        for (ImportLink link : model.links) {
            ImportNode a = model.node(link.from), b = model.node(link.to);
            if (a == null || b == null) {
                continue;
            }
            boolean da = a.type.equals("Связь сущностей"), db = b.type.equals("Связь сущностей");
            ImportNode d = da ? a : db ? b : null, e = da ? b : a;
            if (d != null && !(da && db) && ends.containsKey(d) && index.containsKey(e)) {
                ends.get(d).add(e);
            }
        }
        int n = entities.size();
        List<int[]> edges = new ArrayList<>();
        for (ImportNode d : diamonds) {
            List<ImportNode> pair = ends.get(d);
            if (pair.size() >= 2) {
                int from = index.get(pair.get(0)), to = index.get(pair.get(1));
                edges.add(new int[]{from, to});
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
        ImportNode[] v = entities.toArray(new ImportNode[0]);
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
        // ромбы — между своими сущностями; при наложении отводятся вбок от направления связи
        List<double[]> occupied = new ArrayList<>();
        for (ImportNode e : entities) {
            occupied.add(new double[]{e.x - 8, e.y - 8, e.right() + 8, e.bottom() + 8});
        }
        for (ImportNode d : diamonds) {
            List<ImportNode> pair = ends.get(d);
            if (pair.size() < 2) {
                continue;
            }
            ImportNode a = pair.get(0), b = pair.get(1);
            Point2D s = facing(a, b), t = facing(b, a);
            double cx = (s.getX() + t.getX()) / 2, cy = (s.getY() + t.getY()) / 2;
            double dx = t.getX() - s.getX(), dy = t.getY() - s.getY(), len = Math.hypot(dx, dy);
            double px = len < 1 ? 0 : -dy / len, py = len < 1 ? 1 : dx / len;
            double step = (Math.abs(px) * d.w + Math.abs(py) * d.h) / 2 + 12;
            double bx = cx, by = cy;
            for (int k = 1; k <= 9; k++) {
                double shift = ((k + 1) / 2) * step * (k % 2 == 1 ? 1 : -1);
                double tx = cx + px * shift, ty = cy + py * shift;
                if (free(occupied, tx - d.w / 2, ty - d.h / 2, d.w, d.h)) {
                    bx = tx;
                    by = ty;
                    break;
                }
            }
            d.x = bx - d.w / 2;
            d.y = by - d.h / 2;
            occupied.add(new double[]{d.x - 6, d.y - 6, d.right() + 6, d.bottom() + 6});
        }
        if (flip) {
            for (ImportNode node : model.nodes) {
                transpose(node);
            }
        }
        face(model);
        model.normalize();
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
