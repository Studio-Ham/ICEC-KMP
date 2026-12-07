# ADR-0010: 화면 이동 구조를 core/navigation 모듈로 분리

> 상태: Accepted
> 결정일: 2026-12-06
> 승인일: 2026-12-06. 사용자가 모듈 구조를 승인했습니다. 승인 범위는 모듈 책임, 의존 규칙과 feature 호출 방식입니다.
> 대체 대상: 없음. [ADR-0009](0009-ios-native-navigation-shell.md)의 결정은 유지합니다. 셸의 위치만 `composeApp` `iosMain`에서 `core/navigation` `iosMain`으로 옮깁니다.
> 영향 받는 Architecture v1 기준: [모듈 경계](../architecture/module-boundaries.md), [애플리케이션 아키텍처](../architecture/application-architecture.md)(Navigation), [UI 구현 기준](../development/ui-implementation.md) 9절, [품질 전략](../development/quality.md)
> 기준 원본: Issue #83

## Context

ADR-0009를 적용한 시점에는 화면 이동 코드가 `composeApp`에 있었습니다.

1. back stack 규칙(`push`, `pop`, `replace`)과 화면 비교 계산(`keptDepth`)은 Route를 몰라도 되는 범용 로직입니다.
2. `NavDisplay` 호스트, iOS 26 `UINavigationController` 셸과 화면별 `ViewModelStore` 관리는 플랫폼 호스트입니다.
3. Route 8개, Route별 화면 연결(`RouteContent`)과 앱 흐름(`startOver`, `popToGallery`)은 제품 흐름입니다.

두 종류의 코드는 변경 이유가 다릅니다. 호스트는 플랫폼 변화(iOS 26 UIKit) 때문에 바뀝니다. Route와 흐름은 제품 UX 때문에 바뀝니다. 같은 모듈에 있으면 셸을 바꾸는 변경이 Route와 앱 조립 코드에 닿습니다.

feature 모듈은 이미 Route를 모릅니다. 화면은 `onSaved`, `onExit` 같은 사건 콜백만 내보냅니다. 이 경계는 유지합니다.

## Options

### 선택지 1: `composeApp`에 그대로 둡니다

- 모듈 수가 그대로입니다.
- 호스트 변경과 흐름 변경이 계속 같은 모듈에 섞입니다. `MutableList<Route>`를 그대로 넘기므로 화면 연결 코드가 back stack을 임의로 바꿀 수 있습니다.

### 선택지 2: Route까지 `core/navigation`으로 옮깁니다

- feature가 `navigator.push(Route.X)`를 직접 부를 수 있습니다.
- 모든 feature가 전체 Route 목록에 묶입니다. `Route.Editor`가 `FaceBounds`를 가지므로 core가 platform에 의존합니다. feature 사이 간접 의존이 생깁니다.

### 선택지 3: 화면 수명은 앱이 관리하고, 호스트는 제거 콜백만 내보냅니다

- `core/navigation`이 lifecycle-viewmodel에 의존하지 않습니다.
- 두 호스트가 "항목이 정말 제거된 시점"을 정확히 내보내야 합니다. 전환 종료, 스와이프 취소와 Compose 장면 정리 순서가 앱으로 새어 나옵니다. 같은 Route가 두 번 있으면 항목 ID가 따로 필요합니다.

### 선택지 4: 범용 화면 이동과 화면 수명만 `core/navigation`으로 옮깁니다

- 호스트와 back stack 규칙은 core에, Route와 흐름은 앱에 둡니다.
- Gradle 모듈이 하나 늘고 제네릭 키 `K`가 생깁니다.

## Decision

**선택지 4**를 선택합니다. 공통 화면 이동과 앱 흐름을 분리합니다. 기존 feature 경계를 유지합니다.

1. **`core/navigation`의 책임**: 화면 이동과 스택 위 화면의 수명입니다. Route와 화면은 모릅니다.
   - `Navigator<K>`가 back stack을 관리합니다. `push`, `pop`, `replace`, `popTo`는 요청한 화면(`from`)이 맨 위일 때만 적용합니다. `pop`과 `popTo`는 root 항목을 제거하지 않습니다. 외부에는 읽기 전용 `backStack`을 제공합니다.
   - `trimTo`는 `internal`입니다. 네이티브 스와이프가 끝난 뒤 호스트만 부릅니다.
   - `ComposeNavHost`는 Navigation 3 호스트입니다. Android, iOS 26 미만과 iOS 26 이상 되돌리기 경로에서 사용합니다.
   - `NativeNavHost`: iOS 26 이상의 `UINavigationController` 호스트입니다(ADR-0009).
   - 두 호스트는 화면 항목마다 `ViewModelStore`를 만들고, 항목이 정말 사라진 뒤 정리합니다.
   - `BackGesture`: 네이티브 호스트의 화면별 스와이프 정책 타입(`Screen`, `Edge`, `EdgeAndFullScreen`)입니다.
   - `LocalEntrySettled`: 화면 전환이 끝났는지 알려 줍니다. 네이티브 호스트에서는 항상 참입니다.
