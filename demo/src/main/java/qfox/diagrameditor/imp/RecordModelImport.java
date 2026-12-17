package qfox.diagrameditor.imp;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import javafx.geometry.Point2D;
import javafx.scene.text.Font;
import javafx.scene.text.FontPosture;
import javafx.scene.text.FontWeight;

import qfox.diagrameditor.elements.Diagram;
import qfox.diagrameditor.elements.DiagramConnector;
import qfox.diagrameditor.elements.DiagramElement;
import qfox.diagrameditor.elementShapes.LinkTextShape;
import qfox.diagrameditor.elementShapes.Shape;
import qfox.diagrameditor.elementShapes.ShapesFactory;
import qfox.diagrameditor.elementShapes.TextMetrics;
import qfox.diagrameditor.memento.Memento;

/**
 * Импорт моделей схем пояснительной записки (JSON генератора рисунков). Узлы заданы центрами
 * в условных сантиметрах (ось Y вверх), стороны связей — буквами E/W/N/S; маршруты считаются теми же
 * формулами, что и в рисунках записки, и передаются редактору точками излома, поэтому схема в редакторе
 * повторяет рисунок, а подписи стоят там, где они заданы в модели.
 */
final class RecordModelImport {

    private static final double S = 57.5;       // пикселей холста на условный сантиметр модели
    private static final double M = 60;         // отступ диаграммы от края холста
    private static final String FAMILY = "Times New Roman";
    private static final double FONT = 12;
    private static final double PAD = 3;        // отступ текста от границ поля в редакторе
    private static final double MARGIN = 2;     // запас поля: при округлении размера готовая строка не переносится заново
    private static final double LABEL_GAP = 3;  // просвет между подписями связей: у каждой из них белая подложка чуть шире текста
    private static final double EPS = 1e-6;

    private static final Map<String, double[]> SIDE = Map.of(
            "N", new double[]{0, 1}, "S", new double[]{0, -1}, "E", new double[]{1, 0}, "W", new double[]{-1, 0});

    private RecordModelImport() {
    }

    /** Это модель генератора записки: объект JSON с массивами узлов (с полем kind) и рёбер. */
    static boolean isModel(String text) {
        try {
            JsonObject model = JsonParser.parseString(text).getAsJsonObject();
            return model != null && model.has("nodes") && model.get("nodes").isJsonArray()
                    && model.has("edges") && model.get("edges").isJsonArray()
                    && model.getAsJsonArray("nodes").size() > 0 && model.getAsJsonArray("nodes").get(0).getAsJsonObject().has("kind");
        } catch (RuntimeException e) {
            return false;
        }
    }

    static String family() {
        return FAMILY;
    }

    static double fontSize() {
        return FONT;
    }

