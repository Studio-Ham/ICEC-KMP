# 애플리케이션 아키텍처

> 상태: Accepted
> SSOT: Git Repository
> 최종 검토일: 2026-12-06

## 상태 관리

- 화면 상태는 UDF 기반 MVVM/MVI 스타일로 관리합니다.
- UI는 사용자 의도를 `Action`으로 전달하고 ViewModel은 하나의 `UiState`를 갱신합니다.
- 저장 완료, 오류 안내, 화면 이동처럼 지속할 필요가 없는 동작은 `Effect`로 분리합니다.
- ViewModel은 기본적으로 `commonMain`에 두고 플랫폼 API는 추상화된 계약을 통해 호출합니다.
- 사용자 의도나 상태 전이를 나타낼 가치가 있는 입력만 `Action`으로 정의합니다.
- 각 화면의 `Action → State → Effect` 흐름은 공통 단위 테스트로 검증할 수 있어야 합니다.
- 예외: 모찌 탄성 복원은 60/120fps 물리·메쉬 버퍼를 `UiState` 밖의 시뮬레이션 상태에 둡니다. 화면은 draw phase에서 그 버퍼를 읽습니다. 프레임 루프는 물리가 활성이고 포그라운드일 때만 실행합니다([ADR-0006](../adr/0006-mochi-elastic-architecture.md), `Accepted`).

```kotlin
sealed interface EditorAction {
    data class FaceClicked(val id: FaceId) : EditorAction
    data object ClearAllClicked : EditorAction
    data object SaveClicked : EditorAction
}

data class EditorUiState(
    val faces: List<FaceUiModel>,
    val isSaving: Boolean,
)

sealed interface EditorEffect {
    data object Saved : EditorEffect
    data class ShowError(val error: EditorError) : EditorEffect
}
```

## Navigation

- 화면 이동은 두 모듈로 나눕니다([ADR-0010](../adr/0010-core-navigation-module.md)).
  - `core/navigation`은 어떻게 이동하는지와 스택 위 화면의 수명을 맡습니다. Route와 화면은 모릅니다.
  - `composeApp`은 어디로 이동하는지를 맡습니다. Route 목록(`Route.kt`), Route별 화면 연결(`App.kt`의 `RouteContent`)과 앱 흐름(`popToGallery`, `startOver`)을 둡니다.
- `Navigator<Route>`가 유일한 화면 이동 상태입니다. 외부에는 읽기 전용 `backStack`만 공개합니다.
- 호스트는 두 가지입니다.
  - `ComposeNavHost`: Navigation 3 `NavDisplay`. Android와 iOS 26 미만이 씁니다.
  - `NativeNavHost`: iOS 26 이상의 `UINavigationController` 셸([ADR-0009](../adr/0009-ios-native-navigation-shell.md)). 변경된 위쪽 항목만 새 `ComposeUIViewController`로 만듭니다(`keptDepth`). 네이티브 스와이프로 끝난 pop은 호스트가 `Navigator`에 다시 씁니다. 전환 중에 들어온 변경은 전환이 끝난 뒤 반영합니다.
