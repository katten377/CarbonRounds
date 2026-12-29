# Проверка Carbon Rounds 1.6.5

## На физическом устройстве

Проверены установка поверх предыдущей версии, запуск, расписание, тестовый отсчёт Test Round, свёрнутый HyperIsland, раскрытое уведомление и исчезновение уведомления после окончания теста. [Снимки интерфейса и уведомления](docs/notification.png) сделаны в разные моменты.

## Автоматические проверки

Прошли PlanTest, проверки JavaScript и 42 теста JUnit с Robolectric. Макеты проверены при ширине 320, 360, 392, 412 и 480 dp с обеими темами, длинными названиями и масштабом шрифта до 150%. Для всех 1801 значений от 30:00 до 00:00 проверены ширина и значение цифр.

Быстрые проверки из корня проекта с JDK и Node.js

```powershell
node tests/account.cjs
node tests/remember.cjs
javac -encoding UTF-8 -d out src/Plan.java tests/PlanTest.java
java -ea -cp out app.carbon.rounds.PlanTest
```

Для AppTest и RenderTest нужны JUnit 4.13.2 и Robolectric 4.16.1 с API 32 и 36. В тестовый classpath добавьте классы приложения и com/android/tools/test_config.properties с путями android_merged_manifest и android_resource_apk, а также android_custom_package=app.carbon.rounds. Рабочая папка — корень репозитория. Тестовые даты подставляются при запуске. Для проверки формы в Edge используйте `./tests/form.ps1`. Макет перехватывает отправку.

## Что стоит проверить на своём устройстве

- Разрешения на уведомления и точные сигналы, режим экономии энергии и доставку при погашенном экране.
- Первое напоминание после перезагрузки и смены часового пояса.
- Вход в WebView и обновление статуса участия. Реальную регистрацию при выпуске версии не отправляли.

Подпись APK можно проверить командой `apksigner verify --verbose --print-certs CarbonRounds-1.6.5.apk`.

SHA-256 сертификата подписи

```
cc25a4c0b28e54c3dce06fb74baba7e1cd48795b87fcff2aee393c20b5739560
```
