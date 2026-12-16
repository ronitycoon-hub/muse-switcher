import AppKit
import Foundation

MainActor.assumeIsolated {
  // One process owns the local store. A second launch (for example
  // after installing a newer build while the old one still sits in
  // the tray) must focus the running app instead of opening a rival
  // process whose stale in-memory store overwrites newer changes.
  if let bundleId = Bundle.main.bundleIdentifier {
    let currentPid = ProcessInfo.processInfo.processIdentifier
    let others = NSRunningApplication.runningApplications(withBundleIdentifier: bundleId)
      .filter { $0.processIdentifier != currentPid && !$0.isTerminated }
    if let running = others.first {
      running.activate()
      exit(0)
    }
  }
  let app = NSApplication.shared
  app.setActivationPolicy(.regular)
  let delegate = AppController()
  app.delegate = delegate
  app.run()
}
