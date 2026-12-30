import Foundation

public enum ThemeMode: String, Codable, CaseIterable, Sendable {
    case system, dark, light
}

public enum Accent: String, Codable, CaseIterable, Sendable {
    case amber, mist, steel, brick, mint
}

public struct AppSettings: Codable, Equatable, Sendable {
    public var theme: ThemeMode
    public var accent: Accent
    public var reminderMinutes: [Int]
    public var notificationsEnabled: Bool
    public var liveActivityEnabled: Bool
    public var digestEnabled: Bool
    public var digestHour: Int
    public var digestMinute: Int
    public var skippedIDs: Set<Int>

    public init(theme: ThemeMode = .system, accent: Accent = .amber,
                reminderMinutes: [Int] = [30, 10], notificationsEnabled: Bool = true,
                digestEnabled: Bool = true, digestHour: Int = 10, digestMinute: Int = 0,
                skippedIDs: Set<Int> = [], liveActivityEnabled: Bool = false) {
        self.theme = theme
        self.accent = accent
        self.reminderMinutes = reminderMinutes
        self.notificationsEnabled = notificationsEnabled
        self.liveActivityEnabled = liveActivityEnabled
        self.digestEnabled = digestEnabled
        self.digestHour = digestHour
        self.digestMinute = digestMinute
        self.skippedIDs = skippedIDs
    }

    private enum CodingKeys: String, CodingKey {
        case theme, accent, reminderMinutes, notificationsEnabled, liveActivityEnabled
        case digestEnabled, digestHour, digestMinute, skippedIDs
    }

    /// The new optional feature is off for an existing installation. Every setting from the
    /// previous release remains intact and no new system alert is introduced without opt-in.
    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        theme = try c.decode(ThemeMode.self, forKey: .theme)
        accent = try c.decode(Accent.self, forKey: .accent)
        reminderMinutes = try c.decode([Int].self, forKey: .reminderMinutes)
        notificationsEnabled = try c.decode(Bool.self, forKey: .notificationsEnabled)
        liveActivityEnabled = try c.decodeIfPresent(Bool.self, forKey: .liveActivityEnabled) ?? false
        digestEnabled = try c.decode(Bool.self, forKey: .digestEnabled)
        digestHour = try c.decode(Int.self, forKey: .digestHour)
        digestMinute = try c.decode(Int.self, forKey: .digestMinute)
        skippedIDs = try c.decode(Set<Int>.self, forKey: .skippedIDs)
    }
    /// Input validation at persistence/planning boundaries, including decoded old settings.
    /// Empty intervals intentionally mean no per-round alert; no substitute default is inserted.
    public func normalized() -> Self {
        var result = self
        result.reminderMinutes = Array(Set(reminderMinutes.filter { (1...10_080).contains($0) }))
            .sorted(by: >)
        result.digestHour = (0...23).contains(digestHour) ? digestHour : 10
        result.digestMinute = (0...59).contains(digestMinute) ? digestMinute : 0
        result.skippedIDs = Set(skippedIDs.filter { $0 > 0 })
        return result
    }

    /// Honor explicit emergency-off flags if persisting settings failed. An
    /// ordinary disabled notification master need not discard the Live Activity
    /// preference the user may intend to retain when re-enabling notifications.
    public func applyingEmergencyDisable(notificationsOff: Bool, liveOff: Bool) -> Self {
        var result = self
        if notificationsOff { result.notificationsEnabled = false }
        if notificationsOff || liveOff { result.liveActivityEnabled = false }
        return result
    }
}

public struct StoredState: Codable, Equatable, Sendable {
    public var contests: [Contest]
    public var settings: AppSettings
    public var lastRefreshed: Date?

    public init(contests: [Contest] = [], settings: AppSettings = AppSettings(),
                lastRefreshed: Date? = nil) {
        self.contests = contests
        self.settings = settings
        self.lastRefreshed = lastRefreshed
    }
}

/// One compact, atomically replaced file. No Google account, calendar integration or credentials.
public struct LocalStore: Sendable {
    public let fileURL: URL
    private static let maximumBytes = 32 * 1024 * 1024

    public init(fileURL: URL? = nil) {
        self.fileURL = fileURL ?? URL.applicationSupportDirectory
            .appendingPathComponent("CarbonRounds", isDirectory: true)
            .appendingPathComponent("state.json", isDirectory: false)
    }

    public func load() throws -> StoredState? {
        let file: FileHandle
        do { file = try FileHandle(forReadingFrom: fileURL) }
        catch let error as CocoaError where error.code == .fileNoSuchFile || error.code == .fileReadNoSuchFile { return nil }
        defer { try? file.close() }
        let bytes = try file.read(upToCount: Self.maximumBytes + 1) ?? Data()
        guard bytes.count <= Self.maximumBytes else { throw CocoaError(.fileReadCorruptFile) }
        return try Self.validated(JSONDecoder().decode(StoredState.self, from: bytes))
    }

    private static func validated(_ input: StoredState) throws -> StoredState {
        var state = input
        var ids = Set<Int>()
        guard state.contests.allSatisfy({ contest in
            contest.id > 0 && contest.durationSeconds > 0 && contest.phase == "BEFORE" &&
            !contest.name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty &&
            contest.name.utf8.count <= 4096 && !contest.type.isEmpty && contest.type.utf8.count <= 128 &&
            (contest.startTimeSeconds == nil || contest.startDate != nil) && ids.insert(contest.id).inserted
        }) else { throw CocoaError(.fileReadCorruptFile) }
        state.settings = state.settings.normalized()
        return state
    }

    /// Called only from the user's explicit recovery action; preserve the unreadable file.
    public func backupAndReset() throws {
        let manager = FileManager.default
        let backup = fileURL.deletingLastPathComponent()
            .appendingPathComponent("state.corrupt.\(UUID().uuidString).json")
        let sourceExists: Bool
        do {
            _ = try manager.attributesOfItem(atPath: fileURL.path)
            sourceExists = true
        } catch let error as CocoaError where error.code == .fileNoSuchFile || error.code == .fileReadNoSuchFile {
            // A genuinely missing source needs no backup. Permission and other
            // failures must propagate instead of overwriting an unreadable file.
            sourceExists = false
        }
        // Do not catch errors from copying: once a source is known to exist,
        // even a failed destination lookup must prevent resetting it.
        if sourceExists { try manager.copyItem(at: fileURL, to: backup) }
        var preferences = AppSettings()
        preferences.notificationsEnabled = false
        preferences.liveActivityEnabled = false
        try save(StoredState(settings: preferences))
    }

    public func save(_ state: StoredState) throws {
        let state = try Self.validated(state)
        let directory = fileURL.deletingLastPathComponent()
        try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
        let encoder = JSONEncoder()
        encoder.outputFormatting = [.sortedKeys, .withoutEscapingSlashes]
        let bytes = try encoder.encode(state)
        guard bytes.count <= Self.maximumBytes else { throw CocoaError(.fileWriteOutOfSpace) }
        try bytes.write(to: fileURL, options: [.atomic])
    }
}
