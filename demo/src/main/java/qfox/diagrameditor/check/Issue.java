package qfox.diagrameditor.check;

import qfox.diagrameditor.elements.DiagramElement;

/** Находка проверки диаграммы: важность, код критерия, пояснение и элемент, к которому она относится. */
public final class Issue implements Comparable<Issue> {

    /** Важность находки: ошибка — дефект, замечание — существенное, предупреждение — косметика. */
    public enum Severity {
        ERROR("Ошибка"), WARNING("Замечание"), NOTE("Предупреждение");

        private final String title;

        Severity(String title) {
            this.title = title;
        }

        @Override
        public String toString() {
            return title;
        }
    }

    private final Severity severity;
    private final String code;
    private final String message;
    private final DiagramElement element;

    public Issue(Severity severity, String code, String message, DiagramElement element) {
        this.severity = severity;
        this.code = code;
        this.message = message;
        this.element = element;
    }

    public Severity getSeverity() {
        return severity;
    }

    public String getCode() {
        return code;
    }

    public String getMessage() {
        return message;
    }

    /** Элемент диаграммы, к которому относится находка; null — общая находка по диаграмме. */
    public DiagramElement getElement() {
        return element;
    }

    @Override
    public int compareTo(Issue other) {
        int c = Integer.compare(severity.ordinal(), other.severity.ordinal());
        if (c != 0) {
            return c;
        }
        c = code.compareTo(other.code);
        if (c != 0) {
            return c;
        }
        return message.compareTo(other.message);
    }

    @Override
    public String toString() {
        return "[" + severity + "] " + code + " — " + message;
    }
}
