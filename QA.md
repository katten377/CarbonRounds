# Проверки Carbon Rounds 1.0.0

## Android

Сборка 1.0.0 для Android 9+ имеет versionCode 22 и packageName `app.carbon.rounds`. Код приложения и интерфейс проверенной Android-базы сохранены; для единой версии изменены versionName/versionCode и строки User-Agent. Подпись совместима с предыдущей Android-сборкой.

- JavaScript: 17 проверок сессии, языка и выбора акцента.
- Вёрстка встроенного браузера: 150 проверок (пять акцентов, светлая/тёмная темы, адаптивность).
- PlanTest и PaletteTest: планировщик, 10 комбинаций палитры, контраст, проверка акцента по умолчанию.
- Robolectric на API 32/36: **65 из 65**, без падений. Проверены сценарии расписания, таймер, темы, уведомления, адаптивная иконка и доступность.
- Java, D8, zipalign, aapt и APK Signature Scheme v3: сборка и проверка успешны.

Точный [Android verification record](docs/verification-android-1.0.0.json) содержит хеши и результаты проверок. Этот раздел описывает автоматические проверки и подписанный артефакт; проверка установки финального APK на физическое Android-устройство выполняется отдельно. Отображение системных уведомлений, HyperIsland, доставка при выключенном экране и фоновые ограничения зависят от Android/HyperOS и настроек устройства.

### Повторение части проверок

В корне проекта при наличии JDK и Node.js:

```powershell
node tests/account.cjs
node tests/remember.cjs
javac -encoding UTF-8 -d out src/Plan.java tests/PlanTest.java src/CarbonPalette.java tests/PaletteTest.java
java -ea -cp out app.carbon.rounds.PlanTest
java -ea -cp out app.carbon.rounds.PaletteTest
./tests/form.ps1
```

Для AppTest, RenderTest, SyncScheduleTest и NotificationContentTest нужны JUnit 4.13.2 и Robolectric 4.16.1 с API 32 и 36. В тестовый classpath необходимо добавить ресурсы приложения и файл `com/android/tools/test_config.properties` с полями `android_merged_manifest`, `android_resource_apk`, `android_custom_package=app.carbon.rounds`. Ресурсы предварительно компилируются AAPT2. Тесты используют синтетические данные и локальное хранилище, без внешней сети.

### Подписанный APK

```powershell
apksigner verify --verbose --print-certs CarbonRounds-1.0.0.apk
```

SHA-256 сертификата подписи (совпадает с предыдущей проверенной Android-сборкой):

```
cc25a4c0b28e54c3dce06fb74baba7e1cd48795b87fcff2aee393c20b5739560
```

SHA-256 APK 1.0.0:

```
6b2850fded8f80b6f488eb9761af8a7ca8d40b4448c6e74f178b16aec23fb9dc
```

## iPhone (iOS 17+)

