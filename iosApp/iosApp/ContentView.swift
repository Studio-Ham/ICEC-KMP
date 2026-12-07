import UIKit
import SwiftUI
import ComposeApp

struct ComposeView: UIViewControllerRepresentable {
    let ads: AdMobBannerBridge

    func makeUIViewController(context: Context) -> UIViewController {
        MainViewControllerKt.MainViewController(bannerBridge: ads)
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}

struct ContentView: View {
    @Environment(\.scenePhase) private var scenePhase
    @State private var ads = AdMobBannerBridge()
    @State private var consentFinished = false
    @State private var requestingNotifications = false
    @State private var showingSplash = true

    var body: some View {
        Group {
            if showingSplash {
                ZStack {
                    Color("LaunchBackground").ignoresSafeArea()
                    Text(Bundle.main.object(forInfoDictionaryKey: "CFBundleDisplayName") as? String ?? "ICEC")
                        .font(.largeTitle.bold())
                        .foregroundStyle(.white)
                }
                .onAppear { ads.prepare { consentFinished = true } }
            } else {
                ComposeView(ads: ads)
                    .ignoresSafeArea()
            }
        }
        .onChange(of: consentFinished) { _ in proceedAfterConsent() }
        .onChange(of: scenePhase) { _ in proceedAfterConsent() }
    }

    private func proceedAfterConsent() {
        guard consentFinished, scenePhase == .active, !requestingNotifications else { return }
        requestingNotifications = true
        Task { @MainActor in
            await PushNotifications.registerIfAuthorized()
            showingSplash = false
        }
    }
}
