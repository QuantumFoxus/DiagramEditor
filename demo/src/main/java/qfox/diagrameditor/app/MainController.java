package qfox.diagrameditor.app;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.prefs.Preferences;

import javax.imageio.ImageIO;

import qfox.diagrameditor.controller.DiagramController;
import qfox.diagrameditor.check.DiagramCheck;
import qfox.diagrameditor.check.Issue;
import qfox.diagrameditor.elementShapes.CanvasPalette;
import qfox.diagrameditor.elementShapes.NotationShapes;
import qfox.diagrameditor.elementShapes.ShapesFactory;
import qfox.diagrameditor.elementShapes.TextMetrics;
import qfox.diagrameditor.elementShapes.TextShape;
import qfox.diagrameditor.elements.ConnectorState;
import qfox.diagrameditor.elements.ConnectorTrunks;
import qfox.diagrameditor.elements.DiagramConnector;
import qfox.diagrameditor.elements.DiagramElement;
import qfox.diagrameditor.elements.DiagramNode;
import qfox.diagrameditor.imp.DiagramImport;
import qfox.diagrameditor.imp.NodeFit;
import qfox.diagrameditor.memento.HistoryManager;
import qfox.diagrameditor.memento.Memento;
import javafx.animation.FadeTransition;
import javafx.animation.ParallelTransition;
import javafx.animation.TranslateTransition;
import javafx.application.Platform;
import javafx.embed.swing.SwingFXUtils;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.geometry.Bounds;
import javafx.geometry.Insets;
import javafx.geometry.Point2D;
import javafx.geometry.Pos;
import javafx.geometry.Rectangle2D;
import javafx.scene.Cursor;
import javafx.scene.Node;
import javafx.scene.SnapshotParameters;
import javafx.scene.control.Accordion;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.control.ChoiceDialog;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.DialogPane;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Spinner;
import javafx.scene.control.SpinnerValueFactory;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputControl;
import javafx.scene.control.TitledPane;
import javafx.scene.control.Tooltip;
import javafx.scene.image.WritableImage;
import javafx.scene.input.ContextMenuEvent;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.scene.transform.Scale;
import javafx.stage.FileChooser;
import javafx.util.Duration;

public class MainController implements CanvasListener {

    private static final String[] FONTS = {"System", "Times New Roman", "Arial", "Segoe UI", "Verdana", "Courier New"};
    private static final String DEFAULT_HINT = "Выберите элемент слева и щёлкните на холсте. Связь проведите мышью от узла к узлу.";
    private static final String ACTIVE_TOOL_CLASS = "active-tool";
    private static final String THEME_LIGHT = "theme-light";
    private static final String THEME_DARK = "theme-dark";
    private static final Preferences PREFS = Preferences.userNodeForPackage(MainController.class);

    @FXML
    private BorderPane MainPane;

    @FXML
    private ScrollPane canvasScroll;

    @FXML
    private Pane canvasPane;

    @FXML
    private Pane canvasHost;

    @FXML
    private Accordion elementsAccordion;

    @FXML
    private ScrollPane propertiesPane;

    @FXML
    private Spinner<Integer> GridSizeSpinner;

    @FXML
    private ComboBox<String> fontBox;

    @FXML
    private Spinner<Integer> fontSizeSpinner;

    @FXML
    private Label hintLabel;

    @FXML
    private Button themeButton;

    @FXML
    private Label zoomLabel;

    @FXML
    private Button undoButton;

    @FXML
    private Button redoButton;

    @FXML
    private TextField paletteFilter;

    @FXML
    private CheckBox gridCheckBox;

    private boolean darkTheme;

    private double zoom = 1.0;
    private final double zoomFactor = 1.1;
    private static final double CANVAS_SIZE = 9000;
    private static final double CANVAS_PAD = 2000;      // запас вокруг холста: диаграмму у края можно поставить в центр окна
    private Scale zoomScale;
    private double diagramCenterX, diagramCenterY;  // центр показанной схемы: к нему окно возвращается при смене размера
    private boolean autoCenter;                     // схема ещё показана целиком: прокрутку и масштаб не меняли вручную
    private boolean settingScroll;                  // значения прокрутки выставляются программно
    private boolean resizing;                       // окно меняет размер: прокрутка меняется вслед за областью просмотра

    private DiagramController controller;
    private CanvasView view;

    private boolean addMode = false;
    private String selectedType = "none";
    private Button activeButton;
    private DiagramElement lastSelected;
    private TextArea firstText;         // первое текстовое поле панели параметров

    // живой предпросмотр текста из панели параметров (одна команда отмены на сеанс правки)
    private DiagramElement livePreviewElement;
    private Point2D livePreviewBaseSize;
    private String[] livePreviewBaseTexts;
    private boolean livePreviewDirty;
    private boolean livePreviewSuppressing;

    private final List<DiagramElement> clipboard = new ArrayList<>();
    private int pasteCount;
    private ContextMenu canvasMenu;
    private boolean middlePanning;
    private double panSceneX, panSceneY, panH, panV;

    @FXML
    private void onUndoClicked(ActionEvent event) {
        controller.undo();
        updateCanvas();
        view.unselect();
    }

    @FXML
    private void onRedoClicked(ActionEvent event) {
        controller.redo();
        updateCanvas();
        view.unselect();
    }

    @FXML
    private void onDeleteClicked(ActionEvent event) {
        deleteSelection();
    }

    private void deleteSelection() {
        List<DiagramElement> selected = view.getSelectedElements();
        if (!selected.isEmpty()) {
            if (selected.size() > 1) {
                controller.removeElements(selected);
            } else {
                controller.removeElement(selected.get(0));
            }
            updateCanvas();
            view.unselect();
            showHint("Удалено элементов: " + selected.size() + ".");
        } else if (lastSelected != null) {
            controller.removeElement(lastSelected);
            updateCanvas();
            view.unselect();
            showHint("Элемент удалён.");
        }
    }

    @FXML
    private void onSaveClicked(ActionEvent event) {
        SaveFile();
    }

    @FXML
    private void onLoadClicked(ActionEvent event) {
        if (!confirmDiscard("Загрузить диаграмму", "Загрузить диаграмму?")) {
            return;
        }
        FileChooser fileChooser = new FileChooser();
        fileChooser.setTitle("Open diagram");
        fileChooser.getExtensionFilters().add(
                new FileChooser.ExtensionFilter("Diagram files (*.dia)", "*.dia")
        );
        File dir = lastDirectory();
        if (dir != null) {
            fileChooser.setInitialDirectory(dir);
        }

        File file = fileChooser.showOpenDialog(MainPane.getScene().getWindow());
        if (file != null) {
            rememberDirectory(file);
            try {
                openFile(file);
            } catch (RuntimeException ex) {
                showErrorAlert("Открытие диаграммы", "Не удалось открыть файл", ex);
            }
        }
    }

    @FXML
    private void onCreateClicked(ActionEvent event) {
        if (!confirmDiscard("Создать новую диаграмму", "Создать новую диаграмму?")) {
            return;
        }

        controller = new DiagramController("unnamed");
        rememberFont();
        view.unselect();
        updateCanvas();
        autoCenter = false;
        canvasScroll.setHvalue(0.5);
        canvasScroll.setVvalue(0.5);
    }

    /**
     * Спрашивает, что делать с несохранёнными изменениями, перед тем как текущая диаграмма будет заменена.
     * Возвращает true, когда можно продолжать.
     */
    private boolean confirmDiscard(String title, String header) {
        if (controller.isUndoEmpty()) {
            return true;
        }
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
        styleDialog(alert);
        alert.setTitle(title);
        alert.setHeaderText(header);
        alert.setContentText("ВНИМАНИЕ! Имеются не сохраненные изменения.\nЖелаете сохранить?");

        ButtonType saveBtn = new ButtonType("Сохранить");
        ButtonType discardBtn = new ButtonType("Не сохранять");
        ButtonType cancelBtn = new ButtonType("Отменить", ButtonBar.ButtonData.CANCEL_CLOSE);

        alert.getButtonTypes().setAll(saveBtn, discardBtn, cancelBtn);

        Optional<ButtonType> result = alert.showAndWait();

        if (result.isEmpty() || result.get() == cancelBtn) {
            return false;
        }

        if (result.get() == saveBtn) {
            return SaveFile();
        }
        return true;
    }

    @FXML
    private void onImportClicked(ActionEvent event) {
        if (!confirmDiscard("Импорт схемы", "Импортировать схему?")) {
            return;
        }
        FileChooser fileChooser = new FileChooser();
        fileChooser.setTitle("Импорт схемы");
        fileChooser.getExtensionFilters().addAll(
                new FileChooser.ExtensionFilter("Схемы для импорта (*.drawio, *.json, *.mmd)",
                        "*.drawio", "*.xml", "*.json", "*.mmd"),
                new FileChooser.ExtensionFilter("draw.io (*.drawio, *.xml)", "*.drawio", "*.xml"),
                new FileChooser.ExtensionFilter("Модель записки (*.json)", "*.json"),
                new FileChooser.ExtensionFilter("Mermaid (*.mmd)", "*.mmd")
        );

        File dir = lastDirectory();
        if (dir != null) {
            fileChooser.setInitialDirectory(dir);
        }
        File file = fileChooser.showOpenDialog(MainPane.getScene().getWindow());
        if (file == null) {
            return;
        }
        rememberDirectory(file);
        try {
            Memento memento = importFile(file);
            List<Memento.ElementData> elements = memento.getElementsData();
            long nodes = elements.stream().filter(el -> ShapesFactory.isNodeType(el.type)).count();
            showHint("Схема импортирована: узлов — " + nodes + ", связей — " + (elements.size() - nodes)
                    + ". Теперь её можно править и сохранить как .dia.");
        } catch (Exception e) {
            Alert alert = new Alert(Alert.AlertType.ERROR);
            styleDialog(alert);
            alert.setTitle("Импорт схемы");
            alert.setHeaderText("Схема не импортирована");
            alert.setContentText(e.getMessage() == null ? e.toString() : e.getMessage());
            alert.showAndWait();
        }
    }

