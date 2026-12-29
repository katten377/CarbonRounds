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
    public var digestEnabled: Bool
    public var digestHour: Int
    public var digestMinute: Int
    public var skippedIDs: Set<Int>

    public init(theme: ThemeMode = .system, accent: Accent = .amber,
                reminderMinutes: [Int] = [30, 10], notificationsEnabled: Bool = true,
                digestEnabled: Bool = true, digestHour: Int = 10, digestMinute: Int = 0,
                skippedIDs: Set<Int> = []) {
        self.theme = theme
        self.accent = accent
        self.reminderMinutes = reminderMinutes
        self.notificationsEnabled = notificationsEnabled
        self.digestEnabled = digestEnabled
        self.digestHour = digestHour
        self.digestMinute = digestMinute
        self.skippedIDs = skippedIDs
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

    public init(fileURL: URL? = nil) {
        self.fileURL = fileURL ?? URL.applicationSupportDirectory
            .appendingPathComponent("CarbonRounds", isDirectory: true)
            .appendingPathComponent("state.json", isDirectory: false)
    }

    public func load() throws -> StoredState? {
        guard FileManager.default.fileExists(atPath: fileURL.path) else { return nil }
        let bytes = try Data(contentsOf: fileURL)
        var state = try JSONDecoder().decode(StoredState.self, from: bytes)
        state.settings = state.settings.normalized()
        return state
    }

    public func save(_ state: StoredState) throws {
        var state = state
        state.settings = state.settings.normalized()
        let directory = fileURL.deletingLastPathComponent()
        try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
        let encoder = JSONEncoder()
        encoder.outputFormatting = [.sortedKeys, .withoutEscapingSlashes]
        let bytes = try encoder.encode(state)
        try bytes.write(to: fileURL, options: [.atomic])
    }
}
