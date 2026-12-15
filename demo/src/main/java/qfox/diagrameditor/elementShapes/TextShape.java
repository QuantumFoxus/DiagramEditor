package qfox.diagrameditor.elementShapes;

import javafx.geometry.Insets;
import javafx.geometry.HPos;
import javafx.geometry.Point2D;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.layout.Background;
import javafx.scene.layout.BackgroundFill;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.FontPosture;
import javafx.scene.text.FontWeight;
import javafx.scene.text.TextAlignment;

public class TextShape extends RectangleShape {

    private static Font defaultFont = Font.getDefault();

    private String text;
    private boolean LeftAlign = false;
    private Pos alignment = null;        // явное выравнивание; если не задано — по центру либо, для LeftAlign, влево и вверх
    private double fontDelta = 0;        // поправка к размеру шрифта по умолчанию
    private boolean ownBold = false;     // начертание, заданное самой фигурой (например, заголовок блока)
    private boolean ownItalic = false;
    private boolean bold = false;        // фактическое начертание: заданное фигурой либо выбранное для узла
    private boolean italic = false;
    private double padding = 3;       // отступ текста от границ поля: строки не упираются в рамку
    private double rotate = 0;           // поворот в градусах вокруг центра; 90 — вертикальная надпись
    private boolean background = false;  // белая подложка под текстом

    public TextShape(EditablePoint2D pos, EditablePoint2D size, String text, boolean isLeftAlign) {
        super(pos, size);
        this.text = text;
        this.LeftAlign = isLeftAlign;
    }

    public TextShape(EditablePoint2D pos, EditablePoint2D size, String text) {
        super(pos, size);
        this.text = text;
    }

    public TextShape(EditablePoint2D pos, EditablePoint2D size, String text, Pos alignment, double fontDelta, boolean bold, double padding) {
        super(pos, size);
        this.text = text;
        this.alignment = alignment;
        this.fontDelta = fontDelta;
        this.bold = bold;
        this.ownBold = bold;
        this.padding = padding;
    }

    public String getText() {
        return text;
    }

    public void setText(String text) {
        this.text = text;
    }

    /** Шрифт по умолчанию для всех надписей (задаётся в окне программы). */
    public static Font getDefaultFont() {
        return defaultFont;
    }

    public static void setDefaultFont(Font font) {
        defaultFont = font;
    }

    public Font getFont() {
        double size = Math.max(6, defaultFont.getSize() + fontDelta);
        return Font.font(defaultFont.getFamily(), bold ? FontWeight.BOLD : FontWeight.NORMAL,
                italic ? FontPosture.ITALIC : FontPosture.REGULAR, size);
    }

    public void setFontDelta(double fontDelta) {
        this.fontDelta = fontDelta;
    }

    public void setBold(boolean bold) {
        this.bold = bold;
    }

    public void setItalic(boolean italic) {
        this.italic = italic;
    }

    /** Начертание, выбранное для текстов узла; начертание самой фигуры (жирный заголовок) при этом сохраняется. */
    public void setUserStyle(boolean bold, boolean italic) {
        this.bold = ownBold || bold;
        this.italic = ownItalic || italic;
    }

    public boolean isBold() {
        return bold;
    }

    public boolean isItalic() {
        return italic;
    }

    public void setRotate(double rotate) {
        this.rotate = rotate;
    }

    public void setBackground(boolean background) {
        this.background = background;
    }

    /** Отступ текста от границ поля. */
    public double getPadding() {
        return padding;
    }

    /** Выравнивание текста в поле: заданное или по умолчанию (по центру либо, для LeftAlign, в левый верх). */
    public Pos getAlignment() {
        return alignment != null ? alignment : (LeftAlign ? Pos.TOP_LEFT : Pos.CENTER);
    }

    /** Поворот надписи в градусах. */
    public double getRotate() {
        return rotate;
    }

    public boolean isIsLeftAlign() {
        return LeftAlign;
    }

    public void setLeftAlign(boolean LeftAlign) {
        this.LeftAlign = LeftAlign;
    }

    @Override
    public Node render(Point2D globalPos) {
        Label label = new Label(text);
        label.setFont(getFont());
        label.setTextFill(Color.BLACK);     // надписи на листе холста всегда чёрные, независимо от темы интерфейса

        double w = Math.abs(size.getX());
        double h = Math.abs(size.getY());
        boolean sideways = Math.abs(rotate) == 90;
        label.setPrefSize(sideways ? h : w, sideways ? w : h);
        label.setBackground(background ? new Background(new BackgroundFill(Color.WHITE, null, null)) : Background.EMPTY);
        if (padding > 0) {
            label.setPadding(new Insets(padding));
        }
        Pos align = alignment != null ? alignment : (LeftAlign ? Pos.TOP_LEFT : Pos.CENTER);
        label.setAlignment(align);
        label.setTextAlignment(align.getHpos() == HPos.LEFT ? TextAlignment.LEFT
                : align.getHpos() == HPos.RIGHT ? TextAlignment.RIGHT : TextAlignment.CENTER);
        label.setWrapText(true);

        double x = pos.getX() + globalPos.getX();
        double y = pos.getY() + globalPos.getY();
        if (sideways) {
            // вертикальная надпись: поле текста разворачивается поперёк своего габарита
            label.relocate(x + w / 2 - h / 2, y + h / 2 - w / 2);
            label.setRotate(rotate);
        } else {
            label.relocate(x, y);
            if (rotate != 0) {
                label.setRotate(rotate);
            }
        }

        return label;
    }

    @Override
    public Shape clone() {
        TextShape copy = new TextShape(pos.copy(), size.copy(), text, alignment, fontDelta, bold, padding);
        copy.LeftAlign = LeftAlign;
        copy.ownBold = ownBold;
        copy.ownItalic = ownItalic;
        copy.bold = bold;
        copy.italic = italic;
        copy.rotate = rotate;
        copy.background = background;
        return copy;
    }

}
