# Проверка Carbon Rounds 1.6.6

## Физическое устройство

Подписанное обновление установлено поверх предыдущей версии 1.6.5 без удаления данных. Проверены версия 1.6.6 (21), холодный запуск, реальное расписание, тёмная тема и обратный отсчёт. Поведение системных уведомлений зависит от настроек Android и HyperOS. Внешний вид системного HyperIsland, доставка уведомлений при выключенном экране и фоновые ограничения требуют проверки на каждом устройстве.

## Автоматические проверки

- JavaScript: 17 проверок сессии, форм и выбора аккаунта.
- Вёрстка встроенного браузера: 150 проверок (пять акцентов, светлая/тёмная темы, адаптивность).
- PlanTest и PaletteTest: планировщик, 10 комбинаций палитры, контраст, безопасный акцент по умолчанию.
- Robolectric на API 32/36: 61 тест в репозитории и ещё 4 независимые проверки ресурсов и тем (65 из 65). Проверены 100 вариантов макета, шрифт до 150%, adaptive icon и монохромная маска, ширина таймера, обновление расписания и текста активных уведомлений при смене часового пояса и названия тура.
- Ресурсы, Java, D8, zipalign и APK Signature Scheme v3: сборка и проверка успешны.

## Локальный запуск проверок

В корне проекта при наличии JDK и Node.js:

```powershell
node tests/account.cjs
node tests/remember.cjs
javac -encoding UTF-8 -d out src/Plan.java tests/PlanTest.java src/CarbonPalette.java tests/PaletteTest.java
java -ea -cp out app.carbon.rounds.PlanTest
java -ea -cp out app.carbon.rounds.PaletteTest
./tests/form.ps1
```

Для AppTest, RenderTest, SyncScheduleTest и NotificationContentTest нужны JUnit 4.13.2 и Robolectric 4.16.1 с API 32 и 36. В тестовый classpath необходимо включить классы приложения и файл com/android/tools/test_config.properties с путями android_merged_manifest и android_resource_apk, а также android_custom_package=app.carbon.rounds. Ресурсы должны быть скомпилированы AAPT2. Тесты используют синтетические данные и локальные страницы, не внешний аккаунт.

## Проверка подписи APK

```powershell
apksigner verify --verbose --print-certs CarbonRounds-1.6.6.apk
```

SHA-256 сертификата совместим с 1.6.5:

```
cc25a4c0b28e54c3dce06fb74baba7e1cd48795b87fcff2aee393c20b5739560
```

SHA-256 опубликованного APK:

```
E9CF995B07CEAF43BA95386F5591864FC06FE18A57B3738D2CB6B51198CC6A53
```
