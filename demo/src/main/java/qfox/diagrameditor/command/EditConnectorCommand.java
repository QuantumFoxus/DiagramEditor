package qfox.diagrameditor.command;

import qfox.diagrameditor.elements.ConnectorState;
import qfox.diagrameditor.elements.DiagramConnector;

/**
 * Изменение формы связи: перенос концов, добавление, перенос и удаление промежуточных точек,
 * сдвиг подписей. Состояние «до» фиксируется в начале редактирования, «после» — при создании команды.
 */
public class EditConnectorCommand implements Command {

    private final DiagramConnector connector;
    private final ConnectorState before;
    private final ConnectorState after;

    public EditConnectorCommand(DiagramConnector connector, ConnectorState before) {
        this.connector = connector;
        this.before = before;
        this.after = connector.saveState();
    }

    @Override
    public void execute() {
        connector.applyState(after);
    }

    @Override
    public void undo() {
        connector.applyState(before);
    }
}
