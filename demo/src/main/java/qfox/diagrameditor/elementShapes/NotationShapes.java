package qfox.diagrameditor.elementShapes;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import javafx.geometry.Point2D;
import javafx.geometry.Pos;
import javafx.scene.paint.Color;
import qfox.diagrameditor.elementShapes.ArrowShape.HEAD_TYPES;

/**
 * Элементы нотаций, которые нужны для схем пояснительной записки: блок-схемы по ГОСТ 19.701-90,
 * IDEF0, DFD, IDEF3, диаграммы UML и ERD. Общие блоки и линии остались в ShapesFactory.
 *
 * Составной элемент — это группа фигур с координатами относительно левого верхнего угла.
 * У координатных точек есть признаки масштабирования: при изменении размера элемента масштабируются
 * только те координаты, у которых соответствующий признак установлен (см. EditablePoint2D).
 */
public class NotationShapes {

    public static final Color GRAY = Color.web("#e6e6e6");
    public static final Color LIGHT = Color.web("#f0f0f0");

    public static final String[] BLOCKS = {
        // общее
        "Скруглённый прямоугольник", "Овал", "Круг", "Треугольник",
        "Блок с заголовком", "Рамка", "Пунктирная рамка", "Раздел (горизонтальный)", "Раздел (вертикальный)",
        "Пакет", "Заметка", "Текст (слева)", "Текст (справа)", "Текст (повёрнутый)", "Хранилище данных",
        // блок-схемы по ГОСТ 19.701-90
        "Терминатор", "Процесс", "Решение", "Данные", "Документ", "Подпрограмма", "Соединитель", "Подготовка",
        "Ручной ввод", "Дисплей",
        // IDEF0, DFD, IDEF3
        "Работа IDEF0", "Точка ветвления",
        "Процесс DFD", "Внешняя сущность", "Накопитель данных",
        "Работа IDEF3", "Узел IDEF3", "Узел IDEF3 (чёрный)", "Референт", "Состояние объекта",
        // UML
        "Актёр", "Вариант использования",
        "Начальный узел", "Конечный узел", "Действие", "Состояние", "Составное состояние", "Синхронизация",
        "Передача сигнала", "Приём сигнала", "Завершение потока",
        "Линия жизни", "Активация", "Фрагмент", "Самовызов",
        "Компонент", "Предоставляемый интерфейс", "Требуемый интерфейс", "Узел", "Узел (3D)", "Артефакт",
        "Граница (boundary)", "Управление (control)", "Сущность (entity)", "Конец линии жизни",
        // ERD
        "Сущность", "Связь сущностей", "Атрибут", "Сущность с атрибутами", "Слабая сущность",
        "Мультизначный атрибут",
        // дополнения UML и IDEF3
        "Узел объекта", "История (H)",
        "Узел IDEF3 (X)", "Узел IDEF3 (&)", "Узел IDEF3 (O)",
        // BPMN
        "Стартовое событие BPMN", "Конечное событие BPMN", "Промежуточное событие BPMN",
        "Задача BPMN", "Подпроцесс BPMN", "Шлюз (исключ.) BPMN", "Шлюз (паралл.) BPMN",
        "Пул BPMN", "Дорожка BPMN", "Объект данных BPMN", "Хранилище данных BPMN",
        // Сети Петри
        "Позиция", "Позиция с фишкой", "Фишка", "Переход",
        // Схема сети
        "Сервер", "Рабочая станция", "Маршрутизатор", "Коммутатор", "Облако сети", "База данных",
        // Диаграмма Исикавы
        "Эффект", "Категория причин", "Причина"
    };

    public static final String[] LINES = {
        "Пунктирная стрелка", "Ортогональная линия", "Ортогональная стрелка", "Ортогональная стрелка (двусторонняя)",
        "Ортогональная пунктирная стрелка",
        "Дуга IDEF0", "Поток данных DFD",
        "Связь предшествования IDEF3", "Непрямая связь IDEF3", "Временная связь IDEF3",
        "Ассоциация UML", "Поток управления UML", "Поток объектов UML", "Переход UML", "Сообщение UML", "Ответ UML",
        "Коммуникационный путь UML",
        "Связь ERD", "Воронья лапка 1:N", "Воронья лапка 0..N", "Воронья лапка 1:1", "Воронья лапка 0..1",
        "Воронья лапка N:M", "Воронья лапка 0..N:0..N",
        "Связь включения UML", "Связь расширения UML",
        "Поток управления BPMN", "Поток сообщений BPMN", "Ассоциация BPMN", "Поток данных BPMN",
        "Дуга Петри", "Линия сети", "Поток данных сети",
        "Кость Исикавы", "Стрелка Исикавы"
    };

    /** Категория палитры: узлы и связи одной нотации. */
    public static final class Category {

        public final String title;
        public final String[] nodes;
        public final String[] lines;

        Category(String title, String[] nodes, String[] lines) {
            this.title = title;
            this.nodes = nodes;
            this.lines = lines;
        }
    }

    /** Контур элемента: к нему приводятся концы связей (для эллипса и ромба точка лежит на контуре, а не на габарите). */
    public enum Outline { RECT, ELLIPSE, DIAMOND, ACTOR }

    public static final List<Category> CATEGORIES = List.of(
        new Category("Общее",
            new String[]{"Box", "Text", "Текст (слева)", "Текст (справа)", "Текст (повёрнутый)",
                "Скруглённый прямоугольник", "Овал", "Круг", "Треугольник", "Блок с заголовком",
                "Рамка", "Пунктирная рамка", "Пакет", "Заметка", "Хранилище данных"},
            new String[]{"Line", "Arrow", "Dashed Line", "Пунктирная стрелка", "Ортогональная линия", "Ортогональная стрелка",
                "Ортогональная стрелка (двусторонняя)", "Ортогональная пунктирная стрелка"}),
        new Category("Блок-схема (ГОСТ 19.701-90)",
            new String[]{"Терминатор", "Процесс", "Решение", "Данные", "Документ", "Подпрограмма", "Соединитель", "Подготовка",
                "Ручной ввод", "Дисплей"},
            new String[]{"Ортогональная стрелка", "Ортогональная линия"}),
        new Category("IDEF0",
            new String[]{"Работа IDEF0", "Точка ветвления", "Текст (слева)", "Текст (справа)"},
            new String[]{"Дуга IDEF0"}),
        new Category("DFD",
            new String[]{"Процесс DFD", "Внешняя сущность", "Накопитель данных"},
            new String[]{"Поток данных DFD"}),
        new Category("IDEF3",
            new String[]{"Работа IDEF3", "Узел IDEF3", "Узел IDEF3 (X)", "Узел IDEF3 (&)", "Узел IDEF3 (O)",
                "Узел IDEF3 (чёрный)", "Референт", "Состояние объекта"},
            new String[]{"Связь предшествования IDEF3", "Непрямая связь IDEF3", "Временная связь IDEF3"}),
        new Category("UML — варианты использования",
            new String[]{"Актёр", "Вариант использования", "Граница (boundary)", "Управление (control)", "Сущность (entity)", "Рамка", "Заметка"},
            new String[]{"Ассоциация UML", "UML Dependency", "UML Generalization", "Связь включения UML", "Связь расширения UML"}),
        new Category("UML — деятельность",
            new String[]{"Начальный узел", "Конечный узел", "Действие", "Узел объекта", "Решение", "Синхронизация",
                "Раздел (горизонтальный)", "Раздел (вертикальный)", "Передача сигнала", "Приём сигнала",
                "Завершение потока", "Заметка"},
            new String[]{"Поток управления UML", "Поток объектов UML"}),
        new Category("UML — состояния",
            new String[]{"Начальный узел", "Конечный узел", "Состояние", "Составное состояние", "Решение", "Синхронизация",
                "История (H)", "Заметка"},
            new String[]{"Переход UML"}),
        new Category("UML — последовательность",
            new String[]{"Линия жизни", "Активация", "Фрагмент", "Самовызов", "Конец линии жизни", "Заметка"},
            new String[]{"Сообщение UML", "Ответ UML"}),
        new Category("UML — классы",
            new String[]{"UML Class 1 field", "UML Class 2 fields", "UML Abstract class", "UML Interface",
                "UML Enumeration", "Пакет", "Заметка"},
            new String[]{"UML Direct Association", "UML Aggregation", "UML Composition", "UML Generalization",
                "UML Realization", "UML Dependency"}),
        new Category("UML — компоненты и развёртывание",
            new String[]{"Компонент", "Предоставляемый интерфейс", "Требуемый интерфейс", "Пакет", "Узел", "Узел (3D)",
                "Артефакт"},
            new String[]{"Коммуникационный путь UML", "UML Dependency"}),
        new Category("ERD",
            new String[]{"Сущность", "Связь сущностей", "Атрибут", "Мультизначный атрибут", "Сущность с атрибутами", "Слабая сущность"},
            new String[]{"Связь ERD", "Воронья лапка 1:N", "Воронья лапка 0..N", "Воронья лапка 1:1",
                "Воронья лапка 0..1", "Воронья лапка N:M", "Воронья лапка 0..N:0..N"}),
        new Category("BPMN",
            new String[]{"Стартовое событие BPMN", "Конечное событие BPMN", "Промежуточное событие BPMN",
                "Задача BPMN", "Подпроцесс BPMN", "Шлюз (исключ.) BPMN", "Шлюз (паралл.) BPMN",
                "Пул BPMN", "Дорожка BPMN", "Объект данных BPMN", "Хранилище данных BPMN"},
            new String[]{"Поток управления BPMN", "Поток сообщений BPMN", "Ассоциация BPMN", "Поток данных BPMN"}),
        new Category("Сети Петри",
            new String[]{"Позиция", "Позиция с фишкой", "Фишка", "Переход"},
            new String[]{"Дуга Петри"}),
        new Category("Схема сети",
            new String[]{"Сервер", "Рабочая станция", "Маршрутизатор", "Коммутатор", "Облако сети", "База данных"},
            new String[]{"Линия сети", "Поток данных сети"}),
        new Category("Диаграмма Исикавы",
            new String[]{"Эффект", "Категория причин", "Причина"},
            new String[]{"Кость Исикавы", "Стрелка Исикавы"})
    );

    /** Названия текстовых полей элемента (показываются в панели параметров). */
    private static final Map<String, String[]> TEXT_NAMES = new HashMap<>();
    /** Внешний вид связей. */
    private static final Map<String, ConnectorStyle> STYLES = new HashMap<>();

