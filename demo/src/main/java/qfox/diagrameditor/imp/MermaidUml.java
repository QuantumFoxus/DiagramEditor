package qfox.diagrameditor.imp;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javafx.geometry.Point2D;

/** Импорт UML-описаний Mermaid: последовательность, состояния, классы и ER-модель — с автоматической раскладкой. */
final class MermaidUml {

    private MermaidUml() {
    }

    private static final double STEP = 34;       // расстояние между сообщениями на диаграмме последовательности
    private static final double COLUMN = 70;     // промежуток между линиями жизни

    // ------------------------------------------------------------------ диаграмма последовательности

    private static final Pattern MESSAGE = Pattern.compile(
            "^(\\S+?)\\s*(->>|-->>|--x|-x|--\\)|-\\)|-->|->)\\s*(\\S+?)\\s*:\\s*(.*)$");
    private static final Pattern PARTICIPANT = Pattern.compile("^(\\S+)(?:\\s+as\\s+(.*))?$");
    private static final Set<String> FRAGMENTS = Set.of("alt", "else", "opt", "loop", "par", "and", "break", "critical");

    static ImportModel sequence(List<String> lines, String name) {
        ImportModel model = new ImportModel(name);
        Map<String, String> names = new LinkedHashMap<>();      // участник → название, в порядке появления
        Set<String> actors = new HashSet<>();
        List<String[]> messages = new ArrayList<>();            // от, кому, текст, вид стрелки
        List<Object[]> fragments = new ArrayList<>();           // оператор, условие, первое сообщение, последнее
        int open = -1;
        for (String line : lines.subList(1, lines.size())) {
            String head = MermaidImport.firstWord(line);
            if (head.equals("actor") || head.equals("participant")) {
                Matcher m = PARTICIPANT.matcher(line.substring(head.length()).trim());
                if (m.find()) {
                    names.put(m.group(1), m.group(2) == null ? m.group(1) : m.group(2).trim());
                    if (head.equals("actor")) {
                        actors.add(m.group(1));
                    }
                }
            } else if (FRAGMENTS.contains(head)) {
                if (open >= 0) {
                    fragments.get(open)[3] = messages.size() - 1;
                }
                fragments.add(new Object[]{head, line.substring(head.length()).trim(), messages.size(), messages.size() - 1});
                open = fragments.size() - 1;
            } else if (head.equals("end")) {
                if (open >= 0) {
                    fragments.get(open)[3] = messages.size() - 1;
                    open = -1;
                }
            } else {
                Matcher m = MESSAGE.matcher(line);
                if (m.find()) {
                    names.putIfAbsent(m.group(1), m.group(1));
                    names.putIfAbsent(m.group(3), m.group(3));
                    messages.add(new String[]{m.group(1), m.group(3), m.group(4).trim(), m.group(2)});
                }
            }
        }
        if (open >= 0) {
            fragments.get(open)[3] = messages.size() - 1;
        }
        if (names.isEmpty()) {
            throw new IllegalArgumentException("В диаграмме последовательности нет участников");
        }

        // линии жизни по порядку участников; над линией жизни актёра — фигура человечка
        Map<String, ImportNode> life = new LinkedHashMap<>();
        double x = 0;
        for (String id : names.keySet()) {
            ImportNode node = model.add(new ImportNode(id, "Линия жизни", 0, 0, 0, 0));
            node.texts = new String[]{names.get(id)};
            ImportModel.fit(node);
            node.x = x;
            node.y = 0;
            if (actors.contains(id)) {
                ImportNode figure = model.add(new ImportNode(null, "Актёр", x + (node.w - 90) / 2, -104, 90, 100));
                figure.texts = new String[]{""};
                figure.fit = false;
            }
            life.put(id, node);
            x += node.w + COLUMN;
        }

        // сообщения сверху вниз; вокруг рамок оставлено место
        double[] ys = new double[messages.size()];
        double y = 78;
        for (int i = 0; i < messages.size(); i++) {
            boolean starts = false, ends = false;
            for (Object[] f : fragments) {
                starts |= (Integer) f[2] == i;
                ends |= (Integer) f[3] == i;
            }
            if (starts) {
                y += 12;
            }
            ys[i] = y;
            y += STEP;
            if (messages.get(i)[0].equals(messages.get(i)[1])) {
                y += 14;                       // вызов самому себе: его рамка выше обычной стрелки
            }
            if (ends) {
                y += 18;
            }
        }
        double height = Math.max(170, y + 26);
        for (ImportNode node : life.values()) {
            node.h = height;
        }

        List<String> ids = new ArrayList<>(names.keySet());
        for (int i = 0; i < messages.size(); i++) {
            String[] m = messages.get(i);
            ImportNode a = life.get(m[0]), b = life.get(m[1]);
            if (a == b) {
                ImportNode self = model.add(new ImportNode(null, "Самовызов", 0, 0, 0, 0));
                self.texts = new String[]{m[2]};
                ImportModel.fit(self);
                self.x = a.cx();
                self.y = ys[i] - self.h / 2;
                continue;
            }
            ImportLink link = model.link(m[3].startsWith("--") ? "Ответ UML" : "Сообщение UML", m[0], m[1], m[2]);
            // концы лежат на самих линиях жизни — по центру шапки
            link.fromAnchor = new Point2D(0.5, ys[i] / a.h);
            link.toAnchor = new Point2D(0.5, ys[i] / b.h);
        }

        List<ImportNode> frames = new ArrayList<>();
        for (Object[] f : fragments) {
            int first = (Integer) f[2], last = (Integer) f[3];
            if (last < first) {
                continue;
            }
            int min = ids.size(), max = -1;
            for (int i = first; i <= last; i++) {
                min = Math.min(min, Math.min(ids.indexOf(messages.get(i)[0]), ids.indexOf(messages.get(i)[1])));
                max = Math.max(max, Math.max(ids.indexOf(messages.get(i)[0]), ids.indexOf(messages.get(i)[1])));
            }
            ImportNode left = life.get(ids.get(min)), right = life.get(ids.get(max));
            double top = ys[first] - 26;
            ImportNode frame = model.add(new ImportNode(null, "Фрагмент", left.x - 12, top,
                    right.right() - left.x + 24, ys[last] + 14 - top));
            frame.texts = new String[]{f[0].toString(), f[1].toString().isEmpty() ? "" : "[" + f[1] + "]"};
            frame.fit = false;
            frames.add(frame);
        }
        model.nodes.removeAll(frames);
        model.nodes.addAll(0, frames);          // рамки лежат под линиями жизни
        model.normalize();
        return model;
    }