    /** Импортирует схему другой программы (draw.io, модель записки, Mermaid) и открывает её как диаграмму редактора. */
    public Memento importFile(File file) throws IOException {
        Memento memento = DiagramImport.read(file.toPath());
        controller.importDiagram(memento);
        ConnectorTrunks.harmonize(controller.getModel());
        view.unselect();
        applyDiagramFont();
        updateCanvas();
        showDiagram();
        return controller.getModel().createMemento();
    }

    @FXML
    private void onArrangeClicked(ActionEvent event) {
        if (controller.getModel().getElements().isEmpty()) {
            showHint("Холст пуст: упорядочивать нечего.");
            return;
        }
        try {
            List<Issue> issues = arrangeCurrent();
            showHint("Схема упорядочена. " + DiagramCheck.summary(issues));
        } catch (Throwable error) {
            // сбой упорядочивания не должен закрывать редактор: показываем причину в строке подсказки
            error.printStackTrace();
            try {
                view.unselect();
                updateCanvas();
            } catch (Throwable ignored) {
                // схема уже возвращена к исходному виду
            }
            String message = error.getMessage();
            showHint("Не удалось упорядочить схему: " + error.getClass().getSimpleName()
                    + (message == null || message.isBlank() ? "" : " — " + message));
        }
    }

    /** Текущая модель диаграммы (для проверок и пакетных режимов). */
    public qfox.diagrameditor.elements.Diagram getModel() {
        return controller.getModel();
    }

    /**
     * Упорядочивает текущую диаграмму по требованиям (зазоры, наконечники, якоря, маршруты, подписи)
     * и возвращает находки проверки после упорядочивания. Действие отменяется как обычная правка.
     */
    public List<Issue> arrangeCurrent() {
        controller.arrangeDiagram(view.getGridSize());
        view.unselect();
        applyDiagramFont();
        updateCanvas();
        showDiagram();
        return DiagramCheck.check(controller.getModel());
    }

    @FXML
    private void onExportClicked(ActionEvent event) {
        ChoiceDialog<String> scaleDialog = new ChoiceDialog<>("3 — для печати", "1 — как на экране", "2", "3 — для печати");
        styleDialog(scaleDialog);
        scaleDialog.setTitle("Экспорт в PNG");
        scaleDialog.setHeaderText("Масштаб экспорта");
        scaleDialog.setContentText("Во сколько раз увеличить изображение:");
        scaleDialog.showAndWait().ifPresent(choice -> {
            FileChooser chooser = new FileChooser();
            chooser.setTitle("Export to PNG");
            chooser.getExtensionFilters().add(
                    new FileChooser.ExtensionFilter("PNG Image (*.png)", "*.png")
            );
            File dir = lastDirectory();
            if (dir != null) {
                chooser.setInitialDirectory(dir);
            }

            File file = chooser.showSaveDialog(MainPane.getScene().getWindow());
            if (file != null) {
                rememberDirectory(file);
                try {
                    exportPng(file, Double.parseDouble(choice.substring(0, 1)));
                    showHint("Рисунок сохранён: " + file.getName());
                } catch (RuntimeException ex) {
                    showErrorAlert("Экспорт в PNG", "Не удалось сохранить рисунок", ex);
                }
            }
        });
    }

    /**
     * Записывает диаграмму в PNG: только область с элементами (с полями 10 px), белый фон,
     * без сетки и рамки выделения. Масштаб больше единицы нужен для печати.
     */
    public void exportPng(File file, double scale) {
        double savedZoom = zoom;
        double savedGrid = view.getGridSize();
        List<DiagramElement> savedSelection = view.getSelectedElements();
        double savedLayoutX = canvasPane.getLayoutX(), savedLayoutY = canvasPane.getLayoutY();
        boolean savedDarkTheme = darkTheme;

        // PNG всегда сохраняется в светлой теме, даже если редактор в тёмной
        if (savedDarkTheme) {
            CanvasPalette.setDark(false);
            MainPane.getStyleClass().remove(THEME_DARK);
            MainPane.getStyleClass().add(THEME_LIGHT);
            MainPane.applyCss();
        }
        zoom = 1;
        applyZoom();
        view.setGridSize(1);
        view.unselect();
        updateCanvas();

        try {
            // надписи ещё не разложены: без этого их размеры не попадают в границы снимка
            canvasPane.applyCss();
            canvasPane.requestLayout();
            canvasPane.layout();
            Double minX = null, minY = null, maxX = null, maxY = null;
            for (Node node : canvasPane.getChildren()) {
                Bounds b = node.getBoundsInParent();
                minX = minX == null ? b.getMinX() : Math.min(minX, b.getMinX());
                minY = minY == null ? b.getMinY() : Math.min(minY, b.getMinY());
                maxX = maxX == null ? b.getMaxX() : Math.max(maxX, b.getMaxX());
                maxY = maxY == null ? b.getMaxY() : Math.max(maxY, b.getMaxY());
            }
            if (minX == null) {
                return;
            }

            double offset = 10;
            SnapshotParameters params = new SnapshotParameters();
            params.setTransform(new Scale(scale, scale));
            // окно снимка задаётся в координатах родителя холста: холст временно ставится в начало координат
            canvasPane.setLayoutX(0);
            canvasPane.setLayoutY(0);
            params.setViewport(new Rectangle2D(
                    (minX - offset) * scale, (minY - offset) * scale,
                    (maxX - minX + offset * 2) * scale,
                    (maxY - minY + offset * 2) * scale
            ));
            params.setFill(Color.WHITE);

            WritableImage img = canvasPane.snapshot(params, null);
            try (FileOutputStream out = new FileOutputStream(file)) {
                ImageIO.write(SwingFXUtils.fromFXImage(img, null), "png", out);
            }
        } catch (IOException e) {
            throw new IllegalStateException("Не удалось сохранить рисунок «" + file.getName() + "»: "
                    + (e.getMessage() == null ? e.toString() : e.getMessage()), e);
        } finally {
            canvasPane.setLayoutX(savedLayoutX);
            canvasPane.setLayoutY(savedLayoutY);
            if (savedDarkTheme) {
                MainPane.getStyleClass().remove(THEME_LIGHT);
                MainPane.getStyleClass().add(THEME_DARK);
            }
            CanvasPalette.setDark(savedDarkTheme);
            view.setGridSize(savedGrid);
            zoom = savedZoom;
            applyZoom();
            updateCanvas();
            List<DiagramElement> restore = new ArrayList<>();
            for (DiagramElement element : savedSelection) {
                if (controller.getModel().getElements().contains(element)) {
                    restore.add(element);
                }
            }
            if (!restore.isEmpty()) {
                view.selectMultiple(restore);
            }
        }
    }

    /** Открывает файл диаграммы: новый формат (JSON) или файл первой версии (двоичная сериализация). */
    public void openFile(File file) {
        controller.loadFromFile(file);
        ConnectorTrunks.harmonize(controller.getModel());
        view.unselect();
        applyDiagramFont();
        updateCanvas();
        showDiagram();
    }

    /** Ставит диаграмму в центр окна редактора и, если она не помещается, уменьшает масштаб до видимой целиком. */
    private void showDiagram() {
        double minX = Double.MAX_VALUE, minY = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, maxY = -Double.MAX_VALUE;
        for (DiagramElement element : controller.getModel().getElements()) {
            if (element instanceof DiagramNode node) {
                Point2D pos = node.getPosition(), size = node.getSize();
                minX = Math.min(minX, pos.getX());
                minY = Math.min(minY, pos.getY());
                maxX = Math.max(maxX, pos.getX() + size.getX());
                maxY = Math.max(maxY, pos.getY() + size.getY());
            } else if (element instanceof DiagramConnector connector) {
                for (Point2D p : connector.route()) {
                    minX = Math.min(minX, p.getX());
                    minY = Math.min(minY, p.getY());
                    maxX = Math.max(maxX, p.getX());
                    maxY = Math.max(maxY, p.getY());
                }
            }
        }
        if (minX == Double.MAX_VALUE) {
            autoCenter = false;
            return;
        }
        double viewportW = canvasScroll.getViewportBounds().getWidth();
        double viewportH = canvasScroll.getViewportBounds().getHeight();
        if (viewportW <= 0 || viewportH <= 0) {
            Platform.runLater(this::showDiagram);
            return;
        }
        double margin = 48;
        double fit = Math.min(1.0, Math.min((viewportW - 2 * margin) / Math.max(1, maxX - minX),
                (viewportH - 2 * margin) / Math.max(1, maxY - minY)));
        zoom = Math.max(0.1, Math.min(10, fit));
        diagramCenterX = (minX + maxX) / 2;
        diagramCenterY = (minY + maxY) / 2;
        autoCenter = true;
        applyZoom();
        canvasScroll.layout();          // новый размер холста применяется до пересчёта прокрутки
        centerOn(diagramCenterX, diagramCenterY);
        canvasScroll.layout();
        Platform.runLater(this::recenterDiagram);   // повтор после кадра: окно могло ещё не перестроиться
    }