    static {
        TEXT_NAMES.put("Блок с заголовком", new String[]{"Заголовок", "Текст"});
        TEXT_NAMES.put("Рамка", new String[]{"Название"});
        TEXT_NAMES.put("Пунктирная рамка", new String[]{"Название"});
        TEXT_NAMES.put("Раздел (горизонтальный)", new String[]{"Название раздела"});
        TEXT_NAMES.put("Раздел (вертикальный)", new String[]{"Название раздела"});
        TEXT_NAMES.put("Пакет", new String[]{"Название"});
        TEXT_NAMES.put("Работа IDEF0", new String[]{"Название", "Номер"});
        TEXT_NAMES.put("Процесс DFD", new String[]{"Название", "Номер"});
        TEXT_NAMES.put("Накопитель данных", new String[]{"Название", "Идентификатор"});
        TEXT_NAMES.put("Работа IDEF3", new String[]{"Название", "Номер"});
        TEXT_NAMES.put("Состояние объекта", new String[]{"Объект", "Идентификатор"});
        TEXT_NAMES.put("Линия жизни", new String[]{"Объект"});
        TEXT_NAMES.put("Фрагмент", new String[]{"Оператор", "Условие"});
        TEXT_NAMES.put("Узел", new String[]{"Стереотип", "Имя", "Содержимое"});
        TEXT_NAMES.put("Узел (3D)", new String[]{"Стереотип", "Имя"});
        TEXT_NAMES.put("Артефакт", new String[]{"Имя", "Описание"});
        TEXT_NAMES.put("Сущность с атрибутами", new String[]{"Название", "Атрибуты"});
        TEXT_NAMES.put("Слабая сущность", new String[]{"Название"});
        TEXT_NAMES.put("Граница (boundary)", new String[]{"Имя"});
        TEXT_NAMES.put("Управление (control)", new String[]{"Имя"});
        TEXT_NAMES.put("Сущность (entity)", new String[]{"Имя"});
        TEXT_NAMES.put("Пул BPMN", new String[]{"Пул", "Дорожка"});
        TEXT_NAMES.put("Хранилище данных BPMN", new String[]{"Название"});
        TEXT_NAMES.put("База данных", new String[]{"Название"});
        TEXT_NAMES.put("Причина", new String[]{"Текст"});

        // связи из ShapesFactory
        STYLES.put("Line", ConnectorStyle.straight(false, HEAD_TYPES.NONE, HEAD_TYPES.NONE));
        STYLES.put("Arrow", ConnectorStyle.straight(false, HEAD_TYPES.NONE, HEAD_TYPES.DEFAULT));
        STYLES.put("UML Direct Association", ConnectorStyle.straight(false, HEAD_TYPES.NONE, HEAD_TYPES.TICK));
        STYLES.put("UML Aggregation", ConnectorStyle.straight(false, HEAD_TYPES.NONE, HEAD_TYPES.DIAMOND_EMPTY));
        STYLES.put("UML Composition", ConnectorStyle.straight(false, HEAD_TYPES.NONE, HEAD_TYPES.DIAMOND));
        STYLES.put("UML Generalization", ConnectorStyle.straight(false, HEAD_TYPES.NONE, HEAD_TYPES.EMPTY));
        STYLES.put("UML Realization", ConnectorStyle.straight(true, HEAD_TYPES.NONE, HEAD_TYPES.EMPTY));
        STYLES.put("UML Dependency", ConnectorStyle.straight(true, HEAD_TYPES.NONE, HEAD_TYPES.TICK));
        STYLES.put("Dashed Line", ConnectorStyle.straight(true, HEAD_TYPES.NONE, HEAD_TYPES.NONE));
        // новые связи
        STYLES.put("Пунктирная стрелка", ConnectorStyle.straight(true, HEAD_TYPES.NONE, HEAD_TYPES.DEFAULT));
        STYLES.put("Ортогональная линия", ConnectorStyle.ortho(false, false, HEAD_TYPES.NONE, HEAD_TYPES.NONE));
        STYLES.put("Ортогональная стрелка", ConnectorStyle.ortho(false, false, HEAD_TYPES.NONE, HEAD_TYPES.DEFAULT));
        STYLES.put("Ортогональная стрелка (двусторонняя)", ConnectorStyle.ortho(false, false, HEAD_TYPES.DEFAULT, HEAD_TYPES.DEFAULT));
        STYLES.put("Ортогональная пунктирная стрелка", ConnectorStyle.ortho(true, false, HEAD_TYPES.NONE, HEAD_TYPES.DEFAULT));
        STYLES.put("Дуга IDEF0", ConnectorStyle.ortho(false, false, HEAD_TYPES.NONE, HEAD_TYPES.DEFAULT));
        STYLES.put("Поток данных DFD", ConnectorStyle.ortho(false, false, HEAD_TYPES.NONE, HEAD_TYPES.DEFAULT));
        STYLES.put("Связь предшествования IDEF3", ConnectorStyle.ortho(false, false, HEAD_TYPES.NONE, HEAD_TYPES.DEFAULT));
        STYLES.put("Непрямая связь IDEF3", ConnectorStyle.ortho(true, false, HEAD_TYPES.NONE, HEAD_TYPES.DEFAULT));
        STYLES.put("Временная связь IDEF3", ConnectorStyle.ortho(false, true, HEAD_TYPES.NONE, HEAD_TYPES.DEFAULT));
        STYLES.put("Ассоциация UML", ConnectorStyle.straight(false, HEAD_TYPES.NONE, HEAD_TYPES.NONE));
        STYLES.put("Поток управления UML", ConnectorStyle.ortho(false, false, HEAD_TYPES.NONE, HEAD_TYPES.DEFAULT));
        STYLES.put("Поток объектов UML", ConnectorStyle.ortho(true, false, HEAD_TYPES.NONE, HEAD_TYPES.DEFAULT));
        STYLES.put("Переход UML", ConnectorStyle.ortho(false, false, HEAD_TYPES.NONE, HEAD_TYPES.DEFAULT));
        STYLES.put("Сообщение UML", ConnectorStyle.straight(false, HEAD_TYPES.NONE, HEAD_TYPES.DEFAULT));
        STYLES.put("Ответ UML", ConnectorStyle.straight(true, HEAD_TYPES.NONE, HEAD_TYPES.TICK));
        STYLES.put("Коммуникационный путь UML", ConnectorStyle.straight(false, HEAD_TYPES.NONE, HEAD_TYPES.NONE));
        STYLES.put("Связь ERD", ConnectorStyle.straight(false, HEAD_TYPES.NONE, HEAD_TYPES.NONE));
        STYLES.put("Воронья лапка 1:N", ConnectorStyle.straight(false, HEAD_TYPES.ONE, HEAD_TYPES.CROWS_FOOT));
        STYLES.put("Воронья лапка 0..N", ConnectorStyle.straight(false, HEAD_TYPES.ONE, HEAD_TYPES.ZERO_MANY));
        STYLES.put("Воронья лапка 1:1", ConnectorStyle.straight(false, HEAD_TYPES.ONE, HEAD_TYPES.ONE));
        STYLES.put("Воронья лапка 0..1", ConnectorStyle.straight(false, HEAD_TYPES.ONE, HEAD_TYPES.ZERO_ONE));
        STYLES.put("Воронья лапка N:M", ConnectorStyle.straight(false, HEAD_TYPES.CROWS_FOOT, HEAD_TYPES.CROWS_FOOT));
        STYLES.put("Воронья лапка 0..N:0..N", ConnectorStyle.straight(false, HEAD_TYPES.ZERO_MANY, HEAD_TYPES.ZERO_MANY));
        STYLES.put("Связь включения UML", ConnectorStyle.straight(true, HEAD_TYPES.NONE, HEAD_TYPES.DEFAULT));
        STYLES.put("Связь расширения UML", ConnectorStyle.straight(true, HEAD_TYPES.NONE, HEAD_TYPES.DEFAULT));
        STYLES.put("Поток управления BPMN", ConnectorStyle.ortho(false, false, HEAD_TYPES.NONE, HEAD_TYPES.DEFAULT));
        STYLES.put("Поток сообщений BPMN", ConnectorStyle.ortho(true, false, HEAD_TYPES.NONE, HEAD_TYPES.DEFAULT));
        STYLES.put("Ассоциация BPMN", ConnectorStyle.ortho(true, false, HEAD_TYPES.NONE, HEAD_TYPES.NONE));
        STYLES.put("Поток данных BPMN", ConnectorStyle.ortho(true, false, HEAD_TYPES.NONE, HEAD_TYPES.DEFAULT));
        STYLES.put("Дуга Петри", ConnectorStyle.straight(false, HEAD_TYPES.NONE, HEAD_TYPES.DEFAULT));
        STYLES.put("Линия сети", ConnectorStyle.straight(false, HEAD_TYPES.NONE, HEAD_TYPES.NONE));
        STYLES.put("Поток данных сети", ConnectorStyle.straight(false, HEAD_TYPES.NONE, HEAD_TYPES.DEFAULT));
        STYLES.put("Кость Исикавы", ConnectorStyle.straight(false, HEAD_TYPES.NONE, HEAD_TYPES.NONE));
        STYLES.put("Стрелка Исикавы", ConnectorStyle.straight(false, HEAD_TYPES.NONE, HEAD_TYPES.DEFAULT));
    }

    /** Краткие описания элементов — всплывающие подсказки в палитре. */
    private static final Map<String, String> DESCRIPTIONS = new HashMap<>();

