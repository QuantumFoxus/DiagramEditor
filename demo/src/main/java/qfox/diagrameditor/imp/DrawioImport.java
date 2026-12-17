package qfox.diagrameditor.imp;

import java.io.ByteArrayOutputStream;
import java.io.StringReader;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

import javax.xml.parsers.DocumentBuilderFactory;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

import javafx.geometry.Point2D;

import qfox.diagrameditor.elementShapes.LinkTextShape;
import qfox.diagrameditor.elementShapes.ShapesFactory;

/**
 * Импорт файлов draw.io (.drawio, .xml): обычных и сжатых. Положения узлов и маршруты связей
 * переносятся как есть; формы draw.io заменяются близкими фигурами редактора.
 */
final class DrawioImport {

    /** Файлы draw.io нарисованы мелким шрифтом: геометрия берётся с запасом, чтобы надписи редактора помещались в фигурах. */
    private static final double SCALE = 1.3;

    private static final Pattern STORE = Pattern.compile("^(\\S+)\\s{2,}(.*)$", Pattern.DOTALL);
    private static final Pattern NUMBER_AT_END = Pattern.compile("(?i)<br\\s*/?>\\s*<br\\s*/?>\\s*([^<]*)$");
    private static final Pattern NUMBER_AT_START = Pattern.compile("(?i)^\\s*([^<]*?)\\s*<hr\\s*/?>\\s*(.*)$", Pattern.DOTALL);
    private static final Pattern HTML_ENTITY = Pattern.compile("&(?!(amp|lt|gt|quot|apos|#\\d+|#x[0-9a-fA-F]+);)");
    private static final Pattern ATTRIBUTE = Pattern.compile("\"([^\"]*)\"");

    private DrawioImport() {
    }

    /** Ячейка draw.io до преобразования. */
    private static final class Cell {
        String id, value, style, parent, source, target;
        boolean vertex, edge, placed;
        double x, y, w, h;
        double exitX, exitY, entryX, entryY;        // положения концов в долях стороны; заданы, если hasExit / hasEntry
        boolean hasExit, hasEntry;
        double labelX, labelY;                      // подпись-потомок: положение вдоль связи (−1…1) и отступ
        final List<Point2D> points = new ArrayList<>();
        Point2D sourcePoint, targetPoint;
        Cell label;
        final Map<String, String> st = new HashMap<>();
    }

