package qfox.diagrameditor.elements;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;

import javafx.geometry.Point2D;

import qfox.diagrameditor.check.CheckRules;
import qfox.diagrameditor.elementShapes.ConnectorStyle;
import qfox.diagrameditor.elementShapes.ShapesFactory;

/**
 * Общие стволы соединителей: если несколько связей выходят из одной точки блока (или приходят в неё),
 * их первые изгибы выравниваются, поэтому линии идут по одной общей линии до ближайшей точки
 * расхождения и расходятся ветвями, а не тянутся каждая целиком поверх другой.
 */
public final class ConnectorTrunks {

    private static final double EPS = 0.5;

    private ConnectorTrunks() {
    }

    /** Выравнивает общие стволы у связей, у которых совпадают точки начала или конца. */
    public static void harmonize(Diagram diagram) {
        List<DiagramConnector> connectors = new ArrayList<>();
        for (DiagramElement element : diagram.getElements()) {
            if (element instanceof DiagramConnector connector) {
                connectors.add(connector);
            }
        }
        harmonizeSide(connectors, true);
        harmonizeSide(connectors, false);
    }

    /** Маршрут связи, развёрнутый наружу от общей точки: [общая точка, …, конец]. */
    private static final class Leg {
        final DiagramConnector connector;
        final boolean start;                // true — общая точка начала, false — конца
        final List<Point2D> route;          // исходная ломаная (от общей точки наружу)
        final double axisX, axisY;          // направление первого участка (единичный вектор)
        final double level;                 // расстояние от общей точки до первого изгиба
        final int side;                     // сторона первого поперечного участка: +1 / −1
        final double capacity;              // длина следующего продольного участка (сколько можно сдвинуть)

        Leg(DiagramConnector connector, boolean start, List<Point2D> route, double axisX, double axisY,
            double level, int side, double capacity) {
            this.connector = connector;
            this.start = start;
            this.route = route;
            this.axisX = axisX;
            this.axisY = axisY;
            this.level = level;
            this.side = side;
            this.capacity = capacity;
        }
    }

    private static void harmonizeSide(List<DiagramConnector> connectors, boolean start) {
        Map<Object, List<DiagramConnector>> groups = new LinkedHashMap<>();
        for (DiagramConnector connector : connectors) {
            Object key = key(connector, start);
            if (key != null) {
                groups.computeIfAbsent(key, k -> new ArrayList<>()).add(connector);
            }
        }
        for (List<DiagramConnector> group : groups.values()) {
            if (group.size() > 1) {
                harmonizeGroup(group, start);
            }
        }
    }

    private static Object key(DiagramConnector connector, boolean start) {
        DiagramElement element = start ? connector.getFromElement() : connector.getToElement();
        Point2D anchor = start ? connector.getFromAnchor() : connector.getToAnchor();
        if (element instanceof DiagramNode node && anchor != null) {
            return new AnchorKey(node, Math.round(anchor.getX() * 10000), Math.round(anchor.getY() * 10000));
        }
        if (element == null) {
            Point2D point = start ? connector.startPoint() : connector.endPoint();
            if (point != null) {
                return new AnchorKey(null, Math.round(point.getX() * 10), Math.round(point.getY() * 10));
            }
        }
        return null;
    }

    private record AnchorKey(DiagramNode node, long x, long y) {
    }

