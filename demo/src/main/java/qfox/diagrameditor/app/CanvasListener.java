package qfox.diagrameditor.app;

import java.util.List;
import java.util.Map;

import qfox.diagrameditor.elements.ConnectorState;
import qfox.diagrameditor.elements.DiagramConnector;
import qfox.diagrameditor.elements.DiagramElement;
import qfox.diagrameditor.elements.DiagramNode;
import javafx.geometry.Point2D;

public interface CanvasListener {

    void onElementSelected(DiagramElement element);

    /** Выделено несколько элементов областью. */
    void onElementsSelected(List<DiagramElement> elements);

    void onElementUnselected();

    void onElementDoubleClicked(DiagramElement element);

    void onElementMoveFinished(DiagramElement element, Point2D newPos);

    /** Группа выделенных элементов перемещена мышью. */
    void onElementsMoved(List<DiagramElement> elements, Map<DiagramNode, Point2D> newPositions,
                         Map<DiagramConnector, ConnectorState> newStates);

    void onElementResized(DiagramElement element, Point2D newSize);

    void onElementUpdated(DiagramElement element, Point2D newPos, Point2D newSize, String[] newTexts);

    /** Пользователь провёл связь мышью от начала к концу. */
    void onLinkCreated(DiagramConnector connector);

    /** Форма связи изменена (концы, точки излома, подписи); before — состояние до изменения. */
    void onConnectorEdited(DiagramConnector connector, ConnectorState before);
}
