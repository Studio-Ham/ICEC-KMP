# 모찌 이미지 변형

> 상태: Proposed
> SSOT: Git Repository
> 관련 요구사항: ICEC LLM Wiki `planning/mochi-deformation/feature-spec.md` (Gate 2 통과본, `c1f28f1`) · `planning/mochi-deformation/ui-ux-spec.md` · `planning/mochi-deformation/design-handoff.md` · `planning/mochi-deformation/reverse-engineering.md` · `planning/mochi-deformation/project-analysis.md` · Figma `Mochi Deformation (Draft)` (`645:120`)
> 관련 결정: [UX-003~006](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-decisions.md#ux-003), [UX-008](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-decisions.md#ux-008), [UX-009](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-decisions.md#ux-009), [UX-014](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-decisions.md#ux-014), [UX-016](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-decisions.md#ux-016), [UX-032~035](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-decisions.md#ux-032), [UX-039~040](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-decisions.md#ux-039), [UX-043](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-decisions.md#ux-043), [UX-045](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-decisions.md#ux-045), [ADR-0004](../adr/0004-common-mosaic-rendering.md), [ADR-0005](../adr/0005-basic-photo-edit.md), [ADR-0006](../adr/0006-mochi-deformation-architecture.md)
> 최종 검토일: 2026-11-30

## 중간 인터페이스

이 절은 Phase 3 디자인(P3-A)과 아키텍처(P3-B)의 동기화 계약입니다. `feature-spec.md` 10절과 Gate 2 확정 결정(D1~D7)을 따릅니다.

### 화면과 Navigation

- `Route.PhotoPreview(photoId)`: 3번째 도구 버튼 `모찌`(`Mochi`)를 추가합니다. 실행 시 `Route.MochiEdit(photoId)`를 `push`합니다.
- `Route.MochiEdit(photoId)`: `Deform`(변형)과 `Mask`(영역 지정) 두 모드를 전환합니다. 변경이 없으면 즉시 `pop`하고, 변경이 있으면 이탈 확인 Dialog를 엽니다.
- `Route.Result(savedPhotoId)`: 기존 `ResultScreen`과 `Route.Result`를 변경 없이 재사용합니다. 저장 성공 시 `push`하고 `다시 편집하기`는 `pop`으로 세션을 복원합니다.

### UiState · Intent · Effect 계약 초안

```kotlin
enum class MochiToolMode { Deform, Mask }
enum class MaskBrushTool { Brush, Eraser }

data class MochiParams(
    val intensity: Float = 0.5f,    // 0f..1f (변형 강도, 기본 50%)
    val radiusRatio: Float = 0.20f, // 0.12f..0.30f (영향 범위, 짧은 변 비율)
)

enum class MochiNotice {
    TransparentBackgroundWhite,     // 투명 배경은 흰색으로 저장됩니다
    FullyTransparentImage,          // 변형할 수 있는 불투명 영역이 없습니다
    WillDownscaleOnSave,            // 사진 크기가 커서 해상도를 조정해 저장합니다
    ImageLoadFailed,                // 사진을 불러올 수 없습니다
    MaxPinnedPointsReached,         // 최대 8곳까지 변형할 수 있습니다
    AutoFaceNoFace,                 // 인식된 얼굴이 없습니다. 브러시로 영역을 직접 칠해 주세요.
    AutoFaceFailed,                 // 얼굴을 자동으로 찾지 못했습니다. 브러시로 영역을 직접 칠해 주세요.
}

data class MochiUiState(
    val imageLoaded: Boolean = false,
    val imageLoadFailed: Boolean = false,
    val hasTransparency: Boolean = false,
    val isFullyTransparent: Boolean = false,
    val willDownscaleOnSave: Boolean = false,
    val toolMode: MochiToolMode = MochiToolMode.Deform,
    val maskTool: MaskBrushTool = MaskBrushTool.Brush,
    val brushRadiusRatio: Float = 0.08f, // 0.03f..0.20f
    val hasCustomMask: Boolean = false,  // false = 전체 영역, true = 선택 영역
    val autoMaskLoading: Boolean = false,
    val params: MochiParams = MochiParams(),
    val pinnedPointCount: Int = 0,       // 0..8 (고정 영역에 들어간 고정점도 유지)
    val isComparingOriginal: Boolean = false,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val canResetDeform: Boolean = false,
    val canSave: Boolean = false,        // pinnedPointCount >= 1 && !saving && imageLoaded && !isFullyTransparent
    val hasUnsavedChanges: Boolean = false, // pinnedPointCount >= 1 || hasCustomMask
    val saving: Boolean = false,
    val showExitDialog: Boolean = false,
    val saveError: SaveError? = null,
    val saveFailures: Int = 0,
    val reduceMotion: Boolean = false,
) {
    val canCompareOriginal: Boolean get() = pinnedPointCount >= 1 && !saving
    val canClearMask: Boolean get() = hasCustomMask && !autoMaskLoading && !saving
    val canAccessibilityAddCenterDeform: Boolean get() = imageLoaded && !isFullyTransparent && !saving && !autoMaskLoading
}

sealed interface MochiIntent {
    data class SelectToolMode(val mode: MochiToolMode) : MochiIntent
    data class DeformDragStart(val u: Float, val v: Float) : MochiIntent
    data class DeformDragMove(val u: Float, val v: Float) : MochiIntent
    data object DeformDragEnd : MochiIntent
    data object DeformDragCancel : MochiIntent
    data class MaskStrokeStart(val u: Float, val v: Float) : MochiIntent
    data class MaskStrokeMove(val u: Float, val v: Float) : MochiIntent
    data object MaskStrokeEnd : MochiIntent
    data object MaskStrokeCancel : MochiIntent
    data class SelectMaskTool(val tool: MaskBrushTool) : MochiIntent
    data class ChangeBrushSize(val ratio: Float) : MochiIntent
    data object RunAutoFaceMask : MochiIntent
    data object ClearMaskAll : MochiIntent
    data class PreviewParams(val params: MochiParams) : MochiIntent
    data class CommitParams(val params: MochiParams) : MochiIntent
    data object ToggleCompareOriginal : MochiIntent
    data object Undo : MochiIntent
    data object Redo : MochiIntent
    data object ResetDeform : MochiIntent
    data object ClickSave : MochiIntent
    data object RetrySave : MochiIntent
    data object OpenPermissionSettings : MochiIntent
    data object DismissSaveError : MochiIntent
    data object RequestBack : MochiIntent
    data object ConfirmExit : MochiIntent
    data object DismissExitDialog : MochiIntent
    data object OnBackground : MochiIntent
    data object OnForeground : MochiIntent
    data class UpdateReduceMotion(val enabled: Boolean) : MochiIntent
    data object AccessibilityAddCenterDeform : MochiIntent
    data object AccessibilityResetZoom : MochiIntent
}

sealed interface MochiEffect {
    data class Saved(val savedPhotoId: String) : MochiEffect
    data object ExitToPalette : MochiEffect
    data class ShowNotice(val notice: MochiNotice) : MochiEffect
    data object OpenAppSettings : MochiEffect
}
```

### 성능·물리·저장 상한 제약 (디자인 동기화 수치)

- **정착 곡선과 시간**: MAIN TASK 중간 인터페이스 채택값을 그대로 확정합니다. 기본값(`변형 강도 50%`)에서 감쇠비 `ζ = 0.75`, 고유 주파수 `f = 3.0Hz`, 약 `250ms` 정착으로 동작합니다(`변형 강도 0~100%` 범위에서 `f = 2.5~3.5Hz`, `ζ = 0.85~0.65` 연동). `reduceMotion == true`이면 반동(overshoot) 0회로 1프레임 이내(150ms 이하 충족)에 목표에 도달합니다.
- **패널 전환 애니메이션**: 모드 패널 전환은 `150ms ease-out`을 적용하고 `reduceMotion == true`이면 생략합니다.
- **실시간 루프 분리**: 60/120fps 물리 적분과 메쉬 갱신은 `MochiUiState` 밖의 `MochiSimulationState`에서 draw-phase `frameTick`으로만 수행합니다. 정착 또는 백그라운드 시 `withFrameNanos`를 중단해 0fps를 유지합니다.
- **메쉬 칸 수 시작안**: 짧은 변 `40`칸, 긴 변 최대 `60`칸(최대 정점 `2,501`개 ≪ `Short.MAX_VALUE` `32,767`). AC-21 실측에서 `32×48`, `40×60`, `48×72`를 비교해 확정합니다.
- **사전 픽셀 상한 (D5)**:
  - 일반 기기(Android API 29+ 및 RAM ≥ 4GB, iOS RAM ≥ 4GB): `16,777,216px`(~16.7MP) 및 긴 변 `4,096px`.
  - 저메모리·구버전 기기(Android API 24~28 또는 RAM < 4GB·`isLowRamDevice`, iOS RAM < 4GB): `12,600,000px`(12.6MP, iPhone `4032×3024`·Pixel `4080×3072` 원본 보존) 및 긴 변 `4,096px`.
  - 로드 시 헤더 크기만으로 판정해 초과 시 저장 전에 비차단 Snackbar(`WillDownscaleOnSave`)를 1회 표시합니다.
- **안내 UI 규칙 (D6)**: 투명 안내, 대용량 축소 사전 안내, 8점 상한, 얼굴 자동 선택 미검출·실패는 모두 기존 `SaveErrorSnackbar`와 동일한 위치·4초 자동 소멸 패턴의 비차단 Snackbar를 사용합니다. `showExitDialog` 또는 `saving` 표시 중에는 Snackbar를 숨깁니다.
- **도구 팔레트 제약**: 3버튼(`편집`, `모자이크`, `모찌`)은 최소 `48dp` 터치 영역과 비중첩을 유지합니다. `PhotoPreviewScreen`의 `MinHingePane`은 P3-A 계산식(`48dp × 3 + 8dp × 2 + 16dp × 2`)에 맞춰 `192.dp`로 확정하며, `192.dp` 미만 영역은 세로 스크롤 폴백을 사용합니다.
- **MVP 제외 확인 (D1~D3)**: `순간 포착`, `탄성 복원` 모드 토글, `전체 채우기`, MP4·GIF 녹화는 MVP에 포함하지 않습니다.

---

## 목적

사용자가 정지 사진의 원하는 부위를 손가락으로 잡아당겨 탄성감 있게 변형하고 결과를 새 JPEG 정지 이미지로 저장하는 기술 계약을 정의합니다. Compose Multiplatform 공통 구현을 우선하고, 성능 측정 근거 없이 저수준 네이티브 그래픽 스택을 선제 도입하지 않습니다.

## 범위

### MVP 포함

- `PhotoPreview` 3번째 도구(`모찌`) 진입과 `Route.MochiEdit(photoId)` 화면 추가
- `변형 유지` 단일 방식(최대 8개 고정 변형점 누적, 중심 반경 내 재잡기, 놓기 시 탄성 정착)
- 선택적 `영역 지정`(부드러운 브러시 1종, 지우개 1종, 크기 슬라이더 1개, `영역 지우기`, 온디맨드 ML Kit `얼굴 자동 선택`)
- 통합 Undo/Redo(최대 20단계), 변형 `초기화`, `원본 비교` 토글, 2종 파라미터(`변형 강도`, `영향 범위`)
- 2손가락 핀치 줌(1~4배)·팬 우선, 1손가락 편집 고정
- 사전 픽셀 상한 기반 정지 JPEG 95 저장, 투명 PNG 체커보드 표시 및 `#FFFFFF` 배경 합성, 기존 `Route.Result(savedPhotoId)` 무변경 재사용
- 백그라운드 물리 중단·저장 유지, 접근성(`48dp`, `customActions`, `Reduce Motion`), Adaptive 레이아웃

### MVP 제외 (`2차 확장(v2)` 후보)

- `탄성 복원` 모드 토글 및 `순간 포착`
- MP4(H.264) / GIF 애니메이션 녹화·내보내기
- `영역 지정`의 `전체 채우기`
- 2손가락 동시 잡기, PNG 알파 유지 출력, 효과음, 도구 간 연쇄 편집

---

## 계약

### 1. 모듈 배치와 의존성 경계

모찌 이미지 변형 기능은 기존 **`:feature:editor`** 모듈의 독립 하위 패키지 **`com.studioham.icec.feature.editor.mochi`**에 배치합니다([ADR-0006](../adr/0006-mochi-deformation-architecture.md)).

- **근거**:
  1. 필요한 의존성(`core:designsystem`, `platform:media`, `platform:face-detection`, `navigationevent-compose`)이 `:feature:editor`와 완전히 일치합니다.
  2. 기존 `:feature:editor`의 `internal` 공용 UI(`SaveButton`, `ExitDialog`, `Saving`, `SaveErrorSnackbar`, `SaveError`, `saveOrError`)와 문자열·아이콘 리소스를 리팩터링 없이 즉시 재사용합니다.
  3. 신규 Gradle 모듈(`:feature:mochi`, `:core:ui`) 2개를 선제 생성하는 빌드·이관 비용을 피합니다([모듈 경계](../architecture/module-boundaries.md)).
- **공개 표면 제한**: `com.studioham.icec.feature.editor.mochi` 패키지는 `MochiEditScreen`과 `MochiEditViewModel`만 `public`으로 노출합니다. 물리 엔진, 메쉬, 마스크, 렌더러와 플랫폼 보조 함수는 모두 `internal`로 격리합니다.
- **2차 확장 시 분리 경로**: v2에서 영상·GIF 녹화(`AnimatedMediaExporter`)가 추가되어 변경 이유가 분리되면 `com.studioham.icec.feature.editor.mochi`를 `:feature:mochi`로 기계적으로 추출합니다.

```mermaid
flowchart TD
    App["composeApp (Route.MochiEdit)"] --> Editor["feature/editor"]
    subgraph EditorModule["feature/editor"]
        PP["PhotoPreviewScreen (+모찌 버튼)"]
        Shared["공용 internal UI (SaveButton, ExitDialog, Saving, SaveErrorSnackbar, saveOrError)"]
        Mochi["feature.editor.mochi (Engine, Mesh, Mask, Renderer, ViewModel, Screen)"]
    end
    Mochi --> Shared
    Editor --> DS["core/designsystem (IcecColors, Adaptive, ZoomState)"]
    Editor --> Media["platform/media (PhotoLibrary + dimensions/decode)"]
    Editor --> Face["platform/face-detection (FaceDetector)"]
```

### 2. 공통 물리 연산 (`MochiPhysicsEngine`)

물리 엔진은 순수 Kotlin(`commonMain`)으로 구현하며 Android/iOS/Compose UI 타입에 의존하지 않습니다.

#### 물리 좌표계

- 원본 정방향 이미지 크기를 `W × H`로 둡니다.
- 정규화 UV `(u, v)`는 `[0, 1] × [0, 1]`입니다.
- 물리 좌표 `(px, py)`는 이미지 짧은 변을 `1.0`으로 정규화합니다.
  - `scaleX = if (W >= H) W.toFloat() / H else 1f`
  - `scaleY = if (H > W) H.toFloat() / W else 1f`
  - `uvToPhysics(u, v) = (u * scaleX, v * scaleY)`
  - `physicsToUv(px, py) = (px / scaleX, py / scaleY)`
- 이 좌표계에서는 가로·세로·정사각 모든 사진에서 영향 반경(`radiusRatio`)과 브러시 반경(`brushRadiusRatio`)이 픽셀 기준 완전한 원으로 동작합니다.

#### 고정 변형점과 파라미터 매핑

- 최대 고정 변형점 수는 **8개**입니다(`MAX_PIN_POINTS = 8`).
- `MochiParams(intensity = p ∈ [0, 1], radiusRatio = r ∈ [0.12, 0.30])`는 다음 물리 상수로 매핑합니다.

| 내부 물리 항목 | 수식 | 기본값 (`p = 0.5, r = 0.20`) | 역할 |
| --- | --- | --- | --- |
| 최대 변위 상한 `L` | `r * lerp(0.20f, 0.65f, p)` | `0.085` (짧은 변의 8.5%) | 과도한 늘어남 방지 |
| 바깥 팽창 계수 `bulge` | `lerp(0.03f, 0.14f, p)` | `0.085` | `t = 1/3` 정점의 볼록한 모찌 탄성감 |
| 드래그 추적 스프링 | `ω_drag = 60f rad/s`, `ζ_drag = 0.90f` | 고정 | 손가락 움직임의 매끄러운 추적 |
| 정착 진동 주파수 `f` | `lerp(2.5f, 3.5f, p)` Hz (`ω = 2πf`) | `3.0Hz` (`18.85 rad/s`) | 놓기 후 탄성 정착 속도 (MAIN TASK 동기화 기준) |
| 정착 감쇠비 `ζ` | `lerp(0.85f, 0.65f, p)` | `0.75` | 짧은 탄성 반동 후 약 `250ms` 내 정착 (`1/240s` 적분 검증) |
| 잡기 진입 보간 `T_ramp` | `0.055f` 초 (55ms) | `55ms` | 터치 직후 급격한 변위 점프 방지 |

#### 드래그·재잡기와 소프트 클램프

- 새 잡기 시작: 터치 위치의 역변환 원본 좌표 `origPx`가 유효 조건(이미지 내부, 알파 ≥ 0.05, 활성 마스크 ≥ 0.05)을 만족해야 합니다.
- **재잡기 판정 (AC-04)**: 기존 고정점 중 `distance(origPx, pin.originPx) <= params.radiusRatio * 0.5f`를 만족하는 가장 가까운 점이 있으면 새 점을 추가하지 않고 해당 점을 재잡기합니다.
  - 시작 시 `grabOffset = fingerPx - (pin.originPx + pin.currentDelta)`를 기록해 점프 없이 현재 변위에서 연속 이동합니다.
- **8개 상한 (AC-03)**: 재잡기 대상이 없고 `pinnedPoints.size == 8`이면 상태를 변경하지 않고 `MochiEffect.ShowNotice(MochiNotice.MaxPinnedPointsReached)`를 발행합니다.
- **목표 변위 소프트 클램프**: `raw = (fingerPx - grabOffset) - pin.originPx`, `len = hypot(raw.x, raw.y)`에 대해 `target = raw / hypot(1f, len / L)`를 적용합니다.

#### 고정 시간 간격 하위 스텝과 정착 조건

- 프레임 경과 시간은 `dt = ((frameNanos - prevNanos) * 1e-9f).coerceIn(0f, 1f / 30f)`로 제한합니다.
- 누적 시간(`accumulator`)을 고정 하위 스텝 `FIXED_DT = 1f / 240f`초(프레임당 최대 8회)로 적분합니다.
- 적분은 반암시적 오일러(Semi-implicit Euler) 방식을 사용합니다.
  ```kotlin
  val ax = omegaSq * (targetX - curX) - twoZetaOmega * vx
  val ay = omegaSq * (targetY - curY) - twoZetaOmega * vy
  vx += ax * FIXED_DT
  vy += ay * FIXED_DT
  curX += vx * FIXED_DT
  curY += vy * FIXED_DT
  ```
- **정착 판정 (AC-05)**: `!isDragging`이고 `hypot(targetX - curX, targetY - curY) < 0.0008f`이며 `hypot(vx, vy) < 0.015f`이면 `cur = target`, `v = (0, 0)`, `settled = true`로 확정합니다.
- **애니메이션 감소 (`reduceMotion == true`, AC-19)**: `DeformDragEnd` 시 즉시 `cur = target`, `v = (0, 0)`, `settled = true`로 설정해 1프레임 이내·overshoot 0회로 정착합니다.
- 모든 고정점이 `settled == true`이고 드래그 중인 점이 없으면 최종 정착 메쉬를 1회 갱신·렌더링한 뒤 프레임 루프를 종료합니다(0fps).

### 3. 메쉬 구조와 찢어짐 방지 (`MochiMeshDeformer`)

- **메쉬 칸 수 (`MeshSpec`)**: 기본값은 짧은 변 `40`칸, 긴 변 최대 `60`칸입니다.
  - `W <= H`: `cols = 40`, `rows = min(60, round(40 * H / W))`
  - `W > H`: `rows = 40`, `cols = min(60, round(40 * W / H))`
  - 최대 정점 수: `(40 + 1) × (60 + 1) = 2,501`개 (삼각형 `4,800`개, 인덱스 `14,400`개).
  - 생성자에서 `require(vertexCount <= Short.MAX_VALUE)`(`32,767`)를 검증해 `Vertices`의 `Short` 변환 오버플로를 원천 차단합니다.
- **가장자리 고정 가중치**: 최외곽 행·열 정점(`r == 0 || r == rows || c == 0 || c == cols`)의 `edgeWeight`는 `0f`입니다. 가장자리에서 물리 거리 `0.02f`(짧은 변 2%)까지는 3차 smoothstep으로 `0f → 1f` 페이드합니다.
- **정점 변위 계산**:
  - 이전 프레임과 현재 프레임 영향 경계 상자(dirty bbox)의 합집합에 속한 정점만 갱신합니다.
  - 각 점 `i`의 유효 반경 `R_i = r * (1f + 0.30f * (|curDelta_i| / L).coerceIn(0f, 1f))`.
  - 거리 비율 `t = (d / R_i).coerceIn(0f, 1f)`에 대해 3차 감쇠 `w_i = (1f - 3t² + 2t³) * ramp_i`와 반지름 방향 팽창 `bulge * |curDelta_i| * (6.75f * t * (1f - t)²)`를 계산합니다.
  - 커스텀 마스크 활성 시 각 고정점의 위치 마스크 가중치(`pinMask = if (rawPinMask < 0.05f) 0f else rawPinMask`)와 정점 마스크 가중치(`vertexMaskWeights[k]`)를 함께 반영합니다. 고정 영역에 들어간 고정점은 목록에 유지되지만 변위가 0으로 수렴합니다(D4).
  - 중첩 정규화: `delta = (Σ w_i * d_i) / max(1f, Σ w_i) * edgeWeight[k] * vertexMaskWeight[k]`.
- **삼각형 뒤집힘·찢어짐 방지 (AC-09)**:
  - 영향 받은 정점에 인접한 모든 삼각형의 부호 있는 면적(`signedArea`)을 검사합니다.
  - 모든 대상 삼각형이 `signedArea >= 0.15f * originalArea`를 만족할 때까지 후보 변위 스케일 `α`를 `1.0 → 0.5 → 0.25 ...`(최대 8회)로 이분 축소합니다.
  - 8회 축소 후에도 조건을 만족하지 못하면 직전의 유효 메쉬 좌표를 유지합니다.

### 4. 마스크 데이터 구조와 연산 (`MochiMaskBuffer`)

- **배열 구조**: 정방향 비율을 유지하며 긴 변을 최대 `512px`로 제한한 8비트 1채널 `ByteArray(maskW * maskH)`입니다(최대 `256KB`, 4:3 기준 `196KB`).
- **상태 전환 O(1) 판정**: `nonZeroPixels: Int` 카운터를 유지합니다. `nonZeroPixels == 0`이면 `hasCustomMask = false`(`전체 영역`), `> 0`이면 `hasCustomMask = true`(`선택 영역`)입니다(AC-07).
- **부드러운 원형 스탬프와 지우개 0 도달 규칙 (AC-07)**:
  - 중심 영역(`r <= 0.60 * R`): 강도 `a = 1.0f`. 브러시는 `255`, 지우개는 1회 통과로 즉시 `0`에 도달합니다.
  - 페더링 경계(`0.60 * R < r < R`): `u = (r - 0.60 * R) / (0.40 * R)`, `a = 1f - (3u² - 2u³)`.
    - 브러시: `old + round((255 - old) * a)`.
    - 지우개: `next = old * (1f - a)`. `next < 0.5f`이면 `0`으로 확정하고, `a >= 0.05f`이면서 `old > 0`이면 최소 1 감소시켜 `1/255` 정체를 방지합니다.
  - 스트로크 보간: 연속 포인터 이동을 `max(1f, brushRadiusPx / 3f)` 이하 간격으로 재샘플링합니다.
  - 취소 복구: 스트로크 시작 시 단일 재사용 `strokeBackupBuffer`에 복사합니다. 2손가락 줌 전환으로 `MaskStrokeCancel`이 호출되면 원복합니다.
- **블러와 정점 가중치 캐시**:
  - 스트로크·자동 선택·Undo/Redo 시 변경된 경계 상자(블러 반경 `max(2, round(maxSide * 0.008f))` = 2~4px 확장)에만 분리형 2패스 박스 블러를 적용해 `blurredMaskBuffer`를 갱신합니다.
  - 변경 경계 상자 안의 메쉬 정점만 이중선형 보간해 `vertexMaskWeights: FloatArray(V)`를 갱신합니다. 드래그 중에는 이 캐시만 읽습니다.
- **마스크 시각화 오버레이**:
  - `Mask` 모드에서만 `NeonLime`(`#E6FA00`, 최대 알파 `0.45f`) 반투명 오버레이를 표시합니다.
  - `maskBuffer`가 바뀔 때만 `internal expect fun buildMaskOverlayBitmap(mask: ByteArray, width: Int, height: Int, argbColor: Int): ImageBitmap`로 오버레이 비트맵을 갱신합니다.
- **얼굴 자동 선택 (`RunAutoFaceMask`, AC-08)**:
  - 기존 `FaceDetector.detect(photoId)`를 `withTimeout(10.seconds)`로 호출합니다.
  - 검출 성공(얼굴 ≥ 1) 시 각 `FaceBounds`에 내접하는 부드러운 타원(중심 0.70 반경 `255`, 바깥 0.30 반경 페더링)의 합집합으로 마스크를 채우고 Undo 1단계를 기록합니다.
  - 얼굴 0개 → `MochiNotice.AutoFaceNoFace`, 예외·10초 초과 → `MochiNotice.AutoFaceFailed` 비차단 Snackbar를 발행하고 기존 마스크와 `Mask` 모드를 유지합니다.

### 5. 좌표 변환과 제스처 우선순위

- **EXIF 방향**: `PhotoLibrary`가 반환하는 모든 이미지와 `FaceDetector` 결과는 정방향(upright) 기준입니다([ADR-0005](../adr/0005-basic-photo-edit.md)).
- **화면 ↔ 정규화 UV**:
  - `ZoomState.photoRect(imageSize, canvasSize)`가 반환하는 `shown: Rect`를 그리기와 터치 역변환이 공유합니다.
  - `u = (touch.x - shown.left) / shown.width`, `v = (touch.y - shown.top) / shown.height`.
- **변형된 메쉬 위 역변환 (재잡기·알파·마스크 판정)**:
  - `Deform` 모드 터치 시 활성 영향 상자 안의 변형 삼각형에서 무게중심 좌표 `(λ0, λ1, λ2)`를 계산해 원본 좌표 `origUv`를 역산합니다. 영향 상자 밖이면 `(u, v)`를 그대로 씁니다.
- **제스처 우선순위 (AC-06)**:
  - `Canvas` Modifier 순서는 `.pointerInput(editGesture)` → `.zoomable(zoom, singleFingerPan = false, key = imageSize)`입니다.
  - 1손가락 터치 중 두 번째 손가락이 감지되면(`event.changes.count { it.pressed } >= 2`) 즉시 `DeformDragCancel` 또는 `MaskStrokeCancel`을 호출하고 이벤트를 소비하지 않아 `.zoomable`이 핀치 줌(1~4배)·팬을 이어받습니다.
  - 모든 손가락이 떨어질 때까지 새 1손가락 편집을 시작하지 않아 2손가락 해제 시 오입력을 막습니다.
  - 캔버스 좌우 여백은 `WindowInsets.systemGestures.only(WindowInsetsSides.Horizontal).union(WindowInsets(16.dp, 16.dp, 16.dp, 16.dp))`을 적용합니다(`BasicEditScreen` 동일 패턴).

### 6. 렌더링 구조와 플랫폼 호환성

미리보기와 저장은 동일한 공통 메쉬 렌더링 경로(`Canvas.drawVertices`)를 공유합니다([ADR-0004](../adr/0004-common-mosaic-rendering.md), [ADR-0006](../adr/0006-mochi-deformation-architecture.md)).

#### 공통 렌더링 호출과 제약 대응

1. **`DrawScope.drawVertices` 부재 대응**: 화면 미리보기는 `Canvas` 내부에서 `drawIntoCanvas { canvas -> ... }`로, 오프스크린 저장은 `Canvas(resultImageBitmap)`로 `Canvas.drawVertices(vertices, BlendMode.Modulate, paint)`를 직접 호출합니다.
2. **`Vertices` `colors` 필수 및 Android `blendMode` 무시 대응**:
   - 정점 수만큼 `Color.White`로 채운 `whiteColors` 리스트를 메쉬 생성 시 1회만 만들고 모든 프레임에서 재사용합니다.
   - `BlendMode.Modulate`를 전달합니다. iOS(`SkiaBackedCanvas`)와 Android(`AndroidCanvas` 내부 Skia modulate) 모두 `텍스처 색 × 흰색 = 원본 텍스처 색`으로 일치합니다.
3. **텍스처 좌표 단위**: `textureCoordinates`는 정규화 `[0, 1]`이 아닌 **이미지 픽셀(텍셀) 좌표 `(0..image.width, 0..image.height)`**를 사용합니다.
4. **이미지 픽셀 공간 캐싱**:
   - 미리보기 `Vertices`의 `positions`와 `textureCoordinates`를 모두 `previewImage` 픽셀 공간`(0..previewW, 0..previewH)`으로 유지합니다.
   - `drawIntoCanvas`에서는 `canvas.save()`, `canvas.translate(shown.left, shown.top)`, `canvas.scale(shown.width / previewW, shown.height / previewH)` 순서로 변환한 뒤 `drawVertices`를 호출합니다.
   - 정착 후 2손가락 줌·팬 중에는 `Vertices`를 재생성하지 않고 캐시된 `Vertices`를 0할당으로 재사용합니다.
5. **iOS `ImageShader` 최근접 보간 결함 대응 (바이트코드 검증 완료)**:
   - Compose 1.12.2의 iOS `ImageShader(image)`는 Skiko `Bitmap.makeShader`의 `SamplingMode.DEFAULT`(`FilterMode.NEAREST`)를 사용해 변형 시 계단 현상이 발생합니다.
   - 4줄짜리 `internal expect fun createLinearImageShader(image: ImageBitmap): Shader`를 둡니다.
     - Android: `ImageShader(image, TileMode.Clamp, TileMode.Clamp)` + `Paint.filterQuality = FilterQuality.Low` (`setFilterBitmap(true)`).
     - iOS: `image.asSkiaBitmap().makeShader(FilterTileMode.CLAMP, FilterTileMode.CLAMP, SamplingMode.LINEAR)`.
6. **Android API 24~28 하드웨어 가속 `drawVertices` 미지원 대응 (공식 문서 검증 완료)**:
   - Android 공식 하드웨어 가속 표 기준 `Canvas.drawVertices()` 하드웨어 가속은 **API 29(Android 10)**부터 지원합니다. API 24~28 하드웨어 화면 캔버스에서는 출력이 생략될 수 있습니다.
   - 반면 오프스크린 `Canvas(ImageBitmap)`은 Android 모든 버전(API 24~37)에서 소프트웨어 Skia 캔버스로 동작합니다.
   - `internal expect fun supportsHardwareDrawVertices(): Boolean`은 Android `Build.VERSION.SDK_INT >= 29`, iOS `true`를 반환합니다.
   - `false`(Android API 24~28)인 경우 미리보기에서 재사용 오프스크린 `scratchBitmap: ImageBitmap`(긴 변 최대 `1024px`, 이미지당 1회 할당)에 동일한 `Canvas(scratch).drawVertices(...)`를 그린 뒤 화면 캔버스에 `drawImage(scratch, ...)`로 출력합니다. Android `View` interop(`setLayerType`)은 사용하지 않습니다.
7. **투명 PNG 처리 (AC-14)**:
   - 로드 시 `previewImage.hasAlpha == true`이면 `previewImage`를 1행 단위 버퍼(`IntArray(width)`, ≤ 8KB)로 순회해 `hasTransparency`(`alpha < 255` 존재), `isFullyTransparent`(`alpha >= 13` 픽셀 0개), 512px `alphaMap: ByteArray`를 `Dispatchers.Default`에서 한 번에 생성합니다.
   - 화면 미리보기에서 `hasTransparency == true`이면 클립된 `shown` 영역 안에 어두운 체커보드(`#1A1A1A` / `#262626`, 8dp 격자)를 먼저 그립니다.
   - 오프스크린 저장에서는 `Canvas(result)` 전체를 `Color.White`(`#FFFFFF`)로 먼저 채운 뒤 `drawVertices`로 합성합니다.
   - **iOS `IosPhotoLibrary` 알파 보존 보완**: 기존 `IosPhotoLibrary.kt:222`의 `UIImageJPEGRepresentation` 변환은 PNG 알파 채널을 손실합니다. 이를 `CGBitmapContextCreate`(RGBA8888, `kCGImageAlphaPremultipliedLast` / `kCGImageAlphaNoneSkipLast`) → Skia `Bitmap.installPixels` 직접 변환으로 교체해 PNG 알파를 보존하고 중복 JPEG 인코딩과 피크 메모리를 줄입니다.

#### 측정 근거 기반 폴백 (선제 도입 금지)

아래 대안은 AC-21 실측에서 120Hz `p95 ≤ 11.1ms` 또는 60Hz `p95 ≤ 16.7ms` 목표를 메쉬 칸 수 조정(`32×48`)으로도 충족하지 못할 때만 별도 ADR로 도입합니다.

- **Android `Canvas.drawBitmapMesh` / 직접 `android.graphics.Canvas.drawVertices`**: `Vertices` 생성자의 `List<Offset>` → `FloatArray` 매 프레임 할당을 제거해 `FloatArray`를 직접 전달.
- **iOS Skia `org.jetbrains.skia.Canvas.drawVertices`**: Compose `Vertices` 래퍼 없이 Skia에 `FloatArray`·`ShortArray` 직접 전달.
- **Android AGSL (`RuntimeShader`, API 33+) / iOS Metal**: 2차 확장(v2)에서 100×100 이상 초고밀도 메쉬나 셰이더 후처리가 필요할 때만 검토.

### 7. 상태 관리, 메모리 관리와 프레임 업데이트

- **상태 이중 구조**:
  - `MochiEditViewModel.state: StateFlow<MochiUiState>`: 저빈도 UI 상태(모드, 버튼 활성, 파라미터, 저장/다이얼로그). `collectAsStateWithLifecycle()`로 수집합니다.
  - `MochiEditViewModel.simulation: MochiSimulationState`: 고빈도 시뮬레이션 버퍼(`previewImage`, `topology`, `physics`, `mask`, `alphaMap`, `isPhysicsActive`, `frameTick`, `cachedVertices`, `scratchBitmap`).
- **할당 최소화 프레임 루프**:
  - `LaunchedEffect(simulation.isPhysicsActive, isForeground)`가 둘 다 `true`일 때만 `withFrameNanos` 루프를 실행합니다.
  - 매 프레임 `physics.step(dt)` → `meshDeformer.updateDirtyVertices(...)` → `simulation.frameTick++`만 갱신합니다.
  - 물리·메쉬·마스크 내부 연산은 사전 할당된 `FloatArray`·`ByteArray` 버퍼를 재사용해 프레임 루프의 중간 배열 할당을 0으로 유지합니다. Compose `Vertices` 생성자 내부 배열 할당(`40×60` 기준 프레임당 약 `69KB`)만 발생하며, 정착 후에는 `cachedVertices` 재사용으로 0바이트입니다.
- **Undo / Redo 스택 (최대 20단계, AC-10)**:
  - `UndoEntry(pins: List<PinnedDeformPoint>, params: MochiParams, mask: ByteArray?)`.
  - 변형·파라미터만 바뀐 항목은 직전 `UndoEntry.mask` 참조를 공유합니다(추가 메모리 0바이트). 마스크 편집 시에만 새 `ByteArray`(≤ 256KB)를 복제하므로 20단계 전체 상한이 `≤ 5MB`입니다.
  - `Undo`·`Redo` 실행 시 `pins`, `mask`, `params`를 복원하고 `isComparingOriginal = false`로 해제하며 `toolMode`와 `ZoomState`는 유지합니다.
  - 저메모리 경고 수신 시 `trimUndoHistory()`가 현재 상태와 최근 5단계를 유지하고 오래된 마스크 스냅샷부터 정리합니다.

### 8. 생명주기 처리 (AC-16)

| 시점 / 전환 | 처리 방식 |
| --- | --- |
| `Ready` → Background | `LifecycleResumeEffect`의 `onPauseOrDispose`가 `OnBackground`를 전달. 미확정 1손가락 드래그·스트로크 취소, `isForeground = false`로 `withFrameNanos` 즉시 중단(0fps). |
| Background → Foreground | `LifecycleResumeEffect`가 `OnForeground`를 전달. 미정착 스프링이 있으면 재개하고 고정점·마스크·파라미터·Undo·`ZoomState` 유지(`UX-032`). |
| `Saving` → Background | 저장 코루틴은 `viewModelScope`에서 계속 실행. 중복 `ClickSave` 무시(`UX-014`). iOS는 `beginBackgroundTaskWithExpirationHandler`로 백그라운드 시간 확보. 완료 시 `MochiEffect.Saved`는 `Channel(BUFFERED)`에 보관되어 포그라운드 복귀(`repeatOnLifecycle(STARTED)`) 시 `Result`로 이동. |
| `얼굴 자동 선택` → Background | `viewModelScope`에서 `withTimeout(10.seconds)` 유지(iOS `IosFaceDetector` 백그라운드 태스크 포함). 화면 이탈(`pop`) 시에만 취소(`UX-040` 준용). |
| Process Death (Cold Start) | 인메모리 `backStack` 정책 유지. 미저장 편집은 복원하지 않고 `Route.Home`으로 시작(`UX-034`). |

### 9. 사전 픽셀 상한과 저장·인코딩 파이프라인 (D5)

#### `PhotoLibrary` 계약 확장 (`platform/media`)

기존 `PhotoLibrary` 계약을 깨지 않고 두 메서드를 추가합니다.

```kotlin
interface PhotoLibrary {
    // 기존 메서드 유지: photos, isReadable, thumbnail, preview, original, save

    /** 픽셀 버퍼를 디코딩하지 않고 EXIF 정방향 기준 원본 크기(px)만 읽습니다. 읽지 못하면 null. */
    suspend fun dimensions(id: String): IntSize?

    /** EXIF 정방향 기준 긴 변이 [maxSidePx] 이하가 되도록 디코딩합니다. 알파 채널을 보존합니다. */
    suspend fun decode(id: String, maxSidePx: Int): ImageBitmap
}
```

- `original(id)`는 `decode(id, Int.MAX_VALUE)`와 동등합니다.
- Android `dimensions(id)`: `BitmapFactory.Options(inJustDecodeBounds = true)` + `ExifInterface` 90°/270°/transpose/transverse 폭·높이 교환(메모리 할당 ~0KB).
- iOS `dimensions(id)`: `PHAsset.pixelWidth` / `PHAsset.pixelHeight` 직접 조회(메모리 할당 0KB).

#### 사전 픽셀 상한 결정 (`SaveResolutionPolicy`, `commonMain`)

| 플랫폼 / 기기 등급 | `maxPixels` | `maxLongSidePx` | 저장 시 2× RGBA 버퍼 상한 | 비고 |
| --- | --- | --- | --- | --- |
| Android API 29+ · RAM ≥ 4GB | `16,777,216` (16.7MP) | `4,096px` | ≤ 134MB | 12MP(`4000×3000`, `4080×3072`) 원본 보존, 48MP→`4096×3072` 축소 |
| Android API 24~28 또는 저메모리(`isLowRamDevice` / RAM < 4GB) | `12,600,000` (12.6MP) | `4,096px` | ≤ 101MB | 12MP 원본 보존, API 24~27 `inSampleSize` 2배수 적용 |
| iOS RAM ≥ 4GB | `16,777,216` (16.7MP) | `4,096px` | ≤ 134MB | 12MP(`4032×3024`) 원본 보존, 24MP/48MP→`4096×3072` 축소 |
| iOS RAM < 4GB | `12,600,000` (12.6MP) | `4,096px` | ≤ 101MB | Jetsam 한도 보호 + 12MP(`4032×3024`) 원본 보존 |

- `MochiEditViewModel` 초기화 시 `dimensions(photoId)`로 `saveMaxSidePx`와 `willDownscaleOnSave`를 계산합니다.
- `willDownscaleOnSave == true`이면 저장 전에 `MochiEffect.ShowNotice(MochiNotice.WillDownscaleOnSave)`를 1회 발행합니다(D5·D6).
- `ClickSave` 실행 시:
  1. 현재 화면에 보이는 `currentDelta` 스냅샷을 고정합니다(정착 진동 중이어도 WYSIWYG 일치).
  2. `Dispatchers.Default`에서 `src = library.decode(photoId, saveMaxSidePx)`를 읽습니다.
  3. `result = ImageBitmap(src.width, src.height)`에 `#FFFFFF` 배경 + 동일 `MochiMeshDeformer` + `drawVertices`를 실행합니다.
  4. `savedId = library.save(result)`(JPEG 95, 메타데이터 제거, 원본 무변경)를 호출하고 `MochiEffect.Saved(savedId)`를 발행합니다.
  5. `Route.Result(savedId)`로 `push`합니다. `ResultScreen`과 `Route.Result`는 변경하지 않습니다.

#### `2차 확장(v2)` 영상·GIF 경계 예약

- `PhotoLibrary`에 영상/GIF 메서드를 추가하지 않습니다.
- v2에서는 `platform/media`에 별도 `AnimatedMediaExporter`(MP4 H.264 1순위: Android `MediaCodec`/`MediaMuxer`/`MediaStore.Video`, iOS `AVAssetWriter`/`PHAssetResourceTypeVideo`, GIF 2순위) 계약을 추가합니다.
- `MochiPhysicsEngine.step(FIXED_DT)`가 순수 결정적 함수이므로, v2에서 타임스탬프 입력 로그만 기록하면 30fps 오프스크린 프레임을 순차 스트리밍 인코딩할 수 있습니다.

---

## 실패와 복구

| 상황 | 감지·분류 | 시스템 처리 | 사용자 표시 |
| --- | --- | --- | --- |
| 미리보기 로드 실패 | `preview()` 반환 `null` 또는 예외 | `imageLoadFailed = true`. 변형·마스크·저장·접근성 변형 추가 비활성. 뒤로가기 허용 | 비차단 Snackbar(`사진을 불러올 수 없습니다`) |
| 전체 투명 PNG | `alpha >= 0.05` 픽셀 0개 | `isFullyTransparent = true`. 잡기·저장·접근성 변형 추가 비활성 | 비차단 Snackbar(`변형할 수 있는 불투명 영역이 없습니다`) |
| 부분 투명 PNG | `alpha < 255` 픽셀 존재 & 불투명 ≥ 1 | 체커보드 표시, 알파 `< 0.05` 터치 무시, 저장 시 `#FFFFFF` 합성 | 진입 시 1회 비차단 Snackbar(`투명 배경은 흰색으로 저장됩니다`) |
| 사전 픽셀 상한 초과 | 로드 시 `dimensions()` > 플랫폼 상한 | `willDownscaleOnSave = true`, 저장 시 `saveMaxSidePx`로 축소 디코딩 | 저장 전 1회 비차단 Snackbar(`사진 크기가 커서 해상도를 조정해 저장합니다`) |
| 고정점 8개 초과 시도 | 9번째 새 위치 드래그 시작 | 기존 8개 점 불변 | 비차단 Snackbar(`최대 8곳까지 변형할 수 있습니다`) |
| 얼굴 자동 선택 0개 / 오류·10초 초과 | `FaceDetector.detect` 빈 목록 / 예외·`TimeoutCancellationException` | `autoMaskLoading = false`, 기존 마스크·`Mask` 모드 유지 | 비차단 Snackbar(`인식된 얼굴이 없습니다...` / `얼굴을 자동으로 찾지 못했습니다...`) |
| 저장 실패 (`NoSpace` / `NoPermission` / `Failed`) | `saveOrError` 예외 매핑 | `saving = false`, `Result` 이동 금지, 편집·줌 유지(`UX-016`), `saveFailures++`. 이탈 Dialog 표시 중 Snackbar 숨김 및 재시도 무시 | 기존 `SaveErrorSnackbar` (4초, 원인별 액션) |

---

## 플랫폼 차이 및 API 검증 근거

### Compose Multiplatform 1.12.2 / Lifecycle 2.11.0 / Skiko 0.156.0 API 검증 근거

로컬 Gradle 캐시 아티팩트와 Android SDK `android.jar`(API 37)를 `javap` 및 `.klib` IR 검사로 직접 확인했습니다.

| 검증 대상 API | 아티팩트 / 출처 | 확인된 사실 | 아키텍처 대응 |
| --- | --- | --- | --- |
| `DrawScope.drawVertices` | `androidx.compose.ui:ui-graphics-android:1.12.1` (`classes.jar` `javap`) | **존재하지 않음** | `drawIntoCanvas { canvas.drawVertices(...) }` 및 `Canvas(ImageBitmap).drawVertices(...)` 사용 |
| `Canvas.drawVertices` | `ui-graphics-android:1.12.1` (`AndroidCanvas`), `org.jetbrains.compose.ui:ui-graphics-iossimulatorarm64:1.12.2` (`SkiaBackedCanvas`) | **공통 지원**. 단 `AndroidCanvas.drawVertices` 바이트코드는 `blendMode` 인자를 무시하고 `android.graphics.Canvas.drawVertices`로 직접 전달 | `whiteColors`(`Color.White`) + `BlendMode.Modulate` 고정 |
| `Vertices` 생성자 | `ui-graphics-android:1.12.1` (`Vertices.class` `javap`) | `textureCoordinates.size == positions.size`와 `colors.size == positions.size` 검증 강제. 인덱스를 `i2s`로 `ShortArray` 변환. 호출마다 `FloatArray` 2개, `IntArray` 1개, `ShortArray` 1개 할당 | 정점 수 ≤ `32,767` 강제(`40×60` = 2,501). `whiteColors`/`texCoords`/`indices` 리스트 1회 생성, 정착 후 `Vertices` 캐싱 |
| `ImageShader` / `Bitmap.makeShader` | `ui-graphics-android:1.12.1` (`AndroidShader_androidKt`), `ui-graphics-iossimulatorarm64:1.12.2` (`SkiaShader.skiko.kt`), `skiko-iossimulatorarm64:0.156.0` (`SamplingMode.kt`) | Android는 `BitmapShader` + `Paint.setFilterBitmap(true)`(선형 보간). iOS `ActualImageShader`는 `Bitmap.makeShader` 기본값 `SamplingMode.DEFAULT`(`FilterMode.NEAREST`) 사용 | 4줄 `expect/actual` `createLinearImageShader`: iOS에서 `SamplingMode.LINEAR` 명시 |
| Android `Canvas.drawVertices` 하드웨어 가속 | Android 공식 Hardware Acceleration 문서 (`developer.android.com`) + `android.jar` | 하드웨어 가속 지원은 **API 29+**부터 시작. API 24~28 하드웨어 캔버스 미지원 | `supportsHardwareDrawVertices()` (`SDK_INT >= 29`). API 24~28은 재사용 소프트웨어 `scratchBitmap`에 `Canvas.drawVertices` 후 `drawImage` |
| `ImageBitmap.readPixels` / `hasAlpha` | `ui-graphics-android:1.12.1`, `ui-graphics-iossimulatorarm64:1.12.2` | **공통 지원** (`readPixels(buffer, startX, startY, width, height, bufferOffset, stride)`) | 1행 버퍼(≤ 8KB) 순회로 알파 스캔 및 512px `alphaMap` 생성 |
| `withFrameNanos` | `androidx.compose.runtime:runtime-android:1.12.1`, `runtime-iossimulatorarm64:1.12.1` | **공통 지원** (`MonotonicFrameClockKt.withFrameNanos`) | `isPhysicsActive && isForeground` 조건에서만 프레임 루프 실행 |
| `LifecycleResumeEffect` | `androidx.lifecycle:lifecycle-runtime-compose-android:2.11.0`, `lifecycle-runtime-compose-iossimulatorarm64:2.11.0` | **공통 지원** (`onPauseOrDispose` 포함) | 백그라운드 전환 시 프레임 루프 즉시 중단, 포그라운드 복귀 시 재개 |
| `MotionDurationScale` / `Reduce Motion` | `ui-android:1.12.1`, `ui-iossimulatorarm64:1.12.2` | Android는 `ANIMATOR_DURATION_SCALE`을 동적 관찰. iOS klib은 `UIAccessibilityIsReduceMotionEnabled`를 호출하지만 `UIAccessibilityReduceMotionStatusDidChangeNotification` 관찰 문자열 부재 | `expect @Composable fun rememberReduceMotionEnabled(): Boolean`으로 양 플랫폼 OS 설정 직접 조회 + `LifecycleResumeEffect` 복귀 시 재조회 |
| 접근성 `customActions` · `progressBarRangeInfo` · `setProgress` | `ui-android:1.12.1`, `ui-iossimulatorarm64:1.12.2` | **공통 지원** (`SemanticsPropertiesKt`) | 캔버스 대체 액션 및 슬라이더 10% 증감 접근성 공통 구현 |
| iOS PNG 알파 디코딩 | `platform/media/src/iosMain/.../IosPhotoLibrary.kt:222` (코드 확인) | 기존 `UIImageJPEGRepresentation` 경유로 **PNG 알파 채널 손실** | `CGBitmapContextCreate` → Skia `Bitmap.installPixels`로 교체해 알파 보존 |

### Android / iOS 구현 차이 요약

| 항목 | Android | iOS |
| --- | --- | --- |
| 선형 `ImageShader` | `ImageShader(image, Clamp, Clamp)` + `FilterQuality.Low` | `asSkiaBitmap().makeShader(CLAMP, CLAMP, SamplingMode.LINEAR)` |
| 화면 `drawVertices` | API 29+: GPU 직접 출력. API 24~28: 재사용 소프트웨어 `scratchBitmap`(≤ 1024px) 경유 | 모든 버전(15.5+): Skia/Metal 직접 출력 |
| 원본 크기 조회 (`dimensions`) | `BitmapFactory(inJustDecodeBounds)` + `ExifInterface` 방향 보정 | `PHAsset.pixelWidth` / `pixelHeight` |
| 축소 디코딩 (`decode`) | API 28+: `ImageDecoder` 정확 축소. API 24~27: 2의 거듭제곱 `inSampleSize` + `upright` | `PHImageManager` `AspectFit` + `ResizeModeExact` + `CGBitmapContext` 직접 변환 |
| Reduce Motion 감지 | `Settings.Global.ANIMATOR_DURATION_SCALE == 0f` | `UIAccessibilityIsReduceMotionEnabled()` |
| 고주사율 (120Hz) | 시스템 주사율 연동 (`withFrameNanos`) | `CADisableMinimumFrameDurationOnPhone = true` 적용됨 (`Info.plist:29-30`) |
| 백그라운드 저장 보호 | 프로세스 생존 중 `viewModelScope` 유지 | `UIApplication.beginBackgroundTaskWithExpirationHandler` |

---

## 테스트 전략

테스트는 `kotlin-testing-kmp` 피라미드 원칙에 따라 빠른 `commonTest` 중심으로 구성하고, 실제 픽셀 렌더링과 성능은 `iosTest`, Android 계측 테스트, 실기기 프로파일링으로 검증합니다.

### 1. 테스트 계층 구성

| 계층 | 위치 / 실행 명령 | 검증 대상 |
| --- | --- | --- |
| **공통 단위 테스트 (`commonTest`)** | `feature/editor/src/commonTest/.../mochi/` · `composeApp/src/commonTest` · `core/designsystem/src/commonTest` (`./gradlew test allTests`) | `MochiPhysicsEngineTest`, `MochiMeshDeformerTest`, `MochiMaskBufferTest`, `SaveResolutionPolicyTest`, `MochiEditViewModelTest`, `BackStackTest`, `AdaptiveTest`, `ZoomTest` |
| **Android 디코딩 단위 테스트 (`androidHostTest`)** | `platform/media/src/androidHostTest/` (`./gradlew :platform:media:test`) | `DecodeSizeTest` 확장: EXIF 8방향 `dimensions()` 폭·높이 교환, `decode(maxSidePx)` 12MP/48MP/파노라마 크기 검증 |
| **iOS Skia 픽셀·저장 테스트 (`iosTest`)** | `feature/editor/src/iosTest/.../mochi/MochiRenderSaveTest.kt` (`./gradlew :feature:editor:iosSimulatorArm64Test`) | 실제 Skia `Canvas.drawVertices` + `SamplingMode.LINEAR` + `toPixelMap()` + JPEG 95 라운드트립(변형 픽셀 이동, 고정 영역 보존 ±2/255, 투명 PNG `#FFFFFF` ±2/255, 사전 축소 저장 크기) |
| **Android 렌더링 호환성 테스트 (에뮬레이터/기기)** | API 24·27·28·34 에뮬레이터/실기기 수동 또는 계측 테스트(`MochiAndroidRenderTest`) | API 24~27/28 소프트웨어 폴백과 API 29+ 하드웨어 `drawVertices` + `BitmapShader` 출력 대조(크래시 0, 경계 줄 0px, 채널 색 오차 ≤ ±2/255) |
| **iOS E2E UI 테스트 (`iosAppUITests`)** | `iosApp/iosAppUITests/IcecFlowUITests.swift` (`xcodebuild test`) | `testMochiEditFlow`: 팔레트 `Mochi` → 드래그 변형 → Undo/Redo → 원본 비교 → 저장 → Result → `Edit again` 복원 → 이탈 확인 Dialog |
| **접근성·수동 점검 체크리스트** | Android TalkBack / iOS VoiceOver 실기기 | 48dp 터치 영역, 글꼴 200% 잘림 없음, `customActions`로 드래그 없이 변형·저장 완료, `Reduce Motion` ON 정착 확인 |

### 2. AC-01 ~ AC-21 검증 대응표

| AC ID | 검증 테스트 / 절차 | 주요 단언(Assertion) 및 통과 기준 |
| --- | --- | --- |
| `AC-01` | `BackStackTest`, `MochiEditViewModelTest`, `testMochiEditFlow` | `PhotoPreview → push MochiEdit`, 무변경 `RequestBack` 시 `ExitToPalette` 즉시 발행 |
| `AC-02` | `MochiMeshDeformerTest`, `MochiEditViewModelTest` | 진입 직후(`hasCustomMask == false`) 불투명 픽셀 드래그 1프레임 내 `maxVertexDelta > 0f` |
| `AC-03` | `MochiPhysicsEngineTest`, `MochiEditViewModelTest` | 놓기 후 고정점 생성, 8개 누적, 9번째 새 위치 시도 시 목록 불변 + `MaxPinnedPointsReached` 발행 |
| `AC-04` | `MochiPhysicsEngineTest`, `MochiEditViewModelTest` | 반경 `radiusRatio * 0.5f` 내 드래그 시 `pinnedPoints.size` 불변, 대상 점 `targetDelta`만 갱신 |
| `AC-05` | `MochiPhysicsEngineTest` | 놓기 후 스프링 진동 → `posErr < 0.0008f && speed < 0.015f` 도달 시 `currentDelta == targetDelta`, `isPhysicsActive == false`(0fps) |
| `AC-06` | `MochiEditViewModelTest`, `ZoomTest`, `testMochiEditFlow` | 2손가락 감지 시 `DeformDragCancel`/`MaskStrokeCancel`로 직전 상태 원복, `ZoomState.scale in 1f..4f`, 빈 영역 0px |
| `AC-07` | `MochiMaskBufferTest`, `MochiMeshDeformerTest` | 브러시 > 0, 지우개 중심 1회 0, 페더링 경계 반복 0 도달(`< 0.5/255`), 고정 영역 정점 변위 `== 0f`, 전부 0 시 `hasCustomMask == false` |
| `AC-08` | `MochiEditViewModelTest` (Fake `FaceDetector`) | 검출 성공 시 `FaceBounds` 내부 마스크 > 0, 얼굴 0개/예외/10초 초과 3분기 비차단 Snackbar 발행 및 `Mask` 모드 유지 |
| `AC-09` | `MochiMeshDeformerTest` | `intensity=1.0`, `radius=0.30`, 8점 중첩 전수 검사: 외곽 정점 변위 `== 0f`, 모든 삼각형 `signedArea >= 0.15 * originalArea` |
| `AC-10` | `MochiEditViewModelTest` | Undo 20단계 상한(21번째 최구 항목 삭제), Redo 분기 초기화, 복원/유지 범위(`ZoomState`·모드 유지, `isComparingOriginal` 해제), `ResetDeform` 마스크 유지 + `Undo` 복원 |
| `AC-11` | `MochiEditViewModelTest`, `MochiMeshDeformerTest` | 파라미터 2종 확인, 슬라이더 변경 즉시 메쉬 갱신, `isComparingOriginal` 원본 분기 및 5종 자동 해제(재탭·드래그·Mask 전환·Undo/Redo·초기화) |
| `AC-12` | `MochiEditViewModelTest`, `MochiRenderSaveTest` (`iosTest`) | `canSave == (pinnedPointCount >= 1)`, 고정 영역 점 유지, 저장 중 차단, 변형 영역 픽셀 변화, 고정 영역 비압축 오차 0 / JPEG 95 오차 ≤ ±2/255, 원본 무변경 |
| `AC-13` | `BackStackTest`, `MochiEditViewModelTest`, `testMochiEditFlow` | 저장 성공 시 `Route.Result(savedPhotoId)` `push`, 시스템 뒤로가기 차단, `다시 편집하기` `pop` 후 고정점·마스크·파라미터·Undo·`ZoomState` 일치 |
| `AC-14` | `MochiEditViewModelTest`, `MochiRenderSaveTest` (`iosTest`) | 부분 투명 1회 Snackbar + `alpha < 0.05` 잡기 거부, 전체 투명 `canSave == false` + Snackbar, JPEG 저장 투명 영역 RGB `#FFFFFF` ±2/255 |
| `AC-15` | `SaveResolutionPolicyTest`, `MochiEditViewModelTest`, `MochiRenderSaveTest`, `DecodeSizeTest` | 사전 픽셀 상한 초과 시 저장 전 1회 Snackbar + 축소 해상도 저장, `Route.Result` 무변경, `NoSpace`/`NoPermission`/`Failed` 3분기 복구, 이탈 Dialog 동시 차단 |
| `AC-16` | `MochiEditViewModelTest` | `OnBackground` 시 `isPhysicsActive` 루프 중단(호출 0/s), `OnForeground` 복원, `Saving` 중 백그라운드 유지·중복 차단·복귀 Effect 소비 |
| `AC-17` | `MochiEditViewModelTest`, `testMochiEditFlow` | 변경 있음 `RequestBack` → `showExitDialog = true`, `ConfirmExit` → `ExitToPalette`, `DismissExitDialog` → 상태 유지 |
| `AC-18` | `MochiEditViewModelTest`, 수동 TalkBack/VoiceOver 점검 | 48dp 터치 영역, 글꼴 200% 무잘림, `customActions` 등록 및 전체 투명/로드 실패 시 `canAccessibilityAddCenterDeform == false` |
| `AC-19` | `MochiPhysicsEngineTest` | `reduceMotion = true`에서 놓기 후 정착 프레임 수 ≤ 1, overshoot = 0 |
| `AC-20` | `AdaptiveTest`, `ZoomTest` | Portrait/Landscape/2단(`isSideBySide()`)/힌지 분할 전환 시 편집 상태 유지 및 `ZoomState.offset` 재제한 |
| `AC-21` | AC-21 성능·호환성 벤치마크 프로토콜 (아래 3절) | 60Hz ≥ 55fps(p95 ≤ 16.7ms), 120Hz ≥ 90fps(p95 ≤ 11.1ms), 유휴 0fps, 12MP 저장 ≤ 1.5s, API 24~27 합격 기준 충족 |

### 3. AC-21 성능 및 API 24~27 호환성 측정 프로토콜

모든 성능 측정은 Release 성격 빌드(`androidApp` R8 release 또는 profileable release, iOS Release)에서 warm-up 1회 후 본 측정 5회 반복으로 기록합니다([품질 전략](../development/quality.md#성능-기준-환경)).

1. **표준 테스트 이미지 세트**:
   - `img_12mp_4x3.jpg`: `4032 × 3024` (12.2MP, EXIF Orientation 6 포함)
   - `img_48mp_4x3.jpg`: `8000 × 6000` (48MP, 사전 픽셀 상한 축소 대상)
   - `img_pano.jpg`: `10000 × 2000` (20MP 파노라마, 긴 변 상한 대상)
   - `img_alpha.png`: `1024 × 1024` (부분 투명 PNG, 어두운 외곽선 포함)
   - `img_empty_alpha.png`: `512 × 512` (전체 투명 PNG)
2. **측정 대상 기기 등급**:
   - Android 60Hz 중저사양 또는 API 24~27 에뮬레이터/실기기 1대
   - Android 120Hz 중급~플래그십 실기기(API 34+) 1대
   - iOS 60Hz 기기 1대(또는 시뮬레이터 기능 확인) + iOS 120Hz ProMotion 실기기 1대
3. **항목별 측정 도구와 합격 기준**:
   - **Android FPS · p95 프레임 시간**: `adb shell dumpsys gfxinfo com.studioham.icec reset` 후 10초 연속 드래그·놓기 반복 → `dumpsys gfxinfo com.studioham.icec framestats` 및 Perfetto `Choreographer` 추출. 60Hz: ≥ 55fps, p95 ≤ 16.7ms. 120Hz: ≥ 90fps, p95 ≤ 11.1ms.
   - **iOS FPS · p95 프레임 시간 · GC**: Xcode Instruments(`Core Animation FPS`, `Time Profiler`, `Allocations`). 120Hz ProMotion: ≥ 90fps(권장 120fps), p95 ≤ 11.1ms, 10초 드래그 후 메모리 누수(미회수 증가분) 0MB.
   - **유휴 CPU / 프레임 루프 0fps**: 정착 완료 1초 후 및 백그라운드 전환 후 10초간 `withFrameNanos` 카운터가 정확히 `0`인지 계측 로그로 확인.
   - **저장 시간 및 피크 메모리**: `TimeSource.Monotonic`으로 `decode`, `deform+draw`, `save` 구간별 밀리초 기록 + Android `dumpsys meminfo` / iOS `VM Tracker` 피크 기록. 합격: `img_12mp_4x3.jpg` 총 저장 ≤ 1.5초, 48MP·파노라마 OOM 크래시 0건.
   - **메쉬 칸 수 확정 실험**: `32×48`, `40×60`, `48×72` 3조건으로 120Hz p95 프레임 시간과 4배 확대 시 윤곽 계단 여부를 비교해 최종 기본값을 확정합니다.
   - **Android API 24~27 호환성 합격 기준**: API 24·27 에뮬레이터에서 `img_12mp_4x3.jpg`와 `img_alpha.png`를 변형·저장. 크래시 0건, `TileMode.Clamp` 경계 늘어남·검은 줄 0px, 기준 소프트웨어 Skia 렌더 대비 `BlendMode.Modulate` + `Color.White` 채널 색 오차 ≤ ±2/255.

---

## Acceptance Criteria

- [ ] `PhotoPreview` 3번째 도구(`모찌`)에서 `Route.MochiEdit(photoId)`로 진입하고 `Route.Result(savedPhotoId)`를 변경 없이 재사용한다 (`AC-01`, `AC-13`)
- [ ] 진입 즉시 전체 영역 변형, 최대 8개 고정점 누적·재잡기, 탄성 정착 및 유휴 0fps가 동작한다 (`AC-02`~`AC-05`)
- [ ] 2손가락 줌·팬 우선과 1손가락 편집 취소·전환이 모든 배율에서 동작한다 (`AC-06`)
- [ ] 수동 브러시·지우개(0 도달 규칙)·`얼굴 자동 선택`·`영역 지우기`가 정점 변위에 정확히 반영된다 (`AC-07`, `AC-08`)
- [ ] 최대 파라미터·8점 중첩에서도 외곽 정점 변위 0, 모든 삼각형 면적 ≥ 15%를 유지한다 (`AC-09`)
- [ ] 20단계 Undo/Redo, `초기화`, 2종 파라미터, `원본 비교` 5종 자동 해제가 동작한다 (`AC-10`, `AC-11`)
- [ ] `canSave = pinnedPointCount >= 1`, 정지 JPEG 95 저장, 투명 PNG `#FFFFFF` 합성, 사전 픽셀 상한 안내 및 오류 복구가 동작한다 (`AC-12`, `AC-14`, `AC-15`)
- [ ] 백그라운드 루프 중단·저장 유지, 이탈 확인 Dialog, 접근성(`48dp`·`customActions`·`Reduce Motion`), Adaptive 레이아웃이 동작한다 (`AC-16`~`AC-20`)
- [ ] 60Hz/120Hz 프레임 시간, 12MP 저장 1.5초, API 24~27 호환성 벤치마크가 합격 기준을 충족한다 (`AC-21`)
