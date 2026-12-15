package qfox.diagrameditor.imp;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javafx.geometry.Point2D;

import qfox.diagrameditor.arrange.OrthoRouter;
import qfox.diagrameditor.elementShapes.LinkTextShape;
import qfox.diagrameditor.elementShapes.ShapesFactory;
import qfox.diagrameditor.elementShapes.TextMetrics;

/** Импорт описаний Mermaid (.mmd): блок-схемы и построенные на их синтаксисе схемы — с автоматической раскладкой. */
final class MermaidImport {

    private MermaidImport() {
    }

    /** Читает текст Mermaid и собирает схему; type — по ключевому слову первой строки. */
    static ImportModel parse(String text, String name) {
        List<String> lines = new ArrayList<>();
        boolean front = false;
        for (String raw : text.replace("\uFEFF", "").split("\r?\n", -1)) {
            String line = raw.replace('\t', ' ').trim();
            if (line.equals("---")) {
                front = !front;
                continue;
            }
            if (front || line.isEmpty() || line.startsWith("%%")) {
                continue;
            }
            lines.add(line);
        }
        if (lines.isEmpty()) {
            throw new IllegalArgumentException("В файле нет описания диаграммы");
        }
        String head = firstWord(lines.get(0));
        if (head.equals("flowchart") || head.equals("graph")) {
            return flow(lines, name);
        }
        if (head.equals("sequenceDiagram")) {
            return MermaidUml.sequence(lines, name);
        }
        if (head.startsWith("stateDiagram")) {
            return MermaidUml.state(lines, name);
        }
        if (head.equals("classDiagram")) {
            return MermaidUml.classes(lines, name);
        }
        if (head.equals("erDiagram")) {
            return MermaidUml.er(lines, name);
        }
        throw new IllegalArgumentException("Неизвестный тип диаграммы Mermaid: «" + lines.get(0) + "». "
                + "Поддерживаются flowchart, sequenceDiagram, stateDiagram, classDiagram и erDiagram.");
    }

    static String firstWord(String line) {
        String[] parts = line.split("[\\s{(]", 2);
        return parts[0];
    }

    /** Надпись и её начертание. */
    record Text(String value, boolean bold, boolean italic) {
    }

    private static final Pattern WRAPPED = Pattern.compile("(?is)^<(b|strong|i|em)>(.*)</\\1>$");

    /** Текст в кавычках или без них: разметка HTML превращается в строки, начертание — во флажки. */
    static Text cleanText(String raw) {
        String t = raw.trim();
        if (t.length() >= 2 && ((t.startsWith("\"") && t.endsWith("\"")) || (t.startsWith("'") && t.endsWith("'")))) {
            t = t.substring(1, t.length() - 1);
        }
        boolean bold = false, italic = false;
        while (true) {
            Matcher m = WRAPPED.matcher(t);
            if (!m.matches()) {
                break;
            }
            String tag = m.group(1).toLowerCase();
            bold |= tag.equals("b") || tag.equals("strong");
            italic |= tag.equals("i") || tag.equals("em");
            t = m.group(2).trim();
        }
        t = t.replaceAll("(?i)<br\\s*/?>", "\n")
                .replaceAll("(?i)<hr\\s*/?>", "\n")
                .replace("#quot;", "\"").replace("&quot;", "\"").replace("&nbsp;", " ")
                .replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
                .replace("&laquo;", "«").replace("&raquo;", "»").replace("&mdash;", "—")
                .replaceAll("<[^>]+>", "").trim();
        return new Text(t, bold, italic);
    }

    // ------------------------------------------------------------------ блок-схема (flowchart)

    /** Нотация, к которой относится блок-схемное описание. */
    private static final int GOST = 0, ACTIVITY = 1, DFD = 2, DEPLOYMENT = 3, CHEN = 4, COMPONENTS = 5, GENERIC = 6;

    private static final Set<String> IGNORED = Set.of("direction", "style", "classDef", "class", "click", "linkStyle",
            "fontawesome", "schema", "init", "config", "frontmatter");

    private static final class NodeDef {
        final String id;
        String shape = "[", text, group;
        boolean bare = true;

        NodeDef(String id) {
            this.id = id;
            this.text = id;
        }
    }

    private record FlowEdge(String from, String to, String label, boolean dashed, boolean headStart, boolean headEnd) {
    }

    private static final class EdgeTok {
        int end;
        String label;
        boolean dashed, headStart, headEnd = true;
    }

