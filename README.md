# RFID Cloner Android

Android-приложение для клонирования RFID-карт через модуль 7941W по USB OTG.

Работает на Huawei MatePad (и других Android-планшетах с USB OTG) без Google Services.

![Supported](https://img.shields.io/badge/13.56_MHz-MIFARE%2FNTAG-blue) ![Supported](https://img.shields.io/badge/125_kHz-EM4100%2FT5577-green)

## Возможности

- **3 вкладки**: DETECT / READ / WRITE
- **DETECT** — определение типа карты и чтение UID
  - 13,56 МГц: MIFARE Classic 1K/4K, Mini, Ultralight, NTAG, DESFire
  - 125 кГц: EM4100 (домофонные «капли»)
- **READ** — полный дамп всех 16 секторов MIFARE Classic 1K
- **WRITE** — клонирование:
  - UID → CUID-карта (13,56 МГц)
  - Полный дамп → CUID-карта (MIFARE Classic 1K)
  - EM4100 ID → T5577-карта (125 кГц)

## Оборудование

| Компонент | Описание | Цена |
|-----------|----------|------|
| 7941W модуль | Dual-frequency RFID reader/writer 13,56 МГц + 125 кГц | ~$5-7 |
| USB OTG переходник | USB-C → USB-A (OTG, не просто кабель!) | ~$1 |
| CUID-карты | Пустые MIFARE Classic 1K с перезаписываемым UID | ~$0.5/шт |
| T5577-карты | Пустые 125 кГц перезаписываемые карты | ~$0.3/шт |

## Схема подключения

```
Huawei MatePad (USB-C)
  │
  └── OTG-переходник (USB-C → USB-A)
        │
        └── 7941W модуль (USB-A plug)
              │
              ├── 13,56 МГц антенна (MIFARE / NTAG)
              └── 125 кГц антенна (EM4100 / T5577)
```

## Протокол 7941W (UART)

Модуль 7941W общается по UART через USB-Serial мост (CH340/CP2102/FT232):

```
Отправка:   AB BA [ADDR] [CMD] [LEN] [DATA...] [XOR]
Ответ:      CD DC [ADDR] [CMD] [LEN] [DATA...] [XOR]

ADDR:     0x00 (по умолчанию)
CMD:
  0x10 — Чтение UID (13,56 МГц, MIFARE/NTAG)
  0x11 — Запись UID (13,56 МГц, 4 байта, CUID)
  0x12 — Чтение указанного сектора
  0x13 — Запись указанного сектора
  0x14 — Изменение пароля (Key A/B)
  0x15 — Чтение ID (125 кГц, EM4100)
  0x16 — Запись на T5577 (125 кГц)
  0x17 — Чтение всех секторов (MIFARE Classic 1K)

Ответ:
  CMD | 0x80 = 0x81 → Успех
  CMD | 0x80 = 0x80 → Ошибка
```

## Сборка APK

### Способ 1: Android Studio (рекомендуется)

1. Установить [Android Studio](https://developer.android.com/studio)
2. Открыть проект в Android Studio
3. Build → Build Bundle(s) / APK(s) → Build APK(s)
4. APK будет в `app/build/outputs/apk/debug/app-debug.apk`

### Способ 2: Command line (без Android Studio)

```bash
# Установить Android SDK command-line tools
# https://developer.android.com/studio#command-tools

# Создать local.properties
echo "sdk.dir=/path/to/android/sdk" > local.properties

# Собрать
./gradlew assembleDebug

# APK будет в app/build/outputs/apk/debug/
```

### Способ 3: GitHub Actions (CI/CD)

APK собирается автоматически при push. Скачай из Actions → latest build.

## Установка на Huawei (без Google Services)

1. Скачай `app-debug.apk` из Releases или собери сам
2. Перенеси на планшет (USB/SD/BT)
3. Открой файловый менеджер → установи APK
4. Разреши «Установка из неизвестных источников»

## Использование

### 1. Подключение
- Подключи 7941W через OTG-переходник к планшету
- Приложение автоматически определит модуль
- Разреши доступ к USB-устройству (стандартный диалог Android)

### 2. Определение типа (DETECT)
- Перейди на вкладку **DETECT**
- Нажми **13.56 MHz** или **125 kHz**
- Поднеси карту к антенне 7941W
- На экране появится тип карты и UID

### 3. Чтение дампа (READ)
- Убедись что DETECT показывает MIFARE Classic 1K
- Перейди на вкладку **READ**
- Нажми **Read All Sectors**
- Подожди ~3 секунды
- Дамп отобразится в hex-формате

### 4. Клонирование (WRITE)

**MIFARE Classic (Цифрал):**
1. В DETECT → прочитай оригинальный ключ (13.56 MHz)
2. В WRITE → нажми «Write UID to CUID» или «Write Full Dump»
3. Поднеси пустую CUID-карту к 7941W
4. Готово!

**EM4100 (капля):**
1. В DETECT → прочитай оригинальную каплю (125 kHz)
2. В WRITE → нажми «Clone EM4100 → T5577»
3. Поднеси пустую T5577-карту к 7941W
4. Готово!

## Структура проекта

```
rfid-cloner-android/
├── app/src/main/java/com/sakurka/rfidcloner/
│   ├── MainActivity.kt          — Главная активность, USB Host
│   ├── UsbHelper.kt            — Поиск и подключение 7941W
│   ├── UsbSerialDriver7941W.kt — USB Serial + 7941W протокол
│   ├── DetectFragment.kt       — Вкладка DETECT
│   ├── ReadFragment.kt         — Вкладка READ
│   └── WriteFragment.kt        — Вкладка WRITE
├── app/src/main/res/
│   ├── layout/                 — XML разметки
│   ├── values/                 — Строки, стили
│   └── xml/device_filter.xml   — USB VID/PID фильтр
├── build.gradle.kts            — Конфигурация сборки
└── README.md
```

## Совместимость

| Устройство | USB OTG | Статус |
|------------|---------|--------|
| Huawei MatePad (Kirin 810) | ✅ | Тестировано |
| Huawei MatePad Pro | ✅ | Ожидается |
| Samsung Galaxy Tab | ✅ | Ожидается |
| Xiaomi Pad | ✅ | Ожидается |
| Любой Android 5.0+ с USB OTG | ✅ | Должно работать |

## Ограничения

- Требуется USB OTG (Host mode) — проверяется автоматом
- 7941W с нестандартным USB-Serial мостом может не определиться (редко)
- MIFARE 4K: 7941W читает только первые 16 секторов (как 1K)
- CUID-карты разных производителей (GEN1/GEN2) могут требовать спецкоманды для Block 0
- DESFire: только чтение UID, полная криптозащита

## Лицензия

MIT
