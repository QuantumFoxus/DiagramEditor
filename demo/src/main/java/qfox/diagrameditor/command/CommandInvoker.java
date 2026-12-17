package qfox.diagrameditor.command;

import java.util.ArrayDeque;
import java.util.Deque;

public class CommandInvoker {

    private Deque<Command> undoStack = new ArrayDeque<>();
    private Deque<Command> redoStack = new ArrayDeque<>();

    public void executeCommand(Command command) {
        command.execute();
        undoStack.push(command);
        redoStack.clear();
    }

    /**
     * Выполняет команду; если coalesce и верх истории — изменение того же элемента, заменяет его,
     * сохраняя в истории одно действие на всю серию правок.
     */
    public void executeCommand(Command command, boolean coalesce) {
        if (coalesce && !undoStack.isEmpty()
                && undoStack.peek() instanceof UpdateElementCommand previous
                && command instanceof UpdateElementCommand current
                && previous.sameElement(current)) {
            undoStack.pop();
            previous.undo();                 // восстановить исходное состояние серии
            current.execute();
            undoStack.push(current);
            redoStack.clear();
            return;
        }
        executeCommand(command);
    }

    public void undoLast() {
        if (canUndo()) {
            Command command = undoStack.pop();
            command.undo();
            redoStack.push(command);
        }
    }

    public void redoLast() {
        if (canRedo()) {
            Command command = redoStack.pop();
            command.execute();
            undoStack.push(command);
        }
    }

    public boolean canUndo() {
        return !undoStack.isEmpty();
    }

    public boolean canRedo() {
        return !redoStack.isEmpty();
    }

    public void clear() {
        undoStack.clear();
        redoStack.clear();
    }
}