    private static ImportModel flow(List<String> lines, String name) {
        boolean topDown = true;
        Map<String, NodeDef> defs = new LinkedHashMap<>();
        List<FlowEdge> edges = new ArrayList<>();
        Deque<String> groups = new ArrayDeque<>();
        Set<String> titles = new HashSet<>();
        Map<String, String> subgraphs = new HashMap<>();       // имя группы → название (для связей к рамкам)
        boolean grouped = false;
        for (int number = 0; number < lines.size(); number++) {
            String line = stripComment(lines.get(number));
            if (line.isEmpty()) {
                continue;
            }
            String head = firstWord(line);
            if (head.equals("flowchart") || head.equals("graph")) {
                topDown = !line.contains("LR") && !line.contains("RL");
            } else if (head.equals("subgraph")) {
                String[] group = groupIdTitle(line);
                if (group[0] != null) {
                    subgraphs.put(group[1], group[0]);
                }
                groups.push(group[0]);
                titles.add(group[0]);
                grouped = true;
            } else if (head.equals("end")) {
                if (!groups.isEmpty()) {
                    groups.pop();
                }
            } else if (IGNORED.contains(head)) {
                // оформление и ссылки на схему не влияют
            } else {
                try {
                    statement(line, defs, edges, groups.peek());
                } catch (RuntimeException e) {
                    throw new IllegalArgumentException("Строка " + (number + 1) + " не разобрана: «" + line + "»", e);
                }
            }
        }
        if (defs.isEmpty()) {
            throw new IllegalArgumentException("В блок-схеме нет ни одного узла");
        }

        boolean terminators = any(defs, "([");
        boolean circles = any(defs, "((") || any(defs, "(((");
        boolean rounded = any(defs, "(");
        boolean diamonds = any(defs, "{");
        boolean device = defs.values().stream().anyMatch(d -> !d.bare && isDevice(d.text));
        boolean chen = diamonds && edges.size() >= 2 && edges.stream().allMatch(e -> !e.headStart() && !e.headEnd()
                && (diamond(defs, e.from()) ^ diamond(defs, e.to())));
        // слои компонентной схемы — это несколько групп, соединённых связями, или группа с хранилищем;
        // две группы по бокам общего узла — обычное дерево
        boolean components = titles.size() >= 3 || any(defs, "[(");
        int mode = terminators ? GOST : circles ? ACTIVITY : device ? DEPLOYMENT : rounded ? DFD
                : chen ? CHEN : grouped && !diamonds && components ? COMPONENTS : GENERIC;

        // узлы
        ImportModel model = new ImportModel(name);
        Map<String, ImportNode> nodes = new LinkedHashMap<>();
        List<String> groupOf = new ArrayList<>();
        boolean startFound = false;
        for (NodeDef d : defs.values()) {
            if (d.bare && subgraphs.containsKey(d.id)) {
                continue;                          // имя группы в связи — это её рамка, а не узел
            }
            String shape = d.bare ? "[" : d.shape;
            String type;
            String[] texts;
            switch (mode) {
                case GOST -> {
                    type = switch (shape) {
                        case "([" -> "Терминатор";
                        case "{", "{{" -> "Решение";
                        case "[/", "[\\" -> "Данные";
                        case "[[" -> "Подпрограмма";
                        default -> "Процесс";
                    };
                    texts = new String[]{d.text};
                }
                case ACTIVITY -> {
                    if (shape.equals("((") || shape.equals("(((")) {
                        boolean start = !startFound && !isFinal(d.text);
                        startFound |= start;
                        type = start ? "Начальный узел" : "Конечный узел";
                        texts = new String[0];
                    } else if (shape.equals("{") || shape.equals("{{")) {
                        type = "Решение";
                        texts = new String[]{d.text};
                    } else {
                        type = "Действие";
                        texts = new String[]{d.text};
                    }
                }
                case DFD -> {
                    String[] parts = d.text != null && d.text.contains("\n") ? d.text.split("\n", 2) : new String[]{"", d.text};
                    boolean numbered = parts[0].matches("[0-9A-Za-zА-Яа-я]{1,5}[.]?");
                    switch (shape) {
                        case "(" -> {
                            type = "Процесс DFD";
                            texts = numbered ? new String[]{parts[1], parts[0]} : new String[]{d.text, ""};
                        }
                        case "[(" -> {
                            type = "Накопитель данных";
                            texts = numbered ? new String[]{parts[1], parts[0]} : new String[]{d.text, ""};
                        }
                        case "{", "{{" -> {
                            type = "Решение";
                            texts = new String[]{d.text};
                        }
                        default -> {
                            type = "Внешняя сущность";
                            texts = new String[]{d.text};
                        }
                    }
                }
                case DEPLOYMENT -> {
                    type = "Узел";
                    texts = deviceTexts(d.text);
                }
                case CHEN -> {
                    type = shape.equals("{") ? "Связь сущностей" : "Сущность";
                    texts = new String[]{d.text};
                }
                case COMPONENTS -> {
                    type = shape.equals("[(") ? "Хранилище данных" : "Компонент";
                    texts = new String[]{d.text};
                }
                default -> {
                    type = switch (shape) {
                        case "[(" -> "Хранилище данных";
                        case "{", "{{" -> "Решение";
                        default -> "Box";
                    };
                    texts = new String[]{d.text};
                }
            }
            ImportNode node = model.add(new ImportNode(d.id, type, 0, 0, 0, 0));
            node.texts = texts;
            nodes.put(d.id, node);
            groupOf.add(d.group);
        }
        model.fit();

        // связи
        List<int[]> indices = new ArrayList<>();
        List<ImportLink> layoutLinks = new ArrayList<>();
        List<ImportLink> looseLinks = new ArrayList<>();
        List<String> order = new ArrayList<>(nodes.keySet());
        for (FlowEdge e : edges) {
            String from = e.from(), to = e.to();
            String label = e.label == null ? "" : e.label;
            String type;
            String[] texts = {label, "", ""};
            boolean dashed = e.dashed();
            boolean both = e.headStart() && e.headEnd();
            boolean none = !e.headStart() && !e.headEnd();
            switch (mode) {
                case CHEN -> {
                    type = "Связь ERD";
                    texts[0] = "";
                    if (!diamond(defs, from)) {
                        texts[1] = label;
                    } else {
                        texts[2] = label;
                    }
                }
                case DFD -> type = both ? "Ортогональная стрелка (двусторонняя)" : none ? "Ортогональная линия" : "Поток данных DFD";
                case ACTIVITY -> type = both ? "Ортогональная стрелка (двусторонняя)" : none ? "Ортогональная линия"
                        : dashed ? "Поток объектов UML" : "Поток управления UML";
                default -> {
                    if (!e.headEnd() && e.headStart()) {       // наконечник только у начала: связь разворачивается
                        String swap = from;
                        from = to;
                        to = swap;
                    }
                    type = both ? "Ортогональная стрелка (двусторонняя)" : none ? "Ортогональная линия"
                            : dashed ? "Ортогональная пунктирная стрелка" : "Ортогональная стрелка";
                }
            }
            ImportLink link = model.link(type, from, to, null);
            System.arraycopy(texts, 0, link.texts, 0, 3);
            if (nodes.containsKey(from) && nodes.containsKey(to)) {
                indices.add(new int[]{order.indexOf(from), order.indexOf(to)});
                layoutLinks.add(link);
            } else {
                looseLinks.add(link);                   // конец — рамка группы: прокладывается отдельно
            }
        }

        if (mode == CHEN) {
            LayeredLayout.chen(model, topDown);
            return model;
        }
        // группы нумеруются в порядке первого появления; связи между группами учитываются при выборе слоёв
        Map<String, Integer> groupIndex = new HashMap<>();
        for (String group : groupOf) {
            if (group != null) {
                groupIndex.putIfAbsent(group, groupIndex.size());
            }
        }
        // группа каждого имени: для группового имени — своя группа, для узла — группа, в которой он объявлен
        Map<String, Integer> clusterOf = new HashMap<>();
        subgraphs.forEach((id, title) -> {
            if (groupIndex.containsKey(title)) {
                clusterOf.put(id, groupIndex.get(title));
            }
        });
        int nodeNumber = 0;
        for (Map.Entry<String, ImportNode> entry : nodes.entrySet()) {
            String group = groupOf.get(nodeNumber++);
            if (group != null && groupIndex.containsKey(group)) {
                clusterOf.put(entry.getKey(), groupIndex.get(group));
            }
        }
        List<int[]> groupEdges = new ArrayList<>();
        for (FlowEdge e : edges) {
            Integer fromCluster = clusterOf.get(e.from()), toCluster = clusterOf.get(e.to());
            if (fromCluster != null && toCluster != null && !fromCluster.equals(toCluster)) {
                groupEdges.add(new int[]{fromCluster, toCluster});
            }
        }
        // рамки групп шире узлов на заголовок и поля, поэтому зазор между слоями с группами больше
        double gap = (topDown ? LayeredLayout.GAP_MAIN : labelGap(edges.stream().map(FlowEdge::label).toList()))
                + (groupEdges.isEmpty() ? 0 : 16);
        List<ImportNode> frames = LayeredLayout.layout(model.nodes, indices, layoutLinks, groupOf.toArray(new String[0]), topDown, gap, groupEdges);
        Map<String, String> byTitle = new HashMap<>();
        subgraphs.forEach((id, title) -> byTitle.put(title, id));
        for (ImportNode frame : frames) {
            String id = byTitle.get(frame.texts[0]);
            if (id != null && !nodes.containsKey(id)) {     // связи к группе привязываются к её рамке
                frame.id = id;
                model.byId.put(id, frame);
            }
        }
        model.nodes.addAll(0, frames);
        LayeredLayout.face(model);
        routeLoose(model, looseLinks);
        return model;
    }