    static ImportModel parse(String source, String fileName) {
        JsonObject model;
        try {
            model = JsonParser.parseString(source).getAsJsonObject();
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("Файл не разобран как JSON: " + e.getMessage(), e);
        }
        if (!isModel(source)) {
            throw new IllegalArgumentException("Это не модель схемы записки: в файле должны быть массивы nodes и edges");
        }
        String name = baseName(fileName);
        ImportModel result = new ImportModel(name);
        result.fontFamily = FAMILY;
        result.fontSize = FONT;

        Map<String, JsonObject> nodes = new LinkedHashMap<>();
        boolean[] notation = new boolean[4];      // idef0, dfd, idef3, usecase
        for (JsonElement element : model.getAsJsonArray("nodes")) {
            JsonObject n = element.getAsJsonObject();
            nodes.put(str(n, "id"), n);
            String kind = str(n, "kind");
            String text = str(n, "text");
            JsonObject kw = n.has("kw") && n.get("kw").isJsonObject() ? n.getAsJsonObject("kw") : new JsonObject();
            double[] center = px(num(n, "x", 0), num(n, "y", 0));
            double w = num(n, "w", 0) * S, h = num(n, "h", 0) * S;
            switch (kind) {
                case "pt" -> result.add(new ImportNode(str(n, "id"), "Точка ветвления", center[0] - 5, center[1] - 5, 10, 10));
                case "junc" -> {
                    notation[2] = true;
                    result.add(centered(str(n, "id"), "Узел IDEF3", center, Math.max(w, 36), Math.max(h, 36), text));
                }
                case "actor" -> {
                    notation[3] = true;
                    // под фигурой актёра одна строка имени: имя из нескольких строк записывается в одну
                    result.add(centered(str(n, "id"), "Актёр", center, Math.max(w, 1), h, String.join(" ", text.split("\\s+"))));
                }
                case "text" -> {
                    boolean bold = flag(kw, "bold");
                    String lines = num(kw, "max_w", 0) > 0 ? wrap(text, num(kw, "max_w", 0), num(n, "fs", 7), bold) : text;
                    String ha = str(kw, "ha", "center");
                    // точка привязки надписи — у края её поля в модели
                    double ax = num(n, "x", 0) + (ha.equals("left") ? -(num(n, "w", 0) / 2 - 0.08)
                            : ha.equals("right") ? num(n, "w", 0) / 2 - 0.08 : 0);
                    double[] at = px(ax, num(n, "y", 0));
                    ImportNode node = result.text(ha.equals("left") ? "Текст (слева)" : ha.equals("right") ? "Текст (справа)" : "Text",
                            lines, at[0], at[1], ha, str(kw, "va", "center"));
                    node.bold = bold;
                    String id = str(n, "id");
                    if (!id.isEmpty()) {                 // связи могут выходить из надписи (управление, механизмы)
                        node.id = id;
                        result.byId.put(id, node);
                    }
                }
                default -> {
                    notation[0] |= kind.equals("idef0");
                    notation[1] |= kind.equals("dfd") || kind.equals("store") || kind.equals("ext");
                    notation[2] |= kind.equals("uob") || kind.equals("ref");
                    notation[3] |= kind.equals("ell");
                    String[] texts = Arrays.asList("dfd", "store", "idef0", "uob").contains(kind)
                            ? new String[]{text, str(kw, "num", "")} : new String[]{text};
                    ImportNode node = centered(str(n, "id"), typeOf(kind), center, w, h);
                    node.texts = texts;
                    node.bold = flag(kw, "bold");      // текст модели уже разбит на строки; фигура подгоняется под них
                    node.wrap = true;                  // ширина фигуры задана моделью: текст переносится по ней
                    result.add(node);
                }
            }
        }

        List<ImportNode> frames = new ArrayList<>();
        if (model.has("deco") && model.get("deco").isJsonArray()) {
            for (JsonElement element : model.getAsJsonArray("deco")) {
                JsonArray d = element.getAsJsonArray();
                String kind = str(d, 0);
                if (kind.equals("text")) {
                    double[] at = px(num(d, 1, 0), num(d, 2, 0));
                    String s = str(d, 3);
                    boolean bold = flag(d, 7), italic = flag(d, 8);
                    if (num(d, 11, 0) != 0) {       // повёрнутая надпись: поле разворачивается поперёк своего габарита
                        Font font = font(bold, italic);
                        double textW = TextMetrics.width(s, font, 0), textH = TextMetrics.height(s, font, 0, textW + 1);
                        ImportNode node = centered(null, "Текст (повёрнутый)", at, textH + 2 * PAD + MARGIN, textW + 2 * PAD + MARGIN, s);
                        node.bold = bold;
                        node.italic = italic;
                        result.add(node);
                        continue;
                    }
                    String lines = num(d, 9, 0) > 0 ? wrap(s, num(d, 9, 0), num(d, 4, 7), bold) : s;
                    ImportNode node = result.text("left".equals(str(d, 5)) ? "Текст (слева)" : "right".equals(str(d, 5)) ? "Текст (справа)" : "Text",
                            lines, at[0], at[1], str(d, 5), str(d, 6));
                    node.bold = bold;
                    node.italic = italic;
                } else if (kind.equals("frame")) {
                    double[] a = px(num(d, 1, 0), num(d, 2, 0)), b = px(num(d, 3, 0), num(d, 4, 0));
                    ImportNode frame = centered(null, flag(d, 6) ? "Пунктирная рамка" : "Рамка", new double[]{(a[0] + b[0]) / 2, (a[1] + b[1]) / 2},
                            Math.abs(b[0] - a[0]), Math.abs(b[1] - a[1]), str(d, 5));
                    frame.fit = false;
                    frames.add(frame);
                } else if (kind.equals("line")) {
                    double[] a = px(num(d, 1, 0), num(d, 3, 0)), b = px(num(d, 2, 0), num(d, 3, 0));
                    ImportLink line = result.link("Line", null, null, null);
                    line.fromPoint = new Point2D(a[0], a[1]);
                    line.toPoint = new Point2D(b[0], b[1]);
                }
            }
        }
        result.nodes.addAll(0, frames);          // рамки под узлами
        result.fit();

        // связи
        List<JsonObject> specs = new ArrayList<>();
        for (JsonElement element : model.getAsJsonArray("edges")) {
            JsonObject e = element.getAsJsonObject();
            List<double[]> pts = route(nodes, e);
            String type = edgeType(fileName, e, notation);
            ImportLink link = result.link(type, str(e, "a"), str(e, "b"), null);
            link.fromAnchor = anchor(str(e, "src"), num(e, "fsrc", 0.5));
            link.toAnchor = anchor(str(e, "dst"), num(e, "fdst", 0.5));
            if (ShapesFactory.isOrthogonal(type)) {
                for (int i = 1; i < pts.size() - 1; i++) {
                    double[] p = px(pts.get(i)[0], pts.get(i)[1]);
                    link.points.add(new Point2D(p[0], p[1]));
                }
            }
            link.texts[0] = num(e, "lmax", 0) > 0 ? wrap(str(e, "label"), num(e, "lmax", 0), num(e, "fs", 6.3), false) : str(e, "label");
            specs.add(e);
        }
        placeLabels(result, specs);
        return result;
    }

