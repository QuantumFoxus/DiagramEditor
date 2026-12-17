package qfox.diagrameditor.elements;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javafx.geometry.Point2D;

import qfox.diagrameditor.elementShapes.ConnectorShape;

/**
 * «Мостики» связей: места, где горизонтальный участок одной связи пересекает вертикальный участок
 * другой. Общий расчёт для холста и автоматического упорядочивания, чтобы подписи разводились
 * с учётом тех же мостиков, которые затем будут нарисованы.
 */
public final class ConnectorHops {

    private ConnectorHops() {
    }

    public static Map<DiagramConnector, List<Point2D>> compute(List<DiagramConnector> connectors) {
        record Segment(DiagramConnector owner, boolean horizontal, double fixed, double min, double max) {
        }
        ArrayList<Segment> horizontal = new ArrayList<>();
        ArrayList<Segment> vertical = new ArrayList<>();
        for (DiagramConnector dc : connectors) {
            List<Point2D> pts = dc.route();
            for (int i = 1; i < pts.size(); i++) {
                Point2D a = pts.get(i - 1), b = pts.get(i);
                if (Math.abs(a.getY() - b.getY()) < 0.5 && Math.abs(a.getX() - b.getX()) > 1) {
                    horizontal.add(new Segment(dc, true, a.getY(), Math.min(a.getX(), b.getX()), Math.max(a.getX(), b.getX())));
                } else if (Math.abs(a.getX() - b.getX()) < 0.5 && Math.abs(a.getY() - b.getY()) > 1) {
                    vertical.add(new Segment(dc, false, a.getX(), Math.min(a.getY(), b.getY()), Math.max(a.getY(), b.getY())));
                }
            }
        }

        Map<DiagramConnector, List<Point2D>> hops = new HashMap<>();
        double margin = ConnectorShape.HOP + 3;
        for (Segment h : horizontal) {
            for (Segment v : vertical) {
                if (h.owner == v.owner) {
                    continue;
                }
                // точка пересечения должна отстоять от концов обоих участков: стыки линий мостиком не отмечаются
                if (v.fixed > h.min + margin && v.fixed < h.max - margin && h.fixed > v.min + margin && h.fixed < v.max - margin) {
                    hops.computeIfAbsent(h.owner, k -> new ArrayList<>()).add(new Point2D(v.fixed, h.fixed));
                }
            }
        }
        return hops;
    }
}
