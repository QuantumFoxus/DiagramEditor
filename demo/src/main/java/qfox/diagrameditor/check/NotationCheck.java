package qfox.diagrameditor.check;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import qfox.diagrameditor.elementShapes.ConnectorStyle;
import qfox.diagrameditor.elementShapes.ShapesFactory;

/**
 * К8. Правила нотаций: блок-схемы ГОСТ, IDEF0, DFD, IDEF3, UML (варианты использования, деятельность,
 * последовательность, состояния, классы), ER-модели Чена и «воронья лапка», компоненты и развёртывание.
 */
final class NotationCheck {

    private NotationCheck() {
    }

    static void run(Geometry g, List<Issue> issues) {
        Map<Geometry.NodeBox, int[]> deg = new IdentityHashMap<>();
        for (Geometry.LinkBox lb : g.links) {
            if (lb.from != null) {
                deg.computeIfAbsent(lb.from, k -> new int[2])[1]++;
            }
            if (lb.to != null) {
                deg.computeIfAbsent(lb.to, k -> new int[2])[0]++;
            }
        }
        switch (g.kind) {
            case "gost" -> gost(g, deg, issues);
            case "idef0" -> idef0(g, deg, issues);
            case "dfd" -> dfd(g, deg, issues);
            case "idef3" -> idef3(g, deg, issues);
            case "usecase" -> usecase(g, issues);
            case "activity" -> activity(g, deg, issues);
            case "sequence" -> sequence(g, issues);
            case "state" -> state(g, deg, issues);
            case "class" -> classes(g, issues);
            case "er-chen" -> chen(g, deg, issues);
            case "er-foot" -> foot(g, deg, issues);
            case "component" -> component(g, issues);
            default -> {
            }
        }
    }

    // ------------------------------------------------------------------ ГОСТ 19.701-90 / ISO 5807

    private static void gost(Geometry g, Map<Geometry.NodeBox, int[]> deg, List<Issue> issues) {
        for (Geometry.NodeBox nb : g.nodes) {
            int in = degree(deg, nb, 0), out = degree(deg, nb, 1);
            String t = firstText(nb);
            if (nb.type.equals("Терминатор")) {
                boolean start = t.matches("(?i).*(начало|старт|start).*");
                boolean end = t.matches("(?i).*(конец|финиш|end|stop).*");
                if (start && !end && in > 0) {
                    issues.add(new Issue(Issue.Severity.WARNING, "К8.1", "У начального терминатора " + nb.name() + " есть входящая связь", nb.node));
                }
                if (end && !start && out > 0) {
                    issues.add(new Issue(Issue.Severity.WARNING, "К8.1", "У конечного терминатора " + nb.name() + " есть исходящая связь", nb.node));
                }
            } else if (nb.type.equals("Решение")) {
                decision(g, nb, in, out, "К8.1", issues);
            } else if (nb.type.equals("Процесс") && (in > 1 || out > 1)) {
                issues.add(new Issue(Issue.Severity.NOTE, "К8.1", "У процесса " + nb.name() + " больше одного входа или выхода", nb.node));
            }
        }
    }

    private static void decision(Geometry g, Geometry.NodeBox nb, int in, int out, String code, List<Issue> issues) {
        if (in == 0) {
            issues.add(new Issue(Issue.Severity.WARNING, code, "В ромб " + nb.name() + " не входит ни одна связь", nb.node));
        } else if (in > 1) {
            issues.add(new Issue(Issue.Severity.NOTE, code, "В ромб " + nb.name() + " входит несколько связей: " + in, nb.node));
        }
        if (out < 2) {
            issues.add(new Issue(Issue.Severity.WARNING, code, "У ромба " + nb.name() + " меньше двух выходов: " + out, nb.node));
        } else {
            int labeled = 0;
            for (Geometry.LinkBox lb : g.links) {
                if (lb.from == nb && !lb.label(0).isBlank()) {
                    labeled++;
                }
            }
            if (labeled < out) {
                issues.add(new Issue(Issue.Severity.NOTE, code, "Не все выходы ромба " + nb.name() + " подписаны: " + labeled + " из " + out, nb.node));
            }
        }
    }

