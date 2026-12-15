package qfox.diagrameditor.memento;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.ObjectInputStream;
import java.io.OutputStreamWriter;
import java.io.PushbackInputStream;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Deque;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import qfox.diagrameditor.elements.Diagram;

public class HistoryManager {

    public Deque<Memento> history = new ArrayDeque<>();
    private static final int MAX_HISTORY_SIZE = 50;

    // файл .dia — текстовый JSON (UTF-8); дата записывается одинаково независимо от локали
    private static final Gson GSON = new GsonBuilder()
            .setPrettyPrinting()
            .disableHtmlEscaping()
            .setDateFormat("yyyy-MM-dd HH:mm:ss")
            .create();

    public void saveState(Diagram diagram) {
        Memento memento = diagram.createMemento();
        history.push(memento);

        while (history.size() > MAX_HISTORY_SIZE) {
            history.removeLast();
        }
    }

    public void restorePrevious(Diagram diagram) {
        if (!history.isEmpty()) {
            Memento memento = history.pop();
            diagram.restore(memento);
        }
    }

    public void saveToFile(Memento memento, File file) throws IOException {
        try (Writer writer = new OutputStreamWriter(new FileOutputStream(file), StandardCharsets.UTF_8)) {
            writer.write(GSON.toJson(memento, Memento.class));
        }
    }

    public Memento loadFromFile(File file) throws IOException, ClassNotFoundException {
        try (PushbackInputStream in = new PushbackInputStream(new FileInputStream(file), 4)) {
            if (isJavaSerialization(in)) {
                // файл первой версии редактора: двоичная сериализация Java
                try (ObjectInputStream objects = new ObjectInputStream(in)) {
                    return (Memento) objects.readObject();
                }
            }
            try (Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                Memento memento = GSON.fromJson(reader, Memento.class);
                if (memento == null) {
                    throw new IOException("Файл не содержит диаграммы: " + file.getName());
                }
                return memento;
            }
        }
    }

    /** Начало потока двоичной сериализации Java: AC ED 00 05. */
    private static boolean isJavaSerialization(PushbackInputStream in) throws IOException {
        byte[] header = new byte[4];
        int read = in.read(header);
        if (read > 0) {
            in.unread(header, 0, read);
        }
        return read == 4 && (header[0] & 0xFF) == 0xAC && (header[1] & 0xFF) == 0xED && header[2] == 0 && header[3] == 5;
    }
}
