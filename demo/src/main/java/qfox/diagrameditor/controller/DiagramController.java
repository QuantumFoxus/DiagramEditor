package qfox.diagrameditor.controller;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;

import qfox.diagrameditor.command.AddElementCommand;
import qfox.diagrameditor.command.AddElementsCommand;
import qfox.diagrameditor.command.ArrangeCommand;
import qfox.diagrameditor.command.CommandInvoker;
import qfox.diagrameditor.command.EditConnectorCommand;
import qfox.diagrameditor.command.MoveElementCommand;
import qfox.diagrameditor.command.MoveElementsCommand;
import qfox.diagrameditor.command.RemoveElementCommand;
import qfox.diagrameditor.command.RemoveElementsCommand;
import qfox.diagrameditor.command.ResizeElementCommand;
import qfox.diagrameditor.command.SetConnectorOrthogonalCommand;
import qfox.diagrameditor.command.UpdateElementCommand;
import qfox.diagrameditor.elementShapes.ShapesFactory;
import qfox.diagrameditor.elements.ConnectorState;
import qfox.diagrameditor.elements.Diagram;
import qfox.diagrameditor.elements.DiagramConnector;
import qfox.diagrameditor.elements.DiagramElement;
import qfox.diagrameditor.elements.DiagramNode;
import qfox.diagrameditor.memento.HistoryManager;
import qfox.diagrameditor.memento.Memento;

import javafx.geometry.Point2D;

public class DiagramController {

    private Diagram model;
    private CommandInvoker invoker;
    private HistoryManager history;

    public DiagramController() {
        this.model = new Diagram("unnammed");
        this.history = new HistoryManager();
        this.invoker = new CommandInvoker();

    }

    public DiagramController(String diagramName) {
        this.model = new Diagram(diagramName);
        this.history = new HistoryManager();
        this.invoker = new CommandInvoker();
    }

    public void undo() {
        boolean flag = invoker.canUndo();
        invoker.undoLast();
        System.out.println(flag ? model.toString() : "Can't Undo");
    }

    public void redo() {
        boolean flag = invoker.canRedo();
        invoker.redoLast();
        System.out.println(flag ? model.toString() : "Can't Redo");
    }

    public void addElement(String type, Point2D pos) {
        if (ShapesFactory.isNodeType(type)) {
            invoker.executeCommand(new AddElementCommand(model, new DiagramNode(type, pos)));
            System.out.println("added: " + type);
        }
        if (ShapesFactory.isConnectorType(type)) {
            invoker.executeCommand(new AddElementCommand(model, new DiagramConnector(type, null, null, pos)));
            System.out.println("added: " + type);
        }
    }

    /** Добавляет группу элементов одной командой (вставка из буфера). */
    public void addElements(List<DiagramElement> elements) {
        if (elements == null || elements.isEmpty()) {
            return;
        }
        invoker.executeCommand(new AddElementsCommand(model, elements));
        System.out.println("Elements added: " + elements.size());
    }

    /** Добавляет связь, проведённую мышью: с уже привязанными концами и точками излома. */
    public void addConnector(DiagramConnector connector) {
        invoker.executeCommand(new AddElementCommand(model, connector));
        System.out.println("added: " + connector.getType());
    }

    public void moveElement(DiagramElement element, Point2D newPos) {
        invoker.executeCommand(new MoveElementCommand(model, element, newPos));
        System.out.println("Element moved on: " + newPos.toString());
    }

    /** Переносит группу выделенных элементов одним действием (отменяется целиком). */
    public void moveElements(List<DiagramElement> elements, Map<DiagramNode, Point2D> newPositions,
                             Map<DiagramConnector, ConnectorState> newStates) {
        if (elements == null || elements.isEmpty()) {
            return;
        }
        invoker.executeCommand(new MoveElementsCommand(model, elements, newPositions, newStates));
        System.out.println("Elements moved: " + elements.size());
    }

    public void updateElement(DiagramElement element, Point2D newPos, Point2D newSize, String[] newTexts) {
        updateElement(element, newPos, newSize, newTexts, null, null);
    }

