# CarbonRounds for iPhone — 1.0.0 candidate

A SwiftUI application for iOS 17 and later. It is developed alongside the
Android edition, using the exact semantic Carbon palette and the same original
three amber bars on graphite. The initial candidate contains two screens:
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

The workflow is not evidence until the run actually succeeds. Before release,
inspect the result summary and screenshots and verify the actual iPhone
notification matrix: authorization/denial, scheduled delivery with app
closed, permission revocation, offline cache, schedule changes and timezone
changes. Simulator success does not prove those physical-device behaviors.

A physical iPhone install requires a legitimate development-signed build via
Xcode or approved distribution through Apple; no signing credentials or
personal identifiers are committed.

## Primary technical references

- [Public Codeforces API](https://codeforces.com/apiHelp/)
- [Apple: local notifications](https://developer.apple.com/documentation/usernotifications/scheduling-a-notification-locally-from-your-app)
- [Apple: asking notification authorization](https://developer.apple.com/documentation/usernotifications/asking-permission-to-use-notifications)
- [Apple: Xcode requirements](https://developer.apple.com/xcode/system-requirements/)
- [GitHub: standard hosted runners](https://docs.github.com/en/actions/reference/runners/github-hosted-runners)
- [XcodeGen project spec](https://yonaskolb.github.io/XcodeGen/Docs/ProjectSpec.html)
