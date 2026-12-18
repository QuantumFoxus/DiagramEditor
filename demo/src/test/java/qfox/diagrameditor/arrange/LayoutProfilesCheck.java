package qfox.diagrameditor.arrange;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;

import javafx.application.Platform;
import javafx.geometry.Point2D;

import qfox.diagrameditor.check.DiagramCheck;
import qfox.diagrameditor.check.Issue;
import qfox.diagrameditor.elements.Diagram;
import qfox.diagrameditor.elements.DiagramConnector;
import qfox.diagrameditor.elements.DiagramElement;
import qfox.diagrameditor.elements.DiagramNode;

/**
 * Автономная проверка профилей раскладки и приоритета выделенных связей (без JUnit).
 * Запуск: {@code java -cp ... qfox.diagrameditor.arrange.LayoutProfilesCheck}
 * из каталога demo (нужен JavaFX в classpath, как у приложения).
 */
public final class LayoutProfilesCheck {

    private static int passed;
    private static int failed;

    private LayoutProfilesCheck() {
    }

    private static void check(boolean condition, String message) {
        if (condition) {
            passed++;
        } else {
            failed++;
            System.out.println("FAIL: " + message);
        }
    }

    private static DiagramNode node(Diagram d, String type, double x, double y, String... texts) {
        DiagramNode n = new DiagramNode(type, new Point2D(x, y));
        String[] all = new String[Math.max(3, texts.length)];
        for (int i = 0; i < texts.length; i++) {
            all[i] = texts[i];
        }
        n.setTexts(all);
        d.addElement(n);
        return n;
    }

    private static DiagramNode find(Diagram d, String type, int index) {
        int k = 0;
        for (DiagramElement e : d.getElements()) {
            if (e instanceof DiagramNode n && n.getType().equals(type)) {
                if (k++ == index) {
                    return n;
                }
            }
        }
        throw new AssertionError("нет узла " + type + " #" + index);
    }

    private static DiagramConnector link(Diagram d, DiagramNode a, DiagramNode b, String type) {
        DiagramConnector c = new DiagramConnector(type, new Point2D(0, 0), new Point2D(0, 0));
        c.attachFrom(a, new Point2D(1, 0.5));
        c.attachTo(b, new Point2D(0, 0.5));
        d.addElement(c);
        return c;
    }

    private static void checkNoErrors(Diagram d, String label) {
        int errors = 0;
        for (Issue issue : DiagramCheck.check(d)) {
            if (issue.getSeverity() == Issue.Severity.ERROR) {
                errors++;
                System.out.println("  " + label + ": " + issue);
            }
        }
        check(errors == 0, label + ": ошибки проверки после раскладки (" + errors + ")");
    }