    /**
     * Прокладывает ортогональные связи, не попавшие в общую раскладку (например, к рамке группы):
     * маршрут в обход блоков по сетке A*.
     */
    private static void routeLoose(ImportModel model, List<ImportLink> loose) {
        for (ImportLink link : loose) {
            ImportNode a = model.node(link.from), b = model.node(link.to);
            if (a == null || b == null || a == b || link.fromAnchor == null || link.toAnchor == null
                    || !link.points.isEmpty() || !ShapesFactory.isOrthogonal(link.type)) {
                continue;
            }
            Point2D start = LayeredLayout.port(a, link.fromAnchor), end = LayeredLayout.port(b, link.toAnchor);
            List<double[]> obstacles = new ArrayList<>();
            for (ImportNode node : model.nodes) {
                if (node == a || node == b || node.type.equals("Рамка")) {
                    continue;
                }
                obstacles.add(new double[]{node.x - 8, node.y - 8, node.w + 16, node.h + 16});
            }
            List<Point2D> path = OrthoRouter.route(start, outward(link.fromAnchor), end, outward(link.toAnchor), obstacles, 14);
            if (path != null) {
                for (int k = 1; k < path.size() - 1; k++) {
                    link.points.add(path.get(k));
                }
            }
        }
    }

    /** Направление наружу от стороны узла по якорю (u, v). */
    private static Point2D outward(Point2D anchor) {
        double u = anchor.getX(), v = anchor.getY();
        if (Math.abs(u - 0.5) >= Math.abs(v - 0.5)) {
            return new Point2D(u >= 0.5 ? 1 : -1, 0);
        }
        return new Point2D(0, v >= 0.5 ? 1 : -1);
    }