    static ImportModel parse(String text, String name) {
        Element root = graphModel(text);
        double fileFont = fontSize(root);
        Map<String, Cell> byId = new LinkedHashMap<>();
        List<Cell> order = new ArrayList<>();
        NodeList cells = root.getElementsByTagName("mxCell");
        for (int i = 0; i < cells.getLength(); i++) {
            Element el = (Element) cells.item(i);
            Cell c = new Cell();
            c.id = attr(el, "id");
            c.value = attr(el, "value");
            c.style = attr(el, "style");
            c.parent = attr(el, "parent");
            c.source = attr(el, "source");
            c.target = attr(el, "target");
            c.vertex = "1".equals(attr(el, "vertex"));
            c.edge = "1".equals(attr(el, "edge"));
            readStyle(c);
            readGeometry(el, c);
            byId.put(c.id, c);
            order.add(c);
        }
        for (Cell c : order) {
            Cell parent = byId.get(c.parent);
            if (c.vertex && parent != null && parent.edge) {
                parent.label = c;                // x и y подписи заданы относительно связи
                parent.labelX = c.x + c.labelX;
                parent.labelY = c.y + c.labelY;
            }
        }

        // по квадрату с жирной подписью или ссылке (референту) узнаётся IDEF3: та же форма, что у работы IDEF0
        boolean idef3 = name != null && name.contains("idef3");
        for (Cell c : order) {
            idef3 |= c.vertex && ("16".equals(c.st.get("arcSize"))
                    || ("1".equals(c.st.get("fontStyle")) && c.w <= 40 && c.h <= 40 && !c.st.containsKey("strokeWidth")));
        }

        ImportModel model = new ImportModel(name);
        model.fontSize = fileFont;
        List<ImportNode> frames = new ArrayList<>();
        Map<String, ImportNode> nodes = new HashMap<>();
        boolean idef0 = false, dfd = false, usecase = false;
        for (Cell c : order) {
            Cell parent = byId.get(c.parent);
            if (!c.vertex || (parent != null && parent.edge)) {
                continue;
            }
            absolutize(c, byId);
            ImportNode node = createNode(c, idef3);
            if (node == null) {
                continue;
            }
            idef0 |= node.type.equals("Работа IDEF0");
            dfd |= node.type.equals("Процесс DFD");
            usecase |= node.type.equals("Актёр") || node.type.equals("Вариант использования");
            if (node.type.endsWith("рамка")) {
                frames.add(node);
            } else {
                model.add(node);
            }
            nodes.put(c.id, node);
        }
        model.nodes.addAll(0, frames);          // рамки под узлами
        model.fit();

        for (Cell c : order) {
            if (!c.edge) {
                continue;
            }
            Cell parent = byId.get(c.parent);
            // связь может выходить из точки своего родителя
            if (c.source == null && parent != null && parent.vertex) {
                c.source = parent.id;
            }
            if (c.target == null && parent != null && parent.vertex) {
                c.target = parent.id;
            }
            Cell a = byId.get(c.source), b = byId.get(c.target);
            ImportNode from = a == null ? null : nodes.get(a.id), to = b == null ? null : nodes.get(b.id);
            boolean startHead = arrow(c.st.get("startArrow"), false), endHead = arrow(c.st.get("endArrow"), true);
            boolean swap = startHead && !endHead;          // наконечник только у начала: связь разворачивается
            if (swap) {
                ImportNode change = from;
                from = to;
                to = change;
            }
            String type = edgeType(c, idef0, dfd, idef3, usecase);
            String label = labelOf(c);
            ImportLink link = model.link(type, from == null ? null : from.id, to == null ? null : to.id, label);
            Point2D exit = c.hasExit ? new Point2D(c.exitX, c.exitY) : null, entry = c.hasEntry ? new Point2D(c.entryX, c.entryY) : null;
            Point2D freeFrom = c.sourcePoint != null ? scaled(c.sourcePoint) : center(from), freeTo = c.targetPoint != null ? scaled(c.targetPoint) : center(to);
            List<Point2D> points = new ArrayList<>();
            if (ShapesFactory.isOrthogonal(type)) {
                for (Point2D p : c.points) {
                    points.add(scaled(p));
                }
            }
            if (swap) {
                Point2D change = exit;
                exit = entry;
                entry = change;
                change = freeFrom;
                freeFrom = freeTo;
                freeTo = change;
                Collections.reverse(points);
            }
            link.fromAnchor = exit;
            link.toAnchor = entry;
            link.fromPoint = freeFrom;
            link.toPoint = freeTo;
            link.points.addAll(points);
            placeEdgeLabel(c, link, label);
        }
        LayeredLayout.face(model);               // концы без заданных сторон — на обращённые стороны узлов
        return model;
    }

    // ------------------------------------------------------------------ файл

    /**
     * Значения атрибутов в файлах draw.io нередко содержат разметку в чистом виде ({"<br>"} внутри value)
     * и ссылки на сущности HTML, которых нет в XML (&nbsp;). Внутри кавычек они экранируются, чтобы файл
     * разобрался как XML, а разметка вернулась в текст значений.
     */
    private static String repair(String xml) {
        Matcher attributes = ATTRIBUTE.matcher(xml);
        StringBuilder out = new StringBuilder(xml.length() + 64);
        while (attributes.find()) {
            String value = HTML_ENTITY.matcher(attributes.group(1)).replaceAll("&amp;").replace("<", "&lt;");
            attributes.appendReplacement(out, Matcher.quoteReplacement("\"" + value + "\""));
        }
        attributes.appendTail(out);
        return out.toString();
    }

    /** Размер шрифта, которым нарисованы надписи файла: самый частый fontSize у фигур (12, если не задан). */
    static double fontSize(String text) {
        return fontSize(graphModel(text));
    }

    private static double fontSize(Element root) {
        Map<String, Integer> counts = new HashMap<>();
        NodeList cells = root.getElementsByTagName("mxCell");
        for (int i = 0; i < cells.getLength(); i++) {
            Element cell = (Element) cells.item(i);
            String style = attr(cell, "style");
            if (style == null || !"1".equals(attr(cell, "vertex"))) {
                continue;                      // шрифт связей и подписей не задаёт шрифт схемы
            }
            for (String part : style.split(";")) {
                String s = part.trim();
                if (s.startsWith("fontSize=")) {
                    counts.merge(s.substring("fontSize=".length()), 1, Integer::sum);
                }
            }
        }
        double best = 12;
        int max = 0;
        for (Map.Entry<String, Integer> e : counts.entrySet()) {
            if (e.getValue() > max) {
                max = e.getValue();
                try {
                    best = Double.parseDouble(e.getKey());
                } catch (NumberFormatException ex) {
                    // не число — пропускаем
                }
            }
        }
        return best;
    }

