package qfox.diagrameditor.check;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import javafx.geometry.HPos;
import javafx.geometry.Pos;
import javafx.geometry.VPos;
import javafx.scene.text.Font;

import qfox.diagrameditor.elementShapes.NotationShapes;
import qfox.diagrameditor.elementShapes.Shape;
import qfox.diagrameditor.elementShapes.ShapesFactory;
import qfox.diagrameditor.elementShapes.TextMetrics;
import qfox.diagrameditor.elementShapes.TextShape;

/**
 * К6. Текст и подписи: обрезка надписей, вписывание текста в контур ромба и овала, наложения подписей
 * на блоки и друг на друга, управляющие символы, незаполненные тексты по умолчанию.
 */
final class TextCheck {

    private TextCheck() {
    }

    private static final Set<String> PLACEHOLDERS = Set.of("text", "title", "class", "interface", "enum",
            "Название", "Заголовок", "Процесс", "Условие?", "Данные", "Документ", "Подпрограмма", "Название работы",
            "Название процесса", "Внешняя сущность", "Единица работы", "Референт", "Состояние", "Объект", "Действие",
            "Сигнал", "Компонент", "Имя", "Содержимое", "Артефакт", "Описание", "Сущность", "атрибуты", "связь",
            "атрибут", "Текст", "Текст заметки", "Название раздела", "Пакет", "Актёр", "Сообщение", "[условие]",
            "-\n-\n-", "+\n+\n+");

    static void run(Geometry g, List<Issue> issues) {
        boolean ready = TextMetrics.ready();
        for (Geometry.NodeBox nb : g.nodes) {
            Shape[] shapes = nb.node.getShape();
            for (Shape s : shapes) {
                if (!(s instanceof TextShape ts)) {
                    continue;
                }
                String text = ts.getText();
                if (text == null || text.isBlank()) {
                    continue;
                }
                Font font = ts.getFont();
                double pad = ts.getPadding();
                double fw = Math.abs(s.getSize().getX()), fh = Math.abs(s.getSize().getY());
                if (ready) {
                    if (fw <= 0.5 || fh <= 0.5) {
                        issues.add(new Issue(Issue.Severity.WARNING, "К6.1", "Текстовое поле нулевого размера у блока " + nb.name(), nb.node));
                    } else {
                        checkFits(nb, ts, text, font, pad, fw, fh, issues);
                        NotationShapes.Outline outline = ShapesFactory.outlineOf(nb.type);
                        if ((outline == NotationShapes.Outline.DIAMOND || outline == NotationShapes.Outline.ELLIPSE)
                                && ts.getRotate() == 0 && !nb.textLabel) {
                            checkContour(nb, ts, text, font, pad, fw, fh, outline, issues);
                        }
                    }
                }
                for (int i = 0; i < text.length(); i++) {
                    char c = text.charAt(i);
                    if (c < 32 && c != '\n' && c != '\t') {
                        issues.add(new Issue(Issue.Severity.NOTE, "К6.4", "В надписи блока " + nb.name() + " есть управляющий символ", nb.node));
                        break;
                    }
                }
            }
            for (String t : nb.node.getTexts()) {
                if (t != null && PLACEHOLDERS.contains(t.trim())) {
                    issues.add(new Issue(Issue.Severity.NOTE, "К6.5", "У блока " + nb.name()
                            + " остался текст по умолчанию («" + Geometry.shorten(t.trim().replace('\n', ' '), 20) + "»)", nb.node));
                    break;
                }
            }
        }
        // подписи связей
        List<double[]> boxes = new ArrayList<>();
        List<Geometry.LinkBox> owners = new ArrayList<>();
        List<String> names = new ArrayList<>();
        for (Geometry.LinkBox lb : g.links) {
            for (int i = 0; i < 3; i++) {
                double[] box = lb.labels[i];
                if (box == null) {
                    continue;
                }
                String text = lb.label(i);
                if (PLACEHOLDERS.contains(text.trim())) {
                    issues.add(new Issue(Issue.Severity.NOTE, "К6.5", "У связи " + lb.name()
                            + " осталась подпись по умолчанию («" + Geometry.shorten(text.trim().replace('\n', ' '), 20) + "»)", lb.connector));
                }
                boxes.add(box);
                owners.add(lb);
                names.add(text);
            }
        }
        for (int i = 0; i < boxes.size(); i++) {
            double[] box = boxes.get(i);
            for (Geometry.NodeBox nb : g.nodes) {
                if (nb.frame || nb.textLabel || g.lifeline(nb)) {
                    continue;
                }
                if (Geometry.rectsOverlap(box, nb.rect(), -1.5)) {
                    issues.add(new Issue(Issue.Severity.WARNING, "К6.3", "Подпись «" + Geometry.shorten(names.get(i).replace('\n', ' '), 24)
                            + "» накладывается на блок " + nb.name(), owners.get(i).connector));
                }
            }
            for (int j = i + 1; j < boxes.size(); j++) {
                if (Geometry.rectGap(box, boxes.get(j)) < CheckRules.LABEL_GAP) {
                    issues.add(new Issue(Issue.Severity.WARNING, "К6.3", "Подписи «" + Geometry.shorten(names.get(i).replace('\n', ' '), 24)
                            + "» и «" + Geometry.shorten(names.get(j).replace('\n', ' '), 24) + "» накладываются друг на друга",
                            owners.get(i).connector));
                }
            }
        }
    }

