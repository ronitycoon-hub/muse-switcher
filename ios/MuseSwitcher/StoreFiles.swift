import Foundation

/// JSON store files with a safety net, ported from Android
/// StoreFiles.kt. Every write keeps the previous good file as
/// <name>.bak; a file that no longer parses is quarantined to
/// <name>.unreadable-<timestamp> (never silently dropped) and the
/// .bak is restored in its place.
enum StoreFiles {

    /// Reads a store file. `validate` decides whether bytes parse;
    /// unreadable bytes are quarantined and the backup restored.
    static func read(_ url: URL, validate: (Data) -> Bool) -> Data? {
        if FileManager.default.fileExists(atPath: url.path) {
            if let data = try? Data(contentsOf: url), validate(data) {
                return data
            }
            quarantine(url)
            return readBackup(url, validate: validate)
        }
        return readBackup(url, validate: validate)
    }

    private static func readBackup(_ url: URL, validate: (Data) -> Bool) -> Data? {
        let backup = backupURL(url)
        guard FileManager.default.fileExists(atPath: backup.path) else { return nil }
        guard let data = try? Data(contentsOf: backup), validate(data) else {
            quarantine(backup)
            return nil
        }
        // Restore as the live file so the next .bak rotation starts
        // from known-good content again.
        try? data.write(to: url, options: .atomic)
        return data
    }

    static func backupURL(_ url: URL) -> URL {
        url.deletingLastPathComponent()
            .appendingPathComponent(url.lastPathComponent + ".bak")
    }

    private static func quarantine(_ url: URL) {
        let stamp = Int(Date().timeIntervalSince1970)
        let target = url.deletingLastPathComponent()
            .appendingPathComponent("\(url.lastPathComponent).unreadable-\(stamp)")
        try? FileManager.default.moveItem(at: url, to: target)
    }

    /// Atomic write, keeping the previous file as .bak first. The
    /// previous file only rotates into .bak when it still parses, so
    /// a corrupt live file never overwrites a good backup.
    static func write(_ data: Data, to url: URL, validate: (Data) -> Bool) {
        if let current = try? Data(contentsOf: url), validate(current) {
            try? current.write(to: backupURL(url), options: .atomic)
        }
        try? data.write(to: url, options: .atomic)
    }
}