    /** Модель графа: из обычного файла или из сжатой страницы (base64 + deflate). */
    private static Element graphModel(String text) {
        try {
            Document document = parse(repair(text));
            NodeList models = document.getElementsByTagName("mxGraphModel");
            if (models.getLength() > 0) {
                return (Element) models.item(0);
            }
            NodeList diagrams = document.getElementsByTagName("diagram");
            for (int i = 0; i < diagrams.getLength(); i++) {
                String data = diagrams.item(i).getTextContent().trim();
                if (data.isEmpty()) {
                    continue;
                }
                models = parse(repair(inflate(data))).getElementsByTagName("mxGraphModel");
                if (models.getLength() > 0) {
                    return (Element) models.item(0);
                }
            }
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("Файл draw.io не разобран: " + e.getMessage(), e);
        }
        throw new IllegalArgumentException("В файле нет схемы draw.io");
    }

    private static Document parse(String xml) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        // внешние сущности и DTD не загружаются: файл схемы не должен обращаться к сети
        for (String feature : new String[]{"http://apache.org/xml/features/disallow-doctype-decl",
                "http://xml.org/sax/features/external-general-entities", "http://xml.org/sax/features/external-parameter-entities"}) {
            try {
                factory.setFeature(feature, true);
            } catch (javax.xml.parsers.ParserConfigurationException e) {
                // сборка парсера без этой настройки: остальные защиты остаются в силе
            }
        }
        factory.setXIncludeAware(false);
        factory.setExpandEntityReferences(false);
        return factory.newDocumentBuilder().parse(new InputSource(new StringReader(xml)));
    }

    private static String inflate(String data) throws DataFormatException {
        byte[] raw = java.util.Base64.getDecoder().decode(URLDecoder.decode(data, StandardCharsets.UTF_8));
        Inflater inflater = new Inflater(true);
        inflater.setInput(raw);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[16384];
        try {
            while (!inflater.finished()) {
                int n = inflater.inflate(buffer);
                if (n == 0) {
                    break;
                }
                out.write(buffer, 0, n);
            }
        } finally {
            inflater.end();
        }
        return out.toString(StandardCharsets.UTF_8);
    }

    private static String attr(Element el, String name) {
        String value = el.getAttribute(name);
        return value.isEmpty() ? null : value;
    }

    private static double num(Element el, String name, double fallback) {
        try {
            return Double.parseDouble(el.getAttribute(name));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static void readStyle(Cell c) {
        if (c.style == null) {
            return;
        }
        for (String part : c.style.split(";")) {
            int eq = part.indexOf('=');
            String key = eq < 0 ? part.trim() : part.substring(0, eq).trim();
            String value = eq < 0 ? "" : part.substring(eq + 1).trim();
            if (!key.isEmpty()) {
                c.st.put(key, value);
            }
        }
        if (c.st.containsKey("exitX")) {
            c.hasExit = true;
            c.exitX = number(c.st.get("exitX"), 0.5);
            c.exitY = number(c.st.get("exitY"), 0.5);
        }
        if (c.st.containsKey("entryX")) {
            c.hasEntry = true;
            c.entryX = number(c.st.get("entryX"), 0.5);
            c.entryY = number(c.st.get("entryY"), 0.5);
        }
    }

    private static double number(String value, double fallback) {
        try {
            return Double.parseDouble(value);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static void readGeometry(Element el, Cell c) {
        NodeList geometries = el.getElementsByTagName("mxGeometry");
        if (geometries.getLength() == 0) {
            return;
        }
        Element geometry = (Element) geometries.item(0);
        c.x = num(geometry, "x", 0);
        c.y = num(geometry, "y", 0);
        c.w = num(geometry, "width", 0);
        c.h = num(geometry, "height", 0);
        NodeList points = geometry.getElementsByTagName("mxPoint");
        for (int i = 0; i < points.getLength(); i++) {
            Element p = (Element) points.item(i);
            Point2D point = new Point2D(num(p, "x", 0), num(p, "y", 0));
            String as = p.getAttribute("as");
            if (as.equals("sourcePoint")) {
                c.sourcePoint = point;
            } else if (as.equals("targetPoint")) {
                c.targetPoint = point;
            } else if (as.equals("offset")) {
                c.labelX += point.getX();
                c.labelY += point.getY();
            } else {
                c.points.add(point);
            }
        }
    }

    /** Координаты ячейки — от корневого слоя: вклад родителя прибавляется. */
    private static void absolutize(Cell c, Map<String, Cell> byId) {
        if (c.placed) {
            return;
        }
        c.placed = true;
        Cell parent = byId.get(c.parent);
        if (parent != null && parent.vertex) {
            absolutize(parent, byId);
            c.x += parent.x;
            c.y += parent.y;
        }
    }

    private static Point2D scaled(Point2D p) {
        return p == null ? null : new Point2D(p.getX() * SCALE, p.getY() * SCALE);
    }

    private static Point2D center(ImportNode node) {
        return node == null ? new Point2D(0, 0) : new Point2D(node.cx(), node.cy());
    }

    // ------------------------------------------------------------------ узлы

    private static String html(String value) {
        String t = value == null ? "" : value.replace("\u00a0", " ").replace("&nbsp;", " ");
        t = t.replaceAll("(?i)<br\\s*/?>", "\n").replaceAll("<[^>]+>", "");
        StringBuilder out = new StringBuilder();
        for (String line : t.split("\n", -1)) {
            String s = line.trim();
            if (!s.isEmpty()) {
                if (out.length() > 0) {
                    out.append('\n');
                }
                out.append(s);
            }
        }
        return out.toString();
    }

    private static boolean isFrame(Cell c) {
        boolean outline = "none".equals(c.st.get("fillColor"));
        boolean caption = !c.st.containsKey("fontSize") && "top".equals(c.st.get("verticalAlign"))
                && !c.st.containsKey("text") && !c.st.containsKey("shape");
        return (outline || caption) && c.value != null && !c.value.isBlank() && c.w > 60 && c.h > 40;
    }

    /** Фигура редактора для ячейки; null — ячейка не является элементом схемы. */
    private static ImportNode createNode(Cell c, boolean idef3) {
        Map<String, String> st = c.st;
        if (st.containsKey("layer")) {
            return null;
        }
        String shape = st.getOrDefault("shape", "");
        String value = html(c.value);
        int fontStyle = (int) number(st.getOrDefault("fontStyle", "0"), 0);
        String type;
        String[] texts;
        boolean fit = true, dashed = false;
        double w = Math.max(c.w, 1) * SCALE, h = Math.max(c.h, 1) * SCALE;
        double x = c.x * SCALE, y = c.y * SCALE;

        if (st.containsKey("text")) {
            type = "left".equals(st.get("align")) ? "Текст (слева)" : "right".equals(st.get("align")) ? "Текст (справа)" : "Text";
            texts = new String[]{value};
        } else if (isFrame(c)) {
            dashed = "1".equals(st.get("dashed"));
            type = dashed ? "Пунктирная рамка" : "Рамка";
            texts = new String[]{value};       // рамка может подрасти, если её название не помещается в полосу заголовка
        } else if (shape.equals("umlActor")) {
            // у актёра draw.io габарит — одна фигура; в редакторе под ней ещё строка имени
            type = "Актёр";
            texts = new String[]{value.replace('\n', ' ')};
            h = Math.max(h, 60) * 1.25;
            w = Math.max(w, 40);
            x += c.w * SCALE / 2 - w / 2;
        } else if (shape.equals("partialRectangle")) {
            Matcher m = STORE.matcher(value);
            type = "Накопитель данных";
            texts = m.matches() ? new String[]{m.group(2).trim(), m.group(1)} : new String[]{value, ""};
        } else if (shape.equals("cylinder3") || shape.equals("cylinder") || shape.equals("datastore")) {
            type = "Хранилище данных";
            texts = new String[]{value};
        } else if (shape.equals("parallelogram")) {
            type = "Данные";
            texts = new String[]{value};
        } else if (shape.equals("hexagon")) {
            type = "Подготовка";
            texts = new String[]{value};
        } else if (shape.equals("document")) {
            type = "Документ";
            texts = new String[]{value};
        } else if (shape.equals("module")) {
            type = "Компонент";
            texts = new String[]{value};
        } else if (shape.equals("cube")) {
            type = "Узел (3D)";
            texts = new String[]{"«device»", value};
        } else if (shape.equals("note")) {
            type = "Заметка";
            texts = new String[]{value};
        } else if (shape.equals("umlLifeline")) {
            type = "Линия жизни";
            texts = new String[]{value};
        } else if (st.containsKey("rhombus")) {
            type = "Решение";
            texts = new String[]{value};
        } else if (st.containsKey("ellipse")) {
            boolean point = Math.max(c.w, c.h) <= 18 && value.isEmpty();
            type = point ? "Точка ветвления" : "Вариант использования";
            texts = point ? new String[0] : new String[]{value};
        } else if (st.containsKey("swimlane")) {
            type = "Блок с заголовком";
            texts = new String[]{value, ""};
        } else if ("50".equals(st.get("arcSize")) || "12".equals(st.get("arcSize"))) {
            type = "Терминатор";
            texts = new String[]{value};
        } else if ("14".equals(st.get("arcSize")) && c.value != null && c.value.toLowerCase().contains("<hr")) {
            Matcher m = NUMBER_AT_START.matcher(c.value);
            type = "Процесс DFD";
            texts = m.matches() ? new String[]{html(m.group(2)), html(m.group(1))} : new String[]{value, ""};
        } else if ("2".equals(st.get("strokeWidth")) && st.containsKey("fillColor")) {
            type = "Внешняя сущность";
            texts = new String[]{value};
        } else if ("16".equals(st.get("arcSize"))) {
            type = "Референт";
            texts = new String[]{value};
        } else if (c.w <= 14 && c.h <= 14 && value.isEmpty()) {
            type = "Точка ветвления";
            texts = new String[0];
            x += w / 2 - 5;                    // в файле это крошечная ячейка-отметка; в редакторе — квадрат 10×10
            y += h / 2 - 5;
            w = 10;
            h = 10;
        } else if ((fontStyle & 1) != 0 && c.w <= 40 && c.h <= 40 && !st.containsKey("fillColor")) {
            type = "Узел IDEF3";
            texts = new String[]{value};
        } else {
            // название и номер работы в нижнем углу: одна и та же форма у IDEF0 и IDEF3
            Matcher m = NUMBER_AT_END.matcher(c.value == null ? "" : c.value);
            if (m.find()) {
                type = idef3 ? "Работа IDEF3" : "Работа IDEF0";
                texts = new String[]{html(c.value.substring(0, m.start())), html(m.group(1))};
            } else {
                type = "Box";
                texts = new String[]{value};
            }
        }
        ImportNode node = new ImportNode(c.id, type, x, y, w, h);
        node.texts = texts;
        node.bold = (fontStyle & 1) != 0 && !type.equals("Узел IDEF3");
        node.italic = (fontStyle & 2) != 0;
        node.fit = fit;
        node.wrap = fit;                  // ширина ячейки задана файлом: текст переносится по ней
        return node;
    }

    // ------------------------------------------------------------------ связи

    /** Наконечник у начала или конца связи: в draw.io по умолчанию он есть только у конца (endArrow), у начала — none. */
    private static boolean arrow(String value, boolean byDefault) {
        return value == null ? byDefault : !value.equals("none");
    }

    private static String labelOf(Cell c) {
        if (c.value != null && !c.value.isBlank()) {
            return html(c.value);
        }
        return c.label == null ? "" : html(c.label.value);
    }

    /** Вид связи: по обозначению в файле и по нотации, в которой выдержана схема. */
    private static String edgeType(Cell c, boolean idef0, boolean dfd, boolean idef3, boolean usecase) {
        boolean dashed = "1".equals(c.st.get("dashed"));
        boolean startHead = arrow(c.st.get("startArrow"), false), endHead = arrow(c.st.get("endArrow"), true);
        boolean both = startHead && endHead, none = !startHead && !endHead;
        if (idef0 || dfd) {
            return both ? "Ортогональная стрелка (двусторонняя)" : idef0 ? "Дуга IDEF0" : "Поток данных DFD";
        }
        if (idef3) {
            return dashed ? "Непрямая связь IDEF3" : "Связь предшествования IDEF3";
        }
        if (usecase) {
            return dashed ? "Пунктирная стрелка" : "Arrow";
        }
        if (c.st.getOrDefault("edgeStyle", "").contains("orthogonal") || both) {
            return both ? "Ортогональная стрелка (двусторонняя)" : none ? "Ортогональная линия"
                    : dashed ? "Ортогональная пунктирная стрелка" : "Ортогональная стрелка";
        }
        if (none) {
            return dashed ? "Dashed Line" : "Line";
        }
        return dashed ? "Пунктирная стрелка" : "Arrow";
    }

    /** Подпись на связи: в середине — по центру линии, ближе к концам — у начала или у конца. */
    private static void placeEdgeLabel(Cell c, ImportLink link, String label) {
        if (label.isEmpty() || c.label == null) {
            return;
        }
        double offset = c.labelY * SCALE;
        if (Math.abs(c.labelX) <= 0.4) {
            link.offsets[0][1] = offset + LinkTextShape.heightOf(label) / 2 + 3;
        } else if (c.labelX < 0) {
            link.texts[1] = label;
            link.texts[0] = "";
            link.offsets[1][1] = offset;
        } else {
            link.texts[2] = label;
            link.texts[0] = "";
            link.offsets[2][1] = offset;
        }
    }
}