    static {
        // общие блоки из ShapesFactory
        DESCRIPTIONS.put("Process", "Прямоугольник с полем заголовка: заголовок отделён линией от текста.");
        DESCRIPTIONS.put("Box", "Прямоугольник с текстом по центру — универсальный блок: деревья, организационные схемы.");
        DESCRIPTIONS.put("Text", "Отдельная надпись на холсте: заголовок, пояснение, подпись.");
        DESCRIPTIONS.put("Condition", "Ромб — условие, развилка (запрос, решение).");
        DESCRIPTIONS.put("Start / End", "Овал — начало или конец процесса; в UML — вариант использования.");
        DESCRIPTIONS.put("Input / Output", "Параллелограмм — ввод или вывод данных.");
        DESCRIPTIONS.put("UML Class 1 field", "Класс UML с одним отделением — только атрибуты.");
        DESCRIPTIONS.put("UML Class 2 fields", "Класс UML с атрибутами и операциями.");
        DESCRIPTIONS.put("UML Abstract class", "Абстрактный класс UML «<abstract>» с атрибутами и операциями.");
        DESCRIPTIONS.put("UML Interface", "Интерфейс UML «<interface>» с операциями.");
        DESCRIPTIONS.put("UML Enumeration", "Перечисление UML «<enumeration>» со списком значений.");
        // общее
        DESCRIPTIONS.put("Скруглённый прямоугольник", "Прямоугольник со скруглёнными углами — универсальный блок.");
        DESCRIPTIONS.put("Овал", "Овал с текстом — универсальная фигура для схем и деревьев.");
        DESCRIPTIONS.put("Круг", "Круг с текстом — компактная фигура, событие или обозначение.");
        DESCRIPTIONS.put("Треугольник", "Треугольник — указатель, пиктограмма или элемент схемы.");
        DESCRIPTIONS.put("Блок с заголовком", "Прямоугольник с жирным заголовком и поясняющим текстом: уровни тестирования, состав обеспечения.");
        DESCRIPTIONS.put("Рамка", "Рамка без заливки с названием: граница системы, область диаграммы.");
        DESCRIPTIONS.put("Пунктирная рамка", "Пунктирная рамка с названием: границы отдела, группы элементов.");
        DESCRIPTIONS.put("Раздел (горизонтальный)", "Дорожка диаграммы деятельности с названием роли; заголовок сверху.");
        DESCRIPTIONS.put("Раздел (вертикальный)", "Дорожка диаграммы деятельности с названием роли; заголовок слева.");
        DESCRIPTIONS.put("Пакет", "Пакет UML — группа компонентов или классов.");
        DESCRIPTIONS.put("Заметка", "Заметка UML с загнутым уголком; пунктирной линией соединяется с элементом.");
        DESCRIPTIONS.put("Текст (слева)", "Надпись, выровненная по левому краю своего поля.");
        DESCRIPTIONS.put("Текст (справа)", "Надпись, выровненная по правому краю своего поля.");
        DESCRIPTIONS.put("Текст (повёрнутый)", "Вертикальная надпись — повёрнута на 90°.");
        DESCRIPTIONS.put("Хранилище данных", "Цилиндр — база данных, файл, хранилище.");
        // блок-схемы по ГОСТ 19.701-90
        DESCRIPTIONS.put("Терминатор", "Блок-схема: начало или конец алгоритма.");
        DESCRIPTIONS.put("Процесс", "Блок-схема: процесс, действие, обработка данных.");
        DESCRIPTIONS.put("Решение", "Блок-схема и UML: решение, условие, выбор. Выходы подписываются «да» и «нет».");
        DESCRIPTIONS.put("Данные", "Блок-схема: ввод или вывод данных.");
        DESCRIPTIONS.put("Документ", "Блок-схема: документ — ввод или вывод данных на носителе.");
        DESCRIPTIONS.put("Подпрограмма", "Блок-схема: обращение к подпрограмме, модулю, заранее определённому процессу.");
        DESCRIPTIONS.put("Соединитель", "Блок-схема: соединитель — перенос линии в другое место схемы или на другой лист; внутри буква.");
        DESCRIPTIONS.put("Подготовка", "Блок-схема: подготовка — начало цикла.");
        DESCRIPTIONS.put("Ручной ввод", "Блок-схема: ручной ввод данных — ввод с клавиатуры или вручную; верхняя сторона скошена.");
        DESCRIPTIONS.put("Дисплей", "Блок-схема: дисплей — вывод данных на экран, устройство отображения.");
        // IDEF0, DFD, IDEF3
        DESCRIPTIONS.put("Работа IDEF0", "Работа IDEF0: название и номер в правом нижнем углу (A1, A2 …).");
        DESCRIPTIONS.put("Точка ветвления", "Точка ветвления или слияния дуг IDEF0 и линий блок-схемы: к ней подходят несколько связей.");
        DESCRIPTIONS.put("Процесс DFD", "Процесс DFD: номер в верхней полосе и название процесса.");
        DESCRIPTIONS.put("Внешняя сущность", "Внешняя сущность DFD: подразделение или человек вне системы.");
        DESCRIPTIONS.put("Накопитель данных", "Накопитель данных DFD: идентификатор (D1, D2 …) и название; правая сторона открыта.");
        DESCRIPTIONS.put("Работа IDEF3", "Единица работы IDEF3: название и номер в левом нижнем углу (#1, #2 …).");
        DESCRIPTIONS.put("Узел IDEF3", "Перекрёсток IDEF3 с логикой: X — исключающее ИЛИ, & — И, O — ИЛИ.");
        DESCRIPTIONS.put("Узел IDEF3 (чёрный)", "Зачёрненный квадрат — перекрёсток IDEF3 без подписи.");
        DESCRIPTIONS.put("Референт", "Референт IDEF3 — ссылка на другую единицу работы, объект или состояние объекта.");
        DESCRIPTIONS.put("Состояние объекта", "Состояние объекта IDEF3: название над линией, идентификатор под ней.");
        // UML
        DESCRIPTIONS.put("Актёр", "Актёр UML — роль пользователя или внешней системы.");
        DESCRIPTIONS.put("Вариант использования", "Вариант использования UML: овал с названием функции системы.");
        DESCRIPTIONS.put("Начальный узел", "Начальное состояние или начальный узел деятельности UML.");
        DESCRIPTIONS.put("Конечный узел", "Конечное состояние или завершение деятельности UML.");
        DESCRIPTIONS.put("Действие", "Действие UML на диаграмме деятельности.");
        DESCRIPTIONS.put("Состояние", "Состояние UML на диаграмме состояний.");
        DESCRIPTIONS.put("Составное состояние", "Составное состояние UML: внутри размещаются подсостояния.");
        DESCRIPTIONS.put("Синхронизация", "Вилка или ствол UML — разделение и соединение параллельных потоков. Тонкая сторона — поперёк потоков.");
        DESCRIPTIONS.put("Передача сигнала", "Отправка сигнала UML.");
        DESCRIPTIONS.put("Приём сигнала", "Приём сигнала UML — ожидание события.");
        DESCRIPTIONS.put("Завершение потока", "Конец потока UML: кружок с крестом.");
        DESCRIPTIONS.put("Линия жизни", "Линия жизни UML: участник взаимодействия и пунктирная линия вниз. Растяните по высоте диаграммы.");
        DESCRIPTIONS.put("Активация", "Активация UML — полоса на линии жизни, время выполнения.");
        DESCRIPTIONS.put("Фрагмент", "Комбинированный фрагмент UML: alt, loop, opt с условием в квадратных скобках.");
        DESCRIPTIONS.put("Самовызов", "Самовызов UML — сообщение объекта самому себе.");
        DESCRIPTIONS.put("Конец линии жизни", "Конец линии жизни объекта на диаграмме последовательности: крест.");
        DESCRIPTIONS.put("Компонент", "Компонент UML — модуль системы со значком компонента.");
        DESCRIPTIONS.put("Предоставляемый интерфейс", "Предоставляемый интерфейс UML («шарик») — присоединяется к компоненту.");
        DESCRIPTIONS.put("Требуемый интерфейс", "Требуемый интерфейс UML («гнездо») — присоединяется к компоненту.");
        DESCRIPTIONS.put("Узел", "Узел диаграммы развёртывания: стереотип «device», имя и содержимое.");
        DESCRIPTIONS.put("Узел (3D)", "Узел UML в виде параллелепипеда: устройство или среда выполнения.");
        DESCRIPTIONS.put("Артефакт", "Артефакт UML — файл, развёрнутый на узле (JAR, база данных).");
        DESCRIPTIONS.put("Граница (boundary)", "Граница (boundary) — вариант анализа: интерфейс, с которым взаимодействует актёр.");
        DESCRIPTIONS.put("Управление (control)", "Управление (control) — вариант анализа: логика сценария, координация действий.");
        DESCRIPTIONS.put("Сущность (entity)", "Сущность (entity) — вариант анализа: данные, которые хранит система.");
        // ERD
        DESCRIPTIONS.put("Сущность", "Сущность ERD (нотация Чена): прямоугольник с названием.");
        DESCRIPTIONS.put("Связь сущностей", "Связь ERD (нотация Чена): ромб с названием связи.");
        DESCRIPTIONS.put("Атрибут", "Атрибут ERD (нотация Чена): овал, соединяется с сущностью.");
        DESCRIPTIONS.put("Сущность с атрибутами", "Сущность или таблица: заголовок и список атрибутов (полей).");
        DESCRIPTIONS.put("Слабая сущность", "Слабая сущность ERD: двойная рамка — сущность без собственного ключа.");
        // связи
        DESCRIPTIONS.put("Line", "Прямая линия без наконечника: связь, ассоциация, ветвь дерева.");
        DESCRIPTIONS.put("Arrow", "Прямая стрелка; текст — подпись линии.");
        DESCRIPTIONS.put("Dashed Line", "Прямая пунктирная линия без наконечника.");
        DESCRIPTIONS.put("UML Direct Association", "Прямая ассоциация UML с открытой стрелкой у конца. Подписи: название, у начала и у конца — кратности.");
        DESCRIPTIONS.put("UML Aggregation", "Агрегация UML: пустой ромб у целого, конец — у части.");
        DESCRIPTIONS.put("UML Composition", "Композиция UML: чёрный ромб у целого, конец — у части.");
        DESCRIPTIONS.put("UML Generalization", "Обобщение UML: пустой треугольник у родителя, начало — у потомка.");
        DESCRIPTIONS.put("UML Realization", "Реализация UML: пунктир с пустым треугольником у интерфейса.");
        DESCRIPTIONS.put("UML Dependency", "Зависимость UML: пунктирная стрелка. Подписи: «include», «extend», «deploy».");
        DESCRIPTIONS.put("Пунктирная стрелка", "Прямая пунктирная стрелка.");
        DESCRIPTIONS.put("Ортогональная линия", "Линия под прямыми углами без наконечника.");
        DESCRIPTIONS.put("Ортогональная стрелка", "Стрелка под прямыми углами — линии потоков, общие связи. Двойной щелчок по линии добавляет точку излома.");
        DESCRIPTIONS.put("Ортогональная стрелка (двусторонняя)", "Стрелка под прямыми углами с наконечниками на обоих концах.");
        DESCRIPTIONS.put("Ортогональная пунктирная стрелка", "Пунктирная стрелка под прямыми углами.");
        DESCRIPTIONS.put("Дуга IDEF0", "Дуга IDEF0: вход — слева, управление — сверху, выход — справа, механизм — снизу. Подписи у начала и у конца.");
        DESCRIPTIONS.put("Поток данных DFD", "Поток данных DFD: стрелка, в подписи — какие данные передаются.");
        DESCRIPTIONS.put("Связь предшествования IDEF3", "Связь предшествования IDEF3: сплошная стрелка, работы идут одна за другой.");
        DESCRIPTIONS.put("Непрямая связь IDEF3", "Непрямая связь IDEF3: пунктирная стрелка — точная последовательность работ не определена.");
        DESCRIPTIONS.put("Временная связь IDEF3", "Временная связь IDEF3: точечная линия — работы не могут выполняться одновременно.");
        DESCRIPTIONS.put("Ассоциация UML", "Ассоциация актёра с вариантом использования: линия без наконечника.");
        DESCRIPTIONS.put("Поток управления UML", "Поток управления на диаграмме деятельности; в подписи — условие перехода.");
        DESCRIPTIONS.put("Поток объектов UML", "Поток объектов UML: пунктирная стрелка — передача объекта или данных.");
        DESCRIPTIONS.put("Переход UML", "Переход между состояниями; в подписи — событие [условие] / действие.");
        DESCRIPTIONS.put("Сообщение UML", "Сообщение UML: сплошная стрелка между линиями жизни, название — над стрелкой.");
        DESCRIPTIONS.put("Ответ UML", "Возврат UML: пунктирная стрелка с открытым наконечником.");
        DESCRIPTIONS.put("Коммуникационный путь UML", "Коммуникационный путь UML: линия между узлами развёртывания.");
        DESCRIPTIONS.put("Связь ERD", "Связь сущностей (нотация Чена): линия, у концов подписываются «1», «N», «M».");
        DESCRIPTIONS.put("Воронья лапка 1:N", "Один ко многим, обязательная связь. Начало — со стороны «один».");
        DESCRIPTIONS.put("Воронья лапка 0..N", "Один к нулю или многим. Начало — со стороны «один».");
        DESCRIPTIONS.put("Воронья лапка 1:1", "Один к одному.");
        DESCRIPTIONS.put("Воронья лапка 0..1", "Один к нулю или одному. Начало — со стороны «один».");
        DESCRIPTIONS.put("Воронья лапка N:M", "Многие ко многим.");
        DESCRIPTIONS.put("Воронья лапка 0..N:0..N", "Ноль или много к нулю или многим.");
        DESCRIPTIONS.put("Мультизначный атрибут", "Мультизначный атрибут ERD: двойной овал — атрибут может принимать несколько значений.");
        DESCRIPTIONS.put("Узел объекта", "Узел объекта UML — объект на диаграмме деятельности.");
        DESCRIPTIONS.put("История (H)", "История состояния UML: небольшой кружок с буквой H.");
        DESCRIPTIONS.put("Узел IDEF3 (X)", "Логический перекрёсток IDEF3 «X» — исключающее ИЛИ.");
        DESCRIPTIONS.put("Узел IDEF3 (&)", "Логический перекрёсток IDEF3 «&» — логическое И.");
        DESCRIPTIONS.put("Узел IDEF3 (O)", "Логический перекрёсток IDEF3 «O» — логическое ИЛИ.");
        DESCRIPTIONS.put("Связь включения UML", "Отношение include на диаграмме вариантов использования: пунктирная стрелка.");
        DESCRIPTIONS.put("Связь расширения UML", "Отношение extend на диаграмме вариантов использования: пунктирная стрелка.");
        // BPMN
        DESCRIPTIONS.put("Стартовое событие BPMN", "Стартовое событие BPMN: тонкий кружок — начало процесса.");
        DESCRIPTIONS.put("Конечное событие BPMN", "Конечное событие BPMN: кружок с толстой границей — завершение процесса.");
        DESCRIPTIONS.put("Промежуточное событие BPMN", "Промежуточное событие BPMN: двойной кружок — событие внутри процесса.");
        DESCRIPTIONS.put("Задача BPMN", "Задача BPMN: скруглённый прямоугольник — действие процесса.");
        DESCRIPTIONS.put("Подпроцесс BPMN", "Подпроцесс BPMN: задача со свёрнутым внутренним процессом.");
        DESCRIPTIONS.put("Шлюз (исключ.) BPMN", "Исключающий шлюз BPMN (X): выбирается одна из ветвей.");
        DESCRIPTIONS.put("Шлюз (паралл.) BPMN", "Параллельный шлюз BPMN (+): ветви выполняются одновременно.");
        DESCRIPTIONS.put("Пул BPMN", "Пул BPMN: участник процесса с заголовком-дорожкой.");
        DESCRIPTIONS.put("Дорожка BPMN", "Дорожка BPMN внутри пула: роль или подразделение.");
        DESCRIPTIONS.put("Объект данных BPMN", "Объект данных BPMN: документ с загнутым уголком.");
        DESCRIPTIONS.put("Хранилище данных BPMN", "Хранилище данных BPMN: цилиндр базы данных.");
        DESCRIPTIONS.put("Поток управления BPMN", "Поток управления BPMN: сплошная стрелка между задачами.");
        DESCRIPTIONS.put("Поток сообщений BPMN", "Поток сообщений BPMN: пунктирная стрелка между пулами.");
        DESCRIPTIONS.put("Ассоциация BPMN", "Ассоциация BPMN: пунктирная линия к объекту данных.");
        DESCRIPTIONS.put("Поток данных BPMN", "Поток данных BPMN: пунктирная стрелка к объекту данных.");
        // Петри
        DESCRIPTIONS.put("Позиция", "Позиция сети Петри — условие или место для ресурса.");
        DESCRIPTIONS.put("Позиция с фишкой", "Позиция сети Петри с маркером (фишкой).");
        DESCRIPTIONS.put("Фишка", "Фишка (маркер) сети Петри — ресурс в позиции.");
        DESCRIPTIONS.put("Переход", "Переход сети Петри — событие, срабатывающее при наличии фишек.");
        DESCRIPTIONS.put("Дуга Петри", "Дуга сети Петри: стрелка от позиции к переходу или обратно.");
        // Сеть
        DESCRIPTIONS.put("Сервер", "Сервер вычислительной сети.");
        DESCRIPTIONS.put("Рабочая станция", "Рабочая станция или компьютер пользователя.");
        DESCRIPTIONS.put("Маршрутизатор", "Маршрутизатор сети.");
        DESCRIPTIONS.put("Коммутатор", "Коммутатор (свитч) локальной сети.");
        DESCRIPTIONS.put("Облако сети", "Облако сети — внешняя сеть или Интернет.");
        DESCRIPTIONS.put("База данных", "База данных сети (цилиндр).");
        DESCRIPTIONS.put("Линия сети", "Линия соединения устройств сети.");
        DESCRIPTIONS.put("Поток данных сети", "Направленная передача данных в сети.");
        // Исикава
        DESCRIPTIONS.put("Эффект", "Эффект (следствие) диаграммы Исикавы — анализируемая проблема.");
        DESCRIPTIONS.put("Категория причин", "Категория причин диаграммы Исикавы (люди, методы, машины и т. п.).");
        DESCRIPTIONS.put("Причина", "Причина на диаграмме Исикавы (рыбьей кости).");
        DESCRIPTIONS.put("Кость Исикавы", "Линия «кости» диаграммы Исикавы.");
        DESCRIPTIONS.put("Стрелка Исикавы", "Стрелка причины или следствия диаграммы Исикавы.");
    }