    private static void profiles() {
        // UML sequence: порядок линий жизни по первому сообщению, сообщения сверху вниз
        Diagram seq = new Diagram("seq");
        DiagramNode a = node(seq, "Линия жизни", 100, 900, "A");
        DiagramNode b = node(seq, "Линия жизни", 30, 900, "B");
        DiagramNode c = node(seq, "Линия жизни", 300, 30, "C");
        DiagramConnector m1 = link(seq, c, b, "Сообщение UML");
        DiagramConnector m2 = link(seq, b, a, "Ответ UML");
        DiagramConnector m3 = link(seq, a, b, "Сообщение UML");
        DiagramArrange.arrange(seq, 0);
        LayoutResult sr = LayoutPipeline.lastResult();
        check("sequence".equals(sr.kind), "sequence определён как " + sr.kind);
        check(c.getPosition().getX() < b.getPosition().getX() && b.getPosition().getX() < a.getPosition().getX(),
                "линии жизни упорядочены по первому сообщению");
        double y1 = m1.route().get(0).getY(), y2 = m2.route().get(0).getY(), y3 = m3.route().get(0).getY();
        check(y1 < y2 && y2 < y3, "сообщения sequence идут сверху вниз");

        // BPMN: пул и дорожки сохраняют вложенность
        Diagram bpmn = new Diagram("bpmn");
        DiagramNode pool = node(bpmn, "Пул BPMN", 50, 80, "Процесс");
        pool.setSize(new Point2D(800, 500));
        node(bpmn, "Дорожка BPMN", 50, 110, "Л1");
        node(bpmn, "Дорожка BPMN", 50, 300, "Л2");
        DiagramNode s = node(bpmn, "Стартовое событие BPMN", 90, 160, "Старт");
        DiagramNode t1 = node(bpmn, "Задача BPMN", 180, 160, "Шаг1");
        DiagramNode t2 = node(bpmn, "Задача BPMN", 400, 350, "Шаг2");
        DiagramNode en = node(bpmn, "Конечное событие BPMN", 700, 350, "Конец");
        link(bpmn, s, t1, "Поток управления BPMN");
        link(bpmn, t1, t2, "Поток управления BPMN");
        link(bpmn, t2, en, "Поток управления BPMN");
        DiagramArrange.arrange(bpmn, 0);
        check("bpmn".equals(LayoutPipeline.lastResult().kind), "bpmn определён");
        double px = pool.getPosition().getX(), py = pool.getPosition().getY();
        double pr = px + pool.getSize().getX(), pb = py + pool.getSize().getY();
        check(inside(t1, px, py, pr, pb) && inside(t2, px, py, pr, pb),
                "задачи BPMN остаются внутри пула");
        checkNoErrors(bpmn, "bpmn");

        // ER Чен: атрибуты вокруг сущностей, связь между сущностями
        Diagram er = new Diagram("er");
        DiagramNode ea = node(er, "Сущность", 100, 100, "A");
        DiagramNode eb = node(er, "Сущность", 800, 100, "B");
        DiagramNode rel = node(er, "Связь сущностей", 450, 100, "R");
        DiagramNode at1 = node(er, "Атрибут", 50, 20, "a1");
        DiagramNode at2 = node(er, "Атрибут", 900, 20, "b1");
        link(er, ea, rel, "Связь ERD");
        link(er, eb, rel, "Связь ERD");
        link(er, ea, at1, "Связь ERD");
        link(er, eb, at2, "Связь ERD");
        DiagramArrange.arrange(er, 0);
        check("er-chen".equals(LayoutPipeline.lastResult().kind), "er-chen определён");
        check(distance(ea, at1) < distance(eb, at1) * 3, "атрибут привязан к своей сущности");
        checkNoErrors(er, "er-chen");

        // Исикава
        Diagram ish = new Diagram("ish");
        DiagramNode effect = node(ish, "Эффект", 900, 300, "Эффект");
        DiagramNode cat = node(ish, "Категория причин", 700, 100, "Люди");
        DiagramNode cause = node(ish, "Причина", 700, 20, "Причина 1");
        link(ish, effect, cat, "Кость Исикавы");
        link(ish, cat, cause, "Стрелка Исикавы");
        DiagramArrange.arrange(ish, 0);
        check("ishikawa".equals(LayoutPipeline.lastResult().kind), "ishikawa определён");
        check(effect.getPosition().getX() > cat.getPosition().getX(), "эффект Исикавы справа");
        checkNoErrors(ish, "ishikawa");

        // Сети Петри / сеть
        Diagram petri = new Diagram("petri");
        DiagramNode p1 = node(petri, "Позиция", 100, 100, "p1");
        DiagramNode tr = node(petri, "Переход", 400, 100, "t1");
        DiagramNode p2 = node(petri, "Позиция с фишкой", 700, 100, "p2");
        link(petri, p1, tr, "Дуга Петри");
        link(petri, tr, p2, "Дуга Петри");
        DiagramArrange.arrange(petri, 0);
        check("petri".equals(LayoutPipeline.lastResult().kind), "petri определён");
        check(p1.getPosition().getX() < tr.getPosition().getX()
                && tr.getPosition().getX() < p2.getPosition().getX(), "позиции и переходы чередуются");
        Diagram net = new Diagram("net");
        DiagramNode srv = node(net, "Сервер", 100, 100, "srv");
        DiagramNode sw = node(net, "Коммутатор", 400, 100, "sw");
        DiagramNode pc = node(net, "Рабочая станция", 700, 100, "pc");
        link(net, pc, sw, "Линия сети");
        link(net, sw, srv, "Линия сети");
        DiagramArrange.arrange(net, 0);
        check("network".equals(LayoutPipeline.lastResult().kind), "network определён");
        checkNoErrors(net, "network");

        // ГОСТ: начало сверху, конец снизу
        Diagram gost = new Diagram("gost");
        DiagramNode gs = node(gost, "Терминатор", 100, 100, "Начало");
        DiagramNode gp = node(gost, "Процесс", 100, 400, "Шаг");
        DiagramNode gd = node(gost, "Решение", 100, 700, "?");
        DiagramNode ge = node(gost, "Терминатор", 500, 700, "Конец");
        link(gost, gs, gp, "Ортогональная стрелка");
        link(gost, gp, gd, "Ортогональная стрелка");
        link(gost, gd, ge, "Ортогональная стрелка");
        DiagramArrange.arrange(gost, 0);
        check("gost".equals(LayoutPipeline.lastResult().kind), "gost определён");
        check(gs.getPosition().getY() < gp.getPosition().getY()
                && gp.getPosition().getY() < gd.getPosition().getY(), "поток ГОСТ сверху вниз");
        checkNoErrors(gost, "gost");

        // UML классы: родитель/интерфейс раньше наследника, связь ортогональна
        Diagram cls = new Diagram("cls");
        DiagramNode base = node(cls, "UML Interface", 50, 50, "«interface» Base", "", "");
        DiagramNode child = node(cls, "UML Class 2 fields", 300, 50, "Child", "- x", "+ f()");
        DiagramConnector realization = link(cls, child, base, "UML Realization");
        DiagramArrange.arrange(cls, 0);
        check("class".equals(LayoutPipeline.lastResult().kind), "class определён");
        check(base.getPosition().getX() < child.getPosition().getX(), "интерфейс раньше наследника");
        check(realization.isOrthogonal(), "связь класса ортогональна");
        checkNoErrors(cls, "class");
    }

