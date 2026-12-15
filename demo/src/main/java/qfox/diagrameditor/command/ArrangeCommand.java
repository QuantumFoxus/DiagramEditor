package qfox.diagrameditor.command;

import qfox.diagrameditor.arrange.DiagramArrange;
import qfox.diagrameditor.elements.Diagram;
import qfox.diagrameditor.memento.Memento;

/**
 * Упорядочивание диаграммы: автоматическая расстановка блоков, связей и подписей по требованиям.
 * Изменения сохраняются снимками модели до и после, поэтому отменяются и повторяются как обычная правка.
 */
public class ArrangeCommand implements Command {

    private final Diagram diagram;
    private Memento before;
    private Memento after;

    public ArrangeCommand(Diagram diagram) {
        this.diagram = diagram;
    }

    @Override
    public void execute() {
        if (after != null) {
            diagram.restore(after);
            return;
        }
        before = diagram.createMemento();
        DiagramArrange.arrange(diagram);
        after = diagram.createMemento();
    }

    @Override
    public void undo() {
        if (before != null) {
            diagram.restore(before);
        }
    }
}
