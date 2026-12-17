package qfox.diagrameditor.memento;

import qfox.diagrameditor.elements.DiagramConnector;
import qfox.diagrameditor.elements.DiagramNode;

import javafx.geometry.Point2D;

public class DiagramElementFactory {

    public DiagramNode createNode(Memento.ElementData data) {
        DiagramNode node = new DiagramNode(data.type, new Point2D(data.posX, data.posY));
        if (data.sizeX > 0 && data.sizeY > 0) {
            node.setSize(new Point2D(data.sizeX, data.sizeY));
        }
        node.setTexts(data.texts);
        if (Boolean.TRUE.equals(data.bold) || Boolean.TRUE.equals(data.italic)) {
            node.setTextStyle(Boolean.TRUE.equals(data.bold), Boolean.TRUE.equals(data.italic));
        }
        return node;
    }

    /** Связь по сохранённым данным; привязка концов восстанавливается в Diagram.restore. */
    public DiagramConnector createConnector(Memento.ElementData data) {
        DiagramConnector connector = new DiagramConnector(data.type,
                new Point2D(data.posX, data.posY),
                new Point2D(data.posX + data.sizeX, data.posY + data.sizeY));
        if (data.points != null) {
            for (double[] point : data.points) {
                connector.addPoint(new Point2D(point[0], point[1]));
            }
        }
        if (data.labelOffsets != null) {
            for (int i = 0; i < data.labelOffsets.length && i < 3; i++) {
                connector.setLabelOffset(i, new Point2D(data.labelOffsets[i][0], data.labelOffsets[i][1]));
            }
        }
        connector.setTexts(data.texts);
        if (data.orthogonal != null) {
            connector.setOrthogonal(data.orthogonal);
        }
        return connector;
    }
}
