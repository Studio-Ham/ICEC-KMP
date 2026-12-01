# 애플리케이션 아키텍처

> 상태: Accepted
> SSOT: Git Repository
> 최종 검토일: 2026-12-01

## 상태 관리

- 화면 상태는 UDF 기반 MVVM/MVI 스타일로 관리합니다.
- UI는 사용자 의도를 `Action`으로 전달하고 ViewModel은 하나의 `UiState`를 갱신합니다.
- 저장 완료, 오류 안내, 화면 이동처럼 지속할 필요가 없는 동작은 `Effect`로 분리합니다.
- ViewModel은 기본적으로 `commonMain`에 두고 플랫폼 API는 추상화된 계약을 통해 호출합니다.
- 사용자 의도나 상태 전이를 나타낼 가치가 있는 입력만 `Action`으로 정의합니다.
- 각 화면의 `Action → State → Effect` 흐름은 공통 단위 테스트로 검증할 수 있어야 합니다.
- 예외: 모찌 탄성 복원은 60/120fps 물리·메쉬 버퍼를 `UiState` 밖의 시뮬레이션 상태에 둡니다. 화면은 draw phase에서 그 버퍼를 읽습니다. 프레임 루프는 물리가 활성이고 포그라운드일 때만 실행합니다([ADR-0006](../adr/0006-mochi-elastic-architecture.md), `Proposed`).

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

- 공통 네비게이션은 Navigation 3를 사용합니다.
- 타입 안전한 Route/Key와 back stack을 `commonMain`에서 관리합니다.
- back stack 변경 콜백(`pop`, `push`, `startOver`, `onFacesDetected`)은 호출한 route가 back stack 맨 위일 때만 이동합니다.
- 뒤로가기(`pop`, `NavDisplay.onBack`)는 마지막 항목인 `Home`을 제거하지 않습니다.
- 이 규칙은 비활성 route의 중복 콜백이나 `나가기` 연타로 back stack이 비는 문제를 막습니다. back stack이 비면 `NavDisplay`가 `backstack cannot be empty` 예외를 던집니다.
- `BackStackTest`가 맨 위 route 검사, 중복 이동 무시와 `Home` 유지를 검증합니다.
- 정상 흐름은 `Home → Gallery → PhotoPreview(도구 팔레트)`입니다. 팔레트에서 `BasicEdit → Result` 또는 `FaceAnalysis → Editor → Result`로 갈라집니다([ADR-0005](../adr/0005-basic-photo-edit.md)).
- 팔레트의 `모자이크`는 팔레트를 `FaceAnalysis`로 교체해 얼굴 검출을 수행합니다. 검출된 얼굴이 있으면 `Editor`로 이동합니다. `편집`은 팔레트 위에 `BasicEdit`를 쌓습니다.
- 팔레트의 `모찌`는 팔레트 위에 `MochiEdit`를 쌓습니다. 뒤로가기는 Dialog 없이 팔레트로 돌아갑니다. `MochiEdit`는 `Result`로 이동하지 않습니다([ADR-0006](../adr/0006-mochi-elastic-architecture.md), `Proposed`).
- 얼굴이 없거나 분석에 실패·시간 초과한 경우에는 각각 `NoFaceDetected`, `AnalysisFailed`, `AnalysisTimeout` 화면으로 이동합니다. 오류·시간 초과 화면은 같은 사진 재분석 또는 이전 Gallery 탐색 위치 복귀를 지원합니다.
- 분석 중 뒤로가기는 Gallery의 이전 탐색 위치로 복귀합니다. 분석 동작은 Editor의 편집 상태와 구분합니다.
- 기존 `feature/editor` 모듈에서 PhotoPreview, BasicEdit, FaceAnalysis, Editor와 MochiEdit Route를 함께 관리하되 화면·상태 책임을 분리합니다([ADR-0005](../adr/0005-basic-photo-edit.md), [ADR-0006](../adr/0006-mochi-elastic-architecture.md)). 별도 feature 모듈 분리는 실제 필요가 확인되면 ADR로 결정합니다.
- 이 흐름은 [UX-037](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-decisions.md#ux-037), [UX-038](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-decisions.md#ux-038)에 맞춘 [ADR-0001](../adr/0001-face-analysis-route.md)을 따릅니다.
- 화면 이동은 `UiState`에 저장하지 않고 일회성 `Effect` 또는 네비게이션 이벤트로 전달합니다.
- 화면은 서로 직접 참조하지 않고 애플리케이션의 네비게이션 조립을 통해 연결합니다.

## Dependency Injection

- 의존성 주입은 Metro를 사용합니다.
- 플랫폼 독립 계약과 Android/iOS 구현은 Metro 그래프에서 조립합니다.
- ViewModel은 constructor injection을 기본으로 하며 플랫폼 구현에 직접 의존하지 않습니다.
- 초기에는 `@DependencyGraph`, `@Inject`, `@Provides`와 명시적인 그래프 구성을 우선합니다.
- `@ContributesBinding`과 scope aggregation은 멀티모듈 규모에서 실제 필요가 확인된 뒤 도입합니다.
- iOS 빌드와 플랫폼 구현 조립은 정식 구현 과정에서 검증하고 결과를 관련 Spec 또는 ADR에 기록합니다.
