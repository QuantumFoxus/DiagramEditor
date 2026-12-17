package qfox.diagrameditor.check;

import java.util.EnumMap;
import java.util.Map;

import qfox.diagrameditor.elementShapes.ArrowShape;

/** Пороги и размеры, по которым проверяется диаграмма. */
public final class CheckRules {

    /** Отклонение сегмента от горизонтали или вертикали, при котором он ещё считается ортогональным, px. */
    public static final double ORTHO_TOLERANCE = 0.5;
    /** Наложение прямоугольников меньше этого не считается наложением, px. */
    public static final double OVERLAP_TOLERANCE = 0.5;
    /** Зазор между соединёнными блоками — не меньше двух голов наконечника. */
    public static final double GAP_HEAD_FACTOR = 2;
    /** Запас между встречными наконечниками одной связи, px. */
    public static final double HEAD_SEPARATION = 4;
    /** Добавка к шагу между соседними якорями на стороне блока, px. */
    public static final double ANCHOR_STEP_EXTRA = 4;
    /** Минимальный шаг якорей без наконечников на стороне, px. */
    public static final double ANCHOR_STEP_MIN = 6;
    /** На каком расстоянии параллельные участки разных связей считаются совпадающими или слишком близкими, px. */
    public static final double SEGMENT_PARALLEL = 12;
    /** Минимальная длина общего интервала совпадающих участков, px. */
    public static final double SEGMENT_OVERLAP_MIN = 4;
    /** Просвет между подписями связей (белая подложка подписи), px. */
    public static final double LABEL_GAP = 3;
    /** Допустимый предел изгибов на ребро. */
    public static final int BEND_LIMIT = 4;
    /** Минимальный зазор между любыми двумя блоками без связи, px (2 × стрелка по умолчанию). */
    public static final double MIN_BLOCK_GAP = 24;
    /** Допуск вписывания текста в контур ромба или овала, px. */
    public static final double CONTOUR_TOLERANCE = 1.5;
    /** Запас от контура блока до вершины наконечника, px. */
    public static final double TIP_TOLERANCE = 1.0;

    private static final Map<ArrowShape.HEAD_TYPES, double[]> HEADS = new EnumMap<>(ArrowShape.HEAD_TYPES.class);

    static {
        // [длина назад от вершины tip, полуширина поперёк]
        HEADS.put(ArrowShape.HEAD_TYPES.NONE, new double[]{0, 0});
        HEADS.put(ArrowShape.HEAD_TYPES.DEFAULT, new double[]{12, 4.5});
        HEADS.put(ArrowShape.HEAD_TYPES.TICK, new double[]{12, 5});
        HEADS.put(ArrowShape.HEAD_TYPES.CROSS, new double[]{12, 6});
        HEADS.put(ArrowShape.HEAD_TYPES.DOT, new double[]{8, 4});
        HEADS.put(ArrowShape.HEAD_TYPES.EMPTY, new double[]{14, 7});
        HEADS.put(ArrowShape.HEAD_TYPES.DIAMOND, new double[]{18, 5.5});
        HEADS.put(ArrowShape.HEAD_TYPES.DIAMOND_EMPTY, new double[]{18, 5.5});
        HEADS.put(ArrowShape.HEAD_TYPES.CROWS_FOOT, new double[]{16, 7});
        HEADS.put(ArrowShape.HEAD_TYPES.ONE, new double[]{11, 6});
        HEADS.put(ArrowShape.HEAD_TYPES.ZERO_ONE, new double[]{19.5, 6});
        HEADS.put(ArrowShape.HEAD_TYPES.ZERO_MANY, new double[]{29, 7});
        HEADS.put(ArrowShape.HEAD_TYPES.ONE_MANY, new double[]{27, 7});
    }

    private CheckRules() {
    }

    /** Длина наконечника назад от его вершины, px. */
    public static double headLength(ArrowShape.HEAD_TYPES type) {
        double[] v = HEADS.get(type);
        return v == null ? 0 : v[0];
    }

    /** Полуширина наконечника поперёк линии, px. */
    public static double headHalfWidth(ArrowShape.HEAD_TYPES type) {
        double[] v = HEADS.get(type);
        return v == null ? 0 : v[1];
    }
}
