import XCTest

/// Full flow on a simulator: Home → Gallery → Editor → Result.
/// Needs a 3-face photo as the newest library item (`xcrun simctl addmedia`).
final class IcecFlowUITests: XCTestCase {
    private struct Labels {
        let locale: String
        let loadPhoto: String
        let allowAccess: String
        let photoPrefix: String
        let counter: String
        let face: String
        let save: String
        let resultTitle: String
        let editAgain: String
    }

    // Values mirror Compose resources. Swift Int uses %ld instead of Kotlin's %d.
    private static let labels = [
        "en": Labels(
            locale: "en_US", loadPhoto: "Load photo", allowAccess: "Allow access",
            photoPrefix: "Photo, ", counter: "%2$ld of %1$ld faces selected",
            face: "Face %1$ld", save: "Save", resultTitle: "Saved!", editAgain: "Edit again"
        ),
        "ko": Labels(
            locale: "ko_KR", loadPhoto: "사진 불러오기", allowAccess: "권한 허용하러 가기",
            photoPrefix: "사진, ", counter: "얼굴 %1$ld개 중 %2$ld개 선택",
            face: "얼굴 %1$ld", save: "저장", resultTitle: "저장이 완료되었습니다!", editAgain: "다시 편집하기"
        ),
    ]
    private let language = ProcessInfo.processInfo.environment["ICEC_UI_LANG"] == "ko" ? "ko" : "en"
    private var labels: Labels { Self.labels[language]! }

    private func counter(selected: Int) -> String {
        String(format: labels.counter, 3, selected)
    }

    private let app = XCUIApplication()
    private let springboard = XCUIApplication(bundleIdentifier: "com.apple.springboard")
    private static let preferred = ["Full", "All", "전체", "모든"]
    private static let forbidden = ["Don’t", "Don't", "허용 안 함", "Limit", "제한"]
    private static let fallback = ["Allow", "OK", "허용", "확인"]

    /// Taps the full-access button of a permission alert. Never taps deny or limit.
    @discardableResult
    private static func allow(_ alert: XCUIElement) -> Bool {
        let buttons = alert.buttons.allElementsBoundByIndex.filter { button in
            !forbidden.contains { button.label.contains($0) }
        }
        let target = buttons.first { button in preferred.contains { button.label.contains($0) } }
            ?? buttons.first { fallback.contains($0.label) }
        target?.tap()
        return target != nil
    }

    override func setUp() {
        continueAfterFailure = false
        app.launchArguments += ["-AppleLanguages", "(\(language))", "-AppleLocale", labels.locale]
        addUIInterruptionMonitor(withDescription: "Photos permission") { alert in
            Self.allow(alert)
        }
        app.launch()
    }

    func testFullFlow() {
        openEditor()
        XCTAssertTrue(element(counter(selected: 0)).waitForExistence(timeout: 30))
        snap("04-editor-analyzed")
        tapFace(1)
        XCTAssertTrue(element(counter(selected: 1)).waitForExistence(timeout: 5))
        snap("05-editor-selected")
        save()
        XCTAssertTrue(element(labels.editAgain).exists)
    }

    func testStoreScreenshots() {
        openEditor()
        XCTAssertTrue(element(counter(selected: 0)).waitForExistence(timeout: 30))
        tapFace(1)
        tapFace(2)
        XCTAssertTrue(element(counter(selected: 2)).waitForExistence(timeout: 5))
        snap("store-03-editor")
        save(name: "store-04-result")
    }

    private func openEditor() {
        let load = element(labels.loadPhoto)
        XCTAssertTrue(load.waitForExistence(timeout: 20))
        snap("01-home")
        load.tap()
        allowPhotos()
        let firstPhoto = app.descendants(matching: .any)
            .matching(NSPredicate(format: "label BEGINSWITH %@", labels.photoPrefix)).firstMatch
        XCTAssertTrue(firstPhoto.waitForExistence(timeout: 20))
        snap("02-gallery")
        firstPhoto.tap()
        snap("03-editor")
    }

    private func save(name: String = "06-result") {
        element(labels.save).tap()
        allowPhotos()
        XCTAssertTrue(element(labels.resultTitle).waitForExistence(timeout: 30))
        snap(name)
    }

    private func tapFace(_ n: Int) {
        let face = element(String(format: labels.face, n))
        XCTAssertTrue(face.waitForExistence(timeout: 5))
        face.tap()
    }

    /// Taps the in-app "Allow access" button if shown, then the system alert directly.
    private func allowPhotos() {
        let inApp = element(labels.allowAccess)
        if inApp.waitForExistence(timeout: 3) { inApp.tap() }
        let alert = springboard.alerts.firstMatch
        if alert.waitForExistence(timeout: 5) { Self.allow(alert) }
    }

    private func element(_ label: String) -> XCUIElement {
        return app.descendants(matching: .any)
            .matching(NSPredicate(format: "label == %@", label)).firstMatch
    }

    private func snap(_ name: String) {
        let shot = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        shot.name = "\(language)-\(name)"
        shot.lifetime = .keepAlways
        add(shot)
    }
}