    // ------------------------------------------------------------------ IDEF0

    private static void idef0(Geometry g, Map<Geometry.NodeBox, int[]> deg, List<Issue> issues) {
        List<Geometry.NodeBox> works = new ArrayList<>();
        for (Geometry.NodeBox nb : g.nodes) {
            if (nb.type.equals("Работа IDEF0")) {
                works.add(nb);
            }
        }
        if (works.size() > 6) {
            issues.add(new Issue(Issue.Severity.WARNING, "К8.2", "Работ на диаграмме больше шести: " + works.size(), null));
        }
        Set<String> numbers = new HashSet<>();
        double minW = Double.MAX_VALUE, maxW = -1, minH = Double.MAX_VALUE, maxH = -1;
        for (Geometry.NodeBox nb : works) {
            String num = text(nb, 1);
            if (num.isBlank()) {
                issues.add(new Issue(Issue.Severity.WARNING, "К8.2", "У работы " + nb.name() + " не указан номер", nb.node));
            } else if (!numbers.add(num.trim())) {
                issues.add(new Issue(Issue.Severity.WARNING, "К8.2", "Номер работы " + num.trim() + " повторяется", nb.node));
            }
            minW = Math.min(minW, nb.w);
            maxW = Math.max(maxW, nb.w);
            minH = Math.min(minH, nb.h);
            maxH = Math.max(maxH, nb.h);
            int[] sides = new int[4];
            for (Geometry.LinkBox lb : g.links) {
                if (lb.from == nb && lb.connector.getFromAnchor() != null) {
                    sides[sideIndex(lb.connector.getFromAnchor())]++;
                }
                if (lb.to == nb && lb.connector.getToAnchor() != null) {
                    sides[sideIndex(lb.connector.getToAnchor())]++;
                }
            }
            for (int s = 0; s < 4; s++) {
                if (sides[s] > 6) {
                    issues.add(new Issue(Issue.Severity.NOTE, "К8.2", "На стороне работы " + nb.name() + " больше шести дуг: " + sides[s], nb.node));
                }
            }
        }
        if (works.size() >= 2 && (maxW - minW > 1.5 || maxH - minH > 1.5)) {
            issues.add(new Issue(Issue.Severity.NOTE, "К8.2", "Блоки работ разного размера: ширина " + Geometry.fmt(minW) + "…"
                    + Geometry.fmt(maxW) + ", высота " + Geometry.fmt(minH) + "…" + Geometry.fmt(maxH), null));
        }
    }

    // ------------------------------------------------------------------ DFD

