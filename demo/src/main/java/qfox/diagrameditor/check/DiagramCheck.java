package qfox.diagrameditor.check;

import java.util.ArrayList;
import java.util.List;

import javafx.scene.text.Font;

import qfox.diagrameditor.elementShapes.TextShape;
import qfox.diagrameditor.elements.Diagram;

/**
 * Автоматическая проверка диаграммы по критериям К1–К9: контуры фигур, зазоры и наконечники, коннекторы
 * у одного блока, маршруты, раскладка, текст и подписи, правила нотаций, стиль.
 */
public final class DiagramCheck {

    private DiagramCheck() {
    }

    /**
     * Проверяет диаграмму и возвращает находки, упорядоченные по важности (ошибки, замечания, предупреждения),
     * затем по коду критерия. Размеры надписей измеряются шрифтом диаграммы; для этого эталонная надпись
     * должна быть подключена к сцене ({@code TextMetrics.attach}).
     */
    public static List<Issue> check(Diagram diagram) {
        List<Issue> issues = new ArrayList<>();
        Font saved = TextShape.getDefaultFont();
        if (diagram.getFontName() != null && !diagram.getFontName().isBlank()) {
            TextShape.setDefaultFont(Font.font(diagram.getFontName(), diagram.getFontSize() > 0 ? diagram.getFontSize() : 12));
        }
        try {
            Geometry g = new Geometry(diagram);
            ShapeCheck.run(g, issues);
            GapCheck.run(g, issues);
            PortCheck.run(g, issues);
            RouteCheck.run(g, issues);
            LayoutCheck.run(g, issues);
            TextCheck.run(g, issues);
            NotationCheck.run(g, issues);
            StyleCheck.run(g, issues);
            issues.sort(null);
        } finally {
            TextShape.setDefaultFont(saved);
        }
        return issues;
    }

    /** Число находок заданной важности. */
    public static int count(List<Issue> issues, Issue.Severity severity) {
        int count = 0;
        for (Issue issue : issues) {
            if (issue.getSeverity() == severity) {
                count++;
            }
        }
        return count;
    }

    /** Короткая сводка: «Ошибок: 0 · Замечаний: 1 · Предупреждений: 2». */
    public static String summary(List<Issue> issues) {
        return "Ошибок: " + count(issues, Issue.Severity.ERROR)
                + " · Замечаний: " + count(issues, Issue.Severity.WARNING)
                + " · Предупреждений: " + count(issues, Issue.Severity.NOTE);
    }

    /** Текстовый отчёт: заголовок, сводка и список находок. */
    public static String report(String title, List<Issue> issues) {
        StringBuilder out = new StringBuilder();
        if (title != null && !title.isBlank()) {
            out.append(title).append('\n');
        }
        out.append(summary(issues)).append('\n');
        if (issues.isEmpty()) {
            out.append("Замечаний нет — схема прошла проверку.\n");
            return out.toString();
        }
        for (Issue issue : issues) {
            out.append(issue).append('\n');
        }
        return out.toString();
    }
}