- 두 호스트는 화면 항목마다 `ViewModelStore`를 둡니다. pop된 항목의 ViewModel은 전환이 끝난 뒤 정리합니다.
- 가장자리·화면 전체 스와이프는 [UX-057](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-decisions.md#ux-057) 표를 따릅니다. `composeApp`이 `Route.backGesture`로 화면별 정책을 선언합니다. 자체 `NavigationBackHandler`가 있는 BasicEdit, Editor, MochiEdit와 Result는 `BackGesture.Screen`입니다.
- `ICECComposeNavigation` 기본값을 켜면 iOS 26 이상도 `ComposeNavHost` 경로를 씁니다. 이 값은 되돌리기용입니다.
- feature는 화면 이동을 호출하지 않습니다. ViewModel은 `Effect`로 일어난 일을 내보냅니다. 화면은 사건 콜백(`onSaved`, `onExit`)을 부릅니다. `RouteContent`가 콜백을 `Navigator` 조작에 연결합니다.
- `Navigator`의 조작(`push`, `pop`, `replace`, `popTo`)은 요청한 화면이 맨 위일 때만 적용합니다.
- 뒤로가기는 root인 `Home`을 제거하지 않습니다.
- 이 규칙은 비활성 route의 중복 콜백이나 `나가기` 연타로 back stack이 비는 문제를 막습니다. back stack이 비면 `NavDisplay`가 `backstack cannot be empty` 예외를 던집니다.
- `NavigatorTest`(`core/navigation`)가 맨 위 화면 검사, 중복 이동 무시와 root 유지를 검증합니다. `BackStackTest`(`composeApp`)가 앱 흐름을 검증합니다.
- 정상 흐름은 `Home → Gallery → PhotoPreview(도구 팔레트)`입니다. 팔레트에서 `BasicEdit → Result` 또는 `FaceAnalysis → Editor → Result`로 갈라집니다([ADR-0005](../adr/0005-basic-photo-edit.md)).
- 팔레트의 `모자이크`는 팔레트 위에 `FaceAnalysis`를 쌓아 얼굴 검출을 수행합니다. 검출된 얼굴이 있으면 `FaceAnalysis`를 `Editor`로 교체합니다. 분석 뒤로가기와 Editor `나가기`는 팔레트로, `다른 사진 선택`은 Gallery로 돌아갑니다(2026-12-02 build 10 #2). `편집`은 팔레트 위에 `BasicEdit`를 쌓습니다.
- 팔레트의 `모찌`는 팔레트 위에 `MochiEdit`를 쌓습니다. 칠한 영역이 없고 활성 녹화도 없으면 뒤로가기가 Dialog 없이 팔레트로 돌아갑니다. 칠한 영역이 있거나 녹화가 준비·진행·마무리 중이면 상단·시스템 뒤로가기가 `ExitDialog`를 엽니다. `나가기`는 녹화를 중단·삭제하고 팔레트로 돌아갑니다. `계속 편집`은 Dialog만 닫고 녹화를 유지합니다. `MochiEdit`는 `Result`로 이동하지 않습니다([ADR-0006](../adr/0006-mochi-elastic-architecture.md), [ADR-0008](../adr/0008-mochi-clip-save-and-share.md), `Accepted`).
- 모찌 녹화 결과는 Route가 아니라 `MochiEdit` 위의 전체 화면 오버레이입니다. 결과 오버레이에서 MP4를 기기 사진 보관함에 저장(`저장` → `저장됨`)하거나 시스템 공유 시트로 공유할 수 있습니다. `닫기`는 결과 오버레이를 닫고 임시 클립을 삭제한 뒤 같은 `MochiEdit`로 돌아갑니다. 이미 사진 보관함에 저장한 사본은 유지합니다. iOS 스와이프는 결과 오버레이에서 아무 일도 하지 않습니다. Android 시스템 뒤로가기는 `닫기`와 같지만, 저장하지 않은 클립이면 삭제를 먼저 확인합니다([UX-059](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-decisions.md#ux-059)).
- 얼굴이 없거나 분석에 실패·시간 초과한 경우에는 각각 `NoFaceDetected`, `AnalysisFailed`, `AnalysisTimeout` 화면으로 이동합니다. 오류·시간 초과 화면은 같은 사진 재분석과 `다른 사진 선택`(이전 Gallery 탐색 위치 복귀)을 지원합니다.
- 분석 중과 복구 화면의 상단·시스템 뒤로가기는 같은 사진의 팔레트로 돌아갑니다(2026-12-02 build 10 #2). 분석 동작은 Editor의 편집 상태와 구분합니다.
- 기존 `feature/editor` 모듈에서 PhotoPreview, BasicEdit, FaceAnalysis, Editor와 MochiEdit Route를 함께 관리하되 화면·상태 책임을 분리합니다([ADR-0005](../adr/0005-basic-photo-edit.md), [ADR-0006](../adr/0006-mochi-elastic-architecture.md)). 별도 feature 모듈 분리는 실제 필요가 확인되면 ADR로 결정합니다.
- 기본 분석·교체 구조는 [UX-037](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-decisions.md#ux-037)과 [UX-038](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-decisions.md#ux-038)에 맞춘 [ADR-0001](../adr/0001-face-analysis-route.md)을 따릅니다. 다만 2026-12-02 build 10 #2에 따라 모자이크 경로의 분석 뒤로가기와 Editor `나가기`는 Gallery 대신 같은 사진의 `PhotoPreview`로 돌아가며, 명시적 `다른 사진 선택`만 Gallery 이전 위치로 돌아갑니다([ADR-0005](../adr/0005-basic-photo-edit.md) 2026-12-02 변경).
- 화면 이동은 `UiState`에 저장하지 않고 일회성 `Effect` 또는 네비게이션 이벤트로 전달합니다.
- 화면은 서로 직접 참조하지 않고 애플리케이션의 네비게이션 조립을 통해 연결합니다.

## Dependency Injection

- 의존성 주입은 Metro를 사용합니다.
- 플랫폼 독립 계약과 Android/iOS 구현은 Metro 그래프에서 조립합니다.
- ViewModel은 constructor injection을 기본으로 하며 플랫폼 구현에 직접 의존하지 않습니다.
- 초기에는 `@DependencyGraph`, `@Inject`, `@Provides`와 명시적인 그래프 구성을 우선합니다.
- `@ContributesBinding`과 scope aggregation은 멀티모듈 규모에서 실제 필요가 확인된 뒤 도입합니다.
- iOS 빌드와 플랫폼 구현 조립은 정식 구현 과정에서 검증하고 결과를 관련 Spec 또는 ADR에 기록합니다.