    private static void dfd(Geometry g, Map<Geometry.NodeBox, int[]> deg, List<Issue> issues) {
        int procs = 0;
        Set<String> storeIds = new HashSet<>(), procNums = new HashSet<>();
        for (Geometry.NodeBox nb : g.nodes) {
            if (nb.type.equals("Процесс DFD")) {
                procs++;
                String num = text(nb, 1);
                if (!num.isBlank() && !procNums.add(num.trim())) {
                    issues.add(new Issue(Issue.Severity.NOTE, "К8.3", "Номер процесса " + num.trim() + " повторяется", nb.node));
                }
                if (firstText(nb).isBlank()) {
                    issues.add(new Issue(Issue.Severity.WARNING, "К8.3", "У процесса " + nb.name() + " нет названия", nb.node));
                }
            } else if (nb.type.equals("Накопитель данных")) {
                String id = text(nb, 1);
                if (!id.isBlank() && !storeIds.add(id.trim())) {
                    issues.add(new Issue(Issue.Severity.WARNING, "К8.3", "Идентификатор накопителя " + id.trim() + " повторяется", nb.node));
                }
                int in = degree(deg, nb, 0), out = degree(deg, nb, 1);
                if (in == 0 && out == 0) {
                    issues.add(new Issue(Issue.Severity.NOTE, "К8.3", "Накопитель " + nb.name() + " не связан ни с одним процессом", nb.node));
                } else if (in == 0) {
                    issues.add(new Issue(Issue.Severity.NOTE, "К8.3", "У накопителя " + nb.name() + " нет входящего потока", nb.node));
                } else if (out == 0) {
                    issues.add(new Issue(Issue.Severity.NOTE, "К8.3", "У накопителя " + nb.name() + " нет исходящего потока", nb.node));
                }
            } else if (nb.type.equals("Внешняя сущность") && firstText(nb).isBlank()) {
                issues.add(new Issue(Issue.Severity.WARNING, "К8.3", "У внешней сущности нет названия", nb.node));
            }
        }
        if (procs > 9) {
            issues.add(new Issue(Issue.Severity.WARNING, "К8.3", "Процессов на диаграмме больше девяти: " + procs, null));
        } else if (procs == 2) {
            issues.add(new Issue(Issue.Severity.NOTE, "К8.3", "Процессов на диаграмме меньше трёх (кроме контекстной)", null));
        }
        for (Geometry.LinkBox lb : g.links) {
            String ft = lb.from == null ? "" : lb.from.type, tt = lb.to == null ? "" : lb.to.type;
            boolean extF = ft.equals("Внешняя сущность"), extT = tt.equals("Внешняя сущность");
            boolean stF = ft.equals("Накопитель данных"), stT = tt.equals("Накопитель данных");
            if (extF && extT) {
                issues.add(new Issue(Issue.Severity.WARNING, "К8.3", "Поток данных " + lb.name() + " идёт между внешними сущностями", lb.connector));
            }
            if (stF && stT) {
                issues.add(new Issue(Issue.Severity.WARNING, "К8.3", "Поток данных " + lb.name() + " идёт между накопителями без процесса", lb.connector));
            }
            if ((extF && stT) || (stF && extT)) {
                issues.add(new Issue(Issue.Severity.WARNING, "К8.3", "Поток данных " + lb.name() + " идёт между внешней сущностью и накопителем без процесса", lb.connector));
            }
            if (lb.type.equals("Ортогональная стрелка (двусторонняя)")) {
                issues.add(new Issue(Issue.Severity.NOTE, "К8.3", "Двунаправленный поток " + lb.name() + ": принято показывать его парой потоков", lb.connector));
            }
            if (lb.label(0).isBlank()) {
                issues.add(new Issue(Issue.Severity.NOTE, "К8.3", "Поток данных " + lb.name() + " не подписан", lb.connector));
            }
        }
    }

    // ------------------------------------------------------------------ IDEF3

    private static void idef3(Geometry g, Map<Geometry.NodeBox, int[]> deg, List<Issue> issues) {
        for (Geometry.NodeBox nb : g.nodes) {
            int in = degree(deg, nb, 0), out = degree(deg, nb, 1);
            if (nb.type.equals("Узел IDEF3") || nb.type.equals("Узел IDEF3 (чёрный)")) {
                if (in + out < 2) {
                    issues.add(new Issue(Issue.Severity.NOTE, "К8.4", "У перекрёстка " + nb.name() + " меньше двух связей", nb.node));
                }
            } else if (nb.type.equals("Референт")) {
                if (in + out == 0) {
                    issues.add(new Issue(Issue.Severity.NOTE, "К8.4", "Референт " + nb.name() + " ни с чем не связан", nb.node));
                }
            } else if (nb.type.equals("Работа IDEF3") && text(nb, 1).isBlank()) {
                issues.add(new Issue(Issue.Severity.WARNING, "К8.4", "У работы " + nb.name() + " не указан номер", nb.node));
            }
        }
    }

