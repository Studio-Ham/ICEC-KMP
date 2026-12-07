# ADR-0011 AdMob을 플랫폼 앱 셸에 연결

> 상태: Accepted
> 결정일: 2026-12-07
> 승인 범위: Android GMA Next-Gen·UMP와 iOS SwiftPM·UMP를 사용한 앱 셸 주입
> 영향 받는 기준: [모듈 경계](../architecture/module-boundaries.md), [플랫폼 기능 경계](../architecture/platform-capabilities.md), [AdMob 배너 명세](../specs/admob-banner.md), [ADR-0003](0003-ios-mlkit-swiftpm-import.md)

## Context

홈, 사진 저장 결과와 모찌 녹화 결과에 배너를 표시하려면 플랫폼 광고 SDK와 동의 양식이 필요합니다. 미디어 편집과 저장은 기기에서 계속 동작해야 합니다. iOS 네이티브와 Compose 내비게이션에서도 같은 위치에 배너를 연결해야 합니다.

## Decision

- Android GMA와 UMP는 `androidApp`이 소유합니다. iOS GMA와 UMP는 `iosApp`이 SwiftPM으로 연결합니다.
- `composeApp`은 표시 위치와 광고 요청 가능 상태를 받습니다. 공통 배너 보관소는 배치별 중복 요청을 제한합니다. 기능 모듈에는 표시 슬롯을 주입합니다.
- `MainViewController`는 iOS 앱 셸의 제공자를 받습니다. 두 내비게이션 호스트는 동일한 화면 연결을 사용합니다.
- Android 앱은 광고를 위해 네트워크 권한을 선언합니다. ML Kit 사용 통계를 보내는 Google DataTransport CCT 백엔드 등록은 병합 매니페스트에서 제거합니다.

## Verification

- 공통 테스트에서 광고 요청 조건과 폐기를 확인합니다.
- Android 병합 매니페스트에서 광고 권한과 CCT 백엔드 등록을 확인합니다.
- iOS에서는 SwiftPM 링크와 두 내비게이션 호스트를 확인합니다.
