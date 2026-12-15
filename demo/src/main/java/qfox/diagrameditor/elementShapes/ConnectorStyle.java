package qfox.diagrameditor.elementShapes;

/** Внешний вид связи: тип линии, наконечники и способ прокладки (прямая или ортогональная). */
public record ConnectorStyle(boolean dashed, boolean dotted, ArrowShape.HEAD_TYPES start, ArrowShape.HEAD_TYPES end,
                             boolean orthogonal) {

    public static ConnectorStyle straight(boolean dashed, ArrowShape.HEAD_TYPES start, ArrowShape.HEAD_TYPES end) {
        return new ConnectorStyle(dashed, false, start, end, false);
    }

    public static ConnectorStyle ortho(boolean dashed, boolean dotted, ArrowShape.HEAD_TYPES start, ArrowShape.HEAD_TYPES end) {
        return new ConnectorStyle(dashed, dotted, start, end, true);
    }
}
