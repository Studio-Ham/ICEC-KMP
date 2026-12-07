# Architecture v1

> 상태: Accepted
> SSOT: Git Repository
> 승인일: 2026-09-08
> 이관 검토일: 2026-09-10

## 목표

- 실제 동작하는 Android/iOS 제품을 완성하면서 KMP 플랫폼 경계, 네이티브 연동, 온디바이스 ML, 성능 측정, 테스트 자동화와 CI를 명시적인 결과물로 관리합니다.
- 최신 기술의 채택 자체보다 해결하려는 문제와 트레이드오프를 기록하고 빌드, 테스트와 성능 결과로 검증합니다.
- 빠른 출시보다 기술 실험의 근거와 재현 가능한 포트폴리오 결과를 우선합니다.

## 플랫폼과 UI

- Kotlin Multiplatform으로 Android와 iOS를 지원합니다.
- Home, Gallery, FaceAnalysis, Editor, Result의 제품 UI는 Compose Multiplatform으로 최대한 공통 구현합니다.
- iOS 최소 지원 버전은 ML Kit iOS 지원 하한에 맞춰 15.5 이상으로 둡니다.
- Native interop은 승인된 화면 이동 호스트와 플랫폼 컨트롤에 사용합니다. 플랫폼 SDK 경계는 [모듈 경계](module-boundaries.md)를 따릅니다.
- iOS 26 이상에서 일부 내비게이션 컨트롤에 Liquid Glass를 적용하고 iOS 15.5~25에서는 같은 기능의 일반 스타일로 폴백합니다.
- iOS 26 이상의 기본 화면 이동 호스트는 `UINavigationController`를 사용합니다. 각 화면은 별도 `ComposeUIViewController`에서 표시합니다. 화면 UI와 back stack은 공통 코드에 둡니다([ADR-0009](../adr/0009-ios-native-navigation-shell.md), [ADR-0010](../adr/0010-core-navigation-module.md)).

## 핵심 원칙

- 제품 요구사항은 ICEC LLM Wiki의 PRD가 소유합니다.
- 플랫폼 구현은 인터페이스와 명확한 모듈 경계 뒤에 둡니다.
- ViewModel과 feature가 `Bitmap`, `UIImage`, `CGImage` 같은 네이티브 타입에 직접 의존하지 않게 합니다.
- 기술 결정과 트레이드오프는 ADR로 기록합니다.
- 위험도가 높은 interop과 성능 요소는 구현 범위를 작게 나누고 각 단계에서 검증합니다.
- 추상화와 모듈은 책임 분리, 의존성 경계 또는 테스트 격리라는 실제 목적이 있을 때 추가합니다.

## 현재 단계

Architecture v1은 승인되었습니다. 2026-11-17 Project Bootstrap으로 Android·iOS에서 실행되는 최소 골격을 만들었습니다([ADR-0002](../adr/0002-android-app-module.md)). 별도의 iOS ML Kit 선행 검증 단계는 두지 않으며, 해당 연동은 실제 기능 구현 과정에서 검증합니다.

Architecture v1의 경계나 핵심 기술 선택을 변경할 때는 [ADR](../adr/README.md)을 먼저 작성하고 관련 현재 기준 문서를 함께 갱신합니다.

- 2026-12-06: iOS 26 이상의 화면 이동 호스트를 `UINavigationController` 셸로 바꾼 결정은 [ADR-0009](../adr/0009-ios-native-navigation-shell.md)에 기록했습니다. Android와 iOS 26 미만은 `NavDisplay`를 유지합니다.
- 2026-12-06: 화면 이동 호스트와 back stack 규칙을 `core/navigation` 모듈로 분리한 결정은 [ADR-0010](../adr/0010-core-navigation-module.md)에 기록했습니다.
- 2026-11-06: 별도 `FaceAnalysis` Route 도입 및 기존 `feature/editor` 모듈 내 역할 분리는 [ADR-0001](../adr/0001-face-analysis-route.md)에 기록했습니다. 원본 UX 결정 [UX-037](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-decisions.md#ux-037)을 반영한 후속 설계이며, 앱 구현 완료를 뜻하지 않습니다.
