package qfox.diagrameditor.arrange;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.TreeSet;

import javafx.geometry.Point2D;

/**
 * Ортогональная прокладка связи в обход чужих блоков: на сетке из границ препятствий ищется путь
 * с наименьшей длиной и числом изгибов (алгоритм A*). Линия выходит из блока по нормали к стороне
 * и приходит в блок по нормали, касание границ расширенных препятствий разрешено — это и есть зазор обхода.
 */
public final class OrthoRouter {

    /** Стоимость одного изгиба в пикселях пути. */
    private static final double TURN_COST = 16;
    /** Минимальный просвет между параллельными участками разных связей, px. */
    private static final double PARALLEL_GAP = 12;
    /** Штраф за прохождение параллельно уже занятому участку. */
    private static final double LANE_PENALTY = 1000000;
    /** Штраф за пересечение с уже проложенной перпендикулярной линией, px пути. */
    private static final double CROSS_PENALTY = 800;
    /** Штраф за пересечение выделенной (приоритетной) связи: обход почти всегда предпочтительнее. */
    private static final double CROSS_PRIORITY_PENALTY = 100000;
    private static final double EPS = 0.05;

    private OrthoRouter() {
    }

    /**
     * Маршрут от точки a (выход из блока по направлению outA) до точки b (вход по направлению outB).
     * obstacles — прямоугольники препятствий [x, y, w, h]. Возвращает ломаную от a до b (без повторов и
     * лишних точек) или null, если пути нет.
     */
    public static List<Point2D> route(Point2D a, Point2D outA, Point2D b, Point2D outB, List<double[]> obstacles, double stub) {
        return route(a, outA, b, outB, obstacles, stub, stub, List.of());
    }

    /** То же с отдельными отступами у начала и конца: они зависят от длины наконечников с каждой стороны. */
    public static List<Point2D> route(Point2D a, Point2D outA, Point2D b, Point2D outB, List<double[]> obstacles,
                                      double stubA, double stubB) {
        return route(a, outA, b, outB, obstacles, stubA, stubB, List.of());
    }