    // ------------------------------------------------------------------ диаграмма состояний

    private static final Pattern STATE = Pattern.compile("^state\\s+\"([^\"]+)\"\\s+as\\s+(\\S+)");
    private static final Pattern STATE_SIMPLE = Pattern.compile("^state\\s+(\\S+)");
    private static final Pattern TRANSITION = Pattern.compile("^(\\S+?)\\s*(-->|:>|--|->)\\s*([^:\\s]+)\\s*(?::\\s*(.*))?$");
    private static final String START = "start-marker", FINISH = "finish-marker";

    static ImportModel state(List<String> lines, String name) {
        boolean leftRight = false;
        Map<String, String> titles = new LinkedHashMap<>();
        List<String[]> transitions = new ArrayList<>();         // от, к, событие
        boolean hasStart = false, hasFinish = false;
        for (String line : lines.subList(1, lines.size())) {
            String head = MermaidImport.firstWord(line);
            if (head.equals("direction")) {
                leftRight = line.contains("LR") || line.contains("RL");
                continue;
            }
            if (head.equals("state")) {
                Matcher m = STATE.matcher(line);
                if (m.find()) {
                    titles.put(m.group(2), m.group(1));
                    continue;
                }
                m = STATE_SIMPLE.matcher(line);
                if (m.find()) {
                    titles.putIfAbsent(m.group(1), m.group(1));
                }
                continue;
            }
            Matcher m = TRANSITION.matcher(line);
            if (!m.find()) {
                continue;
            }
            String from = m.group(1).equals("[*]") ? START : m.group(1);
            String to = m.group(3).equals("[*]") ? FINISH : m.group(3);
            hasStart |= from.equals(START);
            hasFinish |= to.equals(FINISH);
            titles.putIfAbsent(from, from);
            titles.putIfAbsent(to, to);
            transitions.add(new String[]{from, to, m.group(4) == null ? "" : m.group(4).trim()});
        }
        if (titles.isEmpty()) {
            throw new IllegalArgumentException("В диаграмме состояний нет ни одного состояния");
        }

        ImportModel model = new ImportModel(name);
        List<String> order = new ArrayList<>();
        if (hasStart) {
            model.add(marker(START, "Начальный узел"));
            order.add(START);
        }
        for (Map.Entry<String, String> e : titles.entrySet()) {
            if (e.getKey().equals(START) || e.getKey().equals(FINISH)) {
                continue;
            }
            ImportNode node = model.add(new ImportNode(e.getKey(), "Состояние", 0, 0, 0, 0));
            node.texts = new String[]{e.getValue()};
            order.add(e.getKey());
        }
        if (hasFinish) {
            model.add(marker(FINISH, "Конечный узел"));
            order.add(FINISH);
        }
        model.fit();

        List<int[]> indices = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        for (String[] t : transitions) {
            model.link("Переход UML", t[0], t[1], t[2]);
            indices.add(new int[]{order.indexOf(t[0]), order.indexOf(t[1])});
            labels.add(t[2]);
        }
        model.nodes.addAll(0, LayeredLayout.layout(model.nodes, indices, model.links, null, !leftRight,
                leftRight ? MermaidImport.labelGap(labels) : LayeredLayout.GAP_MAIN));
        return model;
    }