2. **`composeApp`의 책임**: 어디로 이동하는지입니다.
   - `Route.kt`: Route 목록과 `Route.backGesture`(UX-057 표)입니다.
   - `App.kt`: `RouteContent`(Route별 화면, DI, 콜백 연결)와 앱 흐름(`popToGallery`, `startOver`)입니다.
   - `RouteContent`가 `LocalEntrySettled`를 designsystem의 `LocalNativeGlassEnabled`에 한 줄로 연결합니다.
   - iOS 진입점(`MainViewController`)은 `ICECComposeNavigation` 설정을 읽습니다. 이 설정과 OS의 유리 지원 여부에 따라 호스트를 선택합니다.
3. **feature의 호출 방식**: feature는 화면 이동을 호출하지 않습니다. ViewModel은 `Effect`로 일어난 일을 내보냅니다. 화면은 사건 콜백(`onSaved`, `onExit`)을 부릅니다. `composeApp`이 콜백을 `Navigator` 조작에 연결합니다. 시스템 뒤로가기는 feature가 `NavigationBackHandler`로 받습니다.
4. **의존 규칙**:
   - `core/navigation`은 feature, platform과 designsystem에 의존하지 않습니다. compose, navigation3와 lifecycle-viewmodel의 그릇 타입(`ViewModelStore`, `ViewModelStoreOwner`)만 씁니다.
   - feature는 `core/navigation`과 Route에 의존하지 않습니다.
   - `UINavigationController`와 화면 이동 delegate는 `core/navigation`의 `iosMain`이 관리합니다. iOS 앱 진입점에는 `UIViewController`를 제공합니다.
   - `composeApp`은 navigation3에 직접 의존하지 않습니다.

## Consequences

### 긍정적 영향

- 호스트 변경은 `core/navigation`에서, 흐름 변경은 `composeApp`에서 끝납니다.
- 화면 연결 코드는 보호된 조작만 쓸 수 있습니다. back stack을 직접 비우거나 자를 수 없습니다.
- back stack 규칙은 Route 없이 `NavigatorTest`로 확인합니다. 앱 흐름은 `BackStackTest`로 따로 확인합니다.
- feature 코드는 바뀌지 않습니다.

### 비용과 위험

- Gradle 모듈이 하나 늘어납니다.
- 키는 `equals`로 비교합니다. Route는 data class 또는 object여야 합니다.
- `NativeNavHost`의 `content`가 호스트나 컨트롤러를 캡처하면 Kotlin–Objective-C 참조 순환으로 pop된 화면이 남습니다(ADR-0009). 이 규칙은 코드 주석과 이 ADR로만 지킵니다.
- 앱은 `NativeNavHost` 객체를 컨트롤러와 같은 기간 동안 보관해야 합니다. UIKit은 delegate를 약하게 참조합니다.

## Verification

- `NavigatorTest`(`core/navigation`): 맨 위 화면 검사, root 유지, `popTo`, `trimTo`, `keptDepth`.
- `BackStackTest`(`composeApp`): 모자이크·기본 편집·모찌 흐름, `다른 사진 선택`(`popToGallery`), Result의 `startOver`.
- `./gradlew spotlessApply spotlessCheck assembleDebug test allTests`.
- [ADR-0009의 iOS UI 테스트 8개](0009-ios-native-navigation-shell.md#verification)는 iOS 27.0 시뮬레이터(iPhone 18 Pro, Xcode 27.0)에서 통과했습니다. 당시 환경에는 iOS 26.4 런타임이 없었습니다. ADR-0010 적용 후 iOS 26.x 실행은 `NOT VERIFIED`입니다.
- `BackStackTest.everyRouteFollowsTheSwipeTable`: `Route.backGesture`가 UX-057 표와 같습니다.
- 의존 확인: feature의 `build.gradle.kts`에 `projects.core.navigation`이 없습니다. `core/navigation/build.gradle.kts`에 `projects.*` 의존이 없습니다.