    /**
     * То же с уже занятыми участками occupied ([ось 0/1, координата, начало, конец]): новые связи
     * по возможности не идут поверх параллельных участков других связей (требование К3.4).
     */
    public static List<Point2D> route(Point2D a, Point2D outA, Point2D b, Point2D outB, List<double[]> obstacles,
                                      double stubA, double stubB, List<double[]> occupied) {
        Point2D s = freeStub(a, outA, obstacles, stubA);
        Point2D e = freeStub(b, outB, obstacles, stubB);
        if (s == null || e == null) {
            return null;
        }
        // линии сетки: границы препятствий и координаты выходных точек
        TreeSet<Double> xsSet = new TreeSet<>(), ysSet = new TreeSet<>();
        xsSet.add(s.getX());
        xsSet.add(e.getX());
        ysSet.add(s.getY());
        ysSet.add(e.getY());
        for (double[] r : obstacles) {
            xsSet.add(r[0]);
            xsSet.add(r[0] + r[2]);
            ysSet.add(r[1]);
            ysSet.add(r[1] + r[3]);
        }
        // промежуточные линии-полосы: между соседними границами должно быть несколько параллельных путей,
        // иначе линии разных связей вынужденно сливаются в одну
        densify(xsSet);
        densify(ysSet);
        double[] xs = normalize(xsSet), ys = normalize(ysSet);
        int nx = xs.length, ny = ys.length;
        // предохранитель от взрывного роста сетки на вырожденных/огромных координатах
        if ((long) Math.max(0, nx - 1) * Math.max(0, ny - 1) > 4_000_000L) {
            return null;
        }
        // координаты могут совпасть с точностью до долей пикселя: ищем ближайшую линию сетки
        int si = nearest(xs, s.getX()), sj = nearest(ys, s.getY()), ei = nearest(xs, e.getX()), ej = nearest(ys, e.getY());
        if (si < 0 || sj < 0 || ei < 0 || ej < 0) {
            return null;
        }
        // запретные переходы между соседними линиями сетки
        boolean[][] hBlocked = new boolean[nx - 1][ny];
        for (int i = 0; i + 1 < nx; i++) {
            for (int j = 0; j < ny; j++) {
                double mx = (xs[i] + xs[i + 1]) / 2;
                hBlocked[i][j] = insideAny(mx, ys[j], obstacles);
            }
        }
        boolean[][] vBlocked = new boolean[nx][ny - 1];
        for (int i = 0; i < nx; i++) {
            for (int j = 0; j + 1 < ny; j++) {
                double my = (ys[j] + ys[j + 1]) / 2;
                vBlocked[i][j] = insideAny(xs[i], my, obstacles);
            }
        }
        List<double[]> occupiedH = new ArrayList<>(), occupiedV = new ArrayList<>();
        if (occupied != null) {
            for (double[] seg : occupied) {
                if (seg.length >= 4) {
                    double priority = seg.length >= 5 ? seg[4] : 0;
                    (seg[0] < 0.5 ? occupiedH : occupiedV).add(new double[]{seg[1], seg[2], seg[3], priority});
                }
            }
        }
        double[][] hPenalty = new double[Math.max(0, nx - 1)][ny];
        double[][] vPenalty = new double[nx][Math.max(0, ny - 1)];
        markLanes(occupiedH, xs, ys, hPenalty, false);
        markLanes(occupiedV, xs, ys, vPenalty, true);
        markCrossings(occupiedH, occupiedV, xs, ys, hPenalty, vPenalty);
        int startDir = dirOf(outA);
        int reverse = reverse(startDir);
        int outwardDir = dirOf(outB);        // входить в последнюю точку, разворачиваясь наружу, нельзя
        final int dirs = 5;
        int total = nx * ny * dirs;
        double[] dist = new double[total];
        Arrays.fill(dist, Double.POSITIVE_INFINITY);
        int[] prev = new int[total];
        Arrays.fill(prev, -1);
        int startState = ((si * ny + sj) * dirs);
        dist[startState] = 0;
        PriorityQueue<double[]> queue = new PriorityQueue<>((u, v) -> Double.compare(u[0], v[0]));
        queue.add(new double[]{heuristic(xs[si], ys[sj], xs[ei], ys[ej]), startState});
        int[][] moves = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        int goal = -1;
        while (!queue.isEmpty()) {
            double[] top = queue.poll();
            int state = (int) top[1];
            int dir = state % dirs, cell = state / dirs, i = cell / ny, j = cell % ny;
            // в очереди лежит оценка пути с эвристикой: устаревшую запись узнаём по ней
            if (top[0] > dist[state] + heuristic(xs[i], ys[j], xs[ei], ys[ej]) + 1e-9) {
                continue;
            }
            if (i == ei && j == ej && dir != outwardDir) {
                goal = state;
                break;
            }
            for (int mv = 0; mv < 4; mv++) {
                int ndir = mv + 1;
                int ni = i + moves[mv][0], nj = j + moves[mv][1];
                if (ni < 0 || ni >= nx || nj < 0 || nj >= ny) {
                    continue;
                }
                if (dir == 0 && ndir == reverse) {
                    continue;                 // не возвращаться обратно к контуру блока
                }
                if (ni == ei && nj == ej && ndir == outwardDir) {
                    continue;                 // к блоку подходим без разворота у его контура
                }
                if (mv < 2) {
                    if (hBlocked[Math.min(i, ni)][j]) {
                        continue;
                    }
                } else if (vBlocked[i][Math.min(j, nj)]) {
                    continue;
                }
                double len = Math.abs(xs[ni] - xs[i]) + Math.abs(ys[nj] - ys[j]);
                double overlap = mv < 2 ? hPenalty[Math.min(i, ni)][j] : vPenalty[i][Math.min(j, nj)];
                double cost = dist[state] + len + (dir != 0 && dir != ndir ? TURN_COST : 0) + overlap;
                int next = ((ni * ny + nj) * dirs + ndir);
                if (cost < dist[next] - 1e-9) {
                    dist[next] = cost;
                    prev[next] = state;
                    queue.add(new double[]{cost + heuristic(xs[ni], ys[nj], xs[ei], ys[ej]), next});
                }
            }
        }
        if (goal < 0) {
            return null;
        }
        List<Point2D> cells = new ArrayList<>();
        for (int state = goal; state >= 0; state = prev[state]) {
            int cell = state / dirs, i = cell / ny, j = cell % ny;
            cells.add(new Point2D(xs[i], ys[j]));
        }
        java.util.Collections.reverse(cells);
        List<Point2D> full = new ArrayList<>();
        full.add(a);
        full.addAll(cells);
        full.add(b);
        return clean(full);
    }