    /** При выборе крупной сетки раскладка всё равно выравнивает блоки с шагом не грубее 16 px. */
    private static void gridSnapping() {
        check(LayoutConstraints.of(List.of(), 64).grid == 16, "для сетки 64 раскладка использует шаг 16");
        check(LayoutConstraints.of(List.of(), 32).grid == 16, "для сетки 32 раскладка использует шаг 16");
        check(LayoutConstraints.of(List.of(), 8).grid == 8, "более мелкая сетка 8 сохраняется");
        check(LayoutConstraints.of(List.of(), 1).grid == 0, "режим без сетки сохраняется");
        Diagram d = new Diagram("grid");
        DiagramNode a = node(d, "Процесс", 100, 107, "A");
        DiagramNode b = node(d, "Процесс", 113, 101, "B");
        link(d, a, b, "Ортогональная стрелка");
        DiagramArrange.arrange(d, 64);
        for (DiagramNode n : new DiagramNode[]{a, b}) {
            Point2D p = n.getPosition(), sz = n.getSize();
            check(onStep(p.getX(), 16) && onStep(p.getY(), 16),
                    "положение блока кратно 16 при выбранной сетке 64: " + p);
            check(onStep(sz.getX(), 16) && onStep(sz.getY(), 16),
                    "размер блока кратен 16 при выбранной сетке 64: " + sz);
        }
    }

    private static boolean onStep(double value, double step) {
        return Math.abs(value / step - Math.round(value / step)) < 1e-6;
    }