    private NotationShapes() {
    }

    public static boolean isNode(String type) {
        return Arrays.asList(BLOCKS).contains(type);
    }

    public static boolean isLine(String type) {
        return Arrays.asList(LINES).contains(type);
    }

    /** Краткое описание элемента для всплывающей подсказки в палитре. */
    public static String descriptionOf(String type) {
        return DESCRIPTIONS.get(type);
    }

    public static String[] textNames(String type) {
        String[] names = TEXT_NAMES.get(type);
        return names != null ? names : new String[0];
    }

    public static ConnectorStyle connectorStyle(String type) {
        return STYLES.get(type);
    }

    public static Outline outlineOf(String type) {
        return switch (type) {
            case "Актёр" -> Outline.ACTOR;
            case "Вариант использования", "Атрибут", "Start / End" -> Outline.ELLIPSE;
            case "Condition", "Решение", "Связь сущностей", "Шлюз (исключ.) BPMN", "Шлюз (паралл.) BPMN" -> Outline.DIAMOND;
            default -> Outline.RECT;
        };
    }


    /** Точка на внешнем контуре фигуры (в координатах от левого верхнего угла) для якоря (u, v). */
    public static Point2D contourPoint(String type, Point2D anchor, double w, double h) {
        double u = anchor.getX(), v = anchor.getY();
        if ("Актёр".equals(type)) {
            return new Point2D(u * w, v * h * 0.8);
        }
        String kind = contourKind(type);
        if ("RECT".equals(kind)) {
            return new Point2D(u * w, v * h);
        }
        boolean horizontalSide = Math.abs(u - 0.5) >= Math.abs(v - 0.5);
        double along = Math.max(0, Math.min(1, horizontalSide ? v : u));
        boolean positive = horizontalSide ? u >= 0.5 : v >= 0.5;
        double rx = w / 2, ry = h / 2;
        if ("ELLIPSE".equals(kind)) {
            if (horizontalSide) {
                double y = along * h;
                double k = Math.sqrt(Math.max(0, 1 - Math.pow((y - ry) / Math.max(1e-9, ry), 2)));
                return new Point2D(rx + (positive ? 1 : -1) * rx * k, y);
            }
            double x = along * w;
            double k = Math.sqrt(Math.max(0, 1 - Math.pow((x - rx) / Math.max(1e-9, rx), 2)));
            return new Point2D(x, ry + (positive ? 1 : -1) * ry * k);
        }
        if ("DIAMOND".equals(kind)) {
            if (horizontalSide) {
                double y = along * h;
                double x = rx + (positive ? 1 : -1) * rx * (1 - Math.abs(2 * along - 1));
                return new Point2D(x, y);
            }
            double x = along * w;
            double y = ry + (positive ? 1 : -1) * ry * (1 - Math.abs(2 * along - 1));
            return new Point2D(x, y);
        }
        List<Point2D> poly = contourPolygon(kind, w, h);
        if (poly == null || poly.isEmpty()) {
            return new Point2D(u * w, v * h);
        }
        if (horizontalSide) {
            double y = along * h;
            Double best = null;
            int n = poly.size();
            for (int i = 0; i < n; i++) {
                Point2D a = poly.get(i), b = poly.get((i + 1) % n);
                if (Math.abs(a.getY() - b.getY()) < 1e-9) {
                    if (Math.abs(a.getY() - y) < 1e-9) {
                        best = choose(best, a.getX(), positive);
                        best = choose(best, b.getX(), positive);
                    }
                } else if ((a.getY() <= y && b.getY() >= y) || (b.getY() <= y && a.getY() >= y)) {
                    double k = (y - a.getY()) / (b.getY() - a.getY());
                    best = choose(best, a.getX() + k * (b.getX() - a.getX()), positive);
                }
            }
            return best == null ? new Point2D(u * w, v * h) : new Point2D(best, y);
        }
        double x = along * w;
        Double best = null;
        int n = poly.size();
        for (int i = 0; i < n; i++) {
            Point2D a = poly.get(i), b = poly.get((i + 1) % n);
            if (Math.abs(a.getX() - b.getX()) < 1e-9) {
                if (Math.abs(a.getX() - x) < 1e-9) {
                    best = choose(best, a.getY(), positive);
                    best = choose(best, b.getY(), positive);
                }
            } else if ((a.getX() <= x && b.getX() >= x) || (b.getX() <= x && a.getX() >= x)) {
                double k = (x - a.getX()) / (b.getX() - a.getX());
                best = choose(best, a.getY() + k * (b.getY() - a.getY()), positive);
            }
        }
        return best == null ? new Point2D(u * w, v * h) : new Point2D(x, best);
    }