    /**
     * Размечает штрафы на рёбрах сетки, перпендикулярных уже проложенным участкам: новый маршрут
     * старается обойти пересечение другой линии, если для этого есть допустимый коридор.
     */
    private static void markCrossings(List<double[]> occupiedH, List<double[]> occupiedV,
                                      double[] xs, double[] ys, double[][] hPenalty, double[][] vPenalty) {
        double margin = 2.5;
        for (double[] seg : occupiedH) {
            double y0 = seg[0], x1 = seg[1], x2 = seg[2];
            double penalty = seg.length >= 4 && seg[3] > 0.5 ? CROSS_PRIORITY_PENALTY : CROSS_PENALTY;
            int exactRow = -1;
            for (int j = 0; j < ys.length; j++) {
                if (Math.abs(ys[j] - y0) < 0.05) {
                    exactRow = j;
                    break;
                }
            }
            for (int i = 0; i < xs.length; i++) {
                double x = xs[i];
                if (x <= x1 + margin || x >= x2 - margin) {
                    continue;
                }
                if (exactRow >= 0) {
                    // пересечение через линию сетки проходит по двум соседним рёбрам: делим штраф пополам
                    if (exactRow > 0) {
                        vPenalty[i][exactRow - 1] += penalty / 2;
                    }
                    if (exactRow + 1 < ys.length) {
                        vPenalty[i][exactRow] += penalty / 2;
                    }
                } else {
                    for (int j = 0; j + 1 < ys.length; j++) {
                        if (ys[j] < y0 && y0 < ys[j + 1]) {
                            vPenalty[i][j] += penalty;
                            break;
                        }
                    }
                }
            }
        }
        for (double[] seg : occupiedV) {
            double x0 = seg[0], y1 = seg[1], y2 = seg[2];
            double penalty = seg.length >= 4 && seg[3] > 0.5 ? CROSS_PRIORITY_PENALTY : CROSS_PENALTY;
            int exactCol = -1;
            for (int i = 0; i < xs.length; i++) {
                if (Math.abs(xs[i] - x0) < 0.05) {
                    exactCol = i;
                    break;
                }
            }
            for (int j = 0; j < ys.length; j++) {
                double y = ys[j];
                if (y <= y1 + margin || y >= y2 - margin) {
                    continue;
                }
                if (exactCol >= 0) {
                    if (exactCol > 0) {
                        hPenalty[exactCol - 1][j] += penalty / 2;
                    }
                    if (exactCol + 1 < xs.length) {
                        hPenalty[exactCol][j] += penalty / 2;
                    }
                } else {
                    for (int i = 0; i + 1 < xs.length; i++) {
                        if (xs[i] < x0 && x0 < xs[i + 1]) {
                            hPenalty[i][j] += penalty;
                            break;
                        }
                    }
                }
            }
        }
    }

    /** Добавляет промежуточные линии между соседними координатами, чтобы в промежутке было несколько полос. */
    private static void densify(TreeSet<Double> set) {
        List<Double> values = new ArrayList<>(set);
        for (int i = 1; i < values.size(); i++) {
            double a = values.get(i - 1), b = values.get(i), gap = b - a;
            if (gap > 2 * PARALLEL_GAP) {
                int parts = (int) Math.ceil(gap / (2 * PARALLEL_GAP));
                for (int k = 1; k < parts; k++) {
                    set.add(a + gap * k / parts);
                }
            }
        }
    }

