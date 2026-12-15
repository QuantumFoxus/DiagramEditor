package qfox.diagrameditor.app;

import java.io.File;
import java.io.IOException;
import java.util.List;

import javafx.animation.PauseTransition;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Stage;
import javafx.util.Duration;

import qfox.diagrameditor.memento.HistoryManager;
import qfox.diagrameditor.memento.Memento;

/**
 * JavaFX App
 */
public class App extends Application {

    private static Scene scene;

    @Override
    public void start(Stage stage) throws IOException {
        FXMLLoader loader = fxmlLoader("primary");
        scene = new Scene(loader.load(), 1280, 960);
        stage.setScene(scene);
        stage.setTitle("Diagram Editor");
        stage.show();

        // пакетный экспорт: --export <диаграмма.dia> <рисунок.png> [масштаб]
        List<String> params = getParameters().getRaw();
        if (params.size() >= 3 && params.get(0).equals("--export")) {
            exportAndExit((MainController) loader.getController(), params);
        }
        // пакетный импорт: --import <каталог> [--png] <файлы…> — каждый файл сохраняется в каталоге как <имя>.dia
        if (params.size() >= 3 && params.get(0).equals("--import")) {
            importAndExit((MainController) loader.getController(), params);
        }
    }

    static void setRoot(String fxml) throws IOException {
        scene.setRoot(fxmlLoader(fxml).load());
    }

    private static FXMLLoader fxmlLoader(String fxml) {
        return new FXMLLoader(App.class.getResource("/qfox/diagrameditor/" + fxml + ".fxml"));
    }

    /** Открывает диаграмму и записывает её в PNG без участия пользователя (например, для вставки в документ). */
    private void exportAndExit(MainController controller, List<String> params) {
        File source = new File(params.get(1));
        File target = new File(params.get(2));
        double scale = params.size() >= 4 ? Double.parseDouble(params.get(3)) : 3;

        // сцене нужно один раз развернуться, иначе подписи попадут в снимок без шрифтов
        PauseTransition pause = new PauseTransition(Duration.millis(400));
        pause.setOnFinished(e -> {
            try {
                controller.openFile(source);
                controller.exportPng(target, scale);
            } catch (Exception ex) {
                ex.printStackTrace();
            }
            Platform.exit();
        });
        pause.play();
    }

    /**
     * Импортирует схемы draw.io, моделей записки и Mermaid в файлы редактора; с ключом --png рядом
     * кладутся и изображения. Ошибки отдельных файлов не останавливают остальные.
     */
    private void importAndExit(MainController controller, List<String> params) {
        File directory = new File(params.get(1));
        boolean images = params.contains("--png");
        directory.mkdirs();

        PauseTransition pause = new PauseTransition(Duration.millis(400));
        pause.setOnFinished(e -> {
            HistoryManager history = new HistoryManager();
            int failed = 0, done = 0;
            for (String name : params.subList(2, params.size())) {
                if (name.equals("--png")) {
                    continue;
                }
                File source = new File(name);
                String base = source.getName().replaceAll("(?i)\\.[^.]*$", "");
                File target = new File(directory, base + ".dia");
                try {
                    Memento memento = controller.importFile(source);
                    history.saveToFile(memento, target);
                    if (images) {
                        controller.exportPng(new File(directory, base + ".png"), 2);
                    }
                    done++;
                    System.out.println("Импортировано: " + source.getName() + " -> " + target.getName());
                } catch (Exception ex) {
                    failed++;
                    System.out.println("ОШИБКА " + source.getName() + ": " + ex);
                    ex.printStackTrace(System.out);
                }
            }            System.out.println("Импорт завершён: файлов " + done + ", ошибок " + failed);
            Platform.exit();
        });
        pause.play();
    }

    public static void main(String[] args) {
        launch(args);
    }

}