    /**
     * Промежуток между столбцами схемы «слева направо»: подписи связей должны поместиться
     * на горизонтальных участках между ними.
     */
    static double labelGap(List<String> labels) {
        if (!TextMetrics.ready()) {
            return LayeredLayout.GAP_MAIN;
        }
        double widest = 0;
        for (String label : labels) {
            if (label != null && !label.isEmpty()) {
                widest = Math.max(widest, LinkTextShape.widthOf(label));
            }
        }
        return Math.max(LayeredLayout.GAP_MAIN, Math.min(420, widest + 24));
    }

    private static boolean isDevice(String text) {
        return text != null && (text.startsWith("«device»") || text.startsWith("<<device>>") || text.startsWith("[device]"));
    }

    /** «device» Имя<br>содержимое → стереотип, имя, содержимое. */
    private static String[] deviceTexts(String text) {
        String[] lines = text.split("\n", 2);
        String first = lines[0];
        for (String marker : new String[]{"«device»", "<<device>>", "[device]"}) {
            if (first.startsWith(marker)) {
                return new String[]{"«device»", first.substring(marker.length()).trim(), lines.length > 1 ? lines[1] : ""};
            }
        }
        return new String[]{"«device»", text, ""};
    }

    private static boolean isFinal(String text) {
        return text != null && text.matches("(?i).*(stop|end|конец|fin).*");
    }

    private static boolean diamond(Map<String, NodeDef> defs, String id) {
        NodeDef d = defs.get(id);
        return d != null && !d.bare && (d.shape.equals("{") || d.shape.equals("{{"));
    }