    private static ImportNode marker(String id, String type) {
        ImportNode node = new ImportNode(id, type, 0, 0, 0, 0);
        node.texts = new String[0];
        return node;
    }

    // ------------------------------------------------------------------ диаграмма классов

    private static final Pattern CLASS = Pattern.compile("^class\\s+(~?\\w+~?)(?:\\s*<<([^>]*)>>)?\\s*(\\{)?\\s*$");
    private static final Pattern ANNOTATION = Pattern.compile("^<<([^>]*)>>\\s*(\\S+)\\s*$");
    private static final Pattern STEREOTYPE = Pattern.compile("^<<([^>]*)>>\\s*$");
    private static final Pattern RELATION = Pattern.compile(
            "^(~?\\w+~?)\\s*(?:\"([^\"]*)\")?\\s*(<\\|--|<\\|\\.\\.|\\.\\.\\|>|--\\|>|\\.\\.\\*>|--\\*>|-->|--o|\\.\\.>"
                    + "|\\.\\.|--|\\*--|o--|x--)\\s*(?:\"([^\"]*)\")?\\s*(~?\\w+~?)\\s*(?::\\s*(.*))?$");

    static ImportModel classes(List<String> lines, String name) {
        boolean leftRight = false;
        Map<String, String[]> types = new LinkedHashMap<>();     // имя → [вид, стереотип, атрибуты, операции]
        List<String[]> relations = new ArrayList<>();            // от, к, обозначение, подпись, кратность у начала, у конца
        Map<String, String> stereotypes = new HashMap<>();
        String current = null, stereotype = null;
        StringBuilder attrs = new StringBuilder(), ops = new StringBuilder();
        for (String line : lines.subList(1, lines.size())) {
            if (current != null) {
                if (line.equals("}")) {
                    types.put(current, new String[]{"class", stereotype, cut(attrs), cut(ops)});
                    current = null;
                    continue;
                }
                Matcher a = STEREOTYPE.matcher(line);
                if (a.find()) {
                    stereotype = a.group(1);
                } else if (!line.isEmpty()) {
                    (line.contains("(") ? ops : attrs).append(member(line)).append('\n');
                }
                continue;
            }
            if (line.startsWith("direction")) {
                leftRight = line.contains("LR") || line.contains("RL");
                continue;
            }
            Matcher a = ANNOTATION.matcher(line);
            if (a.find()) {
                stereotypes.put(a.group(2), a.group(1));
                continue;
            }
            Matcher c = CLASS.matcher(line);
            if (c.find()) {
                stereotype = c.group(2) != null ? c.group(2) : stereotypes.get(c.group(1));
                String kind = stereotype != null && stereotype.equalsIgnoreCase("interface") ? "interface" : "class";
                if (c.group(3) != null) {
                    current = c.group(1);
                    attrs.setLength(0);
                    ops.setLength(0);
                } else {
                    types.put(c.group(1), new String[]{kind, stereotype, "", ""});
                }
                continue;
            }
            Matcher r = RELATION.matcher(line);
            if (r.find()) {
                // кратности: одна — после левого класса, другая — после стрелки перед правым классом
                relations.add(new String[]{r.group(1), r.group(5), r.group(3), r.group(6) == null ? "" : r.group(6).trim(),
                        r.group(2) == null ? "" : r.group(2), r.group(4) == null ? "" : r.group(4)});
            }
        }
        if (current != null) {
            types.put(current, new String[]{"class", stereotype, cut(attrs), cut(ops)});
        }
        for (String[] r : relations) {
            types.putIfAbsent(r[0], new String[]{"class", stereotypes.get(r[0]), "", ""});
            types.putIfAbsent(r[1], new String[]{"class", stereotypes.get(r[1]), "", ""});
        }
        if (types.isEmpty()) {
            throw new IllegalArgumentException("В диаграмме классов нет ни одного класса");
        }

        ImportModel model = new ImportModel(name);
        List<String> order = new ArrayList<>();
        for (Map.Entry<String, String[]> e : types.entrySet()) {
            String[] t = e.getValue();
            String header = t[1] == null || t[1].isEmpty() ? e.getKey() : "«" + t[1] + "» " + e.getKey();
            ImportNode node = model.add(new ImportNode(e.getKey(), t[0].equals("interface") ? "UML Interface" : "UML Class 2 fields", 0, 0, 0, 0));
            node.texts = t[0].equals("interface")
                    ? new String[]{"«interface»\n" + e.getKey(), t[3]}
                    : new String[]{header, t[2], t[3]};
            order.add(e.getKey());
        }
        model.fit();

        List<int[]> indices = new ArrayList<>();
        List<ImportLink> layoutLinks = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        for (String[] r : relations) {
            String from = r[0], to = r[1];
            String type;
            boolean reverse = false;
            switch (r[2]) {
                case "--|>" -> type = "UML Generalization";
                case "..|>" -> type = "UML Realization";
                case "<|--" -> {
                    type = "UML Generalization";
                    reverse = true;
                }
                case "<|.." -> {
                    type = "UML Realization";
                    reverse = true;
                }
                case "-->" -> type = "UML Direct Association";
                case "..>" -> type = "UML Dependency";
                case ".." -> type = "Dashed Line";
                case "--", "x--" -> type = "Ассоциация UML";
                case "*--", "..*>" -> type = "UML Composition";
                case "--*" -> {
                    type = "UML Composition";
                    reverse = true;
                }
                case "o--" -> type = "UML Aggregation";
                case "--o" -> {
                    type = "UML Aggregation";
                    reverse = true;
                }
                default -> type = "UML Direct Association";
            }
            if (reverse) {
                String swap = from;
                from = to;
                to = swap;
            }
            ImportLink link = model.link(type, from, to, r[3]);
            link.texts[1] = r[4];
            link.texts[2] = r[5];
            indices.add(new int[]{order.indexOf(from), order.indexOf(to)});
            layoutLinks.add(link);
            labels.add(r[3]);
        }
        model.nodes.addAll(0, LayeredLayout.layout(model.nodes, indices, layoutLinks, null, !leftRight,
                leftRight ? MermaidImport.labelGap(labels) : LayeredLayout.GAP_MAIN));
        LayeredLayout.face(model);
        return model;
    }

