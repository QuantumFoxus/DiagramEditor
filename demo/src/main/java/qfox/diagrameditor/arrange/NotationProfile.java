package qfox.diagrameditor.arrange;

import qfox.diagrameditor.elements.DiagramNode;

/**
 * Профиль нотации: роль блока, предпочтительное направление потока и правила раскладки.
 * Используется раскладкой для выбора стратегии размещения и допустимых сторон связей.
 */
public final class NotationProfile {

    public enum Flow { TB, LR, RADIAL, FIXED }

    public enum Role {
        FRAME, NOTE, IO_TEXT, DECISION, START, END, PROCESS, JUNCTION, REFERENCE,
        EXTERNAL, STORE, ACTOR, USE_CASE, CLASS, INTERFACE, LIFELINE, ACTIVATION,
        LANE, POOL, EVENT, GATEWAY, COMPONENT, NODE, ARTIFACT, ENTITY, ATTRIBUTE,
        RELATION, PLACE, TRANSITION, DEVICE, EFFECT, CATEGORY, CAUSE, TREE_NODE, GENERIC
    }

    public final String kind;
    public final Flow flow;
    public final boolean layered;
    public final boolean orthogonalizeDefaultStraight;
    public final String placementRule;

    private NotationProfile(String kind, Flow flow, boolean layered,
                            boolean orthogonalizeDefaultStraight, String placementRule) {
        this.kind = kind;
        this.flow = flow;
        this.layered = layered;
        this.orthogonalizeDefaultStraight = orthogonalizeDefaultStraight;
        this.placementRule = placementRule;
    }

    public static NotationProfile of(String kind) {
        if (kind == null) {
            kind = DiagramKind.GENERIC;
        }
        return switch (kind) {
            case DiagramKind.GOST -> new NotationProfile(kind, Flow.TB, true, false,
                    "поток сверху вниз; начальный терминатор сверху, конечный снизу, ветви решения в стороны");
            case DiagramKind.IDEF0 -> new NotationProfile(kind, Flow.LR, true, false,
                    "работы ярусами слева направо; входы слева, управление сверху, выходы справа, механизмы снизу");
            case DiagramKind.DFD -> new NotationProfile(kind, Flow.LR, true, false,
                    "внешние сущности по краям, процессы в центре, накопители рядом с процессами");
            case DiagramKind.IDEF3 -> new NotationProfile(kind, Flow.TB, true, false,
                    "работы и перекрёстки по направлению предшествования, сверху вниз");
            case DiagramKind.USECASE -> new NotationProfile(kind, Flow.RADIAL, false, true,
                    "актёры вне рамки системы, варианты использования внутри неё");
            case DiagramKind.ACTIVITY -> new NotationProfile(kind, Flow.TB, true, false,
                    "деятельность сверху вниз; начальный узел сверху, конечный снизу");
            case DiagramKind.SEQUENCE -> new NotationProfile(kind, Flow.FIXED, false, false,
                    "линии жизни по порядку первого сообщения, сообщения сверху вниз");
            case DiagramKind.STATE -> new NotationProfile(kind, Flow.TB, true, false,
                    "состояния сверху вниз; начальное сверху, конечное снизу");
            case DiagramKind.CLASS -> new NotationProfile(kind, Flow.LR, true, true,
                    "классы одного пакета группой; интерфейсы и родители выше наследников");
            case DiagramKind.ER_CHEN -> new NotationProfile(kind, Flow.RADIAL, false, false,
                    "сущность в центре, атрибуты вокруг неё, связи между сущностями");
            case DiagramKind.ER_FOOT -> new NotationProfile(kind, Flow.LR, true, false,
                    "сущности сеткой/колонками, связи между соседними сущностями");
            case DiagramKind.COMPONENT -> new NotationProfile(kind, Flow.TB, true, false,
                    "компоненты внутри узлов/рамок, интерфейсы рядом с компонентом");
            case DiagramKind.BPMN -> new NotationProfile(kind, Flow.LR, true, false,
                    "пулы и дорожки сохраняются, поток слева направо внутри дорожек");
            case DiagramKind.PETRI -> new NotationProfile(kind, Flow.LR, true, false,
                    "позиции и переходы чередуются по слоям");
            case DiagramKind.NETWORK -> new NotationProfile(kind, Flow.LR, true, false,
                    "устройства по слоям/зонам, связи без пересечений");
            case DiagramKind.ISHIKAWA -> new NotationProfile(kind, Flow.RADIAL, false, false,
                    "эффект справа, категории причин на костях, причины вдоль кости");
            case DiagramKind.TREE -> new NotationProfile(kind, Flow.LR, true, false,
                    "корень по центру/справа, уровни расходятся в противоположную сторону");
            default -> new NotationProfile(DiagramKind.GENERIC, Flow.TB, true, false,
                    "слоистая раскладка по графу связей");
        };
    }