    /** Возвращает показанную схему в центр окна после изменения его размера (если её не прокручивали вручную). */
    private void recenterDiagram() {
        if (!autoCenter) {
            return;
        }
        centerOn(diagramCenterX, diagramCenterY);
        canvasScroll.layout();
    }

    /** Прокручивает холст так, чтобы точка диаграммы оказалась в центре видимой области. */
    private void centerOn(double x, double y) {
        double viewportW = canvasScroll.getViewportBounds().getWidth();
        double viewportH = canvasScroll.getViewportBounds().getHeight();
        if (viewportW <= 0 || viewportH <= 0) {
            Platform.runLater(() -> centerOn(x, y));
            return;
        }
        double contentW = 2 * CANVAS_PAD + CANVAS_SIZE * zoom;
        double contentH = 2 * CANVAS_PAD + CANVAS_SIZE * zoom;
        double hMax = Math.max(0, contentW - viewportW);
        double vMax = Math.max(0, contentH - viewportH);
        double scrollLeft = CANVAS_PAD + x * zoom - viewportW / 2;
        double scrollTop = CANVAS_PAD + y * zoom - viewportH / 2;
        settingScroll = true;
        try {
            if (hMax > 0) {
                canvasScroll.setHvalue(Math.max(0, Math.min(1, scrollLeft / hMax)));
            }
            if (vMax > 0) {
                canvasScroll.setVvalue(Math.max(0, Math.min(1, scrollTop / vMax)));
            }
        } finally {
            settingScroll = false;
        }
    }

    /** Сохраняет диаграмму; true — файл записан, false — пользователь отменил или произошла ошибка. */
    private boolean SaveFile() {
        FileChooser fileChooser = new FileChooser();
        fileChooser.setTitle("Save diagram");
        fileChooser.getExtensionFilters().add(
                new FileChooser.ExtensionFilter("Diagram files (*.dia)", "*.dia")
        );
        File dir = lastDirectory();
        if (dir != null) {
            fileChooser.setInitialDirectory(dir);
        }

        File file = fileChooser.showSaveDialog(MainPane.getScene().getWindow());
        if (file != null) {
            rememberDirectory(file);
            rememberFont();
            try {
                controller.saveToFile(file);
                showHint("Схема сохранена: " + file.getName());
                return true;
            } catch (RuntimeException ex) {
                showErrorAlert("Сохранение диаграммы", "Не удалось сохранить файл", ex);
                return false;
            }
        }
        return false;
    }

    /** Показывает сообщение об ошибке в оформлении текущей темы. */
    private void showErrorAlert(String title, String header, Throwable error) {
        Alert alert = new Alert(Alert.AlertType.ERROR);
        styleDialog(alert);
        alert.setTitle(title);
        alert.setHeaderText(header);
        String message = error == null ? null : error.getMessage();
        alert.setContentText(message == null || message.isBlank() ? String.valueOf(error) : message);
        alert.showAndWait();
    }

    /** Оформляет диалог в текущей теме окна. */
    private void styleDialog(Dialog<?> dialog) {
        DialogPane pane = dialog.getDialogPane();
        java.net.URL css = MainController.class.getResource("/qfox/diagrameditor/app.css");
        if (css != null && !pane.getStylesheets().contains(css.toExternalForm())) {
            pane.getStylesheets().add(css.toExternalForm());
        }
        pane.getStyleClass().removeAll(THEME_LIGHT, THEME_DARK);
        pane.getStyleClass().add(darkTheme ? THEME_DARK : THEME_LIGHT);
    }

    /** Последний каталог, в котором открывали или сохраняли файл. */
    private File lastDirectory() {
        try {
            String dir = PREFS.get("lastDir", "");
            if (!dir.isEmpty()) {
                File file = new File(dir);
                if (file.isDirectory()) {
                    return file;
                }
            }
        } catch (RuntimeException e) {
            // настройка недоступна — диалог откроется в каталоге по умолчанию
        }
        return null;
    }

    private void rememberDirectory(File file) {
        if (file == null) {
            return;
        }
        File dir = file.isDirectory() ? file : file.getParentFile();
        if (dir == null) {
            return;
        }
        try {
            PREFS.put("lastDir", dir.getAbsolutePath());
        } catch (RuntimeException e) {
            // настройка не сохраняется — не мешаем работе
        }
    }

    @FXML
    private void initialize() {
        controller = new DiagramController();
        view = new CanvasView();

        view.setListener(this);
        view.setLinkTool(() -> addMode ? selectedType : null);

        darkTheme = readDarkTheme();
        applyTheme();
        themeButton.setTooltip(new Tooltip("Переключить светлую или тёмную тему оформления"));
        initPalette();
        paletteFilter.textProperty().addListener((o, a, b) -> initPalette());
        gridCheckBox.setTooltip(new Tooltip("Показать или скрыть сетку холста"));
        initFontControls();
        TextMetrics.attach(MainPane);     // эталонная надпись для замера текста при импорте схем

        MainPane.setOnKeyPressed(ev -> {
            boolean typing = ev.getTarget() instanceof TextInputControl;
            if (!typing && ev.isControlDown() && ev.getCode() == KeyCode.Z) {
                onUndoClicked(null);
                ev.consume();
            } else if (!typing && ev.isControlDown() && ev.getCode() == KeyCode.Y) {
                onRedoClicked(null);
                ev.consume();
            } else if (!typing && ev.isControlDown() && ev.getCode() == KeyCode.C) {
                copySelection();
                ev.consume();
            } else if (!typing && ev.isControlDown() && ev.getCode() == KeyCode.X) {
                cutSelection();
                ev.consume();
            } else if (!typing && ev.isControlDown() && ev.getCode() == KeyCode.V) {
                pasteClipboard();
                ev.consume();
            } else if (!typing && ev.isControlDown() && ev.getCode() == KeyCode.A) {
                selectAllElements();
                ev.consume();
            } else if (ev.isControlDown() && ev.getCode() == KeyCode.S) {
                SaveFile();
                ev.consume();
            } else if (ev.isControlDown() && ev.getCode() == KeyCode.O) {
                onLoadClicked(null);
                ev.consume();
            } else if (ev.isControlDown() && (ev.getCode() == KeyCode.EQUALS || ev.getCode() == KeyCode.PLUS
                    || ev.getCode() == KeyCode.ADD)) {
                zoomAtCenter(zoom * zoomFactor);
                ev.consume();
            } else if (ev.isControlDown() && (ev.getCode() == KeyCode.MINUS || ev.getCode() == KeyCode.SUBTRACT)) {
                zoomAtCenter(zoom / zoomFactor);
                ev.consume();
            } else if (ev.isControlDown() && (ev.getCode() == KeyCode.DIGIT0 || ev.getCode() == KeyCode.NUMPAD0)) {
                zoomAtCenter(1.0);
                ev.consume();
            } else if (!ev.isControlDown() && !(ev.getTarget() instanceof TextInputControl) && nudgeSelected(ev.getCode())) {
                ev.consume();
            } else if (!typing && ev.getCode() == KeyCode.DELETE) {
                onDeleteClicked(null);
                ev.consume();
            } else if (ev.getCode() == KeyCode.ESCAPE && addMode) {
                setTool("none", null);
                ev.consume();
            } else if (!typing && ev.getCode() == KeyCode.ESCAPE && view.hasSelection()) {
                view.unselect();
                ev.consume();
            }
        });
        initActionTooltips();
        showPropertiesPlaceholder();

        // перетаскивание файла в окно: .dia открывается, схемы импорта — импортируются
        MainPane.setOnDragOver(ev -> {
            if (ev.getDragboard().hasFiles()) {
                ev.acceptTransferModes(javafx.scene.input.TransferMode.COPY);
            }
            ev.consume();
        });
        MainPane.setOnDragDropped(ev -> {
            boolean done = false;
            if (ev.getDragboard().hasFiles() && !ev.getDragboard().getFiles().isEmpty()) {
                File file = ev.getDragboard().getFiles().get(0);
                String lower = file.getName().toLowerCase();
                try {
                    if (lower.endsWith(".dia")) {
                        if (confirmDiscard("Загрузить диаграмму", "Загрузить диаграмму?")) {
                            openFile(file);
                            done = true;
                        }
                    } else if (lower.endsWith(".drawio") || lower.endsWith(".xml") || lower.endsWith(".json")
                            || lower.endsWith(".mmd") || lower.endsWith(".md") || lower.endsWith(".txt")) {
                        if (confirmDiscard("Импорт схемы", "Импортировать схему?")) {
                            Memento memento = importFile(file);
                            List<Memento.ElementData> elements = memento.getElementsData();
                            long nodes = elements.stream().filter(el -> ShapesFactory.isNodeType(el.type)).count();
                            showHint("Схема импортирована: узлов — " + nodes + ", связей — " + (elements.size() - nodes)
                                    + ". Теперь её можно править и сохранить как .dia.");
                            done = true;
                        }
                    } else {
                        showHint("Файл не поддерживается: перетащите .dia, .drawio, .json или .mmd.");
                    }
                } catch (Exception ex) {
                    String message = ex.getMessage() == null ? ex.toString() : ex.getMessage();
                    showHint(message.startsWith("Не удалось открыть файл") ? message
                            : "Не удалось открыть файл: " + message);
                }
            }
            ev.setDropCompleted(done);
            ev.consume();
        });

        canvasPane.setOnMouseClicked(event -> {
            if (event.getButton() != MouseButton.PRIMARY) {
                return;
            }
            if (addMode) {
                if (ShapesFactory.isConnectorType(selectedType)) {
                    return;         // связи проводятся мышью — это делает сам холст
                }
                Point2D p = canvasPane.sceneToLocal(event.getSceneX(), event.getSceneY());
                String type = selectedType;
                setTool("none", null);
                controller.addElement(type, p);
                updateCanvas();
                List<DiagramElement> elements = controller.getModel().getElements();
                view.select(elements.get(elements.size() - 1));    // текст нового элемента сразу виден в панели параметров
            }
            // щелчок по пустому месту и выделение областью обрабатывает CanvasView
        });

        initCanvasContextMenu();
        zoomScale = new Scale(1, 1, 0, 0);
        canvasPane.getTransforms().add(zoomScale);
        applyZoom();
        canvasScroll.setHvalue(0.5);
        canvasScroll.setVvalue(0.5);
        // ручная прокрутка выключает автоматическое удержание схемы в центре;
        // прокрутка, которую область просмотра меняет сама при изменении размера окна, не считается
        canvasScroll.hvalueProperty().addListener((o, a, b) -> {
            if (!settingScroll && !resizing) {
                autoCenter = false;
            }
        });
        canvasScroll.vvalueProperty().addListener((o, a, b) -> {
            if (!settingScroll && !resizing) {
                autoCenter = false;
            }
        });
        // после изменения размера окна (разворота на весь экран и т. п.) схема снова ставится в центр
        canvasScroll.viewportBoundsProperty().addListener((o, a, b) -> {
            if (b.getWidth() > 0 && b.getHeight() > 0) {
                resizing = true;
                Platform.runLater(() -> {
                    recenterDiagram();
                    resizing = false;
                });
            }
        });
        // перетаскивание холста — только зажатой средней кнопкой мыши (колесом), не правой
        canvasScroll.setPannable(false);
        canvasPane.addEventFilter(MouseEvent.MOUSE_PRESSED, e -> {
            if (e.getButton() == MouseButton.MIDDLE) {
                beginMiddlePan(e);
                e.consume();
            }
        });
        canvasPane.addEventFilter(MouseEvent.MOUSE_DRAGGED, e -> {
            if (middlePanning) {
                updateMiddlePan(e);
                e.consume();
            }
        });
        canvasPane.addEventFilter(MouseEvent.MOUSE_RELEASED, e -> {
            if (e.getButton() == MouseButton.MIDDLE && middlePanning) {
                middlePanning = false;
                canvasPane.setCursor(addMode ? Cursor.CROSSHAIR : Cursor.DEFAULT);
                e.consume();
            }
        });

        GridSizeSpinner.setEditable(false);

        List<Integer> values = new ArrayList<>();
        values.add(1);
        for (int v = 8; v <= 256; v *= 2) {
            values.add(v);
        }

        SpinnerValueFactory<Integer> geomFactory = new SpinnerValueFactory<Integer>() {
            private int index = 3;

            {
                setValue(values.get(3));
            }

            @Override
            public void decrement(int steps) {
                index = Math.max(0, index - steps);
                setValue(values.get(index));
            }

            @Override
            public void increment(int steps) {
                index = Math.min(values.size() - 1, index + steps);
                setValue(values.get(index));
            }
        };

        GridSizeSpinner.setValueFactory(geomFactory);

        geomFactory.valueProperty().addListener((obs, oldVal, newVal) -> {
            if (newVal != null) {
                view.setGridSize(newVal);
                updateCanvas();
            }
        });

        canvasScroll.addEventFilter(javafx.scene.input.ScrollEvent.SCROLL, event -> {
            if (!event.isControlDown()) {
                return;
            }
            if (event.getDeltaY() == 0) {
                event.consume();
                return;
            }
            double newZoom = event.getDeltaY() > 0 ? zoom * zoomFactor : zoom / zoomFactor;
            applyZoomAt(newZoom, event.getSceneX(), event.getSceneY());
            event.consume();
        });
        view.setGridSize(values.get(3));
        Platform.runLater(() -> {
            updateCanvas();
        });
    }

