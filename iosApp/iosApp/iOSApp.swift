import FirebaseCore
import FirebaseMessaging
import SwiftUI
import UIKit
import UserNotifications

@main
struct iOSApp: App {
    @UIApplicationDelegateAdaptor(PushNotifications.self) private var pushNotifications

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

final class PushNotifications: NSObject, UIApplicationDelegate {
    @MainActor
    static func registerIfAuthorized() async {
        #if !DEBUG
        let center = UNUserNotificationCenter.current()
        let status = await center.notificationSettings().authorizationStatus
        let allowed: Bool
        switch status {
        case .notDetermined:
            allowed = (try? await center.requestAuthorization(options: [.alert, .badge, .sound])) ?? false
        case .authorized, .provisional, .ephemeral:
            allowed = true
        default:
            allowed = false
        }
        if allowed {
            UIApplication.shared.registerForRemoteNotifications()
        } else {
            Messaging.messaging().isAutoInitEnabled = false
        }
        #endif
    }

    func application(_ application: UIApplication, didRegisterForRemoteNotificationsWithDeviceToken deviceToken: Data) {
        #if !DEBUG
        let messaging = Messaging.messaging()
        messaging.apnsToken = deviceToken
        messaging.isAutoInitEnabled = true
        #endif
    }

    func application(_ application: UIApplication, didFailToRegisterForRemoteNotificationsWithError error: Error) {
        NSLog("ICEC push registration: %ld", (error as NSError).code)
    }
}