    public Role role(DiagramNode node) {
        return role(kind, node == null ? "" : node.getType());
    }

    public static Role role(String kind, String type) {
        if (type == null) {
            type = "";
        }
        if (type.equals("Рамка") || type.equals("Пунктирная рамка") || type.equals("Фрагмент")
                || type.equals("Раздел (горизонтальный)") || type.equals("Раздел (вертикальный)")
                || type.equals("Составное состояние") || type.equals("Пул BPMN") || type.equals("Дорожка BPMN")) {
            return type.equals("Пул BPMN") || type.equals("Дорожка BPMN") ? Role.POOL : Role.FRAME;
        }
        if (type.equals("Заметка")) {
            return Role.NOTE;
        }
        boolean text = type.equals("Text") || type.startsWith("Текст");
        if (text) {
            return kind.equals(DiagramKind.IDEF0) ? Role.IO_TEXT : Role.NOTE;
        }
        if (kind.equals(DiagramKind.CLASS)) {
            if (type.equals("UML Interface")) {
                return Role.INTERFACE;
            }
            if (type.startsWith("UML Class") || type.equals("UML Abstract class") || type.equals("UML Enumeration")) {
                return Role.CLASS;
            }
        }
        if (type.equals("UML Class") || type.startsWith("UML Class")) {
            return Role.CLASS;
        }
        if (type.equals("Актёр")) {
            return Role.ACTOR;
        }
        if (type.equals("Вариант использования")) {
            return Role.USE_CASE;
        }
        if (type.equals("Линия жизни")) {
            return Role.LIFELINE;
        }
        if (type.equals("Активация")) {
            return Role.ACTIVATION;
        }
        if (type.equals("Начальный узел") || type.equals("Стартовое событие BPMN") || type.equals("Терминатор")) {
            return Role.START;
        }
        if (type.equals("Конечный узел") || type.equals("Конечное событие BPMN") || type.equals("Завершение потока")) {
            return Role.END;
        }
        if (type.equals("Решение") || type.equals("Condition")) {
            return Role.DECISION;
        }
        if (type.startsWith("Узел IDEF3") || type.equals("Точка ветвления") || type.equals("Синхронизация")
                || type.startsWith("Шлюз ")) {
            return Role.JUNCTION;
        }
        if (type.equals("Референт")) {
            return Role.REFERENCE;
        }
        if (type.equals("Внешняя сущность")) {
            return Role.EXTERNAL;
        }
        if (type.equals("Накопитель данных") || type.equals("Хранилище данных BPMN")
                || type.equals("Объект данных BPMN") || type.equals("Хранилище данных")) {
            return Role.STORE;
        }
        if (type.equals("Процесс DFD") || type.equals("Процесс") || type.equals("Работа IDEF0")
                || type.equals("Работа IDEF3") || type.equals("Действие") || type.equals("Состояние")
                || type.equals("Задача BPMN") || type.equals("Подпроцесс BPMN")) {
            return Role.PROCESS;
        }
        if (type.equals("Компонент")) {
            return Role.COMPONENT;
        }
        if (type.equals("Узел") || type.equals("Узел (3D)")) {
            return Role.NODE;
        }
        if (type.equals("Артефакт")) {
            return Role.ARTIFACT;
        }
        if (type.equals("Предоставляемый интерфейс") || type.equals("Требуемый интерфейс")) {
            return Role.INTERFACE;
        }
        if (type.equals("Сущность") || type.equals("Сущность с атрибутами") || type.equals("Слабая сущность")) {
            return Role.ENTITY;
        }
        if (type.equals("Атрибут") || type.equals("Мультизначный атрибут")) {
            return Role.ATTRIBUTE;
        }
        if (type.equals("Связь сущностей")) {
            return Role.RELATION;
        }
        if (type.equals("Позиция") || type.equals("Позиция с фишкой") || type.equals("Фишка")) {
            return Role.PLACE;
        }
        if (type.equals("Переход")) {
            return Role.TRANSITION;
        }
        if (type.equals("Сервер") || type.equals("Рабочая станция") || type.equals("Маршрутизатор")
                || type.equals("Коммутатор") || type.equals("Облако сети") || type.equals("База данных")) {
            return Role.DEVICE;
        }
        if (type.equals("Эффект")) {
            return Role.EFFECT;
        }
        if (type.equals("Категория причин")) {
            return Role.CATEGORY;
        }
        if (type.equals("Причина")) {
            return Role.CAUSE;
        }
        if (type.equals("Box")) {
            return Role.TREE_NODE;
        }
        return Role.GENERIC;
    }

    public boolean isContainer(Role role) {
        return role == Role.FRAME || role == Role.POOL || role == Role.LANE;
    }

    public boolean keepsGroupOrder() {
        return kind.equals(DiagramKind.CLASS) || kind.equals(DiagramKind.USECASE)
                || kind.equals(DiagramKind.BPMN) || kind.equals(DiagramKind.COMPONENT);
    }
}