    /** Палитра: по разделу на каждую нотацию, в разделе — элементы и связи. */
    private void initPalette() {
        String query = paletteFilter == null ? "" : paletteFilter.getText().trim().toLowerCase();
        elementsAccordion.getPanes().clear();
        activeButton = null;
        for (NotationShapes.Category category : NotationShapes.CATEGORIES) {
            List<String> nodes = matches(category.nodes, query);
            List<String> lines = matches(category.lines, query);
            if (!query.isEmpty() && nodes.isEmpty() && lines.isEmpty()) {
                continue;
            }
            GridPane content = new GridPane();
            content.setHgap(5);
            content.setVgap(5);
            content.setPadding(new Insets(5));
            ColumnConstraints half = new ColumnConstraints();
            half.setPercentWidth(50);
            ColumnConstraints half2 = new ColumnConstraints();
            half2.setPercentWidth(50);
            content.getColumnConstraints().addAll(half, half2);
            int col = 0, row = 0;
            for (String type : nodes) {
                Button tile = paletteButton(type);
                GridPane.setHgrow(tile, Priority.ALWAYS);
                GridPane.setFillWidth(tile, true);
                content.add(tile, col, row);
                if (++col == 2) {
                    col = 0;
                    row++;
                }
            }
            if (!lines.isEmpty()) {
                if (col != 0) {
                    col = 0;
                    row++;
                }
                Label title = new Label("Связи");
                title.setFont(Font.font(Font.getDefault().getFamily(), FontWeight.BOLD, 12));
                title.setMaxWidth(Double.MAX_VALUE);
                GridPane.setColumnSpan(title, 2);
                content.add(title, 0, row++);
                col = 0;
                for (String type : lines) {
                    Button tile = paletteButton(type);
                    GridPane.setHgrow(tile, Priority.ALWAYS);
                    GridPane.setFillWidth(tile, true);
                    content.add(tile, col, row);
                    if (++col == 2) {
                        col = 0;
                        row++;
                    }
                }
            }

            TitledPane pane = new TitledPane(category.title, content);
            pane.setAnimated(true);
            elementsAccordion.getPanes().add(pane);
        }
        if (!elementsAccordion.getPanes().isEmpty()) {
            elementsAccordion.setExpandedPane(elementsAccordion.getPanes().get(0));
        }
    }

    /** Элементы раздела, подходящие под строку поиска (по названию или описанию). */
    private static List<String> matches(String[] types, String query) {
        List<String> result = new ArrayList<>();
        for (String type : types) {
            if (query.isEmpty() || type.toLowerCase().contains(query)) {
                result.add(type);
            } else {
                String description = NotationShapes.descriptionOf(type);
                if (description != null && description.toLowerCase().contains(query)) {
                    result.add(type);
                }
            }
        }
        return result;
    }

    @FXML
    private void onGridToggled(ActionEvent event) {
        view.setGridVisible(gridCheckBox.isSelected());
        updateCanvas();
    }

    /** Кнопка палитры; если этот инструмент уже выбран, подсветка сохраняется и после пересборки палитры. */
    private Button paletteButton(String type) {
        Button button = toolButton(type);
        if (addMode && type.equals(selectedType)) {
            button.getStyleClass().add(ACTIVE_TOOL_CLASS);
            activeButton = button;
        }
        return button;
    }

    private Button toolButton(String type) {
        Button button = new Button(type);
        button.setMaxWidth(Double.MAX_VALUE);
        button.setMinHeight(74);
        button.setPrefHeight(74);
        button.setMnemonicParsing(false);
        button.setAlignment(Pos.CENTER);
        button.setContentDisplay(ContentDisplay.TOP);
        button.setTextAlignment(javafx.scene.text.TextAlignment.CENTER);
        button.setWrapText(true);
        button.setGraphicTextGap(4);
        button.setGraphic(PaletteIcons.forType(type));
        button.getStyleClass().add("palette-button");
        Tooltip tooltip = new Tooltip(NotationShapes.descriptionOf(type));
        tooltip.setPrefWidth(300);
        tooltip.setWrapText(true);
        button.setTooltip(tooltip);
        button.setOnAction(e -> {
            if (ShapesFactory.isConnectorType(type) && createConnectorBetweenSelected(type)) {
                return;
            }
            boolean turnOff = addMode && selectedType.equals(type);
            setTool(turnOff ? "none" : type, turnOff ? null : button);
        });
        return button;
    }

    /**
     * Если на холсте выбраны ровно два узла, сразу создаёт связь от первого (номер 1) ко второму (номер 2).
     * Стороны и точки привязки перебираются так, чтобы маршрут сразу получился кратчайшим.
     */
    private boolean createConnectorBetweenSelected(String type) {
        List<DiagramElement> selected = view.getSelectedElements();
        if (selected.size() != 2
                || !(selected.get(0) instanceof DiagramNode from)
                || !(selected.get(1) instanceof DiagramNode to)
                || from == to) {
            return false;
        }
        DiagramConnector connector = new DiagramConnector(type, from, to, from.getPosition());
        List<Point2D> fromAnchors = connectionAnchors(from, to);
        List<Point2D> toAnchors = connectionAnchors(to, from);
        Point2D bestFrom = fromAnchors.get(0), bestTo = toAnchors.get(0);
        double bestLength = Double.POSITIVE_INFINITY;
        int bestBends = Integer.MAX_VALUE;
        for (Point2D fa : fromAnchors) {
            for (Point2D ta : toAnchors) {
                connector.attachFrom(from, fa);
                connector.attachTo(to, ta);
                connector.invalidate();
                List<Point2D> route = connector.route();
                double length = 0;
                for (int i = 1; i < route.size(); i++) {
                    length += route.get(i - 1).distance(route.get(i));
                }
                int bends = Math.max(0, route.size() - 2);
                if (length < bestLength - 1e-6 || (Math.abs(length - bestLength) <= 1e-6 && bends < bestBends)) {
                    bestLength = length;
                    bestBends = bends;
                    bestFrom = fa;
                    bestTo = ta;
                }
            }
        }
        connector.attachFrom(from, bestFrom);
        connector.attachTo(to, bestTo);
        connector.invalidate();
        connector.route();                       // маршрут готов сразу, без ручной протяжки

        setTool("none", null);
        controller.addConnector(connector);
        updateCanvas();
        view.select(connector);
        showHint("Связь «" + type + "» создана между выбранными элементами: 1 → 2.");
        return true;
    }

