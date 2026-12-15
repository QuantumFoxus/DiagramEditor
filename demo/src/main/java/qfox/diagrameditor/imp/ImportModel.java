package qfox.diagrameditor.imp;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javafx.geometry.Point2D;

import qfox.diagrameditor.elementShapes.TextMetrics;
import qfox.diagrameditor.memento.Memento;

/** Узел импортируемой схемы до записи в модель редактора. */
final class ImportNode {

    String id;                    // имя, под которым узел известен источнику (может отсутствовать)
    final String type;
    String[] texts = {};
    boolean bold, italic;
    double x, y, w, h;            // левый верхний угол и размер
    boolean fit = true;           // подгонять ли размер под надписи
    boolean wrap = false;         // текст переносится по ширине поля, а не растягивает фигуру

    ImportNode(String id, String type, double x, double y, double w, double h) {
        this.id = id;
        this.type = type;
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;
    }

    double cx() {
        return x + w / 2;
    }

    double cy() {
        return y + h / 2;
    }

    double right() {
        return x + w;
    }

    double bottom() {
        return y + h;
    }
}

/** Связь импортируемой схемы. */
final class ImportLink {

    final String type;
    String from, to;                        // узлы по имени; null — конец свободен
    final String[] texts = {"", "", ""};    // подпись на линии, у начала, у конца
    Point2D fromAnchor, toAnchor;           // (u, v) — доли ширины и высоты узла; null — конец свободен
    Point2D fromPoint = new Point2D(0, 0), toPoint = new Point2D(0, 0);
    final List<Point2D> points = new ArrayList<>();             // промежуточные точки излома
    final double[][] offsets = {{0, 0}, {0, 0}, {0, 0}};         // сдвиги подписей

    ImportLink(String type, String from, String to, String label) {
        this.type = type;
        this.from = from;
        this.to = to;
        texts[0] = label == null ? "" : label;
    }
}

/** Схема между разбором источника и записью в модель редактора. */
final class ImportModel {

    String name;
    String fontFamily = "Arial";
    double fontSize = 12;
    String origin;                                         // "auto" — авто-раскладка, "source" — раскладка источника
    final List<ImportNode> nodes = new ArrayList<>();      // в порядке слоёв: раньше — ниже
    final List<ImportLink> links = new ArrayList<>();
    final Map<String, ImportNode> byId = new LinkedHashMap<>();

    ImportModel(String name) {
        this.name = name == null ? "" : name;
    }

    ImportNode add(ImportNode node) {
        nodes.add(node);
        if (node.id != null && !node.id.isEmpty()) {
            byId.put(node.id, node);
        }
        return node;
    }

    /** Элемент-надпись: положение задаётся точкой привязки, размер — по тексту. */
    ImportNode text(String type, String text, double ax, double ay, String ha, String va) {
        ImportNode node = new ImportNode(null, type, ax, ay, 10, 10);
        node.texts = new String[]{text};
        fit(node);
        if ("left".equals(ha)) {
            node.x = ax - 2;
        } else if ("right".equals(ha)) {
            node.x = ax - node.w + 2;
        } else {
            node.x = ax - node.w / 2;
        }
        if ("bottom".equals(va)) {
            node.y = ay - node.h + 2;
        } else if ("top".equals(va)) {
            node.y = ay - 2;
        } else {
            node.y = ay - node.h / 2;
        }
        node.fit = false;
        nodes.add(node);
        return node;
    }

    ImportLink link(String type, String from, String to, String label) {
        ImportLink link = new ImportLink(type, from, to, label);
        links.add(link);
        return link;
    }

    /** Подгоняет размеры узлов под их надписи (центры сохраняются). */
    void fit() {
        if (!TextMetrics.ready()) {
            return;
        }
        for (ImportNode node : nodes) {
            if (node.fit) {
                fit(node);
            }
        }
    }

    static void fit(ImportNode node) {
        Point2D size = NodeFit.size(node.type, node.texts, node.w, node.h, node.wrap, node.bold, node.italic);
        node.x -= (size.getX() - node.w) / 2;
        node.y -= (size.getY() - node.h) / 2;
        node.w = size.getX();
        node.h = size.getY();
    }

    ImportNode node(String id) {
        return id == null ? null : byId.get(id);
    }

    /** Сдвигает схему к краю холста: самый левый и самый верхний элемент отстоят от нуля на поле. */
    void normalize() {
        double minX = Double.MAX_VALUE, minY = Double.MAX_VALUE;
        for (ImportNode node : nodes) {
            if (node.w > 0 && node.h > 0) {
                minX = Math.min(minX, node.x);
                minY = Math.min(minY, node.y);
            }
        }
        if (minX == Double.MAX_VALUE) {
            return;
        }
        double dx = Math.round(LayeredLayout.MARGIN - minX), dy = Math.round(LayeredLayout.MARGIN - minY);
        for (ImportNode node : nodes) {
            node.x += dx;
            node.y += dy;
        }
        for (ImportLink link : links) {
            for (int i = 0; i < link.points.size(); i++) {
                Point2D p = link.points.get(i);
                link.points.set(i, new Point2D(p.getX() + dx, p.getY() + dy));
            }
        }
    }

    /** Точка конца связи: на контуре узла или свободная. */
    private Point2D end(String id, Point2D anchor, Point2D free) {
        ImportNode node = node(id);
        if (node == null || anchor == null) {
            return free;
        }
        return new Point2D(node.x + anchor.getX() * node.w, node.y + anchor.getY() * node.h);
    }

    /** Записывает схему в формат модели редактора; узлы идут раньше связей, чтобы связи были поверх. */
    Memento toMemento() {
        List<Memento.ElementData> list = new ArrayList<>();
        Map<String, Integer> index = new HashMap<>();
        for (ImportNode node : nodes) {
            if (node.id != null && !node.id.isEmpty()) {
                index.put(node.id, list.size());
            }
            list.add(new Memento.ElementData(node.type, round(node.x), round(node.y), round(node.w), round(node.h),
                    node.texts, null, null, null, null, null, null,
                    node.bold ? Boolean.TRUE : null, node.italic ? Boolean.TRUE : null));
        }
        for (ImportLink link : links) {
            Integer from = index.containsKey(link.from) ? index.get(link.from) : -1;
            Integer to = index.containsKey(link.to) ? index.get(link.to) : -1;
            Point2D a = end(link.from, link.fromAnchor, link.fromPoint);
            Point2D b = end(link.to, link.toAnchor, link.toPoint);
            List<double[]> points = new ArrayList<>();
            for (Point2D point : link.points) {
                points.add(new double[]{round(point.getX()), round(point.getY())});
            }
            list.add(new Memento.ElementData(link.type, a.getX(), a.getY(), b.getX() - a.getX(), b.getY() - a.getY(),
                    link.texts.clone(), points, from, to, uv(link.fromAnchor), uv(link.toAnchor), link.offsets,
                    null, null));
        }
        return new Memento(name, list, fontFamily, fontSize, origin);
    }

    private static double[] uv(Point2D anchor) {
        return anchor == null ? null : new double[]{anchor.getX(), anchor.getY()};
    }

    static double round(double value) {
        return Math.round(value * 10) / 10.0;
    }
}
