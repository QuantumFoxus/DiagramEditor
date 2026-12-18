package qfox.diagrameditor.app;

import java.io.File;
import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import javafx.animation.PauseTransition;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.stage.Stage;
import javafx.util.Duration;
import qfox.diagrameditor.arrange.LayoutPipeline;
import qfox.diagrameditor.arrange.LayoutResult;
import qfox.diagrameditor.check.DiagramCheck;
import qfox.diagrameditor.check.Issue;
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
        // пакетная проверка: --check <файлы.dia…> — отчёт по критериям, код возврата 1 при ошибках
        if (params.size() >= 2 && params.get(0).equals("--check")) {
            checkAndExit((MainController) loader.getController(), params);
        }
        // пакетное упорядочивание: --arrange <вход.dia> <выход.dia> [выход.png [масштаб]]
        if (params.size() >= 3 && params.get(0).equals("--arrange")) {
            arrangeAndExit((MainController) loader.getController(), params);
        }
    }

    static void setRoot(String fxml) throws IOException {
        scene.setRoot(fxmlLoader(fxml).load());
    }

    private static FXMLLoader fxmlLoader(String fxml) {
        return new FXMLLoader(App.class.getResource("/qfox/diagrameditor/" + fxml + ".fxml"));
    }

    /**
     * Открывает диаграмму и записывает её в PNG без участия пользователя
     * (например, для вставки в документ).
     */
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
     * Импортирует схемы draw.io, моделей записки и Mermaid в файлы редактора; с
     * ключом --png рядом кладутся и изображения. Ошибки отдельных файлов не
     * останавливают остальные.
     */
    private void importAndExit(MainController controller, List<String> params) {
        File directory = new File(params.get(1));
        boolean images = params.contains("--png");
        directory.mkdirs();

        PauseTransition pause = new PauseTransition(Duration.millis(400));
        pause.setOnFinished(e -> {
            HistoryManager history = new HistoryManager();
            int failed = 0, done = 0;
            Set<String> used = new HashSet<>();
            for (String name : params.subList(2, params.size())) {
                if (name.equals("--png")) {
                    continue;
                }
                File source = new File(name);
                String base = source.getName().replaceAll("(?i)\\.[^.]*$", "");
                File target = new File(directory, base + ".dia");
                int suffix = 2;
                while (used.contains(target.getName().toLowerCase())) {
                    target = new File(directory, base + "_" + suffix + ".dia");
                    suffix++;
                }
                used.add(target.getName().toLowerCase());
                String outBase = target.getName().substring(0, target.getName().length() - 4);
                try {
                    Memento memento = controller.importFile(source);
                    history.saveToFile(memento, target);
                    if (images) {
                        controller.exportPng(new File(directory, outBase + ".png"), 2);
                    }
                    done++;
                    System.out.println("Импортировано: " + source.getName() + " -> " + target.getName());
                } catch (Exception ex) {
                    failed++;
                    System.out.println("ОШИБКА " + source.getName() + ": " + ex);
                    ex.printStackTrace(System.out);
                }
            }
            System.out.println("Импорт завершён: файлов " + done + ", ошибок " + failed);
            Platform.exit();
        });
        pause.play();
    }

    public static void main(String[] args) {
        launch(args);
    }

    /**
     * Проверяет файлы диаграмм по критериям К1–К9 и печатает отчёт; код
     * возврата 1, если есть ошибки.
     */
    private void checkAndExit(MainController controller, List<String> params) {
        PauseTransition pause = new PauseTransition(Duration.millis(400));
        pause.setOnFinished(e -> {
            int errors = 0, files = 0;
            for (String name : params.subList(1, params.size())) {
                File source = new File(name);
                try {
                    controller.openFile(source);
                    List<Issue> issues = DiagramCheck.check(controller.getModel());
                    System.out.println("=== " + source.getName());
                    System.out.print(DiagramCheck.report(null, issues));
                    errors += DiagramCheck.count(issues, Issue.Severity.ERROR);
                    files++;
                } catch (Exception ex) {
                    System.out.println("ОШИБКА " + source.getName() + ": " + ex);
                    errors++;
                }
            }
            System.out.println("ПРОВЕРКА завершена: файлов " + files + ", ошибок " + errors);
            System.exit(errors > 0 ? 1 : 0);
        });
        pause.play();
    }

    /**
     * Упорядочивает диаграмму (как кнопка «Упорядочить»), сохраняет результат в
     * .dia и, если задан рисунок, экспортирует PNG; затем печатает находки
     * проверки после упорядочивания.
     */
    private void arrangeAndExit(MainController controller, List<String> params) {
        File source = new File(params.get(1));
        File target = new File(params.get(2));
        File image = params.size() >= 4 ? new File(params.get(3)) : null;
        double scale = params.size() >= 5 ? Double.parseDouble(params.get(4)) : 2;
        PauseTransition pause = new PauseTransition(Duration.millis(400));
        pause.setOnFinished(e -> {
            try {
                controller.openFile(source);
                controller.arrangeCurrent();
                new HistoryManager().saveToFile(controller.getModel().createMemento(), target);
                if (image != null) {
                    controller.exportPng(image, scale);
                }
                List<Issue> issues = DiagramCheck.check(controller.getModel());
                System.out.println("Упорядочено: " + source.getName() + " -> " + target.getName() + "; " + DiagramCheck.summary(issues));
                LayoutResult result = LayoutPipeline.lastResult();
                if (result != null) {
                    System.out.println("  Раскладка " + result.kind
                            + ": пересечений " + result.crossingsBefore + " -> " + result.crossingsAfter
                            + ", длина " + Math.round(result.totalLengthBefore) + " -> " + Math.round(result.totalLengthAfter)
                            + ", изгибов " + result.bendsBefore + " -> " + result.bendsAfter
                            + ", сдвинуто блоков " + result.movedBlocks
                            + ", итераций " + result.iterations
                            + (result.layeredApplied ? ", слоистая/профильная" : ", без перестановки"));
                }
                for (Issue issue : issues) {
                    if (issue.getSeverity() == Issue.Severity.ERROR) {
                        System.out.println("  " + issue);
                    }
                }
            } catch (Exception ex) {
                System.out.println("ОШИБКА " + source.getName() + ": " + ex);
                ex.printStackTrace(System.out);
            }
            Platform.exit();
        });
        pause.play();
    }

}
