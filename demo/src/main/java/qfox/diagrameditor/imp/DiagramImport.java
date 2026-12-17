package qfox.diagrameditor.imp;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import javafx.scene.text.Font;

import qfox.diagrameditor.elementShapes.TextShape;
import qfox.diagrameditor.memento.Memento;

/**
 * Импорт схем из других форматов: формат определяется по содержимому файла, схема переводится
 * в модель редактора и дальше редактируется как обычная.
 */
public final class DiagramImport {

    /** Поддерживаемые форматы. */
    public enum Format {
        /** Файл draw.io (app.diagrams.net). */
        DRAWIO("draw.io"),
        /** Модель схемы генератора пояснительной записки (JSON). */
        MODEL("модель записки"),
        /** Описание на языке Mermaid; раскладка строится заново. */
        MERMAID("Mermaid");

        private final String title;

        Format(String title) {
            this.title = title;
        }

        @Override
        public String toString() {
            return title;
        }
    }

    private static final List<String> MERMAID_HEADS = List.of("flowchart", "graph", "sequenceDiagram", "stateDiagram",
            "classDiagram", "erDiagram");

    private DiagramImport() {
    }

    /** Читает файл схемы и превращает его в данные диаграммы редактора. */
    public static Memento read(Path file) throws IOException {
        String fileName = file.getFileName() == null ? "" : file.getFileName().toString();
        String name = fileName.replaceAll("(?i)\\.(drawio|xml|json|mmd|md|txt)$", "");
        String text = decode(Files.readAllBytes(file));
        Format format = detect(text);
        // надписи измеряются шрифтом той схемы, которая импортируется
        Font saved = TextShape.getDefaultFont();
        double fontSize = format == Format.MODEL ? RecordModelImport.fontSize()
                : format == Format.DRAWIO ? DrawioImport.fontSize(text) : 12;
        TextShape.setDefaultFont(Font.font(format == Format.MODEL ? RecordModelImport.family() : "Arial", fontSize));
        try {
            ImportModel model = switch (format) {
                case DRAWIO -> DrawioImport.parse(text, name);
                case MODEL -> RecordModelImport.parse(text, fileName);
                case MERMAID -> MermaidImport.parse(text, name);
            };
            // запоминаем происхождение раскладки: у координатных форматов она задана источником,
            // у Mermaid — построена автоматически
            model.origin = format == Format.MERMAID ? "auto" : "source";
            return model.toMemento();
        } finally {
            TextShape.setDefaultFont(saved);
        }
    }

    /** Формат по содержимому: XML draw.io, JSON модели записки или ключевое слово Mermaid в первой строке. */
    public static Format detect(String text) {
        String t = text.replace("\uFEFF", "").trim();
        if (t.startsWith("<mxfile") || t.startsWith("<mxGraphModel") || t.contains("<mxGraphModel")) {
            return Format.DRAWIO;
        }
        if (t.startsWith("{") || t.startsWith("[")) {
            if (RecordModelImport.isModel(t)) {
                return Format.MODEL;
            }
            throw new IllegalArgumentException("JSON-файл не похож на модель схемы записки: "
                    + "в нём должны быть массивы nodes (узлы с полем kind) и edges (связи).");
        }
        for (String line : t.split("\r?\n", -1)) {
            String s = line.trim();
            if (s.isEmpty() || s.startsWith("%%") || s.equals("---")) {
                continue;
            }
            String head = MermaidImport.firstWord(s);
            // stateDiagram встречается с суффиксом версии: stateDiagram-v2
            if (MERMAID_HEADS.stream().anyMatch(head::equals) || head.startsWith("stateDiagram")) {
                return Format.MERMAID;
            }
            break;
        }
        throw new IllegalArgumentException("Формат файла не распознан. Поддерживаются схемы draw.io (.drawio), "
                + "модели пояснительной записки (.json) и описания Mermaid (.mmd).");
    }

    /** Файл читается в UTF-8; если это не UTF-8 — в Windows-1251. */
    private static String decode(byte[] bytes) {
        try {
            return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException e) {
            return new String(bytes, java.nio.charset.Charset.forName("Windows-1251"));
        }
    }
}