    private static List<Point2D> connectionAnchors(DiagramNode node, DiagramNode other) {
        Point2D pos = node.getPosition();
        double w = Math.max(1, node.getSize().getX());
        double h = Math.max(1, node.getSize().getY());
        Point2D otherCenter = new Point2D(other.getPosition().getX() + other.getSize().getX() / 2,
                other.getPosition().getY() + other.getSize().getY() / 2);
        double u = clampAnchor((otherCenter.getX() - pos.getX()) / w);
        double v = clampAnchor((otherCenter.getY() - pos.getY()) / h);
        List<Point2D> raw = new ArrayList<>();
        raw.add(new Point2D(0, 0.5));
        raw.add(new Point2D(1, 0.5));
        raw.add(new Point2D(0.5, 0));
        raw.add(new Point2D(0.5, 1));
        raw.add(new Point2D(0, v));
        raw.add(new Point2D(1, v));
        raw.add(new Point2D(u, 0));
        raw.add(new Point2D(u, 1));
        raw.add(node.anchorFor(otherCenter, otherCenter));
        List<Point2D> unique = new ArrayList<>();
        for (Point2D anchor : raw) {
            boolean duplicate = false;
            for (Point2D kept : unique) {
                if (Math.abs(anchor.getX() - kept.getX()) < 0.02 && Math.abs(anchor.getY() - kept.getY()) < 0.02) {
                    duplicate = true;
                    break;
                }
            }
            if (!duplicate) {
                unique.add(anchor);
            }
        }
        return unique;
    }

    private static double clampAnchor(double value) {
        return Math.max(0.03, Math.min(0.97, value));
    }

    /** Включает инструмент добавления (или выключает все) и подсвечивает его кнопку. */
    private void setTool(String type, Button button) {
        if (activeButton != null) {
            activeButton.getStyleClass().remove(ACTIVE_TOOL_CLASS);
        }
        selectedType = type;
        activeButton = button;
        addMode = !"none".equals(type);
        if (activeButton != null) {
            activeButton.getStyleClass().add(ACTIVE_TOOL_CLASS);
        }
        canvasPane.setCursor(addMode ? Cursor.CROSSHAIR : Cursor.DEFAULT);

        if (!addMode) {
            view.cancelLink();
            showHint(DEFAULT_HINT);
        } else if (ShapesFactory.isConnectorType(type)) {
            showHint("Проведите связь «" + type + "» мышью от начала к концу. Esc — отмена.");
        } else {
            showHint("Щёлкните на холсте, чтобы добавить «" + type + "». Esc — отмена.");
        }
    }

    /** Показывает сообщение в строке подсказки с коротким плавным появлением. */
    private void showHint(String text) {
        if (text == null) {
            text = "";
        }
        boolean changed = !text.equals(hintLabel.getText());
        hintLabel.setText(text);
        if (changed && hintLabel.getScene() != null) {
            hintLabel.setOpacity(0);
            FadeTransition fade = new FadeTransition(Duration.millis(180), hintLabel);
            fade.setFromValue(0);
            fade.setToValue(1);
            TranslateTransition slide = new TranslateTransition(Duration.millis(180), hintLabel);
            slide.setFromX(10);
            slide.setToX(0);
            new ParallelTransition(fade, slide).play();
        }
    }

    /** Переключает светлую и тёмную темы оформления. */
    @FXML
    private void onThemeClicked(ActionEvent event) {
        darkTheme = !darkTheme;
        applyTheme();
        saveDarkTheme();
        updateCanvas();
    }

    private void applyTheme() {
        CanvasPalette.setDark(darkTheme);
        if (MainPane != null) {
            MainPane.getStyleClass().removeAll(THEME_LIGHT, THEME_DARK);
            MainPane.getStyleClass().add(darkTheme ? THEME_DARK : THEME_LIGHT);
        }
        if (themeButton != null) {
            themeButton.setText(darkTheme ? "Светлая тема" : "Тёмная тема");
        }
    }

    private static boolean readDarkTheme() {
        try {
            return PREFS.getBoolean("darkTheme", false);
        } catch (RuntimeException e) {
            return false;
        }
    }

    private void saveDarkTheme() {
        try {
            PREFS.putBoolean("darkTheme", darkTheme);
        } catch (RuntimeException e) {
            // настройка темы не сохраняется — тема всё равно уже применена
        }
    }

    /** Сдвигает выбранный узел стрелкой клавиатуры на шаг сетки (или на 1 px, если сетка выключена). */
    private boolean nudgeSelected(KeyCode code) {
        double step = view.getGridSize() > 1 ? view.getGridSize() : 1;
        double dx = 0, dy = 0;
        switch (code) {
            case LEFT -> dx = -step;
            case RIGHT -> dx = step;
            case UP -> dy = -step;
            case DOWN -> dy = step;
            default -> {
                return false;
            }
        }
        List<DiagramElement> selected = view.getSelectedElements();
        if (selected.isEmpty()) {
            return false;
        }
        if (selected.size() == 1 && selected.get(0) instanceof DiagramNode node) {
            controller.moveElement(node, node.getPosition().add(dx, dy));
            updateCanvas();
            view.select(node);
            return true;
        }
        return view.nudgeSelection(dx, dy);
    }

    /** Подсказки на кнопках нижней панели и на кнопках масштаба. */
    private void initActionTooltips() {
        for (Node node : MainPane.lookupAll(".button")) {
            if (node instanceof Button b && b.getTooltip() == null && b.getText() != null) {
                String tip = switch (b.getText()) {
                    case "Сохранить" -> "Сохранить схему в файл .dia (Ctrl+S)";
                    case "Загрузить" -> "Открыть сохранённую схему .dia (Ctrl+O)";
                    case "Импорт…" -> "Импортировать схему draw.io, модель записки или Mermaid";
                    case "Упорядочить" -> "Автоматически расставить блоки, связи и подписи по требованиям";
                    case "Создать" -> "Создать новую пустую диаграмму";
                    case "Экспорт в .png" -> "Сохранить схему в рисунок PNG";
                    case "Удалить" -> "Удалить выбранный элемент (Delete)";
                    case "Отменить" -> "Отменить последнее действие (Ctrl+Z)";
                    case "Вернуть" -> "Повторить отменённое действие (Ctrl+Y)";
                    case "−" -> "Уменьшить масштаб (Ctrl+−)";
                    case "+" -> "Увеличить масштаб (Ctrl++)";
                    case "1:1" -> "Масштаб 100% (Ctrl+0)";
                    default -> null;
                };
                if (tip != null) {
                    b.setTooltip(new Tooltip(tip));
                }
            }
        }
    }

    /** Заголовок окна: имя открытой схемы, если оно задано. */
    private void updateWindowTitle() {
        if (MainPane == null || MainPane.getScene() == null) {
            return;
        }
        if (MainPane.getScene().getWindow() instanceof javafx.stage.Stage stage) {
            String name = controller.getModel().getName();
            boolean unnamed = name == null || name.isBlank() || name.equals("unnamed") || name.equals("unnammed");
            stage.setTitle(unnamed ? "Demo Diagram Editor" : "Demo Diagram Editor — " + name);
        }
    }

    /** Завершает живой предпросмотр текста и записывает одно изменение в историю. */
    private void settleLivePreview() {
        if (livePreviewElement == null) {
            return;
        }
        DiagramElement element = livePreviewElement;
        Point2D baseSize = livePreviewBaseSize;
        String[] baseTexts = livePreviewBaseTexts;
        boolean dirty = livePreviewDirty;
        livePreviewElement = null;
        livePreviewBaseSize = null;
        livePreviewBaseTexts = null;
        livePreviewDirty = false;
        if (!dirty) {
            return;
        }
        livePreviewSuppressing = true;
        try {
            if (element instanceof DiagramNode node) {
                Point2D finalSize = node.getSize();
                String[] finalTexts = node.getTexts().clone();
                boolean same = Arrays.equals(finalTexts, baseTexts)
                        && finalSize.getX() == baseSize.getX() && finalSize.getY() == baseSize.getY();
                node.setSize(baseSize);
                node.setTexts(baseTexts);
                if (!same) {
                    Point2D newSize = finalSize.getX() == baseSize.getX() && finalSize.getY() == baseSize.getY()
                            ? null : finalSize;
                    controller.updateElement(node, null, newSize, finalTexts);
                }
            } else {
                String[] finalTexts = element.getTexts().clone();
                boolean same = Arrays.equals(finalTexts, baseTexts);
                element.setTexts(baseTexts);
                if (!same) {
                    controller.updateElement(element, null, null, finalTexts);
                }
            }
        } finally {
            livePreviewSuppressing = false;
        }
        if (undoButton != null) {
            undoButton.setDisable(controller.isUndoEmpty());
        }
        if (redoButton != null) {
            redoButton.setDisable(controller.isRedoEmpty());
        }
    }

