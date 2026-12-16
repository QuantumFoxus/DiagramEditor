package qfox.diagrameditor.memento;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

public class Memento implements Serializable {

    // значение из первой версии редактора: с ним файлы, сохранённые раньше, по-прежнему читаются
    private static final long serialVersionUID = -2044127761877157836L;

    private final String name;
    private final List<ElementData> elementsData;
    private final Date date;
    private final String fontName;      // шрифт надписей; в старых файлах отсутствует
    private final double fontSize;      // 0 — по умолчанию
    private final String origin;        // откуда схема: "auto" — авто-раскладка (Mermaid), "source" — раскладка источника; null — редактор

    public Memento(String name, List<ElementData> elementsData) {
        this(name, elementsData, null, 0);
    }

    public Memento(String name, List<ElementData> elementsData, String fontName, double fontSize) {
        this(name, elementsData, fontName, fontSize, null);
    }

    public Memento(String name, List<ElementData> elementsData, String fontName, double fontSize, String origin) {
        this.name = name;
        this.elementsData = new ArrayList<>(elementsData);
        this.date = new Date();
        this.fontName = fontName;
        this.fontSize = fontSize;
        this.origin = origin;
    }

    public String getOrigin() {
        return origin;
    }

    public String getName() {
        return name;
    }

    public List<ElementData> getElementsData() {
        return new ArrayList<>(elementsData);
    }

    public Date getDate() {
        return new Date(date.getTime());
    }

    public String getFontName() {
        return fontName;
    }

    public double getFontSize() {
        return fontSize;
    }

    public static class ElementData implements Serializable {

        // значение из первой версии редактора: с ним файлы, сохранённые раньше, по-прежнему читаются
        private static final long serialVersionUID = -8936527828056095366L;

        public final String type;
        public final double posX;
        public final double posY;
        public final double sizeX;
        public final double sizeY;
        public final String[] texts;

        // Данные связей; в файлах первой версии их нет (null).
        public final List<double[]> points;       // промежуточные точки излома: [x, y]
        public final Integer fromIndex;            // номер узла-источника в списке элементов; -1 — начало свободно
        public final Integer toIndex;              // номер узла-приёмника; -1 — конец свободен
        public final double[] fromAnchor;          // положение начала на узле: (u, v)
        public final double[] toAnchor;
        public final double[][] labelOffsets;      // сдвиги подписей: [номер подписи][x, y]

        // Начертание текста узла: жирное и курсивное. У связей и в файлах прежних версий — null.
        public final Boolean bold;
        public final Boolean italic;

        // Ортогональность связи: null — как у типа связи (и в файлах прежних версий).
        public final Boolean orthogonal;

        public ElementData(String type, double posX, double posY, double sizeX, double sizeY, String[] texts) {
            this(type, posX, posY, sizeX, sizeY, texts, null, null, null, null, null, null, null, null);
        }

        public ElementData(String type, double posX, double posY, double sizeX, double sizeY, String[] texts,
                           List<double[]> points, Integer fromIndex, Integer toIndex,
                           double[] fromAnchor, double[] toAnchor, double[][] labelOffsets) {
            this(type, posX, posY, sizeX, sizeY, texts, points, fromIndex, toIndex, fromAnchor, toAnchor, labelOffsets,
                    null, null);
        }

        public ElementData(String type, double posX, double posY, double sizeX, double sizeY, String[] texts,
                           List<double[]> points, Integer fromIndex, Integer toIndex,
                           double[] fromAnchor, double[] toAnchor, double[][] labelOffsets,
                           Boolean bold, Boolean italic) {
            this(type, posX, posY, sizeX, sizeY, texts, points, fromIndex, toIndex,
                    fromAnchor, toAnchor, labelOffsets, bold, italic, null);
        }

        public ElementData(String type, double posX, double posY, double sizeX, double sizeY, String[] texts,
                           List<double[]> points, Integer fromIndex, Integer toIndex,
                           double[] fromAnchor, double[] toAnchor, double[][] labelOffsets,
                           Boolean bold, Boolean italic, Boolean orthogonal) {
            this.type = type;
            this.posX = posX;
            this.posY = posY;
            this.sizeX = sizeX;
            this.sizeY = sizeY;
            this.texts = texts;
            this.points = points;
            this.fromIndex = fromIndex;
            this.toIndex = toIndex;
            this.fromAnchor = fromAnchor;
            this.toAnchor = toAnchor;
            this.labelOffsets = labelOffsets;
            this.bold = bold;
            this.italic = italic;
            this.orthogonal = orthogonal;
        }
    }
}