    private static void harmonizeGroup(List<DiagramConnector> group, boolean start) {
        List<Leg> legs = new ArrayList<>();
        boolean straight = false;
        for (DiagramConnector connector : group) {
            connector.invalidate();
            List<Point2D> route = new ArrayList<>(connector.route());
            if (!start) {
                Collections.reverse(route);
            }
            if (route.size() < 2) {
                continue;
            }
            if (route.size() == 2) {
                straight = true;                 // связь идёт от общей точки прямо, без изгиба
                continue;
            }
            Point2D first = route.get(1).subtract(route.get(0));
            boolean alongX = Math.abs(first.getX()) >= Math.abs(first.getY());
            double ux = alongX ? Math.signum(first.getX()) : 0;
            double uy = alongX ? 0 : Math.signum(first.getY());
            if (Math.abs(alongX ? first.getX() : first.getY()) < EPS) {
                continue;
            }
            // первый изгиб: вершина route[1], поперечный участок route[1]→route[2]
            if (route.size() < 4) {
                continue;                        // после изгиба сразу конец — сдвинуть нельзя
            }
            Point2D lateral = route.get(2).subtract(route.get(1));
            boolean lateralX = Math.abs(lateral.getX()) >= Math.abs(lateral.getY());
            if (lateralX == alongX || lateral.magnitude() < EPS) {
                continue;                        // маршрут не поворачивает на первом изгибе
            }
            int side = lateralX ? (int) Math.signum(lateral.getX()) : (int) Math.signum(lateral.getY());
            double level = Math.abs(alongX ? route.get(1).getX() - route.get(0).getX() : route.get(1).getY() - route.get(0).getY());
            // продолжение после поперечного участка должно идти дальше от общей точки (в том же продольном направлении)
            Point2D continuation = route.get(3).subtract(route.get(2));
            double contAlong = alongX ? continuation.getX() * ux : continuation.getY() * uy;
            if (contAlong <= EPS) {
                continue;
            }
            double otherCross = alongX ? Math.abs(continuation.getY()) : Math.abs(continuation.getX());
            if (otherCross > EPS) {
                continue;
            }
            legs.add(new Leg(connector, start, route, ux, uy, level, side, contAlong));
        }
        if (straight || legs.size() < 2) {
            return;                              // есть прямая связь или выравнивать нечего
        }
        // группируем по направлению выхода и стороне поворота: выравниваем только попарно совместимые
        Map<String, List<Leg>> byTurn = new LinkedHashMap<>();
        for (Leg leg : legs) {
            String k = Math.round(leg.axisX) + "," + Math.round(leg.axisY) + "," + leg.side;
            byTurn.computeIfAbsent(k, x -> new ArrayList<>()).add(leg);
        }
        for (List<Leg> same : byTurn.values()) {
            if (same.size() < 2) {
                continue;
            }
            double far = 0;
            for (Leg leg : same) {
                far = Math.max(far, leg.level);
            }
            for (Leg leg : same) {
                double delta = far - leg.level;
                double minTail = endpointStub(leg);
                if (delta <= EPS || delta >= leg.capacity - minTail - EPS) {
                    continue;                    // уже на общей линии или следующий участок стал бы короче хвоста перед наконечником
                }
                applyShift(leg, delta);
            }
        }
    }

    /** Минимальная длина прямого участка у дальнего конца связи: не короче наконечника с запасом. */
    private static double endpointStub(Leg leg) {
        ConnectorStyle style = ShapesFactory.connectorStyle(leg.connector.getType());
        double head = 0;
        if (style != null) {
            head = Math.max(CheckRules.headLength(leg.start ? style.end() : style.start()),
                    CheckRules.headLength(leg.start ? style.start() : style.end()));
        }
        return Math.max(16, head + CheckRules.HEAD_SEPARATION);
    }

    /** Сдвигает первый изгиб связи на delta вдоль её начального направления (от общей точки). */
    private static void applyShift(Leg leg, double delta) {
        List<Point2D> shifted = new ArrayList<>(leg.route);
        Point2D v = shifted.get(1), w = shifted.get(2);
        shifted.set(1, new Point2D(v.getX() + leg.axisX * delta, v.getY() + leg.axisY * delta));
        shifted.set(2, new Point2D(w.getX() + leg.axisX * delta, w.getY() + leg.axisY * delta));
        if (!leg.start) {
            Collections.reverse(shifted);        // обратно в направление от начала связи к концу
        }
        setRoute(leg.connector, shifted);
    }

    /** Записывает желаемую ломаную в точки излома связи; если прокладка даёт другой маршрут — откатывает. */
    private static void setRoute(DiagramConnector connector, List<Point2D> desired) {
        List<Point2D> old = new ArrayList<>(connector.getPoints());
        connector.clearPoints();
        for (int i = 1; i < desired.size() - 1; i++) {
            connector.addPoint(desired.get(i));
        }
        connector.invalidate();
        if (!matches(connector.route(), desired)) {
            connector.clearPoints();
            for (Point2D point : old) {
                connector.addPoint(point);
            }
            connector.invalidate();
        }
    }

    private static boolean matches(List<Point2D> actual, List<Point2D> desired) {
        if (actual.size() != desired.size()) {
            return false;
        }
        for (int i = 0; i < actual.size(); i++) {
            if (actual.get(i).distance(desired.get(i)) > 0.75) {
                return false;
            }
        }
        return true;
    }
}
