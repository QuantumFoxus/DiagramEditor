module qfox.DiagramEditor {
    requires javafx.controls;
    requires javafx.fxml;
    requires javafx.swing;
    requires com.google.gson;
    requires java.desktop;
    requires java.prefs;
    requires java.xml;
    exports qfox.diagrameditor.app;
    opens qfox.diagrameditor.app to javafx.fxml;
    opens qfox.diagrameditor.memento to com.google.gson;
}