    /** Убирает последний перенос строки. */
    private static String cut(StringBuilder text) {
        int end = text.length();
        while (end > 0 && text.charAt(end - 1) == '\n') {
            end--;
        }
        return text.substring(0, end);
    }

    /** Элемент класса: «+list(filter) Model» → «+ list(filter): Model», «-number: Long» → «- number: Long». */
    private static String member(String raw) {
        String s = raw.trim();
        String visibility = "";
        if (!s.isEmpty() && "+-#~".indexOf(s.charAt(0)) >= 0) {
            visibility = s.charAt(0) + " ";
            s = s.substring(1).trim();
        }
        s = s.replaceAll("\\{\\w+}", "").replace("$", "").replaceAll("\\*\\s*$", "").trim();
        int open = s.indexOf('(');
        if (open >= 0) {
            int close = Math.max(open, s.lastIndexOf(')'));
            String rest = s.substring(close + 1).trim();
            return visibility + s.substring(0, open).trim() + s.substring(open, close + 1) + (rest.isEmpty() ? "" : ": " + rest);
        }
        int colon = s.indexOf(':');
        return colon >= 0 ? visibility + s.substring(0, colon).trim() + ": " + s.substring(colon + 1).trim() : visibility + s;
    }

    // ------------------------------------------------------------------ ER-модель

    private static final Pattern ENTITY = Pattern.compile("^(\\w+)\\s*\\{$");
    private static final Pattern REL = Pattern.compile(
            "^(\\w+)\\s+([|}o][|{o])\\s*(--|\\.\\.)\\s*([|}o][|{o])\\s+(\\w+)\\s*(?::\\s*(.*))?$");
    private static final Pattern ATTRIBUTE = Pattern.compile("^(\\S+)\\s+(\\S+)(?:\\s+(PK|FK|UK))?(?:\\s+\"([^\"]*)\")?\\s*$");
    private static final int ONE = 0, ZERO_ONE = 1, ZERO_MANY = 2, MANY = 3;