    private static void checkFits(Geometry.NodeBox nb, TextShape ts, String text, Font font, double pad, double fw, double fh, List<Issue> issues) {
        int lines = TextMetrics.lines(text);
        double textW = TextMetrics.width(text, font, pad);
        double need;
        if (lines == 1 && textW <= fw + 0.5) {
            // одна строка: текст центрируется в поле, отступы могут выходить за поле
            need = TextMetrics.height(text, font, 0, Math.max(1, fw - 2 * pad));
            if (need > fh + 0.5) {
                issues.add(new Issue(Issue.Severity.ERROR, "К6.1", "Текст «" + Geometry.shorten(text.replace('\n', ' '), 24)
                        + "» не помещается по высоте в блоке " + nb.name() + ": нужно " + Geometry.fmt(need) + " px, поле "
                        + Geometry.fmt(fh) + " px", nb.node));
            }
        } else {
            need = TextMetrics.height(text, font, pad, fw);
            if (need > fh + 0.5) {
                issues.add(new Issue(Issue.Severity.ERROR, "К6.1", "Текст «" + Geometry.shorten(text.replace('\n', ' '), 24)
                        + "» не помещается в поле блока " + nb.name() + ": нужно " + Geometry.fmt(need) + " px по высоте, поле "
                        + Geometry.fmt(fh) + " px", nb.node));
            }
        }
    }

    private static void checkContour(Geometry.NodeBox nb, TextShape ts, String text, Font font, double pad, double fw, double fh,
                                     NotationShapes.Outline outline, List<Issue> issues) {
        double contentW = Math.max(1, fw - 2 * pad - 1);
        String wrapped = TextMetrics.wrap(text, font, contentW);
        double blockW = 0;
        for (String line : wrapped.split("\n", -1)) {
            blockW = Math.max(blockW, TextMetrics.width(line, font, 0));
        }
        blockW += 2 * pad;
        double blockH = TextMetrics.height(wrapped, font, pad, fw);
        Pos align = ts.getAlignment();
        double fx0 = ts.getPos() == null ? 0 : ts.getPos().getX();
        double fy0 = ts.getPos() == null ? 0 : ts.getPos().getY();
        double bx = align.getHpos() == HPos.LEFT ? fx0 + pad
                : align.getHpos() == HPos.RIGHT ? fx0 + fw - pad - blockW : fx0 + (fw - blockW) / 2;
        double by = align.getVpos() == VPos.TOP ? fy0 + pad
                : align.getVpos() == VPos.BOTTOM ? fy0 + fh - pad - blockH : fy0 + (fh - blockH) / 2;
        // фигуры заданы в координатах узла: его центр — половина габарита
        double cx = nb.w / 2, cy = nb.h / 2, rx = nb.w / 2, ry = nb.h / 2;
        if (rx <= 0 || ry <= 0) {
            return;
        }
        double worst = 0;
        for (double px : new double[]{bx, bx + blockW}) {
            for (double py : new double[]{by, by + blockH}) {
                double v = outline == NotationShapes.Outline.DIAMOND
                        ? Math.abs(px - cx) / rx + Math.abs(py - cy) / ry
                        : Math.pow((px - cx) / rx, 2) + Math.pow((py - cy) / ry, 2);
                worst = Math.max(worst, v);
            }
        }
        double limit = 1 + CheckRules.CONTOUR_TOLERANCE / Math.min(rx, ry);
        if (worst > limit) {
            issues.add(new Issue(Issue.Severity.WARNING, "К6.2", "Текст «" + Geometry.shorten(text.replace('\n', ' '), 24)
                    + "» выходит за контур фигуры " + nb.name(), nb.node));
        }
    }
}
