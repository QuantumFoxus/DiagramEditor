package qfox.diagrameditor.command;

import java.util.ArrayList;

import qfox.diagrameditor.elements.ConnectorState;
import qfox.diagrameditor.elements.Diagram;
import qfox.diagrameditor.elements.DiagramConnector;
import qfox.diagrameditor.elements.DiagramElement;
import qfox.diagrameditor.elements.DiagramNode;

import javafx.geometry.Point2D;

public class RemoveElementCommand implements Command {

    private Diagram diagram;
    private DiagramElement element;

    // вместе с узлом от него отвязываются его связи, а вместе со связью — её концы;
    // при отмене всё возвращается на место
    private final ArrayList<DetachedEnd> detachedEnds = new ArrayList<>();
    private ConnectorState connectorState;

    private record DetachedEnd(DiagramConnector connector, boolean from, Point2D anchor) {
    }

    public RemoveElementCommand(Diagram diagram, DiagramElement element) {
        this.diagram = diagram;
        this.element = element;
    }

    @Override
    public void execute() {
        if (!diagram.getElements().contains(element)) {
            return;
        }
        detachedEnds.clear();
        if (element instanceof DiagramNode node) {
            for (DiagramElement connected : new ArrayList<>(node.getConnectedElements())) {
                if (!(connected instanceof DiagramConnector connector)) {
                    continue;
                }
                if (connector.getFromElement() == node) {
                    detachedEnds.add(new DetachedEnd(connector, true, connector.getFromAnchor()));
                    connector.detachFrom(connector.startPoint());
                }
                if (connector.getToElement() == node) {
                    detachedEnds.add(new DetachedEnd(connector, false, connector.getToAnchor()));
                    connector.detachTo(connector.endPoint());
                }
            }
        } else if (element instanceof DiagramConnector connector) {
            connectorState = connector.saveState();
            connector.setFromElement(null);
            connector.setToElement(null);
        }
        diagram.removeElement(element);
    }

    @Override
    public void undo() {
        if (!diagram.getElements().contains(element)) {
            diagram.addElement(element);
        }
        for (DetachedEnd detached : detachedEnds) {
            if (element instanceof DiagramNode node) {
                if (detached.from()) {
                    detached.connector().attachFrom(node, detached.anchor());
                } else {
                    detached.connector().attachTo(node, detached.anchor());
                }
            }
        }
        if (element instanceof DiagramConnector connector && connectorState != null) {
            connector.applyState(connectorState);
        }
        detachedEnds.clear();
    }
}
