package qfox.diagrameditor.command;

import qfox.diagrameditor.elements.DiagramElement;
import qfox.diagrameditor.elements.DiagramNode;
import qfox.diagrameditor.imp.NodeFit;

import javafx.geometry.Point2D;

public class UpdateElementCommand implements Command {

    private DiagramElement element;
    private Point2D newPos;
    private Point2D newSize;
    private String[] newTexts;
    private Boolean newBold;              // начертание текста узла; null — не меняется
    private Boolean newItalic;
    private Point2D oldPos;
    private Point2D oldSize;
    private String[] oldTexts;
    private Boolean oldBold;
    private Boolean oldItalic;

    public UpdateElementCommand(DiagramElement element, Point2D newPos, Point2D newSize, String[] newTexts) {
        this(element, newPos, newSize, newTexts, null, null);
    }

    public UpdateElementCommand(DiagramElement element, Point2D newPos, Point2D newSize, String[] newTexts,
                                Boolean newBold, Boolean newItalic) {
        this.element = element;
        this.newPos = newPos;
        this.newSize = newSize;
        this.newTexts = newTexts;
        this.newBold = newBold;
        this.newItalic = newItalic;
    }

    /** Относится ли команда к тому же элементу (для объединения живой правки из панели параметров). */
    boolean sameElement(UpdateElementCommand other) {
        return other != null && other.element == element;
    }

    @Override
    public void execute() {
        oldPos = element.getPosition();
        oldSize = element.getSize();
        oldTexts = element.getTexts();
        if (newPos != null) {
            element.setPosition(newPos);
        }
        if (newSize != null) {
            element.setSize(newSize);
        }
        if (newTexts != null && newTexts.length > 0) {
            element.setTexts(newTexts);
        }
        if ((newBold != null || newItalic != null) && element instanceof DiagramNode node) {
            oldBold = node.isBold();
            oldItalic = node.isItalic();
            node.setTextStyle(newBold != null ? newBold : oldBold, newItalic != null ? newItalic : oldItalic);
        }
        // текст не должен выходить за рамки блока: растягиваем блок, но не уменьшаем его самовольно
        if (element instanceof DiagramNode node
                && (newSize != null || newTexts != null || newBold != null || newItalic != null)) {
            Point2D fitted = NodeFit.fitSize(node, node.getSize());
            if (fitted.getX() != node.getSize().getX() || fitted.getY() != node.getSize().getY()) {
                node.setSize(fitted);
            }
        }
    }

    @Override
    public void undo() {
        if (oldPos != null) {
            element.setPosition(oldPos);
        }
        if (oldSize != null) {
            element.setSize(oldSize);
        }
        if (oldTexts != null) {
            element.setTexts(oldTexts);
        }
        if (oldBold != null && element instanceof DiagramNode node) {
            node.setTextStyle(oldBold, oldItalic);
        }
    }

}
