# ADR-0011: AdMob을 플랫폼 앱 셸에 연결

> 상태: Accepted
> 결정일: 2026-12-07
> 승인 범위: Android GMA Next-Gen·UMP와 iOS SwiftPM·UMP를 사용한 앱 셸 주입
> 영향 받는 기준: [모듈 경계](../architecture/module-boundaries.md)와 [플랫폼 기능 경계](../architecture/platform-capabilities.md).
>
> 관련 문서: [AdMob 배너 명세](../specs/admob-banner.md)와 [ADR-0003](0003-ios-mlkit-swiftpm-import.md).

> 1.3.0 구현 보충: [PR #97](https://github.com/Studio-Ham/ICEC-KMP/pull/97) 이후 Android는 기본 CCT 등록을 제거하고 `CrashlyticsBackendFactory`를 등록합니다. 이 백엔드는 `FIREBASE_CRASHLYTICS_REPORT`만 전달합니다. ML Kit 통계는 계속 차단합니다. [품질 전략](../development/quality.md)을 참조합니다.

## Context

홈, 사진 저장 결과와 모찌 녹화 결과는 플랫폼 광고 SDK와 동의 양식을 사용합니다. 미디어 편집과 저장은 기기에서 실행합니다. iOS의 두 화면 이동 호스트에 같은 배너 배치를 연결합니다.

## Decision

- Android GMA와 UMP는 `androidApp`이 소유합니다. iOS GMA와 UMP는 `iosApp`이 SwiftPM으로 연결합니다.
- `composeApp`은 배치와 표시 조건을 관리합니다. `BannerInventory`는 요청 가능 상태를 추적합니다. 이 객체는 배치별 중복 요청을 제한합니다. `composeApp`이 기능 모듈에 표시 슬롯을 주입합니다.
- `MainViewController`는 iOS 앱 셸의 제공자를 받습니다. 두 내비게이션 호스트는 동일한 화면 연결을 사용합니다.
- Android 앱은 광고를 위해 네트워크 권한을 선언합니다. ML Kit 사용 통계를 보내는 Google DataTransport의 기본 CCT 등록은 병합 매니페스트에서 제거합니다.

## Verification

- `BannerInventoryTest`에서 광고 요청 조건, 중복 요청과 폐기를 확인합니다.
- Android 병합 매니페스트에서 네트워크 권한과 `CrashlyticsBackendFactory` 등록을 확인합니다. 기본 CCT 등록이 제거됐는지 확인합니다. QA AAB에서 `AD_ID` 권한이 제거됐는지 확인합니다.
- SwiftPM으로 iOS 프레임워크를 링크합니다. 두 화면 이동 호스트에서 배너 위치를 확인합니다.
- 배치와 채널별 검증은 [AdMob 명세](../specs/admob-banner.md#검증-기준)를 따릅니다.