    private static String typeOf(String kind) {
        return switch (kind) {
            case "round", "term" -> "Терминатор";
            case "dfd" -> "Процесс DFD";
            case "store" -> "Накопитель данных";
            case "ext" -> "Внешняя сущность";
            case "idef0" -> "Работа IDEF0";
            case "uob" -> "Работа IDEF3";
            case "ell" -> "Вариант использования";
            case "diamond" -> "Решение";
            case "ref" -> "Референт";
            case "cyl" -> "Хранилище данных";
            default -> "Box";
        };
    }

    private static ImportNode centered(String id, String type, double[] center, double w, double h) {
        return new ImportNode(id, type, center[0] - w / 2, center[1] - h / 2, w, h);
    }

    private static ImportNode centered(String id, String type, double[] center, double w, double h, String text) {
        ImportNode node = centered(id, type, center, w, h);
        node.texts = new String[]{text};
        return node;
    }

    private static String baseName(String fileName) {
        if (fileName == null) {
            return "";
        }
        return fileName.replaceAll("(?i)\\.(json|dia|txt)$", "");
    }

    // ------------------------------------------------------------------ чтение JSON

    private static String str(JsonObject o, String key) {
        return o.has(key) && !o.get(key).isJsonNull() ? o.get(key).getAsString() : "";
    }

    private static String str(JsonObject o, String key, String fallback) {
        return o.has(key) && !o.get(key).isJsonNull() ? o.get(key).getAsString() : fallback;
    }

    private static double num(JsonObject o, String key, double fallback) {
        try {
            return o.get(key).getAsDouble();
        } catch (RuntimeException e) {             // нет поля, null или не число
            return fallback;
        }
    }