    private static Double choose(Double current, double value, boolean positive) {
        if (current == null) {
            return value;
        }
        return positive ? Math.max(current, value) : Math.min(current, value);
    }

    private static String contourKind(String type) {
        return switch (type) {
            case "Овал", "Круг", "Вариант использования", "Атрибут", "Start / End", "Соединитель",
                    "Начальный узел", "Конечный узел", "Завершение потока",
                    "Стартовое событие BPMN", "Конечное событие BPMN", "Промежуточное событие BPMN", "Позиция",
                    "Позиция с фишкой", "Фишка", "Облако сети", "Маршрутизатор" -> "ELLIPSE";
            case "Condition", "Решение", "Связь сущностей", "Шлюз (исключ.) BPMN", "Шлюз (паралл.) BPMN" -> "DIAMOND";
            case "Скруглённый прямоугольник", "Процесс DFD", "Работа IDEF3", "Референт", "Действие", "Состояние",
                    "Задача BPMN", "Подпроцесс BPMN", "Узел объекта", "Эффект" -> "ROUNDED";
            case "Терминатор" -> "STADIUM";
            case "Данные" -> "PARALLELOGRAM";
            case "Документ" -> "DOCUMENT";
            case "Подготовка" -> "HEXAGON";
            case "Ручной ввод" -> "MANUAL_INPUT";
            case "Дисплей" -> "DISPLAY";
            case "Передача сигнала" -> "PENTAGON";
            case "Приём сигнала" -> "CHEVRON";
            case "Треугольник" -> "TRIANGLE";
            case "Пакет" -> "PACKAGE";
            case "Заметка", "Артефакт", "Объект данных BPMN" -> "FOLDED";
            case "Узел (3D)" -> "CUBE";
            case "Хранилище данных", "База данных" -> "CYLINDER";
            default -> "RECT";
        };
    }

    private static List<Point2D> contourPolygon(String kind, double w, double h) {
        List<Point2D> pts = new ArrayList<>();
        switch (kind) {
            case "ROUNDED" -> roundedPolygon(pts, w, h, Math.min(14, Math.min(w, h) * 0.2));
            case "STADIUM" -> roundedPolygon(pts, w, h, Math.min(w, h) / 2);
            case "DIAMOND" -> {
                pts.add(new Point2D(w / 2, 0));
                pts.add(new Point2D(w, h / 2));
                pts.add(new Point2D(w / 2, h));
                pts.add(new Point2D(0, h / 2));
            }
            case "PARALLELOGRAM" -> {
                double k = Math.min(w * 0.18, h * 0.4);
                pts.add(new Point2D(k, 0));
                pts.add(new Point2D(w, 0));
                pts.add(new Point2D(w - k, h));
                pts.add(new Point2D(0, h));
            }
            case "DOCUMENT" -> {
                double k = h * 0.28, yb = h - k;
                pts.add(new Point2D(0, 0));
                pts.add(new Point2D(w, 0));
                pts.add(new Point2D(w, yb));
                for (int i = 1; i <= 8; i++) {
                    pts.add(quad(w, yb, w * 0.75, h + k * 0.3, w / 2, yb, i / 8.0));
                }
                for (int i = 1; i <= 8; i++) {
                    pts.add(quad(w / 2, yb, w * 0.25, yb - k * 0.8, 0, yb, i / 8.0));
                }
                pts.add(new Point2D(0, 0));
            }
            case "HEXAGON" -> {
                double k = Math.min(w * 0.15, h / 2);
                pts.add(new Point2D(0, h / 2));
                pts.add(new Point2D(k, 0));
                pts.add(new Point2D(w - k, 0));
                pts.add(new Point2D(w, h / 2));
                pts.add(new Point2D(w - k, h));
                pts.add(new Point2D(k, h));
            }
            case "CYLINDER" -> {
                double ry = Math.min(h * 0.12, w * 0.3);
                pts.add(new Point2D(w, ry));
                pts.add(new Point2D(w, h - ry));
                for (int i = 1; i <= 8; i++) {
                    double a = Math.PI * i / 8.0;
                    pts.add(new Point2D(w / 2 + w / 2 * Math.cos(a), h - ry + ry * Math.sin(a)));
                }
                pts.add(new Point2D(0, ry));
                for (int i = 1; i <= 8; i++) {
                    double a = Math.PI + Math.PI * i / 8.0;
                    pts.add(new Point2D(w / 2 + w / 2 * Math.cos(a), ry + ry * Math.sin(a)));
                }
            }
            case "PACKAGE" -> {
                double t = Math.min(22, h * 0.2), tw = w * 0.5;
                pts.add(new Point2D(0, 0));
                pts.add(new Point2D(tw - 6, 0));
                pts.add(new Point2D(tw, t));
                pts.add(new Point2D(w, t));
                pts.add(new Point2D(w, h));
                pts.add(new Point2D(0, h));
            }
            case "FOLDED" -> {
                double c = Math.min(12, w / 4);
                pts.add(new Point2D(0, 0));
                pts.add(new Point2D(w - c, 0));
                pts.add(new Point2D(w, c));
                pts.add(new Point2D(w, h));
                pts.add(new Point2D(0, h));
            }
            case "CUBE" -> {
                double d = Math.min(12, w / 5);
                pts.add(new Point2D(0, 0));
                pts.add(new Point2D(w - d, 0));
                pts.add(new Point2D(w, d));
                pts.add(new Point2D(w, h));
                pts.add(new Point2D(d, h));
                pts.add(new Point2D(d, d));
            }
            case "PENTAGON" -> {
                double k = Math.min(w * 0.3, h / 2);
                pts.add(new Point2D(0, 0));
                pts.add(new Point2D(w - k, 0));
                pts.add(new Point2D(w, h / 2));
                pts.add(new Point2D(w - k, h));
                pts.add(new Point2D(0, h));
            }
            case "CHEVRON" -> {
                double k = Math.min(w * 0.25, h / 2);
                pts.add(new Point2D(0, 0));
                pts.add(new Point2D(w - k, 0));
                pts.add(new Point2D(w, h / 2));
                pts.add(new Point2D(w - k, h));
                pts.add(new Point2D(0, h));
                pts.add(new Point2D(k, h / 2));
            }
            case "MANUAL_INPUT" -> {
                pts.add(new Point2D(0, h * 0.26));
                pts.add(new Point2D(w, 0));
                pts.add(new Point2D(w, h));
                pts.add(new Point2D(0, h));
            }
            case "DISPLAY" -> {
                double a = Math.min(h * 0.5, w * 0.3);
                pts.add(new Point2D(a, 0));
                pts.add(new Point2D(w, 0));
                pts.add(new Point2D(w, h));
                pts.add(new Point2D(a, h));
                for (int i = 1; i <= 8; i++) {
                    pts.add(quad(a, h, -a * 0.5, h, -a * 0.5, h / 2, i / 8.0));
                }
                for (int i = 1; i <= 8; i++) {
                    pts.add(quad(-a * 0.5, h / 2, -a * 0.5, 0, a, 0, i / 8.0));
                }
            }
            case "TRIANGLE" -> {
                pts.add(new Point2D(w / 2, 0));
                pts.add(new Point2D(w, h));
                pts.add(new Point2D(0, h));
            }
            default -> {
                return null;
            }
        }
        return pts;
    }

    private static void roundedPolygon(List<Point2D> pts, double w, double h, double radius) {
        double r = Math.max(0, Math.min(radius, Math.min(w, h) / 2));
        if (r < 1e-6) {
            pts.add(new Point2D(0, 0));
            pts.add(new Point2D(w, 0));
            pts.add(new Point2D(w, h));
            pts.add(new Point2D(0, h));
            return;
        }
        int steps = 8;
        double[][] arcs = {{w - r, r, -90}, {w - r, h - r, 0}, {r, h - r, 90}, {r, r, 180}};
        for (double[] arc : arcs) {
            for (int i = 0; i <= steps; i++) {
                double angle = Math.toRadians(arc[2] + 90.0 * i / steps);
                pts.add(new Point2D(arc[0] + r * Math.cos(angle), arc[1] + r * Math.sin(angle)));
            }
        }
    }

    private static Point2D quad(double x0, double y0, double cx, double cy, double x1, double y1, double t) {
        double s = 1 - t;
        return new Point2D(s * s * x0 + 2 * s * t * cx + t * t * x1,
                s * s * y0 + 2 * s * t * cy + t * t * y1);
    }

    /**
     * Проверяет, что для каждого типа из каталога определены фигуры или стиль: защищает от опечаток в названиях.
     * nodeExists говорит, определены ли фигуры узла (для общих блоков — в ShapesFactory).
     */
    public static void validate(Predicate<String> nodeExists) {
        for (String type : BLOCKS) {
            if (create(type) == null) {
                throw new IllegalStateException("Не определены фигуры для элемента «" + type + "»");
            }
        }
        for (String type : LINES) {
            if (!STYLES.containsKey(type)) {
                throw new IllegalStateException("Не определён стиль связи «" + type + "»");
            }
        }
        List<String> described = new ArrayList<>();
        described.addAll(Arrays.asList(BLOCKS));
        described.addAll(Arrays.asList(LINES));
        for (Category category : CATEGORIES) {
            described.addAll(Arrays.asList(category.nodes));
            described.addAll(Arrays.asList(category.lines));
        }
        for (String type : described) {
            if (descriptionOf(type) == null) {
                throw new IllegalStateException("Нет описания для элемента «" + type + "»");
            }
        }
        for (Category category : CATEGORIES) {
            for (String type : category.nodes) {
                if (!nodeExists.test(type)) {
                    throw new IllegalStateException("В категории «" + category.title + "» неизвестный элемент «" + type + "»");
                }
            }
            for (String type : category.lines) {
                if (!STYLES.containsKey(type)) {
                    throw new IllegalStateException("В категории «" + category.title + "» неизвестная связь «" + type + "»");
                }
            }
        }
    }

