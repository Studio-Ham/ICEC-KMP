import AppTrackingTransparency
import ComposeApp
import GoogleMobileAds
import UIKit
import UserMessagingPlatform

final class AdMobBannerBridge: NSObject, IosBannerBridge {
    private let unitIDs = AdMobBannerBridge.configuredUnitIDs()
    private var observer: IosAdConsentObserver?
    private var starting = false
    private var initialized = false
    private var presenting = false

    func start(observer: IosAdConsentObserver) {
        let isFirstHomeEntry = self.observer == nil
        self.observer = observer
        guard isFirstHomeEntry, unitIDs != nil else { return }
        DispatchQueue.main.async {
            self.requestTrackingPermission()
        }
    }

    @objc private func requestTrackingPermission() {
        guard UIApplication.shared.applicationState == .active else {
            waitForAppActivation()
            return
        }
        NotificationCenter.default.removeObserver(
            self, name: UIApplication.didBecomeActiveNotification, object: nil
        )
        guard ATTrackingManager.trackingAuthorizationStatus == .notDetermined else {
            refreshConsent()
            return
        }
        ATTrackingManager.requestTrackingAuthorization { [weak self] status in
            DispatchQueue.main.async {
                if status == .notDetermined {
                    self?.waitForAppActivation()
                } else {
                    self?.refreshConsent()
                }
            }
        }
    }

    private func waitForAppActivation() {
        NotificationCenter.default.addObserver(
            self,
            selector: #selector(requestTrackingPermission),
            name: UIApplication.didBecomeActiveNotification,
            object: nil
        )
    }

    private func refreshConsent() {
        ConsentInformation.shared.requestConsentInfoUpdate(with: RequestParameters()) { [weak self] error in
            guard let self else { return }
            if let error {
                NSLog("ICEC AdMob consent update: %ld", (error as NSError).code)
                self.updateConsent()
                return
            }
            ConsentForm.loadAndPresentIfRequired(from: nil) { [weak self] error in
                if let error { NSLog("ICEC AdMob consent form: %ld", (error as NSError).code) }
                self?.updateConsent()
            }
        }
    }

    func showPrivacyOptions() {
        let consent = ConsentInformation.shared
        guard !presenting, consent.privacyOptionsRequirementStatus == .required else { return }
        presenting = true
        updateConsent()
        ConsentForm.presentPrivacyOptionsForm(from: nil) { [weak self] error in
            if let error { NSLog("ICEC AdMob privacy options: %ld", (error as NSError).code) }
            self?.presenting = false
            self?.updateConsent()
        }
    }

    private func updateConsent() {
        let consent = ConsentInformation.shared
        let allowed = !presenting && unitIDs != nil && consent.canRequestAds
        observer?.updateConsent(
            allowed: allowed && initialized,
            privacyOptionsRequired: consent.privacyOptionsRequirementStatus == .required
        )
        guard allowed, !starting, !initialized else { return }
        starting = true
        MobileAds.shared.start { [weak self] _ in
            self?.initialized = true
            self?.updateConsent()
        }
    }

    func loadBanner(placement: BannerPlacement, width: Int32, receiver: IosBannerReceiver) -> IosBannerRequest? {
        guard let unitID = unitIDs?[placement] else {
            receiver.failed()
            return nil
        }
        let request = BannerLoad(width: CGFloat(width), unitID: unitID, receiver: receiver)
        request.load()
        return request
    }

    private static func configuredUnitIDs() -> [BannerPlacement: String]? {
        guard let appID = Bundle.main.object(forInfoDictionaryKey: "GADApplicationIdentifier") as? String,
              let publisher = appID.split(separator: "~").first,
              let units = Bundle.main.object(forInfoDictionaryKey: "ICECBannerUnitIDs") as? [String],
              units.count == 3 else { return nil }
        let demo = "ca-app-pub-3940256099942544/2435281174"
        let prefix = "\(publisher)/"
        let distinctLiveUnits = Set(units).count == 3 && units.allSatisfy {
            $0.hasPrefix(prefix) && !$0.hasPrefix("ca-app-pub-3940256099942544/") &&
            Int64($0.dropFirst(prefix.count)) != nil
        }
        guard units.allSatisfy({ $0 == demo }) || distinctLiveUnits else { return nil }
        return [.home: units[0], .photoresult: units[1], .mochiresult: units[2]]
    }
}

private final class BannerLoad: NSObject, BannerViewDelegate, IosBannerRequest {
    private let view: BannerView
    private var receiver: IosBannerReceiver?

    init(width: CGFloat, unitID: String, receiver: IosBannerReceiver) {
        view = BannerView(adSize: largePortraitAnchoredAdaptiveBanner(width: width))
        self.receiver = receiver
        super.init()
        view.adUnitID = unitID
        view.delegate = self
    }

    func load() {
        let request = Request()
        if ATTrackingManager.trackingAuthorizationStatus != .authorized {
            let extras = Extras()
            extras.additionalParameters = ["npa": "1"]
            request.register(extras)
        }
        view.load(request)
    }

    func bannerViewDidReceiveAd(_ bannerView: BannerView) {
        receiver?.loaded(view: bannerView, height: Int32(bannerView.adSize.size.height.rounded(.up)))
        receiver = nil
    }

    func bannerView(_ bannerView: BannerView, didFailToReceiveAdWithError error: Error) {
        NSLog("ICEC AdMob banner load: %ld", (error as NSError).code)
        receiver?.failed()
        receiver = nil
    }

    func cancel() {
        receiver = nil
        view.delegate = nil
        view.removeFromSuperview()
    }
}