    /** Мгновенно отражает текст из панели параметров на блоке/связи, растягивая блок под надпись. */
    private void previewLiveText(DiagramElement element, TextArea[] areas, Point2D baseSize, String[] baseTexts) {
        if (livePreviewSuppressing || livePreviewElement != element) {
            return;
        }
        livePreviewDirty = true;
        String[] current = new String[baseTexts.length];
        for (int i = 0; i < baseTexts.length; i++) {
            current[i] = i < areas.length && areas[i].getText() != null ? areas[i].getText() : "";
        }
        livePreviewSuppressing = true;
        try {
            if (element instanceof DiagramNode node) {
                node.setSize(baseSize);
                node.setTexts(current);
                Point2D fitted = NodeFit.fitSize(node, baseSize);
                node.setSize(fitted);
            } else {
                element.setTexts(current);
            }
            updateCanvas();
        } finally {
            livePreviewSuppressing = false;
        }
    }

    /** Заглушка панели параметров, когда ни один элемент не выбран: подсказка и состав схемы. */
    private void showPropertiesPlaceholder() {
        settleLivePreview();
        int nodes = 0, links = 0;
        if (controller != null) {
            for (DiagramElement element : controller.getModel().getElements()) {
                if (element instanceof DiagramNode) {
                    nodes++;
                } else {
                    links++;
                }
            }
        }
        Label title = new Label("Элемент не выбран");
        title.getStyleClass().add("section-title");
        Label hint = new Label("Щёлкните по фигуре или связи на холсте, чтобы изменить её параметры.");
        hint.setWrapText(true);
        hint.setOpacity(0.65);
        Label stats = new Label("На схеме: фигур — " + nodes + ", связей — " + links + ".");
        stats.setOpacity(0.65);
        VBox box = new VBox(6, title, hint, stats);
        box.setPadding(new Insets(8));
        propertiesPane.setContent(box);
    }

    /** Масштабирование кнопками и с клавиатуры: опорная точка — центр видимой области. */
    private void zoomAtCenter(double newZoom) {
        double viewportW = canvasScroll.getViewportBounds().getWidth();
        double viewportH = canvasScroll.getViewportBounds().getHeight();
        if (viewportW <= 0 || viewportH <= 0) {
            return;
        }
        Point2D center = canvasScroll.localToScene(viewportW / 2, viewportH / 2);
        applyZoomAt(newZoom, center.getX(), center.getY());
    }

    @FXML
    private void onZoomInClicked(ActionEvent event) {
        zoomAtCenter(zoom * zoomFactor);
    }

    @FXML
    private void onZoomOutClicked(ActionEvent event) {
        zoomAtCenter(zoom / zoomFactor);
    }

    @FXML
    private void onZoomResetClicked(ActionEvent event) {
        zoomAtCenter(1.0);
    }

    /** Меняет масштаб, сохраняя точку холста под курсором (sceneX, sceneY) на месте. */
    private void applyZoomAt(double newZoom, double sceneX, double sceneY) {
        newZoom = Math.max(0.1, Math.min(10, newZoom));
        double oldZoom = zoom;
        if (Math.abs(newZoom - oldZoom) < 1e-9) {
            return;
        }
        zoom = newZoom;
        autoCenter = false;                 // масштаб выбран вручную: при смене размера окна вид не перестраивается
        Point2D pivot = canvasPane.sceneToLocal(sceneX, sceneY);
        // прежняя прокрутка в пикселях содержимого — до того, как область прокрутки поменяет размер
        double viewportW = canvasScroll.getViewportBounds().getWidth();
        double viewportH = canvasScroll.getViewportBounds().getHeight();
        double hOldMax = Math.max(0, 2 * CANVAS_PAD + CANVAS_SIZE * oldZoom - viewportW);
        double vOldMax = Math.max(0, 2 * CANVAS_PAD + CANVAS_SIZE * oldZoom - viewportH);
        double scrollLeftOld = canvasScroll.getHvalue() * hOldMax;
        double scrollTopOld = canvasScroll.getVvalue() * vOldMax;
        applyZoom();
        canvasScroll.layout();              // новый размер области прокрутки применяется до пересчёта позиции
        double hNewMax = Math.max(0, 2 * CANVAS_PAD + CANVAS_SIZE * zoom - viewportW);
        double vNewMax = Math.max(0, 2 * CANVAS_PAD + CANVAS_SIZE * zoom - viewportH);
        // прокрутка сдвигается так, чтобы точка диаграммы под курсором осталась на месте
        double scrollLeft = scrollLeftOld + pivot.getX() * (zoom - oldZoom);
        double scrollTop = scrollTopOld + pivot.getY() * (zoom - oldZoom);
        if (hNewMax > 0) {
            canvasScroll.setHvalue(Math.max(0, Math.min(1, scrollLeft / hNewMax)));
        }
        if (vNewMax > 0) {
            canvasScroll.setVvalue(Math.max(0, Math.min(1, scrollTop / vNewMax)));
        }
        canvasScroll.layout();              // прокрутка применяется сразу, без ожидания следующего кадра
    }

    private void initFontControls() {
        fontBox.getItems().addAll(FONTS);
        fontBox.setValue(TextShape.getDefaultFont().getFamily());
        fontSizeSpinner.setValueFactory(new SpinnerValueFactory.IntegerSpinnerValueFactory(
                8, 36, (int) Math.round(TextShape.getDefaultFont().getSize())));
        rememberFont();

        fontBox.valueProperty().addListener((obs, oldVal, newVal) -> applyFont());
        fontSizeSpinner.valueProperty().addListener((obs, oldVal, newVal) -> applyFont());
    }

    private void applyFont() {
        String family = fontBox.getValue();
        Integer size = fontSizeSpinner.getValue();
        if (family == null || size == null) {
            return;
        }
        TextShape.setDefaultFont(Font.font(family, size));
        rememberFont();
        updateCanvas();
    }

    /** Текущий шрифт запоминается в диаграмме и сохраняется в файл вместе с ней. */
    private void rememberFont() {
        Integer size = fontSizeSpinner.getValue();
        if (fontBox.getValue() != null && size != null) {
            controller.getModel().setFont(fontBox.getValue(), size);
        }
    }

    /** Ставит шрифт, сохранённый в открытой диаграмме. */
    private void applyDiagramFont() {
        String family = controller.getModel().getFontName();
        if (family == null) {
            return;
        }
        int size = (int) Math.round(controller.getModel().getFontSize());
        if (size >= 8 && size <= 36) {
            fontSizeSpinner.getValueFactory().setValue(size);
        }
        if (family.equals(fontBox.getValue())) {
            applyFont();
        } else {
            fontBox.setValue(family);
        }
    }

    private void applyZoom() {
        if (canvasPane == null || zoomScale == null) {
            return;
        }
        zoomScale.setX(zoom);
        zoomScale.setY(zoom);
        if (view != null) {
            view.setZoom(zoom);         // зона захвата связей остаётся постоянной на экране
        }
        if (canvasHost != null) {
            canvasHost.setPrefWidth(2 * CANVAS_PAD + CANVAS_SIZE * zoom);
            canvasHost.setPrefHeight(2 * CANVAS_PAD + CANVAS_SIZE * zoom);
        }
        if (zoomLabel != null) {
            zoomLabel.setText(Math.round(zoom * 100) + "%");
        }
    }

    private void updateCanvas() {
        view.render(canvasPane, controller.getModel().getElements());
        updateWindowTitle();
        if (undoButton != null) {
            undoButton.setDisable(controller.isUndoEmpty());
        }
        if (redoButton != null) {
            redoButton.setDisable(controller.isRedoEmpty());
        }
        if (lastSelected == null && !view.hasSelection() && propertiesPane != null) {
            showPropertiesPlaceholder();
        }
    }


    // ------------------------------------------------------------------ буфер обмена и контекстное меню

    private void beginMiddlePan(MouseEvent e) {
        middlePanning = true;
        panSceneX = e.getSceneX();
        panSceneY = e.getSceneY();
        panH = canvasScroll.getHvalue();
        panV = canvasScroll.getVvalue();
        canvasPane.setCursor(Cursor.CLOSED_HAND);
    }

    private void updateMiddlePan(MouseEvent e) {
        double dx = e.getSceneX() - panSceneX;
        double dy = e.getSceneY() - panSceneY;
        double viewportW = canvasScroll.getViewportBounds().getWidth();
        double viewportH = canvasScroll.getViewportBounds().getHeight();
        double hMax = 2 * CANVAS_PAD + CANVAS_SIZE * zoom - viewportW;
        double vMax = 2 * CANVAS_PAD + CANVAS_SIZE * zoom - viewportH;
        if (hMax > 0) {
            canvasScroll.setHvalue(Math.max(0, Math.min(1, panH - dx / hMax)));
        }
        if (vMax > 0) {
            canvasScroll.setVvalue(Math.max(0, Math.min(1, panV - dy / vMax)));
        }
    }

    private void initCanvasContextMenu() {
        canvasMenu = new ContextMenu();
        canvasMenu.setOnShowing(e -> applyMenuTheme());
        canvasPane.addEventFilter(ContextMenuEvent.CONTEXT_MENU_REQUESTED, this::showCanvasContextMenu);
        // левый щелчок в любом месте холста закрывает открытое контекстное меню
        canvasPane.addEventFilter(MouseEvent.MOUSE_PRESSED, e -> {
            if (e.getButton() == MouseButton.PRIMARY && canvasMenu != null && canvasMenu.isShowing()) {
                canvasMenu.hide();
            }
        });
    }

