package qfox.diagrameditor.command;

import java.util.ArrayList;
import java.util.List;

import qfox.diagrameditor.elements.Diagram;
import qfox.diagrameditor.elements.DiagramElement;

/** Добавление нескольких элементов (вставка из буфера) одной командой. */
public class AddElementsCommand implements Command {

    private final Diagram diagram;
    private final List<DiagramElement> elements;

    public AddElementsCommand(Diagram diagram, List<DiagramElement> elements) {
        this.diagram = diagram;
        this.elements = new ArrayList<>(elements);
    }

    @Override
    public void execute() {
        for (DiagramElement element : elements) {
            if (!diagram.getElements().contains(element)) {
                diagram.addElement(element);
            }
        }
    }

    @Override
    public void undo() {
        for (int i = elements.size() - 1; i >= 0; i--) {
            diagram.removeElement(elements.get(i));
        }
    }
}
