package qfox.diagrameditor.elements;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import qfox.diagrameditor.elementShapes.ShapesFactory;
import qfox.diagrameditor.memento.DiagramElementFactory;
import qfox.diagrameditor.memento.Memento;

import javafx.geometry.Point2D;

public class Diagram {

    private String name;
    private String fontName;                        // шрифт надписей; null — по умолчанию
    private double fontSize;                        // 0 — по умолчанию
    private String origin;                          // откуда схема: "auto", "source" или null (редактор)
    private List<DiagramElement> elements = new ArrayList<>();
    private static final DiagramElementFactory defaultFactory = new DiagramElementFactory();

    public Diagram(String name, DiagramElement... diagramElements) {
        this.name = name;
        elements.addAll(Arrays.asList(diagramElements));
    }

    public Diagram(String name) {
        this.name = name;
    }

    public void addElement(DiagramElement element) {
        elements.add(element);
    }

    public void removeElement(DiagramElement element) {
        elements.remove(element);
    }

    public List<DiagramElement> getElements() {
        return elements;
    }

    public String getName() {
        return name;
    }

    public String getFontName() {
        return fontName;
    }

    public double getFontSize() {
        return fontSize;
    }

    public void setFont(String fontName, double fontSize) {
        this.fontName = fontName;
        this.fontSize = fontSize;
    }

    /** Откуда схема: "auto" — автоматическая раскладка (Mermaid), "source" — раскладка источника, null — редактор. */
    public String getOrigin() {
        return origin;
    }

    public void setOrigin(String origin) {
        this.origin = origin;
    }

    public Memento createMemento() {
        List<Memento.ElementData> dataList = new ArrayList<>();
        for (DiagramElement el : elements) {
            if (el instanceof DiagramConnector dc) {
                dataList.add(new Memento.ElementData(
                        dc.getType(),
                        dc.getPosition().getX(),
                        dc.getPosition().getY(),
                        dc.getSize().getX(),
                        dc.getSize().getY(),
                        dc.getTexts(),
                        coords(dc.getPoints()),
                        indexOf(dc.getFromElement()),
                        indexOf(dc.getToElement()),
                        uv(dc.getFromAnchor()),
                        uv(dc.getToAnchor()),
                        uv(dc.getLabelOffsets()),
                        null, null, dc.getOrthogonalOverride()
                ));
            } else {
                dataList.add(new Memento.ElementData(
                        el.getType(),
                        el.getPosition().getX(),
                        el.getPosition().getY(),
                        el.getSize().getX(),
                        el.getSize().getY(),
                        el.getTexts(),
                        null, null, null, null, null, null,
                        // обычное начертание в файл не записывается (null), чтобы не загромождать его у каждого узла
                        el instanceof DiagramNode node && node.isBold() ? Boolean.TRUE : null,
                        el instanceof DiagramNode node && node.isItalic() ? Boolean.TRUE : null
                ));
            }
        }
        return new Memento(this.name, dataList, fontName, fontSize, origin);
    }

    public void restore(Memento memento) {
        this.name = memento.getName();
        this.fontName = memento.getFontName();
        this.fontSize = memento.getFontSize();
        this.origin = memento.getOrigin();
        this.elements.clear();

        List<DiagramNode> nodes = new ArrayList<>();             // узел по номеру элемента в файле; null для связи
        List<DiagramConnector> connectors = new ArrayList<>();
        List<Memento.ElementData> connectorData = new ArrayList<>();

        for (Memento.ElementData data : memento.getElementsData()) {
            DiagramNode node = null;
            if (ShapesFactory.isConnectorType(data.type)) {
                DiagramConnector conn = defaultFactory.createConnector(data);
                elements.add(conn);
                connectors.add(conn);
                connectorData.add(data);
            } else if (ShapesFactory.isNodeType(data.type)) {
                node = defaultFactory.createNode(data);
                elements.add(node);
            }
            nodes.add(node);
        }

        for (int i = 0; i < connectors.size(); i++) {
            restoreEnds(connectors.get(i), connectorData.get(i), nodes);
        }
    }

    private static List<double[]> coords(List<Point2D> points) {
        ArrayList<double[]> coords = new ArrayList<>();
        for (Point2D point : points) {
            coords.add(new double[]{point.getX(), point.getY()});
        }
        return coords;
    }

    private static double[] uv(Point2D point) {
        return point == null ? null : new double[]{point.getX(), point.getY()};
    }

    private static double[][] uv(Point2D[] points) {
        double[][] coords = new double[points.length][];
        for (int i = 0; i < points.length; i++) {
            coords[i] = uv(points[i]);
        }
        return coords;
    }

    /** Восстанавливает привязку концов связи: по номерам узлов, а в файлах первой версии — по положению концов. */
    private void restoreEnds(DiagramConnector conn, Memento.ElementData data, List<DiagramNode> nodes) {
        Point2D start = conn.startPoint();
        DiagramNode from = nodeAt(nodes, data.fromIndex);
        if (from == null && data.fromIndex == null) {
            from = nodeContaining(start, nodes);
        }
        if (from != null) {
            conn.attachFrom(from, data.fromAnchor != null ? new Point2D(data.fromAnchor[0], data.fromAnchor[1]) : from.anchorFor(start, null));
        }

        Point2D end = conn.endPoint();
        DiagramNode to = nodeAt(nodes, data.toIndex);
        if (to == null && data.toIndex == null) {
            to = nodeContaining(end, nodes);
        }
        if (to != null) {
            conn.attachTo(to, data.toAnchor != null ? new Point2D(data.toAnchor[0], data.toAnchor[1]) : to.anchorFor(end, null));
        }
    }

    private static DiagramNode nodeAt(List<DiagramNode> nodes, Integer index) {
        if (index == null || index < 0 || index >= nodes.size()) {
            return null;
        }
        return nodes.get(index);
    }

    private static DiagramNode nodeContaining(Point2D point, List<DiagramNode> nodes) {
        for (DiagramNode node : nodes) {
            if (node != null && pointInsideNode(point, node)) {
                return node;
            }
        }
        return null;
    }

    private int indexOf(DiagramElement element) {
        return element != null ? elements.indexOf(element) : -1;
    }

    private static boolean pointInsideNode(Point2D point, DiagramNode node) {
        Point2D pos = node.getPosition();
        Point2D size = node.getSize();
        return point.getX() >= pos.getX() - 2 && point.getX() <= pos.getX() + size.getX() + 2 && point.getY() >= pos.getY() - 2 && point.getY() <= pos.getY() + size.getY() + 2;
    }

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder();
        sb.append("Diagram{name='").append(name).append("', elements=[\n");
        for (int i = 0; i < elements.size(); i++) {
            sb.append(elements.get(i).toString());
            if (i < elements.size() - 1) {
                sb.append(",");
            }
            sb.append("\n");

        }
        sb.append("]}");
        return sb.toString();
    }

}