    /** Слоистая раскладка должна устранять пересечение двух связей перестановкой в слое. */
    private static void crossingMinimization() {
        Diagram d = new Diagram("crossing");
        DiagramNode a = node(d, "Процесс", 100, 100, "A");
        DiagramNode b = node(d, "Процесс", 400, 100, "B");
        DiagramNode c = node(d, "Процесс", 100, 400, "C");
        DiagramNode e = node(d, "Процесс", 400, 400, "D");
        link(d, a, e, "Ортогональная стрелка");
        link(d, b, c, "Ортогональная стрелка");
        DiagramArrange.arrange(d, 0);
        LayoutResult r = LayoutPipeline.lastResult();
        check(r.crossingsAfter == 0, "слоистая раскладка устраняет пересечение связей (осталось "
                + r.crossingsAfter + ")");
        checkNoErrors(d, "crossing");
    }

    private static boolean inside(DiagramNode n, double x0, double y0, double x1, double y1) {
        double cx = n.getPosition().getX() + n.getSize().getX() / 2;
        double cy = n.getPosition().getY() + n.getSize().getY() / 2;
        return cx >= x0 && cx <= x1 && cy >= y0 && cy <= y1;
    }

    private static double distance(DiagramNode a, DiagramNode b) {
        return center(a).distance(center(b));
    }

    private static Point2D center(DiagramNode n) {
        return new Point2D(n.getPosition().getX() + n.getSize().getX() / 2,
                n.getPosition().getY() + n.getSize().getY() / 2);
    }

    /** Приоритетная (выделенная) связь не должна пересекаться, если есть допустимый обход. */
    private static void priority() {
        List<double[]> obstacles = new ArrayList<>();
        obstacles.add(new double[]{-560, -100, 10, 10});
        obstacles.add(new double[]{560, -100, 10, 10});
        Point2D a = new Point2D(0, 0), b = new Point2D(0, 400);
        List<double[]> normal = List.of(new double[]{0, 200, -500, 500, 0});
        List<double[]> selected = List.of(new double[]{0, 200, -500, 500, 1});
        List<Point2D> normalRoute = OrthoRouter.route(a, new Point2D(0, 1), b, new Point2D(0, -1),
                obstacles, 16, 16, normal);
        List<Point2D> selectedRoute = OrthoRouter.route(a, new Point2D(0, 1), b, new Point2D(0, -1),
                obstacles, 16, 16, selected);
        check(normalRoute != null && crossesHorizontal(normalRoute, 200, -500, 500),
                "обычная линия при слабом штрафе пересекает занятую полосу");
        check(selectedRoute != null && !crossesHorizontal(selectedRoute, 200, -500, 500),
                "приоритетная линия обходит занятую полосу");
    }

    private static boolean crossesHorizontal(List<Point2D> route, double y, double x1, double x2) {
        for (int i = 1; i < route.size(); i++) {
            Point2D p = route.get(i - 1), q = route.get(i);
            if (Math.abs(p.getX() - q.getX()) < 0.5 && Math.abs(p.getY() - q.getY()) > 0.5) {
                double lo = Math.min(p.getY(), q.getY()), hi = Math.max(p.getY(), q.getY());
                if (lo + 0.5 < y && y < hi - 0.5 && p.getX() > x1 && p.getX() < x2) {
                    return true;
                }
            }
        }
        return false;
    }

    public static void main(String[] args) throws Exception {
        CountDownLatch latch = new CountDownLatch(1);
        Throwable[] error = new Throwable[1];
        Platform.startup(() -> {
            try {
                profiles();
                crossingMinimization();
                gridSnapping();
                priority();
            } catch (Throwable t) {
                error[0] = t;
                t.printStackTrace(System.out);
            } finally {
                latch.countDown();
                Platform.exit();
            }
        });
        latch.await();
        if (error[0] != null) {
            failed++;
        }
        System.out.println("LAYOUT-PROFILES passed=" + passed + " failed=" + failed);
        System.exit(failed == 0 ? 0 : 1);
    }
}
