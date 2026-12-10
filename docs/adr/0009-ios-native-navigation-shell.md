# ADR-0009: iOS 26 네이티브 화면 이동 셸

> 상태: Accepted
> 결정일: 2026-12-06
> 승인일: 2026-12-06. 사용자가 Wiki [UX-057](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-decisions.md#ux-057)을 승인했습니다. Figma iOS Adaptive 예시 8개와 이 구조의 구현·배포도 승인했습니다.
> 대체 대상: 없음. [애플리케이션 아키텍처](../architecture/application-architecture.md)의 "공통 네비게이션은 Navigation 3를 사용합니다"를 iOS 26 이상에서 한정합니다.
> 영향 받는 Architecture v1 기준: [Architecture v1 개요](../architecture/overview.md)(플랫폼과 UI).
>
> [애플리케이션 아키텍처](../architecture/application-architecture.md)(Navigation).
>
> [모듈 경계](../architecture/module-boundaries.md)(`composeApp` `iosMain`).
>
> [UI 구현 기준](../development/ui-implementation.md) 9절.
>
> [품질 전략](../development/quality.md).
> 개정: 2026-12-06 [ADR-0010](0010-core-navigation-module.md)이 셸을 `core/navigation`의 `NativeNavHost`로 옮겼습니다. 아래의 결정과 검증에는 당시 코드 이름을 사용합니다. 현재 코드 이름과 책임은 ADR-0010에서 확인합니다.
> 정책 개정: [UX-059](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-decisions.md#ux-059)가 모찌 영상 결과의 스와이프를 차단합니다. 현재 동작은 [모찌 Spec](../specs/mochi-elastic.md#1-화면과-back-stack)에서 확인합니다.
> 기준 원본: [UX-057](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-decisions.md#ux-057) · [iOS 26 화면 이동 표](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-overview.md#ios-navigation) · Issue #81

## Context

iOS 26 이상에서 뒤로가기, 갤러리 맨 위로, 편집 분기 도구 원과 모찌 이력 캡슐은 네이티브 Liquid Glass(`UIGlassEffect`)를 씁니다. 이 유리는 `UIKitView` 오버레이로 Compose 위에 놓입니다.

1. 기존 `NavDisplay`는 `ComposeUIViewController` 하나에 모든 화면을 그렸습니다. 화면 전환에는 Compose 애니메이션을 썼습니다.
2. UIKit 오버레이는 Compose 전환 애니메이션을 따라가지 못했습니다. TestFlight `1.2.2(16)`의 사용자 보고 1·2·3번에 이 현상이 기록됐습니다.
3. 임시 해결로 `LocalNativeGlassEnabled`와 `SettledGlass`가 전환 중 Compose 모양 유리를 그렸습니다. 이 방법은 화면마다 두 표현을 유지해야 하고, 전환 중 유리 질감이 달라집니다.
4. Apple 문서와 사례에서 네이티브 유리가 화면 이동을 따라가는 방법은 화면마다 `UIViewController`를 두고 `UINavigationController`가 push·pop하는 것입니다.
5. UX-057은 iOS 26의 가장자리 스와이프, 화면 전체 스와이프와 시스템 확인 창 정책을 화면별로 확정했습니다. 현재 상단 디자인은 유지합니다.

제약은 다음과 같습니다.

- Android와 iOS 26 미만의 동작을 바꾸지 않습니다.
- 화면 UI, ViewModel과 back stack 규칙(`BackStackTest`)은 공통 코드에 둡니다.
- 비공개 UIKit API와 새 의존성을 쓰지 않습니다.
- 기존 유리 코드는 대체 조건이 확인될 때까지 유지합니다.

## Options

### 선택지 1: 현재 구조 유지 (`NavDisplay` + 전환 중 Compose 모양 유리)

- 변경이 없습니다.
- 전환 중 유리 질감이 달라집니다. 새 유리 위치마다 두 표현을 만들어야 합니다.

### 선택지 2: SwiftUI `NavigationStack` 셸

- `iosApp`이 화면 이동을 소유합니다.
- back stack이 Swift와 Kotlin에 나뉩니다. SKIE 같은 브리지 의존성이나 Swift 상태 동기화 코드가 필요합니다. `BackStackTest`가 iOS 동작을 덮지 못합니다.

### 선택지 3: `composeApp` `iosMain`의 `UINavigationController` 셸

- Kotlin `backStack`이 유일한 상태로 남습니다. 셸은 그 상태를 `UINavigationController`에 반영합니다.
- 화면마다 `ComposeUIViewController`가 하나씩 생깁니다. 화면 수만큼 Compose 장면 비용이 늘어납니다.
- Kotlin과 Objective-C 사이 참조 순환을 피해야 합니다.

## Decision

승인 당시 **선택지 3**을 선택했습니다. 화면 코드를 공통으로 유지합니다. 화면 이동 상태는 한 곳에서 관리합니다. 새 의존성은 없습니다.

1. **진입점**: `MainViewController()`는 `isLiquidGlassAvailable`이 참이고 `ICECComposeNavigation` 기본값이 거짓일 때 `NativeNavigationShell`을 씁니다. 그 밖에는 기존 `ComposeUIViewController { App(graph) }`를 씁니다. 셸은 하나만 만들고 다시 요청되면 같은 셸을 돌려줍니다.
2. **상태 소유**: `backStack`(`mutableStateListOf<Route>`)이 유일한 화면 이동 상태입니다. 셸은 `snapshotFlow`로 변경을 받습니다. `keptDepth`만큼 아래 항목을 유지하고 나머지 화면 컨트롤러를 새로 만들어 `setViewControllers`로 반영합니다.
3. **전환 중 변경**: 전환 중에 들어온 변경은 `transitionCoordinator` 완료 뒤 다음 메인 루프에서 반영합니다. `navigationController:didShowViewController:`도 끝에서 다시 반영합니다.
4. **스와이프 결과**: 네이티브 스와이프로 끝난 pop은 `didShow`에서 `backStack`을 같은 깊이로 줄입니다.
5. **화면 공유**: `App.kt`의 `RouteContent(route, backStack, graph)`가 8개 Route의 화면과 콜백을 소유합니다. `NavDisplay`와 셸이 같은 함수를 씁니다.
6. **ViewModel 범위**: 화면 항목마다 `ViewModelStore`를 만들고 `LocalViewModelStoreOwner`로 제공합니다. pop된 항목은 전환이 끝난 뒤 `store.clear()`로 정리합니다.
7. **상단 바**: 네이티브 내비게이션 바는 숨깁니다. 화면은 승인된 Compose 상단 바를 그대로 그립니다(UX-057).
8. **스와이프 정책 (UX-057)**:
   - 가장자리 스와이프는 Gallery, PhotoPreview와 FaceAnalysis에서만 네이티브 pop을 시작합니다.
   - BasicEdit, Editor, MochiEdit와 Result의 가장자리 스와이프는 화면의 `NavigationBackHandler`로 전달합니다. CMP 1.12의 `UIKitBackGestureRecognizer`가 이 제스처를 전달합니다. 화면별 동작은 [Wiki의 화면 이동 표](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-overview.md#ios-navigation)를 따릅니다.
   - 화면 전체 스와이프(`interactiveContentPopGestureRecognizer`)는 Gallery와 FaceAnalysis에서만 켭니다. 이 속성은 `respondsToSelector`로 확인한 뒤 공개 KVC 이름으로 읽습니다.
   - 셸의 제스처 delegate는 다른 전환 중에 스와이프를 거부합니다.
9. **이탈 확인**: iOS 26 이상에서 `ExitDialog`는 `SystemConfirmDialog`(어두운 `UIAlertController`)를 씁니다. `나가기`는 destructive, `계속 편집`은 cancel입니다. 전환 중에는 전환이 끝난 뒤 표시합니다. 표시할 수 없으면 취소로 처리해 다음 뒤로가기에서 다시 묻습니다.
10. **메모리**: 화면 컨트롤러의 Compose 내용 lambda는 지역 값만 캡처합니다. pop된 항목을 정리하면 `GC.schedule()`을 요청합니다.
11. **되돌리기**: `defaults write com.studioham.icec ICECComposeNavigation -bool YES`로 기존 `NavDisplay` 경로를 켤 수 있습니다. 이 경로의 `SettledGlass`와 Compose 모양 유리는 iOS 26 미만 폴백 정리 전까지 유지합니다.

## Consequences

### 긍정적 영향

- 네이티브 유리 버튼, 도구 원과 이력 캡슐이 시스템 push·pop 애니메이션과 함께 움직입니다. 전환 중 잔상이 없습니다.
- 화면 이동 규칙과 `BackStackTest`는 공통 코드에 남습니다. Android와 iOS 26 미만은 바뀌지 않습니다.
- 새 유리 위치를 추가할 때 전환 중 대체 표현이 필요하지 않습니다.
- 시스템 확인 창과 스와이프가 iOS 26 기본 동작을 따릅니다.

### 비용과 위험

- CMP 1.12는 컨트롤러가 창에서 빠지면 Compose 장면을 정리합니다. 다른 화면에 덮인 화면은 돌아올 때 다시 구성합니다. `remember` 상태는 사라지고 `rememberSaveable`과 ViewModel 상태만 남습니다.
- Kotlin/Native는 Kotlin과 Objective-C 사이 참조 순환을 수거하지 않습니다. 컨트롤러 lambda가 셸이나 항목을 캡처하면 pop된 화면이 남습니다. 이 규칙은 코드 주석과 이 ADR로만 지킵니다.
- 모찌 반복 진입·이탈 시 메모리는 약 510~578MB에서 멈추고 정리 뒤 487MB로 내려갑니다. 기존 `NavDisplay` 경로는 약 518MB였습니다. 실기기 측정은 `NOT VERIFIED`입니다.
- `interactiveContentPopGestureRecognizer`는 iOS 26 SDK 헤더의 공개 속성이지만 Kotlin 바인딩이 없어 KVC로 읽습니다. 속성이 없으면 조용히 건너뜁니다.
- 화면 이동 제스처와 편집 제스처의 경합, 확인 창의 실제 접근성은 실기기 검증이 필요합니다(`NOT VERIFIED`).

### 후속 작업

- iOS 26 미만 지원을 정리할 때 `SettledGlass`, `LocalNativeGlassEnabled`와 Compose 모양 유리의 삭제 여부를 새 ADR 또는 이 ADR 개정으로 결정합니다.
- 실기기에서 메모리, 스와이프 경합과 VoiceOver 순서를 확인한 뒤 이 ADR의 `NOT VERIFIED` 항목을 갱신합니다.

## Verification

아래는 ADR-0009 당시의 검증 기록입니다. 모듈 분리 이후의 검증은 [ADR-0010](0010-core-navigation-module.md#verification)에 기록합니다.

- 공통 단위 테스트: `BackStackTest.nativeShellKeepsOnlyTheUnchangedBottomScreens`(`keptDepth`), 기존 맨 위 route 검사와 `Home` 유지.
- iOS 단위 테스트: `NavigationGlassViewTest.glassIsSmallerThanTheTouchTarget`(뒤로가기 36pt, 맨 위로 44pt, 48pt 터치 영역 가운데).
- iOS UI 테스트(`IcecFlowUITests`, iPhone 17 Pro, iOS 26.4 시뮬레이터): `testFullFlow`, `testNavigationButtonsAndExitConfirmation`, `testSwipeBackPolicy`, `testBasicEditFlow`, `testMochiEditFlow`, `testMochiRecordingKeepsZoom`, `testRapidLeaveDoesNotCrash`, `testResultBlocksSwipeBack`.
- `testSwipeBackPolicy`: BasicEdit 회전 → 가장자리 스와이프 → 시스템 확인 창 → `Keep editing` → `Back` → `Leave`, 팔레트 스와이프 → Gallery, Gallery 스와이프 → Home.
- 메모리 측정: 모찌 10회 진입·이탈 후 pop된 컨트롤러 생존 0/10, 상주 메모리 상한 확인.
- 시뮬레이터 30fps 화면 녹화: push·pop 중 유리 버튼, 도구 원과 뒤로가기의 잔상 없음.
- TestFlight `1.2.2(20)` 실기기 확인(`NOT VERIFIED`): 스와이프 경합, 확인 창, VoiceOver 순서와 메모리.
