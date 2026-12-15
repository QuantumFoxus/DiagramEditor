package qfox.diagrameditor.command;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import qfox.diagrameditor.elements.ConnectorState;
import qfox.diagrameditor.elements.Diagram;
import qfox.diagrameditor.elements.DiagramConnector;
import qfox.diagrameditor.elements.DiagramElement;
import qfox.diagrameditor.elements.DiagramNode;

import javafx.geometry.Point2D;

/**
 * Перенос группы элементов одним действием: узлы получают новые положения,
 * связи — новые формы (свободные концы, точки излома). Отменяется и повторяется целиком.
 */
public class MoveElementsCommand implements Command {

    private final Diagram diagram;
    private final List<DiagramElement> elements;
    private final Map<DiagramNode, Point2D> newPositions = new IdentityHashMap<>();
    private final Map<DiagramNode, Point2D> oldPositions = new IdentityHashMap<>();
    private final Map<DiagramConnector, ConnectorState> newStates = new IdentityHashMap<>();
    private final Map<DiagramConnector, ConnectorState> oldStates = new IdentityHashMap<>();

    public MoveElementsCommand(Diagram diagram, List<DiagramElement> elements,
                               Map<DiagramNode, Point2D> newPositions,
                               Map<DiagramConnector, ConnectorState> newStates) {
        this.diagram = diagram;
        this.elements = List.copyOf(elements);
        if (newPositions != null) {
            this.newPositions.putAll(newPositions);
        }
        if (newStates != null) {
            this.newStates.putAll(newStates);
        }
        for (DiagramElement element : elements) {
            if (element instanceof DiagramNode node) {
                oldPositions.put(node, node.getPosition());
            } else if (element instanceof DiagramConnector connector) {
                oldStates.put(connector, connector.saveState());
            }
        }
    }

    @Override
    public void execute() {
        for (Map.Entry<DiagramNode, Point2D> entry : newPositions.entrySet()) {
            entry.getKey().setPosition(entry.getValue());
        }
        for (Map.Entry<DiagramConnector, ConnectorState> entry : newStates.entrySet()) {
            entry.getKey().applyState(entry.getValue());
        }
    }

    @Override
    public void undo() {
        for (Map.Entry<DiagramNode, Point2D> entry : oldPositions.entrySet()) {
            entry.getKey().setPosition(entry.getValue());
        }
        for (Map.Entry<DiagramConnector, ConnectorState> entry : oldStates.entrySet()) {
            entry.getKey().applyState(entry.getValue());
        }
    }
}
