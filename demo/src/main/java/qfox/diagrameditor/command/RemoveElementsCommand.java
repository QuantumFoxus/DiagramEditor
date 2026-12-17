package qfox.diagrameditor.command;

import java.util.ArrayList;
import java.util.List;

import qfox.diagrameditor.elements.Diagram;
import qfox.diagrameditor.elements.DiagramConnector;
import qfox.diagrameditor.elements.DiagramElement;

/** Удаление сразу нескольких выбранных элементов; отмена возвращает все на свои места. */
public class RemoveElementsCommand implements Command {

    private final List<RemoveElementCommand> parts = new ArrayList<>();

    public RemoveElementsCommand(Diagram diagram, List<DiagramElement> elements) {
        // сначала связи, потом узлы: так отвязка и восстановление концов не пересекаются
        for (DiagramElement element : elements) {
            if (element instanceof DiagramConnector) {
                parts.add(new RemoveElementCommand(diagram, element));
            }
        }
        for (DiagramElement element : elements) {
            if (!(element instanceof DiagramConnector)) {
                parts.add(new RemoveElementCommand(diagram, element));
            }
        }
    }

    @Override
    public void execute() {
        for (RemoveElementCommand part : parts) {
            part.execute();
        }
    }

    @Override
    public void undo() {
        for (int i = parts.size() - 1; i >= 0; i--) {
            parts.get(i).undo();
        }
    }
}
