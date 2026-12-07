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
    private var activation = 0
    private var trackingRequestActivation: Int?
    private var trackingStatus: ATTrackingManager.AuthorizationStatus?
    private var consentPendingPresentation = false
    private var consentSettled = false
    private var onStartupConsentFinished: (() -> Void)?
    private var prepared = false

    func prepare(onConsentFinished: @escaping () -> Void) {
        guard !prepared else { return }
        prepared = true
        guard unitIDs != nil else {
            onConsentFinished()
            return
        }
        onStartupConsentFinished = onConsentFinished
        NotificationCenter.default.addObserver(
            self, selector: #selector(appDidBecomeActive), name: UIApplication.didBecomeActiveNotification, object: nil
        )
        DispatchQueue.main.async { [weak self] in
            self?.requestTrackingPermission()
        }
    }

    func start(observer: IosAdConsentObserver) {
        self.observer = observer
        updateConsent()
    }

    @objc private func appDidBecomeActive() {
        activation += 1
        if let trackingStatus {
            let current = ATTrackingManager.trackingAuthorizationStatus
            if current != trackingStatus {
                observer?.updateConsent(allowed: false, privacyOptionsRequired: false)
                self.trackingStatus = current == .notDetermined ? nil : current
                updateConsent()
            }
        }
        requestTrackingPermission()
        presentRequiredConsentIfActive()
    }

    private func requestTrackingPermission() {
        guard trackingStatus == nil, trackingRequestActivation == nil,
              UIApplication.shared.applicationState == .active else { return }
        let status = ATTrackingManager.trackingAuthorizationStatus
        guard status == .notDetermined else {
            trackingStatus = status
            refreshConsent()
            return
        }
        trackingRequestActivation = activation
        ATTrackingManager.requestTrackingAuthorization { [weak self] status in
            DispatchQueue.main.async {
                self?.trackingRequestCompleted(status)
            }
        }
    }

    private func trackingRequestCompleted(_ status: ATTrackingManager.AuthorizationStatus) {
        guard let attemptedAt = trackingRequestActivation else { return }
        trackingRequestActivation = nil
        if status == .notDetermined, UIApplication.shared.applicationState != .active || activation != attemptedAt {
            if activation != attemptedAt {
                requestTrackingPermission()
            }
            return
        }
        trackingStatus = status
        refreshConsent()
    }

    private func refreshConsent() {
        consentSettled = false
        ConsentInformation.shared.requestConsentInfoUpdate(with: RequestParameters()) { [weak self] error in
            guard let self else { return }
            if let error {
                NSLog("ICEC AdMob consent update: %ld", (error as NSError).code)
                self.finishStartupConsent()
                return
            }
            self.consentPendingPresentation = true
            self.presentRequiredConsentIfActive()
        }
    }

    private func presentRequiredConsentIfActive() {
        guard consentPendingPresentation, trackingStatus != nil,
              UIApplication.shared.applicationState == .active else { return }
        consentPendingPresentation = false
        ConsentForm.loadAndPresentIfRequired(from: nil) { [weak self] error in
            if let error { NSLog("ICEC AdMob consent form: %ld", (error as NSError).code) }
            self?.finishStartupConsent()
        }
    }

    private func finishStartupConsent() {
        consentSettled = true
        updateConsent()
        let onFinished = onStartupConsentFinished
        onStartupConsentFinished = nil
        onFinished?()
    }

    func showPrivacyOptions() {
        let consent = ConsentInformation.shared
        guard consentSettled, trackingStatus != nil, !presenting,
              UIApplication.shared.applicationState == .active,
              consent.privacyOptionsRequirementStatus == .required else { return }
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
        let ready = consentSettled && trackingStatus != nil
        let allowed = ready && !presenting && unitIDs != nil && consent.canRequestAds
        observer?.updateConsent(
            allowed: allowed && initialized,
            privacyOptionsRequired: ready && consent.privacyOptionsRequirementStatus == .required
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
              let units = Bundle.main.object(forInfoDictionaryKey: "ICECBannerUnitIDs") as? [String],
              units.count == 3 else { return nil }
        let appIDParts = appID.split(separator: "~", omittingEmptySubsequences: false)
        guard appIDParts.count == 2, appIDParts[0].hasPrefix("ca-app-pub-"),
              appIDParts[0].dropFirst("ca-app-pub-".count).count == 16,
              isDecimal(appIDParts[0].dropFirst("ca-app-pub-".count)),
              isDecimal(appIDParts[1]) else { return nil }

        let publisher = appIDParts[0]
        let demoPublisher = "ca-app-pub-3940256099942544"
        if publisher == demoPublisher {
            guard appID == "\(demoPublisher)~1458002511",
                  units.allSatisfy({ $0 == "\(demoPublisher)/2435281174" }) else { return nil }
        } else {
            let prefix = "\(publisher)/"
            guard Set(units).count == 3,
                  units.allSatisfy({ $0.hasPrefix(prefix) && isDecimal($0.dropFirst(prefix.count)) }) else { return nil }
        }
        return [.home: units[0], .photoresult: units[1], .mochiresult: units[2]]
    }

    private static func isDecimal(_ value: Substring) -> Bool {
        !value.isEmpty && value.utf8.allSatisfy { (48...57).contains($0) }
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