    private static boolean any(Map<String, NodeDef> defs, String shape) {
        return defs.values().stream().anyMatch(d -> !d.bare && d.shape.equals(shape));
    }

    private static String stripComment(String line) {
        boolean quote = false;
        for (int i = 0; i + 1 < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '"') {
                quote = !quote;
            } else if (!quote && c == '%' && line.charAt(i + 1) == '%') {
                return line.substring(0, i).trim();
            }
        }
        return line;
    }

    /** subgraph Название / subgraph id["Название"] → {название, id или null}. */
    private static String[] groupIdTitle(String line) {
        String rest = line.substring(8).trim();
        Matcher m = Pattern.compile("^(\\w+)\\s*([\\[(\\{].*[\\]\\)\\}])$").matcher(rest);
        if (m.find()) {
            String inner = m.group(2);
            return new String[]{cleanText(inner.substring(1, inner.length() - 1)).value(), m.group(1)};
        }
        return new String[]{rest, null};
    }

    /** Узлы и связи одной строки: узел [& узел] связь узел [& узел] … */
    private static void statement(String line, Map<String, NodeDef> defs, List<FlowEdge> edges, String group) {
        int[] pos = {0};
        List<NodeDef> left = nodeGroup(line, pos, defs, group);
        while (true) {
            EdgeTok edge = edge(line, pos);
            if (edge == null) {
                break;
            }
            List<NodeDef> right = nodeGroup(line, pos, defs, group);
            for (NodeDef from : left) {
                for (NodeDef to : right) {
                    edges.add(new FlowEdge(from.id, to.id, edge.label, edge.dashed, edge.headStart, edge.headEnd));
                }
            }
            left = right;
        }
        int end = skipSpaces(line, pos[0]);
        if (end < line.length()) {
            throw new IllegalArgumentException("неизвестная конструкция: «" + line.substring(end) + "»");
        }
    }

    private static List<NodeDef> nodeGroup(String line, int[] pos, Map<String, NodeDef> defs, String group) {
        List<NodeDef> nodes = new ArrayList<>();
        nodes.add(node(line, pos, defs, group));
        while (true) {
            int q = skipSpaces(line, pos[0]);
            if (q >= line.length() || line.charAt(q) != '&') {
                return nodes;
            }
            pos[0] = q + 1;
            nodes.add(node(line, pos, defs, group));
        }
    }

    private static int skipSpaces(String line, int from) {
        int p = from;
        while (p < line.length() && line.charAt(p) == ' ') {
            p++;
        }
        return p;
    }

    /** Узел: имя или имя с фигурой — id[текст], id(текст), id{текст}, id((текст)), id[(текст)] и т. п. */
    private static NodeDef node(String line, int[] pos, Map<String, NodeDef> defs, String group) {
        int start = skipSpaces(line, pos[0]), p = start;
        while (p < line.length() && (Character.isLetterOrDigit(line.charAt(p)) || line.charAt(p) == '_')) {
            p++;
        }
        if (p == start) {
            throw new IllegalArgumentException("ожидается узел: «" + line.substring(start) + "»");
        }
        String id = line.substring(start, p);
        String shape = null, text = null;
        if (p < line.length() && "([{>".indexOf(line.charAt(p)) >= 0) {
            String open = opening(line, p);
            String close = closing(open);
            int contentStart = p + open.length();
            int q = closingIndex(line, contentStart, open, close);
            text = cleanText(line.substring(contentStart, q)).value();
            shape = open;
            p = q + close.length();
        }
        pos[0] = p;
        if (line.startsWith(":::", p)) {                      // класс оформления
            int q = p + 3;
            while (q < line.length() && Character.isLetterOrDigit(line.charAt(q))) {
                q++;
            }
            pos[0] = q;
        }
        return define(id, shape, text, defs, group);
    }

    private static NodeDef define(String id, String shape, String text, Map<String, NodeDef> defs, String group) {
        NodeDef d = defs.get(id);
        if (d == null) {
            d = new NodeDef(id);
            d.group = group;
            defs.put(id, d);
        }
        if (shape != null && (d.bare || d.shape == null)) {    // фигура, заданная явно, важнее имени без фигуры
            d.shape = shape;
            d.text = text;
            d.bare = false;
        }
        return d;
    }

    private static String opening(String line, int p) {
        char c = line.charAt(p);
        char next = p + 1 < line.length() ? line.charAt(p + 1) : ' ';
        return switch (c) {
            case '[' -> next == '[' ? "[[" : next == '(' ? "[(" : next == '/' ? "[/" : next == '\\' ? "[\\" : "[";
            case '(' -> next == '(' ? (p + 2 < line.length() && line.charAt(p + 2) == '(' ? "(((" : "((") : next == '[' ? "([" : "(";
            case '{' -> next == '{' ? "{{" : "{";
            default -> ">";
        };
    }

    private static String closing(String open) {
        return switch (open) {
            case "[[" -> "]]";
            case "[(" -> ")]";
            case "((" -> "))";
            case "(((" -> ")))";
            case "([" -> "])";
            case "{{" -> "}}";
            case "[/" -> "/]";
            case "[\\" -> "\\]";
            case "(" -> ")";
            case "{" -> "}";
            default -> "]";
        };
    }

    /** Индекс закрывающей скобки: текст в кавычках не разбирается, одинарные скобки вложены по счёту. */
    private static int closingIndex(String line, int from, String open, String close) {
        char quote = 0;
        int depth = 1;
        for (int i = from; i < line.length(); i++) {
            char c = line.charAt(i);
            if (quote != 0) {
                if (c == quote) {
                    quote = 0;
                }
            } else if (c == '"' || c == '\'') {
                quote = c;
            } else if (open.length() == 1 && c == open.charAt(0)) {
                depth++;
            } else if (line.startsWith(close, i) && --depth == 0) {
                return i;
            }
        }
        throw new IllegalArgumentException("не закрыта фигура «" + open + "»");
    }

    /** Связь: --> --- -.-> ==> <--> -->|текст| -- текст -->; null, если связи нет. */
    private static EdgeTok edge(String line, int[] pos) {
        int p = skipSpaces(line, pos[0]);
        EdgeTok e = new EdgeTok();
        e.headStart = p < line.length() && line.charAt(p) == '<';
        if (e.headStart) {
            p++;
        }
        String type = line.startsWith("--", p) ? "--" : line.startsWith("==", p) ? "==" : line.startsWith("-.", p) ? "-." : null;
        if (type == null) {
            return null;
        }
        p += 2;
        e.dashed = type.equals("-.");
        char c = p < line.length() ? line.charAt(p) : ' ';
        if (c == '>') {
            p++;
        } else if (c == '-') {                                 // --- или -.-; у пунктирной связи за ним может идти наконечник: -.->
            p++;
            if (e.dashed && p < line.length() && line.charAt(p) == '>') {
                p++;
            } else {
                e.headEnd = false;
            }
        } else if (c == '|') {                                 // --|текст|-->
            int q = line.indexOf('|', p + 1);
            if (q < 0) {
                throw new IllegalArgumentException("не закрыта подпись связи: «" + line + "»");
            }
            e.label = cleanText(line.substring(p + 1, q)).value();
            p = skipSpaces(line, q + 1);
            if (p < line.length() && line.charAt(p) == '>') {
                p++;
            } else if (p < line.length() && line.charAt(p) == '-') {
                p++;
                if (e.dashed && p < line.length() && line.charAt(p) == '>') {
                    p++;
                } else {
                    e.headEnd = false;
                }
            } else {
                throw new IllegalArgumentException("после подписи связи ожидается стрелка: «" + line + "»");
            }
        } else {                                               // -- текст -->
            String arrow = type.equals("--") ? "-->" : type.equals("==") ? "==>" : ".->";
            String plain = type.equals("--") ? "---" : type.equals("==") ? "===" : ".-";
            int qa = line.indexOf(arrow, p), qp = line.indexOf(plain, p);
            int q = qa < 0 ? qp : qp < 0 ? qa : Math.min(qa, qp);
            if (q < 0) {
                throw new IllegalArgumentException("не найден конец связи: «" + line + "»");
            }
            e.label = cleanText(line.substring(p, q)).value();
            e.headEnd = q == qa;
            p = q + 3;
        }
        p = skipSpaces(line, p);
        if (p < line.length() && line.charAt(p) == '|') {      // -->|текст|
            int q = line.indexOf('|', p + 1);
            if (q < 0) {
                throw new IllegalArgumentException("не закрыта подпись связи: «" + line + "»");
            }
            e.label = cleanText(line.substring(p + 1, q)).value();
            p = skipSpaces(line, q + 1);
        }
        if (p < line.length() && line.charAt(p) == '>') {
            e.headStart = true;
            p++;
        }
        pos[0] = p;
        return e;
    }
}
