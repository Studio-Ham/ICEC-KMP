# 품질 전략

> 상태: Accepted
> SSOT: Git Repository
> 최종 검토일: 2026-12-07

## 테스트 계층

1. `commonTest` 단위 테스트: `Action → State → Effect`, 모자이크 정책과 네비게이션 규칙.
2. 플랫폼 통합 테스트: 실제 FaceDetector, 모자이크 렌더링(`withMosaic`), 사진 접근과 저장 경로.
3. 골든 이미지 테스트: 동일 입력과 파라미터에서 승인된 결과 이미지 회귀 확인.
4. UI 테스트: `Home → Gallery → PhotoPreview → FaceAnalysis → Editor(Saving) → Result`와 얼굴 선택·해제, 오류 상태.
5. 성능 벤치마크: 얼굴 검출, 모자이크 렌더링, 저장 시간과 peak memory.

얼굴 검출은 모델 특성을 고려해 검출 수와 bounding box 허용 오차를 검증합니다. 결정적인 픽셀 처리가 가능한 모자이크 렌더러는 승인된 출력과 직접 비교합니다.

## UX 검증 기준

- 분석 화면과 복구 경로는 [ADR-0001](../adr/0001-face-analysis-route.md)을 따릅니다. 정상 검출, 미검출, 오류와 시간 초과를 구분합니다. 같은 사진 재시도와 Gallery 복귀를 검증합니다.
- 저장·뒤로가기·Result 이동은 [Wiki Editor UX](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/editor.md)와 [Result UX](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/result.md)를 따릅니다. 저장 중 입력 차단, 실제 저장 성공 후 Result 진입과 저장 실패 시 편집 상태 유지를 검증합니다.
- 프로세스 생존 중 상태 유지와 종료 후 초기화는 [UX-034](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-decisions.md#ux-034)와 [UX-040](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-decisions.md#ux-040)을 따릅니다. Background 복귀와 Cold Start를 구분합니다. 중복 분석·저장이 발생하지 않는지 검증합니다. 종료된 세션을 복원하지 않는지 검증합니다.

이 목록은 구현 후 검증할 범위입니다. 플랫폼 실행 제약, 취소와 결과 무효화 방식은 관련 Spec에서 구체화합니다.

## CI

- GitHub Actions에서 PR 품질 게이트와 `main` 또는 수동 benchmark workflow를 분리합니다.
- 현재 PR 품질 게이트는 [`ci.yml`](../../.github/workflows/ci.yml)입니다. Android 작업은 `spotlessCheck`, `assembleDebug`, `:androidApp:verifyQaApk`, `test`, `allTests`를 실행합니다. iOS 작업은 시뮬레이터 테스트와 프레임워크 링크를 실행합니다. `iosApp`과 `iosApp-QA`를 빌드하고 QA 앱을 검사합니다.
- PR의 현재 검사에는 Android/iOS 빌드, 공통·플랫폼 테스트와 Spotless 포맷 검사가 있습니다. 커버리지와 승인되지 않은 시각 회귀를 차단하는 검사는 후속 도입 대상입니다.
- 시각 회귀가 발생하면 diff 이미지를 artifact로 보존합니다.
- 무거운 iOS 통합 테스트와 실기기 검증은 CI 환경을 확인한 뒤 blocking 범위를 확정합니다.
- 시뮬레이터에서 재현되지 않는 픽셀 형식·행 패딩 문제는 실기기(TestFlight 또는 로컬 기기)에서 확인합니다.
- 성능 벤치마크는 변동성과 실행 시간을 고려해 모든 PR의 blocking gate로 사용하지 않습니다.

## 성능 기준 환경

- Android와 iOS에서 대표 기준 기기 한 대씩을 공식 baseline으로 지정합니다.
- 기준 기기는 실제 보유 장비와 테스트 가능성을 확인한 뒤 확정합니다.
- 동일한 이미지 세트, 반복 횟수, warm-up 조건과 Release 성격의 빌드 조건을 사용합니다.
- 다른 기기의 결과는 참고 측정값으로 분리하고 공식 baseline과 섞지 않습니다.
- OS, 기기, 빌드 설정과 측정 도구 버전을 결과와 함께 기록합니다.

## 버전 정책

- Kotlin, Gradle, AGP, Compose Multiplatform, ML Kit와 Metro는 도입 시점에 호환성을 확인한 최신 Stable 조합을 사용합니다.
- Preview 버전은 Stable 대안이 부족하고 명시적인 필요가 있을 때만 허용합니다.
- Preview 도입 이유와 롤백 기준은 ADR 또는 관련 기술 문서에 기록합니다.
- 버전 업그레이드는 별도 Issue와 변경 단위로 추적합니다.

## 로깅과 Crash Reporting

- 공통 로깅 계약과 플랫폼 구현을 분리합니다.
- Android와 iOS에서 치명적 크래시와 중요한 non-fatal 오류를 추적합니다.
- 얼굴 검출, 모자이크 렌더링과 저장 성능을 확인할 최소 trace/event를 기록합니다.
- 원본 사진, 얼굴 이미지와 개인 식별 가능 데이터는 로그나 Crash Reporting payload에 포함하지 않습니다.
- 사용자 행동 Analytics는 초기 범위에서 최소화하고 실제 필요가 생기면 별도 결정으로 확장합니다.

## 로컬 검증

Gradle Wrapper가 구성된 이후 코드 변경에는 다음 명령을 사용합니다. Gradle은 JDK 21 이상에서 실행합니다. Metro Gradle 플러그인이 JDK 21을 요구합니다. Android SDK 경로는 `local.properties`의 `sdk.dir` 또는 `ANDROID_HOME`으로 지정합니다.

```shell
./gradlew spotlessApply spotlessCheck
./gradlew assembleDebug
./gradlew test allTests
```

`allTests`는 KMP 모듈의 공통 테스트를 Android host와 iOS 시뮬레이터에서 실행합니다. macOS가 아닌 환경에서는 iOS 테스트를 건너뜁니다.

iOS 코드나 공통 UI를 바꾸면 iOS 빌드도 확인합니다. iOS ML Kit 패키지는 Gradle과 Xcode가 SwiftPM으로 받습니다. CocoaPods는 필요 없습니다([ADR-0003](../adr/0003-ios-mlkit-swiftpm-import.md)).

```shell
./gradlew :composeApp:linkDebugFrameworkIosSimulatorArm64
xcodebuild -project iosApp/iosApp.xcodeproj -scheme iosApp -destination 'generic/platform=iOS Simulator' ARCHS=arm64 CODE_SIGNING_ALLOWED=NO build
```

### iOS UI 테스트

`iosAppUITests`는 Home → Gallery → 도구 팔레트 → Editor 또는 기본 편집 → Result 흐름과 도구 팔레트 → 모찌 탄성 복원 흐름을 XCUITest로 확인합니다. 테스트 전에 얼굴 3개가 있는 사진을 시뮬레이터에 넣고 사진 권한을 초기화합니다. 테스트는 갤러리 맨 앞에서 이번 실행이 저장한 사진 수만큼 건너뛴 위치를 픽스처로 봅니다. 이전 실행이 저장한 사진이 남아 있으면 다른 사진을 열어 실패합니다. 그래서 다시 실행하기 전에 시뮬레이터를 초기화(`xcrun simctl erase <udid>`)하고 픽스처(`platform/face-detection/fixtures/three-faces.jpg`)만 넣습니다. 초기화한 시뮬레이터는 첫 실행에서 사진 권한 창을 띄웁니다. 테스트가 이 창을 놓치면 권한 안내 화면에서 멈춥니다. 그래서 초기화 뒤 사진 권한을 미리 허용합니다(`xcrun simctl privacy <udid> grant photos com.studioham.icec`).

```shell
xcrun simctl addmedia <udid> <faces3.jpg>
xcrun simctl privacy <udid> reset photos com.studioham.icec
xcodebuild test -project iosApp/iosApp.xcodeproj -scheme iosApp -destination 'platform=iOS Simulator,name=iPhone 17 Pro' -resultBundlePath build/ui.xcresult
```

`testStoreScreenshots`만 실행하려면 `-only-testing:iosAppUITests/IcecFlowUITests/testStoreScreenshots`를 붙입니다. 스크린샷 첨부는 다음 명령으로 꺼냅니다.

```shell
xcrun xcresulttool export attachments --path build/ui.xcresult --output-path build/screenshots
```

`IcecFlowUITests`는 다음 시나리오를 검증합니다.

- `testFullFlow`: Home → Gallery → 팔레트 `Mosaic` → Editor → Result 전체 흐름과 얼굴 선택 저장, `Home` 버튼 복귀를 확인합니다.
- `testBasicEditFlow`: 팔레트 `Edit` → 기본 편집을 확인합니다. 변경 없이 `Done`을 눌러 새 사진을 저장하고(D2) `Edit again`으로 돌아옵니다. 이어서 핀치 확대, 확대 상태 한 손가락 이동, 회전·반전 후 다시 저장하고 `Edit again`으로 돌아옵니다.
- `testMochiEditFlow`: 팔레트 `Mochi` → 빈 마스크 진입 → 비활성 `Pull` 탭 안내 → 얼굴 자동 선택 → `Pull` 전환 → 드래그·놓기 반동 → 재잡기 → 핀치 줌 → `Back` 후 이탈 확인 `ExitDialog`의 `Leave` 탭 → 팔레트 복귀를 확인합니다. 모찌는 정지 이미지 저장과 `Route.Result` 이동이 없으며, 녹화 결과 오버레이의 MP4 저장·공유와 작업·녹화 중 이탈 확인 Dialog를 제공합니다. XCUITest는 `UIAccessibilityCustomAction`을 실행할 공개 API가 없어 접근성 대체 액션은 ViewModel 테스트와 수동 VoiceOver로 확인합니다([모찌 탄성 복원 Spec](../specs/mochi-elastic.md)).
- `testMochiRecordingKeepsZoom`은 사진 보관함의 최신 격자 사진을 사용합니다. 1배와 핀치 확대 상태를 녹화합니다. 녹화를 종료한 뒤 `Recording complete`, `Save`, `Share`를 확인합니다. iOS 가장자리 스와이프 후 결과 화면이 남는지 확인합니다([UX-059](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-decisions.md#ux-059)). 프레임 검사용 임시 클립은 앱의 `tmp/mochi-recordings`에 남깁니다.
- `testStoreScreenshots`: 스토어 스크린샷용 Editor·Result 화면을 캡처합니다.
- `testRapidLeaveDoesNotCrash`: Editor 이탈 Dialog의 `Leave` 버튼을 연타해도 앱이 크래시하지 않고 같은 사진의 도구 팔레트(`PhotoPreview`)로 복귀하는지 확인합니다(2026-12-02 build 10 #2).
- `testResultBlocksSwipeBack`: Result 화면에서 왼쪽 스와이프 뒤로가기가 화면을 유지하는지 확인합니다.
- `testNavigationButtonsAndExitConfirmation`: 네이티브 뒤로가기와 맨 위로 버튼, 이탈 확인 창의 `Keep editing`·`Leave`를 확인합니다.
- `testSwipeBackPolicy`는 iOS 26의 가장자리 스와이프를 확인합니다([UX-057](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-decisions.md#ux-057)). BasicEdit를 변경하면 스와이프 후 시스템 확인 창이 열립니다. 팔레트에서는 Gallery로 돌아갑니다. Gallery에서는 Home으로 돌아갑니다.

### iOS 26 화면 이동 셸 검증

`core/navigation`의 `NativeNavHost`([ADR-0009](../adr/0009-ios-native-navigation-shell.md), [ADR-0010](../adr/0010-core-navigation-module.md))를 바꾸면 다음을 확인합니다.

- iOS 26 시뮬레이터에서 위 UI 테스트 8개(`testFullFlow`, `testNavigationButtonsAndExitConfirmation`, `testSwipeBackPolicy`, `testBasicEditFlow`, `testMochiEditFlow`, `testMochiRecordingKeepsZoom`, `testRapidLeaveDoesNotCrash`, `testResultBlocksSwipeBack`)를 실행합니다.
- `xcrun simctl io <udid> recordVideo`로 push·pop을 녹화합니다. 유리 버튼, 도구 원과 뒤로가기가 화면과 함께 움직이는지 확인합니다.
- 같은 화면을 10회 이상 열고 닫습니다. pop된 화면 컨트롤러가 남는지 확인합니다. 상주 메모리가 계속 늘어나는지 확인합니다. 2026-12-06 모찌 시뮬레이터 반복 측정값은 약 510~578MB입니다([ADR-0009](../adr/0009-ios-native-navigation-shell.md#verification)).
- 되돌리기 경로는 `xcrun simctl spawn <udid> defaults write com.studioham.icec ICECComposeNavigation -bool YES`로 켭니다.

### 릴리스 빌드

| 환경 | 기기 표시 이름 | 패키지 / Bundle ID | 배포 |
| --- | --- | --- | --- |
| QA | ICEC-QA | com.studioham.icec.qa | Firebase App Distribution APK · TestFlight Internal Only IPA |
| 프로덕션 | ICEC | com.studioham.icec | Google Play AAB · App Store IPA |

QA와 프로덕션은 각각 설치합니다. 두 앱의 홈 화면에서 이름을 확인합니다. QA는 Google 데모 광고 ID를 사용합니다. 프로덕션은 저장소 밖의 운영 광고 설정을 사용합니다. [AdMob 배너 명세](../specs/admob-banner.md#빌드-설정)를 참조합니다.

#### QA 배포

1. GitHub Actions에서 [QA Distribution](../../.github/workflows/qa-distribution.yml)을 엽니다.
2. 브랜치를 `develop`으로 선택합니다.
3. `Both`, `Android` 또는 `iOS`를 선택합니다.
4. `Run workflow`를 누릅니다.
5. 실행 요약에서 선택한 플랫폼의 배포 결과와 빌드 번호를 확인합니다.

Android는 Firebase `ICEC` 프로젝트(`studioham-icec`)의 `ICEC-QA` 앱에 배포합니다. 테스터 그룹 별칭은 `icec-qa`입니다. iOS는 App Store Connect의 `ICEC-QA` 앱에 업로드합니다. 처리 상태가 `VALID`이면 `ICEC QA Internal`에 배정합니다. 실행 번호를 Android `versionCode`와 iOS `CFBundleVersion`에 사용합니다.

GitHub의 `qa` 환경은 `develop` 브랜치만 허용합니다. 다음 설정을 환경에 둡니다.

| 플랫폼 | 변수 | 시크릿 |
| --- | --- | --- |
| Android | `FIREBASE_PROJECT_ID`, `FIREBASE_APP_ID`, `GOOGLE_WORKLOAD_IDENTITY_PROVIDER`, `GOOGLE_SERVICE_ACCOUNT` | `ANDROID_QA_KEYSTORE_BASE64`, `ANDROID_QA_KEYSTORE_PASSWORD` |
| iOS | `IOS_TEAM_ID`, `IOS_QA_PROFILE_NAME`, `ASC_QA_APP_ID`, `ASC_QA_GROUP_ID` | `IOS_QA_CERTIFICATE_BASE64`, `IOS_QA_CERTIFICATE_PASSWORD`, `IOS_QA_PROVISIONING_PROFILE_BASE64`, `ASC_QA_KEY_ID`, `ASC_QA_ISSUER_ID`, `ASC_QA_PRIVATE_KEY_BASE64` |

Android 서명 파일에는 `icec-qa` 별칭을 사용합니다. 다음 빌드도 같은 키로 서명합니다. Firebase 인증은 GitHub OIDC와 QA 프로젝트 서비스 계정을 사용합니다. iOS는 QA Bundle ID용 App Store 프로필을 사용합니다. IPA의 처리 상태와 내부 그룹 배정을 각각 확인합니다.

#### 로컬 패키징

QA APK는 다음 명령으로 빌드하고 검사합니다. 서명을 확인하려면 키스토어 속성 파일을 지정합니다.

```shell
./gradlew :androidApp:verifyQaApk \
  -Picec.qa.keystoreProperties="$HOME/.icec/qa/keystore.properties" \
  -Picec.qa.requireSigned=true
```

프로덕션 AAB는 `:androidApp:bundleRelease`로 빌드합니다. Gradle은 `~/.icec/keystore.properties`에서 `storeFile`, `storePassword`, `keyAlias`, `keyPassword`를 읽습니다. 다른 파일은 `-Picec.keystoreProperties=<경로>`로 지정합니다.

```shell
./gradlew :androidApp:bundleRelease
./gradlew :androidApp:verifyAdMobBundle \
  -Picec.distributionBundle=androidApp/build/outputs/bundle/release/androidApp-release.aab
```

iOS 배포 빌드에는 Xcode, `asc`, Apple Distribution 인증서와 App Store 프로비저닝 프로필이 필요합니다. 다음 명령에 팀 ID와 프로필 이름을 전달합니다.

```shell
tools/build_ios_distribution.sh qa build/distribution/ios-qa TEAM_ID "ICEC QA App Store" BUILD_NUMBER
tools/build_ios_distribution.sh production build/distribution/ios-production TEAM_ID "APP_STORE_PROFILE"
```

기존 QA IPA는 `tools/verify_ios_package.sh qa <IPA 경로>`로 검사합니다. 기존 운영 IPA는 `tools/verify_ios_package.sh production <IPA 경로> <운영 xcconfig 경로>`로 검사합니다.

iOS 제출 버전은 릴리스 브랜치의 `iosApp/Configuration/Config.xcconfig`에 기록합니다. `MARKETING_VERSION`에는 버전을 기록합니다. `CURRENT_PROJECT_VERSION`에는 빌드 번호를 기록합니다. 제출 전에 아카이브와 IPA를 Git 설정과 대조합니다. 운영 심사 전에 개인정보처리방침과 스토어 신고를 확인합니다. [Wiki 제출 규칙](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/release/submission-rules.md)

iOS 1.2.2 (22)는 Xcode 빌드 옵션으로 제출했습니다. 이후 두 값을 Git 설정에 기록했습니다. [PR #89](https://github.com/Studio-Ham/ICEC-KMP/pull/89) · [Wiki 제출 기록](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/release/submissions/1.2.2/README.md)

문서만 변경하거나 Wrapper가 없는 단계에서는 `git diff --check`, 내부 링크, 외부 SSOT 링크와 문서 인덱스를 검증합니다.
