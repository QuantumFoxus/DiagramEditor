package qfox.diagrameditor.app;

import qfox.diagrameditor.elements.ConnectorState;
import qfox.diagrameditor.elements.DiagramConnector;
import qfox.diagrameditor.elements.DiagramElement;
import javafx.geometry.Point2D;

public interface CanvasListener {

    void onElementSelected(DiagramElement element);

    void onElementUnselected();

    void onElementDoubleClicked(DiagramElement element);

    void onElementMoveFinished(DiagramElement element, Point2D newPos);

    void onElementResized(DiagramElement element, Point2D newSize);

    void onElementUpdated(DiagramElement element, Point2D newPos, Point2D newSize, String[] newTexts);

    /** Пользователь провёл связь мышью от начала к концу. */
    void onLinkCreated(DiagramConnector connector);

    /** Форма связи изменена (концы, точки излома, подписи); before — состояние до изменения. */
    void onConnectorEdited(DiagramConnector connector, ConnectorState before);
}