    // ------------------------------------------------------------------ координатные точки

    private static EditablePoint2D E(double x, double y) {      // масштабируется по обеим осям
        return new EditablePoint2D(x, y, true, true);
    }

    private static EditablePoint2D EX(double x, double y) {     // масштабируется только x
        return new EditablePoint2D(x, y, true, false);
    }

    private static EditablePoint2D EY(double x, double y) {     // масштабируется только y
        return new EditablePoint2D(x, y, false, true);
    }

    private static EditablePoint2D F(double x, double y) {      // фиксированная
        return new EditablePoint2D(x, y, false, false);
    }

    private static TextShape T(EditablePoint2D pos, EditablePoint2D size, String text) {
        return new TextShape(pos, size, text);
    }

    private static TextShape T(EditablePoint2D pos, EditablePoint2D size, String text, Pos align, double fontDelta,
                               boolean bold, double padding) {
        return new TextShape(pos, size, text, align, fontDelta, bold, padding);
    }

    private static LineShape LN(EditablePoint2D pos, EditablePoint2D size, double width) {
        LineShape line = new LineShape(pos, size);
        line.setStrokeWidth(width);
        return line;
    }

    private static RectangleShape RECT(EditablePoint2D pos, EditablePoint2D size, Color fill) {
        RectangleShape rect = new RectangleShape(pos, size);
        rect.setFill(fill);
        return rect;
    }

    private static RectangleShape RECT(EditablePoint2D pos, EditablePoint2D size, Color fill, double width) {
        RectangleShape rect = RECT(pos, size, fill);
        rect.setStrokeWidth(width);
        return rect;
    }

    private static OvalShape OVAL(EditablePoint2D pos, EditablePoint2D size) {
        return new OvalShape(pos, size);
    }

    /** Элемент с прозрачной областью габарита (реагирует на мышь, но не даёт белого фона вне контура). */
    private static Shape[] block(double w, double h, Shape... parts) {
        ArrayList<Shape> group = new ArrayList<>();
        RectangleShape hit = new RectangleShape(new EditablePoint2D(), new EditablePoint2D(w, h), false);
        hit.setFill(Color.TRANSPARENT);
        group.add(hit);
        group.addAll(Arrays.asList(parts));
        return group.toArray(new Shape[0]);
    }

    /** Элемент с прозрачным фоном (рамки, линии жизни): поле габарита прозрачно и не закрывает то, что за ним. */
    private static Shape[] overlay(double w, double h, Shape... parts) {
        ArrayList<Shape> group = new ArrayList<>();
        RectangleShape hit = new RectangleShape(new EditablePoint2D(), new EditablePoint2D(w, h), false);
        hit.setFill(Color.TRANSPARENT);
        group.add(hit);
        group.addAll(Arrays.asList(parts));
        return group.toArray(new Shape[0]);
    }

    private static PathShape FIG(PathShape.Kind kind, double w, double h) {
        return new PathShape(kind, E(0, 0), E(w, h));
    }

    private static PathShape FRAME(boolean dashed, double w, double h) {
        PathShape frame = new PathShape(PathShape.Kind.RECT, E(0, 0), E(w, h), true, null);
        frame.setStrokeWidth(1.5);
        frame.setDashed(dashed);
        return frame;
    }

    // ------------------------------------------------------------------ составные элементы

