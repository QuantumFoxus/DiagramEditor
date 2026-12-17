package qfox.diagrameditor.command;

import qfox.diagrameditor.elements.ConnectorState;
import qfox.diagrameditor.elements.DiagramConnector;

/** Переключение связи «ортогональная / прямая» из панели параметров (отменяется). */
public class SetConnectorOrthogonalCommand implements Command {

    private final DiagramConnector connector;
    private final boolean newOrthogonal;
    private final boolean oldOrthogonal;
    private final Boolean oldOverride;
    private final ConnectorState oldState;
    private ConnectorState newState;

    public SetConnectorOrthogonalCommand(DiagramConnector connector, boolean orthogonal) {
        this.connector = connector;
        this.newOrthogonal = orthogonal;
        this.oldOrthogonal = connector.isOrthogonal();
        this.oldOverride = connector.getOrthogonalOverride();
        this.oldState = connector.saveState();
    }

    @Override
    public void execute() {
        if (newState == null) {
            connector.setOrthogonal(newOrthogonal);
            connector.applyState(oldState);
            if (!newOrthogonal) {
                connector.clearPoints();        // прямая связь идёт между концами без старых изломов
            }
            connector.invalidate();
            newState = connector.saveState();
        } else {
            connector.setOrthogonal(newOrthogonal);
            connector.applyState(newState);
        }
    }

    @Override
    public void undo() {
        connector.setOrthogonalOverride(oldOverride);
        connector.applyState(oldState);
    }
}
