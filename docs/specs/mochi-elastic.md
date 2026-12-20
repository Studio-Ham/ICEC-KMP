# 모찌 탄성 복원

> 상태: Accepted
> SSOT: Git Repository
> 관련 요구사항: [Wiki 기능 명세](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/planning/mochi-deformation/feature-spec.md) · [Wiki UI·UX 명세](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/planning/mochi-deformation/ui-ux-spec.md) · Figma `674:2`
> 요구사항 상태: Wiki `main`에 반영했습니다. 2026-12-02 사용자가 TestFlight `1.2.0(12)`를 실기기에서 확인한 뒤 승인했습니다. Wiki 정책 제안 2건은 `반영됨`입니다([Wiki 승인 기록](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/planning/mochi-deformation/feature-spec.md#user-approval-2026-12-02)). Figma `674:2`의 2차 화면도 승인했습니다. 해당 목록과 승인 표시는 [ICEC-Design 디자인 참조](https://github.com/Studio-Ham/ICEC-Design/blob/main/docs/references.md)에서 확인합니다.
> 관련 결정: 사용자 확정 규칙 6개(2026-12-01). Wiki 기능 명세 1.5절 최신 승인 범위(2026-12-02, `AC-20`·`AC-21`).
>
> 승인 기록: 2026-12-02 실기기 테스트 후 사용자 결정 7건(`1.2.0(11)` → build 12). `Q1`~`Q5`(2026-12-02 사용자 승인, `Q2`는 결정 6으로 대체).
>
> 모찌 UX 결정: [UX-050](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-decisions.md#ux-050)~[UX-055](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-decisions.md#ux-055)(2026-12-02).
>
> 공통 UX 결정과 ADR: [UX-003](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-decisions.md#ux-003), [UX-005](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-decisions.md#ux-005), [UX-006](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-decisions.md#ux-006), [UX-032](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-decisions.md#ux-032), [UX-034](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-decisions.md#ux-034), [UX-040](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-decisions.md#ux-040), [ADR-0006](../adr/0006-mochi-elastic-architecture.md), [ADR-0007](../adr/0007-mochi-region-front-layer.md), [ADR-0008](../adr/0008-mochi-clip-save-and-share.md).
> 최종 검토일: 2026-12-20

## 목적

사용자는 사진에서 움직일 영역을 먼저 칠합니다. 사용자는 칠한 영역만 손가락으로 당깁니다. 손가락을 놓으면 칠한 영역이 짧게 튕긴 뒤 원본으로 돌아갑니다. 이 명세는 이 앱 내 놀이의 공통 엔진, 렌더링, 상태 계약과 검증 방법을 정의합니다.

제품 규칙과 UX는 Wiki의 확정 정책을 따릅니다. 모찌 기획 명세의 Build 12 기록은 당시 범위입니다. 영상 결과의 현재 동작에는 UX-059를 적용합니다. 이 문서는 그 규칙을 구현 계약으로 옮깁니다. 이 문서에서 `AC-01`~`AC-24`는 Wiki 기능 명세 8절의 AC ID입니다. 핵심 범위는 탄성 복원 엔진, 렌더링과 상태 계약입니다. Build 10~12에서 `AC-19`의 도구 줄과 `AC-22`~`AC-24`의 화면 배치, 무음 녹화, 결과 저장·공유와 직각 테두리를 추가했습니다. 구현 계약은 1, 5, 6, 8, 10절과 [ADR-0008](../adr/0008-mochi-clip-save-and-share.md)에 기록합니다.

## 범위

### 포함

- `PhotoPreview` 팔레트의 세 번째 도구 `모찌`와 `Route.MochiEdit(photoId)`
- 빈 마스크 `칠하기` 모드 진입. 브러시, 지우개, 브러시 크기, `영역 지우기`, 온디맨드 `얼굴 자동 선택`
- 마스크 전용 Undo/Redo (20단계)
- `당기기` 모드의 칠한 영역 단일 드래그, 놓기 반동, 정확한 원본 복귀, 정지 중과 반동 중 재잡기
- 떨어져 칠한 영역별 독립 당김과 반동(`AC-20`). 원본 뒤 레이어 고정과 잡은 영역 앞 레이어 늘이기(`AC-21`)
- 2손가락 줌·팬, 생명주기 정리, Reduce Motion, 접근성 대체 액션, 적응형 배치
- 작업 중(칠한 영역 또는 활성 녹화) 이탈 확인 `ExitDialog`(2026-12-02 결정 6)
- 녹화(`AC-23`)의 1배 사진 사각형 기준 줌·팬 반영(`recordedPhotoRect`), 시간 전용 경과 라벨, 결과 오버레이의 MP4 사진 보관함 저장(`저장` → `저장됨`)과 시스템 공유(`공유`)(2026-12-02 결정 1~5, [ADR-0008](../adr/0008-mochi-clip-save-and-share.md))

### 제외

- 정지 이미지 저장, GIF 내보내기, 인스타그램 전용 API. `Route.Result`로 이동하지 않습니다. MP4 사진 보관함 저장과 시스템 공유 시트는 녹화(`AC-23`) 결과 오버레이에서만 제공합니다(2026-12-02 결정 1~4, [ADR-0008](../adr/0008-mochi-clip-save-and-share.md)).
- 고정점, `변형 유지`, `원본 비교`, `변형 초기화`. (이전 2026-12-01 규칙의 이탈 확인 Dialog 제외는 2026-12-02 결정 6으로 대체했습니다.)
- 효과 슬라이더(`Q3` 보류: 영향 범위, 주파수, 감쇠, 볼록함). 물리 값은 아래 고정 상수를 사용합니다.
- `늘어나는 정도` 슬라이더(`1.2.0(9)`, `AC-18`). 앞 레이어가 짧은 당김과 긴 당김을 렌더 메쉬에서 재현하므로 `AC-21`에 따라 UI, 상태, Intent, 문자열에서 제거했습니다(4.4절).

이전 초안 [PR #66](https://github.com/Studio-Ham/ICEC-KMP/pull/66)의 `docs/specs/mochi-deformation.md`는 이 명세로 대체합니다. 그 초안은 이 브랜치에 병합하지 않습니다.

## 계약

### 1. 화면과 back stack

- `feature/editor`의 `com.studioham.icec.feature.editor.mochi` 패키지가 `MochiEditScreen`과 `MochiEditViewModel`을 제공합니다([ADR-0006](../adr/0006-mochi-elastic-architecture.md)).
- 팔레트의 `모찌`는 팔레트 위에 `Route.MochiEdit(photoId)`를 `push`합니다.
- 상단 녹화 라벨은 대기와 녹화 중 모두 `12.sp`입니다. 조작 영역은 최소 `52.dp × 48.dp`입니다([대기](https://www.figma.com/design/K8uqTjJDkBnC1lNxfuICv0/ICEC-MVP?node-id=897-5204) · [녹화 중](https://www.figma.com/design/K8uqTjJDkBnC1lNxfuICv0/ICEC-MVP?node-id=897-5258)).
- [1.3.0 재생 상태 참조](https://www.figma.com/design/K8uqTjJDkBnC1lNxfuICv0/ICEC-MVP?node-id=977-2328)처럼 시간 행에는 재생 시간만 표시합니다. 재생 전·중·종료에 따라 같은 주 버튼에 `재생`·`일시정지`·`다시 보기`를 표시합니다. `727:945`와 `727:980`의 시간 행에 있는 보조 `다시 보기`는 이전 시안의 표현입니다.
- 녹화 결과 오버레이의 닫기와 뒤로가기는 [UX-059](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-decisions.md#ux-059)를 따릅니다. Android의 삭제 확인은 [Figma 승인 화면 902:2231](https://www.figma.com/design/K8uqTjJDkBnC1lNxfuICv0/ICEC-MVP?node-id=902-2231)을 따릅니다.
  - iOS는 가장자리와 화면 전체 스와이프를 차단합니다. 결과는 `닫기`로 닫습니다.
  - 두 플랫폼의 하단 `닫기` 버튼은 `closePreview()`를 호출합니다. 저장 중이 아니면 미저장 클립도 확인 없이 닫고 임시 파일을 삭제합니다. 보관함에 저장한 사본은 유지합니다.
  - Android 시스템 뒤로가기는 `requestClosePreview()`를 호출합니다. 미저장 클립이면 `녹화한 영상을 삭제할까요?` 확인 창을 엽니다(`MochiRecordingController.askingDiscard`).
  - 확인 창에서 `삭제`를 선택하면 결과를 닫고 임시 클립을 삭제합니다. `계속 보기` 또는 시스템 뒤로가기는 확인 창만 닫습니다.
  - 사진 보관함에 저장한 뒤에는 Android 뒤로가기로 확인 없이 결과를 닫습니다. 저장한 사본은 유지합니다.
  - 영상 저장 중에는 `닫기`와 시스템 뒤로가기를 차단합니다.
- 1.3.0 운영판과 내부 QA에서 영상 결과가 열리면 저장 전부터 준비된 배너를 표시할 수 있습니다. 자세한 조건은 [AdMob 배너 명세](admob-banner.md#표시-계약)를 따릅니다.
- 그 밖의 상태에서 칠한 영역(`hasRawMask`)이 있거나 녹화가 준비·진행·마무리 중이면 상단·시스템 뒤로가기가 공용 `ExitDialog`(`mochi_exit_body`)를 엽니다. `나가기`는 녹화를 중단·삭제하고 `MochiEdit`를 `pop`해 팔레트로 돌아갑니다. `계속 편집`은 Dialog만 닫고 녹화를 유지합니다.
- 칠한 영역과 활성 녹화가 모두 없으면 상단·시스템 뒤로가기가 Dialog 없이 즉시 `MochiEdit`를 `pop`합니다. 사용자는 팔레트로 돌아갑니다.
- `MochiEditScreen(viewModel, onExit, modifier)`는 정지 이미지 저장·설정 콜백을 받지 않으며 `Route.Result`로 이동하지 않습니다. 녹화 결과 오버레이의 MP4 저장과 시스템 공유는 화면 내부의 `MochiRecordingController`·`MochiClipActions`와 `rememberMochiClipExporter()`가 처리합니다.
- 진입 기본값은 `칠하기` 모드, `브러시` 도구, 빈 마스크입니다.

### 2. 상태 · Intent · Effect

Wiki 기능 명세 10.2절 초안과 같은 이름과 조건을 사용합니다. 아래 표가 차이의 전체 목록입니다. 각 차이에는 이유가 1개씩 있습니다.

| ID | 기능 명세와의 차이 | 이유 |
| --- | --- | --- |
| `Δ1` | 파생 플래그(`canEnterDeform`, `canClearMask`, `canAccessibilityPaintCenter`, `canAccessibilityElasticPull`)는 생성자 필드가 아니고 계산 속성입니다. | 값이 서로 어긋날 수 없습니다. |
| `Δ2` | `MochiEffect.AnnounceAccessibility(messageKey)`를 두지 않습니다. 탄성 당김 결과는 `ShowNotice(ElasticPullDone)` 또는 `ShowNotice(ElasticPullDoneReduced)`로 알립니다. | 기존 Snackbar가 `LiveRegionMode.Polite`를 이미 사용합니다. 새 알림 경로가 필요 없습니다. |
| `Δ3` | `AccessibilityResetZoom`은 Intent가 아닙니다. | 캔버스가 `ZoomState`를 소유하고 직접 초기화합니다. |
| `Δ4` | `MochiNotice.PaintAreaFirst`를 추가합니다. | 비활성 `당기기` 탭 안내(기능 명세 2.2절)에 Effect 값이 필요합니다. |
| `Δ5` (a) | `canClearMask`에 `!autoMaskLoading`을 더합니다. | 검출 결과가 사용자가 바꾼 마스크와 경합합니다. |
| `Δ6` (b) | `canAccessibilityPaintCenter`에 `!autoMaskLoading`을 더합니다. | `Δ5`와 같은 경합을 막습니다. |
| `Δ7` (c) | 얼굴 검출 중에는 마스크 변경 Intent와 중복 검출 요청을 무시합니다. 그동안 `canUndoMask`와 `canRedoMask`는 `false`입니다. 탭, 도구, 크기, 줌·팬과 기존 칠한 영역의 당기기는 일반 조건대로 동작합니다(4.6절). | 검출과 마스크 편집의 순서를 보장합니다. [Wiki 입력 규칙](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/planning/mochi-deformation/ui-ux-spec.md#face-loading)과 [승인 화면 792:420](https://www.figma.com/design/K8uqTjJDkBnC1lNxfuICv0/ICEC-MVP?node-id=792-420)을 따릅니다. |
| `Δ8` (e) | 잡기 가능 여부와 접근성 기준점 선택은 같은 검색 결과를 씁니다(4.2절, 4.7절). 마스크를 갱신할 때 영향받은 구간만 다시 검색합니다. | 화면 상태를 계산하거나 액션을 실행할 때 미리보기 픽셀을 다시 읽지 않습니다. |
| `Δ9` (f) | 살아 있는 스프링을 최대 `8`개 유지합니다. 가득 차면 표시 변위 `\|cur\|`가 가장 작은 놓기 상태 스프링의 자리를 씁니다(4.3절). 스프링 수를 이유로 유효한 잡기를 거부하지 않습니다. | 프레임마다 그리는 영역 레이어 수를 제한합니다. 자리 넘김 때의 화면 이동은 테스트와 기기에서 측정합니다. |

즉시 초기화 경로는 기능 명세와 같은 이름 `ClearActiveDeformImmediate`를 씁니다. 이 경로는 Intent가 아닌 내부 함수 `clearActiveDeformImmediate()`입니다.

```kotlin
enum class MochiToolMode { Mask, Deform }          // 라벨: 칠하기 / 당기기 (Q4)

enum class MaskBrushTool { Brush, Eraser }

enum class MochiNotice {
    ImageLoadFailed,        // 사진을 불러올 수 없습니다
    FullyTransparentImage,  // 변형할 수 있는 불투명 영역이 없습니다
    PaintAreaFirst,         // 먼저 움직일 영역을 칠해 주세요
    AutoFaceNoFace,         // 인식된 얼굴이 없습니다. 브러시로 영역을 직접 칠해 주세요.
    AutoFaceFailed,         // 얼굴을 자동으로 찾지 못했습니다. 브러시로 영역을 직접 칠해 주세요.
    ElasticPullDone,        // 칠한 영역이 튕기고 원래 모양으로 돌아왔습니다
    ElasticPullDoneReduced, // 칠한 영역을 당겼다 원래 모양으로 되돌렸습니다
}

data class MochiUiState(
    val imageLoaded: Boolean = false,
    val imageLoadFailed: Boolean = false,
    val hasTransparency: Boolean = false,
    val isFullyTransparent: Boolean = false,
    val toolMode: MochiToolMode = MochiToolMode.Mask,
    val maskTool: MaskBrushTool = MaskBrushTool.Brush,
    val brushRadiusRatio: Float = 0.08f,           // 0.03f..0.20f
    val hasRawMask: Boolean = false,               // rawMask > 0 픽셀이 1개 이상
    val hasGrabbableMask: Boolean = false,         // 4.2절 조건을 만족하는 원본 UV가 1개 이상
    val autoMaskLoading: Boolean = false,
    val canUndoMask: Boolean = false,
    val canRedoMask: Boolean = false,
    val reduceMotion: Boolean = false,
    val exitDialog: Boolean = false,
) {
    val canEnterDeform: Boolean get() = imageLoaded && !isFullyTransparent && hasGrabbableMask
    val canClearMask: Boolean get() = imageLoaded && hasRawMask && !autoMaskLoading
    val canAccessibilityPaintCenter: Boolean
        get() = imageLoaded && !isFullyTransparent && toolMode == MochiToolMode.Mask && !autoMaskLoading
    val canAccessibilityElasticPull: Boolean get() = canEnterDeform && toolMode == MochiToolMode.Deform
}

sealed interface MochiEffect {
    data object ExitToPalette : MochiEffect
    data class ShowNotice(val notice: MochiNotice) : MochiEffect
}
```

`u`, `v`는 화면에 보이는 사진의 `0f..1f` 좌표입니다.

| Intent | 동작 |
| --- | --- |
| `SelectToolMode(Mask)` | `clearActiveDeformImmediate()`로 진행 중 드래그와 모든 스프링을 즉시 지웁니다. 메쉬는 원본이 되고 프레임 루프는 멈춥니다. 진행 중인 검출은 4.6절을 따릅니다. |
| `SelectToolMode(Deform)` | `canEnterDeform == true`면 미확정 스트로크를 되돌린 뒤 전환합니다. 판정에는 확정된 마스크를 씁니다. 로드 전이나 실패 상태에서는 반응하지 않습니다. 전체 투명이면 `ShowNotice(FullyTransparentImage)`를 보냅니다. 그 밖에 전환할 수 없으면 `ShowNotice(PaintAreaFirst)`를 보냅니다. |
| `MaskStrokeStart/Move/End/Cancel` | `칠하기` 모드의 1손가락 스트로크입니다. `End`는 픽셀이 바뀐 경우에만 Undo 1단계를 기록합니다. `Cancel`은 `strokeBackup`으로 되돌립니다. 검출 중에는 네 Intent를 모두 무시합니다. |
| `SelectMaskTool`, `ChangeBrushSize` | 도구와 크기만 바꿉니다. 비유한 크기는 무시합니다. Undo에 기록하지 않습니다. |
| `RunAutoFaceMask` | 4.6절을 따릅니다. |
| `ClearMaskAll` | `칠하기` 모드에서 `canClearMask`일 때 마스크를 비우고 Undo 1단계를 기록합니다. |
| `UndoMask`, `RedoMask` | `칠하기` 모드에서 해당 플래그가 참이면 마스크 바이트를 복원합니다. 줌, 도구, 크기는 유지합니다. |
| `DeformDragStart(u, v)` | 4.2절 조건을 만족하면 잡습니다. 얼굴 검출 중에도 같은 조건을 적용합니다. 잡기 조건을 어기면 진행 중인 반동을 유지합니다. |
| `DeformDragMove(u, v)` | 활성 드래그의 손가락 위치를 갱신합니다. 검출 결과가 도착해도 드래그를 계속 추적합니다. |
| `DeformDragEnd`, `DeformDragCancel` | 둘 다 놓기입니다. 검출 상태와 무관하게 4.3절의 놓기 규칙을 적용합니다. `DeformDragEnd`는 그 손가락의 영역만 놓습니다. `DeformDragCancel`은 모든 손가락의 영역을 놓습니다. |
| `RequestBack(recordingActive)` | `hasRawMask`와 `recordingActive`가 모두 거짓이면 즉시 `ExitToPalette`를 보냅니다. 둘 중 하나라도 참이면 미확정 스트로크를 되돌리고 잡힌 스프링을 모두 놓은 뒤 `exitDialog = true`로 바꿉니다. |
| `ConfirmExit` | `exitDialog = false`로 바꾸고 `ExitToPalette`를 보냅니다. 화면은 호출 전에 `interrupt()`로 활성 녹화와 임시 클립을 정리합니다. |
| `KeepEditing` | `exitDialog = false`로 Dialog만 닫습니다. 진행 중인 녹화는 유지합니다. |
| `OnBackground` | 미확정 스트로크를 되돌리고 `clearActiveDeformImmediate()`를 실행합니다. 얼굴 검출은 계속합니다. |
| `OnForeground` | 화면 상태를 그대로 유지합니다. 보관한 얼굴 검출 결과를 반영합니다. |
| `UpdateReduceMotion(enabled)` | 엔진과 상태에 반영합니다. |
| `AccessibilityPaintCenterMask` | 4.7절을 따릅니다. |
| `AccessibilityTriggerElasticPull` | `canAccessibilityElasticPull`일 때 실행합니다. 얼굴 검출 중에도 4.7절을 따릅니다. |

`DeformDragStart`, `DeformDragMove`, `DeformDragEnd`는 손가락 id `pointer`를 가집니다(8절). 값을 주지 않으면 손가락 1개로 처리합니다.

Intent 차단 규칙은 다음과 같습니다(`Δ7`).

- 사진을 로드하지 않았거나 로드에 실패하면 편집 Intent와 `SelectToolMode`를 무시합니다. 모드 탭은 반응하지 않고 안내도 없습니다.
- `autoMaskLoading == true`이면 `MaskStroke*`, `ClearMaskAll`, `UndoMask`, `RedoMask`, `AccessibilityPaintCenterMask`, `RunAutoFaceMask`를 무시합니다.
- 모드 탭, 도구, 브러시 크기, 2손가락 줌·팬과 확대 1배 초기화에는 평소 규칙을 적용합니다. 기존 마스크로 당길 수 있으면 `DeformDrag*`와 `AccessibilityTriggerElasticPull`도 실행합니다. 검출 결과 반영은 4.6절을 따릅니다.
- `RequestBack`, `ConfirmExit`, `KeepEditing`, 생명주기 Intent와 `UpdateReduceMotion`은 항상 처리합니다.

### 3. 고주사율 상태 분리

- `MochiUiState`는 저주기 상태만 가집니다. 프레임마다 다시 방출하지 않습니다.
- `MochiSimulationState`가 60/120fps 버퍼를 가집니다. 버퍼는 물리 엔진, 마스크, 영역 라벨, 영역 레이어 메쉬, `frameTick`입니다.
- 화면은 draw phase에서 `frameTick`을 읽습니다. 그래서 프레임마다 다시 그리지만 recomposition은 하지 않습니다.
- `withFrameNanos` 루프는 `runsFrameLoop = isPhysicsActive && isForeground`일 때만 실행합니다.

### 4. 공통 엔진 (`commonMain`)

#### 4.1 좌표계와 고정 상수

물리 좌표는 사진 짧은 변을 `1.0`으로 둡니다. 아래 값은 효과 슬라이더 보류(`Q3`)에 따라 고정합니다. `NOT VERIFIED` 표시는 기기 실측 전 제안값입니다.

| 상수 | 값 | 근거 |
| --- | --- | --- |
| 마스크 긴 변 `MAP_MAX_SIDE` | `512px` | 초안 재사용 |
| 잡기·활성 임계값 `MIN_WEIGHT` | 정규화 값 `0.05` | 정수 알파의 최소 통과 값은 `13`입니다. 보간한 마스크는 `0.05`와 직접 비교합니다. |
| 앞 레이어 메쉬 (iOS, Android API 29+) | 잡은 점 중심, 이동 방향에 맞춘 정사각 격자. 반변 `R` = 영역 상자 대각선(마스크 px), 칸 `4px`, 한 변 `8`~`64`칸 (정점 최대 `4,225`) | 2026-12-02 WebGL 기술 실험(4.4절) |
| 사진 격자 (Android API 24~28) | 짧은 변 `40`칸, 긴 변 최대 `60`칸 (정점 최대 `2,501`) | 초안 재사용. `drawBitmapMesh` 호환(4.4절) |
| 뒤 꼬리 고정 `DEAD` | 정점 뒤쪽 영역 알파 적분 `1.5` (마스크 px × 알파) | 기술 실험 값 |
| 사진 격자 접힘 방지 | 모든 삼각형이 원본 면적의 `15%` 이상. 교차축 성분만 최대 `8`회 이분 탐색으로 줄임 | 초안 `15%` 재사용(4.4절). 앞 레이어 메쉬는 구조상 접히지 않아 검사하지 않음 |
| 손가락 거리 `r` | `0.20` | 재잡기 초과분 감쇠 거리와 접근성 당김에만 씁니다. 변형 범위를 제한하지 않습니다(4.4절). 초안 슬라이더 중간값, `NOT VERIFIED` |
| 드래그 목표의 소프트 상한 `L` | `PULL_LIMIT = 0.9` (`NOT VERIFIED`) | 기술 실험의 손 저항. 짧은 당김 `0.1`은 손가락의 `99%`, 긴 대각선 `0.57`은 `85%`를 따릅니다. 엔진 기본값 `MAX_DELTA = 0.085`는 엔진 테스트용입니다. |
| 드래그 추적 스프링 | `ω = 60 rad/s`, `ζ = 0.90` | 초안 재사용 |
| 반동 스프링 | `f = 7.5Hz` (`ω = 47.1 rad/s`), `ζ = 0.28` | Build 10의 `ζ = 0.22`에서 초과량을 줄인 값, `NOT VERIFIED` |
| 적분 | 반암시적 오일러, `FIXED_DT = 1/240s`, 프레임 간격 상한 `1/30s`, 첫 프레임 `1/60s` | 초안 재사용 |
| 잡기 진입 보간 | `55ms` | 초안 재사용 |
| 정착 임계값 | `\|cur\| < 0.0008` 그리고 `\|vel\| < 0.015/s` | 초안 재사용 |
| 동시 스프링 상한 `MAX_SPRINGS` | `8`, 영역당 1개 (상한에서는 `\|cur\|`가 가장 작은 놓기 상태 스프링 자리를 씀) | 초안 `MAX_PIN_POINTS` 값 재사용 |
| 재잡기 | 잡은 영역의 살아 있는 스프링. 영역 안 어디를 잡아도 같은 스프링 | 2026-12-02 `AC-20`(4.3절) |
| 접근성 당김 | `raw = (0, -0.5 × r)`, 표시 변위 약 `0.065` | 초안 `CENTER_PULL` 재사용 |

**반동 스프링 선택 근거.** 아래 엔진 시뮬레이션은 초안의 적분기(`1/240s`)를 씁니다. `raw`를 짧은 변의 `15%`로 한 번 이동하고 `24`회 적분한 뒤 놓습니다. 놓기 시 `cur ≈ 0.073187`, `vel ≈ 0.045338/s`입니다. 화면 px 환산에는 짧은 변 `1,000px`와 `1x`를 씁니다. 시뮬레이션 열의 px 수치는 스프링의 `cur`를 환산한 값입니다. Wiki AC-05의 화면 QA는 실제 표시 정점을 측정합니다. 릴스 열은 관찰값입니다.

| 항목 | 릴스 관찰 | 이전 초안 (`3.0Hz`, `ζ 0.75`) | 제안 (`7.5Hz`, `ζ 0.22`) | QA 목표 (Wiki AC-05) |
| --- | --- | --- | --- | --- |
| 첫 `1 screen px` 복귀 | 약 `33ms` | `16.7ms` (첫 프레임) | `16.7ms` (첫 프레임), 120Hz `8.3ms` | `≤ 120ms` |
| 첫 반동 정점 | 약 `67ms` | `254ms` (초과량 `2.2%`, 반동이 보이지 않음) | `66.7ms` (초과량 `48.5%`) | 튜닝 확인 |
| 마지막 `≥ 1px` 프레임 | — | `300ms` | `350ms` | — |
| 정착과 루프 정지 | 약 `433~467ms` | 물리 정착 `333ms` | 물리 정착 `458ms`. 60Hz 루프는 `466.7ms` 프레임에서 원본을 그리고 멈춤 | `≤ 500ms` |

- 놓기 초기 속도를 0으로 둔 시뮬레이션에서 초기 변위 `0.085`인 사례는 `458ms`, `0.028`인 사례는 `329ms`에 정착합니다.
- `ζ = 0.25`는 정착이 `392ms`로 빨라지고 초과량이 `43.6%`로 줄어듭니다. 기기 튜닝은 `f = 7~8Hz`, `ζ = 0.20~0.25` 범위에서 시작합니다(`NOT VERIFIED`).
- Build 10(`ζ = 0.22`)의 놓기 뒤 되튐이 컸습니다. 그래서 현재 값은 `ζ = 0.28`입니다. 엔진 시뮬레이션의 테스트 당김(`L = 0.085`, `0.15` 당김)에서 첫 반대쪽 정점은 놓은 변위의 `48.5%`에서 `39.0%`로 줄고, 정착은 `467ms`에서 `333ms`로 줄었습니다. 화면 당김(`L = 0.9`, `0.15` 당김)의 정착은 `533ms`에서 `400ms`로 줄었습니다. 위 표의 제안 열은 Build 10 이전의 설계 값입니다. 기기 튜닝 범위는 `ζ = 0.25~0.30`입니다(`NOT VERIFIED`).

#### 4.2 마스크와 잡기 판정

- `MochiMaskBuffer`는 `rawMask`(`ByteArray`, `0..255`)와 `blurredMask`(분리형 박스 블러)를 가집니다.
- `hasRawMask`는 `nonZeroPixels > 0`입니다. 이전 이름 `hasCustomMask`를 바꿉니다.

**공통 좌표 판정**

유한한 원본 `Float` UV가 양축 `[0, 1]` 안에 있어야 합니다. 같은 UV에서 실제 미리보기 알파와 쌍선형 블러 마스크가 각각 `0.05` 이상이면 잡을 수 있습니다.

- 미리보기 크기가 `W × H`이면 알파는 `floor(u × W), floor(v × H)`의 실제 픽셀 값입니다. `u == 1` 또는 `v == 1`은 해당 축의 마지막 픽셀에 속합니다. 디코딩 후 행 단위로 읽고 알파 바이트가 `13` 이상인지 비트로 저장합니다. 알파 채널이 없으면 전체를 불투명으로 처리합니다.
- 마스크 크기가 `Mw × Mh`이면 샘플 중심은 `((x + 0.5)/Mw, (y + 0.5)/Mh)`입니다. 원본 UV를 `(u × Mw - 0.5, v × Mh - 0.5)`로 바꿉니다. 샘플 범위로 제한한 뒤 이웃 바이트를 쌍선형 보간합니다. 원본 UV의 픽셀 인덱스 계산과 보간에는 `Double`을 씁니다.
- 초안의 축소 알파 맵은 마스크 샘플 중심 아래의 실제 픽셀만 읽습니다. 두 맵의 같은 인덱스를 비교하면 샘플 사이에 있는 후보와 축소에서 빠진 불투명 픽셀을 놓칩니다. 알파 조회와 잡기 검색에는 실제 미리보기 비트를 씁니다.
- 포인터는 뷰의 줌·팬을 역변환합니다(`MochiSimulationState.grab`). 시작 `(u, v)`가 화면에 보이는 직각 사진 rect 밖(`0..1` 밖 또는 비유한)이면 레이어 역변환 전에 잡지 않습니다(`AC-24`). 이미 시작한 드래그는 사진 밖으로 이동해도 계속됩니다. 먼저 움직이는 앞 레이어를 최근 잡기 순으로 검사합니다. 그 레이어 메쉬의 `toOriginal(u, v)`가 원본 UV를 주고, 그 UV가 공통 판정을 통과하고 같은 영역이면 그 영역을 잡습니다. 다음으로 사진 안의 `(u, v)` 자체를 공통 판정으로 검사하고 그 점의 영역을 잡습니다. `toolMode == Deform`, `canEnterDeform == true`, 활성 드래그 없음도 확인합니다. 투명하거나 마스크가 임계값 미만인 위치에서는 잡지 않습니다.

**영역 (`AC-20`)**

- 영역은 `blurredMask` 바이트 `13`(`0.05`) 이상인 마스크 픽셀의 8-연결 성분입니다(`MochiRegions`). 떨어져 칠한 두 볼은 2개, 블러 경계가 닿거나 이어 칠한 부분은 1개입니다.
- 라벨은 BFS `O(마스크 픽셀)`로 구합니다. 마스크 버전이 바뀐 뒤 잡기, 접근성 당김, 스프링이 있을 때의 `refresh()`에서만 다시 구합니다. `칠하기` 스트로크 중에는 구하지 않습니다.
- 원본 UV의 영역은 공통 판정과 같은 쌍선형 이웃 4개 중 `13` 이상인 이웃의 라벨입니다. 공통 판정을 통과한 점에는 그런 이웃이 있고, 그 이웃들은 서로 닿으므로 같은 영역입니다.
- 영역 알파는 같은 블러 바이트를 그 영역 라벨에서만 쌍선형 보간한 값입니다. 사진 밖은 `0`입니다.
- 라벨이 바뀌면(당기기 중 얼굴 결과) 스프링마다 원점의 영역을 다시 찾습니다. `당기기` 모드의 마스크는 늘어나기만 하므로 영역은 합쳐지기만 합니다. 한 영역에 스프링이 둘이면 드래그 중인 스프링, 그다음 최근 스프링을 남기고 다른 스프링은 즉시 제거합니다.

**잡기 가능 좌표 검색**

1. 원본 UV를 마스크 샘플 중심선으로 나눕니다. 이미지 가장자리까지의 고정 구간도 포함합니다. 각 구간에서 마스크 함수는 쌍선형입니다.
2. 각 마스크 구간을 실제 미리보기 픽셀 경계로 다시 나눕니다. 각 축 구간은 시작점을 포함하고 끝점을 제외합니다. 마지막 구간은 `1`도 포함합니다. 이 작은 사각형마다 알파는 일정합니다.
3. 주변 블러 바이트에 `13` 이상인 값이 없는 마스크 구간은 건너뜁니다. 그 밖의 구간에서는 알파 비트가 켜진 사각형만 검사합니다. 축마다 구간에 포함되는 최소·최대 `Float` 좌표를 구합니다. 경계가 제외되면 안쪽의 다음 표현값을 씁니다. 표현할 수 있는 점이 없으면 건너뜁니다.
4. 3단계의 두 축 끝점을 조합한 최대 네 점에서 공통 좌표 판정을 실행합니다. 쌍선형 함수의 사각형 최댓값은 모서리에 있으므로 잡을 수 있는 점이 있으면 이 중 하나가 통과합니다. 마스크 구간당 통과한 점 하나를 행·열·모서리 순서로 보관합니다. 이 점을 접근성에도 씁니다.

- `hasGrabbableMask`는 보관한 점이 있는 마스크 구간 수가 0보다 클 때 참입니다. 블러가 실제로 바꾼 샘플을 참조하는 마스크 구간만 다시 검색합니다. 마스크 갱신과 검색 결과를 함께 확정합니다.
- 전체 갱신의 사각형 수는 `(W + Mw) × (H + Mh) ≤ 6,553,600`입니다. 보관하는 점은 `(Mw + 1) × (Mh + 1) ≤ 263,169`개입니다. 구간을 순회하며 검사하고 사각형별 버퍼는 만들지 않습니다. 포인터 잡기와 프레임 루프에서 전체 검색을 실행하지 않습니다.
- 빈 마스크와 블러가 전 구간에서 `0.05` 미만인 마스크는 `hasGrabbableMask == false`입니다. 남은 원본 마스크가 있으면 `영역 지우기`를 사용할 수 있습니다.

#### 4.3 스프링: 드래그, 놓기, 반동, 재잡기

- 엔진은 최대 `MAX_SPRINGS = 8`개의 스프링을 가집니다. 스프링은 영역당 1개입니다. 손가락 1개는 스프링을 1개까지 잡습니다. 스프링 1개는 손가락 1개까지 잡습니다. 다른 손가락이 잡은 영역의 잡기는 거부합니다. 손가락이 모든 자리를 잡으면 새 영역의 잡기와 접근성 당김은 실행하지 않습니다.
- 스프링 1개는 영역 id, 원점 `(originU, originV)`(첫 잡기 점, 정착까지 유지), 드래그 원값 `raw`, 표시 변위 `cur`, 속도 `vel`, 잡기 순서 `serial`을 가집니다. 스프링은 서로 독립으로 적분합니다. 그래서 한 영역이 반동하는 동안 다른 영역을 당겨도 반동 궤적이 그대로입니다(`AC-20`).
- **드래그 중**: 목표는 `softClamp(raw) = raw / hypot(1, |raw| / L)`입니다. 드래그 추적 스프링으로 적분합니다. 첫 프레임부터 메쉬가 움직입니다.
- **놓기** (`DeformDragEnd`, `DeformDragCancel`): `DeformDragEnd`는 같은 `pointer`의 스프링만 놓습니다. `DeformDragCancel`은 잡힌 스프링을 모두 놓습니다. 목표를 `(0, 0)`으로 바꿉니다. `cur`와 `vel`은 그대로 둡니다. 반동 스프링으로 적분합니다. 그래서 놓기 직전 속도가 반동으로 이어집니다.
- 움직이지 않은 탭도 놓기와 같습니다. 이전 초안의 "미이동 탭 취소와 상태 백업 복원"을 제거합니다. 백업 복원은 반동 중 위치를 되돌려 점프를 만들기 때문입니다.
- **정착**: 드래그 중이 아니고 정착 임계값 아래이면 `cur = (0, 0)`, `vel = (0, 0)`으로 맞추고 그 스프링을 제거합니다. 제거 직전 해당 스프링의 `|cur|`는 짧은 변의 `0.0008` 미만입니다.
- **재잡기**: 잡은 영역에 살아 있는 스프링이 있으면 그 스프링을 다시 잡습니다. 스프링은 영역 전체를 움직입니다(4.4절). 그래서 영역 어디를 잡아도 움직이는 영역을 붙잡습니다. 늘어난 끝을 잡으면 앞 레이어 역변환(4.2절)이 같은 영역의 원본 점을 줍니다.
  - `vel`을 `(0, 0)`으로 둡니다. 손가락이 움직이는 재료를 붙잡는 동작입니다.
  - 스프링의 원점과 `cur`는 유지합니다. 원점이 메쉬 기준점이므로 재잡기에서 메쉬가 튀지 않습니다. 손가락 이동이 0이면 잡기 시 `cur`를 추적 목표로 씁니다. 반동 중에는 `|cur|`가 드래그 목표의 소프트 상한 `L`을 넘을 수 있습니다.
  - 잡기 시 `cur`를 `0.999 × L` 이하로 제한한 벡터를 `c`로 둡니다. `rawBase = c / sqrt(1 - |c|² / L²)`입니다. 이 계산은 `cur`를 바꾸지 않습니다.
  - 이동량 `d`는 현재 손가락과 잡기 시 손가락의 차입니다. 뷰 역변환 후 표시 사진 좌표에서 짧은 변 단위로 계산합니다. `toOriginal`은 원점 선택에 씁니다. 이동마다 적용 중인 메쉬를 다시 역변환하면 스프링이 손가락 이동량에 영향을 줍니다.
  - 이동 시 목표는 `softClamp(rawBase + d) + (grabCur - c) × max(0, 1 - |d|/r)`입니다. 이 식은 이동량 0에서 현재 변위를 이어받습니다. 제한을 넘은 성분은 손가락이 `r`만큼 이동할 때까지 줄어듭니다.
- **새 잡기**: 잡은 영역에 살아 있는 스프링이 없으면 `cur = (0, 0)`인 새 스프링을 만듭니다. 영역마다 스프링이 따로 있으므로 이전 겹침 정규화와 `55ms` 진입 보간(`ramp`)을 제거했습니다.
- **상한과 자리 넘김**: 살아 있는 스프링이 `8`개일 때도 새 영역의 잡기와 접근성 당김에 자리를 제공합니다(`Δ9`). 같은 영역의 잡기는 재잡기이므로 자리를 쓰지 않습니다.
  - 새 스프링에 빈 자리가 필요하면 놓기 상태 후보 중 표시 변위 `|cur|`가 가장 작은 스프링을 교체합니다. 값이 같으면 생성 순서가 가장 이른 스프링을 교체합니다.
  - **최소 `|cur|`를 쓰는 이유**: 교체한 스프링의 표시 변위는 그 프레임에 한 번에 사라집니다. 그래서 `|cur|`가 작을수록 위치 점프가 작습니다. 최소 에너지(`ω² × |cur|² + |vel|²`)는 정점(`vel = 0`)에 있는 스프링을 고를 수 있습니다. 반경 모델(2026-12-01)의 주입 테스트에서 최소 에너지는 `1x` `10.13px`, 최소 `|cur|`는 `1.01px`를 이동했습니다. 최소 `|cur|`는 빠르게 지나가는 스프링을 멈추게 할 수 있습니다. 속도의 끊김은 위치의 점프보다 눈에 덜 띕니다. 식에 `ω`와 `vel`이 없어 더 단순합니다.
  - 교체한 영역의 앞 레이어는 그 프레임에 사라지고 원본이 보입니다. 화면 이동량은 그 영역의 표시 변위입니다. 다른 영역은 영향을 받지 않습니다. 화면에서 이동량은 [자리 넘김 검증](#자리-넘김-검증)으로 측정합니다.
- **즉시 정리** (`ClearActiveDeformImmediate`, 내부 함수 `clearActiveDeformImmediate()`): 엔진 `clear()`가 스프링을 모두 지우고 드래그를 끝냅니다. 프레임 시각도 초기화합니다. 반동은 없습니다. `칠하기` 전환과 `OnBackground`에서 실행합니다.
- **Reduce Motion**: 설정을 켜면 놓기 상태 스프링을 즉시 모두 제거합니다. 현재 손가락 드래그의 추적은 계속합니다. 이후 놓기에서 해당 스프링을 제거하고 같은 프레임에 원본으로 돌아갑니다. 초과량은 `0`입니다.

#### 4.4 앞 레이어 메쉬와 정지 상태 원본 일치

이 절은 [ADR-0007](../adr/0007-mochi-region-front-layer.md)의 2레이어 구조입니다. 2026-12-02 WebGL 기술 실험(합성 사진, 브라우저 데모)의 메쉬와 적분을 옮겼습니다. 브라우저 코드는 제품에 넣지 않습니다.

- **뒤 레이어**: 원본 사진 1장을 변형 없이 그립니다. 스프링이 없는 영역은 앞 레이어가 없으므로 원본 픽셀 그대로입니다. 칠하지 않은 픽셀과 다른 영역의 픽셀도 원본입니다(`AC-20`, `AC-21`).
- **앞 레이어**: 살아 있는 스프링마다 그 영역의 레이어 메쉬 1개를 매 프레임 계산합니다(`MochiMeshDeformer`). 메쉬의 텍스처 점은 원본 UV(`base`), 표시 점은 `shown = base + D × a`입니다. `D`는 스프링 `cur`(사진 UV 단위)입니다.
- **적분 규칙**: 정점마다 같은 선에서 그 정점 뒤쪽(이동 반대쪽 끝부터)의 영역 알파 적분 `A`를 구합니다. `a = clamp((A − DEAD) / (A(grab) − DEAD), 0, 1)`입니다. `A(grab)`는 원점(첫 잡기 점)의 같은 선 적분이고 최소 `DEAD + 2`입니다. 그래서 잡은 점과 그 앞쪽은 손가락을 그대로 따르고(`a = 1`), 뒤 끝은 고정되고(`a = 0`), 그 사이가 손가락 방향으로 길게 늘어납니다. 사진 밖 알파는 `0`이므로 사진 변에 닿은 영역의 뒤 끝은 변에 남습니다.
- **iOS, Android API 29+ (`drawsFreeMeshes`)**: 격자를 원점 중심, 이동 방향에 맞춰 매 프레임 다시 깝니다. 선이 이동 방향과 같고 `A`가 선을 따라 줄지 않습니다. 그래서 어떤 삼각형도 접히지 않고 면적 검사나 배율 축소가 필요 없습니다. 이전 면적 guard의 조기 포화가 없습니다. 각 선은 고정된 뒤 끝부터 시작하므로 늘어난 레이어가 원래 영역을 계속 덮습니다.
- **Android API 24~28**: `drawBitmapMesh`는 텍스처 격자가 비트맵에 고정된 정규 격자입니다. 그래서 회전 격자를 쓸 수 없습니다. 이 경로는 사진 전체의 `40 × 60` 사진 격자를 쓰고 이동에 가까운 축(가로 또는 세로, 히스테리시스 `1.25`)을 따라 적분합니다. 주축 성분만으로는 격자가 늘어나기만 하고 접히지 않습니다. 교차축 성분이 모든 삼각형을 `15%` 이상으로 두지 못하면 교차축 성분만 이분 탐색(최대 `8`회)으로 줄입니다. 영역 분리, 원본 뒤 레이어, 원본 복귀는 같습니다. 한계는 다음과 같습니다. 대각선 당김의 교차축 이동이 줄어듭니다(`MochiMeshDeformerTest`: `0.4, 0.4` 당김에서 주축 `0.479`, 교차축 그보다 작음). 격자 칸이 짧은 변의 `1/40`이라 작은 영역의 늘어남이 거칩니다. 축 전환 순간의 모양 변화가 있습니다. 실기기 화질은 `NOT VERIFIED`입니다. `drawVertices` JNI 경로, minSdk 상향, API 24~28 지원 중단은 쓰지 않습니다.
- **손가락 거리**: 면적 guard가 없으므로 `L = PULL_LIMIT = 0.9`의 소프트 상한만 남습니다. 렌더 메쉬 측정(`MochiMeshDeformerTest`): 짧은 당김 `0.099`는 `≥ 97%`, 긴 대각선 `0.566`은 `≥ 80%`(실험 `85%`)를 따릅니다. 빌드 9 높음(같은 마스크 근사 `0.108`)의 조기 포화를 다시 만들지 않습니다. 그래서 `늘어나는 정도` 슬라이더와 `pullLimit`, 내부 거리 램프 `F`를 제거했습니다(`AC-21`).
- **반동 시간**: 표시 변위가 커지므로 같은 손가락 `0.15` 당김의 정착은 `ζ = 0.22`에서 약 `525ms`였습니다. `ζ = 0.28`에서는 약 `400ms`입니다(엔진 시뮬레이션). Wiki `AC-05` QA 제안값은 `≤ 500ms`입니다. 기기 확인은 `NOT VERIFIED`입니다.
- **정지 상태 원본 일치**: 스프링이 없으면 레이어 메쉬가 없고 뒤 레이어만 그립니다. 그래서 정착 후 픽셀은 진입 시와 바이트 단위로 같습니다(`MochiRestPixelTest`).
- `toOriginal(id, u, v)`은 그 영역 레이어의 표시 삼각형에서 무게중심 좌표로 원본 UV를 구합니다. 레이어 밖은 `null`입니다. 삼각형 분할은 `drawBitmapMesh`와 같은 좌상–우하 대각선입니다(초안 재사용).

#### 4.5 프레임 루프

- `frame(nanos)`는 `physics.step(nanos)` 뒤에 `refresh()`를 호출합니다.
- `refresh()`는 메쉬를 갱신하고 `frameTick`을 올립니다. 그다음 `isPhysicsActive = physics.isActive`를 씁니다.
- `isActive`는 활성 드래그 또는 살아 있는 스프링이 있을 때만 `true`입니다.
- 그래서 마지막 프레임이 원본 메쉬를 1회 그립니다. 그다음 루프가 멈춥니다(`0fps`).
- 백그라운드에서는 `isForeground = false`로 루프가 멈춥니다.

#### 4.6 얼굴 자동 선택

- 로드한 사진의 `칠하기` 모드에서 `얼굴 자동 선택` 버튼을 누르면 검출을 시작합니다. 전체 투명 사진과 이미 검출 중인 사진에서는 시작할 수 없습니다. 제한 시간은 `10초`입니다.
- 검출을 시작하기 전에 미확정 스트로크를 되돌립니다. 검사 중에는 2절의 마스크 변경 Intent와 중복 요청을 막습니다. 버튼은 비활성 상태로 `얼굴 찾는 중...`을 표시합니다.
- 기존 칠한 영역이 4.2절 조건을 충족하면 검출 중에도 `당기기`로 전환할 수 있습니다. 기존 영역의 포인터 잡기, 이동, 놓기와 `칠한 영역 당겼다 놓기` 액션은 평소 규칙으로 동작합니다. 유효 영역이 없으면 비활성 `당기기` 탭은 평소 안내를 표시합니다.
- 얼굴이 1개 이상이면 현재 마스크에 `fillFaces()`로 타원을 추가합니다. 기존 값보다 높아지는 바이트만 씁니다. 마스크가 바뀐 성공 결과마다 Undo 1단계를 기록합니다. 이미 칠한 얼굴을 다시 검출해 바뀐 바이트가 없으면 기록하지 않습니다. 포그라운드에서는 마스크·블러·검색 결과·이력을 함께 갱신한 뒤 `autoMaskLoading`을 해제합니다.
- 성공 결과가 `당기기` 모드에 도착해도 모드를 유지합니다. 활성 드래그의 원점, 변위, 속도와 포인터 기준을 유지합니다. 놓기 상태 스프링도 이어갑니다. 다음 `refresh()`가 영역을 다시 라벨하고 스프링마다 원점의 영역을 찾습니다(4.2절). 떨어진 얼굴은 정지한 새 영역입니다. 움직이는 영역에 닿은 얼굴은 그 영역에 합쳐져 그 프레임부터 현재 변위로 함께 움직입니다. 결과 반영만으로 새 스프링을 만들지 않습니다.
- 성공 후 탭 활성에는 4.2절 조건을 적용합니다. 얼굴 마스크가 투명 픽셀만 덮고 기존에 잡을 영역도 없으면 탭은 비활성입니다.
- 얼굴 0개에는 `AutoFaceNoFace`를 보냅니다. 예외와 시간 초과에는 `AutoFaceFailed`를 보냅니다. 두 경우 모두 검출 상태를 해제합니다. 기존 마스크, 이력, 모드, 도구와 크기를 유지합니다.
- 백그라운드 전환만으로 검출을 취소하지 않습니다. 완료 결과를 보관하고 `OnForeground`에서 같은 경로로 한 번만 반영합니다. 그 전에는 로딩 상태를 유지합니다. 화면 이탈은 작업을 취소하고 보관한 결과를 폐기합니다(`UX-040`).

#### 4.7 접근성 대체 액션

- **`중앙 영역 칠하기`**: `canAccessibilityPaintCenter`일 때 실행합니다. 사진 중앙의 실제 픽셀 알파가 `0.05` 이상이면 중앙을 씁니다. 그 밖에는 중앙에 가장 가까운 통과 픽셀의 중심을 씁니다. 이 픽셀은 알파 스캔에서 구합니다. 현재 `brushRadiusRatio`의 브러시 스탬프 1개를 칠하고 Undo 1단계를 기록합니다.
- **`칠한 영역 당겼다 놓기`**: `canAccessibilityElasticPull`일 때 실행합니다. 사진 중앙이 4.2절의 공통 좌표 판정을 통과하면 중앙을 씁니다. 그 밖에는 보관한 통과 좌표 중 중앙에 가장 가까운 점을 고릅니다. 거리는 사진 짧은 변 단위로 비교합니다. 거리가 같으면 행·열 순으로 고릅니다.
- 엔진 `pulse()`는 그 점의 영역에 놓기 상태 스프링을 `cur = softClamp(raw)`(`L = PULL_LIMIT`), `vel = 0`으로 만듭니다. 그 영역에 놓기 상태 스프링이 있으면 이 값에서 다시 시작합니다. 손가락이 잡고 있는 영역이면 바꾸지 않고 드래그를 계속 추적합니다. 상한에서는 4.3절의 자리 넘김을 적용합니다.
- Reduce Motion에서는 이 액션이 스프링을 만들지 않습니다. 액션 안내는 원본 메쉬를 확정한 시점에 보냅니다. 이미 정지 상태인 Reduce Motion 액션은 즉시 안내합니다.
- 화면은 표준 Snackbar(`LiveRegionMode.Polite`)로 `ElasticPullDone` 또는 `ElasticPullDoneReduced`를 알립니다. 첫 안내 전에 액션을 다시 실행하면 최신 완료 안내를 보관합니다. 모드 전환, 백그라운드 전환과 화면 이탈로 즉시 정리할 때는 보관한 안내를 폐기합니다. 손가락 드래그만 놓을 때는 안내를 만들지 않습니다.

#### 4.8 비유한 입력

- 엔진의 `grab`, `drag`, `pulse`는 비유한 좌표를 무시합니다. `MochiSimulationState.grab`은 `0..1` 밖의 시작 좌표도 무시합니다.
- ViewModel은 비유한 스트로크 좌표와 브러시 크기를 무시합니다.
- 안티폴드 검사는 비유한 정점 오프셋을 표시하지 않습니다.

### 5. 렌더링

- 사진은 모든 모드에서 `MochiRenderer`로 그립니다. 그래서 모드를 바꿔도 정지 픽셀이 달라지지 않습니다.
- 순서는 사진 rect 클립 → 원본 `drawImage` → 움직이는 영역마다 레이어(잡기 순서가 늦은 영역이 위)입니다.
- 영역 레이어 1개는 `saveLayer` 안에서 다음을 그립니다. (1) 원래 자리의 영역 알파(`drawImageRect`, 마스크 크기 알파 비트맵). (2) 레이어 메쉬로 옮긴 영역 알파. (3) 같은 메쉬의 사진을 `SrcIn`으로. 결과는 "늘어난 사진 × (옮긴 알파 ∪ 원래 알파)"입니다. 원래 자리를 늘어난 사진이 덮으므로 오목 영역에서도 원본이 두 번 보이지 않고 빈 구멍이 없습니다(기술 실험의 뒤 메움과 같은 합성).
- 영역 알파 비트맵은 `MaskOverlaySurface`(흰색, 알파 = 영역 블러 바이트)를 재사용합니다. 영역이 처음 움직일 때 만들고 라벨이 바뀌면 버립니다. 크기는 마스크 크기(긴 변 `≤ 512px`)입니다.
- 모든 레이어는 사진의 직각 rect(`clipRect`)로 자릅니다. 바깥으로 당긴 부분은 사진 변에서 잘립니다. 화면의 외부 둥근 프레임은 없습니다(`AC-24`). `MochiCanvas`는 캔버스 영역 밖에 그리지 않고(`clipToBounds`), 표시 사진 rect 안쪽 네 변에 1dp `MutedSlate` 직각선과 그 안쪽 1dp 검정 40% 대비선을 그립니다.
- iOS와 Android API 29+는 `Canvas.drawVertices(vertices, BlendMode.Modulate, paint)`, 흰색 정점 색, 자유 텍스처 좌표를 씁니다(`drawsFreeMeshes = true`).
- iOS 셰이더는 `createLinearImageShader`의 `SamplingMode.LINEAR`를 씁니다. 기본 `ImageShader`는 최근접 보간입니다.
- Android API 24~28(`SDK_INT < Q`)은 하드웨어·소프트웨어 캔버스 모두 `drawBitmapMesh(colors = null)`를 씁니다(`drawsFreeMeshes = false`, 4.4절 사진 격자). API 24~28 `drawVertices` JNI는 정점 색 배열을 좌표 수만큼 요구하고 프로세스를 중단합니다(`SIGABRT`). 그래서 그 경로를 쓰지 않습니다.
- 마스크 오버레이는 `칠하기` 모드에서만 그립니다. 이 모드에는 스프링이 없습니다. 그래서 오버레이는 메쉬 없이 `drawImageRect`로 사진 크기에 맞춰 그립니다.
- `MaskOverlaySurface`는 비트맵 1개와 픽셀 버퍼 1개를 재사용합니다. 갱신은 dirty rect만 다시 씁니다. 오버레이 색은 `NeonLime` 알파 `0.45`입니다.
- 부분 투명 사진은 사진 영역 아래에 체커보드(`#1C1C1C`/`#242424`)를 그립니다. 레이어의 `SrcIn`은 사진 알파를 유지합니다.
- 움직이는 영역 1개의 프레임 비용은 `saveLayer` 1개, `drawImageRect` 1개, 메쉬 그리기 2개입니다. 실기기 프레임 시간은 `NOT VERIFIED`입니다.
- 녹화 중에는 `MochiCanvas`가 `drawMochiPhoto`에 현재 표시 영역 `shown`, 1배 맞춤 영역 `fitRect(imageSize, size)`, 사진 원본 크기 `photoSize`를 넘깁니다. 순수 함수 `recordedPhotoRect(shown, fit, photoSize)`가 1배 사진 사각형 안에 보이는 줌·팬 장면을 계산합니다. `GraphicsLayer`는 이 1배 사진 사각형 기준 장면만 고정 출력 크기로 기록하고, 화면에는 사진 콘텐츠를 직접 그립니다. 체커보드와 직각 테두리는 기록하지 않습니다(2026-12-02 결정 3).

### 6. 이미지 로드

- `PhotoLibrary`에 `decode(id, maxSidePx)` 1개만 추가합니다. 기본 구현은 `preview(id, maxSidePx) ?: error(...)`입니다.
- Android는 재정의하지 않습니다. Android `preview()`는 이미 소프트웨어 비트맵으로 디코딩하고 PNG 알파를 유지합니다.
- iOS만 재정의합니다. 기존 `preview()`는 JPEG를 거쳐 알파를 잃기 때문입니다. 재정의는 초안의 `decode`, `requestsFullSize`, `toAlphaPreservingImageBitmap`을 이식합니다. 원본 크기 조회는 `IosPhotoLibrary`의 `private` 함수로 둡니다.
- `MochiEditViewModel`은 `decode(photoId, 2048)`을 호출합니다. 디코딩과 방향 보정을 마친 실제 미리보기의 긴 변은 `2048px` 이하여야 합니다. 이 조건은 4.2절 검색 크기를 제한합니다. 알파 스캔(`scanAlpha`)은 `Dispatchers.Default`에서 실행합니다.
- 정지 이미지 저장 경로는 없습니다. `saveResolutionCap`, 공개 `dimensions`, `keepAlive`를 추가하지 않습니다. 녹화 MP4 저장과 공유를 위해 `platform/media`에 `PhotoLibrary.saveVideo(path): String`과 `MochiClipExporter`(`save`, `share`, `@Composable expect fun rememberMochiClipExporter()`)를 추가합니다([ADR-0008](../adr/0008-mochi-clip-save-and-share.md)). `IosPhotoLibrary`는 기존 `save()`와 `saveVideo()`가 같은 iOS 백그라운드 시간 보호(`createAsset`)를 공유합니다.

### 7. 마스크 Undo/Redo

- 기록 대상은 브러시 스트로크, 지우개 스트로크(픽셀 변경 시), `얼굴 자동 선택` 성공, `영역 지우기`, `중앙 영역 칠하기`입니다.
- 이력 항목은 마스크 바이트 배열 1개입니다. 빈 마스크는 `null`입니다. 최대 `20`단계이며 `20 × 256KiB` 이하입니다.
- 새 기록은 Redo 스택을 비웁니다.
- Undo/Redo 버튼은 `칠하기` 모드에만 둡니다.
- 얼굴 검출 중에는 `canUndoMask`와 `canRedoMask`가 `false`이고 두 버튼은 비활성입니다(`Δ7`). 마스크를 바꾸는 Intent를 막기 때문입니다.
- 당기기, 반동, 줌, 팬, 모드 전환, 도구 전환, 크기 변경은 기록하지 않습니다.

### 8. 제스처와 생명주기

- 1손가락은 조작입니다. `칠하기`는 스트로크, `당기기`는 드래그입니다.
- 2손가락은 핀치 줌(`1x~4x`)과 팬입니다. 사진 바깥 빈 영역을 보이지 않습니다. 예외는 `당기기`에서 잡기가 있는 터치 흐름입니다.
- `칠하기`에서 두 번째 손가락이 닿으면 `MaskStrokeCancel`을 보냅니다. 모든 손가락을 뗄 때까지 새 스트로크를 시작하지 않습니다.
- `당기기`에서 첫 손가락이 칠한 영역을 잡으면 그 터치 흐름은 잡기 흐름입니다. 잡기 흐름에서는 핀치 줌·팬을 하지 않습니다. 화면은 줌의 사진 rect를 `null`로 줍니다.
  - 잡기 흐름에서 새 손가락은 자기 `pointer`로 `DeformDragStart`를 보냅니다. 다른 칠한 영역에 닿으면 그 영역을 따로 잡습니다. 잡힌 영역이나 칠하지 않은 곳에 닿으면 아무것도 잡지 않습니다.
  - 손가락을 떼면 그 `pointer`의 `DeformDragEnd`를 보냅니다. 다른 손가락의 영역은 계속 잡혀 있습니다.
  - 모드 전환이 시작되거나 터치 흐름이 취소되면 `DeformDragCancel`로 모든 손가락을 놓습니다.
- `당기기`에서 첫 손가락이 아무것도 잡지 못하면 그 터치 흐름은 핀치 줌·팬입니다. 모든 손가락을 뗄 때까지 새 잡기를 시작하지 않습니다.
- 캔버스 좌우 여백은 `max(systemGestures, 16dp)`입니다.
- `OnBackground`는 `clearActiveDeformImmediate()`와 스트로크 취소를 실행합니다. 마스크, Undo/Redo, 모드, `ZoomState`는 유지합니다.
- 녹화 생명주기(`MochiRecordingController`): `onPause`는 활성 녹화 시도(`Preparing`·`Recording`·`Finalizing`)만 취소하고 열린 결과 오버레이의 재생은 일시정지합니다. 그래서 시스템 공유 시트나 권한 창이 떠도 결과 화면이 닫히지 않습니다. 결과 오버레이를 닫거나 이탈을 확정하면 임시 클립을 삭제합니다. 화면 폐기(`onDispose`)도 임시 클립을 삭제합니다. 이미 사진 보관함에 저장한 사본은 유지합니다.
- 녹화 UI와 결과 내보내기(`MochiRecordingUi`, `MochiClipActions`): 녹화 중 경과 라벨(`mochi_recording_elapsed`)은 시간(`%1$s`, 예: `00:12`)만 표시하고 `무음`/`Silent`는 표시하지 않습니다(결정 5). 결과 오버레이 제목은 `녹화 완료`/`Recording complete`이며 부제는 없습니다(결정 1). `저장`(`mochi_recording_save`) 성공 후 버튼은 `저장됨`/`Saved`(`mochi_recording_saved`) 비활성 상태(`#161616` 채움, `1dp` `#333333` 테두리, `#A8A8A8` 내용)로 바뀝니다(결정 2). `공유`(`mochi_recording_share`)는 OS 시스템 공유 시트를 엽니다(결정 4).
- Cold Start는 세션을 복원하지 않습니다(`UX-034`).

### 9. 접근성 시맨틱

- 캔버스 `contentDescription`은 모드(`칠하기`/`당기기`), 마스크 상태(`영역 미지정`/`영역 지정됨`), 확대 배율을 읽습니다. 고정점 수를 읽지 않습니다.
- 캔버스 `customActions`는 `중앙 영역 칠하기`, `칠한 영역 당겼다 놓기`, `확대 1배 초기화`입니다. 앞의 두 액션은 해당 플래그가 참일 때만 등록합니다.
- `당기기` 탭은 `canEnterDeform == false`일 때 비활성 모양으로 그립니다.
  - 탭 노드는 항상 활성 상태의 클릭 가능 노드(`Role.Tab`)입니다.
  - `stateDescription`은 ko `사용 안 함`, en `Disabled`입니다.
  - `selectable(enabled = false)`와 `disabled()` 시맨틱을 쓰지 않습니다. 두 방식은 클릭과 접근성 실행을 막습니다.
  - 클릭하면 `SelectToolMode(Deform)`을 보냅니다. 안내 선택은 2절 Intent 표를 따릅니다(로드 실패: 없음, 전체 투명: `FullyTransparentImage`, 그 밖: `PaintAreaFirst`).
- Reduce Motion은 공통 `MotionDurationScale.scaleFactor == 0f`로 감지합니다(초안 재사용). 모드 패널 전환과 선택 표시 애니메이션을 생략합니다.
- `브러시 크기` 슬라이더(`MochiSlider`)는 라벨과 값을 한 노드로 읽고 `progressBarRangeInfo`와 범위 `10%` 단위 `setProgress` 증감을 제공합니다. 비유한 목표, 현재 값과 같은 목표, 양 끝에서 값이 바뀌지 않는 증감은 `false`를 반환하고 값을 바꾸지 않습니다(`sliderStep`, `MochiLayoutTest`). 터치 줄은 `48dp`입니다.
- 슬라이더는 누르는 순간 값을 바꾸지 않습니다. 탭(가로 슬롭 전에 손가락을 뗌)이나 가로 슬롭을 넘은 드래그만 값을 바꿉니다. 세로 이동은 스크롤 부모가 가져가고 값은 그대로입니다. 이 제스처는 Compose UI 자동 테스트가 없어 기기에서 확인합니다(`NOT VERIFIED`).
- 상단 영역 라벨(`AreaLabel`)은 `hasGrabbableMask`로 `영역 미지정` 또는 `영역 지정됨`을 표시합니다. 캔버스 설명도 같은 기준을 씁니다.
- `state.exitDialog`가 참이거나 녹화 결과 오버레이(`recording?.preview != null`)가 열려 있으면 편집 `Column`에 `clearAndSetSemantics {}`를 적용해 스크린 리더가 뒤 화면의 조작 요소에 닿지 않게 합니다.

### 10. 적응형 배치

- 2단 배치와 힌지 분할은 [`Adaptive.kt`](../../core/designsystem/src/commonMain/kotlin/com/studioham/icec/designsystem/Adaptive.kt)의 기존 함수 `isSideBySide()`와 `hingeSplit()`을 재사용합니다.
- 힌지 최소 폭 `MinHingePane = 253.dp`는 `Adaptive.kt`에 없습니다. `PhotoPreviewScreen.kt`와 `MochiEditScreen.kt`의 `private` 상수입니다. 기준 커밋 `e5de3f4`의 `PhotoPreviewScreen.kt:236` 값은 `160.dp`입니다. 이 브랜치는 `253.dp`를 씁니다. `PhotoPreview`는 3버튼 팔레트 대신 하단 `LazyRow`(`AC-19`, 2026-12-02 build 10, Figma 2차 초안 `727:719`·`727:760`)를 씁니다. `LazyRow` 패딩은 위 `8dp`·아래 `16dp`이고, 도구 3개(폭 `104dp`, 상하 패딩 `4dp`, 간격 `8dp`)는 `328dp`입니다. 각 도구는 지름 `64dp` 원형 컨테이너(채움 `#2C2C2C`, 테두리 `1.2dp` `#737373`, 흰색 `24dp` 아이콘) 아래에 라벨을 두며 세 도구 모두 같은 스타일을 씁니다(2026-12-02 결정 7). `390dp`에서는 양옆 `31dp`로 가운데에 둡니다. `320dp`에서는 인셋 `16dp`에서 시작해 가로로 스크롤되고 세 번째 도구가 `64dp` 보입니다.
- 편집 화면에 정지 이미지 저장 버튼이 없으므로 `SaveBlockHeight`, `mochiPinsSave`와 저장 CTA 고정 규칙을 제거합니다. MP4 `저장`·`공유` 버튼은 전체 화면 녹화 결과 오버레이(`MochiRecordingResult`)에만 둡니다.
- 짧은 창 규칙은 [Wiki UI·UX 명세 짧은 창 기준](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/planning/mochi-deformation/ui-ux-spec.md#short-window)을 따릅니다. 이 규칙은 1단 배치(`isSideBySide()`가 거짓이고 힌지 분할이 없음)에만 적용합니다.
  - 본문 높이 `B`는 창 높이에서 Safe Area와 앱바 `56dp`를 뺀 값입니다.
  - 고정 값은 상태 줄 `48dp`, 캔버스 최소 높이 `150dp`, 패널 최소 스크롤 영역 `145dp`(위 여백 `12` + 모드 탭과 구분선 `49` + 간격 `16` + 도구 1줄 `68`)입니다. `P`는 측정한 조작 패널 높이입니다.
  - `B >= 198dp + P`: 스크롤이 없습니다. 캔버스 높이는 `B - 48dp - P`입니다.
  - `343dp <= B < 198dp + P`: 캔버스는 `150dp`로 고정합니다. 조작 패널만 `B - 198dp` 영역에서 세로로 스크롤합니다.
  - `B < 343dp`: 화면 전체를 한 열로 세로 스크롤합니다. 순서는 상태 줄, 캔버스 `150dp`, 조작 패널입니다.
  - 글자 100% 예시는 `P = 319dp`입니다. 그래서 `517dp` 이상은 스크롤이 없고 캔버스는 `B - 367dp`입니다. 짧은 창 프레임 684:729(본문 `504dp`)는 패널을 `306dp` 영역에서 스크롤합니다.
  - 구현은 순수 함수 `mochiControlsCap(B)`를 둡니다. 이 함수는 `B >= 343dp`이면 `B - 198dp`를, 아니면 `null`을 반환합니다. 화면은 캔버스 열에 `weight(1f)`, 조작 패널에 `heightIn(max = cap)`을 줍니다. 그래서 패널이 자연 높이 `P`로 측정되고 `198dp + P` 경계가 자동으로 생깁니다. `null`이면 화면 전체를 스크롤합니다.
- 각 모드 패널은 자기 높이를 씁니다(`AC-22`, 이전 D-1 같은 높이 고정은 폐기). `칠하기` 패널은 기존 도구를 모두 두고, `당기기` 패널은 `mochi_pull_hint_title` 한 줄 안내만 둡니다(Figma 2차 초안 `727:874`, `727:912`. 이전 1차 초안 `717:815`, `717:786` 대체). 그래서 `당기기`에서 캔버스가 커집니다. 글자 100% 예시에서 `당기기` 패널은 약 `121dp`입니다. `늘어나는 정도` 슬라이더(Figma 705:669·705:701)는 `AC-21`에 따라 제거했습니다.
- 패널 높이 변화는 화면이 소유한 `updateTransition(toolMode)` 하나로 `150ms` 진행합니다. Reduce Motion에서는 즉시 바뀝니다. `MochiControls`는 이 전환으로 패널을 바꾸고, `MochiCanvas`는 같은 전환의 `mochiPullReady`(현재·목표가 `Deform`이고 진행 중이 아님)를 읽습니다. 준비되지 않으면 새 당김과 접근성 당김을 받지 않고, 전환이 시작되면 진행 중 당김을 `DeformDragCancel`로 놓습니다. 그래서 당김 중 viewport가 바뀌지 않습니다.
- 상태 줄은 큰 글자에서 `48dp`보다 커질 수 있습니다. 화면은 측정한 상태 줄 높이를 `mochiControlsCap(B, statusHeight)`에 넘깁니다(기본 `48dp`).
- 방향·창 크기 변경에서 마스크, Undo/Redo, 모드, `ZoomState`를 유지합니다.

## 실패와 복구

| 상황 | 시스템 처리 | 사용자 안내 |
| --- | --- | --- |
| `decode(id, 2048)` 실패 | 캔버스를 비웁니다. 편집·당기기·접근성 액션을 비활성화합니다. 뒤로가기는 허용합니다. | `ImageLoadFailed` |
| 빈 마스크에서 `당기기` 탭 | `칠하기` 모드를 유지합니다. 엔진은 모든 잡기를 거부합니다. | `PaintAreaFirst` |
| 로드 실패 상태에서 모드 탭 | 아무것도 바꾸지 않습니다. | 없음 |
| 전체 투명 사진 | `당기기`, `얼굴 자동 선택`, 접근성 액션을 비활성화합니다. | `FullyTransparentImage` (진입 시 1회, 비활성 `당기기` 탭을 누를 때마다) |
| 부분 투명 사진 | 체커보드를 그립니다. `alpha < 0.05` 터치는 잡지 않습니다. | 없음 |
| 얼굴 0개 · 오류 · 10초 초과 | 마스크, 이력, 모드, 도구와 크기를 유지합니다. | `AutoFaceNoFace` 또는 `AutoFaceFailed` |
| 스프링 8개 상태의 접근성 당김 | `\|cur\|`가 가장 작은 스프링 자리를 씁니다. 다른 반동은 계속합니다. 포인터 잡기는 재잡기입니다. | 없음 |
| 비유한 입력 | 입력을 무시합니다. | 없음 |
| 녹화 클립 저장 실패 | `MochiClipActions.save`를 `Ready`로 되돌려 재시도를 허용합니다. | 공간 부족 `editor_error_no_space`, 권한 부족 `editor_error_permission`, 기타 `mochi_recording_save_failed` |
| 녹화 클립 공유 실패 | `MochiClipActions.sharing`을 `false`로 되돌립니다. | 공간 부족 `editor_error_no_space`, 권한 부족 `editor_error_permission`, 기타 `mochi_recording_share_failed` |

안내는 기존 비차단 Snackbar 규칙(4초, 동시 1개, 새 안내가 이전 안내를 대체, `LiveRegionMode.Polite`)을 따릅니다. 예외로 `PaintAreaFirst`는 `hasGrabbableMask`가 참이 되면(브러시, 얼굴 결과, `중앙 영역 칠하기`) 4초를 기다리지 않고 바로 닫습니다. Snackbar 위치는 [Wiki UI·UX 명세 안내 Snackbar 절](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/planning/mochi-deformation/ui-ux-spec.md#notice)을 따릅니다. 이전 초안의 하단 `92dp` 위치는 저장 버튼 기준이었으므로 쓰지 않습니다.

## 플랫폼 차이

iOS 26 이상은 기본으로 네이티브 화면 이동 호스트를 사용합니다([ADR-0009](../adr/0009-ios-native-navigation-shell.md), [ADR-0010](../adr/0010-core-navigation-module.md)). 편집 중 가장자리 스와이프는 상단 뒤로가기와 같은 동작입니다. 칠한 영역이나 활성 녹화가 있으면 시스템 확인 창을 엽니다. 화면 전체 스와이프를 차단합니다. 영상 결과가 열려 있으면 위의 플랫폼별 규칙을 따릅니다. [Wiki의 화면 이동 표](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-overview.md#ios-navigation)를 따릅니다.

| 항목 | Android | iOS |
| --- | --- | --- |
| 메쉬 그리기 | API 29+ `drawVertices`와 이동 방향 격자, API 24~28 `drawBitmapMesh`와 사진 격자(교차축 축소) | `drawVertices` + `SamplingMode.LINEAR`, 이동 방향 격자 |
| 마스크 오버레이 갱신 | `Bitmap.setPixels` dirty rect | premultiplied 버퍼 + `installPixels` |
| 미리보기 디코딩 | 기본 `decode` = `preview()` (변경 없음) | `decode` 재정의, 알파 보존 RGBA |
| Reduce Motion | `ANIMATOR_DURATION_SCALE == 0` → `MotionDurationScale` | 시스템 설정 → `MotionDurationScale` |
| 얼굴 검출 | ML Kit Android | ML Kit iOS ([ADR-0003](../adr/0003-ios-mlkit-swiftpm-import.md)) |
| MP4 저장 (`PhotoLibrary.saveVideo`) | `MediaStore.Video`, API 29+ `Movies/ICEC`와 `IS_PENDING` | `PHAssetChangeRequest.creationRequestForAssetFromVideoAtFileURL` + 백그라운드 시간 |
| MP4 공유 (`MochiClipExporter.share`) | `cacheDir/mochi-share` 사본, `androidx.core.content.FileProvider`(`${applicationId}.fileprovider`, `res/xml/mochi_share_paths.xml`), `ACTION_SEND` chooser + 읽기 권한 부여 | `tmp/mochi-export/share/ICEC-mochi-yyyyMMdd-HHmmss.mp4` 하드링크 사본(이전 사본 삭제), `UIActivityViewController` + iPad popover 소스 |

## Acceptance Criteria

- [ ] Wiki `AC-01`~`AC-17`, `AC-20`, `AC-21`을 아래 테스트 계획으로 검증한다. `AC-18`의 슬라이더는 `AC-21`로 제거했다.
- [ ] 정지 상태에서 앞 레이어가 없고 정지 픽셀이 진입 시와 같다.
- [ ] Android API 27 에뮬레이터에서 `칠하기 → 당기기 → 반동` 흐름이 크래시 없이 동작한다.
- [ ] 모찌 패키지와 `App.kt`의 모찌 진입·복귀 코드에 고정점, 비교, 사용자용 변형 초기화 또는 `Route.Result` 전환이 없다.
- [ ] 정지 이미지 저장 경로는 없으며, MP4 저장·공유는 `mochi/recording/`의 녹화 결과 오버레이에만 존재한다. `ExitDialog`는 작업·녹화 중 이탈 확인(`RequestBack`) 경로에서만 사용한다.

## 테스트 계획

| 테스트 | 위치 | 검증 내용 | AC |
| --- | --- | --- | --- |
| `BackStackTest` | `composeApp` `commonTest` | 팔레트 위 `MochiEdit` push, 중복 push 무시, pop 후 팔레트. `Result` 단계 없음 | AC-01, AC-11 |
| `MochiPhysicsEngineTest` | `feature/editor` `commonTest` | 첫 프레임 이동, 놓기 속도 유지, 보통 당김 초과량 `> 0`과 첫 정점 `30~42%`(Build 10 `48.5%`), 정착 `≤ 400ms`, 스프링 0개와 `isActive == false`. 같은 영역의 같은 점, 인접 점과 먼 점(`0.4`)의 정지 재잡기에서 같은 스프링을 잡고 원점을 유지하며 다음 프레임 `abs(Δcur) ≤ 1e-5`. 영역별 스프링: 다른 영역 잡기 중 반동 궤적 비트 단위 동일, 접근성 당김의 재시작과 잡힌 스프링 유지(`eachRegionHasItsOwnSpring`). 재라벨 시 합쳐진 영역의 드래그 스프링 유지(`aRelabelKeepsTheDraggedSpringOfAMergedRegion`). 정지 재잡기의 초기 `cur`가 `L`을 넘는 경우와 후속 이동도 검증. [자리 넘김 검증](#자리-넘김-검증). Reduce Motion 정리와 같은 프레임 원복. `clear()`. 비유한 입력과 `0` 이하·비유한 `L` 무시. 손가락별 잡기: 두 영역을 동시에 잡을 수 있습니다. 놓는 순서와 같은 영역·같은 손가락의 중복 거부를 확인합니다. `releaseAll`과 Reduce Motion에서 다른 손가락 유지를 확인합니다. 잡힌 자리의 교체를 차단합니다. 잡힌 두 영역을 재라벨할 때의 병합을 확인합니다. | AC-04, AC-05, AC-06, AC-07, AC-15, AC-20 |
| `MochiMeshDeformerTest` | 같은 위치 | 720 × 960 사진의 두 볼(기술 실험 배치). 떨어진 칠 2영역, 이은 칠 1영역, 다시 칠하면 재라벨. 한 볼만 레이어를 갖고 다른 볼은 레이어 없음(원본). 반동 중 다른 볼을 당겨도 첫 볼 메쉬가 비트 단위로 같음. 정착 후 레이어 없음. 짧은 당김 `≥ 97%`, 긴 대각선 `≥ 80%`이고 `0.3` 초과, 접힘 0, 뒤 꼬리(`A ≤ DEAD`) 정점 고정. 이은 띠의 원래 자리 내부 픽셀(알파 `≥ 0.9`)을 레이어가 모두 덮음. 사진 변 영역의 안쪽 당김에서 변 밖 정점 고정. 두 메쉬 종류의 `toOriginal` 역변환과 분할. 늘어난 끝의 정지 재잡기가 같은 영역을 잡고 `≤ 1 px`. API 24~28 사진 격자: 영역 분리, 면적 `≥ 15%`, 축 당김 `≥ 97%`, 대각선의 주축 유지와 교차축 축소 | AC-04, AC-05, AC-06, AC-07, AC-20, AC-21 |
| `MochiMaskBufferTest` | 같은 위치 | [공통 잡기 판정 검증](#공통-잡기-판정-검증). 지우개 0 도달. 무작위 마스크 편집, Undo·Redo 후 갱신한 구간과 통과 좌표가 전체 재검색과 일치 | AC-03, AC-04, AC-12, AC-14 |
| `MochiEditViewModelTest` | 같은 위치 | 진입 기본값, 빈 마스크·비녹화 즉시 `ExitToPalette`, 칠한 영역·활성 녹화 시 `exitDialog` 열기와 `ConfirmExit`·`KeepEditing`(진행 중 스트로크 취소 포함), 비활성 탭 안내, 로드 실패·전체 투명. [얼굴 검출 입력 검증](#얼굴-검출-입력-검증). Undo 상한 20, 비기록 항목, Undo 후 `canEnterDeform` 갱신. 2손가락 취소 두 경로. 손가락별 잡기와 놓기, 칠하지 않은 곳의 첫 터치가 잡기를 만들지 않음, `DeformDragCancel`과 `칠하기` 전환의 전체 정리(`eachFingerHoldsItsOwnRegionAndReleasesOnlyItself`). 접근성 두 액션과 완료 안내. 드래그 놓기만으로 안내 없음. 프레임이 `state`를 다시 방출하지 않음. 비유한 입력. 늘어난 레이어 위 잡기가 같은 영역을 잡고, 반동 중 다른 영역 잡기가 스프링을 하나 더함. 얼굴 결과로 생긴 떨어진 영역은 정지 상태 | AC-01, AC-02, AC-03, AC-08, AC-09, AC-10, AC-11, AC-12, AC-13, AC-14, AC-15, AC-20 |
| `MochiRecordedFrameTest` | `feature/editor` `commonTest` | `recordedPhotoRect`: 1x 전체 프레임, 2x 중앙 절반, 팬 이동, 빈 `fit` 폴백 | AC-23 (결정 3) |
| `MochiClipActionsTest` | `feature/editor` `commonTest` | 클립별 `Ready`→`Saving`→`Saved` 전이와 중복 저장 방지, `SaveException.NoSpace`·`NoPermission`·기타 오류 매핑과 재시도, 공유 중복 방지·실패 안내·`dismiss` | AC-23 (결정 2, 4) |
| `PhotoPreviewLayoutTest` | `feature/editor` `commonTest` | `390dp` 중앙 정렬(`31dp`), `320dp` 스크롤(`64dp` 노출), `64dp` 원형 컨테이너가 `104dp` 항목 안쪽에 맞춤 | AC-19 (결정 7) |
| `MochiClipExportAndroidTest` | `platform/media` `androidHostTest` | 파일명 형식(`ICEC-mochi-yyyyMMdd-HHmmss.mp4`), API 29+ `Movies/ICEC`·`IS_PENDING`, API 24~28 분기, `SaveException` 매핑, `prepareSaveCopy` `cacheDir/mochi-save` 하드링크·복사 폴백, `cacheDir/mochi-share` 사본 격리와 이전 사본 삭제, `ACTION_SEND` chooser 플래그, `FileProvider` authority | AC-23 (결정 2, 4) |
| `MochiLayoutTest`, `AdaptiveTest`, `ZoomTest` | `feature/editor`, `core/designsystem` | 순수 함수 `mochiControlsCap(B)`: `600dp → 402dp`, `517dp → 319dp`, `504dp → 306dp`, `343dp → 145dp`, `342dp → null`. `P = 319dp`에서 캔버스 높이 `B - 48dp - min(P, cap)`이 `600dp → 233dp`, `517dp → 150dp`, `504dp → 150dp`. 힌지 분할, 줌 경계 | AC-08, AC-16 |
| `MeshCanvasTest` | `platform/media` `iosTest` | 단위 메쉬가 원본 픽셀과 같음. 선형 샘플링. 반투명 오버레이 premultiplied. dirty rect 갱신 | AC-05 |
| `MochiRestPixelTest` (정지 픽셀 비교) | `feature/editor` `iosTest` | 같은 사진을 잡기 전과 정착 후 오프스크린으로 그린 픽셀이 바이트 단위로 같음. 당긴 동안은 앞 레이어가 픽셀을 바꿈 | AC-05, AC-21 |
| `IosPhotoDecodeTest` | `platform/media` `iosTest` | 부분 알파 보존, 불투명 표시, 방향 보정 후 알파 유지, `requestsFullSize` | AC-12 |
| `testMochiEditFlow` | `iosAppUITests` | 팔레트 `Mochi` → 빈 마스크 캔버스 설명 → 비활성 `Pull` 탭 안내 → 얼굴 자동 선택 → `Pull` 전환 → 드래그·놓기 → 같은 점 재잡기 → 핀치 → `Back` 후 `ExitDialog` `Leave` → 팔레트 | AC-01, AC-02, AC-06, AC-08, AC-10, AC-11 |
| `testMochiRecordingKeepsZoom` | `iosAppUITests` | 격자 사진을 보관함 최신 항목으로 두고 녹화 시작 → 1배 프레임 → 핀치 줌 → 확대 프레임 → 종료 후 결과 화면(`Recording complete`, `Save`, `Share`) 확인. 가장자리 스와이프 뒤에도 결과 화면 유지(UX-059). 임시 클립을 `tmp/mochi-recordings`에 남겨 프레임 검사에 사용 | AC-23 (결정 1~4), UX-059의 iOS 가장자리 스와이프 |
| `MochiResultBackTest` | `feature/editor` `commonTest` | 시스템 뒤로가기의 저장 전 삭제 확인, 확인 창 취소, 저장 후 바로 닫기, 저장 중 차단. 하단 버튼은 이 분기를 거치지 않음 | UX-059의 Android 분기 |
| Android API 27 에뮬레이터 수동 확인 | 로컬 | 칠하기 오버레이 표시, 당기기·반동, 크래시 0건, 경계 줄 | AC-17 (`NOT VERIFIED`) |
| 기기 프레임 측정 | 로컬 | 60/120Hz `p95` 프레임 시간, 유휴 `0fps`, 실제 표시 정점의 반동 시각과 재잡기·자리 넘김 이동량. 검출 중 줌·팬과 TalkBack/VoiceOver 당김도 확인 | AC-05, AC-06, AC-08, AC-10, AC-14, AC-17 (`NOT VERIFIED`) |

### 얼굴 검출 입력 검증

- 제어 가능한 Fake `FaceDetector`를 응답 대기 상태로 둡니다. 기존에 칠한 영역이 있으면 로딩 중 `당기기`로 전환합니다. 그 영역에서 포인터 드래그와 놓기를 실행합니다. 같은 상태에서 접근성 당김을 실행합니다. 두 입력은 마스크와 이력을 바꾸지 않습니다.
- 로딩 중 탭, 도구, 크기와 캔버스의 줌·팬이 동작하는지 확인합니다. `칠하기`로 돌아와도 검출은 이어집니다. 스트로크, 중앙 영역 칠하기, 지우기, Undo·Redo, 중복 검출 요청은 모두 무시되는지 확인합니다. 빈 마스크에서는 탭 안내를 확인합니다.
- 활성 드래그 중 성공 결과를 전달합니다. 기존 마스크에 추가하고 Undo를 한 번만 기록하는지 확인합니다. 모드, 활성 드래그의 상태와 포인터 기준은 유지합니다. 새 영역은 다음 `refresh()` 이후 새 잡기에 사용할 수 있어야 합니다. 반동 중 결과와 이미 칠한 얼굴의 재검출도 확인합니다.
- 0개, 오류, 시간 초과에서 기존 상태가 유지되고 해당 안내가 한 번만 나오는지 확인합니다. 백그라운드 완료는 복귀 시 한 번만 반영합니다. 화면 이탈 뒤에는 결과를 반영하지 않습니다.

### 공통 잡기 판정 검증

- `4 × 2` 미리보기와 같은 크기 블러 마스크를 사용합니다. 두 행의 실제 알파는 각각 `[0, 255, 0, 0]`입니다. 블러 마스크는 각각 `[255, 0, 0, 0]`입니다. 두 맵의 같은 인덱스는 모두 실패합니다. `(0.3125, 0.5)`에서는 알파가 `255`, 블러가 `63.75/255 = 0.25`입니다.
- 이 데이터로 탭 활성과 해당 점의 포인터 잡기를 확인합니다. 사진 중앙은 투명하므로 접근성은 보관한 좌표를 씁니다. 그 좌표에 공통 판정을 다시 적용합니다. `u = 0.125`는 투명하고, `u = 0.375`는 마스크가 0이므로 두 잡기 모두 실패해야 합니다.
- `2048 × 8` 미리보기에서 첫 열에만 알파 `13`을 둡니다. 해당 열에 블러 가중치 `1`을 둡니다. `512 × 2` 축소 알파 맵의 중심 표본에서 빠진 이 열을 찾는지 확인합니다. 알파를 `12`로 바꾸면 실패해야 합니다.
- 블러 샘플을 모두 `12`로 바꾸면 잡을 수 없어야 합니다. 알파 경계 바로 안쪽과 경계 위도 확인합니다. 경계에서 바뀌는 알파가 인접 픽셀의 후보를 통과시키지 않아야 합니다.

### 자리 넘김 검증

- **주입 테스트** (`MochiPhysicsEngineTest`). 8개 영역에 놓기 상태 스프링을 채웁니다. 첫 스프링의 `cur = (0.01, 0)`, `vel = (0, 0)`입니다. 둘째는 `cur = (0.001, 0)`, `vel = (1, 0)`입니다. 나머지 여섯 개는 `cur = (0.02, 0)`, `vel = (0, 0)`입니다. 아홉째 영역의 접근성 당김은 `|cur|`가 가장 작은 둘째 스프링을 교체해야 합니다. 상한과 나머지 스프링 보존, 같은 `|cur|` 후보, 상한 도달 뒤 같은 영역 재잡기, 활성 드래그가 있는 접근성 당김도 검사합니다.
- 영역별 레이어에서는 교체된 영역의 레이어가 그 프레임에 사라집니다. 화면 이동량은 그 영역의 표시 변위(`|cur|`)이고 다른 영역은 움직이지 않습니다. 빌드 9 전체 이동 메쉬의 정점 측정(`1x` `8.10px`, 포인터 재현 `0px`)은 이 문서의 git 기록에 있습니다.
- 정지 재잡기 시험은 놓기 상태 스프링 1개로 실행합니다. `cur`가 0이 아닌 프레임에서 늘어난 끝을 잡고 다음 프레임의 최대 정점 이동을 구합니다(`aStillRegrabOfTheTipHoldsTheRegionAndDoesNotJump`). 엔진 시험은 같은 영역의 먼 지점(`0.4`)도 잡습니다. 이 시험에 Wiki AC-06의 `≤ 1 screen px` QA 제안값을 적용합니다.

### 공통 확인

- `AC-11`은 다음 두 검색 결과가 모두 비어 있는지 확인합니다.
  1. `rg -n "Pinned|Compare|ResetDeform|hasUnsavedChanges|Route\.Result" feature/editor/src/commonMain/kotlin/com/studioham/icec/feature/editor/mochi`
  2. `rg -n "Save|Share" -g '!**/recording/**' feature/editor/src/commonMain/kotlin/com/studioham/icec/feature/editor/mochi`
  - `ExitDialog`는 2026-12-02 결정 6으로 허용합니다(`MochiEditScreen.kt`의 이탈 확인 경로만 사용). MP4 저장과 공유는 `mochi/recording/`에만 둡니다. `App.kt`에서는 모찌의 진입·복귀 경로에 `onSaved`와 `Route.Result`가 없는지 검사합니다.
- XCUITest는 `UIAccessibilityCustomAction`을 실행할 공개 API가 없습니다. 접근성 액션은 ViewModel 테스트와 수동 VoiceOver로 확인합니다.

## NOT VERIFIED

- 반동 스프링 `7.5Hz`, `ζ 0.28`의 실제 손맛과 60/120Hz 시각. 기기에서 `f = 7~8Hz`, `ζ = 0.25~0.30`으로 튜닝합니다.
- 여러 손가락 잡기의 기기 동작. 잡기 흐름의 핀치 차단, 손가락별 놓기 순서와 iOS·Android의 포인터 취소를 기기에서 확인합니다. Compose 제스처 연결은 단위 테스트가 없습니다.
- Android API 27의 칠하기 오버레이(`MaskOverlaySurface.android.kt` `setPixels` + `drawImageRect` + 둥근 모서리 클립) 안정성과 화질. 메쉬 오버레이 경로는 제거했지만 에뮬레이터나 기기 확인이 필요합니다. 2026-12-01 구현 확인에서 API 27 AVD를 시작하지 못했습니다. Android Emulator 37.1.11은 이 이미지의 데이터 파티션을 6 GB로 정하고 `7,372.8 MB` 여유 공간을 요구합니다. 여유 공간은 `5.5 GB`였습니다. 2 GB 설정도 6 GB로 되돌아갑니다. 칠하기·당기기·반동, 크래시 0건과 경계 줄은 확인하지 못했습니다.
- Android API 24~28 `drawBitmapMesh`의 경계 줄과 색 오차. 사진 격자 fallback(4.4절)의 대각선 교차축 축소, 축 전환, 작은 영역의 거친 늘어남과 `saveLayer` 안 `SrcIn` 합성.
- 60Hz `≥ 55fps`, 120Hz `≥ 90fps`, 유휴 `0fps`.
- 같은 점, 인접 점 또는 먼 점의 정지 재잡기에서 정점의 추가 이동 `≤ 1 screen px` 여부를 화면에서 확인합니다.
- 앞 레이어(2026-12-02, `AC-20`·`AC-21`)의 실제 이동 거리와 손맛, `PULL_LIMIT = 0.9`, `DEAD = 1.5`. 연결된 큰 영역은 잡은 반대편 끝도 함께 늘어납니다(한 영역 규칙). iOS와 Android API 29+의 `drawVertices` 레이어, `saveLayer` 비용, 영역 알파 비트맵 메모리(움직인 영역당 마스크 크기 ARGB)를 기기에서 확인합니다. 좁은·넓은 마스크, 역변환 잡기, KO/EN 화면, Figma 산출물 대조는 하지 않았습니다.
- 같은 손가락 `0.15` 당김의 정착 약 `400ms`(4.4절, `ζ = 0.28`)의 기기 측정.
- iOS Reduce Motion의 앱 실행 중 실시간 반영. TalkBack/VoiceOver, `48dp`, 글꼴 200%, 대비.
- `r` 값(초안 슬라이더 중간값)과 `L`. 기기 실측으로 정합니다.
- 자리 넘김이 발생하는 입력에서 실제 표시 프레임 사이의 최대 정점 이동, 시인성, 60/120Hz 기기에서의 빈도를 확인합니다. 확대 배율, 사진 크기, 잡기 간격, 교체 전 스프링 수와 놓기 속도를 함께 기록합니다.
- 부분 투명 고해상도 사진의 잡기 검색 비용과 로딩 중 얼굴 결과 반영 비용을 Android·iOS 기기에서 확인합니다. 검출 중 줌·팬과 TalkBack/VoiceOver 당김도 확인합니다.
- 칠하기 오버레이 알파 `45%`의 시인성(디자인 D-3, 알려진 문제로 기기에서 확인).
- 드래그나 반동 중 얼굴 결과가 도착하면 다음 `refresh()`가 영역을 다시 라벨합니다(4.2절, 4.6절). 떨어진 얼굴은 정지한 새 영역입니다. 움직이는 영역에 닿은 얼굴은 그 영역에 합쳐져 한 프레임에 현재 변위까지 움직입니다. `MochiEditViewModelTest.faceDetectionBlocksOnlyMaskEdits`는 드래그 중 결과에서 모드, Undo 1단계, 새 영역 잡기를 확인합니다. 결과 전후로 드래그 스프링과 반동 중인 스프링의 원점, `cur`, `vel`이 같은지도 확인합니다. `MochiEditViewModelTest.aFaceResultDuringTheReboundKeepsTheSpringsAndAddsOneStep`은 반동 중 결과를 확인합니다. 스프링 수, `cur`, `vel`이 그대로이고 떨어진 얼굴은 레이어가 없으며 Undo는 1단계입니다. 두 테스트는 이 한 프레임 이동의 화면 시인성을 재지 않습니다. 기기 프레임 측정에서 이동량과 시인성을 확인합니다.
- Build 12 실기기 확인(`NOT VERIFIED`). 녹화 중 핀치 줌·팬 출력과 60fps 프레임 시간을 확인합니다. iOS Photos 저장과 백그라운드 완료를 확인합니다. iOS·iPad `UIActivityViewController` 공유 시트를 확인합니다. Android `MediaStore.Video`(`Movies/ICEC`) 저장과 `FileProvider` 공유 시트를 확인합니다. 작업·녹화 중 `ExitDialog` 동작을 확인합니다. `PhotoPreview`의 `64dp` 원형 컨테이너를 확인합니다.

## 부록 A. 이전 초안 재사용 계획 (`mochi-kmp@96064a3`)

구현 PR이 병합되면 이 부록을 삭제합니다. 경로 접두사는 `feature/editor/src/commonMain/kotlin/com/studioham/icec/feature/editor/mochi/`(`mochi/`)와 `platform/media/src/`(`media/`)입니다. 아래 표는 2026-12-01 초기 이식 계획 이력이며, 이후 Build 12 추가분(`ExitDialog`, `mochi/recording/MochiClipActions.kt`, `PhotoLibrary.saveVideo`, `MochiClipExporter`, `PhotoPreview` `64dp` 원형 컨테이너)은 본문과 [ADR-0008](../adr/0008-mochi-clip-save-and-share.md)에 반영했습니다.

| 구분 | 파일 | 처리 |
| --- | --- | --- |
| 변경 | `PhotoPreviewScreen.kt` | 3버튼 팔레트를 하단 `LazyRow`로 교체(`AC-19`, build 10). Build 12 결정 7에 따라 각 도구는 `64dp` 원형 컨테이너(`#2C2C2C` 채움, `1.2dp` `#737373` 테두리, 흰색 `24dp` 아이콘 `ic_tool_edit`, `ic_mosaic`, `ic_tool_mochi`) 아래에 라벨을 둠. `palette_background.xml`은 쓰지 않음 |
| 그대로 | `ic_mochi_{brush,eraser,clear_area,face,undo,redo}.xml` | 칠하기 도구와 기록 아이콘 |
| 변경 | `mochi/MochiAlphaMap.kt` | 투명 여부의 행 단위 스캔 재사용. 축소 알파 맵을 4.2절 실제 미리보기 픽셀 비트로 교체 |
| 그대로 | `media/commonMain/.../graphics/MeshCanvas.kt`(미커밋 주석 수정 포함), `MeshCanvas.ios.kt` | 메쉬 그리기 계약, iOS 선형 셰이더 |
| 그대로 | `media/*/graphics/MaskOverlaySurface{,.android,.ios}.kt`, `platform/media/build.gradle.kts`의 `-Xexpect-actual-classes` | 오버레이 버퍼 |
| 그대로 | `AdaptiveTest.kt` 추가분, `MeshCanvasTest.kt`, `IosPhotoDecodeTest.kt` | 테스트 |
| 변경 | `media/androidMain/.../graphics/MeshCanvas.android.kt` | 미커밋 API 27 수정 적용 (`SDK_INT < Q`이면 항상 `drawBitmapMesh`) |
| 변경 | `media/commonMain/.../PhotoLibrary.kt` | 초기 이식: `decode`만 추가(기본 구현 `preview() ?: error`). Build 12에서 `saveVideo(path)` 추가 |
| 변경 | `media/iosMain/.../IosPhotoLibrary.kt` | 초기 이식: `decode`, `requestsFullSize`, `toAlphaPreservingImageBitmap`, `private` 크기 조회만 이식. Build 12에서 `saveVideo`와 공용 `createAsset` 추가 |
| 변경 | `mochi/MochiPhysicsEngine.kt` | 4.3절. 상수화, `MAX_SPRINGS = 8`과 최소 `\|cur\|` 자리 넘김, 놓기 목표 0, 재잡기 붙잡기, `clear()`, `pulse()`. `MochiParams`, `pins()`, `restore()`, 백업 필드, 미이동 탭 취소 제거 |
| 변경 | `mochi/MochiMeshDeformer.kt` | 마스크 필수(전체 변형 분기 제거), 스프링 배열 이름과 크기, `snapshot()`·`shownMask` 제거 |
| 변경 | `mochi/MochiMaskBuffer.kt` | `hasCustomMask` → `hasRawMask`, 4.2절 구간 검색에 블러 갱신 범위 전달, `copyWeights()` 제거 |
| 변경 | `mochi/MochiSimulationState.kt` | `maskRenderer` 제거, `showsOriginal` 인자 제거, 잡기 마스크 필수, `accessibilityPoint()`(당김 기준점), `clearActiveDeformImmediate()`. 칠하기 기준점은 `MochiAlphaMap.paintCenter`(알파 스캔 결과) |
| 변경 | `mochi/MochiRenderer.kt` | `renderMochiOffscreen` 제거, 미커밋 주석 수정 적용 |
| 변경 | `mochi/MochiContract.kt` | 2절 계약. `MeshSpec` 유지. `MochiParams`, `PinnedDeformPoint`, `MochiSaveSnapshot`, `SaveResolutionPolicy` 제거. Build 12에서 `exitDialog`, `RequestBack(recordingActive)`, `ConfirmExit`, `KeepEditing` 추가 |
| 변경 | `mochi/MochiEditViewModel.kt` | 2절 Intent 표. 초기 이식에서 정지 저장, 파라미터, 비교, 초기화, 이탈 Dialog, `addCenterDeform` 제거. Build 12에서 `ExitDialog` 상태·Intent 복구 |
| 변경 | `mochi/MochiEditScreen.kt`, `MochiControls.kt`, `MochiCanvas.kt` | 초기 이식에서 정지 저장·비교·초기화·Dialog·슬라이더 UI 제거, 탭 클릭 규칙, 오버레이 `drawImageRect`, 새 시맨틱 적용. Build 12에서 `ExitDialog`와 녹화 결과 오버레이(`MochiRecordingResult`)·`recordedPhotoRect` 연결 |
| 변경 | `values/strings.xml`, `values-ko/strings.xml` | 제거 키와 새 키(구현 순서 4단계). Build 12에서 `mochi_exit_body`와 `mochi_recording_strings.xml` 추가 |
| 변경 | `App.kt`, `BackStackTest.kt` | `Route.MochiEdit` 진입. `onSaved`·`onOpenAppSettings`·`Result` 단계 제거. Build 12에서 `App.kt`의 모찌 주석을 영상 저장·공유 허용으로 갱신(라우트 변경 없음) |
| 변경 | 모찌 공통 테스트 5종, `IcecFlowUITests.swift` | 초기 이식에서 고정점·정지 저장 케이스 제거, 새 계약 케이스 추가. Build 12에서 `ExitDialog` 검증(`testMochiEditFlow`)과 `testMochiRecordingKeepsZoom` 추가 |
| 이식 안 함 | `ic_mochi_compare.xml`, `ic_mochi_reset.xml` | 비교·초기화 제거 |
| 이식 안 함 | `SaveResolutionPolicyTest.kt`, `MochiRenderSaveTest.kt`, `MochiViewModelSaveTest.kt`, `DecodeSizeTest.kt` 추가분 | 정지 이미지 저장 경로 제거(초기 이식 이력) |
| 이식 안 함 | `AndroidPhotoLibrary.kt` 정지 저장 초안 변경(`saveResolutionCap`, `dimensions`, `decode` 재정의, `deviceSaveCap`, `uprightSize`) | 초기 이식에서 필요 없어 미이식. Build 12에서 영상 저장용 `saveVideo(path)`만 별도 추가 |
| 이식 안 함 | `PhotoLibrary`의 `SaveResolutionCap`, `saveResolutionCap`, `dimensions`, `keepAlive`. `IosPhotoLibrary`의 같은 항목과 정지 `save()` 리팩터링 | 정지 이미지 저장 경로 제거(초기 이식 이력) |
| 이식 안 함 | 초안 `docs/specs/mochi-deformation.md`, `docs/adr/0006-mochi-deformation-architecture.md`, 초안 문서 수정 | 이 명세와 [ADR-0006](../adr/0006-mochi-elastic-architecture.md)으로 대체 |

## 부록 B. 구현 순서

> 2026-12-02 구현 당시의 순서입니다. 당시 `feat/mochi-elastic`에서 각 단계 후 `./gradlew spotlessApply spotlessCheck`를 실행하도록 계획했습니다. 현재 계약은 위 본문을 따릅니다.

1. **`platform/media`**: 빌드 플래그, `MeshCanvas`(API 27 수정 포함), `MaskOverlaySurface`, `PhotoLibrary.decode` 기본 구현, iOS `decode` 재정의를 넣습니다. `MeshCanvasTest`, `IosPhotoDecodeTest`를 넣습니다. `./gradlew :platform:media:allTests`로 확인합니다.
2. **공통 엔진**: `MochiContract.kt`의 `MeshSpec`, `MochiAlphaMap`, `MochiMaskBuffer`, `MochiPhysicsEngine`, `MochiMeshDeformer`, `MochiRenderer`, `MochiSimulationState`를 4절에 맞춰 넣습니다. 엔진·메쉬·마스크 테스트를 넣습니다. `./gradlew :feature:editor:allTests`로 확인합니다.
3. **ViewModel**: 2절 계약과 `MochiEditViewModel`을 넣습니다. `MochiEditViewModelTest`를 넣습니다.
4. **UI와 리소스**: `MochiCanvas`, `MochiControls`, `MochiEditScreen`, `@Preview`, 팔레트, 아이콘을 넣습니다.
   - 문자열은 ko/en을 함께 넣습니다. 새 키는 탭 라벨(`칠하기`/`당기기`), 탭 상태 `사용 안 함`/`Disabled`, 영역 라벨 2개, `PaintAreaFirst`, 접근성 액션 2개, 당김 안내 2개(`ElasticPullDone`, `ElasticPullDoneReduced`), `mochi_pull_hint_title`, `mochi_pull_hint_body`, 캔버스 설명 형식입니다.
   - 각 모드 패널은 자기 높이를 씁니다(`AC-22`). `당기기` 패널은 `mochi_pull_hint_title` 한 줄 안내만 둡니다(10절). `mochi_stretch_amount` 슬라이더는 2026-12-02 `AC-21`로 제거했습니다.
   - 첫 안내 칩(D-2)과 브러시 커서(D-6)는 보류합니다. 이 단계에서 만들지 않습니다.
   - 짧은 창 배치는 10절의 `mochiControlsCap(B)` 규칙을 씁니다. 그 밖의 배치 수치는 Wiki UI·UX 명세와 Figma `674:2` 확정 값을 씁니다.
   - `MochiLayoutTest`, `AdaptiveTest`를 갱신합니다.
5. **`composeApp`**: `Route.MochiEdit`와 진입을 넣고 `BackStackTest`를 갱신합니다.
6. **iOS UI 테스트**: `testMochiEditFlow`를 테스트 계획대로 갱신합니다.
7. **전체 검증**: `./gradlew spotlessApply spotlessCheck`, `./gradlew assembleDebug`, `./gradlew test allTests`, iOS 프레임워크 링크와 `xcodebuild` 빌드, `IcecFlowUITests`를 실행합니다. `AC-11` 검색을 실행합니다.
8. **기기 확인**: Android API 27 에뮬레이터(가능하면 API 24도)에서 칠하기와 당기기를 확인합니다. 60/120Hz 기기에서 반동 시각을 재고 스프링 값을 튜닝합니다. 결과로 이 명세의 수치와 `NOT VERIFIED` 목록을 갱신합니다.