    // ------------------------------------------------------------------ UML

    private static void usecase(Geometry g, List<Issue> issues) {
        for (Geometry.LinkBox lb : g.links) {
            if (lb.from == null || lb.to == null) {
                continue;
            }
            boolean actorFrom = lb.from.type.equals("Актёр"), actorTo = lb.to.type.equals("Актёр");
            boolean ucFrom = lb.from.type.equals("Вариант использования"), ucTo = lb.to.type.equals("Вариант использования");
            if (actorFrom && actorTo) {
                issues.add(new Issue(Issue.Severity.WARNING, "К8.5", "Связь " + lb.name() + " соединяет двух актёров", lb.connector));
            } else if (ucFrom && ucTo) {
                ConnectorStyle style = ShapesFactory.connectorStyle(lb.type);
                boolean dashed = style != null && style.dashed();
                String label = lb.label(0).toLowerCase();
                boolean ext = label.contains("include") || label.contains("extend") || label.contains("включ") || label.contains("расшир");
                if (!dashed || !ext) {
                    issues.add(new Issue(Issue.Severity.WARNING, "К8.5", "Связь " + lb.name()
                            + " между вариантами использования должна быть пунктирной с подписью include или extend", lb.connector));
                }
            }
        }
    }

    private static void activity(Geometry g, Map<Geometry.NodeBox, int[]> deg, List<Issue> issues) {
        for (Geometry.NodeBox nb : g.nodes) {
            int in = degree(deg, nb, 0), out = degree(deg, nb, 1);
            if (nb.type.equals("Начальный узел")) {
                if (in > 0) {
                    issues.add(new Issue(Issue.Severity.WARNING, "К8.6", "У начального узла есть входящая связь", nb.node));
                }
                if (out == 0) {
                    issues.add(new Issue(Issue.Severity.NOTE, "К8.6", "У начального узла нет исходящей связи", nb.node));
                }
            } else if (nb.type.equals("Конечный узел") && out > 0) {
                issues.add(new Issue(Issue.Severity.WARNING, "К8.6", "У конечного узла есть исходящая связь", nb.node));
            } else if (nb.type.equals("Решение")) {
                decision(g, nb, in, out, "К8.6", issues);
            }
        }
    }

    private static void sequence(Geometry g, List<Issue> issues) {
        List<Geometry.NodeBox> lives = new ArrayList<>();
        for (Geometry.NodeBox nb : g.nodes) {
            if (nb.type.equals("Линия жизни")) {
                lives.add(nb);
            }
        }
        if (!lives.isEmpty()) {
            double top = lives.get(0).y, height = lives.get(0).h;
            for (Geometry.NodeBox nb : lives) {
                if (Math.abs(nb.y - top) > 2) {
                    issues.add(new Issue(Issue.Severity.NOTE, "К8.7", "Линия жизни " + nb.name() + " начинается не на одном уровне с остальными", nb.node));
                }
                if (Math.abs(nb.h - height) > 2) {
                    issues.add(new Issue(Issue.Severity.NOTE, "К8.7", "Линия жизни " + nb.name() + " другой высоты", nb.node));
                }
                if (firstText(nb).isBlank()) {
                    issues.add(new Issue(Issue.Severity.WARNING, "К8.7", "У линии жизни нет имени", nb.node));
                }
            }
        }
        for (Geometry.LinkBox lb : g.links) {
            if (!(lb.type.equals("Сообщение UML") || lb.type.equals("Ответ UML"))) {
                continue;
            }
            if (lb.from == null || lb.to == null) {
                issues.add(new Issue(Issue.Severity.WARNING, "К8.7", "Сообщение " + lb.name() + " не привязано к линиям жизни", lb.connector));
            } else if (!lb.from.type.equals("Линия жизни") || !lb.to.type.equals("Линия жизни")) {
                issues.add(new Issue(Issue.Severity.NOTE, "К8.7", "Сообщение " + lb.name() + " соединяет не линии жизни", lb.connector));
            }
            if (lb.label(0).isBlank()) {
                issues.add(new Issue(Issue.Severity.NOTE, "К8.7", "Сообщение " + lb.name() + " не подписано", lb.connector));
            }
        }
    }

