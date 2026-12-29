import ActivityKit
import Foundation

/// Shared by the application and its WidgetKit extension. No push token or App Group.
public struct RoundActivityAttributes: ActivityAttributes {
    public struct ContentState: Codable, Hashable {
        public let title: String
        public let start: Date

        public init(title: String, start: Date) {
            self.title = title
            self.start = start
        }
    }

    public let contestID: Int
    public let startTimeSeconds: Int64

    public init(contestID: Int, startTimeSeconds: Int64) {
        self.contestID = contestID
        self.startTimeSeconds = startTimeSeconds
    }
}