    private void applyMenuTheme() {
        if (canvasMenu == null || canvasMenu.getScene() == null) {
            return;
        }
        java.net.URL css = MainController.class.getResource("/qfox/diagrameditor/app.css");
        if (css != null && !canvasMenu.getScene().getStylesheets().contains(css.toExternalForm())) {
            canvasMenu.getScene().getStylesheets().add(css.toExternalForm());
        }
        Node root = canvasMenu.getScene().getRoot();
        root.getStyleClass().removeAll(THEME_LIGHT, THEME_DARK);
        root.getStyleClass().add(darkTheme ? THEME_DARK : THEME_LIGHT);
    }

    private void showCanvasContextMenu(ContextMenuEvent e) {
        if (canvasMenu == null) {
            return;
        }
        DiagramElement clicked = elementForTarget(e.getTarget());
        List<MenuItem> items = new ArrayList<>();
        if (clicked != null) {
            if (!view.getSelectedElements().contains(clicked)) {
                view.select(clicked);
            }
            boolean multiple = view.getSelectedElements().size() > 1;
            MenuItem copy = new MenuItem("Скопировать");
            copy.setOnAction(ev -> copySelection());
            MenuItem cut = new MenuItem("Вырезать");
            cut.setOnAction(ev -> cutSelection());
            MenuItem delete = new MenuItem("Удалить");
            delete.setOnAction(ev -> deleteSelection());
            items.add(copy);
            items.add(cut);
            items.add(delete);
            if (multiple) {
                MenuItem saveScheme = new MenuItem("Сохранить как схему…");
                saveScheme.setOnAction(ev -> saveSelectionAsDiagram());
                items.add(saveScheme);
            }
            items.add(new SeparatorMenuItem());
            MenuItem selectAll = new MenuItem("Выбрать всё");
            selectAll.setOnAction(ev -> selectAllElements());
            items.add(selectAll);
            items.add(new SeparatorMenuItem());
            items.add(undoMenuItem());
            items.add(redoMenuItem());
        } else {
            if (e.getTarget() != canvasPane) {
                return;                     // правый щелчок по маркерам выделения не открывает меню
            }
            MenuItem paste = new MenuItem("Вставить");
            paste.setDisable(clipboard.isEmpty());
            paste.setOnAction(ev -> pasteClipboard());
            MenuItem selectAll = new MenuItem("Выбрать всё");
            selectAll.setOnAction(ev -> selectAllElements());
            MenuItem clear = new MenuItem("Снять выделение");
            clear.setDisable(!view.hasSelection());
            clear.setOnAction(ev -> view.unselect());
            items.add(paste);
            items.add(selectAll);
            items.add(clear);
            items.add(new SeparatorMenuItem());
            items.add(undoMenuItem());
            items.add(redoMenuItem());
            items.add(new SeparatorMenuItem());
            MenuItem export = new MenuItem("Экспорт в PNG…");
            export.setOnAction(ev -> onExportClicked(null));
            items.add(export);
        }
        canvasMenu.getItems().setAll(items);
        canvasMenu.show(canvasPane, e.getScreenX(), e.getScreenY());
        e.consume();
    }

    private MenuItem undoMenuItem() {
        MenuItem undo = new MenuItem("Отменить");
        undo.setDisable(controller.isUndoEmpty());
        undo.setOnAction(ev -> onUndoClicked(null));
        return undo;
    }

    private MenuItem redoMenuItem() {
        MenuItem redo = new MenuItem("Повторить");
        redo.setDisable(controller.isRedoEmpty());
        redo.setOnAction(ev -> onRedoClicked(null));
        return redo;
    }

    private DiagramElement elementForTarget(Object target) {
        if (!(target instanceof Node node)) {
            return null;
        }
        Node current = node;
        while (current != null && current != canvasPane) {
            Object data = current.getUserData();
            if (data instanceof DiagramElement element && controller.getModel().getElements().contains(element)) {
                return element;
            }
            current = current.getParent();
        }
        return null;
    }

    private void selectAllElements() {
        List<DiagramElement> all = new ArrayList<>(controller.getModel().getElements());
        if (all.isEmpty()) {
            view.unselect();
        } else {
            view.selectMultiple(all);
        }
    }

    private void copySelection() {
        List<DiagramElement> selected = view.getSelectedElements();
        if (selected.isEmpty()) {
            return;
        }
        clipboard.clear();
        clipboard.addAll(cloneElements(selected, Point2D.ZERO));
        pasteCount = 0;
        showHint("Скопировано элементов: " + selected.size() + ".");
    }

    private void cutSelection() {
        List<DiagramElement> selected = view.getSelectedElements();
        if (selected.isEmpty()) {
            return;
        }
        clipboard.clear();
        clipboard.addAll(cloneElements(selected, Point2D.ZERO));
        pasteCount = 0;
        if (selected.size() > 1) {
            controller.removeElements(selected);
        } else {
            controller.removeElement(selected.get(0));
        }
        updateCanvas();
        view.unselect();
        showHint("Вырезано элементов: " + selected.size() + ".");
    }

    private void pasteClipboard() {
        if (clipboard.isEmpty()) {
            return;
        }
        double step = view.getGridSize() > 1 ? view.getGridSize() : 24;
        pasteCount++;
        Point2D offset = new Point2D(step * pasteCount, step * pasteCount);
        List<DiagramElement> pasted = cloneElements(clipboard, offset);
        controller.addElements(pasted);
        updateCanvas();
        view.selectMultiple(pasted);
        showHint("Вставлено элементов: " + pasted.size() + ".");
    }

    /** Копирует элементы (узлы и связи между ними) со сдвигом; связи сохраняют привязку к скопированным узлам. */
    private List<DiagramElement> cloneElements(List<DiagramElement> source, Point2D offset) {
        Map<DiagramNode, DiagramNode> nodeMap = new IdentityHashMap<>();
        List<DiagramElement> result = new ArrayList<>();
        for (DiagramElement element : source) {
            if (element instanceof DiagramNode node) {
                DiagramNode copy = new DiagramNode(node.getType(), node.getPosition().add(offset));
                copy.setSize(node.getSize());
                copy.setTexts(node.getTexts());
                copy.setTextStyle(node.isBold(), node.isItalic());
                nodeMap.put(node, copy);
                result.add(copy);
            }
        }
        for (DiagramElement element : source) {
            if (element instanceof DiagramConnector dc) {
                Point2D start = dc.startPoint().add(offset);
                Point2D end = dc.endPoint().add(offset);
                DiagramConnector copy = new DiagramConnector(dc.getType(), start, end);
                copy.setTexts(dc.getTexts());
                copy.setOrthogonalOverride(dc.getOrthogonalOverride());
                for (Point2D point : dc.getPoints()) {
                    copy.addPoint(point.add(offset));
                }
                for (int i = 0; i < 3; i++) {
                    copy.setLabelOffset(i, dc.getLabelOffset(i));
                }
                if (dc.getFromElement() instanceof DiagramNode from && nodeMap.containsKey(from)) {
                    copy.attachFrom(nodeMap.get(from), dc.getFromAnchor());
                } else {
                    copy.detachFrom(start);
                }
                if (dc.getToElement() instanceof DiagramNode to && nodeMap.containsKey(to)) {
                    copy.attachTo(nodeMap.get(to), dc.getToAnchor());
                } else {
                    copy.detachTo(end);
                }
                result.add(copy);
            }
        }
        return result;
    }

    /** Снимок выделенных элементов как отдельной схемы (для пункта «Сохранить как схему…»). */
    private Memento mementoForSelection(List<DiagramElement> selected) {
        qfox.diagrameditor.elements.Diagram fragment = new qfox.diagrameditor.elements.Diagram("фрагмент");
        fragment.setFont(controller.getModel().getFontName(), controller.getModel().getFontSize());
        for (DiagramElement element : selected) {
            fragment.addElement(element);
        }
        return fragment.createMemento();
    }

