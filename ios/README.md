# CarbonRounds for iPhone

A SwiftUI application for iOS 17 and later. It is developed alongside the
Android edition, using the exact semantic Carbon palette and the same original
three amber bars on graphite. The app contains two screens:
upcoming rounds and settings, with a fixed-width countdown, date grouping,
skip/restore, dark/light/system themes, five accents, notification intervals,
and an optional daily summary (default 10:00 local time).

The source consumes the public Codeforces contest list without account
credentials. Registration is a user-initiated link to the official website
in the iPhone's default browser. CarbonRounds does not pretend to know the
user's registered status or perform automatic registration.

## Notifications and limits

- iOS local notifications are scheduled in advance for known, non-skipped
  contests. Defaults: 30 and 10 minutes before start. Settings, activation,
  refresh and significant clock/timezone changes reconcile the schedule.
- The system controls banners, lock-screen presentation, Focus, Scheduled
  Summary and authorization; CarbonRounds does not override them.
- No continuously running service, APNs relay, calendar access, exact
  background polling, or fake Dynamic Island UI. The app fetches
  updates when open; already scheduled local requests can be delivered by iOS
  while the app is closed, but rescheduling after changes on Codeforces
  requires opening it. Keep this limitation visible in release notes.
- Test notification uses the real local notification system in normal use.
  The simulator UI automation fixture deliberately makes no notification
  permission request and does not send notifications.
- Only a compact local cache, preferences, and bounded observed-delivery
  identifiers are stored. No account data, analytics, or advertising SDKs.

## Build and verification

On macOS with current stable Xcode and XcodeGen 2.44.0:

```sh
cd ios
xcodegen generate --spec project.yml
xcodebuild -project CarbonRounds.xcodeproj -list
xcrun simctl list devices available
xcodebuild -project CarbonRounds.xcodeproj -scheme CarbonRounds \
  -destination 'platform=iOS Simulator,id=SIMULATOR_UUID' \
  CODE_SIGNING_ALLOWED=NO -parallel-testing-enabled NO test
```

Source of truth is `project.yml`; generated Xcode project and build output are
not committed. The opaque 1024 px icon can be regenerated with
`python3 tools/generate-icon.py` (stdlib only).

The repository's iOS workflow uses GitHub's standard macOS hosted runner for
a public repository, no secrets, no paid runner, and no deployment. It
generates the project with a version/hash-pinned official XcodeGen release,
selects an available iPhone compatible with the installed Xcode, runs pure
core and real simulator UI tests, and builds the Release configuration for
the simulator without signing. It uploads logs, result bundle, test
screenshots, and simulator-only app archive when built. These are QA
artifacts, **not an IPA and not installable on a physical iPhone**.

### Verified 1.0.1 baseline (commit ca54a42)