    /** То же с начертанием текста узла (жирное, курсивное); null — не меняется. */
    public void updateElement(DiagramElement element, Point2D newPos, Point2D newSize, String[] newTexts,
                              Boolean newBold, Boolean newItalic) {
        if (newPos == null && newSize == null && newTexts == null && newBold == null && newItalic == null) {
            return;
        }
        invoker.executeCommand(new UpdateElementCommand(element, newPos, newSize, newTexts, newBold, newItalic));
        System.out.println("Element updated: new position = " + element.getPosition().toString() + " new size = " + element.getSize().toString() + " Texts:" + Arrays.deepToString(element.getTexts()));
    }

    /** Изменение из панели параметров: применяется сразу, coalesce объединяет серию правок в один шаг отмены. */
    public void updateElementLive(DiagramElement element, Point2D newPos, Point2D newSize, String[] newTexts,
                                  Boolean newBold, Boolean newItalic, boolean coalesce) {
        if (newPos == null && newSize == null && newTexts == null && newBold == null && newItalic == null) {
            return;
        }
        invoker.executeCommand(new UpdateElementCommand(element, newPos, newSize, newTexts, newBold, newItalic), coalesce);
        System.out.println("Element updated: new position = " + element.getPosition().toString() + " new size = " + element.getSize().toString() + " Texts:" + Arrays.deepToString(element.getTexts()));
    }

    /** Фиксирует изменение формы связи, сделанное в холсте, чтобы его можно было отменить. */
    public void editConnector(DiagramConnector connector, ConnectorState before) {
        invoker.executeCommand(new EditConnectorCommand(connector, before));
        System.out.println("Connector edited: " + connector.getType());
    }

    /** Переключает связь между ортогональной и прямой (отменяется). */
    public void setConnectorOrthogonal(DiagramConnector connector, boolean orthogonal) {
        if (connector.isOrthogonal() == orthogonal) {
            return;
        }
        invoker.executeCommand(new SetConnectorOrthogonalCommand(connector, orthogonal));
        System.out.println("Connector orthogonal: " + orthogonal);
    }

    public void resizeElement(DiagramElement element, Point2D newSize) {
        invoker.executeCommand(new ResizeElementCommand(model, element, newSize));
        System.out.println("Element resized: " + newSize.toString());
    }

    public void removeElement(DiagramElement element) {
        invoker.executeCommand(new RemoveElementCommand(model, element));
        System.out.println("Element removed");
    }

    /** Удаляет несколько выбранных элементов одной командой (отмена возвращает все). */
    public void removeElements(List<DiagramElement> elements) {
        if (elements == null || elements.isEmpty()) {
            return;
        }
        invoker.executeCommand(new RemoveElementsCommand(model, elements));
        System.out.println("Elements removed: " + elements.size());
    }

    public Diagram getModel() {
        return model;
    }

    public void saveToFile(File file) {
        try {
            Memento memento = model.createMemento();
            history.saveToFile(memento, file);
            System.out.println("Diagram saved");
        } catch (IOException e) {
            throw new IllegalStateException("Не удалось сохранить файл «" + file.getName() + "»: "
                    + (e.getMessage() == null ? e.toString() : e.getMessage()), e);
        }
    }

    public void loadFromFile(File file) {
        try {
            Memento memento = history.loadFromFile(file);
            model.restore(memento);
            invoker.clear();
            System.out.println("Diagram loaded");
        } catch (Exception e) {
            throw new IllegalStateException("Не удалось открыть файл «" + file.getName() + "»: "
                    + (e.getMessage() == null ? e.toString() : e.getMessage()), e);
        }
    }

    /** Открывает импортированную схему: она заменяет текущую, история отмены начинается заново. */
    public void importDiagram(Memento memento) {
        model.restore(memento);
        invoker.clear();
        System.out.println("Diagram imported");
    }

    /** Упорядочивает диаграмму по требованиям: блоки, связи и подписи расставляются автоматически (отменяется). */
    public void arrangeDiagram() {
        arrangeDiagram(0);
    }

    /** То же с выравниванием блоков по сетке с шагом grid (0 или 1 — без выравнивания). */
    public void arrangeDiagram(double grid) {
        arrangeDiagram(grid, List.of());
    }

    /** То же с приоритетными (выделенными) соединителями. */
    public void arrangeDiagram(double grid, Collection<DiagramConnector> priority) {
        if (model.getElements().isEmpty()) {
            return;
        }
        invoker.executeCommand(new ArrangeCommand(model, grid, priority));
        System.out.println("Diagram arranged");
    }

    public boolean isUndoEmpty() {
        return !invoker.canUndo();
    }

    public boolean isRedoEmpty() {
        return !invoker.canRedo();
    }

}