- Реальная Release-сборка, iPhone 16 Simulator, iOS 18.5, Xcode 16.4: **29 из 29** тестов (25 core, 4 UI); ни одного падения или пропуска. Проверены расписание, API mock transport, локальные данные, планировщик уведомлений, пропуск/возврат, тема, валидация интервалов и доступность при крупном шрифте. Получено десять реальных скриншотов симулятора.
- Отдельная реальная Release-сборка device SDK: iPhoneOS 18.5, Mach-O arm64, platform IOS, min iOS 17.0, device family iPhone-only, версия 1.0.0, build 1. Проверены бинарный формат, privacy manifest и отсутствие Debug-фикстуры в Release. Верифицировано отсутствие кода подписи и provisioning profile.
- [Simulator CI](https://github.com/katten377/CarbonRounds/actions/runs/52517926599) · [Device build CI](https://github.com/katten377/CarbonRounds/actions/runs/52520675042).
- [Simulator verification record](docs/verification-ios-1.0.0.json) · [Device verification record](docs/verification-iphoneos-unsigned-1.0.0.json).

**Unsigned iPhoneOS arm64 .app.zip — не IPA и не готовый установщик.** Для установки на физический iPhone необходима легитимная подпись и provisioning; ни установка, ни доставка уведомлений на физическом iPhone, ни публикация App Store/TestFlight не проверялись. Simulator archive также не предназначен для физического устройства.

SHA-256 simulator ZIP:

```
ba2d04472cdb32074fec471e6eb79a73b4257075f268b60b193ba453bc9b859c
```

SHA-256 unsigned iPhoneOS arm64 app ZIP:

```
968a2ce6a607aa7950cea2700e7f53e00fea38eda7f0633969e39b1bfd23f9df
```

Инструкции [по сборке iPhone](ios/README.md).


## Кандидат 1.0.1: локальная проверка (29 декабря 2026)

Отдельная ветка исправлений, не релиз. Свежий прогон на Windows:
- Robolectric API 32/36: **81 из 81** (16 дополнительных регрессионных проверок).
- JavaScript: 17 из 17. Вёрстка: 150 из 150. PlanTest и десять комбинаций цветовой схемы: PASS.
- APK 1.0.1, versionCode 23: aapt2, javac, D8, zipalign и проверка подписи v3 прошли. Использован отдельный тестовый ключ; этот APK не является совместимым обновлением опубликованного релиза.
- Новый Android CI проверяет сборку, Java core, JavaScript и вёрстку; полный Robolectric-прогон пока выполняется локально.
- iOS 1.0.1: [51/51 тест на каждой из двух версий Xcode](https://github.com/katten377/CarbonRounds/actions/runs/52607678552); [обе unsigned arm64 device-сборки](https://github.com/katten377/CarbonRounds/actions/runs/52607678643) прошли проверку комплектности WidgetKit. Физический iPhone не проверен.

Проверки на физических Android/iPhone, включая HyperIsland, ActivityKit, доставку при блокировке и системные разрешения, остаются отдельным этапом.

## 30 декабря: проблема цвета решённых задач

- Тёмная тема: все решённые строки имеют одинаковый зелёный оттенок; нейтральная зебра, красные строки и hover сохранены. Светлая тема сохранила исходную окраску строк. Исправлена читаемость чёрного текста, ссылок и зелёных объявлений во встроенном браузере.
- Регрессия воспроизведена до исправления и устранена после него. Штатный form-тест: 1142 DOM-проверки для двух тем, пяти акцентов, разных ширин и разделов. JavaScript: 17/17.
- Оформление встроенного браузера относится к Android; на iPhone регистрация открывается во внешнем браузере. После дополнительного аудита iOS обновлены проверка ответа API, настройки Live Activity и планировщик напоминаний; старые результаты ca54a42 относятся к предыдущему кандидату. Финальные проверки для соответствующего коммита публикуются в GitHub Actions.

- Финальный локальный прогон: Robolectric 108/108 (API 32 и 36), DOM 1142, JavaScript 17/17, PlanTest, 10 палитр. Проверены очистка сессии, последний WebView и сохранение отложенной проверки аккаунта.
- Релизный APK 1.0.1 (versionCode 23): SHA-256 6a124bfa5998d550fa1683712a0e339f6ccd20f7b0b6c746cdc0018d3a0e34f9. apksigner v3 и zipalign прошли; SHA-256 сертификата cc25a4c0b28e54c3dce06fb74baba7e1cd48795b87fcff2aee393c20b5739560 совпадает с публичным APK 1.0.0 (versionCode 22). Обновление совместимо по подписи и метаданным; установка на физическом устройстве не проверена.

- Дополнительная проверка iOS на Xcode 16.4 для 40f8c09 выявила потерю утренней сводки в зоне Australia/Lord_Howe при переходе на 30 минут. Исправлено разрешение локального времени с учётом фактических смещений; добавлена проверка выбора первого момента при получасовом повторе времени. Точные результаты повторного CI доступны в GitHub Actions. Android и APK не изменены.
