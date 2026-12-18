package qfox.diagrameditor.arrange;

import java.util.Collection;

/**
 * Вид диаграммы по набору типов блоков. Общий определитель для раскладки и проверок:
 * старые значения совпадают с {@code Geometry.detectKind()}, добавлены отдельные виды для
 * BPMN, сетей Петри, схем сети и диаграммы Исикавы.
 */
public final class DiagramKind {

    public static final String GOST = "gost";
    public static final String IDEF0 = "idef0";
    public static final String DFD = "dfd";
    public static final String IDEF3 = "idef3";
    public static final String USECASE = "usecase";
    public static final String ACTIVITY = "activity";
    public static final String SEQUENCE = "sequence";
    public static final String STATE = "state";
    public static final String CLASS = "class";
    public static final String ER_CHEN = "er-chen";
    public static final String ER_FOOT = "er-foot";
    public static final String COMPONENT = "component";
    public static final String BPMN = "bpmn";
    public static final String PETRI = "petri";
    public static final String NETWORK = "network";
    public static final String ISHIKAWA = "ishikawa";
    public static final String TREE = "tree";
    public static final String GENERIC = "generic";

    private DiagramKind() {
    }

    public static String detect(Collection<String> types) {
        if (types == null) {
            return GENERIC;
        }
        if (types.contains("Линия жизни") || types.contains("Самовызов") || types.contains("Фрагмент")) {
            return SEQUENCE;
        }
        if (types.contains("Актёр") || types.contains("Вариант использования")) {
            return USECASE;
        }
        if (types.contains("Работа IDEF0")) {
            return IDEF0;
        }
        if (types.contains("Работа IDEF3") || types.contains("Узел IDEF3")
                || types.contains("Узел IDEF3 (чёрный)") || types.contains("Референт")) {
            return IDEF3;
        }
        if (types.contains("Процесс DFD") || types.contains("Накопитель данных") || types.contains("Внешняя сущность")) {
            return DFD;
        }
        if (types.contains("Действие") || types.contains("Синхронизация") || types.contains("Завершение потока")
                || types.contains("Передача сигнала") || types.contains("Приём сигнала")) {
            return ACTIVITY;
        }
        if (types.contains("Состояние") || types.contains("Составное состояние")) {
            return STATE;
        }
        if (types.contains("UML Class 2 fields") || types.contains("UML Interface")
                || types.contains("UML Class 1 field") || types.contains("UML Abstract class")
                || types.contains("UML Enumeration")) {
            return CLASS;
        }
        if (types.contains("Сущность") || types.contains("Сущность с атрибутами")
                || types.contains("Связь сущностей") || types.contains("Атрибут")) {
            return types.contains("Связь сущностей") || types.contains("Атрибут") ? ER_CHEN : ER_FOOT;
        }
        if (types.contains("Терминатор") || types.contains("Процесс") || types.contains("Данные")
                || types.contains("Документ") || types.contains("Подпрограмма") || types.contains("Соединитель")
                || types.contains("Подготовка") || types.contains("Решение")) {
            return GOST;
        }
        if (types.contains("Компонент") || types.contains("Узел") || types.contains("Узел (3D)")
                || types.contains("Артефакт") || types.contains("Предоставляемый интерфейс")
                || types.contains("Требуемый интерфейс")) {
            return COMPONENT;
        }
        if (types.contains("Задача BPMN") || types.contains("Подпроцесс BPMN")
                || types.contains("Стартовое событие BPMN") || types.contains("Конечное событие BPMN")
                || types.contains("Промежуточное событие BPMN") || types.contains("Пул BPMN")
                || types.contains("Дорожка BPMN") || types.contains("Шлюз (исключ.) BPMN")
                || types.contains("Шлюз (паралл.) BPMN")) {
            return BPMN;
        }
        if (types.contains("Позиция") || types.contains("Позиция с фишкой") || types.contains("Переход")) {
            return PETRI;
        }
        if (types.contains("Сервер") || types.contains("Рабочая станция") || types.contains("Маршрутизатор")
                || types.contains("Коммутатор") || types.contains("Облако сети")) {
            return NETWORK;
        }
        if (types.contains("Эффект") || types.contains("Категория причин") || types.contains("Причина")) {
            return ISHIKAWA;
        }
        return GENERIC;
    }
}