    /** Размечает штрафы на рёбрах сетки, параллельных уже занятым участкам на расстоянии меньше PARALLEL_GAP. */
    private static void markLanes(List<double[]> occupied, double[] xs, double[] ys,
                                  double[][] penalty, boolean vertical) {
        if (occupied.isEmpty()) {
            return;
        }
        for (double[] seg : occupied) {
            double fixed = seg[0], from = seg[1], to = seg[2];
            if (!vertical) {
                for (int j = 0; j < ys.length; j++) {
                    if (Math.abs(ys[j] - fixed) >= PARALLEL_GAP) {
                        continue;
                    }
                    for (int i = 0; i + 1 < xs.length; i++) {
                        if (Math.min(to, xs[i + 1]) - Math.max(from, xs[i]) > 0.5
                                && xs[i + 1] - xs[i] > EPS) {
                            penalty[i][j] = LANE_PENALTY;
                        }
                    }
                }
            } else {
                for (int i = 0; i < xs.length; i++) {
                    if (Math.abs(xs[i] - fixed) >= PARALLEL_GAP) {
                        continue;
                    }
                    for (int j = 0; j + 1 < ys.length; j++) {
                        if (Math.min(to, ys[j + 1]) - Math.max(from, ys[j]) > 0.5
                                && ys[j + 1] - ys[j] > EPS) {
                            penalty[i][j] = LANE_PENALTY;
                        }
                    }
                }
            }
        }
    }

    /**
     * Точка выхода на расстоянии stub от контура; если она попала в препятствие (соседний блок
     * стоит вплотную), отступ сокращается, чтобы линия повернула в узком промежутке.
     */
    private static Point2D freeStub(Point2D p, Point2D out, List<double[]> obstacles, double stub) {
        for (double d = stub; d >= 2; d -= 2) {
            Point2D s = p.add(out.multiply(d));
            boolean blocked = false;
            for (double[] r : obstacles) {
                if (Rects.pointInside(s.getX(), s.getY(), r, 0.02)) {
                    blocked = true;
                    break;
                }
            }
            if (!blocked) {
                return s;
            }
        }
        return null;
    }

    private static boolean insideAny(double x, double y, List<double[]> obstacles) {
        for (double[] r : obstacles) {
            if (x > r[0] + EPS && x < r[0] + r[2] - EPS && y > r[1] + EPS && y < r[1] + r[3] - EPS) {
                return true;
            }
        }
        return false;
    }

    /** Упорядоченные координаты без почти совпадающих значений. */
    private static double[] normalize(TreeSet<Double> set) {
        List<Double> list = new ArrayList<>();
        for (double v : set) {
            if (list.isEmpty() || v - list.get(list.size() - 1) > 0.01) {
                list.add(v);
            }
        }
        double[] res = new double[list.size()];
        for (int i = 0; i < res.length; i++) {
            res[i] = list.get(i);
        }
        return res;
    }

    private static Map<Double, Integer> index(double[] values) {
        Map<Double, Integer> map = new HashMap<>();
        for (int i = 0; i < values.length; i++) {
            map.put(values[i], i);
        }
        return map;
    }

    /** Номер линии сетки, ближайшей к координате (в пределах 0.01 px). */
    private static int nearest(double[] values, double v) {
        for (int i = 0; i < values.length; i++) {
            if (Math.abs(values[i] - v) <= 0.01) {
                return i;
            }
        }
        return -1;
    }

    private static double heuristic(double x, double y, double ex, double ey) {
        return Math.abs(x - ex) + Math.abs(y - ey);
    }

    private static int dirOf(Point2D out) {
        if (out.getX() > 0.5) {
            return 1;
        }
        if (out.getX() < -0.5) {
            return 2;
        }
        return out.getY() > 0 ? 3 : 4;
    }

    private static int reverse(int dir) {
        return switch (dir) {
            case 1 -> 2;
            case 2 -> 1;
            case 3 -> 4;
            default -> 3;
        };
    }

    /** Убирает повторы и точки на прямой между соседними. */
    private static List<Point2D> clean(List<Point2D> pts) {
        List<Point2D> out = new ArrayList<>();
        for (Point2D p : pts) {
            if (!out.isEmpty()) {
                Point2D last = out.get(out.size() - 1);
                if (Math.abs(last.getX() - p.getX()) < 0.01 && Math.abs(last.getY() - p.getY()) < 0.01) {
                    continue;
                }
            }
            if (out.size() >= 2) {
                Point2D a = out.get(out.size() - 2), b = out.get(out.size() - 1);
                boolean colX = Math.abs(a.getX() - b.getX()) < 0.01 && Math.abs(b.getX() - p.getX()) < 0.01;
                boolean colY = Math.abs(a.getY() - b.getY()) < 0.01 && Math.abs(b.getY() - p.getY()) < 0.01;
                if (colX || colY) {
                    out.remove(out.size() - 1);
                }
            }
            out.add(p);
        }
        return out;
    }
}
