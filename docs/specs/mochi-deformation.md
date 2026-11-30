# 모찌 이미지 변형

> 상태: Proposed
> SSOT: Git Repository
> 관련 요구사항: ICEC LLM Wiki `planning/mochi-deformation/feature-spec.md` (Gate 2 통과본, `c1f28f1`) · `planning/mochi-deformation/ui-ux-spec.md` · `planning/mochi-deformation/design-handoff.md` · `planning/mochi-deformation/reverse-engineering.md` · `planning/mochi-deformation/project-analysis.md` · Figma `Mochi Deformation (Draft)` (`645:120`)
> 관련 결정: [UX-003~006](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-decisions.md#ux-003), [UX-008](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-decisions.md#ux-008), [UX-009](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-decisions.md#ux-009), [UX-014](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-decisions.md#ux-014), [UX-016](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-decisions.md#ux-016), [UX-032~035](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-decisions.md#ux-032), [UX-039~040](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-decisions.md#ux-039), [UX-043](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-decisions.md#ux-043), [UX-045](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-decisions.md#ux-045), [ADR-0004](../adr/0004-common-mosaic-rendering.md), [ADR-0005](../adr/0005-basic-photo-edit.md), [ADR-0006](../adr/0006-mochi-deformation-architecture.md)
> 최종 검토일: 2026-11-30

## 중간 인터페이스

이 절은 Phase 3 디자인(P3-A)과 아키텍처(P3-B)의 동기화 계약입니다. `feature-spec.md` 10절, Gate 2 결정(D1~D6), MAIN TASK 용어 결정(D7: 문서 작업 단계 "Phase N"과 후속 출시 "2차 확장(v2)" 구분), Gate 3-A 결정(D8~D13)을 따릅니다. 이 문서에서 `고정점`은 사용자가 변형해 화면에 고정한 제어점을 뜻합니다.

### 화면과 Navigation

- `Route.PhotoPreview(photoId)`: 3번째 도구 버튼 `모찌`(`Mochi`)를 추가합니다. 실행 시 `Route.MochiEdit(photoId)`를 `push`합니다.
- `Route.MochiEdit(photoId)`: `Deform`(변형)과 `Mask`(영역 지정) 두 모드를 전환합니다. 변경이 없으면 즉시 `pop`합니다. 변경이 있으면 이탈 확인 Dialog를 엽니다.
- `Route.Result(savedPhotoId)`: 기존 `ResultScreen`과 `Route.Result`를 변경 없이 재사용합니다. 저장 성공 시 `push`합니다. `다시 편집하기`는 `pop`으로 편집 세션을 복원합니다.

### UiState · Intent · Effect 계약

```kotlin
enum class MochiToolMode { Deform, Mask }
enum class MaskBrushTool { Brush, Eraser }

data class MochiParams(
    val intensity: Float = 0.5f,    // 0f..1f (변형 강도, 기본 50%)
    val radiusRatio: Float = 0.20f, // 0.12f..0.30f (영향 범위, 짧은 변 비율)
)

internal data class PinnedDeformPoint(
    val originU: Float,             // 0f..1f 원본 정규화 X
    val originV: Float,             // 0f..1f 원본 정규화 Y
    val rawDeltaX: Float,           // 물리 좌표계, 소프트 클램프 전 원본 드래그 변위 X
    val rawDeltaY: Float,           // 물리 좌표계, 소프트 클램프 전 원본 드래그 변위 Y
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
    val hasGrabbablePoint: Boolean = false, // 중앙 또는 가장 가까운 유효 지점 존재 여부 (AC-18, D05)
    val autoMaskLoading: Boolean = false,
    val params: MochiParams = MochiParams(),
    val pinnedPointCount: Int = 0,       // 0..8 (고정 영역에 들어간 고정점도 유지)
    val isComparingOriginal: Boolean = false,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val saving: Boolean = false,
    val showExitDialog: Boolean = false,
    val saveError: SaveError? = null,
    val saveFailures: Int = 0,
    val reduceMotion: Boolean = false,
) {
    val canResetDeform: Boolean
        get() = (pinnedPointCount > 0 || params != MochiParams()) && !saving && !autoMaskLoading

    val canSave: Boolean
        get() = pinnedPointCount >= 1 && !saving && !autoMaskLoading && imageLoaded && !isFullyTransparent

    val hasUnsavedChanges: Boolean
        get() = pinnedPointCount >= 1 || hasCustomMask

    val canCompareOriginal: Boolean
        get() = pinnedPointCount >= 1 && !saving && !autoMaskLoading

    val canClearMask: Boolean
        get() = hasCustomMask && !autoMaskLoading && !saving

    val canAccessibilityAddCenterDeform: Boolean
        get() = imageLoaded && hasGrabbablePoint && !isFullyTransparent && !saving && !autoMaskLoading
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
    data object AccessibilityResetZoom : MochiIntent // 화면이 줌 초기화, ViewModel 무시
}

sealed interface MochiEffect {
    data class Saved(val savedPhotoId: String) : MochiEffect
    data object ExitToPalette : MochiEffect
    data class ShowNotice(val notice: MochiNotice) : MochiEffect
    data object OpenAppSettings : MochiEffect
}
```

### 성능·물리·저장 상한 제약 (디자인 동기화 수치)

- **정착 곡선과 시간 (MAIN TASK 동기화 기준)**: 기본값(`변형 강도 50%`)은 감쇠비 `ζ = 0.75`, 고유 주파수 `f = 3.0Hz`, 약 `250ms` 정착입니다. `변형 강도 0~100%`에 따라 `f = 2.5~3.5Hz`, `ζ = 0.85~0.65`로 연동합니다.
- **패널 전환·배치와 애니메이션 감소 (Gate 3 통과, D07·FIX2·FIX3·FIX4)**:
  - 모드 패널 전환은 `tween(150ms, EaseOut)`(내용 crossfade, 높이 즉시 변경)을 적용합니다.
  - 세로 1단 배치에서 사진 영역은 남는 높이를 쓰는 유연한 요소이며 최소 높이 `PhotoMinHeight = 150.dp`(영역 라벨 `39dp` + 캔버스 여백 `32dp` + 사진 약 `80dp`)를 유지합니다(`MochiEditScreen.kt`).
  - 짧은 창 대응(`N03`, 순수 함수 `mochiControlsCap`·`mochiPinsSave`, `MochiLayoutTest` 0~1200dp 검증):
    - `mochiControlsCap(areaHeight)`는 `areaHeight - 150.dp`가 `164dp`(`SaveBlockHeight = 96.dp` + `MinScrollHeight = 68.dp`) 이상일 때만 상한을 반환합니다. `164dp` 미만이면 `null`을 반환합니다.
    - 상한이 `null`이면 화면 전체를 한 세로 스크롤 열(사진 `150dp` → 조작 → 저장)로 배치합니다(`MochiEditScreen.kt`).
    - `MochiControls`는 높이 제한이 없으면 자연 높이로 배치합니다. 높이가 `164dp` 이상이면 저장 CTA를 하단에 고정하고 조작 영역만 스크롤합니다. 높이가 `164dp` 미만이면 저장 CTA도 함께 스크롤합니다(`MochiControls.kt`).
  - 창 크기별 배치 예:
    - `390×280dp`(본문 `224dp`): 전체 스크롤.
    - `390×480dp`(본문 `424dp`): 사진 `150dp` + 조작 `274dp`(저장 `96dp` + 스크롤 `178dp`).
    - iPhone 17 Pro(본문 `722dp`): 조작 영역 자연 높이, 사진 열 약 `206dp`(캔버스 사진 약 `135dp`).
  - 조작 영역(이력 도구, 모드 탭, 모드 패널)은 자연 높이로 스크롤 없이 표시하며, 사진이 최소 높이 `150dp`에 닿는 작은 창에서만 스크롤합니다.
  - 모드 패널 영역 높이는 커스텀 `Layout`이 `Deform`·`Mask` 두 패널을 측정해 큰 쪽 높이로 고정합니다. 측정용 패널은 배치·그리기·터치·접근성(`clearAndSetSemantics {}`)에서 제외합니다.
  - Figma 간격 기준(`N04`, MAIN TASK 결정, `mochiRoomy(areaHeight)`):
    - Figma 간격(탭 하단→저장 `350dp`, 패널 최소 높이 `RoomyPanelHeight = 334.dp`)은 **본문 높이**(안전 영역·앱 바 제외) `RoomyHeight = 828.dp` 이상에서만 적용합니다.
    - `828dp`는 Figma 프레임 `884dp`에서 상단 바 `56dp`를 뺀 값입니다. iPhone 17 Pro(본문 `722dp`)에서는 적용하지 않고 사진 크기를 우선합니다(`MochiEditScreen.kt`, `MochiControls.kt`).
  - `reduceMotion == true`이면 놓기 반동 0회·1프레임 이내(`150ms` 이하) 정착을 적용하고, 모드 패널·도구 선택 표시·Snackbar 전환은 애니메이션 없이 즉시 표시합니다.
- **실시간 루프 분리**: 60/120fps 물리 적분과 메쉬 갱신은 `MochiUiState` 밖의 `MochiSimulationState`에서 draw-phase `frameTick`으로 실행합니다. 정착하거나 백그라운드로 전환하면 `withFrameNanos`를 중단해 `0fps`를 유지합니다.
- **메쉬 칸 수 시작안**: 짧은 변 `40`칸, 긴 변 최대 `60`칸입니다(최대 정점 `2,501`개 ≪ `Short.MAX_VALUE` `32,767`). AC-21 실측에서 `32×48`, `40×60`, `48×72`를 비교해 확정합니다.
- **사전 픽셀 상한 (D5·D8)**:
  - 일반 기기(Android API 29+ 및 RAM ≥ `4GiB` 보수적 기준, iOS RAM ≥ `4GiB`): `16,777,216px`(~16.7MP), 긴 변 `4,096px`.
  - 저메모리·구버전 기기(Android API 24~28 또는 RAM < `4GiB`·`isLowRamDevice`, iOS RAM < `4GiB`): `12,600,000px`(12.6MP, iPhone `4032×3024`·Pixel `4080×3072` 원본 보존), 긴 변 `4,096px`.
  - 저장 상한은 `PhotoLibrary.saveResolutionCap`(`platform/media`)이 제공합니다. 로드 시 헤더 크기만으로 초과 여부를 판정하고, 초과 시 저장 전에 비차단 Snackbar(`WillDownscaleOnSave`)를 1회 표시합니다.
- **안내 Snackbar와 이탈 Dialog (D6·D08, Gate 3 통과)**:
  - 모든 `MochiNotice` 안내는 화면 로컬 상태(`ShownNotice`, `MochiEditScreen.kt`)로 관리합니다. `Tone=Neutral`(액션 없음, `SaveErrorSnackbar`와 동일한 위치·크기) 비차단 Snackbar를 4초간 표시합니다(`liveRegion = Polite`).
  - 한 번에 Snackbar 1개만 표시합니다. `SaveErrorSnackbar`가 `NoticeSnackbar`보다 우선하며, 새 `MochiNotice`는 이전 안내를 대체합니다. 부분 투명과 사전 축소가 동시에 해당하면 `TransparentBackgroundWhite`와 `WillDownscaleOnSave`를 순차 발행해 마지막 축소 안내가 남습니다.
  - `showExitDialog` 또는 `saving`이 참으로 전환되면 활성 `NoticeSnackbar`를 즉시 소비(`notice = null`)하고 숨김 중 도착한 안내도 폐기해 다시 표시하지 않습니다(D08). `saveError`는 숨긴 동안에도 4초 타이머를 유지합니다.
  - 이탈 확인은 기존 `ExitDialog`를 재사용하고 본문(`body`)에 신규 문자열 키 `mochi_exit_body`를 전달합니다.
- **도구 팔레트와 힌지 임계값 (Gate 3 통과)**:
  - 3슬롯 팔레트(`358×222dp`, Figma `648:436`·`652:385`)의 버튼 앵커 `offset(x, y)`은 편집 `(28, 61)`, 모자이크 `(137, 60)`, 모찌 `(246, 61)`입니다.
  - `palette_background.xml`은 디자인 핸드오프 기준에 따라 기존 채움 `#242424`와 선 `#3F3F3F`(`1.5dp`)을 유지합니다(Figma `648:436`의 `#1E1E1E`/`#333333`과 다름).
  - 3버튼 가로 폴백 최소 폭과 `MinHingePane`(`PhotoPreviewScreen.kt`의 `private` 상수)은 **`253.dp`**(`ToolButton` `63dp × 3` + 간격 `16dp × 2` + 좌우 여백 `16dp × 2`)로 채택해 기존 `160.dp`를 대체합니다. 초안 `192.dp`는 폐기합니다.
  - `PhotoPreviewScreen` 가로 폴백 `Row`에 `padding(horizontal = 16.dp)`를 추가해 `253.dp` 계산의 좌우 여백 `16dp`와 일치시킵니다.
  - 팔레트 원형 도구 버튼 색은 기존 `ButtonFill`(`#2C2C2C`)과 `ButtonStroke`(`#737373`)을 그대로 유지합니다.
  - 폭 `253.dp` 미만 영역은 3버튼 세로 `Column` 폴백(가로 `Row`와 동일한 `16.dp` 간격, 세로 스크롤 적용)을 사용합니다.
- **MVP 제외 확인 (D1~D3)**: `순간 포착`, `탄성 복원` 모드 토글, `전체 채우기`, MP4·GIF 녹화는 MVP에 포함하지 않습니다.

---

## 목적

사용자가 정지 사진의 원하는 부위를 손가락으로 잡아당겨 탄성감 있게 변형하고 결과를 새 JPEG 정지 이미지로 저장하는 기술 계약을 정의합니다. Compose Multiplatform 공통 구현을 우선합니다. 성능 측정 근거 없이 저수준 네이티브 그래픽 스택을 선제 도입하지 않습니다.

## 범위

### MVP 포함

- `PhotoPreview` 3번째 도구(`모찌`) 진입과 `Route.MochiEdit(photoId)` 화면 추가
- `변형 유지` 단일 방식(최대 8개 고정점 누적, 중심 반경 내 재잡기, 놓기 시 탄성 정착)
- 선택적 `영역 지정`(부드러운 브러시 1종, 지우개 1종, 크기 슬라이더 1개, `영역 지우기`, 온디맨드 ML Kit `얼굴 자동 선택`)
- 통합 Undo/Redo(최대 20단계), 변형 `초기화`, `원본 비교` 토글, 2종 파라미터(`변형 강도`, `영향 범위`)
- 2손가락 핀치 줌(1~4배)·팬 우선, 1손가락 편집 고정
- 사전 픽셀 상한 기반 정지 JPEG 95 저장, 투명 PNG 체커보드 표시 및 `#FFFFFF` 배경 합성, 기존 `Route.Result(savedPhotoId)` 무변경 재사용
- 백그라운드 물리 중단·저장 유지, 접근성(`48dp`, `customActions`, `Reduce Motion`), Adaptive 레이아웃

### MVP 제외 (`2차 확장(v2)` 후보 및 영구 제외)

- `탄성 복원` 모드 토글 및 `순간 포착`
- MP4(H.264) / GIF 애니메이션 녹화·내보내기
- `영역 지정`의 `전체 채우기`
- 2손가락 동시 잡기, PNG 알파 유지 출력, 도구 간 연쇄 편집
- **제외 (`feature-spec.md` 7절 기준 영구 제외)**: 효과음(사운드), 내장 샘플 이미지, 클립보드 붙여넣기

---

## 계약

### 1. 모듈 배치와 의존성 경계

모찌 이미지 변형 기능은 기존 **`:feature:editor`** 모듈의 하위 패키지 **`com.studioham.icec.feature.editor.mochi`**에 배치합니다([ADR-0006](../adr/0006-mochi-deformation-architecture.md)). 네이티브 이미지·캔버스 타입을 사용하는 최소 어댑터는 기존 **`:platform:media`**의 **`com.studioham.icec.media.graphics`**에 격리합니다. 격리 대상은 `android.graphics.Bitmap`, `android.graphics.Canvas`, `org.jetbrains.skia.Bitmap`, `SamplingMode`입니다.

- **모듈 경계 준수 근거 ([Architecture v1](../architecture/overview.md), [모듈 경계](../architecture/module-boundaries.md), [플랫폼 기능 경계](../architecture/platform-capabilities.md))**:
  1. `Architecture v1`은 feature 모듈이 `Bitmap`, `UIImage`, `CGImage` 같은 네이티브 타입에 직접 의존하지 않도록 금지합니다.
  2. `:platform:media`는 이미 `api(compose.ui)`와 `asAndroidBitmap()`·`asSkiaBitmap()`을 소유합니다. `PhotoLibrary` 상한·디코딩과 `MeshCanvas`·`MaskOverlaySurface`를 `:platform:media`에 둡니다. 이로써 `:feature:editor`는 `androidMain`/`iosMain` 없이 **100% 순수 `commonMain`**을 유지합니다.
  3. `:feature:editor`는 필요한 의존성(`core:designsystem`, `platform:media`, `platform:face-detection`, `navigationevent-compose`)을 이미 소유합니다. 공용 `internal` UI(`SaveButton`, `ExitDialog`, `Saving`, `SaveErrorSnackbar`, `SaveError`, `saveOrError`)도 이미 보유합니다.
- **공개 표면 제한**:
  - `com.studioham.icec.feature.editor.mochi`는 `MochiEditScreen`, `MochiEditViewModel`, `MochiSaveSnapshot`과 공개 시그니처 계약 타입만 `public`으로 노출합니다.
  - 공개 계약 타입은 `MochiToolMode`, `MaskBrushTool`, `MochiParams`, `MochiNotice`, `MochiUiState`, `MochiIntent`, `MochiEffect`입니다.
  - `PinnedDeformPoint`, `MeshSpec`, `SaveResolutionPolicy`와 물리 엔진, 메쉬, 마스크, 알파, 렌더러는 `internal`로 격리합니다.
- **`MochiSaveSnapshot` 계약 (MAIN TASK 승인, D02)**:
  ```kotlin
  class MochiSaveSnapshot internal constructor(
      internal val mesh: MeshSpec,
      internal val displacementUv: FloatArray,
      internal val maskWeights: ByteArray? = null,
      internal val maskWidth: Int = 0,
  )
  ```
  - `MochiEditViewModel`의 공개 `renderForSave: (ImageBitmap, MochiSaveSnapshot) -> ImageBitmap` 매개변수를 위해 타입만 `public`으로 둡니다. 생성자와 속성(`mesh`, `displacementUv`, `maskWeights`, `maskWidth`)은 `internal`로 제한합니다.
  - `displacementUv`는 행 우선 정점별 `(du, dv)`를 `0..1` 사진 단위로 보관합니다. 커스텀 마스크가 활성이면 마지막 `update()`의 블러 마스크 가중치(`maskWeights`, `maskWidth`) 복사본을 포함해 저장 렌더에서 가중치 0 픽셀을 원본으로 복원합니다(D02).
- **`MochiEditViewModel` 생성자 시그니처**:
  ```kotlin
  class MochiEditViewModel(
      private val photoId: String,
      private val library: PhotoLibrary,
      private val faceDetector: FaceDetector,
      private val faceDetectTimeout: Duration = 10.seconds,
      private val renderForSave: (source: ImageBitmap, snapshot: MochiSaveSnapshot) -> ImageBitmap = ::renderMochiOffscreen,
  ) : ViewModel()
  ```
  - `AppGraph`는 변경하지 않습니다. `App.kt`의 `Route.MochiEdit` 엔트리에서 `viewModel { MochiEditViewModel(route.photoId, graph.photoLibrary, graph.faceDetector) }`와 `MochiEditScreen`을 연결합니다(T7 완료).
  - `renderForSave`는 새 인터페이스 계층 없이 함수 매개변수 하나로 저장 렌더링을 주입해 `commonTest`에서 네이티브 `ImageBitmap` 생성 없이 `NoSpace`/`NoPermission`/`Failed` 저장 오류 분기를 검증하게 합니다.
  - 저장 권한 설정 이동(`MochiEffect.OpenAppSettings`)은 `MochiEditScreen` 콜백으로 `graph.photoPermission.openSettings()`에 연결합니다.
- **2차 확장 시 분리 경로**: 2차 확장(v2)에서 영상·GIF 녹화(`AnimatedMediaExporter`)가 추가되면 모듈을 분리할 수 있습니다. `com.studioham.icec.feature.editor.mochi`는 `:feature:mochi`로, `com.studioham.icec.media.graphics`는 `:platform:image`로 옮깁니다.

```mermaid
flowchart TD
    App["composeApp (Route.MochiEdit)"] --> Editor["feature/editor (100% commonMain)"]
    subgraph EditorModule["feature/editor"]
        PP["PhotoPreviewScreen (+모찌 버튼)"]
        Shared["공용 internal UI (SaveButton, ExitDialog, Saving, SaveErrorSnackbar, saveOrError)"]
        Mochi["feature.editor.mochi (Engine, Mesh, Mask, Renderer, ViewModel, Screen)"]
    end
    Mochi --> Shared
    Editor --> DS["core/designsystem (IcecColors, Adaptive, ZoomState)"]
    Editor --> Media["platform/media (PhotoLibrary, media.graphics.MeshCanvas, MaskOverlaySurface)"]
    Editor --> Face["platform/face-detection (FaceDetector)"]
```

### 2. 공통 물리 연산 (`MochiPhysicsEngine`)

물리 엔진은 순수 Kotlin(`commonMain`)으로 구현합니다. 플랫폼 타입과 Compose UI 타입에 의존하지 않습니다.

#### 물리 좌표계

- 원본 정방향 이미지 크기를 `W × H`로 둡니다.
- 정규화 UV `(u, v)`는 `[0, 1] × [0, 1]`입니다.
- 물리 좌표 `(px, py)`는 이미지 짧은 변을 `1.0`으로 정규화합니다.
  - `scaleX = if (W >= H) W.toFloat() / H else 1f`
  - `scaleY = if (H > W) H.toFloat() / W else 1f`
  - `uvToPhysics(u, v) = (u * scaleX, v * scaleY)`
  - `physicsToUv(px, py) = (px / scaleX, py / scaleY)`
- 이 좌표계는 모든 종횡비에서 영향 반경(`radiusRatio`)과 브러시 반경(`brushRadiusRatio`)을 픽셀 기준 원으로 유지합니다.

#### 고정점과 파라미터 매핑

- 최대 고정점 수는 **8개**입니다(`MAX_PIN_POINTS = 8`).
- 각 고정점은 소프트 클램프 전의 원본 변위 `rawDelta = (rawDeltaX, rawDeltaY)`를 보관합니다.
- 현재 적용 목표 변위 `targetDelta`는 항상 현재 파라미터의 `L`로 `rawDelta`를 재클램프해 계산합니다.
  - 따라서 `변형 강도`나 `영향 범위`를 줄였다가 다시 키워도 기존 고정점의 당김 정보가 손실되지 않고 즉시 실시간 미리보기에 반영됩니다.
  - 파라미터 변경(`params` 대입) 시 드래그 중이 아닌 모든 고정점은 애니메이션 없이 즉시 새 목표 변위로 이동합니다(`settle`).
- `MochiParams(intensity = p ∈ [0, 1], radiusRatio = r ∈ [0.12, 0.30])`의 물리 매핑은 다음과 같습니다.

| 내부 물리 항목 | 수식 | 기본값 (`p = 0.5, r = 0.20`) | 역할 |
| --- | --- | --- | --- |
| 최대 변위 상한 `L` | `r * lerp(0.20f, 0.65f, p)` | `0.085` (짧은 변의 8.5%) | 과도한 늘어남 방지 |
| 바깥 팽창 계수 `bulge` | `lerp(0.03f, 0.14f, p)` | `0.085` | `t = 1/3` 정점의 볼록한 탄성감 |
| 드래그 추적 스프링 | `ω_drag = 60f rad/s`, `ζ_drag = 0.90f` | 고정 | 손가락 이동의 즉각적 추적 |
| 정착 진동 주파수 `f` | `lerp(2.5f, 3.5f, p)` Hz (`ω = 2πf`) | `3.0Hz` (`18.85 rad/s`) | 놓기 후 정착 속도 (MAIN TASK 동기화 기준) |
| 정착 감쇠비 `ζ` | `lerp(0.85f, 0.65f, p)` | `0.75` | 짧은 탄성 반동 후 약 `250ms` 정착 (`1/240s` 적분 검증) |
| 잡기 진입 보간 `T_ramp` | `0.055f` 초 (`55ms`) | `55ms` | 터치 직후 급격한 변위 점프 방지 |

#### 드래그·재잡기와 소프트 클램프

- 새 잡기 시작 시 역변환 원본 좌표 `origPx`는 이미지 내부, 알파 ≥ `0.05`, 활성 마스크 ≥ `0.05` 조건을 만족해야 합니다. 잡기 알파 판정은 512px 맵 대신 미리보기 실제 픽셀 1px `readPixels`(`MochiSimulationState.alphaAt`)로 수행합니다(D06). 전체 투명 판정은 기존 `alphaMap` 스캔을 유지합니다.
- **재잡기 판정 (AC-04)**: 기존 고정점 중 `distance(origPx, pin.originPx) <= params.radiusRatio * 0.5f`를 만족하는 가장 가까운 점이 있으면 새 점을 추가하지 않고 해당 고정점을 재잡기합니다.
  - 시작 시 `dragStartFingerPx`와 `initialRawDelta`를 기록하고 드래그 중 `rawDelta = initialRawDelta + (fingerPx - dragStartFingerPx)`로 갱신합니다.
- **놓기와 미이동 탭 취소**: `release()`는 Undo 기록 여부를 뜻하는 `Boolean`을 반환합니다. 드래그가 움직이지 않은 탭(`rawDelta == initialRawDelta`)은 `cancel()`로 취소해 고정점과 Undo 단계를 생성하지 않고 `false`를 반환합니다.
- **8개 상한 (AC-03)**: 재잡기 대상이 없고 고정점이 8개이면 기존 상태를 유지하고 `MochiEffect.ShowNotice(MochiNotice.MaxPinnedPointsReached)`를 발행합니다.
- **목표 변위 소프트 클램프**: `len = hypot(rawDelta.x, rawDelta.y)`에 대해 `target = if (len > 1e-6f) rawDelta / hypot(1f, len / L) else (0f, 0f)`를 적용합니다.
- **비유한 입력 무시 (D09 · FIX3)**: `MochiPhysicsEngine.grab`·`drag`는 `NaN`·무한대 좌표를 무시합니다. `applyParams`는 `NaN` 파라미터를 기본값으로 대체합니다. `MochiEditViewModel`도 `MaskStrokeStart`·`MaskStrokeMove`·`ChangeBrushSize`(`6d3a4d2`)·`PreviewParams`·`CommitParams`의 비유한 입력을 무시합니다.

#### 고정 시간 간격 하위 스텝과 정착 조건

- 유휴 후 프레임 루프의 첫 `step()`은 기준 시각이 없으므로 공칭 1/60초(`FIRST_FRAME_DT = 1f / 60f`)로 적분해 첫 프레임부터 변위를 반영합니다(D03). 루프가 중단되면 기준 시각과 잔여 시간을 초기화합니다.
- 이후 프레임 경과 시간은 `dt = ((frameNanos - prevNanos) * 1e-9f).coerceIn(0f, 1f / 30f)`로 제한합니다.
- 누적 시간을 고정 하위 스텝 `FIXED_DT = 1f / 240f`초(프레임당 최대 8회)로 적분합니다.
- 적분은 반암시적 오일러(Semi-implicit Euler) 방식을 사용합니다.
  ```kotlin
  val ax = omegaSq * (targetX - curX) - twoZetaOmega * vx
  val ay = omegaSq * (targetY - curY) - twoZetaOmega * vy
  vx += ax * FIXED_DT
  vy += ay * FIXED_DT
  curX += vx * FIXED_DT
  curY += vy * FIXED_DT
  ```
- **정착 판정 (AC-05)**: `!isDragging`, `ramp >= 1f`, `hypot(targetX - curX, targetY - curY) < 0.0008f`, `hypot(vx, vy) < 0.015f`를 모두 만족하면 `cur = target`, `v = (0, 0)`, `settled = true`로 확정합니다.
- **애니메이션 감소 (`reduceMotion == true`, AC-19)**: `DeformDragEnd` 시 즉시 `cur = target`, `v = (0, 0)`, `settled = true`로 설정합니다. 반동은 0회이고 1프레임 이내(`150ms` 이하)에 정착합니다.
- 모든 고정점이 `settled == true`이고 드래그 중인 점이 없으면 최종 정착 메쉬를 1회 그린 뒤 프레임 루프를 종료합니다(`0fps`).

### 3. 메쉬 구조와 찢어짐 방지 (`MochiMeshDeformer`)

- **메쉬 명세 (`MeshSpec`)와 칸 수 계산 (`mochiMeshSpec`)**:
  - `MeshSpec(cols, rows)`(`MochiContract.kt`)는 `cols`, `rows`, `vertexCount` 데이터와 `cols > 0`, `rows > 0`, `vertexCount <= Short.MAX_VALUE`(`32,767`) 검증만 담당합니다(`Vertices`의 `Short` 변환 오버플로 차단).
  - 메쉬 칸 수 계산은 `MochiMeshDeformer.kt`의 `mochiMeshSpec(width, height)`가 담당합니다. 기본값은 짧은 변 `40`칸, 긴 변 최대 `60`칸입니다.
    - `W <= H`: `cols = 40`, `rows = min(60, round(40 * H / W))`
    - `W > H`: `rows = 40`, `cols = min(60, round(40 * W / H))`
    - 최대 정점 수는 `(40 + 1) × (60 + 1) = 2,501`개, 삼각형은 `4,800`개, 인덱스는 `14,400`개입니다.
- **메쉬 정본 (`displacementUv`)과 픽셀 좌표 소유권**:
  - 메쉬 정본은 `MochiMeshDeformer.displacementUv: FloatArray(mesh.vertexCount * 2)`입니다. 행 우선 정점별 `(du, dv)`를 `0..1` 사진 단위로 보관합니다.
  - `MochiMeshDeformer`는 `deformedPixels`를 보관하지 않습니다. 미리보기 픽셀 좌표 변환은 렌더러 소유자(`MochiSimulationState`)가 수행하고, 저장 스냅샷은 `snapshot()`이 `displacementUv`와 마지막 `update()`의 커스텀 마스크 가중치(`maskWeights`, `maskWidth`) 복사본으로 `MochiSaveSnapshot`을 생성합니다(D02).
- **가장자리 고정 가중치**: 최외곽 행·열 정점(`r == 0 || r == rows || c == 0 || c == cols`)의 `edgeWeight`는 `0f`입니다. 가장자리에서 물리 거리 `0.02f`(짧은 변 2%)까지는 3차 smoothstep으로 `0f → 1f` 페이드합니다.
- **정점 변위 계산**:
  - 이전 프레임과 현재 프레임 영향 경계 상자(dirty bbox)의 합집합에 속한 정점만 갱신합니다.
  - 각 고정점 `i`의 유효 반경은 `R_i = r * (1f + 0.30f * (|curDelta_i| / L).coerceIn(0f, 1f))`입니다.
  - 거리 비율 `t = (d / R_i).coerceIn(0f, 1f)`에 대해 3차 감쇠 `w_i = (1f - 3t² + 2t³) * ramp_i`와 반지름 방향 팽창 `bulge * |curDelta_i| * (6.75f * t * (1f - t)²)`를 계산합니다.
  - 커스텀 마스크 활성 시 각 고정점 위치의 마스크 가중치(`raw < 0.05f`이면 `0f`)와 `MochiMaskBuffer`가 소유한 정점 마스크 가중치(`vertexWeights[k]`)를 함께 곱합니다. 고정 영역에 들어간 고정점은 목록에 유지되지만 렌더링 변위가 `0`으로 수렴합니다(D4).
  - 중첩 정규화: `delta = (Σ w_i * d_i) / max(1f, Σ w_i) * edgeWeight[k] * vertexWeights[k]`.
- **삼각형 분할 통일과 뒤집힘·찢어짐 방지 (AC-09, D01·D09)**:
  - 공통 삼각형 인덱스 `mochiMeshIndices`와 역변환 `toOriginal`은 Android `SkiaCanvas::drawBitmapMesh`와 동일한 좌상–우하 분할 `(v00, v01, v11)`(TL, BL, BR)·`(v00, v11, v10)`(TL, BR, TR)로 통일합니다(D01).
  - 영향 받은 정점에 인접한 모든 사각형 셀의 두 대각선 분할 삼각형 4개(`(v00, v10, v01)`, `(v01, v10, v11)`, `(v00, v10, v11)`, `(v00, v11, v01)`)의 부호 있는 면적을 검사합니다. 조건식 `!(smallest >= minCross)`으로 `NaN` 변위도 거부합니다(D09).
  - 두 대각선을 모두 검사하므로 모든 삼각형이 `signedArea >= 0.15f * originalArea`를 보장합니다.
  - 조건을 만족할 때까지 후보 변위 스케일 `α`를 `1.0 → 0.5 → 0.25 ...`(최대 8회)로 축소합니다. 8회 후에도 미달하면 직전의 유효 메쉬 좌표를 유지합니다.

### 4. 마스크 데이터 구조와 연산 (`MochiMaskBuffer`)

- **배열 구조**: 정방향 비율을 유지하며 긴 변을 최대 `512px`로 제한한 8비트 1채널 `ByteArray(maskW * maskH)`입니다(최대 `256KB`, 4:3 기준 `196KB`).
- **상태 전환 O(1) 판정**: `nonZeroPixels: Int` 카운터를 유지합니다. `nonZeroPixels == 0`이면 `hasCustomMask = false`(`전체 영역`), `> 0`이면 `hasCustomMask = true`(`선택 영역`)입니다(AC-07).
- **부드러운 원형 스탬프와 지우개 0 도달 규칙 (AC-07)**:
  - 중심 영역(`r <= 0.60 * R`): 강도 `a = 1.0f`. 브러시는 `255`, 지우개는 1회 통과로 즉시 `0`에 도달합니다.
  - 페더링 경계(`0.60 * R < r < R`): `u = (r - 0.60 * R) / (0.40 * R)`, `a = 1f - (3u² - 2u³)`.
    - 브러시: `old + round((255 - old) * a)`.
    - 지우개: `next = old * (1f - a)`. `next < 0.5f`이면 `0`으로 확정합니다. `a >= 0.05f`이고 `old > 0`이면 최소 1 감소시켜 `1/255` 정체를 막습니다.
    - 알려진 제약(MVP 허용): 같은 크기 지우개로 같은 위치를 지울 때 스탬프 최외곽 링(약 `r > 0.95R`, 값 ≤ `13/255`)이 남을 수 있습니다. 가중치 약 5% 이하로 시각 영향이 미미하고 잡기 판정 기준도 `MIN_WEIGHT`(`0.05`)이므로 MVP에서 허용하며, UX 검증에서 문제가 발견되면 `a >= 0.05` 조건을 재검토합니다.
  - 스트로크 보간: 연속 포인터 이동을 `max(1f, brushRadiusPx / 3f)` 이하 간격으로 재샘플링합니다.
  - 취소 복구: 스트로크 시작 시 단일 재사용 `strokeBackup` 버퍼에 복사합니다. `MaskStrokeCancel` 시 원복합니다.
- **블러와 정점 가중치 캐시**:
  - 변경된 경계 상자(블러 반경 `max(2, round(maxSide * 0.008f))` = 2~4px 확장)에만 분리형 2패스 박스 블러를 적용해 `blurred` 버퍼를 갱신합니다.
  - 변경 경계 상자 안의 메쉬 정점만 이중선형 보간해 `MochiMaskBuffer`가 소유하는 `vertexWeights: FloatArray(mesh.vertexCount)`를 갱신합니다.
- **재사용 마스크 오버레이 (`MaskOverlaySurface`, `:platform:media` `com.studioham.icec.media.graphics`)**:
  - `Mask` 모드에서만 `NeonLime`(`#E6FA00`, 최대 알파 `0.45f`) 반투명 오버레이를 표시합니다.
  - 매 프레임 `ImageBitmap`을 새로 만들지 않습니다. `expect class MaskOverlaySurface(width, height)`(`image: ImageBitmap`, `update(mask, color, left, top, right, bottom)`)가 단일 `ImageBitmap`과 단일 픽셀 버퍼를 최초 1회 할당합니다(칠하기 중 프레임당 힙 할당 0바이트).
  - Android는 dirty rect 구간만 `IntArray`에 기록한 뒤 `Bitmap.setPixels`로 부분 갱신합니다.
  - iOS Skia `Bitmap.installPixels`는 부분 업로드를 지원하지 않습니다. 따라서 dirty rect 픽셀만 재사용 Kotlin `ByteArray`에서 갱신한 뒤 전체 `ByteArray`를 `installPixels`로 다시 연결합니다. `ColorType.BGRA_8888`과 `ColorAlphaType.PREMUL`을 사용하므로 각 픽셀을 premultiplied 바이트(`rgb * alpha / 255`)로 계산해 `[B, G, R, A]` 순서로 기록합니다.
  - 변형된 사진 위 오버레이 렌더링은 두 번째 `MochiRenderer`(`MochiSimulationState.maskRenderer`)가 `maskOverlay.image`와 공유 `deformedPixels`로 그립니다(D01). iOS 가변 비트맵 셰이더는 생성 시점 픽셀 사본을 쓰므로 `flushMask()`에서 `maskRenderer.invalidate(imageChanged = true)`로 셰이더를 재생성합니다(T7의 별도 `OverlayMesh`는 FIX1에서 삭제). 원본 비교 중 오버레이는 평면 사각형(`drawImageRect`)으로 그립니다.
- **얼굴 자동 선택 (`RunAutoFaceMask`, AC-08)**:
  - `FaceDetector.detect(photoId)`를 `withTimeout(10.seconds)`로 호출합니다.
  - 얼굴 ≥ 1이면 각 `FaceBounds`에 내접하는 부드러운 타원(중심 `0.70` 반경 `255`, 바깥 `0.30` 반경 페더링)을 기존 마스크와 픽셀별 `max` 합집합으로 합치고(`fillFaces`), 변경이 있을 때만 Undo 1단계를 기록합니다.
  - 얼굴 0개이면 `MochiNotice.AutoFaceNoFace`, 예외·10초 초과이면 `MochiNotice.AutoFaceFailed` 비차단 Snackbar를 발행하고 기존 마스크와 `Mask` 모드를 유지합니다.

### 5. 좌표 변환과 제스처 우선순위

- **EXIF 방향**: `PhotoLibrary`와 `FaceDetector`의 모든 결과는 정방향(upright) 기준입니다([ADR-0005](../adr/0005-basic-photo-edit.md)).
- **화면 ↔ 정규화 UV**: `ZoomState.photoRect(imageSize, canvasSize)`가 반환하는 `shown: Rect`를 그리기와 터치 역변환이 공유합니다. `u = (touch.x - shown.left) / shown.width`, `v = (touch.y - shown.top) / shown.height`.
- **변형된 메쉬 위 역변환**: `Deform` 모드와 `Mask` 모드 터치 시 활성 영향 상자 안의 좌상–우하 분할 삼각형 `(k00, k01, k11)`·`(k00, k11, k10)`에서 무게중심 좌표 `(λ0, λ1, λ2)`를 계산해 원본 좌표 `origUv`를 역산합니다(D01). 영향 상자 밖이거나 `isComparingOriginal == true`이면 `(u, v)`를 그대로 씁니다.
- **제스처 우선순위 (AC-06)**:
  - `Canvas` Modifier 순서는 `.pointerInput(editGesture)` → `.zoomable(zoom, singleFingerPan = false, key = imageSize)`입니다.
  - 1손가락 터치 중 두 번째 손가락이 감지되면(`event.changes.count { it.pressed } >= 2`) 즉시 `DeformDragCancel` 또는 `MaskStrokeCancel`을 호출합니다. 이벤트를 소비하지 않아 `.zoomable`이 핀치 줌(1~4배)·팬을 처리합니다.
  - 모든 손가락이 떨어질 때까지 새 1손가락 편집을 시작하지 않습니다.
  - 캔버스 좌우 여백은 `WindowInsets.systemGestures.only(WindowInsetsSides.Horizontal).union(WindowInsets(16.dp, 16.dp, 16.dp, 16.dp))`을 적용합니다.

### 6. 렌더링 구조와 플랫폼 호환성

미리보기와 오프스크린 저장은 동일한 `MochiMeshDeformer` 격자와 공통 `Canvas.drawVertices`를 기본 경로로 사용합니다([ADR-0004](../adr/0004-common-mosaic-rendering.md), [ADR-0006](../adr/0006-mochi-deformation-architecture.md)).

#### 공통 렌더링 호출과 플랫폼 보완 (`:platform:media` `com.studioham.icec.media.graphics.MeshCanvas`)

1. **`DrawScope.drawVertices` 부재 대응**: 화면 미리보기는 `drawIntoCanvas` 내부에서, 오프스크린 저장은 `Canvas(resultImageBitmap)`에서 `Canvas.drawVertices(vertices, BlendMode.Modulate, paint)`를 호출합니다.
2. **`Vertices` `colors` 필수 및 Android `blendMode` 무시 대응**:
   - 정점 수만큼 `Color.White`로 채운 `whiteColors` 리스트를 메쉬 생성 시 1회 만들고 재사용합니다.
   - `BlendMode.Modulate`를 전달해 iOS(`SkiaBackedCanvas`)와 Android(`AndroidCanvas`) 모두 `텍스처 색 × 흰색 = 원본 색`으로 일치시킵니다.
3. **텍스처 좌표 단위와 이미지 픽셀 공간 캐싱**:
   - `textureCoordinates`와 `positions`는 모두 이미지 픽셀(텍셀) 좌표 `(0..image.width, 0..image.height)`를 사용합니다.
   - `drawIntoCanvas`에서는 `canvas.save()`, `canvas.translate(shown.left, shown.top)`, `canvas.scale(shown.width / previewW, shown.height / previewH)` 순서로 변환한 뒤 메쉬를 그립니다.
   - 정착 후 2손가락 줌·팬 중에는 `Vertices`를 재생성하지 않고 캐시된 `Vertices`를 0할당으로 재사용합니다.
4. **iOS `ImageShader` 최근접 보간 결함 대응 (klib IR 검증 완료)**:
   - Compose 1.12.2 iOS의 `ImageShader(image)`는 Skiko `SamplingMode.DEFAULT`(`FilterMode.NEAREST`)를 사용합니다.
   - `com.studioham.icec.media.graphics.createLinearImageShader(image: ImageBitmap): Shader`를 사용합니다. iOS 구현은 `image.asSkiaBitmap().makeShader(FilterTileMode.CLAMP, FilterTileMode.CLAMP, SamplingMode.LINEAR).asComposeShader()`를 반환합니다. Android는 `ImageShader(image, TileMode.Clamp, TileMode.Clamp)`를 반환하고 `drawMeshGrid`에서 `paint.filterQuality = FilterQuality.Low`를 설정합니다.
5. **Android API 24~28 화면 미리보기: `Canvas.drawBitmapMesh` 채택 (D11) 및 공통 `MochiRenderer`**:
   - **근거**: Android 공식 Hardware Acceleration 문서([developer.android.com/develop/ui/views/graphics/hardware-accel](https://developer.android.com/develop/ui/views/graphics/hardware-accel))와 `android-37.2/android.jar` `javap`에서 다음 사실을 확인했습니다.
     - `Canvas.drawVertices()` 하드웨어 가속은 **API 29**부터 지원합니다.
     - `Canvas.drawBitmapMesh(Bitmap, int meshWidth, int meshHeight, float[] verts, int vertOffset, int[] colors, int colorOffset, Paint)`는 **API 18**부터 하드웨어 가속을 지원합니다.
   - **적용 구조 (`com.studioham.icec.media.graphics.Canvas.drawMeshGrid`와 `MochiRenderer`)**:
     - `Canvas.drawMeshGrid(image, cols, rows, deformedPixels, paint, verticesProvider, shaderProvider)`는 `verticesProvider: () -> Vertices`와 `shaderProvider: () -> Shader`를 지연 평가 매개변수로 받습니다. 플랫폼 분기 안에서 실제로 `drawVertices`를 실행할 때만 `Vertices`와 `Shader`를 생성합니다.
     - `MochiMeshDeformer`는 정규화 변위 `displacementUv`만 보관합니다. 미리보기 픽셀 좌표 배열 `deformedPixels: FloatArray((cols + 1) * (rows + 1) * 2)`는 렌더러 소유자(`MochiSimulationState`)가 변환해 유지합니다.
     - 공통 렌더러 `MochiRenderer(image, mesh, deformedPixels)`는 사각형 셀을 AOSP `drawBitmapMesh`와 같은 좌상–우하 두 삼각형 `(v00, v01, v11)`·`(v00, v11, v10)`(`mochiMeshIndices`, D01)으로 나눕니다. `Vertices`와 `Shader`는 `verticesProvider`·`shaderProvider` 안에서 지연 생성하고 캐시합니다. `deformedPixels`가 바뀌면 소유자가 `invalidate()`로 캐시된 `Vertices`를 비웁니다. iOS 가변 비트맵(`MaskOverlaySurface`) 픽셀이 바뀌면 `invalidate(imageChanged = true)`로 `Shader`도 비웁니다.
     - **Android API 24~28 화면 미리보기**: `nativeCanvas.isHardwareAccelerated`가 참이면 `Vertices`와 `BitmapShader`를 만들지 않습니다. `paint.shader = null`과 `paint.filterQuality = FilterQuality.Low`(`isFilterBitmap = true`)를 설정합니다. 이어서 `nativeCanvas.drawBitmapMesh(image.asAndroidBitmap(), cols, rows, deformedPixels, 0, null, 0, paint.nativePaint)`를 호출합니다. 추가 비트맵, 클리어, 좌표 재스케일이 필요 없고 API 29+와 동일한 `canvas.translate`/`scale` 변환을 공유합니다.
     - **Android API 29+ 화면 미리보기, iOS 화면 미리보기, 모든 플랫폼 오프스크린 저장**: `paint.shader = shaderProvider()`를 설정하고 `drawVertices(verticesProvider(), BlendMode.Modulate, paint)`를 실행합니다. 오프스크린 `Canvas(ImageBitmap)`은 Android 모든 API(24~37)에서 소프트웨어 캔버스이므로 `drawVertices`가 그대로 동작합니다.
     - `:platform:media`의 `expect class MaskOverlaySurface` 선언을 위해 `platform/media/build.gradle.kts`에 `-Xexpect-actual-classes` 컴파일러 인자를 설정합니다.
     - **2차 비상 폴백**: T8의 API 24~27 수동 검증에서 `drawBitmapMesh`에 HWUI 경계 결함이 발견되면 소프트웨어 재사용 `scratchBitmap`(긴 변 ≤ 1024px)으로 전환합니다. 프레임 시작 시 `BlendMode.Clear`로 초기화하고 `scratchW / previewW` 축소 스케일로 `drawVertices`를 그린 뒤 `drawImage`로 출력합니다.
6. **투명 PNG 처리 (AC-14)와 커스텀 마스크 저장 경계 보존 (D02)**:
   - `MochiEditViewModel`은 미리보기를 `library.decode(photoId, PREVIEW_PX)`로 읽습니다(D12: iOS 알파 보존 경로 사용).
   - `previewImage.hasAlpha == true`이면 `Dispatchers.Default`에서 1행 버퍼(`IntArray(width)`, ≤ 8KB)로 `readPixels`를 순회합니다. 이 스캔으로 `hasTransparency`(`alpha < 255` 존재), `isFullyTransparent`(`alpha >= 13` 픽셀 0개), 512px `alphaMap: ByteArray`를 생성합니다.
   - 화면 미리보기에서 `hasTransparency == true`이면 클립된 `shown` 영역 안에 어두운 체커보드(`#1C1C1C` `gray/900` · `#242424` `gray/800`, 8dp 격자, Figma `652:493`)를 먼저 그립니다.
   - 오프스크린 저장(`renderMochiOffscreen(source, snapshot)`)에서는 `Canvas(result)` 전체를 `Color.White`(`#FFFFFF`)로 먼저 채운 뒤 `snapshot.displacementUv`를 `source` 픽셀 좌표로 변환해 미리보기와 동일한 `MochiRenderer`로 합성합니다.
   - 커스텀 마스크(`snapshot.maskWeights != null`)가 있으면 가중치 `0` 픽셀을 0으로, 그 외 픽셀을 255로 채운 이진 `MaskOverlaySurface`를 만듭니다(D02). 이를 `FilterQuality.None`·`BlendMode.DstIn`으로 적용해 변형 영역만 남깁니다. 이어서 원본 `source`와 `#FFFFFF` 배경을 `BlendMode.DstOver`로 아래에 합성해 마스크 경계 셀의 가중치 0 픽셀을 원본 그대로 보존합니다. 미리보기는 프레임 비용 때문에 이 합성을 넣지 않고 메쉬만 그립니다. 이로써 마스크 경계에서 저장 결과와 최대 약 4.6 미리보기 px(약 화면 1pt) 차이가 발생할 수 있습니다(N02, 알려진 제약, MAIN TASK 결정).

#### 측정 근거 기반 고주사율 폴백 (선제 도입 금지)

아래 대안은 AC-21 실측에서 메쉬 칸 수 조정(`32×48`)으로도 목표 프레임 시간을 충족하지 못할 때만 별도 ADR로 도입합니다.

- **Android API 29+ `Canvas.drawBitmapMesh` 확대 적용**: API 29+에서도 `Vertices` 할당을 제거해야 할 때만 검토.
- **iOS Skia `org.jetbrains.skia.Canvas.drawVertices` 직접 호출**: Compose `Vertices` 래퍼 없이 `FloatArray`·`ShortArray` 직접 전달.
- **Android AGSL (`RuntimeShader`, API 33+) / iOS Metal**: 2차 확장(v2)에서 100×100 이상 초고밀도 메쉬나 셰이더 후처리가 필요할 때만 검토.

### 7. 상태 관리, 동시성, 메모리 관리와 프레임 업데이트

#### 상태 이중 구조와 프레임 루프

- `MochiEditViewModel.state: StateFlow<MochiUiState>`: 저빈도 UI 상태. `collectAsStateWithLifecycle()`로 수집합니다.
- `MochiEditViewModel.simulation: MochiSimulationState?`: 고빈도 시뮬레이션 버퍼를 소유합니다.
  - 보유 상태는 `image`, `alphaMap`, `physics`, `deformer`, `mask`, `deformedPixels`, `isPhysicsActive`, `isForeground`, `frameTick`, `runsFrameLoop = isPhysicsActive && isForeground`입니다.
  - 네이티브 그리기 객체(`renderer`, `maskOverlay`, `maskRenderer`)는 최초 그리기 시점에 지연 생성해 네이티브 비트맵 없는 `commonTest`에서 생성하지 않습니다.
  - 기존 설계의 `MochiSimulationState.cachedVertices` 요구사항은 `MochiRenderer` 내부의 `Vertices`·`Shader` 지연 캐시(`invalidate()`로 무효화)로 충족합니다(MAIN TASK 승인).
- `MochiCanvas`의 `LaunchedEffect(simulation, simulation.runsFrameLoop)`이 `runsFrameLoop == true`일 때 `simulation.runFrames()`로 `withFrameNanos` 루프를 실행합니다.
- 물리·메쉬·마스크 내부 배열은 사전 할당 버퍼를 재사용합니다. 활성 프레임에서 Compose `Vertices` 생성자 내부 배열 할당량은 `40×60` 기준 약 **`79KB`**(`20,008 + 20,008 + 10,004 + 28,800 = 78,820B`)입니다. 정착 후에는 `MochiRenderer` 내부 캐시 재사용으로 0바이트입니다.

#### Undo / Redo · 슬라이더 · `autoMaskLoading` · 햅틱 · 접근성·UI 세부 규칙

- **Undo / Redo 스택 (최대 20단계, AC-10)**:
  - `UndoEntry(pins: List<PinnedDeformPoint>, params: MochiParams, mask: ByteArray?)`.
  - 21번째 항목을 추가하면 가장 오래된 항목을 삭제합니다.
  - 변형·파라미터만 바뀐 항목은 직전 `UndoEntry.mask` 참조를 공유합니다(추가 메모리 0바이트). 마스크 편집 시에만 새 `ByteArray`(≤ 256KB)를 복제하므로 20단계 상한은 `≤ 5MB`입니다.
  - `Undo`·`Redo`는 `pins`, `mask`, `params`를 복원하고 `isComparingOriginal`을 `false`로 해제하며 `toolMode`와 `ZoomState`는 유지합니다.
  - 알려진 제약(MAIN TASK 승인): `feature-spec.md` 5절의 "시스템 저메모리 경고 시 오래된 Undo 마스크 정리"는 미구현입니다(기술 명세 범위 외, 20단계 상한 ≤ `5MB`).
- **파라미터 슬라이더 Undo 규칙**:
  - 별도 `pendingParamsBeforeDrag` 필드를 두지 않고 마지막 확정 Undo 항목의 `history.params`를 기준으로 삼습니다(MAIN TASK 승인).
  - 드래그 중 `PreviewParams`는 실시간 미리보기와 `state.params`만 갱신하고 Undo에 기록하지 않습니다.
  - 손을 떼는 `CommitParams(final)`에서 `final != history.params`일 때만 Undo 1단계를 기록합니다.
  - 접근성 10% 증감(`setProgress`)은 `CommitParams`를 직접 호출해 변경 시 즉시 Undo 1단계를 기록합니다.
- **`autoMaskLoading == true` 중 입력 허용·차단 규칙**:
  - **UI 표시**: `autoMaskLoading == true`인 동안 `얼굴 자동 선택` 버튼은 비활성 상태를 유지하고 라벨에 `mochi_face_loading`을 표시합니다.
  - **차단 (마스크·모드)**: `SelectToolMode`, `MaskStroke*`, `SelectMaskTool`, `ChangeBrushSize`, `RunAutoFaceMask`, `ClearMaskAll`.
  - **차단 (변형·이력·저장)**: `DeformDrag*`, `ToggleCompareOriginal`, `Undo`, `Redo`, `ResetDeform`, `PreviewParams`, `CommitParams`, `ClickSave`, `AccessibilityAddCenterDeform`.
  - **차단 근거**: 얼굴 자동 선택 중 마스크 입력과 편집·비교 전환(`ToggleCompareOriginal` 포함)을 모두 차단합니다. 검출 완료 시 마스크 오버레이 반영과 충돌하지 않게 하기 위함입니다(`canCompareOriginal`에 `!autoMaskLoading` 포함).
  - **허용**: `RequestBack`(이탈 확정 시 `viewModelScope` 취소로 검출 중단), 2손가락 핀치 줌·팬, `AccessibilityResetZoom`, `OnBackground`/`OnForeground`.
- **햅틱 규칙 ([UI 구현 규칙](../development/ui-implementation.md#6-햅틱))**:
  - `MochiEditScreen`은 `MochiEffect.Saved` 수집 시 화면 이동 직전에 `LocalHapticFeedback.current.performHapticFeedback(HapticFeedbackType.Confirm)`을 호출합니다.
  - 일반 버튼, 드래그, 슬라이더, Undo/Redo, 오류 안내에는 햅틱을 사용하지 않습니다.
- **애니메이션 감소 감지 (D13, `commonMain` 단일 경로)**:
  - 별도 `expect/actual`을 두지 않습니다.
  - `MochiEditScreen`에서 Compose 공통 `rememberCoroutineScope().coroutineContext[MotionDurationScale]`의 `val reduceMotion = (motionScale?.scaleFactor ?: 1f) == 0f`를 읽습니다.
  - 읽기 결과는 composition 본문에서 직접 호출하지 않고 `LaunchedEffect(reduceMotion)` 안에서 `MochiIntent.UpdateReduceMotion(reduceMotion)`으로 전달합니다.
  - `ui-android:1.12.1`(`ANIMATOR_DURATION_SCALE`)과 `ui-iossimulatorarm64:1.12.2`(`UIAccessibilityIsReduceMotionEnabled()`)를 바이트코드·klib IR로 확인했습니다. 양 플랫폼 모두 `MotionDurationScaleImpl.scaleFactor`(`MutableState<Float>`)를 갱신합니다. 단, iOS 앱 실행 중 설정 전환의 실시간 반영 여부는 실기기 검증(`NOT VERIFIED`)이 남아 있습니다.
- **접근성 대체 액션 (`AccessibilityAddCenterDeform` · `AccessibilityResetZoom`, T6·D05·N01)**:
  - `AccessibilityAddCenterDeform`은 `MochiSimulationState.accessibilityPoint()`로 중앙 `(0.5, 0.5)` 또는 중앙에 가장 가까운 유효 지점을 찾아 영향 반경의 `50%`(`CENTER_PULL = 0.5f`)만큼 위로 당긴 고정점 1개를 생성합니다(MAIN TASK 승인).
  - `accessibilityPoint()`는 먼저 512px 맵에서 후보를 찾고, 후보가 없을 때만 미리보기 실제 알파와 마스크를 행 단위로 스캔하는 `previewPoint()` 폴백을 실행합니다(`6d3a4d2`, 얇은 불투명 영역 미감지 제약 해소).
  - 512px 맵에 후보가 없는 드문 상태에서는 액션 시작과 직후 `publish()`에서 메인 스레드 행 스캔이 반복됩니다(`N05`, minor). 이번 범위에서는 수정하지 않고 이미지·마스크 변경 때만 무효화하고 고정점·파라미터 갱신에서는 재사용하는 개선 후보로 [기술 백로그](../development/technical-backlog.md)에 기록했습니다.
  - 유효 지점이 없으면 `hasGrabbablePoint = false`로 `canAccessibilityAddCenterDeform`을 비활성화해 액션을 숨기고, stale 호출도 실패(`false`)를 반환합니다.
  - `AccessibilityResetZoom`은 `MochiIntent` 계약에 유지하되 줌은 화면(`MochiCanvas`)이 직접 1배로 초기화하고 `MochiEditViewModel`은 무시(no-op)합니다.
- **화면 배치·리소스·효과 수집 (T7)**:
  - 2단 판정은 `isSideBySide()`(`BasicEdit` 패턴, 오른쪽 열 `minOf(390.dp, width / 2)`), 힌지 분리 최소 폭은 `MinHingePane = 253.dp`를 재사용합니다.
  - 모드 탭은 글자만 사용하므로 `ic_mochi_deform`·`ic_mochi_mask` 리소스는 추가하지 않습니다(YAGNI). 슬라이더 백분율 표시용 키 `mochi_percent`(`%1$d%`, Compose Resources는 `%%` 미치환)를 추가합니다. 캔버스에 고정점 마커는 표시하지 않습니다(구현 기준 배치 `651:387`·명세에 없음).
  - 효과 수집은 `Lifecycle.State.STARTED`의 `repeatOnLifecycle`을 사용합니다.

### 8. 생명주기 처리 (AC-16)

| 시점 / 전환 | 처리 방식 |
| --- | --- |
| `Ready` → Background | `LifecycleResumeEffect`의 `onPauseOrDispose`가 `OnBackground`를 전달합니다. 미확정 1손가락 드래그·스트로크를 취소하고 `withFrameNanos`를 중단합니다(`0fps`). |
| Background → Foreground | `LifecycleResumeEffect`가 `OnForeground`를 전달합니다. 미정착 스프링을 재개하고 고정점·마스크·파라미터·Undo·`ZoomState`를 유지합니다(`UX-032`). |
| `Saving` → Background | 저장 코루틴은 `viewModelScope`에서 계속 실행합니다. 중복 `ClickSave`는 무시합니다(`UX-014`). `MochiEditViewModel.save()`가 `PhotoLibrary.keepAlive`로 `decode`·렌더·`save` 전체를 감싸 iOS에서 `beginBackgroundTaskWithExpirationHandler`~`endBackgroundTask`를 유지합니다(D04). 완료 `MochiEffect.Saved`는 `Channel(BUFFERED)`에 보관되어 포그라운드 복귀(`repeatOnLifecycle(STARTED)`) 시 `Result`로 이동합니다. |
| `얼굴 자동 선택` → Background | `viewModelScope`에서 `withTimeout(10.seconds)`를 유지합니다(iOS `IosFaceDetector` 백그라운드 태스크 포함). 화면 이탈(`pop`) 시에만 취소합니다(`UX-040` 준용). |
| Process Death (Cold Start) | 인메모리 `backStack` 정책을 유지합니다. 미저장 편집은 복원하지 않고 `Route.Home`으로 시작합니다(`UX-034`). |

### 9. 사전 픽셀 상한과 저장·인코딩 파이프라인 (D5·D8·D9·D12)

#### `PhotoLibrary` 계약 확장 (`platform/media`)

기존 테스트 Fake 6개와 기존 화면을 깨지 않기 위해 모든 신규 멤버에 인터페이스 기본 구현을 둡니다(D9). 대상 Fake는 `GalleryViewModelTest`, `EditorSaveTest`, `BasicEditSaveTest`, `FaceAnalysisViewModelTest.NoLibrary`, `EditorTest.NoLibrary`, `BasicEditTest.Unreadable`입니다.

```kotlin
/** 기기 등급별 사전 저장 해상도 상한. 기본값은 보수적 저메모리 상한입니다. */
data class SaveResolutionCap(
    val maxPixels: Long = 12_600_000L,
    val maxLongSidePx: Int = 4096,
)

interface PhotoLibrary {
    // 기존 메서드 유지: photos, isReadable, thumbnail, preview, original, save

    /** 플랫폼 기기 등급별 사전 저장 해상도 상한. */
    val saveResolutionCap: SaveResolutionCap get() = SaveResolutionCap()

    /** 픽셀 버퍼를 디코딩하지 않고 EXIF 정방향 기준 원본 크기(px)만 읽습니다. 읽지 못하면 null. */
    suspend fun dimensions(id: String): IntSize? = null

    /** EXIF 정방향 기준 긴 변이 [maxSidePx] 이하가 되도록 알파를 보존해 디코딩합니다. */
    suspend fun decode(id: String, maxSidePx: Int): ImageBitmap = original(id)

    /** 백그라운드 전환 시 실행을 유지합니다. iOS는 beginBackgroundTask~endBackgroundTask로 감쌉니다(D04). */
    suspend fun <T> keepAlive(block: suspend () -> T): T = block()
}
```

#### 플랫폼 구현 규칙 (D12·B4)

- **Android (`AndroidPhotoLibrary`)**:
  - `saveResolutionCap`: 순수 함수 `deviceSaveCap(sdk, lowRam, totalMem)`로 판정합니다. `Build.VERSION.SDK_INT >= 29`, `!activityManager.isLowRamDevice`, `memInfo.totalMem >= 4L * 1024 * 1024 * 1024`(`4GiB`, 보수적 기준)을 모두 만족하면 `SaveResolutionCap(16_777_216L, 4096)`을 반환합니다. 그 외에는 `SaveResolutionCap(12_600_000L, 4096)`을 반환합니다.
  - `dimensions(id)`: `BitmapFactory.Options(inJustDecodeBounds = true)`와 `ExifInterface` 8방향 판정을 순수 함수 `uprightSize(width, height, orientation)`로 계산해 폭·높이만 읽습니다(픽셀 할당 0KB).
  - `decode(id, maxSidePx)`: `decodeUpright(uri, maxSidePx, maxSidePx)`를 호출합니다(`Int.MAX_VALUE`이면 원본 크기 유지). Android `BitmapFactory`/`ImageDecoder`는 PNG 알파를 기본 보존합니다. 단, API 24~27에서는 2의 거듭제곱 `inSampleSize`를 사용하므로 저장 해상도가 상한보다 작아질 수 있습니다(예: `8000×6000`, 상한 `4096` → `inSampleSize = 2` → `4000×3000`).
- **iOS (`IosPhotoLibrary`, D12 회귀 방지 격리)**:
  - **기존 `UIImage.toImageBitmap()`(thumbnail·preview·original 공용)은 수정하지 않습니다.** 기존 Gallery·PhotoPreview·Editor·BasicEdit·Result 동작을 그대로 유지합니다.
  - `saveResolutionCap`: `NSProcessInfo.processInfo.physicalMemory >= 4UL * 1024UL * 1024UL * 1024UL`(`4GiB`, 보수적 기준)이면 `SaveResolutionCap(16_777_216L, 4096)`을 반환합니다. 그 외에는 `SaveResolutionCap(12_600_000L, 4096)`을 반환합니다.
  - `dimensions(id)`: `PHAsset`의 `pixelWidth`·`pixelHeight`를 `IntSize`로 반환합니다(자산이 없거나 0 이하이면 `null`).
  - `decode(id, maxSidePx)`: 신규 전용 경로로 다음 규칙을 따릅니다.
    1. `requestsFullSize(maxSidePx, dimensions(id))`가 참(`maxSidePx == Int.MAX_VALUE`이거나 자산 긴 변 이상)이면 `PHImageManagerMaximumSize.readValue()`와 `PHImageContentModeDefault`로 요청합니다. 그 외에는 `CGSizeMake(maxSidePx.toDouble(), maxSidePx.toDouble())`, `PHImageContentModeAspectFit`, `PHImageRequestOptionsResizeModeExact`, `networkAccessAllowed = true`로 요청합니다.
    2. PhotoKit 원본 `UIImage`에 전용 헬퍼 `toAlphaPreservingImageBitmap()`을 직접 호출합니다.
    3. 알파 유무 판별은 회전 처리(`uprightIfNeeded()`) **이전** 원본 `UIImage.CGImage`에서 수행합니다(`upright()`의 `UIGraphicsImageRenderer` 렌더 결과는 항상 알파 채널을 가지므로). 원본 `CGImage == null`이면 `null`을 반환해 방어합니다.
    4. `CGImageGetAlphaInfo(CGImage)`가 `kCGImageAlphaNone`, `kCGImageAlphaNoneSkipFirst`, `kCGImageAlphaNoneSkipLast` 중 하나이면 불투명(`OPAQUE`), 그 외에는 알파 포함(`PREMUL`)으로 판별합니다.
    5. 이후 `uprightIfNeeded().CGImage`에서 `CGBitmapContextCreate`(`kCGColorSpaceSRGB`, 8bpc, `width * 4u`, 공통 `kCGImageAlphaPremultipliedLast`)로 RGBA8888 바이트를 추출합니다. 불투명 이미지는 모든 알파 바이트가 `255`로 채워집니다.
    6. Skia `Bitmap`에 `ImageInfo(w, h, ColorType.RGBA_8888, if (opaque) ColorAlphaType.OPAQUE else ColorAlphaType.PREMUL, ColorSpace.sRGB)`로 `installPixels` 후 `asComposeImageBitmap()`을 반환합니다.
  - `keepAlive(block)`: `UIApplication.sharedApplication.beginBackgroundTaskWithExpirationHandler`~`endBackgroundTask`로 감쌉니다. `IosPhotoLibrary.save()`도 `keepAlive`를 재사용합니다(D04).

#### 사전 픽셀 상한 판정과 저장 흐름 (`SaveResolutionPolicy`)

- 시그니처: `SaveResolutionPolicy.resolve(dimensions: IntSize?, cap: SaveResolutionCap): Resolution(saveMaxSidePx, willDownscale)`.
- `dimensions == null` 폴백 규칙: `SaveResolutionPolicy.resolve(dimensions = null, cap)`은 `saveMaxSidePx = cap.maxLongSidePx`(`4096`), `willDownscale = false`를 반환합니다. 원본 크기를 모르는 상태에서 거짓 축소 안내를 띄우지 않고 상한만 방어적으로 적용합니다.
- `dimensions != null`:
  - `longSide = max(w, h)`, `pixels = w.toLong() * h`
  - `pixelScale = if (pixels > cap.maxPixels) sqrt(cap.maxPixels.toDouble() / pixels) else 1.0`
  - `side = min(longSide * pixelScale, cap.maxLongSidePx.toDouble())`
  - `side < longSide`이면 `Resolution(side.toInt().coerceAtLeast(1), willDownscale = true)`, 아니면 `Resolution(Int.MAX_VALUE, willDownscale = false)`를 반환합니다.
- `ClickSave`와 `RetrySave` 처리 규칙 (AC-15):
  - `showExitDialog == true`이거나 `!canSave`이면 즉시 무시합니다(`EditorViewModel`·`BasicEditViewModel`과 동일하게 이탈 Dialog와 저장이 동시에 열리지 않습니다).
  - `ClickSave` 통과 시 다음 순서로 실행합니다.
    1. 현재 화면의 메쉬 변위·커스텀 마스크 가중치 스냅샷(`MochiSaveSnapshot(mesh, displacementUv, maskWeights, maskWidth)`)을 고정합니다(D02).
    2. `library.keepAlive { ... }` 안에서(D04) `Dispatchers.Default`로 `src = library.decode(photoId, saveMaxSidePx)`를 읽습니다. 이어서 `renderForSave(src, snapshot)`을 실행합니다(기본 `renderMochiOffscreen`: `#FFFFFF` 배경, 동일 `MochiRenderer`, 커스텀 마스크 시 가중치 0 픽셀 원본 이진 합성).
    3. 같은 `keepAlive` 블록 안에서 `savedId = library.save(result)`(JPEG 95, 메타데이터 제거, 원본 무변경)를 호출하고 `MochiEffect.Saved(savedId)`를 발행합니다.
    4. `Route.Result(savedId)`로 `push`합니다. `ResultScreen`과 `Route.Result`는 변경하지 않습니다.

#### `2차 확장(v2)` 영상·GIF 경계 예약

- `PhotoLibrary`에 영상·GIF 메서드를 추가하지 않습니다.
- 2차 확장(v2)에서는 `platform/media`에 별도 `AnimatedMediaExporter`(MP4 H.264 1순위, GIF 2순위) 계약을 추가하고 `MochiPhysicsEngine.step(FIXED_DT)` 결정적 재생으로 30fps 프레임을 스트리밍 인코딩합니다.

---

## 실패와 복구

| 상황 | 감지·분류 | 시스템 처리 | 사용자 표시 |
| --- | --- | --- | --- |
| 미리보기 로드 실패 | `decode(photoId, 2048)` 예외 | `imageLoadFailed = true`. 변형·마스크·저장·접근성 변형 추가 비활성. 뒤로가기 허용 | 비차단 Snackbar(`사진을 불러올 수 없습니다`) |
| 전체 투명 PNG | `alpha >= 0.05` 픽셀 0개 | `isFullyTransparent = true`. 잡기·저장·접근성 변형 추가 비활성 | 비차단 Snackbar(`변형할 수 있는 불투명 영역이 없습니다`) |
| 부분 투명 PNG | `alpha < 255` 존재 & 불투명 ≥ 1 | 체커보드 표시, 알파 `< 0.05` 터치 무시, 저장 시 `#FFFFFF` 합성 | 진입 시 1회 비차단 Snackbar(`투명 배경은 흰색으로 저장됩니다`) |
| 사전 픽셀 상한 초과 | 로드 시 `dimensions()` > `saveResolutionCap` | `willDownscaleOnSave = true`, 저장 시 `saveMaxSidePx`로 디코딩 | 저장 전 1회 비차단 Snackbar(`사진 크기가 커서 해상도를 조정해 저장합니다`) |
| 고정점 8개 초과 시도 | 9번째 새 위치 드래그 시작 | 기존 8개 고정점 불변 | 비차단 Snackbar(`최대 8곳까지 변형할 수 있습니다`) |
| 얼굴 자동 선택 0개 / 오류·10초 초과 | 빈 목록 / 예외·`TimeoutCancellationException` | `autoMaskLoading = false`, 기존 마스크·`Mask` 모드 유지 | 비차단 Snackbar(`인식된 얼굴이 없습니다...` / `얼굴을 자동으로 찾지 못했습니다...`) |
| 저장 실패 (`NoSpace` / `NoPermission` / `Failed`) | `saveOrError` 예외 매핑 | `saving = false`, `Result` 이동 금지, 편집·줌 유지(`UX-016`), `saveFailures++`. 이탈 Dialog 표시 중 Snackbar 숨김 및 재시도 무시 | 기존 `SaveErrorSnackbar` (4초, 원인별 액션) |

---

## 플랫폼 차이 및 API 검증 근거

### Compose Multiplatform 1.12.2 / Lifecycle 2.11.0 / Skiko 0.156.0 / Android SDK 검증 근거

로컬 Gradle 캐시 아티팩트와 Android SDK `android-37.2/android.jar`를 `javap` 및 `.klib` IR 검사로 직접 확인했습니다.

| 검증 대상 API | 아티팩트 / 출처 | 확인된 사실 | 아키텍처 대응 |
| --- | --- | --- | --- |
| `DrawScope.drawVertices` | `androidx.compose.ui:ui-graphics-android:1.12.1` (`classes.jar` `javap`) | **존재하지 않음** | `drawIntoCanvas`와 `Canvas(ImageBitmap)`에서 `Canvas.drawVertices` 호출 |
| `Canvas.drawVertices` | `ui-graphics-android:1.12.1` (`AndroidCanvas`), `ui-graphics-iossimulatorarm64:1.12.2` (`SkiaBackedCanvas`) | **공통 지원**. `AndroidCanvas.drawVertices` 바이트코드는 `blendMode`를 무시함 | `Color.White` + `BlendMode.Modulate` 고정 |
| `Vertices` 생성자 | `ui-graphics-android:1.12.1` (`Vertices.class` `javap`) | `textureCoordinates`/`colors` 길이 일치 강제, `indices`를 `i2s`로 `ShortArray` 변환, 호출마다 약 `79KB`(`40×60`) 할당 | 정점 수 ≤ `32,767` 강제(`40×60` = 2,501), 정착 후 `Vertices` 캐싱 |
| `ImageShader` / `Bitmap.makeShader` | `ui-graphics-iossimulatorarm64:1.12.2` (`SkiaShader.skiko.kt`), `skiko-iossimulatorarm64:0.156.0` (`SamplingMode.kt`) | iOS `ActualImageShader`가 `SamplingMode.DEFAULT`(`FilterMode.NEAREST`) 사용 | `:platform:media` `createLinearImageShader`에서 iOS `SamplingMode.LINEAR` + `.asComposeShader()` 명시 |
| Android `Canvas.drawVertices` vs `Canvas.drawBitmapMesh` | Android 공식 Hardware Acceleration 문서 (`developer.android.com/develop/ui/views/graphics/hardware-accel`) + `android-37.2/android.jar` `javap` | `drawVertices` HW 가속은 **API 29+**. `drawBitmapMesh(Bitmap, int, int, float[], int, int[], int, Paint)` HW 가속은 **API 18+** | `:platform:media` `drawMeshGrid`에서 Android API 24~28 화면 미리보기는 `drawBitmapMesh`, API 29+·iOS·오프스크린 저장은 `drawVertices` 사용 |
| `ImageBitmap.readPixels` / `hasAlpha` | `ui-graphics-android:1.12.1`, `ui-graphics-iossimulatorarm64:1.12.2` | **공통 지원** | 1행 버퍼(≤ 8KB) 순회로 알파 스캔 및 512px `alphaMap` 생성 |
| `withFrameNanos` / `LifecycleResumeEffect` | `runtime:1.12.1`, `lifecycle-runtime-compose:2.11.0` (Android jar · iOS klib) | **공통 지원** | `isPhysicsActive && isForeground` 조건에서만 프레임 루프 실행 |
| `MotionDurationScale` (Reduce Motion) | `ui-android:1.12.1` (`WindowRecomposer_androidKt`), `ui-iossimulatorarm64:1.12.2` (`MotionDurationScaleImpl` + `UIAccessibilityIsReduceMotionEnabled`) | 양 플랫폼 모두 `MotionDurationScaleImpl.scaleFactor`(`MutableState<Float>`) 갱신 확인 | `commonMain` `coroutineContext[MotionDurationScale]?.scaleFactor == 0f` 직접 사용(expect/actual 제거, iOS 실행 중 토글 반영은 T8 확인) |
| 접근성 `customActions` · `progressBarRangeInfo` · `setProgress` | `ui-android:1.12.1`, `ui-iossimulatorarm64:1.12.2` | **공통 지원** | 캔버스 대체 액션 및 슬라이더 10% 증감 공통 구현 |
| iOS PNG 알파 디코딩 | `platform/media/src/iosMain/.../IosPhotoLibrary.kt:343` (코드 확인) | 기존 `toImageBitmap()`은 `UIImageJPEGRepresentation` 경유로 PNG 알파 손실 | 기존 `toImageBitmap()` 무변경 유지, 신규 `decode()`에만 회전 전 알파 판별 + `CGBitmapContext`(`kCGImageAlphaPremultipliedLast`) → Skia `ColorType.RGBA_8888` (`OPAQUE`/`PREMUL`) 적용 |

### Android / iOS 구현 차이 요약

| 항목 | Android | iOS |
| --- | --- | --- |
| 선형 `ImageShader` (`com.studioham.icec.media.graphics`) | `ImageShader(image, Clamp, Clamp)` + `FilterQuality.Low` | `asSkiaBitmap().makeShader(CLAMP, CLAMP, SamplingMode.LINEAR).asComposeShader()` |
| 화면 메쉬 그리기 (`com.studioham.icec.media.graphics`) | API 29+: `drawVertices`. API 24~28: `Vertices`/`BitmapShader` 미생성 + `paint.shader = null`, `FilterQuality.Low`(`isFilterBitmap = true`)로 `nativeCanvas.drawBitmapMesh` | 모든 버전(15.5+): `drawVertices` (Skia/Metal) |
| 오프스크린 저장 메쉬 | 모든 API(24~37): 소프트웨어 `Canvas(ImageBitmap)` + 동일 `MochiRenderer` (`drawVertices`) | 모든 버전(15.5+): `Canvas(ImageBitmap)` + 동일 `MochiRenderer` (`drawVertices`) |
| 마스크 오버레이 (`com.studioham.icec.media.graphics`) | 단일 재사용 `ARGB_8888` `Bitmap` + `IntArray`, dirty rect `setPixels` | 단일 재사용 Skia `Bitmap` + `ByteArray`, dirty rect만 버퍼에 premultiplied(`rgb * a / 255`) `BGRA_8888` 기록 후 전체 `ByteArray`를 `installPixels`로 재연결 |
| 사전 저장 상한 (`PhotoLibrary.saveResolutionCap`) | `deviceSaveCap`: `SDK_INT >= 29 && !isLowRamDevice && totalMem >= 4GiB` → 16.7MP, 그 외 12.6MP (긴 변 4,096px) | `physicalMemory >= 4GiB` → 16.7MP, 그 외 12.6MP (긴 변 4,096px) |
| 원본 크기 조회 (`dimensions`) | `BitmapFactory(inJustDecodeBounds)` + `ExifInterface` (`uprightSize` 방향 보정) | `PHAsset.pixelWidth` / `pixelHeight` |
| 알파 보존 디코딩 (`decode`) | `decodeUpright(uri, maxSidePx, maxSidePx)` — API 28+: `ImageDecoder`, API 24~27: 2의 거듭제곱 `inSampleSize`(상한보다 작게 저장될 수 있음) + `upright` | `PHImageManager` + `uprightIfNeeded()` 전 원본 `CGImage` 알파 판별 + `CGBitmapContext`(`kCGImageAlphaPremultipliedLast`) → Skia `RGBA_8888` (`OPAQUE`/`PREMUL`) |

---

## 테스트 전략

테스트는 `kotlin-testing-kmp` 피라미드와 기존 저장소 관례(`EditorSaveTest`, `BasicEditSaveTest`)를 따릅니다. 실제 `ImageBitmap`/`Canvas` 생성이 필요한 픽셀·저장 검증은 `iosTest`에 두고, `commonTest`는 네이티브 비트맵에 의존하지 않습니다(D10). Android 계측 테스트(`androidTest`/`withDeviceTest`)는 새로 도입하지 않습니다(D13).

### 1. 테스트 계층 구성

| 계층 | 위치 / 검증 명령 | 검증 대상 |
| --- | --- | --- |
| **공통 단위 테스트 (`commonTest`)** | `feature/editor/src/commonTest/.../mochi/`, `composeApp/src/commonTest`, `core/designsystem/src/commonTest` (`./gradlew test allTests`) | `MochiPhysicsEngineTest`, `MochiMeshDeformerTest`, `MochiMaskBufferTest`, `SaveResolutionPolicyTest`, `MochiEditViewModelTest`(네이티브 비트맵 없이 `FakeImageBitmap`·`FakeLibrary`·주입 `renderForSave` 함수로 `NoSpace`/`NoPermission`/`Failed`·상태 전이 검증), `MochiLayoutTest`(짧은 창 `N03`·본문 높이 `N04` `0~1200dp` 구간 검증), `BackStackTest`, `AdaptiveTest`, `ZoomTest` |
| **Android 디코딩 단위 테스트 (`androidHostTest`)** | `platform/media/src/androidHostTest/DecodeSizeTest.kt` (`./gradlew :platform:media:testAndroidHostTest`) | `deviceSaveCap()` 4GiB·API 29·저메모리 분기, `uprightSize()` EXIF 8방향 폭·높이 교환, `decode(maxSidePx)` API 24~27 `sampleSize`와 API 28+ `targetScale` |
| **iOS Skia 픽셀·저장 테스트 (`iosTest`)** | `platform/media/src/iosTest/.../IosPhotoDecodeTest.kt`, `platform/media/src/iosTest/.../graphics/MeshCanvasTest.kt`, `feature/editor/src/iosTest/.../mochi/MochiRenderSaveTest.kt`, `MochiViewModelSaveTest.kt` (`./gradlew :platform:media:iosSimulatorArm64Test :feature:editor:iosSimulatorArm64Test`) | `decode()` PNG 알파 보존(`OPAQUE`/`PREMUL`), `MaskOverlaySurface` 반투명 오버레이 premultiplied RGB 오차 검증, `MochiRenderSaveTest`(Skia `drawVertices` + `SamplingMode.LINEAR` 변형 픽셀 이동·고정 영역 비압축 오차 `0` 및 원본 동일 JPEG 95 저장 결과 대비 `±2/255`·투명 PNG `#FFFFFF` `±2/255`·사전 축소 해상도 저장), `MochiViewModelSaveTest`(실제 `library.save()` 경유 오프스크린 저장·사전 축소 해상도·오류 복구) |
| **iOS E2E UI 테스트 (`iosAppUITests`)** | `iosApp/iosAppUITests/IcecFlowUITests.swift` (`xcodebuild test`) | `testMochiEditFlow`: 팔레트 `Mochi` → 드래그 변형 → Undo/Redo → 원본 비교 → 저장 → Result → `Edit again` 복원 → 핀치 줌(`AC-06`) → 영역 지정·얼굴 자동 선택(`AC-08`) → 이탈 확인 Dialog → 팔레트 복귀. XCUITest는 `UIAccessibilityCustomAction` 실행 공개 API가 없어 `Add center bulge` 대체 경로는 자동화 불가 |
| **Android API 24~27 수동 호환성 프로토콜 (T8)** | API 24·27 에뮬레이터/실기기 수동 실행 (실행 불가 시 `NOT VERIFIED` 보고, D13) | `drawBitmapMesh` 미리보기와 소프트웨어 `drawVertices` 저장 대조: 크래시 0건, 경계 줄 0px, 채널 색 오차 ≤ ±2/255 |
| **접근성·성능 수동 점검 (T8)** | Android TalkBack / iOS VoiceOver + 60Hz/120Hz 실기기 | 48dp 터치 영역, 글꼴 200%, `customActions` 완료, `Reduce Motion` ON 정착(iOS 실행 중 토글 포함), AC-21 프로파일링 |

- **AC-12 JPEG 95 비교 기준 (MAIN TASK 승인)**: JPEG 95 인코더 자체가 원본 raw 대비 최대 `3/255` 오차를 내므로, `AC-12`의 `JPEG 95 디코딩 기준 ±2/255`는 원본 raw가 아니라 **원본을 같은 JPEG 95로 저장한 결과**와 비교해 판정합니다. 비압축 기준 고정 영역 오차 `0`은 그대로 유지합니다.

### 2. AC-01 ~ AC-21 검증 대응표

| AC ID | 검증 테스트 / 절차 | 주요 단언(Assertion) 및 통과 기준 |
| --- | --- | --- |
| `AC-01` | `BackStackTest`, `MochiEditViewModelTest`, `testMochiEditFlow` | `PhotoPreview → push MochiEdit`, 무변경 `RequestBack` 시 `ExitToPalette` 즉시 발행 |
| `AC-02` | `MochiMeshDeformerTest`, `MochiEditViewModelTest` | 진입 직후(`hasCustomMask == false`) 불투명 픽셀 드래그 1프레임 내 `maxVertexDelta > 0f` |
| `AC-03` | `MochiPhysicsEngineTest`, `MochiEditViewModelTest` | 놓기 후 고정점 생성, 8개 누적, 9번째 새 위치 시도 시 목록 불변 및 `MaxPinnedPointsReached` 발행 |
| `AC-04` | `MochiPhysicsEngineTest`, `MochiEditViewModelTest` | 반경 `radiusRatio * 0.5f` 내 드래그 시 고정점 수 불변, 대상 고정점의 `rawDelta`만 갱신 |
| `AC-05` | `MochiPhysicsEngineTest` | 놓기 후 스프링(`f=3Hz, ζ=0.75`) 정착 조건 도달 시 `currentDelta == targetDelta`, `isPhysicsActive == false`(`0fps`) |
| `AC-06` | `MochiEditViewModelTest`, `ZoomTest`, `testMochiEditFlow` | 2손가락 감지 시 `DeformDragCancel`/`MaskStrokeCancel`로 직전 상태 원복, `ZoomState.scale in 1f..4f`, 빈 영역 `0px` |
| `AC-07` | `MochiMaskBufferTest`, `MochiMeshDeformerTest` | 브러시 `> 0`, 지우개 중심 1회 `0`, 페더링 `a >= 0.05` 구간 반복 `0` 도달(최외곽 링 제약은 4절 참조), 고정 영역 정점 변위 `== 0f`, 전부 `0` 시 `hasCustomMask == false` |
| `AC-08` | `MochiEditViewModelTest` (Fake `FaceDetector`) | 검출 성공 시 `FaceBounds` 내부 마스크 `> 0`, 얼굴 0개·예외·10초 초과 3분기 비차단 Snackbar 발행 및 `Mask` 모드 유지 |
| `AC-09` | `MochiMeshDeformerTest` | `intensity=1.0`, `radius=0.30`, 8점 중첩 전수 검사: 외곽 정점 변위 `== 0f`, 모든 셀의 4개 대각선 삼각형 `signedArea >= 0.15 * originalArea` |
| `AC-10` | `MochiEditViewModelTest` | Undo 20단계 상한(21번째 추가 시 가장 오래된 항목 삭제), Redo 초기화, `ZoomState`·모드 유지, `isComparingOriginal` 해제, `ResetDeform` 마스크 유지 + `Undo` 복원 |
| `AC-11` | `MochiEditViewModelTest`, `MochiMeshDeformerTest` | 파라미터 2종 확인, `rawDelta` 재클램프 즉시 반영, `PreviewParams`/`CommitParams` Undo 1단계, `isComparingOriginal` 5종 자동 해제 |
| `AC-12` | `MochiEditViewModelTest`, `MochiRenderSaveTest`, `MochiViewModelSaveTest` (`iosTest`) | `canSave`, 고정 영역 고정점 유지, 저장 중 차단, `HapticFeedbackType.Confirm`, 변형 픽셀 변화, 고정 영역 비압축 오차 `0` · JPEG 95 `±2/255`(원본을 같은 JPEG 95로 저장한 결과 대비, MAIN TASK 승인), 원본 무변경 |
| `AC-13` | `BackStackTest`, `MochiViewModelSaveTest`, `testMochiEditFlow` | 저장 성공 시 `Route.Result(savedPhotoId)` `push`, 시스템 뒤로가기 차단, `다시 편집하기` `pop` 후 세션 복원 |
| `AC-14` | `MochiEditViewModelTest`, `MochiRenderSaveTest`, `IosPhotoDecodeTest` (`iosTest`) | 부분 투명 1회 Snackbar + `alpha < 0.05` 거부, 전체 투명 `canSave == false` + Snackbar, JPEG 저장 투명 영역 RGB `#FFFFFF ±2/255` |
| `AC-15` | `SaveResolutionPolicyTest`, `MochiEditViewModelTest`, `MochiViewModelSaveTest`, `DecodeSizeTest` | 사전 픽셀 상한 초과 시 저장 전 1회 Snackbar + 축소 해상도 저장, `Route.Result` 무변경, `NoSpace`/`NoPermission`/`Failed` 3분기 복구, `showExitDialog == true` 시 `ClickSave`/`RetrySave` 무시 |
| `AC-16` | `MochiEditViewModelTest` | `OnBackground` 시 루프 중단(`0fps`), `OnForeground` 복원, `Saving` 중 백그라운드 유지·중복 차단·복귀 Effect 소비 |
| `AC-17` | `MochiEditViewModelTest`, `testMochiEditFlow` | 변경 있음 `RequestBack` → `showExitDialog = true`, `ConfirmExit` → `ExitToPalette`, `DismissExitDialog` → 상태 유지 |
| `AC-18` | `MochiEditViewModelTest`, TalkBack/VoiceOver 수동 점검 | `48dp` 터치 영역, 글꼴 200%, `customActions` 등록, 전체 투명·로드 실패·유효 지점 없음(`!hasGrabbablePoint`)·`saving`·`autoMaskLoading` 시 `canAccessibilityAddCenterDeform == false`. 캔버스 설명·48dp·Android 200% PASS(에뮬레이터), iOS 200%·스크린리더 `NOT VERIFIED` |
| `AC-19` | `MochiPhysicsEngineTest` | `reduceMotion = true`에서 놓기 후 정착 프레임 수 ≤ 1(`≤ 150ms`), overshoot = 0. Android 참고 PASS, iOS 실시간 반영 `NOT VERIFIED` |
| `AC-20` | `AdaptiveTest`, `ZoomTest` | Portrait/Landscape/2단(`isSideBySide()`)/힌지 분할 전환 시 편집 상태 유지 및 `ZoomState.offset` 재제한 |
| `AC-21` | AC-21 성능·호환성 수동 프로토콜 (아래 3절) | 60Hz ≥ 55fps(`p95 ≤ 16.7ms`), 120Hz ≥ 90fps(`p95 ≤ 11.1ms`), 유휴 `0fps`, 12MP 저장 ≤ 1.5초, API 24~27 합격 기준. 에뮬레이터 참고값(Pixel_10_Pro API 37: `p95 21ms`, 유휴 `0fps`)만 확보, 실기기·12MP·48MP·API 24~27 `NOT VERIFIED` |

### 3. AC-21 성능 및 API 24~27 호환성 측정 프로토콜

모든 성능 측정은 Release 성격 빌드(`androidApp` R8 release 또는 profileable release, iOS Release)에서 warm-up 1회 후 본 측정 5회 반복으로 기록합니다([품질 전략](../development/quality.md#성능-기준-환경)).

1. **표준 테스트 이미지 세트**:
   - `img_12mp_4x3.jpg`: `4032 × 3024` (12.2MP, EXIF Orientation 6 포함)
   - `img_48mp_4x3.jpg`: `8000 × 6000` (48MP, 사전 픽셀 상한 축소 대상)
   - `img_pano.jpg`: `10000 × 2000` (20MP 파노라마, 긴 변 상한 대상)
   - `img_alpha.png`: `1024 × 1024` (부분 투명 PNG, 어두운 외곽선 포함)
   - `img_empty_alpha.png`: `512 × 512` (전체 투명 PNG)
2. **측정 대상 기기 등급**:
   - Android API 24~27 에뮬레이터 또는 실기기 1대
   - Android 120Hz 실기기(API 34+) 1대
   - iOS 60Hz 기기 1대(또는 시뮬레이터 기능 확인) + iOS 120Hz ProMotion 실기기 1대
3. **측정 도구와 합격 기준**:
   - **Android FPS · p95 프레임 시간**: `adb shell dumpsys gfxinfo com.studioham.icec reset` 후 10초 연속 드래그·놓기 반복 뒤 `dumpsys gfxinfo com.studioham.icec framestats`와 Perfetto `Choreographer`를 기록합니다. 60Hz: ≥ 55fps, `p95 ≤ 16.7ms`. 120Hz: ≥ 90fps, `p95 ≤ 11.1ms`.
   - **iOS FPS · p95 프레임 시간 · 메모리**: Xcode Instruments(`Core Animation FPS`, `Time Profiler`, `Allocations`)로 측정합니다. 120Hz ProMotion: ≥ 90fps(권장 120fps), `p95 ≤ 11.1ms`, 10초 드래그 후 미회수 메모리 증가 0MB.
   - **유휴 `0fps`**: 정착 1초 후와 백그라운드 전환 후 10초간 `withFrameNanos` 호출 수가 `0`인지 확인합니다.
   - **저장 시간과 피크 메모리**: `TimeSource.Monotonic`으로 `decode`, `deform+draw`, `save` 구간을 측정하고 `dumpsys meminfo`/Instruments `VM Tracker` 피크를 기록합니다. 합격: `img_12mp_4x3.jpg` 총 저장 ≤ `1.5초`, 48MP·파노라마 OOM 크래시 `0건`.
   - **메쉬 칸 수 확정 실험**: `32×48`, `40×60`, `48×72` 3조건의 120Hz `p95` 프레임 시간과 4배 확대 윤곽 품질을 비교해 최종 기본값을 확정합니다.
   - **Android API 24~27 수동 호환성 확인**: API 24·27 에뮬레이터/실기기에서 `img_12mp_4x3.jpg`와 `img_alpha.png`를 변형·저장합니다. 합격 기준은 크래시 0건, `TileMode.Clamp` 경계 늘어남·검은 줄 0px, 기준 소프트웨어 Skia 렌더 대비 채널 색 오차 `≤ ±2/255`입니다. 환경 제약으로 실행하지 못하면 보고서에 **`NOT VERIFIED`**로 기록합니다.

---

## Acceptance Criteria

- [ ] `PhotoPreview` 3번째 도구(`모찌`)에서 `Route.MochiEdit(photoId)`로 진입하고 `Route.Result(savedPhotoId)`를 변경 없이 재사용한다 (`AC-01`, `AC-13`)
- [ ] 진입 즉시 전체 영역 변형, 최대 8개 고정점 누적·재잡기, 탄성 정착 및 유휴 `0fps`가 동작한다 (`AC-02`~`AC-05`)
- [ ] 2손가락 줌·팬 우선과 1손가락 편집 취소·전환이 모든 배율에서 동작한다 (`AC-06`)
- [ ] 수동 브러시·지우개(0 도달 규칙)·`얼굴 자동 선택`·`영역 지우기`가 정점 변위에 반영된다 (`AC-07`, `AC-08`)
- [ ] 최대 파라미터·8점 중첩에서도 외곽 정점 변위 `0`, 모든 삼각형 면적 `≥ 15%`를 유지한다 (`AC-09`)
- [ ] 20단계 Undo/Redo, `초기화`, 2종 파라미터(`rawDelta` 재클램프), `원본 비교` 5종 자동 해제가 동작한다 (`AC-10`, `AC-11`)
- [ ] `canSave`, 정지 JPEG 95 저장, 투명 PNG `#FFFFFF` 합성, 사전 픽셀 상한 안내 및 오류 복구가 동작한다 (`AC-12`, `AC-14`, `AC-15`)
- [ ] 백그라운드 루프 중단·저장 유지, 이탈 확인 Dialog, 접근성(`48dp`·`customActions`·`MotionDurationScale`), Adaptive 레이아웃이 동작한다 (`AC-16`~`AC-20`)
- [ ] 60Hz/120Hz 프레임 시간, 12MP 저장 1.5초, API 24~27 수동 호환성 프로토콜이 합격 기준을 충족한다 (`AC-21`)