    static ImportModel er(List<String> lines, String name) {
        Map<String, List<String>> entities = new LinkedHashMap<>();
        List<Object[]> relations = new ArrayList<>();           // a, b, кратность a, кратность b, подпись
        String current = null;
        for (String line : lines.subList(1, lines.size())) {
            if (current != null) {
                if (line.equals("}")) {
                    current = null;
                } else if (!line.isEmpty()) {
                    entities.get(current).add(attribute(line));
                }
                continue;
            }
            Matcher e = ENTITY.matcher(line);
            if (e.find()) {
                current = e.group(1);
                entities.putIfAbsent(current, new ArrayList<>());
                continue;
            }
            Matcher r = REL.matcher(line);
            if (r.find()) {
                // у Mermaid первые два знака относятся к левой сущности, последние два — к правой
                entities.putIfAbsent(r.group(1), new ArrayList<>());
                entities.putIfAbsent(r.group(5), new ArrayList<>());
                relations.add(new Object[]{r.group(1), r.group(5), card(mirror(r.group(2))), card(r.group(4)),
                        r.group(6) == null ? "" : MermaidImport.cleanText(r.group(6)).value()});
            }
        }
        if (entities.isEmpty()) {
            throw new IllegalArgumentException("В ER-модели нет ни одной сущности");
        }

        ImportModel model = new ImportModel(name);
        List<String> order = new ArrayList<>();
        for (Map.Entry<String, List<String>> e : entities.entrySet()) {
            // сущность без атрибутов — простая фигура, с атрибутами — таблица с полями
            boolean plain = e.getValue().isEmpty();
            ImportNode node = model.add(new ImportNode(e.getKey(), plain ? "Сущность" : "Сущность с атрибутами", 0, 0, 0, 0));
            node.texts = plain ? new String[]{e.getKey()} : new String[]{e.getKey(), String.join("\n", e.getValue())};
            order.add(e.getKey());
        }
        model.fit();

        List<int[]> indices = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        for (Object[] r : relations) {
            String a = (String) r[0], b = (String) r[1];
            int left = (Integer) r[2], right = (Integer) r[3];
            String type;
            boolean swap = false;
            if (left == ONE) {
                type = foot(right);
            } else if (right == ONE) {
                swap = true;
                type = foot(left);
            } else if (left == MANY && right == MANY) {
                type = "Воронья лапка N:M";
            } else {
                type = "Воронья лапка 0..N:0..N";
            }
            String from = swap ? b : a, to = swap ? a : b;
            ImportLink link = model.link(type, from, to, (String) r[4]);
            if (left != ONE && right != ONE && !(left == MANY && right == MANY)) {
                // точного обозначения для этого сочетания нет: кратности подписываются у концов
                link.texts[swap ? 2 : 1] = cardinality(left);
                link.texts[swap ? 1 : 2] = cardinality(right);
            }
            indices.add(new int[]{order.indexOf(from), order.indexOf(to)});
            labels.add((String) r[4]);
        }
        model.nodes.addAll(0, LayeredLayout.layout(model.nodes, indices, model.links, null, false,
                MermaidImport.labelGap(labels)));
        LayeredLayout.face(model);
        return model;
    }

    /** Обозначение связи «воронья лапка» со стороны «один», когда на другом конце — card. */
    private static String foot(int card) {
        return switch (card) {
            case ONE -> "Воронья лапка 1:1";
            case ZERO_ONE -> "Воронья лапка 0..1";
            case ZERO_MANY -> "Воронья лапка 0..N";
            default -> "Воронья лапка 1:N";
        };
    }

    private static String cardinality(int card) {
        return switch (card) {
            case ONE -> "1";
            case ZERO_ONE -> "0..1";
            case ZERO_MANY -> "0..N";
            default -> "1..N";
        };
    }

    /** Знаки конца связи: || — ровно один, o| — ноль или один, o{ — ноль или много, |{ — один или много. */
    private static int card(String token) {
        return switch (token) {
            case "||" -> ONE;
            case "o|" -> ZERO_ONE;
            case "o{" -> ZERO_MANY;
            default -> MANY;
        };
    }

    /** Знаки левого конца читаются зеркально. */
    private static String mirror(String token) {
        return "" + token.charAt(1) + token.charAt(0);
    }

    /** Атрибут сущности: «bigserial id PK» → «id: bigserial  PK», комментарий в кавычках — в скобках. */
    private static String attribute(String raw) {
        Matcher m = ATTRIBUTE.matcher(raw.trim());
        if (!m.find()) {
            return raw.trim();
        }
        return m.group(2) + ": " + m.group(1) + (m.group(3) == null ? "" : "  " + m.group(3))
                + (m.group(4) == null ? "" : " (" + m.group(4) + ")");
    }
}
