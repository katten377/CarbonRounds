# CarbonRounds for iPhone — 1.0.0

A SwiftUI application for iOS 17 and later. It is developed alongside the
Android edition, using the exact semantic Carbon palette and the same original
three amber bars on graphite. Version 1.0.0 contains two screens:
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
  background polling, or fake Dynamic Island UI. The initial version fetches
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

### Verified 1.0.0 builds

- [iPhone 16 Simulator, iOS 18.5 / Xcode 16.4](https://github.com/katten377/CarbonRounds/actions/runs/52517926599):
  25 core tests + 4 UI tests, all 29 passed, no skips. Ten screenshot
  attachments were produced by actual simulator UI tests. Release archive
  is for x86_64 iPhone Simulator, not a physical iPhone.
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

## Install on your own iPhone (free, Mac required)

For personal use, Apple's official Xcode development signing works with a
free Apple Account (*Personal Team*). You do not need a paid membership for
testing on your own device.

1. Download the 1.0.0 source from the release. On a Mac with Xcode and
   XcodeGen, run `cd ios` then `xcodegen generate --spec project.yml`.
2. Open `CarbonRounds.xcodeproj` in Xcode. Add your own Apple Account in
   Xcode Settings → Accounts. In the CarbonRounds target's Signing &
   Capabilities settings, choose your Personal Team and automatic signing.
   If Xcode reports that the bundle identifier is unavailable, choose your
   own unique identifier.
3. Connect and unlock your own iPhone. Choose it as the run destination in
   Xcode and run the app. Follow Apple's on-device prompts if required.
4. A free Personal Team provisioning profile expires after seven days.
   Rebuild/reinstall using Xcode before it expires. Apple also limits
   the number of apps and device registrations for free provisioning.

The release's unsigned iPhoneOS .app.zip is a build-only artifact, not an
installable IPA. The separate simulator ZIP runs only in an iPhone
Simulator. Physical-device installation has not been tested for this
release. Never share your Apple Account credentials with the project.

[Apple: Developer account and Personal Team](https://developer.apple.com/help/account/basics/about-your-developer-account) ·
[Apple: Distributing apps to development devices](https://developer.apple.com/documentation/xcode/distributing-apps-to-your-development-devices)

## Установка на свой iPhone (бесплатно, нужен Mac)

Неподписанный архив iPhoneOS из GitHub не устанавливается напрямую. Для
личной установки приложение можно подписать своим бесплатным Apple Account
через Xcode (Personal Team), без покупки Apple Developer Program.

1. Скачайте исходники релиза. На Mac с Xcode и XcodeGen выполните
   `cd ios` и `xcodegen generate --spec project.yml`.
2. Откройте `CarbonRounds.xcodeproj`. В Xcode Settings → Accounts добавьте
   свой Apple Account. В цели CarbonRounds, разделе Signing & Capabilities,
   включите автоматическую подпись и выберите Personal Team. Если Xcode
   сообщает, что идентификатор приложения недоступен, задайте свой уникальный
   Bundle Identifier.
3. Подключите и разблокируйте собственный iPhone (iOS 17+), выберите его
   как устройство запуска в Xcode и нажмите Run. Следуйте системным
   инструкциям Apple.
4. Бесплатный профиль действует 7 дней: до истечения срока потребуется
   пересобрать и переустановить приложение через Xcode.

Если есть только Windows или сам iPhone, официального Xcode-пути установки
нет. Архив для симулятора не предназначен для физического iPhone.
Установка на реальное устройство пока не проверялась создателями релиза.
Не передавайте проекту Apple Account, пароли, коды или файлы подписи.

[Ограничения Personal Team](https://developer.apple.com/help/account/basics/about-your-developer-account) ·
[Запуск на реальном устройстве](https://developer.apple.com/documentation/xcode/running-your-app-on-simulated-or-physical-devices)

## Primary technical references

- [Public Codeforces API](https://codeforces.com/apiHelp/)
- [Apple: local notifications](https://developer.apple.com/documentation/usernotifications/scheduling-a-notification-locally-from-your-app)
- [Apple: asking notification authorization](https://developer.apple.com/documentation/usernotifications/asking-permission-to-use-notifications)
- [Apple: Xcode requirements](https://developer.apple.com/xcode/system-requirements/)
- [GitHub: standard hosted runners](https://docs.github.com/en/actions/reference/runners/github-hosted-runners)
- [XcodeGen project spec](https://yonaskolb.github.io/XcodeGen/Docs/ProjectSpec.html)