- [Simulator QA](https://github.com/katten377/CarbonRounds/actions/runs/52607678552): 51 of 51 tests passed on both Xcode 16.4 (iOS 18.5) and Xcode 26.3 (iOS 26.2), including four UI tests.
- [Unsigned device QA](https://github.com/katten377/CarbonRounds/actions/runs/52607678643): Release iPhoneOS arm64 application and embedded WidgetKit extension built with both Xcode versions. This verifies build and bundle, not physical-device behavior.

### Verified 1.0.0 builds

- [iPhone 16 Simulator, iOS 18.5 / Xcode 16.4](https://github.com/katten377/CarbonRounds/actions/runs/52517926599):
  25 core tests + 4 UI tests, all 29 passed, no skips. Ten screenshot
  attachments were produced by actual simulator UI tests. Release archive
  contains x86_64 and arm64 Simulator slices (the QA execution was on x86_64), not a physical iPhone.
- [iPhoneOS arm64 device build](https://github.com/katten377/CarbonRounds/actions/runs/52520675042):
  Xcode 16.4, iPhoneOS SDK 18.5, arm64 Mach-O platform IOS, minimum iOS 17.
  The output `CarbonRounds-1.0.0-unsigned-iphoneos-arm64.app.zip` has no code
  signature or embedded provisioning profile. **It is not an IPA and cannot be
  installed on a physical iPhone until legitimately signed and provisioned.**
  This is build-only verification, not physical-device runtime or notification QA.

The exact source verification records are [simulator](../docs/verification-ios-1.0.0.json)
and [device build](../docs/verification-iphoneos-unsigned-1.0.0.json).
Simulator and device build-only success do not prove physical-device
notification delivery, Focus behavior, permission revocation, offline
operation, or schedule changes. The physical-device matrix remains untested.

The unsigned device package can be reproduced without Apple credentials on
macOS with the same generated project:

```sh
xcodebuild -project CarbonRounds.xcodeproj -scheme CarbonRounds \
  -configuration Release -destination 'generic/platform=iOS' \
  CODE_SIGNING_ALLOWED=NO CODE_SIGNING_REQUIRED=NO build
```

This compiles the iPhoneOS target without signing; actual installation
requires Apple's legitimate signing and provisioning workflow.

A physical iPhone install requires a legitimate development-signed build via
Xcode or approved distribution through Apple; no signing credentials or
personal identifiers are committed.

## Установка на свой iPhone / Install on your iPhone

**Важно / Important.** [Последний релиз](https://github.com/katten377/CarbonRounds/releases/latest) содержит исходники и два iOS QA-архива.

| Файл / File | Назначение / Purpose |
| --- | --- |
| Source code | Сборка и собственная подпись через Xcode / Build and personal signing with Xcode |
| `unsigned-iphoneos-arm64.app.zip` | Неподписанная сборка для устройства, не IPA и не установщик / Unsigned device build, not an IPA or installer |
| `unsigned-simulator.zip` | Только проверка в iPhone Simulator / iPhone Simulator only |
| Android APK | Для Android, не iPhone / Android only, not iPhone |

Готового устанавливаемого без подписи iOS-файла, App Store, TestFlight или проверенной установки на реальном iPhone пока нет. There is no direct-install iOS release or verified physical-device installation yet.

### macOS — официальный бесплатный способ / Official free path

Требуется iPhone с iOS 17+, Mac с Xcode, совместимым с iOS устройства по [таблице Apple](https://developer.apple.com/xcode/system-requirements/), [XcodeGen 2.44.0](https://github.com/yonaskolb/XcodeGen/releases/tag/2.44.0) и собственный Apple Account. CI проверяет обе версии Xcode 16.4 и 26.3; arm64 iPhoneOS собирается без подписи. Точные результаты релиза доступны в GitHub Actions.

1. Скачайте Source code из последнего релиза. На Mac из корня проекта:
   ```sh
   cd ios
   xcodegen generate --spec project.yml
   open CarbonRounds.xcodeproj
   ```
2. В Xcode → Settings → Accounts войдите в свой Apple Account. В обеих целях, `CarbonRounds` и `CarbonRoundsWidget`, откройте Signing & Capabilities, выберите одну Personal Team и включите автоматическую подпись. При конфликте Bundle Identifier задайте уникальный идентификатор приложения, а для расширения — тот же идентификатор с суффиксом `.widget` (например, `<app-id>.widget`). Сохраните оба идентификатора для обновлений.
3. Подключите и разблокируйте свой iPhone. Подтвердите доверие компьютеру и, если нужно, включите Developer Mode по [инструкции Apple](https://developer.apple.com/documentation/xcode/enabling-developer-mode-on-a-device). В Xcode выберите `CarbonRounds` и свой iPhone как устройство запуска, нажмите Run.
4. Бесплатный профиль прекращает действовать через **7 дней**. Повторно соберите и установите через тот же Personal Team и Bundle Identifier. Apple ограничивает 3 приложения на устройство, 10 App IDs и 3 зарегистрированных устройства на 7 дней.

Requirements: iOS 17+ iPhone, a Mac running Xcode compatible with the phone's iOS (see [Apple's matrix](https://developer.apple.com/xcode/system-requirements/)), XcodeGen 2.44.0 and your own Apple Account. Xcode 16.4 and 26.3 have passed the Simulator tests and built unsigned arm64 archives. Download the source from the latest release and run the commands above. In Xcode add your account. Enable automatic signing and select the same Personal Team in both CarbonRounds and CarbonRoundsWidget. If you change the app bundle identifier, set the widget identifier to that exact app identifier followed by `.widget`; keep both for updates. Connect and unlock your phone, follow Apple's on-device prompts, select the device and Run. Rebuild and reinstall with the same team/identifier every seven days; free profiles allow up to three apps per device, ten App IDs and three devices over seven days.

[Apple: Personal Team](https://developer.apple.com/help/account/basics/about-your-developer-account) · [Apple: Run on a device](https://developer.apple.com/documentation/xcode/running-your-app-on-simulated-or-physical-devices)

### Windows и сторонние инструменты / Windows and third-party tools

На Windows нет официального Xcode. [AltStore Classic](https://faq.altstore.io/altstore-classic/how-to-install-altstore-windows) и [Sideloadly](https://sideloadly.io/faq) документируют личную подпись стандартных IPA с собственным аккаунтом. Это сторонние варианты, не Apple Xcode. Для CarbonRounds они не проверены, а совместимый IPA отсутствует. Не переименовывайте QA ZIP в IPA. При появлении отдельно проверенного стандартного IPA потребуется проверка совместимости.

Windows cannot run official Xcode. AltStore Classic and Sideloadly document signing standard IPA files using your own account, but neither has been tested with CarbonRounds. CarbonRounds does not supply a standard IPA; renaming its ZIP does not make one. As of 29 Dec 2026 there are open user reports of AltServer sign-in error -20970 on [Windows](https://github.com/altstoreio/AltStore/issues/1924) and [macOS](https://github.com/altstoreio/AltStore/issues/1922); no reliable fix is confirmed. Never share credentials, 2FA codes, pairing files, certificates, profiles or device identifiers with CarbonRounds or strangers.

### QA на настоящем устройстве / Help verify on hardware

Если вы самостоятельно установили приложение на свой iPhone, [откройте issue](https://github.com/katten377/CarbonRounds/issues) с версией приложения и Xcode, моделью (без серийного номера), iOS и результатами: запуск, перезапуск, повторная установка, разрешение/запрет уведомлений, 30/10 мин при заблокированном экране, Skip/Restore, изменение расписания/часового пояса, offline cache, утренняя сводка и режим Focus. На совместимом iPhone отдельно проверьте Live Activity на экране блокировки и Dynamic Island: ручной запуск, запланированный запуск на iOS 26, Skip/Restore и обычное уведомление при выключенной Live Activity.

If you self-install, report the app/Xcode/iOS version, phone model (no serial), and pass/fail for startup, restart, same-identity reinstallation, notification permission, scheduled 30/10-minute reminders while locked, skip/restore, schedule/timezone changes, offline cache, daily summary and Focus. On compatible hardware, additionally verify Live Activity on the Lock Screen and Dynamic Island: immediate and iOS 26 scheduled start, skip/restore behavior, and ordinary notifications when Live Activities are disabled. Strip personal data from logs and screenshots.

Похожие открытые проекты, использующие документацию личной сборки (не зависимости CarbonRounds): [YorkNotify](https://github.com/york9675/YorkNotify), [Homejudge](https://github.com/VanshKharb/homejudge), [Matter](https://github.com/current/matter). Ни одно их утверждение не доказывает установку CarbonRounds.

## Live Activity в 1.0.1 / Live Activity in 1.0.1

Версия 1.0.1 добавляет WidgetKit-расширение для Live Activity с графитовым фоном и жёлтым акцентом. Ранее сборки и симуляторные тесты на двух версиях Xcode прошли; новые результаты доступны в GitHub Actions. Физический iPhone ещё не проверен. Для запланированного старта нужен iOS 26 и Xcode 26; приложение планирует запуск отсчёта в пределах 72 часов. На более ранних версиях отсчёт запускается при открытом приложении.

Обычные локальные уведомления остаются независимыми; возможен дополнительный системный сигнал. После начала тура iOS может сохранять устаревший отсчёт до следующего открытия приложения или решения системы. Реальная установка и доставка уведомлений на физическом iPhone ещё не проверены.

Version 1.0.1 adds a WidgetKit Live Activity extension (graphite and amber). Both Xcode builds and simulator suites passed for the baseline; current results are recorded in GitHub Actions. Physical-device behavior remains untested. Scheduled activities require iOS 26 and Xcode 26, within a 72-hour scheduling horizon. Ordinary local reminders are independent, and expiration or physical-device behavior is not guaranteed without testing.

## Primary technical references

- [Public Codeforces API](https://codeforces.com/apiHelp/)
- [Apple: local notifications](https://developer.apple.com/documentation/usernotifications/scheduling-a-notification-locally-from-your-app)
- [Apple: asking notification authorization](https://developer.apple.com/documentation/usernotifications/asking-permission-to-use-notifications)
- [Apple: Xcode requirements](https://developer.apple.com/xcode/system-requirements/)
- [GitHub: standard hosted runners](https://docs.github.com/en/actions/reference/runners/github-hosted-runners)
- [XcodeGen project spec](https://yonaskolb.github.io/XcodeGen/Docs/ProjectSpec.html)