    /** Фигуры узла по названию типа; null, если тип не относится к этой группе. */
    public static Shape[] create(String name) {
        switch (name) {
            // ---------- общее
            case "Скруглённый прямоугольник" -> {
                double w = 160, h = 58;
                return block(w, h, FIG(PathShape.Kind.ROUNDED, w, h), T(E(8, 0), E(w - 16, h), "Текст"));
            }
            case "Овал" -> {
                double w = 160, h = 70;
                return block(w, h, OVAL(E(0, 0), E(w, h)), T(E(14, 0), E(w - 28, h), "Овал"));
            }
            case "Круг" -> {
                double w = 80, h = 80;
                return block(w, h, OVAL(E(0, 0), E(w, h)), T(E(12, 0), E(w - 24, h), "Круг"));
            }
            case "Треугольник" -> {
                double w = 110, h = 84;
                return block(w, h, FIG(PathShape.Kind.TRIANGLE, w, h),
                    T(E(w * 0.2, h * 0.42), E(w * 0.6, h * 0.52), "Фигура", Pos.CENTER, -2, false, 0));
            }
            case "Блок с заголовком" -> {
                double w = 260, h = 90, t = 24;
                return new Shape[]{
                    new RectangleShape(E(0, 0), E(w, h)),
                    T(E(0, 0), E(w, t), "Заголовок", Pos.TOP_LEFT, 0, true, 6),
                    LN(E(0, t), EX(w, 0), 1.5),
                    T(E(0, t), E(w, h - t), "Текст", Pos.TOP_LEFT, -1, false, 6)};
            }
            case "Рамка" -> {
                double w = 400, h = 300;
                return new Shape[]{FRAME(false, w, h), T(EX(0, 0), EX(w, 26), "", Pos.TOP_LEFT, 0, true, 6)};
            }
            case "Пунктирная рамка" -> {
                double w = 400, h = 300;
                return new Shape[]{FRAME(true, w, h), T(EX(0, 0), EX(w, 26), "", Pos.TOP_LEFT, 0, true, 6)};
            }
            case "Раздел (горизонтальный)" -> {
                double w = 300, h = 120, t = 22;
                return new Shape[]{FRAME(false, w, h), RECT(F(0, 0), EX(w, t), GRAY, 1.5),
                    T(F(0, 0), EX(w, t), "Название раздела", Pos.CENTER, 0, true, 2)};
            }
            case "Раздел (вертикальный)" -> {
                double w = 120, h = 300, t = 22;
                TextShape title = T(F(0, 0), EY(t, h), "Название раздела", Pos.CENTER, 0, true, 2);
                title.setRotate(90);
                return new Shape[]{FRAME(false, w, h), RECT(F(0, 0), EY(t, h), GRAY, 1.5), title};
            }
            case "Пакет" -> {
                double w = 260, h = 120, t = Math.min(22, h * 0.2), tw = w * 0.5;   // как ярлык в PathShape.Kind.PACKAGE
                return new Shape[]{FIG(PathShape.Kind.PACKAGE, w, h), T(F(0, 0), EX(tw, t), "Пакет", Pos.CENTER, 0, true, 2)};
            }
            case "Заметка" -> {
                double w = 180, h = 70;
                return new Shape[]{FIG(PathShape.Kind.FOLDED, w, h),
                    T(E(4, 4), E(w - 8, h - 8), "Текст заметки", Pos.TOP_LEFT, -1, false, 4)};
            }
            case "Текст (слева)" -> {
                return new Shape[]{T(E(0, 0), E(200, 20), "Текст", Pos.CENTER_LEFT, 0, false, 2)};
            }
            case "Текст (справа)" -> {
                return new Shape[]{T(E(0, 0), E(200, 20), "Текст", Pos.CENTER_RIGHT, 0, false, 2)};
            }
            case "Текст (повёрнутый)" -> {
                TextShape text = T(E(0, 0), E(20, 200), "Текст");
                text.setRotate(90);
                return new Shape[]{text};
            }
            case "Хранилище данных" -> {
                double w = 90, h = 110, r = Math.min(h * 0.12, w * 0.3);
                return block(w, h, FIG(PathShape.Kind.CYLINDER, w, h),
                    T(E(6, r), E(w - 12, h - 2 * r), "Данные", Pos.CENTER, -1, false, 0));
            }

            // ---------- блок-схемы по ГОСТ 19.701-90
            case "Терминатор" -> {
                double w = 140, h = 44;
                return block(w, h, FIG(PathShape.Kind.STADIUM, w, h), T(E(16, 0), E(w - 32, h), "Начало"));
            }
            case "Процесс" -> {
                double w = 160, h = 50;
                return block(w, h, new RectangleShape(E(0, 0), E(w, h)), T(E(6, 0), E(w - 12, h), "Процесс"));
            }
            case "Решение" -> {
                double w = 180, h = 80;
                return block(w, h, new DiamondShape(E(0, 0), E(w, h)), T(E(w * 0.2, 2), E(w * 0.6, h - 4), "Условие?"));
            }
            case "Данные" -> {
                double w = 180, h = 50;
                return block(w, h, FIG(PathShape.Kind.PARALLELOGRAM, w, h), T(E(30, 0), E(w - 60, h), "Данные"));
            }
            case "Документ" -> {
                double w = 170, h = 60;
                return block(w, h, FIG(PathShape.Kind.DOCUMENT, w, h), T(E(6, 0), E(w - 12, h * 0.72), "Документ"));
            }
            case "Подпрограмма" -> {
                double w = 180, h = 50, d = 10;
                return block(w, h, new RectangleShape(E(0, 0), E(w, h)),
                    LN(F(d, 0), EY(0, h), 1.5), LN(EX(w - d, 0), EY(0, h), 1.5),
                    T(E(2 * d + 4, 0), E(w - 2 * d - 8, h), "Подпрограмма"));
            }
            case "Соединитель" -> {
                double w = 30, h = 30;
                return block(w, h, OVAL(E(0, 0), E(w, h)), T(E(0, 0), E(w, h), "А", Pos.CENTER, -2, false, 0));
            }
            case "Подготовка" -> {
                double w = 180, h = 50;
                return block(w, h, FIG(PathShape.Kind.HEXAGON, w, h), T(E(28, 0), E(w - 56, h), "Подготовка"));
            }
            case "Ручной ввод" -> {
                double w = 170, h = 52;
                return block(w, h, FIG(PathShape.Kind.MANUAL_INPUT, w, h),
                    T(E(w * 0.22, 0), E(w * 0.74, h), "Ручной ввод"));
            }
            case "Дисплей" -> {
                double w = 170, h = 50;
                return block(w, h, FIG(PathShape.Kind.DISPLAY, w, h),
                    T(E(w * 0.2, 0), E(w * 0.76, h), "Дисплей"));
            }

            case "Конец линии жизни" -> {
                double w = 26, h = 26;
                return block(w, h,
                    LN(E(0, 0), E(w, h), 1.8),
                    LN(E(0, h), E(w, -h), 1.8));
            }

            // ---------- IDEF0
            case "Работа IDEF0" -> {
                double w = 200, h = 70, cw = 34, ch = 20;
                return block(w, h,
                    new RectangleShape(E(0, 0), E(w, h)),
                    T(E(4, 0), E(w - 8, h - ch), "Название работы"),
                    new RectangleShape(E(w - cw, h - ch), E(cw, ch)),          // ячейка номера в правом нижнем углу
                    T(E(w - cw, h - ch), E(cw, ch), "A0", Pos.CENTER, -2, false, 0));
            }
            case "Точка ветвления" -> {
                RectangleShape square = RECT(E(0, 0), E(10, 10), Color.BLACK, 0);
                square.setStroke(false);
                return new Shape[]{square};
            }

            // ---------- DFD
            case "Процесс DFD" -> {
                double w = 200, h = 70, t = 22;
                return block(w, h,
                    FIG(PathShape.Kind.ROUNDED, w, h),
                    LN(E(0, t), EX(w, 0), 1.5),
                    T(E(0, t), E(w, h - t), "Название процесса"),
                    T(E(0, 0), E(w, t), "1", Pos.CENTER_LEFT, -2, false, 8));
            }
            case "Внешняя сущность" -> {
                double w = 180, h = 60, d = 5;
                return block(w, h,
                    new RectangleShape(E(0, 0), E(w, h)),
                    RECT(E(d, d), E(w - 2 * d, h - 2 * d), Color.WHITE, 1.2),
                    T(E(10, 0), E(w - 20, h), "Внешняя сущность"));
            }
            case "Накопитель данных" -> {
                double w = 220, h = 44, c = 34;
                return block(w, h,
                    LN(F(0, 0), EX(w, 0), 1.5),                                // верхняя линия
                    LN(EY(0, h), EX(w, 0), 1.5),                               // нижняя линия
                    LN(F(0, 0), EY(0, h), 1.5),                                // левая стенка
                    LN(E(c, 0), EY(0, h), 1.5),                                // перегородка идентификатора
                    T(E(c, 0), E(w - c, h), "Название", Pos.CENTER, 0, false, 8),
                    T(E(0, 0), E(c, h), "D1", Pos.CENTER, -2, false, 0));
            }

            // ---------- IDEF3
            case "Работа IDEF3" -> {
                double w = 190, h = 64, cw = 34, ch = 20;
                return block(w, h,
                    FIG(PathShape.Kind.ROUNDED, w, h),
                    T(E(4, 0), E(w - 8, h - ch), "Единица работы"),
                    new RectangleShape(E(0, h - ch), E(cw, ch)),             // ячейка номера в левом нижнем углу
                    T(E(0, h - ch), E(cw, ch), "#1", Pos.CENTER, -2, false, 0));
            }
            case "Узел IDEF3" -> {
                double w = 36, h = 36;
                return new Shape[]{new RectangleShape(E(0, 0), E(w, h)), T(E(0, 0), E(w, h), "J1", Pos.CENTER, 0, true, 0)};
            }
            case "Узел IDEF3 (чёрный)" -> {
                RectangleShape square = RECT(E(0, 0), E(20, 20), Color.BLACK, 0);
                square.setStroke(false);
                return new Shape[]{square};
            }
            case "Референт" -> {
                double w = 160, h = 44;
                return block(w, h,
                    new PathShape(PathShape.Kind.ROUNDED, E(0, 0), E(w, h), true, LIGHT),
                    T(E(8, 0), E(w - 16, h), "Референт"));
            }
            case "Состояние объекта" -> {
                double w = 180, h = 44, t = 10;
                return block(w, h,
                    LN(new EditablePoint2D(t, h / 2, false, true), EX(w - 2 * t, 0), 1.5),
                    LN(new EditablePoint2D(t, h / 2 - 5, false, true), F(0, 10), 1.5),      // засечка слева
                    LN(new EditablePoint2D(w - t, h / 2 - 5, true, true), F(0, 10), 1.5),   // засечка справа
                    T(E(0, 0), E(w, h / 2 - 2), "Объект", Pos.BOTTOM_CENTER, 0, false, 2),
                    T(E(0, h / 2 + 2), E(w, h / 2 - 2), "ID", Pos.TOP_CENTER, -2, false, 2));
            }

            // ---------- UML: варианты использования
            case "Граница (boundary)" -> {
                double w = 92, h = 84;
                return block(w, h,
                    OVAL(E(24, 8), E(40, 38)),
                    LN(E(14, 6), E(0, 42), 1.6),
                    T(E(0, 54), E(w, 24), "Граница", Pos.CENTER, -1, false, 0));
            }
            case "Управление (control)" -> {
                double w = 92, h = 84;
                return block(w, h,
                    OVAL(E(24, 22), E(40, 38)),
                    LN(E(44, 22), E(0, -14), 1.6),
                    LN(E(44, 8), E(-6, 8), 1.6),
                    LN(E(44, 8), E(6, 8), 1.6),
                    T(E(0, 62), E(w, 22), "Управление", Pos.CENTER, -1, false, 0));
            }
            case "Сущность (entity)" -> {
                double w = 92, h = 84;
                return block(w, h,
                    OVAL(E(24, 8), E(40, 38)),
                    LN(E(14, 50), E(60, 0), 1.6),
                    T(E(0, 54), E(w, 24), "Сущность", Pos.CENTER, -1, false, 0));
            }
            case "Актёр" -> {
                double w = 90, h = 100, f = 0.8;
                return overlay(w, h,
                    new ActorShape(E(0, 0), E(w, h * f)),
                    T(E(0, h * f + 2), E(w, h * (1 - f) - 2), "Актёр"));
            }
            case "Вариант использования" -> {
                double w = 200, h = 70;
                return overlay(w, h, OVAL(E(0, 0), E(w, h)), T(E(w * 0.1, 2), E(w * 0.8, h - 4), "Вариант использования"));
            }

            // ---------- UML: деятельность и состояния
            case "Начальный узел" -> {
                return new Shape[]{FIG(PathShape.Kind.DOT, 16, 16)};
            }
            case "Конечный узел" -> {
                return new Shape[]{FIG(PathShape.Kind.BULLSEYE, 20, 20)};
            }
            case "Действие" -> {
                double w = 170, h = 50;
                return block(w, h, FIG(PathShape.Kind.ROUNDED, w, h), T(E(6, 0), E(w - 12, h), "Действие"));
            }
            case "Состояние" -> {
                double w = 150, h = 60;
                return block(w, h, FIG(PathShape.Kind.ROUNDED, w, h), T(E(6, 0), E(w - 12, h), "Состояние"));
            }
            case "Составное состояние" -> {
                double w = 300, h = 150;
                return new Shape[]{FIG(PathShape.Kind.ROUNDED, w, h), T(EX(0, 0), EX(w, 28), "Состояние", Pos.TOP_LEFT, 0, true, 6)};
            }
            case "Синхронизация" -> {
                RectangleShape bar = RECT(E(0, 0), E(140, 10), Color.BLACK, 0);
                bar.setStroke(false);
                return new Shape[]{bar};
            }
            case "Передача сигнала" -> {
                double w = 170, h = 50;
                return block(w, h, FIG(PathShape.Kind.PENTAGON, w, h), T(E(10, 0), E(w - 40, h), "Сигнал"));
            }
            case "Приём сигнала" -> {
                double w = 170, h = 50;
                return block(w, h, FIG(PathShape.Kind.CHEVRON, w, h), T(E(30, 0), E(w - 60, h), "Сигнал"));
            }
            case "Завершение потока" -> {
                return new Shape[]{FIG(PathShape.Kind.CIRCLE_X, 20, 20)};
            }

            // ---------- UML: последовательность
            case "Линия жизни" -> {
                double w = 120, h = 600, t = 30;
                // линия идёт на всю высоту и перекрывается шапкой: при любом размере она заканчивается на нижней границе
                LineShape tail = new LineShape(new EditablePoint2D(w / 2, 0, true, false), EY(0, h), true, false);
                tail.setStrokeWidth(1);
                return overlay(w, h,
                    tail,
                    RECT(F(0, 0), EX(w, t), GRAY),
                    T(F(0, 0), EX(w, t), "Объект", Pos.CENTER, 0, true, 2));
            }
            case "Активация" -> {
                return new Shape[]{new RectangleShape(E(0, 0), E(14, 100))};
            }
            case "Фрагмент" -> {
                double w = 500, h = 300, t = 22, tw = 64;
                PathShape tab = new PathShape(PathShape.Kind.PENTAGON, F(0, 0), F(tw, t), true, GRAY);
                tab.setStrokeWidth(1.5);
                return new Shape[]{FRAME(false, w, h), tab,
                    T(F(0, 0), F(tw * 0.72, t), "loop", Pos.CENTER, -1, true, 0),
                    T(EX(tw + 6, 0), EX(w - tw - 6, t), "[условие]", Pos.CENTER_LEFT, -1, false, 0)};
            }
            case "Самовызов" -> {
                double w = 84, h = 44;
                return overlay(w, h, FIG(PathShape.Kind.SELF_MESSAGE, w, h),
                    T(EX(w + 6, 0), new EditablePoint2D(220, h, false, true), "Сообщение", Pos.CENTER_LEFT, 0, false, 2));
            }

            // ---------- UML: компоненты и развёртывание
            case "Компонент" -> {
                double w = 220, h = 60;
                return block(w, h,
                    new RectangleShape(E(0, 0), E(w, h)),
                    RECT(EX(w - 38, 8), F(16, 12), Color.WHITE, 1.2),        // значок компонента в правом верхнем углу
                    RECT(EX(w - 19, 10), F(6, 3), Color.WHITE, 1.2),
                    RECT(EX(w - 19, 15), F(6, 3), Color.WHITE, 1.2),
                    T(E(4, 0), E(w - 44, h), "Компонент"));
            }
            case "Предоставляемый интерфейс" -> {
                return new Shape[]{FIG(PathShape.Kind.LOLLIPOP, 40, 20)};
            }
            case "Требуемый интерфейс" -> {
                return new Shape[]{FIG(PathShape.Kind.SOCKET, 40, 20)};
            }
            case "Узел" -> {
                double w = 220, h = 110;
                return block(w, h,
                    new RectangleShape(E(0, 0), E(w, h)),
                    T(E(0, 0), E(w, 20), "«device»", Pos.TOP_LEFT, -1, false, 6),
                    T(E(0, 20), E(w, 22), "Имя", Pos.CENTER, 1, true, 0),
                    T(E(0, 42), E(w, h - 42), "Содержимое", Pos.TOP_LEFT, -1, false, 6));
            }
            case "Узел (3D)" -> {
                double w = 200, h = 100, d = 12;
                return new Shape[]{FIG(PathShape.Kind.CUBE, w, h),
                    T(E(d, d), E(w - d, 20), "«device»", Pos.CENTER, -1, false, 0),
                    T(E(d, d + 20), E(w - d, h - d - 20), "Имя", Pos.CENTER, 0, true, 0)};
            }
            case "Артефакт" -> {
                double w = 170, h = 60;
                return new Shape[]{FIG(PathShape.Kind.FOLDED, w, h),
                    T(E(0, 0), E(w - 10, 24), "Имя", Pos.CENTER, 0, true, 0),
                    T(E(0, 24), E(w - 10, h - 24), "Описание", Pos.CENTER, -2, false, 0)};
            }

            // ---------- ERD
            case "Сущность" -> {
                double w = 160, h = 60;
                return block(w, h, new RectangleShape(E(0, 0), E(w, h)),
                    T(E(4, 0), E(w - 8, h), "Сущность", Pos.CENTER, 0, true, 0));
            }
            case "Связь сущностей" -> {
                double w = 140, h = 60;
                return block(w, h, new DiamondShape(E(0, 0), E(w, h)), T(E(w * 0.25, 0), E(w * 0.5, h), "связь"));
            }
            case "Атрибут" -> {
                double w = 120, h = 50;
                return overlay(w, h, OVAL(E(0, 0), E(w, h)), T(E(w * 0.1, 2), E(w * 0.8, h - 4), "атрибут", Pos.CENTER, -1, false, 0));
            }
            case "Слабая сущность" -> {
                double w = 180, h = 60, d = 5;
                return block(w, h,
                    new RectangleShape(E(0, 0), E(w, h)),
                    RECT(E(d, d), E(w - 2 * d, h - 2 * d), Color.WHITE, 1.2),
                    T(E(12, 0), E(w - 24, h), "Слабая сущность"));
            }
            case "Сущность с атрибутами" -> {
                double w = 220, h = 112, t = 22;
                return block(w, h,
                    new RectangleShape(E(0, 0), E(w, h)),
                    RECT(E(0, 0), E(w, t), GRAY),
                    T(E(0, 0), E(w, t), "Сущность", Pos.CENTER, -1, true, 0),
                    T(E(0, t), E(w, h - t), "атрибуты", Pos.TOP_LEFT, -2, false, 6));
            }
            // ---------- дополнения UML, ERD, IDEF3
            case "Узел объекта" -> {
                double w = 160, h = 50;
                return block(w, h, FIG(PathShape.Kind.ROUNDED, w, h), T(E(6, 0), E(w - 12, h), "Объект"));
            }
            case "История (H)" -> {
                double w = 36, h = 36;
                return overlay(w, h, OVAL(E(0, 0), E(w, h)), T(E(0, 0), E(w, h), "H", Pos.CENTER, 0, true, 0));
            }
            case "Мультизначный атрибут" -> {
                double w = 140, h = 54;
                return block(w, h, OVAL(E(0, 0), E(w, h)), OVAL(E(5, 4), E(w - 10, h - 8)),
                    T(E(w * 0.1, 2), E(w * 0.8, h - 4), "атрибут", Pos.CENTER, -1, false, 0));
            }
            case "Узел IDEF3 (X)" -> {
                double w = 36, h = 36;
                return new Shape[]{new RectangleShape(E(0, 0), E(w, h)), T(E(0, 0), E(w, h), "X", Pos.CENTER, 0, true, 0)};
            }
            case "Узел IDEF3 (&)" -> {
                double w = 36, h = 36;
                return new Shape[]{new RectangleShape(E(0, 0), E(w, h)), T(E(0, 0), E(w, h), "&", Pos.CENTER, 0, true, 0)};
            }
            case "Узел IDEF3 (O)" -> {
                double w = 36, h = 36;
                return new Shape[]{new RectangleShape(E(0, 0), E(w, h)), T(E(0, 0), E(w, h), "O", Pos.CENTER, 0, true, 0)};
            }

            // ---------- BPMN
            case "Стартовое событие BPMN" -> {
                double w = 54, h = 54;
                return block(w, h, OVAL(E(0, 0), E(w, h)),
                    T(E(4, 0), E(w - 8, h), "Старт", Pos.CENTER, -3, false, 0));
            }
            case "Конечное событие BPMN" -> {
                double w = 54, h = 54;
                OvalShape oval = OVAL(E(0, 0), E(w, h));
                oval.setStrokeWidth(3.0);
                return block(w, h, oval, T(E(4, 0), E(w - 8, h), "Конец", Pos.CENTER, -3, false, 0));
            }
            case "Промежуточное событие BPMN" -> {
                double w = 58, h = 58;
                return block(w, h, OVAL(E(0, 0), E(w, h)), OVAL(E(4, 4), E(w - 8, h - 8)),
                    T(E(6, 0), E(w - 12, h), "Событие", Pos.CENTER, -4, false, 0));
            }
            case "Задача BPMN" -> {
                double w = 170, h = 60;
                return block(w, h, FIG(PathShape.Kind.ROUNDED, w, h), T(E(6, 0), E(w - 12, h), "Задача"));
            }
            case "Подпроцесс BPMN" -> {
                double w = 180, h = 64;
                return block(w, h, FIG(PathShape.Kind.ROUNDED, w, h), T(E(6, 0), E(w - 12, h), "Подпроцесс"));
            }
            case "Шлюз (исключ.) BPMN" -> {
                double w = 70, h = 70;
                return block(w, h, new DiamondShape(E(0, 0), E(w, h)), T(E(0, 0), E(w, h), "X", Pos.CENTER, 1, true, 0));
            }
            case "Шлюз (паралл.) BPMN" -> {
                double w = 70, h = 70;
                return block(w, h, new DiamondShape(E(0, 0), E(w, h)), T(E(0, 0), E(w, h), "+", Pos.CENTER, 1, true, 0));
            }
            case "Пул BPMN" -> {
                double w = 380, h = 160, t = 34;
                TextShape head = T(F(0, 0), EY(t, h), "Пул", Pos.CENTER, 0, true, 2);
                head.setRotate(90);
                return block(w, h,
                    new RectangleShape(E(0, 0), E(w, h)),
                    LN(F(t, 0), EY(0, h), 1.5),
                    head,
                    T(E(t, 0), E(w - t, h), "Дорожка процесса", Pos.TOP_LEFT, -1, false, 8));
            }
            case "Дорожка BPMN" -> {
                double w = 360, h = 90;
                return block(w, h, new RectangleShape(E(0, 0), E(w, h)), T(E(8, 0), E(w - 16, h), "Дорожка", Pos.TOP_LEFT, -1, false, 4));
            }
            case "Объект данных BPMN" -> {
                double w = 140, h = 70;
                return new Shape[]{FIG(PathShape.Kind.FOLDED, w, h),
                    T(E(4, 4), E(w - 8, h - 8), "Данные", Pos.CENTER, -1, false, 2)};
            }
            case "Хранилище данных BPMN" -> {
                double w = 90, h = 100, r = Math.min(h * 0.12, w * 0.3);
                return block(w, h, FIG(PathShape.Kind.CYLINDER, w, h),
                    T(E(8, r), E(w - 16, h - 2 * r), "БД", Pos.CENTER, 0, false, 0));
            }

            // ---------- сети Петри
            case "Позиция" -> {
                double w = 68, h = 68;
                return block(w, h, OVAL(E(0, 0), E(w, h)), T(E(10, 0), E(w - 20, h), "P1", Pos.CENTER, -1, false, 0));
            }
            case "Позиция с фишкой" -> {
                double w = 70, h = 70;
                return block(w, h, OVAL(E(0, 0), E(w, h)),
                    new PathShape(PathShape.Kind.DOT, E(25, 32), E(20, 20)),
                    T(E(10, 4), E(w - 20, 22), "P1", Pos.CENTER, -3, false, 0));
            }
            case "Фишка" -> {
                return new Shape[]{FIG(PathShape.Kind.DOT, 22, 22)};
            }
            case "Переход" -> {
                double w = 110, h = 16;
                return new Shape[]{new RectangleShape(E(0, 0), E(w, h))};
            }

            // ---------- схема сети
            case "Сервер" -> {
                double w = 110, h = 130;
                return block(w, h, new RectangleShape(E(0, 0), E(w, h)),
                    T(E(6, 0), E(w - 12, h), "Сервер", Pos.CENTER, -1, false, 2));
            }
            case "Рабочая станция" -> {
                double w = 160, h = 86;
                return block(w, h, new RectangleShape(E(0, 0), E(w, h)),
                    T(E(6, 0), E(w - 12, h), "Рабочая станция", Pos.CENTER, -1, false, 2));
            }
            case "Маршрутизатор" -> {
                double w = 130, h = 70;
                return block(w, h, OVAL(E(0, 0), E(w, h)),
                    T(E(8, 0), E(w - 16, h), "Маршрутизатор", Pos.CENTER, -3, false, 0));
            }
            case "Коммутатор" -> {
                double w = 150, h = 54;
                return block(w, h, new RectangleShape(E(0, 0), E(w, h)),
                    T(E(4, 0), E(w - 8, h), "Коммутатор", Pos.CENTER, -1, false, 0));
            }
            case "Облако сети" -> {
                double w = 170, h = 90;
                return block(w, h, OVAL(E(0, 0), E(w, h)),
                    T(E(14, 0), E(w - 28, h), "Облако", Pos.CENTER, 0, false, 0));
            }
            case "База данных" -> {
                double w = 100, h = 110, r = Math.min(h * 0.12, w * 0.3);
                return block(w, h, FIG(PathShape.Kind.CYLINDER, w, h),
                    T(E(8, r), E(w - 16, h - 2 * r), "БД", Pos.CENTER, -1, false, 0));
            }

            // ---------- диаграмма Исикавы
            case "Эффект" -> {
                double w = 210, h = 60;
                return block(w, h, FIG(PathShape.Kind.ROUNDED, w, h),
                    T(E(6, 0), E(w - 12, h), "Эффект", Pos.CENTER, 0, true, 0));
            }
            case "Категория причин" -> {
                double w = 160, h = 52;
                return block(w, h, new RectangleShape(E(0, 0), E(w, h)),
                    T(E(4, 0), E(w - 8, h), "Категория", Pos.CENTER, -1, true, 0));
            }
            case "Причина" -> {
                return new Shape[]{T(E(0, 0), E(180, 22), "Причина", Pos.TOP_LEFT, 0, false, 2)};
            }
        }
        return null;
    }
}