    private static boolean flag(JsonObject o, String key) {
        try {
            return o.get(key).getAsBoolean();
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static String str(JsonArray a, int index) {
        try {
            return a.get(index).isJsonNull() ? "" : a.get(index).getAsString();
        } catch (RuntimeException e) {
            return "";
        }
    }

    private static String str(JsonArray a, int index, String fallback) {
        String value = str(a, index);
        return value.isEmpty() ? fallback : value;
    }

    private static double num(JsonArray a, int index, double fallback) {
        try {
            return a.get(index).getAsDouble();
        } catch (RuntimeException e) {
            return fallback;
        }
    }

    private static boolean flag(JsonArray a, int index) {
        try {
            return a.get(index).getAsBoolean();
        } catch (RuntimeException e) {
            return false;
        }
    }

    // ------------------------------------------------------------------ координаты

    /** Координаты генератора (ось Y вверх) — в пиксели холста. */
    private static double[] px(double x, double y) {
        return new double[]{M + x * S, M - y * S};
    }

    /** Сторона и доля вдоль неё (в генераторе отсчитывается снизу или слева) — в якорь редактора (u, v). */
    private static Point2D anchor(String side, double f) {
        return switch (side) {
            case "W" -> new Point2D(0, Math.round((1 - f) * 10000) / 10000.0);
            case "E" -> new Point2D(1, Math.round((1 - f) * 10000) / 10000.0);
            case "N" -> new Point2D(Math.round(f * 10000) / 10000.0, 0);
            default -> new Point2D(Math.round(f * 10000) / 10000.0, 1);
        };
    }

    /** Точка на фигуре в координатах модели — как в генераторе рисунков. */
    private static double[] port(JsonObject n, String side, double f) {
        double x = num(n, "x", 0), y = num(n, "y", 0), w = num(n, "w", 0), h = num(n, "h", 0);
        double x0 = x - w / 2, y0 = y - h / 2, x1 = x + w / 2, y1 = y + h / 2;
        String kind = str(n, "kind");
        if (kind.equals("actor")) {                // линия цепляется к фигуре человечка
            if (side.equals("N") || side.equals("S")) {
                return new double[]{x0 + f * (x1 - x0), side.equals("N") ? y1 : y0};
            }
            double sc = n.has("kw") && n.get("kw").isJsonObject() ? num(n.getAsJsonObject("kw"), "sc", 0.95) : 0.95;
            double fy = -y1 + h - 0.95 * sc;
            return new double[]{side.equals("E") ? x1 : x0, -fy};
        }
        if (kind.equals("ell")) {                  // точка на границе эллипса
            double cx = x, cy = y, a = w / 2, b = h / 2;
            if (side.equals("E") || side.equals("W")) {
                double dy = (f - 0.5) * h;
                return new double[]{cx + (side.equals("E") ? 1 : -1) * a * Math.sqrt(Math.max(0, 1 - Math.pow(dy / b, 2))), cy + dy};
            }
            double dx = (f - 0.5) * w;
            return new double[]{cx + dx, cy + (side.equals("N") ? 1 : -1) * b * Math.sqrt(Math.max(0, 1 - Math.pow(dx / a, 2)))};
        }
        return switch (side) {
            case "N" -> new double[]{x0 + f * (x1 - x0), y1};
            case "S" -> new double[]{x0 + f * (x1 - x0), y0};
            case "E" -> new double[]{x1, y0 + f * (y1 - y0)};
            default -> new double[]{x0, y0 + f * (y1 - y0)};
        };
    }

    /** Ломаная под прямыми углами: между точками, разными по обеим осям, вставляется угол. */
    private static List<double[]> ortho(List<double[]> pts) {
        List<double[]> res = new ArrayList<>();
        res.add(pts.get(0));
        for (double[] b : pts.subList(1, pts.size())) {
            double[] a = res.get(res.size() - 1);
            if (Math.abs(a[0] - b[0]) > EPS && Math.abs(a[1] - b[1]) > EPS) {
                res.add(new double[]{b[0], a[1]});
            }
            res.add(b);
        }
        List<double[]> out = new ArrayList<>();
        for (double[] b : res) {
            if (out.size() >= 2) {
                double[] a = out.get(out.size() - 1), p = out.get(out.size() - 2);
                if ((Math.abs(p[0] - a[0]) < EPS && Math.abs(a[0] - b[0]) < EPS)
                        || (Math.abs(p[1] - a[1]) < EPS && Math.abs(a[1] - b[1]) < EPS)) {
                    out.remove(out.size() - 1);
                }
            }
            out.add(b);
        }
        return out;
    }

    /** Маршрут связи в координатах модели — теми же формулами, что в генераторе рисунков. */
    private static List<double[]> route(Map<String, JsonObject> nodes, JsonObject e) {
        JsonObject a = nodes.get(str(e, "a")), b = nodes.get(str(e, "b"));
        if (a == null || b == null) {
            throw new IllegalArgumentException("Связь «" + str(e, "label") + "» указывает на неизвестный узел");
        }
        double[] p0 = port(a, str(e, "src"), num(e, "fsrc", 0.5));
        double[] p1 = port(b, str(e, "dst"), num(e, "fdst", 0.5));
        JsonArray via = e.has("via") && e.get("via").isJsonArray() ? e.getAsJsonArray("via") : new JsonArray();
        if (via.size() > 0) {
            List<double[]> pts = new ArrayList<>();
            pts.add(p0);
            for (JsonElement point : via) {
                JsonArray p = point.getAsJsonArray();
                pts.add(new double[]{p.get(0).getAsDouble(), -p.get(1).getAsDouble()});
            }
            pts.add(p1);
            return ortho(pts);
        }
        double[] d0 = SIDE.getOrDefault(str(e, "src"), new double[]{0, 1});
        double[] d1 = SIDE.getOrDefault(str(e, "dst"), new double[]{0, 1});
        double st = num(e, "stub", 0);
        double hb = num(b, "h", 0) / 2, wb = num(b, "w", 0) / 2;
        boolean horizontalEnds = d0[0] != 0 && d1[0] != 0;
        boolean verticalEnds = d0[1] != 0 && d1[1] != 0;
        if (horizontalEnds) {                      // обе стороны горизонтальные
            boolean opposed = d0[0] == -d1[0] && (p1[0] - p0[0]) * d0[0] > 0;
            if (opposed && Math.abs(p1[1] - p0[1]) < EPS) {
                return List.of(p0, p1);
            }
            if (opposed) {
                double xm = (p0[0] + p1[0]) / 2;
                return List.of(p0, new double[]{xm, p0[1]}, new double[]{xm, p1[1]}, p1);
            }
            if (d0[0] == d1[0]) {
                double xo = d0[0] > 0 ? Math.max(p0[0], p1[0]) + st : Math.min(p0[0], p1[0]) - st;
                return List.of(p0, new double[]{xo, p0[1]}, new double[]{xo, p1[1]}, p1);
            }
            double x0 = p0[0] + d0[0] * st, x1 = p1[0] + d1[0] * st, ym = (p0[1] + p1[1]) / 2;
            return List.of(p0, new double[]{x0, p0[1]}, new double[]{x0, ym}, new double[]{x1, ym}, new double[]{x1, p1[1]}, p1);
        }
        if (verticalEnds) {                        // обе стороны вертикальные
            boolean opposed = d0[1] == -d1[1] && (p1[1] - p0[1]) * d0[1] > 0;
            if (opposed && Math.abs(p1[0] - p0[0]) < EPS) {
                return List.of(p0, p1);
            }
            if (opposed) {
                double ym = (p0[1] + p1[1]) / 2;
                return List.of(p0, new double[]{p0[0], ym}, new double[]{p1[0], ym}, p1);
            }
            if (d0[1] == d1[1]) {
                double yo = d0[1] > 0 ? Math.max(p0[1], p1[1]) + st : Math.min(p0[1], p1[1]) - st;
                return List.of(p0, new double[]{p0[0], yo}, new double[]{p1[0], yo}, p1);
            }
            double y0 = p0[1] + d0[1] * st, y1 = p1[1] + d1[1] * st, xm = (p0[0] + p1[0]) / 2;
            return List.of(p0, new double[]{p0[0], y0}, new double[]{xm, y0}, new double[]{xm, y1}, new double[]{p1[0], y1}, p1);
        }
        if (d0[0] != 0) {                          // старт горизонтальный, финиш вертикальный
            if ((p1[0] - p0[0]) * d0[0] > 0 && (p0[1] - p1[1]) * d1[1] > 0) {
                return List.of(p0, new double[]{p1[0], p0[1]}, p1);
            }
            double ax = p0[0] + d0[0] * st, yy = p1[1] + d1[1] * (hb + st);
            return List.of(p0, new double[]{ax, p0[1]}, new double[]{ax, yy}, new double[]{p1[0], yy}, p1);
        }
        // старт вертикальный, финиш горизонтальный
        if ((p1[1] - p0[1]) * d0[1] > 0 && (p0[0] - p1[0]) * d1[0] > 0) {
            return List.of(p0, new double[]{p0[0], p1[1]}, p1);
        }
        double ay = p0[1] + d0[1] * st, xx = p1[0] + d1[0] * (wb + st);
        return List.of(p0, new double[]{p0[0], ay}, new double[]{xx, ay}, new double[]{xx, p1[1]}, p1);
    }

    /** Вид связи по нотации: имя файла говорит о ней прямо, иначе — по фигурам узлов. */
    private static String edgeType(String fileName, JsonObject e, boolean[] notation) {
        String name = fileName == null ? "" : fileName.toLowerCase();
        boolean idef0 = name.contains("idef0"), dfd = name.contains("dfd"), idef3 = name.contains("idef3"), usecase = name.contains("usecase");
        if (!(idef0 || dfd || idef3 || usecase)) {
            idef0 = notation[0];
            dfd = notation[1];
            idef3 = notation[2];
            usecase = notation[3];
        }
        boolean both = flag(e, "both"), dashed = flag(e, "dashed");
        String bidirectional = "Ортогональная стрелка (двусторонняя)";
        if (idef0) {
            return both ? bidirectional : "Дуга IDEF0";
        }
        if (dfd) {
            return both ? bidirectional : "Поток данных DFD";
        }
        if (idef3) {
            return dashed ? "Непрямая связь IDEF3" : "Связь предшествования IDEF3";
        }
        return dashed ? "Пунктирная стрелка" : "Arrow";
    }

    private static Font font(boolean bold, boolean italic) {
        return Font.font("Arial", bold ? FontWeight.BOLD : FontWeight.NORMAL, italic ? FontPosture.ITALIC : FontPosture.REGULAR, FONT);
    }

    /** Перенос строк генератора записки (figlib.wrap): по ширине в сантиметрах, шрифт Arial. */
    private static String wrap(String s, double maxWidth, double fontSize, boolean bold) {
        if (s == null || maxWidth <= 0) {
            return s == null ? "" : s;
        }
        Font font = Font.font("Arial", bold ? FontWeight.BOLD : FontWeight.NORMAL, fontSize);
        StringBuilder out = new StringBuilder();
        for (String para : s.split("\n", -1)) {
            String line = "";
            for (String word : para.split(" ", -1)) {
                String candidate = line.isEmpty() ? word : line + " " + word;
                if (TextMetrics.width(candidate, font, 0) / 72.0 * 2.54 <= maxWidth || line.isEmpty()) {
                    line = candidate;
                } else {
                    out.append(line).append('\n');
                    line = word;
                }
            }
            out.append(line).append('\n');
        }
        return out.substring(0, out.length() - 1);
    }

    // ------------------------------------------------------------------ подписи связей

    /**
     * Подписи, у которых положение задано в модели (lpos — точка в сантиметрах, ось Y вниз), сдвигаются
     * от автоматического положения редактора до заданного; наложившиеся подписи разводятся.
     */
    private static void placeLabels(ImportModel model, List<JsonObject> specs) {
        Diagram scratch = new Diagram(model.name);
        scratch.restore(model.toMemento());
        List<DiagramConnector> connectors = new ArrayList<>();
        for (DiagramElement element : scratch.getElements()) {
            if (element instanceof DiagramConnector connector) {
                connectors.add(connector);
            }
        }
        if (connectors.size() != specs.size()) {
            return;
        }
        List<ImportLink> placed = new ArrayList<>();
        List<double[]> boxes = new ArrayList<>();
        for (int i = 0; i < connectors.size(); i++) {
            JsonObject e = specs.get(i);
            if (!e.has("lpos") || e.get("lpos").isJsonNull() || !e.get("lpos").isJsonArray()) {
                continue;
            }
            LinkTextShape main = labelShape(connectors.get(i));
            if (main == null || main.getText().isEmpty()) {
                continue;
            }
            LinkTextShape.HAlign h = main.getHAlign();
            LinkTextShape.VAlign v = main.getVAlign();
            if (h == LinkTextShape.HAlign.LEFT && v == LinkTextShape.VAlign.CENTER) {
                continue;                          // подпись стоит сбоку от вертикального участка: редактор сам знает где
            }
            String text = main.getText();
            double w = LinkTextShape.widthOf(text), hText = LinkTextShape.heightOf(text);
            JsonArray lpos = e.getAsJsonArray("lpos");
            // lpos задано в сантиметрах модели, но с осью Y вниз — в отличие от координат узлов
            double[] at = {M + lpos.get(0).getAsDouble() * S, M + lpos.get(1).getAsDouble() * S};
            String ha = str(e, "lha", "center"), va = str(e, "lva", "center");
            double left = at[0] - (ha.equals("left") ? 0 : ha.equals("right") ? w : w / 2);
            double bottom = at[1] + (va.equals("bottom") ? 0 : va.equals("top") ? hText : hText / 2);
            Point2D auto = main.getAnchor();
            double autoLeft = auto.getX() - (h == LinkTextShape.HAlign.LEFT ? 0 : h == LinkTextShape.HAlign.RIGHT ? w : w / 2);
            double autoBottom = auto.getY() + (v == LinkTextShape.VAlign.TOP ? -hText : v == LinkTextShape.VAlign.CENTER ? -hText / 2 : 0);
            ImportLink link = model.links.get(i);
            link.offsets[0][0] = ImportModel.round(left - autoLeft);
            link.offsets[0][1] = ImportModel.round(bottom - autoBottom);
            boxes.add(new double[]{left, bottom - hText, w, hText});
            placed.add(link);
        }
        separate(placed, boxes);
    }

    private static LinkTextShape labelShape(DiagramConnector connector) {
        for (Shape shape : connector.getShape()) {
            if (shape instanceof LinkTextShape text && text.getIndex() == 0) {
                return text;
            }
        }
        return null;
    }

    /** Пересекаются ли прямоугольники [x, y, ширина, высота] с учётом просвета. */
    private static boolean overlaps(double[] a, double[] b) {
        return a[0] - LABEL_GAP < b[0] + b[2] + LABEL_GAP && b[0] - LABEL_GAP < a[0] + a[2] + LABEL_GAP
                && a[1] - LABEL_GAP < b[1] + b[3] + LABEL_GAP && b[1] - LABEL_GAP < a[1] + a[3] + LABEL_GAP;
    }

    /**
     * Положение подписей в модели задано вручную, и две подписи могут наложиться (шрифт редактора другой).
     * Наложившаяся подпись сдвигается на минимальное расстояние — вниз, вверх, вправо или влево, туда, где свободно.
     */
    private static void separate(List<ImportLink> links, List<double[]> boxes) {
        for (int i = 0; i < links.size(); i++) {
            double[] box = boxes.get(i);
            for (int attempt = 0; attempt < 8; attempt++) {
                double[] hit = null;
                for (int j = 0; j < i; j++) {
                    if (overlaps(box, boxes.get(j))) {
                        hit = boxes.get(j);
                        break;
                    }
                }
                if (hit == null) {
                    break;
                }
                double ox = Math.min(box[0] + box[2], hit[0] + hit[2]) - Math.max(box[0], hit[0]) + 2 * LABEL_GAP;
                double oy = Math.min(box[1] + box[3], hit[1] + hit[3]) - Math.max(box[1], hit[1]) + 2 * LABEL_GAP;
                List<double[]> moves = new ArrayList<>();
                moves.add(new double[]{oy + 0.5, 0, oy + 0.5});
                moves.add(new double[]{oy + 0.5, 0, -(oy + 0.5)});
                moves.add(new double[]{ox + 0.5, ox + 0.5, 0});
                moves.add(new double[]{ox + 0.5, -(ox + 0.5), 0});
                moves.sort(Comparator.comparingDouble((double[] m) -> m[0]).thenComparingDouble(m -> m[1]).thenComparingDouble(m -> m[2]));
                double dx = 0, dy = oy + 0.5;      // вокруг всё занято: вниз, под нижнюю подпись
                boolean found = false;
                for (double[] move : moves) {
                    double[] trial = {box[0] + move[1], box[1] + move[2], box[2], box[3]};
                    boolean free = true;
                    for (int j = 0; j < i; j++) {
                        free &= !overlaps(trial, boxes.get(j));
                    }
                    if (free) {
                        dx = move[1];
                        dy = move[2];
                        found = true;
                        break;
                    }
                }
                if (!found) {
                    dx = 0;
                }
                ImportLink link = links.get(i);
                link.offsets[0][0] = ImportModel.round(link.offsets[0][0] + dx);
                link.offsets[0][1] = ImportModel.round(link.offsets[0][1] + dy);
                box[0] += dx;
                box[1] += dy;
            }
        }
    }
}