    private void saveSelectionAsDiagram() {
        List<DiagramElement> selected = view.getSelectedElements();
        if (selected.isEmpty()) {
            return;
        }
        Memento memento = mementoForSelection(selected);
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Сохранить выделение как схему");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Diagram files (*.dia)", "*.dia"));
        File dir = lastDirectory();
        if (dir != null) {
            chooser.setInitialDirectory(dir);
        }
        File file = chooser.showSaveDialog(MainPane.getScene().getWindow());
        if (file != null) {
            rememberDirectory(file);
            try {
                new HistoryManager().saveToFile(memento, file);
                showHint("Фрагмент сохранён как схема: " + file.getName());
            } catch (IOException ex) {
                showErrorAlert("Сохранение схемы", "Не удалось сохранить файл", ex);
            }
        }
    }

    public void showProperties(DiagramElement element) {
        settleLivePreview();
        VBox content = new VBox(5);
        content.setPadding(new Insets(5));
        String type = element.getType();
        Label titleLabel = new Label(ShapesFactory.isConnectorType(type) ? "Связь: " + type : "Элемент: " + type);
        titleLabel.getStyleClass().add("section-title");
        content.getChildren().add(titleLabel);

        boolean isNode = element instanceof DiagramNode;
        Point2D pos = element.getPosition(), size = element.getSize();
        String[] texts = element.getTexts().clone();
        livePreviewElement = element;
        livePreviewBaseSize = size;
        livePreviewBaseTexts = texts.clone();
        livePreviewDirty = false;
        livePreviewSuppressing = false;
        TextField xField = isNode ? numberField(pos.getX()) : null;
        TextField yField = isNode ? numberField(pos.getY()) : null;
        TextField widthField = isNode ? numberField(size.getX()) : null;
        TextField heightField = isNode ? numberField(size.getY()) : null;

        if (isNode) {
            content.getChildren().add(new Label("Позиция:"));
            content.getChildren().add(fieldsRow("X:", xField, "Y:", yField));
            content.getChildren().add(new Label("Размер:"));
            content.getChildren().add(fieldsRow("Ш:", widthField, "В:", heightField));
        }

        final DiagramConnector connector = element instanceof DiagramConnector dc ? dc : null;
        final CheckBox straightBox;
        if (connector != null) {
            straightBox = new CheckBox("Прямая связь");
            straightBox.setSelected(!connector.isOrthogonal());
            straightBox.setTooltip(new Tooltip("Рисовать связь прямой линией между концами вместо ортогональной прокладки"));
            content.getChildren().add(straightBox);
        } else {
            straightBox = null;
        }

        Button applyBtn = new Button("Применить");
        applyBtn.getStyleClass().add("primary-button");
        String[] names = ShapesFactory.textNames(type);
        TextArea[] areas = new TextArea[texts.length];
        for (int i = 0; i < texts.length; i++) {
            content.getChildren().add(new Label(i < names.length ? names[i] : "Текст"));
            TextArea area = new TextArea(texts[i]);
            area.setWrapText(true);
            area.setPrefRowCount(2);
            // Enter переводит строку, Ctrl+Enter применяет изменения
            area.addEventFilter(KeyEvent.KEY_PRESSED, ev -> {
                if (ev.isControlDown() && ev.getCode() == KeyCode.ENTER) {
                    applyBtn.fire();
                    ev.consume();
                }
            });
            areas[i] = area;
            content.getChildren().add(area);
        }
        for (TextArea area : areas) {
            area.textProperty().addListener((obs, oldText, newText) -> {
                previewLiveText(element, areas, size, texts);
                if (element instanceof DiagramNode updated && widthField != null && heightField != null) {
                    widthField.setText(String.valueOf(Math.round(updated.getSize().getX() * 10) / 10.0));
                    heightField.setText(String.valueOf(Math.round(updated.getSize().getY() * 10) / 10.0));
                }
            });
        }
        firstText = areas.length > 0 ? areas[0] : null;

        // начертание текстов узла (у элемента без текстов выбирать нечего)
        DiagramNode node = isNode ? (DiagramNode) element : null;
        final CheckBox boldBox, italicBox;
        if (node != null && areas.length > 0) {
            content.getChildren().add(new Label("Начертание текста:"));
            boldBox = new CheckBox("Жирный");
            italicBox = new CheckBox("Курсив");
            boldBox.setSelected(node.isBold());
            italicBox.setSelected(node.isItalic());
            boldBox.setTooltip(new Tooltip("Жирное начертание всех надписей элемента"));
            italicBox.setTooltip(new Tooltip("Курсивное начертание всех надписей элемента"));
            content.getChildren().add(new HBox(12, boldBox, italicBox));
        } else {
            boldBox = italicBox = null;
        }

        applyBtn.setOnAction(ev -> {
            Point2D newPos = null, newSize = null;
            if (isNode) {
                Double x = parseNumber(xField.getText()), y = parseNumber(yField.getText());
                Double w = parseNumber(widthField.getText()), h = parseNumber(heightField.getText());
                if (x != null && y != null && (x != pos.getX() || y != pos.getY())) {
                    newPos = new Point2D(x, y);
                }
                if (w != null && h != null && w > 0 && h > 0 && (w != size.getX() || h != size.getY())) {
                    newSize = new Point2D(w, h);
                }
            }

            String[] newTexts = null;
            for (int i = 0; i < areas.length; i++) {
                if (!areas[i].getText().equals(texts[i])) {
                    newTexts = newTexts == null ? texts.clone() : newTexts;
                    newTexts[i] = areas[i].getText();
                }
            }

            Boolean newBold = null, newItalic = null;          // меняется только то начертание, у которого сняли или поставили флажок
            if (node != null && boldBox != null) {
                if (boldBox.isSelected() != node.isBold()) {
                    newBold = boldBox.isSelected();
                }
                if (italicBox.isSelected() != node.isItalic()) {
                    newItalic = italicBox.isSelected();
                }
            }

            boolean hasChanges = newPos != null || newSize != null || newTexts != null
                    || newBold != null || newItalic != null;
            if (hasChanges) {
                // живой предпросмотр уже изменил модель — возвращаем исходное состояние,
                // чтобы команда отмены запомнила именно его
                livePreviewSuppressing = true;
                try {
                    if (node != null) {
                        node.setSize(size);
                        node.setTexts(texts);
                    } else {
                        element.setTexts(texts);
                    }
                } finally {
                    livePreviewSuppressing = false;
                }
                livePreviewElement = null;
                livePreviewBaseSize = null;
                livePreviewBaseTexts = null;
                livePreviewDirty = false;
                controller.updateElement(element, newPos, newSize, newTexts, newBold, newItalic);
            } else {
                livePreviewElement = null;
                livePreviewBaseSize = null;
                livePreviewBaseTexts = null;
                livePreviewDirty = false;
            }
            if (connector != null && straightBox != null) {
                boolean wantOrthogonal = !straightBox.isSelected();
                if (wantOrthogonal != connector.isOrthogonal()) {
                    controller.setConnectorOrthogonal(connector, wantOrthogonal);
                }
            }
            updateCanvas();
            if (node != null) {
                if (widthField != null) {
                    widthField.setText(String.valueOf(Math.round(node.getSize().getX() * 10) / 10.0));
                }
                if (heightField != null) {
                    heightField.setText(String.valueOf(Math.round(node.getSize().getY() * 10) / 10.0));
                }
            }
        });

        content.getChildren().add(applyBtn);
        content.setOpacity(0);
        propertiesPane.setContent(content);
        FadeTransition fade = new FadeTransition(Duration.millis(140), content);
        fade.setFromValue(0);
        fade.setToValue(1);
        fade.play();
    }

    /** Панель параметров при групповом выделении: состав группы и подсказка о переносе. */
    private void showMultiSelection(List<DiagramElement> selected) {
        settleLivePreview();
        int nodes = 0, links = 0;
        for (DiagramElement element : selected) {
            if (element instanceof DiagramNode) {
                nodes++;
            } else {
                links++;
            }
        }
        Label title = new Label("Выбрано элементов: " + selected.size());
        title.getStyleClass().add("section-title");
        Label counts = new Label("Фигур — " + nodes + ", связей — " + links + ".");
        counts.setOpacity(0.75);
        Label hint = new Label("Перетащите любой выделенный блок, чтобы переместить всю группу. "
                + "Delete — удалить выбранное, Esc или щелчок по пустому месту — снять выделение.");
        hint.setWrapText(true);
        hint.setOpacity(0.65);
        VBox box = new VBox(6, title, counts, hint);
        box.setPadding(new Insets(8));
        box.setOpacity(0);
        propertiesPane.setContent(box);
        FadeTransition fade = new FadeTransition(Duration.millis(140), box);
        fade.setFromValue(0);
        fade.setToValue(1);
        fade.play();
    }

    private static TextField numberField(double value) {
        TextField field = new TextField(Double.isFinite(value) ? String.valueOf(Math.round(value * 10) / 10.0) : "0");
        return field;
    }

    private static HBox fieldsRow(String firstCaption, TextField first, String secondCaption, TextField second) {
        HBox row = new HBox(5);
        row.setAlignment(Pos.CENTER_LEFT);
        Label a = new Label(firstCaption);
        a.setMinWidth(20);
        Label b = new Label(secondCaption);
        b.setMinWidth(20);
        row.getChildren().addAll(a, first, b, second);
        return row;
    }

    /** Число из поля: допускаются и точка, и запятая; если записано не число — null. */
    private static Double parseNumber(String text) {
        try {
            return Double.parseDouble(text.trim().replace(',', '.'));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    @Override
    public void onElementSelected(DiagramElement element) {
        lastSelected = element;
        showProperties(element);
    }

    @Override
    public void onElementsSelected(List<DiagramElement> elements) {
        lastSelected = null;
        firstText = null;
        showMultiSelection(elements);
    }

    @Override
    public void onElementUnselected() {
        lastSelected = null;
        firstText = null;
        showPropertiesPlaceholder();
    }

    @Override
    public void onElementDoubleClicked(DiagramElement element) {
        // текст блока теперь редактируется прямо на холсте; панель параметров остаётся синхронной
        if (lastSelected == element) {
            showProperties(element);
        }
    }

    @Override
    public void onElementMoveFinished(DiagramElement element, Point2D newPos) {
        controller.moveElement(element, newPos);
        updateCanvas();
    }

    @Override
    public void onElementsMoved(List<DiagramElement> elements, Map<DiagramNode, Point2D> newPositions,
                                Map<DiagramConnector, ConnectorState> newStates) {
        controller.moveElements(elements, newPositions, newStates);
        updateCanvas();
    }

    @Override
    public void onElementResized(DiagramElement element, Point2D newSize) {
        controller.resizeElement(element, newSize);
        updateCanvas();
    }

    @Override
    public void onElementUpdated(DiagramElement element, Point2D newPos, Point2D newSize, String[] newTexts) {
        controller.updateElement(element, newPos, newSize, newTexts);
        updateCanvas();
        if (lastSelected == element) {
            showProperties(element);
        }
    }

    @Override
    public void onLinkCreated(DiagramConnector connector) {
        setTool("none", null);
        controller.addConnector(connector);
        updateCanvas();
        view.select(connector);
    }

    @Override
    public void onConnectorEdited(DiagramConnector connector, ConnectorState before) {
        controller.editConnector(connector, before);
        updateCanvas();
    }
}
