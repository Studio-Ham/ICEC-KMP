import XCTest

/// Full flow on a simulator: Home → Gallery → tool palette → Editor or basic edit → Result.
/// Needs a 3-face photo as the newest library item (`xcrun simctl addmedia`).
final class IcecFlowUITests: XCTestCase {
    private let app = XCUIApplication()
    private let springboard = XCUIApplication(bundleIdentifier: "com.apple.springboard")
    private static let preferred = ["Full", "All", "전체", "모든"]
    private static let forbidden = ["Don’t", "Don't", "허용 안 함", "Limit", "제한"]
    private static let fallback = ["Allow", "OK", "허용", "확인"]
    private static var savedCount = 0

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
        app.launchArguments += ["-AppleLanguages", "(en)", "-AppleLocale", "en_US"]
        addUIInterruptionMonitor(withDescription: "Photos permission") { alert in
            Self.allow(alert)
        }
        app.launch()
    }

    func testFullFlow() {
        openEditor()
        XCTAssertTrue(element("0 of 3 faces selected").waitForExistence(timeout: 30))
        snap("04-editor-analyzed")
        tapFace(1)
        XCTAssertTrue(element("1 of 3 faces selected").waitForExistence(timeout: 5))
        snap("05-editor-selected")
        save()
        XCTAssertTrue(element("Edit again").exists)
        let home = element("Home")
        XCTAssertTrue(home.exists)
        home.tap()
        XCTAssertTrue(element("Load photo").waitForExistence(timeout: 5))
    }

    /// Native buttons must keep the shared back actions and disappear beneath blocking Compose overlays.
    func testNavigationButtonsAndExitConfirmation() {
        element("Load photo").tap()
        allowPhotos()
        let galleryBack = app.buttons["Back"]
        XCTAssertTrue(galleryBack.waitForExistence(timeout: 20))
        XCTAssertTrue(app.buttons["Scroll to top"].waitForExistence(timeout: 20))
        app.swipeUp()
        snap("glass-gallery-scrolled")
        app.buttons["Scroll to top"].tap()
        snap("glass-gallery")
        galleryBack.tap()
        XCTAssertTrue(element("Load photo").waitForExistence(timeout: 5))

        openEditor(tool: "Edit")
        XCTAssertTrue(element("Crop area").waitForExistence(timeout: 30))
        let back = app.buttons["Back"]
        XCTAssertTrue(back.waitForExistence(timeout: 5))
        snap("glass-basic-edit")
        let backFrame = back.frame
        let originalBack = app.coordinate(withNormalizedOffset: .zero).withOffset(CGVector(dx: backFrame.midX, dy: backFrame.midY))
        back.tap() // Unchanged basic edit returns directly to the tool palette (D1).
        XCTAssertTrue(element("Edit").waitForExistence(timeout: 5))
        snap("glass-preview-after-back")
        XCTAssertTrue(app.buttons["Back"].exists)
        element("Edit").tap()
        XCTAssertTrue(element("Crop area").waitForExistence(timeout: 30))
        element("Rotate 90°").tap() // Changed edits must ask before leaving.
        back.tap()
        XCTAssertTrue(element("Discard your edits?").waitForExistence(timeout: 5))
        XCTAssertFalse(back.exists)
        snap("glass-exit-dialog")
        originalBack.tap()
        XCTAssertTrue(element("Discard your edits?").exists)
        element("Keep editing").tap()
        XCTAssertTrue(back.waitForExistence(timeout: 5))
        back.tap()
        element("Leave").tap()
        XCTAssertTrue(element("Edit").waitForExistence(timeout: 5))

        element("Mochi").tap()
        XCTAssertTrue(element("Mochi canvas, Paint mode, No area, zoom 1x").waitForExistence(timeout: 30))
        XCTAssertTrue(app.buttons["Undo"].exists)
        snap("glass-mochi")
        back.tap() // Empty Mochi leaves immediately.
        XCTAssertTrue(element("Edit").waitForExistence(timeout: 5))
        element("Mosaic").tap()
        XCTAssertTrue(element("0 of 3 faces selected").waitForExistence(timeout: 30))
        snap("glass-mosaic-editor")
        back.tap() // Mosaic always asks before leaving.
        XCTAssertTrue(element("Discard your edits?").waitForExistence(timeout: 5))
        XCTAssertFalse(back.exists)
        element("Leave").tap()
        XCTAssertTrue(element("Edit").waitForExistence(timeout: 5))
    }

    /// UX-057 on iOS 26: native swipe back where the screen has no question, the edit question where it has one.
    func testSwipeBackPolicy() {
        openEditor(tool: "Edit")
        XCTAssertTrue(element("Crop area").waitForExistence(timeout: 30))
        element("Rotate 90°").tap() // A change: the edge swipe must ask, not pop.
        swipeFromLeadingEdge()
        XCTAssertTrue(element("Discard your edits?").waitForExistence(timeout: 5))
        snap("swipe-basic-edit-asks")
        element("Keep editing").tap()
        XCTAssertTrue(element("Crop area").waitForExistence(timeout: 5))
        app.buttons["Back"].tap()
        element("Leave").tap()
        XCTAssertTrue(element("Edit").waitForExistence(timeout: 5))
        swipeFromLeadingEdge() // The palette pops natively to the gallery.
        XCTAssertTrue(app.buttons["Scroll to top"].waitForExistence(timeout: 5))
        snap("swipe-back-gallery")
        swipeFromLeadingEdge() // The gallery pops natively to Home.
        XCTAssertTrue(element("Load photo").waitForExistence(timeout: 5))
    }

    private func swipeFromLeadingEdge() {
        let start = app.coordinate(withNormalizedOffset: CGVector(dx: 0.0, dy: 0.5))
        start.press(forDuration: 0.05, thenDragTo: app.coordinate(withNormalizedOffset: CGVector(dx: 0.85, dy: 0.5)))
    }

    func testStoreScreenshots() {
        openEditor()
        XCTAssertTrue(element("of 3 faces selected", contains: true).waitForExistence(timeout: 30))
        tapFace(1)
        tapFace(2)
        XCTAssertTrue(element("2 of 3 faces selected").waitForExistence(timeout: 5))
        snap("store-03-editor")
        save(name: "store-04-result")
    }

    /// Wiki 기본 편집: palette → basic edit → Result → 다시 편집하기 keeps the edit.
    func testBasicEditFlow() {
        let load = element("Load photo")
        XCTAssertTrue(load.waitForExistence(timeout: 20))
        load.tap()
        allowPhotos()
        let photos = app.descendants(matching: .any).matching(NSPredicate(format: "label BEGINSWITH 'Photo, '"))
        XCTAssertTrue(photos.firstMatch.waitForExistence(timeout: 20))
        photos.firstMatch.tap()
        let edit = element("Edit")
        XCTAssertTrue(edit.waitForExistence(timeout: 10))
        snap("06-palette")
        edit.tap()
        let done = element("Done")
        XCTAssertTrue(done.waitForExistence(timeout: 10))
        XCTAssertTrue(done.isEnabled) // D2: always enabled
        // `Done` waits for the photo (spec: input before it loads is ignored); the crop area appears with it.
        XCTAssertTrue(element("Crop area").waitForExistence(timeout: 30))
        snap("07-basic-edit")
        // D2: saving with no change still makes a new photo.
        done.tap()
        allowPhotos()
        XCTAssertTrue(element("Saved to your photo library").waitForExistence(timeout: 30))
        Self.savedCount += 1
        snap("07-basic-edit-unchanged-result")
        element("Edit again").tap()
        XCTAssertTrue(done.waitForExistence(timeout: 5))
        let crop = element("Crop area")
        crop.pinch(withScale: 2.5, velocity: 2) // two fingers zoom like the mosaic editor
        snap("08-basic-edit-zoomed")
        crop.swipeLeft() // one finger pans the zoomed photo, like the mosaic editor
        snap("09-basic-edit-panned")
        element("Rotate 90°").tap()
        element("Flip").tap()
        done.tap()
        allowPhotos()
        let editAgain = element("Edit again")
        XCTAssertTrue(editAgain.waitForExistence(timeout: 30))
        Self.savedCount += 1
        snap("10-basic-edit-result")
        editAgain.tap()
        XCTAssertTrue(element("Done").waitForExistence(timeout: 5))
    }

    /// Wiki 모찌 이미지 변형: palette `Mochi` → empty mask → the disabled `Pull` tab explains → `Select faces` →
    /// `Pull` → drag and release → still regrab → pinch → `Back` returns to the palette at once.
    func testMochiEditFlow() {
        openEditor(tool: "Mochi")
        XCTAssertTrue(element("Mochi canvas, Paint mode, No area, zoom 1x").waitForExistence(timeout: 30)) // AC-01
        XCTAssertTrue(element("No area").exists)
        snap("11-mochi-entry")
        element("Pull").tap()
        XCTAssertTrue(element("Paint the area to move first.").waitForExistence(timeout: 5)) // AC-02
        XCTAssertTrue(element("Mochi canvas, Paint mode, No area, zoom 1x").exists)
        element("Select faces").tap()
        XCTAssertTrue(element("Area set").waitForExistence(timeout: 30)) // AC-10 on the 3-face photo
        snap("12-mochi-faces")
        element("Pull").tap()
        let pull = element("Mochi canvas, Pull mode, Area set, zoom 1x")
        XCTAssertTrue(pull.waitForExistence(timeout: 5))
        let canvas = app.descendants(matching: .any)
            .matching(NSPredicate(format: "label BEGINSWITH 'Mochi canvas, '")).firstMatch
        let start = canvas.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.45))
        start.press(forDuration: 0.1, thenDragTo: canvas.coordinate(withNormalizedOffset: CGVector(dx: 0.62, dy: 0.35)))
        start.press(forDuration: 0.3) // AC-06: a still regrab during the rebound
        snap("13-mochi-pulled")
        canvas.pinch(withScale: 2, velocity: 1)
        // AC-08: two fingers zoom; the mode and the area stay.
        let zoomed = app.descendants(matching: .any).matching(NSPredicate(
            format: "label BEGINSWITH 'Mochi canvas, Pull mode, Area set, zoom ' AND NOT (label ENDSWITH 'zoom 1x')"
        )).firstMatch
        XCTAssertTrue(zoomed.waitForExistence(timeout: 5))
        element("Back").tap()
        // Build 12 #6: a painted area asks before leaving.
        let leave = element("Leave")
        XCTAssertTrue(leave.waitForExistence(timeout: 5))
        leave.tap()
        XCTAssertTrue(element("Mosaic").waitForExistence(timeout: 5)) // AC-01: back on the palette
        snap("14-mochi-left")
    }

    /// Build 12 #3: a pinch during recording reaches the clip. Needs a photo with a visible grid as the newest item.
    /// The test stops on the result; a swipe back keeps it (UX-059). The clip stays in the app's `tmp/mochi-recordings` for frame checks.
    func testMochiRecordingKeepsZoom() {
        openEditor(tool: "Mochi")
        let canvas = app.descendants(matching: .any)
            .matching(NSPredicate(format: "label BEGINSWITH 'Mochi canvas, '")).firstMatch
        XCTAssertTrue(canvas.waitForExistence(timeout: 30))
        element("Record").tap()
        let stop = element("Stop recording")
        XCTAssertTrue(stop.waitForExistence(timeout: 10))
        sleep(2) // frames at 1x
        canvas.pinch(withScale: 2.5, velocity: 2)
        let zoomed = app.descendants(matching: .any).matching(NSPredicate(
            format: "label BEGINSWITH 'Mochi canvas, ' AND NOT (label ENDSWITH 'zoom 1x')"
        )).firstMatch
        XCTAssertTrue(zoomed.waitForExistence(timeout: 5))
        sleep(2) // zoomed frames
        snap("15-mochi-recording-zoomed")
        stop.tap()
        XCTAssertTrue(element("Recording complete").waitForExistence(timeout: 20))
        XCTAssertTrue(element("Save").exists)
        XCTAssertTrue(element("Share").exists)
        snap("16-mochi-recording-result")
        // UX-059: a swipe back keeps the unsaved result; only Close closes it.
        swipeFromLeadingEdge()
        Thread.sleep(forTimeInterval: 1)
        XCTAssertTrue(element("Recording complete").exists)
        XCTAssertTrue(element("Save").exists)
    }

    func testMochiResultControlsOnFirstAndSecondRecording() {
        openEditor(tool: "Mochi")
        let record = element("Record")
        let stop = element("Stop recording")
        let result = element("Recording complete")
        let save = element("Save")
        let close = element("Close")

        for recording in 1...2 {
            XCTAssertTrue(record.waitForExistence(timeout: 10))
            record.tap()
            XCTAssertTrue(stop.waitForExistence(timeout: 10))
            stop.tap()
            XCTAssertTrue(result.waitForExistence(timeout: 20))
            XCTAssertTrue(element("Play").isHittable)
            XCTAssertTrue(save.isHittable)
            XCTAssertTrue(element("Share").isHittable)
            XCTAssertTrue(close.isHittable)
            snap("mochi-recording-\(recording)-before-save")

            if recording == 2 {
                save.tap()
                XCTAssertTrue(element("Saved").waitForExistence(timeout: 20))
                XCTAssertTrue(element("Share").isHittable)
                snap("mochi-recording-2-saved")
            }
            close.tap()
            XCTAssertTrue(record.waitForExistence(timeout: 10))
        }
    }

    func testRapidLeaveDoesNotCrash() {
        openEditor()
        XCTAssertTrue(element("0 of 3 faces selected").waitForExistence(timeout: 30))
        element("Back").tap()

        let leave = element("Leave")
        XCTAssertTrue(leave.waitForExistence(timeout: 5))
        let frame = leave.frame
        let leaveCenter = app.coordinate(withNormalizedOffset: .zero)
            .withOffset(CGVector(dx: frame.midX, dy: frame.midY))
        for _ in 0..<3 {
            leaveCenter.tap()
        }

        Thread.sleep(forTimeInterval: 1)
        XCTAssertEqual(app.state, .runningForeground)
        // Build 10 #2: Leave returns to the same photo's tool palette, not the Gallery.
        // The extra taps land on the palette photo, so the Editor closed without a crash (#43).
        XCTAssertTrue(element("Edit photo").exists)
        XCTAssertTrue(element("Mosaic").exists)
        snap("palette-after-rapid-leave")
    }

    func testResultBlocksSwipeBack() {
        openEditor()
        tapFace(1)
        save()

        app.coordinate(withNormalizedOffset: CGVector(dx: 0.01, dy: 0.5))
            .press(
                forDuration: 0.1,
                thenDragTo: app.coordinate(withNormalizedOffset: CGVector(dx: 0.9, dy: 0.5))
            )

        Thread.sleep(forTimeInterval: 1)
        XCTAssertTrue(element("Saved to your photo library").exists)
        let editAgain = element("Edit again")
        XCTAssertTrue(editAgain.exists)
        snap("result-after-swipe-back")
        editAgain.tap()
        XCTAssertTrue(element("1 of 3 faces selected").waitForExistence(timeout: 5))
    }

    private func openEditor(tool: String = "Mosaic") {
        let load = element("Load photo")
        XCTAssertTrue(load.waitForExistence(timeout: 20))
        snap("01-home")
        load.tap()
        allowPhotos()
        let photos = app.descendants(matching: .any)
            .matching(NSPredicate(format: "label BEGINSWITH 'Photo, '"))
        XCTAssertTrue(photos.firstMatch.waitForExistence(timeout: 20))
        let galleryPhotos = photos.allElementsBoundByIndex
        // The newest-first gallery lists saved results, then the fixture, then simulator samples.
        guard galleryPhotos.indices.contains(Self.savedCount) else {
            XCTFail("Expected a fixture photo in the gallery")
            return
        }
        snap("02-gallery")
        galleryPhotos[Self.savedCount].tap()
        let button = element(tool)
        XCTAssertTrue(button.waitForExistence(timeout: 10))
        snap("03-palette")
        button.tap()
        snap("03-editor")
    }

    private func save(name: String = "06-result") {
        element("Save").tap()
        allowPhotos()
        guard element("Saved to your photo library").waitForExistence(timeout: 30) else {
            XCTFail("Expected the photo to save successfully")
            return
        }
        Self.savedCount += 1
        snap(name)
    }

    private func tapFace(_ n: Int) {
        let face = element("Face \(n)")
        XCTAssertTrue(face.waitForExistence(timeout: 5))
        face.tap()
    }

    /// Taps the in-app "Allow access" button if shown, then the system alert directly.
    private func allowPhotos() {
        let inApp = element("Allow access")
        if inApp.waitForExistence(timeout: 3) { inApp.tap() }
        let alert = springboard.alerts.firstMatch
        if alert.waitForExistence(timeout: 5) { Self.allow(alert) }
    }

    private func element(_ label: String, contains: Bool = false) -> XCUIElement {
        let op = contains ? "CONTAINS" : "=="
        return app.descendants(matching: .any)
            .matching(NSPredicate(format: "label \(op) %@", label)).firstMatch
    }

    private func snap(_ name: String) {
        let shot = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        shot.name = name
        shot.lifetime = .keepAlways
        add(shot)
    }
}