    private static void state(Geometry g, Map<Geometry.NodeBox, int[]> deg, List<Issue> issues) {
        Set<String> names = new HashSet<>();
        for (Geometry.NodeBox nb : g.nodes) {
            int in = degree(deg, nb, 0), out = degree(deg, nb, 1);
            if (nb.type.equals("Начальный узел") && in > 0) {
                issues.add(new Issue(Issue.Severity.WARNING, "К8.8", "У начального состояния есть входящая связь", nb.node));
            } else if (nb.type.equals("Конечный узел") && out > 0) {
                issues.add(new Issue(Issue.Severity.WARNING, "К8.8", "У конечного состояния есть исходящая связь", nb.node));
            } else if (nb.type.equals("Состояние") || nb.type.equals("Составное состояние")) {
                String name = firstText(nb);
                if (name.isBlank()) {
                    issues.add(new Issue(Issue.Severity.WARNING, "К8.8", "У состояния нет имени", nb.node));
                } else if (!names.add(name.trim())) {
                    issues.add(new Issue(Issue.Severity.WARNING, "К8.8", "Имя состояния «" + Geometry.shorten(name.trim(), 24) + "» повторяется", nb.node));
                }
            }
        }
    }

    private static void classes(Geometry g, List<Issue> issues) {
        Set<String> names = new HashSet<>();
        for (Geometry.NodeBox nb : g.nodes) {
            boolean cls = nb.type.startsWith("UML Class") || nb.type.equals("UML Interface")
                    || nb.type.equals("UML Abstract class") || nb.type.equals("UML Enumeration");
            if (!cls) {
                continue;
            }
            String header = firstText(nb).trim();
            String name = header.contains("\n") ? header.substring(header.lastIndexOf('\n') + 1).trim() : header;
            if (name.isBlank() || name.equals("class") || name.equals("interface") || name.equals("enum")) {
                issues.add(new Issue(Issue.Severity.WARNING, "К8.9", "У класса нет имени", nb.node));
            } else if (!names.add(name)) {
                issues.add(new Issue(Issue.Severity.WARNING, "К8.9", "Имя класса «" + Geometry.shorten(name, 24) + "» повторяется", nb.node));
            }
        }
    }

    // ------------------------------------------------------------------ ER

    private static void chen(Geometry g, Map<Geometry.NodeBox, int[]> deg, List<Issue> issues) {
        Set<String> names = new HashSet<>();
        boolean anyCardinality = false;
        for (Geometry.LinkBox lb : g.links) {
            if (lb.type.equals("Связь ERD") && (!lb.label(1).isBlank() || !lb.label(2).isBlank())) {
                anyCardinality = true;
            }
        }
        for (Geometry.NodeBox nb : g.nodes) {
            if (nb.type.equals("Связь сущностей")) {
                int total = degree(deg, nb, 0) + degree(deg, nb, 1);
                if (total != 2) {
                    issues.add(new Issue(Issue.Severity.WARNING, "К8.10", "Ромб связи " + nb.name() + " должен соединять две сущности (связей: " + total + ")", nb.node));
                }
                if (firstText(nb).isBlank()) {
                    issues.add(new Issue(Issue.Severity.WARNING, "К8.10", "У связи нет названия", nb.node));
                }
            } else if (nb.type.equals("Сущность") || nb.type.equals("Сущность с атрибутами")) {
                String name = firstText(nb);
                if (name.isBlank()) {
                    issues.add(new Issue(Issue.Severity.WARNING, "К8.10", "У сущности нет названия", nb.node));
                } else if (!names.add(name.trim())) {
                    issues.add(new Issue(Issue.Severity.WARNING, "К8.10", "Имя сущности «" + Geometry.shorten(name.trim(), 24) + "» повторяется", nb.node));
                }
            }
        }
        if (!anyCardinality) {
            issues.add(new Issue(Issue.Severity.NOTE, "К8.10", "У связей ER-модели не указаны кардинальности", null));
        }
    }

