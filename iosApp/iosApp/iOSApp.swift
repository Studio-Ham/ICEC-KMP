import FirebaseCore
import SwiftUI

@main
struct iOSApp: App {
    init() {
        #if !DEBUG
        FirebaseApp.configure()
        #endif
    }

    var body: some Scene {
        WindowGroup {
            ContentView()
        }
    }
}
