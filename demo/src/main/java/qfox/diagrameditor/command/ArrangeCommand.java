package qfox.diagrameditor.command;

import java.util.Collection;
import java.util.List;

import qfox.diagrameditor.arrange.DiagramArrange;
import qfox.diagrameditor.elements.DiagramConnector;
import qfox.diagrameditor.elements.Diagram;
import qfox.diagrameditor.memento.Memento;

/**
 * Упорядочивание диаграммы: автоматическая расстановка блоков, связей и подписей по требованиям.
 * Изменения сохраняются снимками модели до и после, поэтому отменяются и повторяются как обычная правка.
 */
public class ArrangeCommand implements Command {

    private final Diagram diagram;
    private final double grid;
    private final List<DiagramConnector> priority;
    private Memento before;
    private Memento after;

    public ArrangeCommand(Diagram diagram) {
        this(diagram, 0);
    }

    /** grid — шаг сетки, по которой выравниваются блоки (0 или 1 — без выравнивания). */
    public ArrangeCommand(Diagram diagram, double grid) {
        this(diagram, grid, List.of());
    }

    /** priority — выделенные соединители, прокладываемые в первую очередь. */
    public ArrangeCommand(Diagram diagram, double grid, Collection<DiagramConnector> priority) {
        this.diagram = diagram;
        this.grid = grid;
        this.priority = priority == null ? List.of() : List.copyOf(priority);
    }

    @Override
    public void execute() {
        if (after != null) {
            diagram.restore(after);
            return;
        }
        before = diagram.createMemento();
        try {
            DiagramArrange.arrange(diagram, grid, priority);
        } catch (RuntimeException | Error ex) {
            diagram.restore(before);        // при сбое схема остаётся в исходном виде
            after = null;
            throw ex;
        }
        after = diagram.createMemento();
    }

    @Override
    public void undo() {
        if (before != null) {
            diagram.restore(before);
        }
    }
}