    private static void foot(Geometry g, Map<Geometry.NodeBox, int[]> deg, List<Issue> issues) {
        Set<String> names = new HashSet<>();
        for (Geometry.NodeBox nb : g.nodes) {
            if (nb.type.equals("Сущность") || nb.type.equals("Сущность с атрибутами")) {
                String name = firstText(nb);
                if (name.isBlank()) {
                    issues.add(new Issue(Issue.Severity.WARNING, "К8.10", "У сущности нет названия", nb.node));
                } else if (!names.add(name.trim())) {
                    issues.add(new Issue(Issue.Severity.WARNING, "К8.10", "Имя сущности «" + Geometry.shorten(name.trim(), 24) + "» повторяется", nb.node));
                }
                int fk = 0;
                String[] texts = nb.node.getTexts();
                if (texts != null && texts.length > 1 && texts[1] != null) {
                    for (String line : texts[1].split("\n")) {
                        if (line.trim().endsWith(" FK") || line.contains(" FK ")) {
                            fk++;
                        }
                    }
                }
                if (fk > 0 && degree(deg, nb, 0) + degree(deg, nb, 1) == 0) {
                    issues.add(new Issue(Issue.Severity.WARNING, "К8.10", "У сущности " + nb.name() + " есть внешние ключи, но нет ни одной связи", nb.node));
                }
            }
        }
        for (Geometry.LinkBox lb : g.links) {
            if (lb.from != null && lb.to != null && !lb.type.startsWith("Воронья лапка") && !lb.type.equals("Связь ERD")) {
                issues.add(new Issue(Issue.Severity.NOTE, "К8.10", "Связь " + lb.name() + " не является связью ER-модели", lb.connector));
            }
        }
    }

    // ------------------------------------------------------------------ компоненты и развёртывание

    private static void component(Geometry g, List<Issue> issues) {
        for (Geometry.NodeBox nb : g.nodes) {
            if (nb.type.equals("Узел") || nb.type.equals("Узел (3D)")) {
                if (text(nb, 1).isBlank()) {
                    issues.add(new Issue(Issue.Severity.WARNING, "К8.11", "У узла не указано имя", nb.node));
                }
            } else if ((nb.type.equals("Компонент") || nb.type.equals("Артефакт")) && firstText(nb).isBlank()) {
                issues.add(new Issue(Issue.Severity.WARNING, "К8.11", "У элемента " + nb.name() + " нет имени", nb.node));
            }
        }
    }

    // ------------------------------------------------------------------ вспомогательное

    private static int degree(Map<Geometry.NodeBox, int[]> deg, Geometry.NodeBox nb, int side) {
        int[] d = deg.get(nb);
        return d == null ? 0 : d[side];
    }

    private static String firstText(Geometry.NodeBox nb) {
        String[] texts = nb.node.getTexts();
        if (texts != null) {
            for (String t : texts) {
                if (t != null && !t.isBlank()) {
                    return t;
                }
            }
        }
        return "";
    }

    private static String text(Geometry.NodeBox nb, int index) {
        String[] texts = nb.node.getTexts();
        if (texts == null || index < 0 || index >= texts.length || texts[index] == null) {
            return "";
        }
        return texts[index].trim();
    }

    private static int sideIndex(javafx.geometry.Point2D anchor) {
        String side = Geometry.sideOf(anchor.getX(), anchor.getY());
        return switch (side) {
            case "N" -> 0;
            case "S" -> 1;
            case "W" -> 2;
            default -> 3;
        };
    }
}
