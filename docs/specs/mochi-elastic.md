# 모찌 탄성 복원

> 상태: Draft
> SSOT: Git Repository
> 관련 요구사항: [Wiki 기능 명세](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/docs/mochi-elastic/planning/mochi-deformation/feature-spec.md) · [Wiki UI·UX 명세](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/docs/mochi-elastic/planning/mochi-deformation/ui-ux-spec.md) · Figma `674:2`
> 요구사항 상태: Wiki 문서는 브랜치 `docs/mochi-elastic`에 있습니다. 기능 명세는 Gate 2를 통과했습니다. Figma 시안은 검토 중입니다.
> 관련 결정: 사용자 확정 규칙 6개(2026-12-01) · `Q1`~`Q5`(사용자 승인 대기) · [UX-003](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-decisions.md#ux-003), [UX-005](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-decisions.md#ux-005), [UX-006](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-decisions.md#ux-006), [UX-032](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-decisions.md#ux-032), [UX-034](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-decisions.md#ux-034), [UX-040](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-decisions.md#ux-040), [ADR-0006](../adr/0006-mochi-elastic-architecture.md)
> 최종 검토일: 2026-12-01

## 목적

사용자는 사진에서 움직일 영역을 먼저 칠합니다. 사용자는 칠한 영역만 손가락으로 당깁니다. 손가락을 놓으면 칠한 영역이 짧게 튕긴 뒤 원본으로 돌아갑니다. 이 명세는 이 앱 내 놀이의 공통 엔진, 렌더링, 상태 계약과 검증 방법을 정의합니다.

제품 규칙과 UX는 Wiki 기능 명세가 SSOT입니다. 이 문서는 그 규칙을 구현 계약으로 옮깁니다. 이 문서에서 `AC-01`~`AC-17`은 Wiki 기능 명세 8절의 AC ID입니다.

## 범위

### 포함

- `PhotoPreview` 팔레트의 세 번째 도구 `모찌`와 `Route.MochiEdit(photoId)`
- 빈 마스크 `칠하기` 모드 진입. 브러시, 지우개, 브러시 크기, `영역 지우기`, 온디맨드 `얼굴 자동 선택`
- 마스크 전용 Undo/Redo (20단계)
- `당기기` 모드의 칠한 영역 단일 드래그, 놓기 반동, 정확한 원본 복귀, 정지 중과 반동 중 재잡기
- 2손가락 줌·팬, 생명주기 정리, Reduce Motion, 접근성 대체 액션, 적응형 배치

### 제외

- 저장, 녹화, GIF, 동영상, 공유, 내보내기. `Route.Result`로 이동하지 않습니다.
- 고정점, `변형 유지`, `원본 비교`, `변형 초기화`, `이탈 확인 Dialog`
- 효과 슬라이더(`Q3` 보류). 물리 값은 아래 고정 상수를 사용합니다.

이전 초안 [PR #66](https://github.com/Studio-Ham/ICEC-KMP/pull/66)의 `docs/specs/mochi-deformation.md`는 이 명세로 대체합니다. 그 초안은 이 브랜치에 병합하지 않습니다.

## 계약

### 1. 화면과 back stack

- `feature/editor`의 `com.studioham.icec.feature.editor.mochi` 패키지가 `MochiEditScreen`과 `MochiEditViewModel`을 제공합니다([ADR-0006](../adr/0006-mochi-elastic-architecture.md)).
- 팔레트의 `모찌`는 팔레트 위에 `Route.MochiEdit(photoId)`를 `push`합니다.
- 상단 뒤로가기와 시스템 뒤로가기는 Dialog 없이 `MochiEdit`를 `pop`합니다. 사용자는 팔레트로 돌아갑니다.
- `MochiEditScreen(viewModel, onExit, modifier)`는 저장·설정 콜백을 받지 않습니다.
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
| `Δ7` (c) | 얼굴 검출 중에는 마스크 변경 Intent와 중복 검출 요청을 무시합니다. 그동안 `canUndoMask`와 `canRedoMask`는 `false`입니다. 탭, 도구, 크기, 줌·팬과 기존 칠한 영역의 당기기는 일반 조건대로 동작합니다(4.6절). | 검출과 마스크 편집의 순서를 보장합니다. [Wiki 입력 규칙](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/docs/mochi-elastic/planning/mochi-deformation/ui-ux-spec.md#face-loading)과 [Figma 676:108](https://www.figma.com/design/K8uqTjJDkBnC1lNxfuICv0/ICEC-MVP?node-id=676-108)을 따릅니다. |
| `Δ8` (e) | 잡기 가능 여부와 접근성 기준점 선택은 같은 검색 결과를 씁니다(4.2절, 4.7절). 마스크를 갱신할 때 영향받은 구간만 다시 검색합니다. | 화면 상태를 계산하거나 액션을 실행할 때 미리보기 픽셀을 다시 읽지 않습니다. |
| `Δ9` (f) | 살아 있는 스프링을 최대 `8`개 유지합니다. 가득 차면 표시 변위 `\|cur\|`가 가장 작은 놓기 상태 스프링의 자리를 씁니다(4.3절). 스프링 수를 이유로 유효한 잡기를 거부하지 않습니다. | 정점마다 평가하는 스프링 수를 제한합니다. 자리 넘김 때의 메쉬 이동은 테스트와 기기에서 측정합니다. |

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
| `DeformDragEnd`, `DeformDragCancel` | 둘 다 놓기입니다. 검출 상태와 무관하게 4.3절의 놓기 규칙을 적용합니다. |
| `RequestBack` | 즉시 `ExitToPalette`를 보냅니다. |
| `OnBackground` | 미확정 스트로크를 되돌리고 `clearActiveDeformImmediate()`를 실행합니다. 얼굴 검출은 계속합니다. |
| `OnForeground` | 화면 상태를 그대로 유지합니다. 보관한 얼굴 검출 결과를 반영합니다. |
| `UpdateReduceMotion(enabled)` | 엔진과 상태에 반영합니다. |
| `AccessibilityPaintCenterMask` | 4.7절을 따릅니다. |
| `AccessibilityTriggerElasticPull` | `canAccessibilityElasticPull`일 때 실행합니다. 얼굴 검출 중에도 4.7절을 따릅니다. |

Intent 차단 규칙은 다음과 같습니다(`Δ7`).

- 사진을 로드하지 않았거나 로드에 실패하면 편집 Intent와 `SelectToolMode`를 무시합니다. 모드 탭은 반응하지 않고 안내도 없습니다.
- `autoMaskLoading == true`이면 `MaskStroke*`, `ClearMaskAll`, `UndoMask`, `RedoMask`, `AccessibilityPaintCenterMask`, `RunAutoFaceMask`를 무시합니다.
- 모드 탭, 도구, 브러시 크기, 2손가락 줌·팬과 확대 1배 초기화에는 평소 규칙을 적용합니다. 기존 마스크로 당길 수 있으면 `DeformDrag*`와 `AccessibilityTriggerElasticPull`도 실행합니다. 검출 결과 반영은 4.6절을 따릅니다.
- `RequestBack`, 생명주기 Intent와 `UpdateReduceMotion`은 항상 처리합니다.

### 3. 고주사율 상태 분리

- `MochiUiState`는 저주기 상태만 가집니다. 프레임마다 다시 방출하지 않습니다.
- `MochiSimulationState`가 60/120fps 버퍼를 가집니다. 버퍼는 물리 엔진, 메쉬, 마스크, `deformedPixels`, `frameTick`입니다.
- 화면은 draw phase에서 `frameTick`을 읽습니다. 그래서 프레임마다 다시 그리지만 recomposition은 하지 않습니다.
- `withFrameNanos` 루프는 `runsFrameLoop = isPhysicsActive && isForeground`일 때만 실행합니다.

### 4. 공통 엔진 (`commonMain`)

#### 4.1 좌표계와 고정 상수

물리 좌표는 사진 짧은 변을 `1.0`으로 둡니다. 아래 값은 효과 슬라이더 보류(`Q3`)에 따라 고정합니다. `NOT VERIFIED` 표시는 기기 실측 전 제안값입니다.

| 상수 | 값 | 근거 |
| --- | --- | --- |
| 마스크 긴 변 `MAP_MAX_SIDE` | `512px` | 초안 재사용 |
| 잡기·활성 임계값 `MIN_WEIGHT` | 정규화 값 `0.05` | 정수 알파의 최소 통과 값은 `13`입니다. 보간한 마스크는 `0.05`와 직접 비교합니다. |
| 메쉬 | 짧은 변 `40`칸, 긴 변 최대 `60`칸 (정점 최대 `2,501`) | 초안 재사용 |
| 테두리 페이드 | 짧은 변의 `2%` | 초안 재사용 |
| 안티폴드 | 모든 삼각형이 원본 면적의 `15%` 이상, 축소 시도 최대 `8`회 | 초안 재사용 |
| 영향 반경 `r` | `0.20` (변위에 따라 최대 `+30%`) | 초안 슬라이더 중간값, `NOT VERIFIED` |
| 드래그 목표의 소프트 상한 `L` | `0.085` | 초안 슬라이더 중간값(`r × lerp(0.20, 0.65, 0.5)`). 기기 실측으로 정합니다(`NOT VERIFIED`). |
| 볼록함 `bulge` | `0.085` | 초안 슬라이더 중간값, `NOT VERIFIED` |
| 드래그 추적 스프링 | `ω = 60 rad/s`, `ζ = 0.90` | 초안 재사용 |
| 반동 스프링 | `f = 7.5Hz` (`ω = 47.1 rad/s`), `ζ = 0.22` | 새 값, `NOT VERIFIED` |
| 적분 | 반암시적 오일러, `FIXED_DT = 1/240s`, 프레임 간격 상한 `1/30s`, 첫 프레임 `1/60s` | 초안 재사용 |
| 잡기 진입 보간 | `55ms` | 초안 재사용 |
| 정착 임계값 | `|cur| < 0.0008` 그리고 `|vel| < 0.015/s` | 초안 재사용 |
| 동시 스프링 상한 `MAX_SPRINGS` | `8` (상한에서는 `\|cur\|`가 가장 작은 스프링 자리를 씀) | 초안 `MAX_PIN_POINTS` 값 재사용 |
| 재잡기 거리 | `0.5 × r = 0.10` | 초안 재사용 |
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

#### 4.2 마스크와 잡기 판정

- `MochiMaskBuffer`는 `rawMask`(`ByteArray`, `0..255`)와 `blurredMask`(분리형 박스 블러)를 가집니다.
- `hasRawMask`는 `nonZeroPixels > 0`입니다. 이전 이름 `hasCustomMask`를 바꿉니다.

**공통 좌표 판정**

유한한 원본 `Float` UV가 양축 `[0, 1]` 안에 있어야 합니다. 같은 UV에서 실제 미리보기 알파와 쌍선형 블러 마스크가 각각 `0.05` 이상이면 잡을 수 있습니다.

- 미리보기 크기가 `W × H`이면 알파는 `floor(u × W), floor(v × H)`의 실제 픽셀 값입니다. `u == 1` 또는 `v == 1`은 해당 축의 마지막 픽셀에 속합니다. 디코딩 후 행 단위로 읽고 알파 바이트가 `13` 이상인지 비트로 저장합니다. 알파 채널이 없으면 전체를 불투명으로 처리합니다.
- 마스크 크기가 `Mw × Mh`이면 샘플 중심은 `((x + 0.5)/Mw, (y + 0.5)/Mh)`입니다. 원본 UV를 `(u × Mw - 0.5, v × Mh - 0.5)`로 바꿉니다. 샘플 범위로 제한한 뒤 이웃 바이트를 쌍선형 보간합니다. 원본 UV의 픽셀 인덱스 계산과 보간에는 `Double`을 씁니다.
- 초안의 축소 알파 맵은 마스크 샘플 중심 아래의 실제 픽셀만 읽습니다. 두 맵의 같은 인덱스를 비교하면 샘플 사이에 있는 후보와 축소에서 빠진 불투명 픽셀을 놓칩니다. 알파 조회와 잡기 검색에는 실제 미리보기 비트를 씁니다.
- 포인터는 뷰의 줌·팬을 역변환합니다. 사진 바깥이면 거부합니다. 사진 안이면 `toOriginal(u, v)`로 메쉬를 역변환합니다. 그 원본 UV에서 공통 판정을 실행합니다. `toolMode == Deform`, `canEnterDeform == true`, 활성 드래그 없음도 확인합니다. 투명하거나 마스크가 임계값 미만인 위치에서는 잡지 않습니다.

**잡기 가능 좌표 검색**

1. 원본 UV를 마스크 샘플 중심선으로 나눕니다. 이미지 가장자리까지의 고정 구간도 포함합니다. 각 구간에서 마스크 함수는 쌍선형입니다.
2. 각 마스크 구간을 실제 미리보기 픽셀 경계로 다시 나눕니다. 각 축 구간은 시작점을 포함하고 끝점을 제외합니다. 마지막 구간은 `1`도 포함합니다. 이 작은 사각형마다 알파는 일정합니다.
3. 주변 블러 바이트에 `13` 이상인 값이 없는 마스크 구간은 건너뜁니다. 그 밖의 구간에서는 알파 비트가 켜진 사각형만 검사합니다. 축마다 구간에 포함되는 최소·최대 `Float` 좌표를 구합니다. 경계가 제외되면 안쪽의 다음 표현값을 씁니다. 표현할 수 있는 점이 없으면 건너뜁니다.
4. 3단계의 두 축 끝점을 조합한 최대 네 점에서 공통 좌표 판정을 실행합니다. 쌍선형 함수의 사각형 최댓값은 모서리에 있으므로 잡을 수 있는 점이 있으면 이 중 하나가 통과합니다. 마스크 구간당 통과한 점 하나를 행·열·모서리 순서로 보관합니다. 이 점을 접근성에도 씁니다.

- `hasGrabbableMask`는 보관한 점이 있는 마스크 구간 수가 0보다 클 때 참입니다. 블러가 실제로 바꾼 샘플을 참조하는 마스크 구간만 다시 검색합니다. 마스크 갱신과 검색 결과를 함께 확정합니다.
- 전체 갱신의 사각형 수는 `(W + Mw) × (H + Mh) ≤ 6,553,600`입니다. 보관하는 점은 `(Mw + 1) × (Mh + 1) ≤ 263,169`개입니다. 구간을 순회하며 검사하고 사각형별 버퍼는 만들지 않습니다. 포인터 잡기와 프레임 루프에서 전체 검색을 실행하지 않습니다.
- 빈 마스크와 블러가 전 구간에서 `0.05` 미만인 마스크는 `hasGrabbableMask == false`입니다. 남은 원본 마스크가 있으면 `영역 지우기`를 사용할 수 있습니다.

#### 4.3 스프링: 드래그, 놓기, 반동, 재잡기

- 엔진은 최대 `MAX_SPRINGS = 8`개의 스프링을 가집니다. 활성 드래그는 항상 1개 이하입니다.
- 스프링 1개는 원점 `(originU, originV)`, 드래그 원값 `raw`, 표시 변위 `cur`, 속도 `vel`, 진입 보간 `ramp`를 가집니다.
- **드래그 중**: 목표는 `softClamp(raw) = raw / hypot(1, |raw| / L)`입니다. 드래그 추적 스프링으로 적분합니다. 첫 프레임부터 메쉬가 움직입니다.
- **놓기** (`DeformDragEnd`, `DeformDragCancel`): 목표를 `(0, 0)`으로 바꿉니다. `cur`와 `vel`은 그대로 둡니다. 반동 스프링으로 적분합니다. 그래서 놓기 직전 속도가 반동으로 이어집니다.
- 움직이지 않은 탭도 놓기와 같습니다. 이전 초안의 "미이동 탭 취소와 상태 백업 복원"을 제거합니다. 백업 복원은 반동 중 위치를 되돌려 점프를 만들기 때문입니다.
- **정착**: 드래그 중이 아니고 `ramp >= 1`이고 정착 임계값 아래이면 `cur = (0, 0)`, `vel = (0, 0)`으로 맞추고 그 스프링을 제거합니다. 제거 직전 해당 스프링의 `|cur|`는 짧은 변의 `0.0008` 미만입니다.
- **재잡기**: 새 잡기 원본 좌표에서 `0.10` 안에 살아 있는 스프링이 있으면 가장 가까운 스프링을 다시 잡습니다.
  - `vel`을 `(0, 0)`으로 둡니다. 손가락이 움직이는 재료를 붙잡는 동작입니다.
  - 스프링의 원점, `cur`, `ramp`는 유지합니다. 손가락 이동이 0이면 잡기 시 `cur`를 추적 목표로 씁니다. 반동 중에는 `|cur|`가 드래그 목표의 소프트 상한 `L`을 넘을 수 있습니다.
  - 잡기 시 `cur`를 `0.999 × L` 이하로 제한한 벡터를 `c`로 둡니다. `rawBase = c / sqrt(1 - |c|² / L²)`입니다. 이 계산은 `cur`를 바꾸지 않습니다.
  - 이동량 `d`는 현재 손가락과 잡기 시 손가락의 차입니다. 뷰 역변환 후 표시 사진 좌표에서 짧은 변 단위로 계산합니다. `toOriginal`은 원점 선택에 씁니다. 이동마다 적용 중인 메쉬를 다시 역변환하면 스프링이 손가락 이동량에 영향을 줍니다.
  - 이동 시 목표는 `softClamp(rawBase + d) + (grabCur - c) × max(0, 1 - |d|/r)`입니다. 이 식은 이동량 0에서 현재 변위를 이어받습니다. 제한을 넘은 성분은 손가락이 `r`만큼 이동할 때까지 줄어듭니다.
- **먼 지점 잡기**: `0.10` 안에 스프링이 없으면 `cur = (0, 0)`, `ramp = 0`인 새 스프링을 만듭니다. 기존 스프링은 자리 넘김 대상 외에는 계속 반동합니다. 새 스프링의 가중치는 `55ms` 동안 증가합니다.
- **상한과 자리 넘김**: 살아 있는 스프링이 `8`개일 때도 유효한 새 잡기나 접근성 당김에 자리를 제공합니다(`Δ9`). 가까운 포인터 재잡기는 기존 스프링을 씁니다.
  - 새 스프링에 빈 자리가 필요하면 놓기 상태 후보 중 표시 변위 `|cur|`가 가장 작은 스프링을 교체합니다. 값이 같으면 생성 순서가 가장 이른 스프링을 교체합니다.
  - **최소 `|cur|`를 쓰는 이유**: 교체한 스프링의 표시 변위는 그 프레임에 한 번에 사라집니다. 그래서 `|cur|`가 작을수록 위치 점프가 작습니다. 최소 에너지(`ω² × |cur|² + |vel|²`)는 정점(`vel = 0`)에 있는 스프링을 고를 수 있습니다. 주입 테스트에서 최소 에너지는 `1x` `10.13px`, 최소 `|cur|`는 `1.01px`를 이동했습니다. 최소 `|cur|`는 빠르게 지나가는 스프링을 멈추게 할 수 있습니다. 속도의 끊김은 위치의 점프보다 눈에 덜 띕니다. 식에 `ω`와 `vel`이 없어 더 단순합니다.
  - 최소 `|cur|`도 화면 이동량 상한을 보장하지 않습니다. 교체로 영향 반경, `bulge`, 겹침 정규화, 접힘 방지 배율도 달라질 수 있습니다. 화면에서 이동량은 [자리 넘김 검증](#자리-넘김-검증)으로 측정합니다. 임의의 입력에 적용되는 화면 px 상한은 정해지지 않았습니다.
- **즉시 정리** (`ClearActiveDeformImmediate`, 내부 함수 `clearActiveDeformImmediate()`): 엔진 `clear()`가 스프링을 모두 지우고 드래그를 끝냅니다. 프레임 시각도 초기화합니다. 반동은 없습니다. `칠하기` 전환과 `OnBackground`에서 실행합니다.
- **Reduce Motion**: 설정을 켜면 놓기 상태 스프링을 즉시 모두 제거합니다. 현재 손가락 드래그의 추적은 계속합니다. 이후 놓기에서 해당 스프링을 제거하고 같은 프레임에 원본으로 돌아갑니다. 초과량은 `0`입니다.

#### 4.4 메쉬 변형과 정지 상태 원본 일치

- 정점 변위는 `edgeWeight × vertexWeight × Σ(스프링 기여) / max(1, Σw)`입니다. 스프링 기여는 3차 감쇠와 `bulge`입니다(초안 재사용).
- 스프링의 세기는 `ramp × weightAt(원점)`입니다. 잡기 시작 시 원점의 마스크 가중치는 `0.05` 이상입니다. 새 포인터 스프링의 `ramp`는 0부터 증가합니다.
- `vertexWeight == 0f`인 정점의 변위는 항상 `(0, 0)`입니다. 곱셈 인자가 0이기 때문입니다.
- `0 < vertexWeight < 0.05` 정점은 이웃 칠한 영역이 당겨질 때 작게 움직입니다. 이 감쇠가 경계 계단을 막습니다.
- 안티폴드 검사는 비유한 값을 거부합니다. 모든 축소 시도가 실패하면 마지막 유효 메쉬가 현재 마스크의 0 가중치 조건도 만족하는지 확인합니다. 이 조건을 어기면 원본 메쉬를 씁니다.
- **정지 상태 원본 일치**: 스프링이 없으면 `update()`가 이전 변형 영역의 오프셋을 모두 `0f`로 씁니다. 이 경로는 접힘 방지의 이전 메쉬 유지 분기를 거치지 않습니다. `deformedPixels`는 진입 시 배열과 비트 단위로 같은 원본 좌표를 씁니다.
- `toOriginal(u, v)`은 표시 삼각형의 무게중심 좌표로 원본 좌표를 구합니다. 삼각형 분할은 `drawBitmapMesh`와 같은 좌상–우하 대각선입니다(초안 재사용).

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
- 성공 결과가 `당기기` 모드에 도착해도 모드를 유지합니다. 활성 드래그의 원점, 변위, 속도와 포인터 기준을 유지합니다. 놓기 상태 스프링도 이어갑니다. 다음 `refresh()`가 새 마스크 가중치를 적용합니다. 결과 반영만으로 정지한 메쉬에 새 스프링을 만들지 않습니다.
- 성공 후 탭 활성에는 4.2절 조건을 적용합니다. 얼굴 마스크가 투명 픽셀만 덮고 기존에 잡을 영역도 없으면 탭은 비활성입니다.
- 얼굴 0개에는 `AutoFaceNoFace`를 보냅니다. 예외와 시간 초과에는 `AutoFaceFailed`를 보냅니다. 두 경우 모두 검출 상태를 해제합니다. 기존 마스크, 이력, 모드, 도구와 크기를 유지합니다.
- 백그라운드 전환만으로 검출을 취소하지 않습니다. 완료 결과를 보관하고 `OnForeground`에서 같은 경로로 한 번만 반영합니다. 그 전에는 로딩 상태를 유지합니다. 화면 이탈은 작업을 취소하고 보관한 결과를 폐기합니다(`UX-040`).

#### 4.7 접근성 대체 액션

- **`중앙 영역 칠하기`**: `canAccessibilityPaintCenter`일 때 실행합니다. 사진 중앙의 실제 픽셀 알파가 `0.05` 이상이면 중앙을 씁니다. 그 밖에는 중앙에 가장 가까운 통과 픽셀의 중심을 씁니다. 이 픽셀은 알파 스캔에서 구합니다. 현재 `brushRadiusRatio`의 브러시 스탬프 1개를 칠하고 Undo 1단계를 기록합니다.
- **`칠한 영역 당겼다 놓기`**: `canAccessibilityElasticPull`일 때 실행합니다. 사진 중앙이 4.2절의 공통 좌표 판정을 통과하면 중앙을 씁니다. 그 밖에는 보관한 통과 좌표 중 중앙에 가장 가까운 점을 고릅니다. 거리는 사진 짧은 변 단위로 비교합니다. 거리가 같으면 행·열 순으로 고릅니다.
- 엔진 `pulse()`는 그 원점에 놓기 상태 스프링을 `ramp = 1`, `cur = softClamp(raw)`, `vel = 0`으로 만듭니다. 상한에서는 4.3절의 자리 넘김을 적용합니다. 실행 중인 포인터 드래그는 계속 추적합니다.
- Reduce Motion에서는 이 액션이 스프링을 만들지 않습니다. 액션 안내는 원본 메쉬를 확정한 시점에 보냅니다. 이미 정지 상태인 Reduce Motion 액션은 즉시 안내합니다.
- 화면은 표준 Snackbar(`LiveRegionMode.Polite`)로 `ElasticPullDone` 또는 `ElasticPullDoneReduced`를 알립니다. 첫 안내 전에 액션을 다시 실행하면 최신 완료 안내를 보관합니다. 모드 전환, 백그라운드 전환과 화면 이탈로 즉시 정리할 때는 보관한 안내를 폐기합니다. 손가락 드래그만 놓을 때는 안내를 만들지 않습니다.

#### 4.8 비유한 입력

- 엔진의 `grab`, `drag`, `pulse`는 비유한 좌표를 무시합니다.
- ViewModel은 비유한 스트로크 좌표와 브러시 크기를 무시합니다.
- 안티폴드 검사는 비유한 정점 오프셋을 표시하지 않습니다.

### 5. 렌더링

- 사진은 모든 모드에서 `MochiRenderer`(메쉬)로 그립니다. 그래서 모드를 바꿔도 픽셀이 달라지지 않습니다.
- 공통 경로는 `Canvas.drawVertices(vertices, BlendMode.Modulate, paint)`와 흰색 정점 색입니다. Android API 29+와 iOS가 이 경로를 씁니다.
- iOS 셰이더는 `createLinearImageShader`의 `SamplingMode.LINEAR`를 씁니다. 기본 `ImageShader`는 최근접 보간입니다.
- Android API 24~28(`SDK_INT < Q`)은 하드웨어·소프트웨어 캔버스 모두 `drawBitmapMesh(colors = null)`를 씁니다. `isHardwareAccelerated` 조건을 제거합니다. API 24~28 `drawVertices` JNI는 정점 색 배열을 좌표 수만큼 요구하고 프로세스를 중단합니다(`SIGABRT`).
- 마스크 오버레이는 `칠하기` 모드에서만 그립니다. 이 모드의 메쉬는 항상 원본입니다. 그래서 오버레이는 메쉬 없이 `drawImageRect`로 사진 크기에 맞춰 그립니다. 초안의 두 번째 `MochiRenderer`(`maskRenderer`)는 제거합니다.
- `MaskOverlaySurface`는 비트맵 1개와 픽셀 버퍼 1개를 재사용합니다. 갱신은 dirty rect만 다시 씁니다. 오버레이 색은 `NeonLime` 알파 `0.45`입니다.
- 부분 투명 사진은 사진 영역 아래에 체커보드(`#1C1C1C`/`#242424`)를 그립니다.

### 6. 이미지 로드

- `PhotoLibrary`에 `decode(id, maxSidePx)` 1개만 추가합니다. 기본 구현은 `preview(id, maxSidePx) ?: error(...)`입니다.
- Android는 재정의하지 않습니다. Android `preview()`는 이미 소프트웨어 비트맵으로 디코딩하고 PNG 알파를 유지합니다.
- iOS만 재정의합니다. 기존 `preview()`는 JPEG를 거쳐 알파를 잃기 때문입니다. 재정의는 초안의 `decode`, `requestsFullSize`, `toAlphaPreservingImageBitmap`을 이식합니다. 원본 크기 조회는 `IosPhotoLibrary`의 `private` 함수로 둡니다.
- `MochiEditViewModel`은 `decode(photoId, 2048)`을 호출합니다. 디코딩과 방향 보정을 마친 실제 미리보기의 긴 변은 `2048px` 이하여야 합니다. 이 조건은 4.2절 검색 크기를 제한합니다. 알파 스캔(`scanAlpha`)은 `Dispatchers.Default`에서 실행합니다.
- 저장 경로가 없습니다. `saveResolutionCap`, 공개 `dimensions`, `keepAlive`를 추가하지 않습니다. 기존 `IosPhotoLibrary.save()`의 백그라운드 보호는 변경하지 않습니다.

### 7. 마스크 Undo/Redo

- 기록 대상은 브러시 스트로크, 지우개 스트로크(픽셀 변경 시), `얼굴 자동 선택` 성공, `영역 지우기`, `중앙 영역 칠하기`입니다.
- 이력 항목은 마스크 바이트 배열 1개입니다. 빈 마스크는 `null`입니다. 최대 `20`단계이며 `20 × 256KiB` 이하입니다.
- 새 기록은 Redo 스택을 비웁니다.
- Undo/Redo 버튼은 `칠하기` 모드에만 둡니다.
- 얼굴 검출 중에는 `canUndoMask`와 `canRedoMask`가 `false`이고 두 버튼은 비활성입니다(`Δ7`). 마스크를 바꾸는 Intent를 막기 때문입니다.
- 당기기, 반동, 줌, 팬, 모드 전환, 도구 전환, 크기 변경은 기록하지 않습니다.

### 8. 제스처와 생명주기

- 1손가락은 조작입니다. `칠하기`는 스트로크, `당기기`는 드래그입니다.
- 2손가락은 모든 모드에서 핀치 줌(`1x~4x`)과 팬입니다. 사진 바깥 빈 영역을 보이지 않습니다.
- 두 번째 손가락이 닿으면 `칠하기`는 `MaskStrokeCancel`, `당기기`는 `DeformDragCancel`(놓기와 같은 반동)을 보냅니다.
- 캔버스 좌우 여백은 `max(systemGestures, 16dp)`입니다.
- `OnBackground`는 `clearActiveDeformImmediate()`와 스트로크 취소를 실행합니다. 마스크, Undo/Redo, 모드, `ZoomState`는 유지합니다.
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
- 상단 영역 라벨(`AreaLabel`)은 `hasGrabbableMask`로 `영역 미지정` 또는 `영역 지정됨`을 표시합니다. 캔버스 설명도 같은 기준을 씁니다.

### 10. 적응형 배치

- 2단 배치와 힌지 분할은 [`Adaptive.kt`](../../core/designsystem/src/commonMain/kotlin/com/studioham/icec/designsystem/Adaptive.kt)의 기존 함수 `isSideBySide()`와 `hingeSplit()`을 재사용합니다.
- 힌지 최소 폭 `MinHingePane = 253.dp`는 `Adaptive.kt`에 없습니다. `PhotoPreviewScreen.kt`와 `MochiEditScreen.kt`의 `private` 상수입니다. 기준 커밋 `e5de3f4`의 `PhotoPreviewScreen.kt:236` 값은 `160.dp`입니다. 이 브랜치가 3버튼 팔레트 때문에 `253.dp`로 바꿉니다.
- 저장 버튼이 없으므로 `SaveBlockHeight`, `mochiPinsSave`와 저장 CTA 고정 규칙을 제거합니다.
- 짧은 창 규칙은 [Wiki UI·UX 명세 짧은 창 기준](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/docs/mochi-elastic/planning/mochi-deformation/ui-ux-spec.md#short-window)을 따릅니다. 이 규칙은 1단 배치(`isSideBySide()`가 거짓이고 힌지 분할이 없음)에만 적용합니다.
  - 본문 높이 `B`는 창 높이에서 Safe Area와 앱바 `56dp`를 뺀 값입니다.
  - 고정 값은 상태 줄 `48dp`, 캔버스 최소 높이 `150dp`, 패널 최소 스크롤 영역 `145dp`(위 여백 `12` + 모드 탭과 구분선 `49` + 간격 `16` + 도구 1줄 `68`)입니다. `P`는 측정한 조작 패널 높이입니다.
  - `B >= 198dp + P`: 스크롤이 없습니다. 캔버스 높이는 `B - 48dp - P`입니다.
  - `343dp <= B < 198dp + P`: 캔버스는 `150dp`로 고정합니다. 조작 패널만 `B - 198dp` 영역에서 세로로 스크롤합니다.
  - `B < 343dp`: 화면 전체를 한 열로 세로 스크롤합니다. 순서는 상태 줄, 캔버스 `150dp`, 조작 패널입니다.
  - 글자 100% 예시는 `P = 319dp`입니다. 그래서 `517dp` 이상은 스크롤이 없고 캔버스는 `B - 367dp`입니다. 짧은 창 프레임 684:729(본문 `504dp`)는 패널을 `306dp` 영역에서 스크롤합니다.
  - 구현은 순수 함수 `mochiControlsCap(B)`를 둡니다. 이 함수는 `B >= 343dp`이면 `B - 198dp`를, 아니면 `null`을 반환합니다. 화면은 캔버스 열에 `weight(1f)`, 조작 패널에 `heightIn(max = cap)`을 줍니다. 그래서 패널이 자연 높이 `P`로 측정되고 `198dp + P` 경계가 자동으로 생깁니다. `null`이면 화면 전체를 스크롤합니다.
- 두 모드의 조작 패널 높이를 같게 고정합니다(디자인 D-1 채택). 그래서 모드를 바꿔도 캔버스와 사진 크기가 바뀌지 않습니다. `당기기` 패널에는 `당기기 안내` 카드만 둡니다.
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
| 스프링 8개 상태의 새 잡기 | `\|cur\|`가 가장 작은 스프링 자리를 씁니다. 다른 반동은 계속합니다. | 없음 |
| 비유한 입력 | 입력을 무시합니다. | 없음 |

안내는 기존 비차단 Snackbar 규칙(4초, 동시 1개, 새 안내가 이전 안내를 대체, `LiveRegionMode.Polite`)을 따릅니다. 예외로 `PaintAreaFirst`는 `hasGrabbableMask`가 참이 되면(브러시, 얼굴 결과, `중앙 영역 칠하기`) 4초를 기다리지 않고 바로 닫습니다. Snackbar 위치는 [Wiki UI·UX 명세 안내 Snackbar 절](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/docs/mochi-elastic/planning/mochi-deformation/ui-ux-spec.md#notice)을 따릅니다. 이전 초안의 하단 `92dp` 위치는 저장 버튼 기준이었으므로 쓰지 않습니다.

## 플랫폼 차이

| 항목 | Android | iOS |
| --- | --- | --- |
| 메쉬 그리기 | API 29+ `drawVertices`, API 24~28 `drawBitmapMesh` | `drawVertices` + `SamplingMode.LINEAR` |
| 마스크 오버레이 갱신 | `Bitmap.setPixels` dirty rect | premultiplied 버퍼 + `installPixels` |
| 미리보기 디코딩 | 기본 `decode` = `preview()` (변경 없음) | `decode` 재정의, 알파 보존 RGBA |
| Reduce Motion | `ANIMATOR_DURATION_SCALE == 0` → `MotionDurationScale` | 시스템 설정 → `MotionDurationScale` |
| 얼굴 검출 | ML Kit Android | ML Kit iOS ([ADR-0003](../adr/0003-ios-mlkit-swiftpm-import.md)) |

## Acceptance Criteria

- [ ] Wiki `AC-01`~`AC-17`을 아래 테스트 계획으로 검증한다.
- [ ] 정지 상태에서 모든 정점 오프셋이 `0f`이고 `deformedPixels`가 진입 시 배열과 같다.
- [ ] Android API 27 에뮬레이터에서 `칠하기 → 당기기 → 반동` 흐름이 크래시 없이 동작한다.
- [ ] 모찌 패키지와 `App.kt`의 모찌 진입·복귀 코드에 저장, 고정점, 비교, 사용자용 변형 초기화, 이탈 Dialog 또는 `Result` 전환이 없다.

## 테스트 계획

| 테스트 | 위치 | 검증 내용 | AC |
| --- | --- | --- | --- |
| `BackStackTest` | `composeApp` `commonTest` | 팔레트 위 `MochiEdit` push, 중복 push 무시, pop 후 팔레트. `Result` 단계 없음 | AC-01, AC-11 |
| `MochiPhysicsEngineTest` | `feature/editor` `commonTest` | 첫 프레임 이동, 놓기 속도 유지, 보통 당김 초과량 `> 0`, 정착 `≤ 500ms`, 스프링 0개와 `isActive == false`. 같은 점과 `0.10` 안 인접 점의 정지 재잡기에서 다음 프레임 `abs(Δcur) ≤ 1e-5`. 정지 재잡기의 초기 `cur`가 `L`을 넘는 경우와 후속 이동도 검증. [자리 넘김 검증](#자리-넘김-검증). Reduce Motion 정리와 같은 프레임 원복. `clear()`. 비유한 입력 무시 | AC-04, AC-05, AC-06, AC-07, AC-15 |
| `MochiMeshDeformerTest` | 같은 위치 | `vertexWeight == 0f` 정점은 항상 오프셋 0. 정착 후 전체 오프셋 `0f`. 최대 당김·연속 재잡기·자리 넘김에서 테두리 0과 삼각형 면적 `≥ 15%`. `toOriginal` 역변환과 분할. [자리 넘김 검증](#자리-넘김-검증)의 정점 측정 | AC-04, AC-05, AC-06, AC-07 |
| `MochiMaskBufferTest` | 같은 위치 | [공통 잡기 판정 검증](#공통-잡기-판정-검증). 지우개 0 도달. 무작위 마스크 편집, Undo·Redo 후 갱신한 구간과 통과 좌표가 전체 재검색과 일치 | AC-03, AC-04, AC-12, AC-14 |
| `MochiEditViewModelTest` | 같은 위치 | 진입 기본값, 즉시 `ExitToPalette`, 비활성 탭 안내, 로드 실패·전체 투명. [얼굴 검출 입력 검증](#얼굴-검출-입력-검증). Undo 상한 20, 비기록 항목, Undo 후 `canEnterDeform` 갱신. 2손가락 취소 두 경로. 접근성 두 액션과 완료 안내. 드래그 놓기만으로 안내 없음. 프레임이 `state`를 다시 방출하지 않음. 비유한 입력 | AC-01, AC-02, AC-03, AC-08, AC-09, AC-10, AC-12, AC-13, AC-14, AC-15 |
| `MochiLayoutTest`, `AdaptiveTest`, `ZoomTest` | `feature/editor`, `core/designsystem` | 순수 함수 `mochiControlsCap(B)`: `600dp → 402dp`, `517dp → 319dp`, `504dp → 306dp`, `343dp → 145dp`, `342dp → null`. `P = 319dp`에서 캔버스 높이 `B - 48dp - min(P, cap)`이 `600dp → 233dp`, `517dp → 150dp`, `504dp → 150dp`. 힌지 분할, 줌 경계 | AC-08, AC-16 |
| `MeshCanvasTest` | `platform/media` `iosTest` | 단위 메쉬가 원본 픽셀과 같음. 선형 샘플링. 반투명 오버레이 premultiplied. dirty rect 갱신 | AC-05 |
| `MochiRestPixelTest` (정지 픽셀 비교) | `feature/editor` `iosTest` | 같은 사진을 잡기 전과 정착 후 오프스크린으로 그린 픽셀이 바이트 단위로 같음 | AC-05 |
| `IosPhotoDecodeTest` | `platform/media` `iosTest` | 부분 알파 보존, 불투명 표시, 방향 보정 후 알파 유지, `requestsFullSize` | AC-12 |
| `testMochiEditFlow` (갱신) | `iosAppUITests` | 팔레트 `Mochi` → 빈 마스크 캔버스 설명 → 비활성 `Pull` 탭 안내 → 얼굴 자동 선택 → `Pull` 전환 → 드래그·놓기 → 같은 점 재잡기 → 핀치 → `Back` 즉시 팔레트 | AC-01, AC-02, AC-06, AC-08, AC-10, AC-11 |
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

- **주입 테스트**. 불투명 정사각형 미리보기와 전체 블러 가중치 `1`을 씁니다. 메쉬는 `40 × 40`칸입니다. `u, v ∈ {0.25, 0.50, 0.75}`의 교차점을 위에서 아래로, 같은 행에서는 왼쪽에서 오른쪽으로 씁니다. 첫 8점에 놓기 상태 스프링을 채우고 `ramp = 1`로 둡니다.
- 첫 스프링의 `cur = (0.01, 0)`, `vel = (0, 0)`입니다. 둘째는 `cur = (0.001, 0)`, `vel = (1, 0)`입니다. 나머지 여섯 개는 `cur = (0.02, 0)`, `vel = (0, 0)`입니다. 단위는 사진 짧은 변과 초입니다. 아홉째 점을 잡으면 `|cur|`가 가장 작은 둘째 스프링을 교체해야 합니다. 둘째는 속도가 가장 커서 에너지는 가장 큽니다. 상한과 나머지 스프링 보존을 확인합니다. 같은 `|cur|`의 후보, 상한 도달 뒤 가까운 재잡기, 활성 드래그가 있는 접근성 당김도 검사합니다.
- **포인터 재현 테스트**. 같은 사진에서 위 9점을 순서대로 잡습니다. 시작 간격은 `1/30초`입니다. 잡은 직후 표시 사진 좌표에서 오른쪽으로 짧은 변의 `0.15`만큼 이동합니다. `1/60초` 뒤 프레임을 적분하고 놓습니다. 다음 잡기와 놓기 시각 사이에도 `60Hz` 또는 `120Hz` 주기로 프레임을 진행합니다. 원본의 시작점은 현재 메쉬의 정방향 변환을 거쳐 포인터 이벤트로 전달합니다. 아홉째 입력 직전의 스프링 수와 각 놓기 시 `cur`, `vel`을 기록합니다. 상한 미도달은 이 재현의 결과로 기록합니다. 상한 분기의 통과 여부는 주입 테스트로 판정합니다.
- 두 테스트에서 자리 넘김 직전과 직후에 물리 시간을 진행하지 않고 `refresh()`로 메쉬를 구합니다. 같은 마스크와 줌·팬을 씁니다. 접힘 방지를 통과한 `deformedPixels`에 화면 변환을 적용합니다. `maxᵢ ‖Pᵢ(교체 후) − Pᵢ(교체 전)‖₂`를 화면 px로 기록합니다. 사진과 뷰포트를 기준 배율에서 `1,000 × 1,000` 화면 px로 둡니다. 가운데를 기준으로 `1x`와 `4x`를 각각 측정합니다. 화면에 들어오는 정점의 최댓값도 기록합니다.
- 구현 테스트(`MochiMeshDeformerTest`)의 측정값은 다음과 같습니다. 단위는 화면 px입니다.

| 입력 | `1x` 전체 정점 | `4x` 전체 정점 | `4x` 화면 안 정점 |
| --- | --- | --- | --- |
| 주입 테스트 (최소 `\|cur\|`) | `1.01` | `4.05` | `0.65` |
| 주입 테스트 (참고: 최소 에너지) | `10.13` | `40.53` | `0.42` |
| 포인터 재현 `60Hz` | `1.42` | `5.66` | `0.01` |
| 포인터 재현 `120Hz` | `0.65` | `2.60` | `0.005` |

- 포인터 재현의 각 놓기는 `|cur| ≈ 0.026832`, `|vel| ≈ 1.835940/s`입니다(`120Hz`의 첫 놓기만 `0.040416`, `1.543630`). 두 주기 모두 아홉째 잡기 직전 스프링은 8개입니다. 독립 수치 모델의 포인터 재현 값(`0.74px`)과 구현 값은 다릅니다. 놓기 상태 값은 같습니다. 이 값은 두 입력의 테스트 측정값입니다. 기기 화면 실측값이나 임의 입력의 상한은 아직 없습니다.
- 정지 재잡기 시험은 놓기 상태 스프링 1개로 실행합니다. `ramp = 1`이고 `cur`가 0이 아닌 프레임에서 같은 지점과 인접 지점을 각각 잡습니다. 잡기 직전과 다음 표시 프레임 사이의 최대 정점 이동을 구합니다. 이 재잡기 시험에 Wiki AC-06의 `≤ 1 screen px` QA 제안값을 적용합니다. 자리 넘김은 시험 입력별 이동량을 기록합니다.

### 공통 확인

- `AC-11`은 다음 검색 결과가 비어 있는지 확인합니다. `rg -n "Save|Pinned|Compare|ResetDeform|ExitDialog|hasUnsavedChanges|Route.Result" feature/editor/src/commonMain/kotlin/com/studioham/icec/feature/editor/mochi`. `App.kt`에서는 모찌의 진입·복귀 경로만 검사합니다.
- XCUITest는 `UIAccessibilityCustomAction`을 실행할 공개 API가 없습니다. 접근성 액션은 ViewModel 테스트와 수동 VoiceOver로 확인합니다.

## NOT VERIFIED

- 반동 스프링 `7.5Hz`, `ζ 0.22`의 실제 손맛과 60/120Hz 시각. 기기에서 `f = 7~8Hz`, `ζ = 0.20~0.25`로 튜닝합니다.
- Android API 27의 칠하기 오버레이(`MaskOverlaySurface.android.kt` `setPixels` + `drawImageRect` + 둥근 모서리 클립) 안정성과 화질. 메쉬 오버레이 경로는 제거했지만 에뮬레이터나 기기 확인이 필요합니다. 2026-12-01 구현 확인에서 API 27 AVD를 시작하지 못했습니다. Android Emulator 37.1.11은 이 이미지의 데이터 파티션을 6 GB로 정하고 `7,372.8 MB` 여유 공간을 요구합니다. 여유 공간은 `5.5 GB`였습니다. 2 GB 설정도 6 GB로 되돌아갑니다. 칠하기·당기기·반동, 크래시 0건과 경계 줄은 확인하지 못했습니다.
- Android API 24~28 `drawBitmapMesh`의 경계 줄과 색 오차.
- 60Hz `≥ 55fps`, 120Hz `≥ 90fps`, 유휴 `0fps`.
- 같은 점 또는 인접 점의 정지 재잡기에서 정점의 추가 이동 `≤ 1 screen px` 여부를 화면에서 확인합니다.
- iOS Reduce Motion의 앱 실행 중 실시간 반영. TalkBack/VoiceOver, `48dp`, 글꼴 200%, 대비.
- `r`, `L`, `bulge` 값. 초안 슬라이더 중간값이며 기기 실측으로 `L`을 정합니다.
- 자리 넘김이 발생하는 입력에서 실제 표시 프레임 사이의 최대 정점 이동, 시인성, 60/120Hz 기기에서의 빈도를 확인합니다. 확대 배율, 사진 크기, 잡기 간격, 교체 전 스프링 수와 놓기 속도를 함께 기록합니다.
- 부분 투명 고해상도 사진의 잡기 검색 비용과 로딩 중 얼굴 결과 반영 비용을 Android·iOS 기기에서 확인합니다. 검출 중 줌·팬과 TalkBack/VoiceOver 당김도 확인합니다.
- 칠하기 오버레이 알파 `45%`의 시인성(디자인 D-3, 알려진 문제로 기기에서 확인).
- 드래그나 반동 중 얼굴 결과가 도착하면 다음 `refresh()`가 새 마스크 가중치를 적용합니다(4.6절). 그래서 스프링 반경 안의 새 영역 정점이 한 프레임에 움직입니다. `MochiEditViewModelTest.faceDetectionBlocksOnlyMaskEdits`는 드래그 중 결과에서 모드, Undo 1단계, 새 영역 잡기를 확인합니다. 결과 전후로 드래그 스프링과 반동 중인 스프링의 원점, `cur`, `vel`이 같은지도 확인합니다. `MochiEditViewModelTest.aFaceResultDuringTheReboundKeepsTheSpringsAndAddsOneStep`은 반동 중 결과를 확인합니다. 스프링 수, `cur`, `vel`이 그대로이고 Undo는 1단계입니다. 새 얼굴 영역이 스프링 반경 밖이므로 `displacementUv`도 그대로입니다. 두 테스트는 새 영역이 스프링 반경 안에 있을 때의 화면 정점 이동량을 재지 않습니다. 기기 프레임 측정에서 이동량과 시인성을 확인합니다.

## 부록 A. 이전 초안 재사용 계획 (`mochi-kmp@96064a3`)

구현 PR이 병합되면 이 부록을 삭제합니다. 경로 접두사는 `feature/editor/src/commonMain/kotlin/com/studioham/icec/feature/editor/mochi/`(`mochi/`)와 `platform/media/src/`(`media/`)입니다.

| 구분 | 파일 | 처리 |
| --- | --- | --- |
| 그대로 | `PhotoPreviewScreen.kt`, `palette_background.xml`, `ic_tool_mochi.xml`, `ic_mochi_{brush,eraser,clear_area,face,undo,redo}.xml` | 3버튼 팔레트와 아이콘 |
| 변경 | `mochi/MochiAlphaMap.kt` | 투명 여부의 행 단위 스캔 재사용. 축소 알파 맵을 4.2절 실제 미리보기 픽셀 비트로 교체 |
| 그대로 | `media/commonMain/.../graphics/MeshCanvas.kt`(미커밋 주석 수정 포함), `MeshCanvas.ios.kt` | 메쉬 그리기 계약, iOS 선형 셰이더 |
| 그대로 | `media/*/graphics/MaskOverlaySurface{,.android,.ios}.kt`, `platform/media/build.gradle.kts`의 `-Xexpect-actual-classes` | 오버레이 버퍼 |
| 그대로 | `AdaptiveTest.kt` 추가분, `MeshCanvasTest.kt`, `IosPhotoDecodeTest.kt` | 테스트 |
| 변경 | `media/androidMain/.../graphics/MeshCanvas.android.kt` | 미커밋 API 27 수정 적용 (`SDK_INT < Q`이면 항상 `drawBitmapMesh`) |
| 변경 | `media/commonMain/.../PhotoLibrary.kt` | `decode`만 추가. 기본 구현은 `preview() ?: error` |
| 변경 | `media/iosMain/.../IosPhotoLibrary.kt` | `decode`, `requestsFullSize`, `toAlphaPreservingImageBitmap`, `private` 크기 조회만 이식. `save()`는 develop 그대로 |
| 변경 | `mochi/MochiPhysicsEngine.kt` | 4.3절. 상수화, `MAX_SPRINGS = 8`과 최소 `\|cur\|` 자리 넘김, 놓기 목표 0, 재잡기 붙잡기, `clear()`, `pulse()`. `MochiParams`, `pins()`, `restore()`, 백업 필드, 미이동 탭 취소 제거 |
| 변경 | `mochi/MochiMeshDeformer.kt` | 마스크 필수(전체 변형 분기 제거), 스프링 배열 이름과 크기, `snapshot()`·`shownMask` 제거 |
| 변경 | `mochi/MochiMaskBuffer.kt` | `hasCustomMask` → `hasRawMask`, 4.2절 구간 검색에 블러 갱신 범위 전달, `copyWeights()` 제거 |
| 변경 | `mochi/MochiSimulationState.kt` | `maskRenderer` 제거, `showsOriginal` 인자 제거, 잡기 마스크 필수, `accessibilityPoint()`(당김 기준점), `clearActiveDeformImmediate()`. 칠하기 기준점은 `MochiAlphaMap.paintCenter`(알파 스캔 결과) |
| 변경 | `mochi/MochiRenderer.kt` | `renderMochiOffscreen` 제거, 미커밋 주석 수정 적용 |
| 변경 | `mochi/MochiContract.kt` | 2절 계약. `MeshSpec` 유지. `MochiParams`, `PinnedDeformPoint`, `MochiSaveSnapshot`, `SaveResolutionPolicy` 제거 |
| 변경 | `mochi/MochiEditViewModel.kt` | 2절 Intent 표. 저장, 파라미터, 비교, 초기화, 이탈 Dialog, `addCenterDeform` 제거 |
| 변경 | `mochi/MochiEditScreen.kt`, `MochiControls.kt`, `MochiCanvas.kt` | 저장·비교·초기화·Dialog·슬라이더 UI 제거, 탭 클릭 규칙, 오버레이 `drawImageRect`, 새 시맨틱 |
| 변경 | `values/strings.xml`, `values-ko/strings.xml` | 제거 키와 새 키 (구현 순서 4단계) |
| 변경 | `App.kt`, `BackStackTest.kt` | `Route.MochiEdit` 진입. `onSaved`·`onOpenAppSettings`·`Result` 단계 제거 |
| 변경 | 모찌 공통 테스트 5종, `IcecFlowUITests.swift` | 고정점·저장 케이스 제거, 새 계약 케이스 추가 |
| 이식 안 함 | `ic_mochi_compare.xml`, `ic_mochi_reset.xml` | 비교·초기화 제거 |
| 이식 안 함 | `SaveResolutionPolicyTest.kt`, `MochiRenderSaveTest.kt`, `MochiViewModelSaveTest.kt`, `DecodeSizeTest.kt` 추가분 | 저장 경로 제거 |
| 이식 안 함 | `AndroidPhotoLibrary.kt` 변경 전체 | `saveResolutionCap`, `dimensions`, `decode` 재정의, `deviceSaveCap`, `uprightSize`가 필요 없음 |
| 이식 안 함 | `PhotoLibrary`의 `SaveResolutionCap`, `saveResolutionCap`, `dimensions`, `keepAlive`. `IosPhotoLibrary`의 같은 항목과 `save()` 리팩터링 | 저장 경로 제거 |
| 이식 안 함 | 초안 `docs/specs/mochi-deformation.md`, `docs/adr/0006-mochi-deformation-architecture.md`, 초안 문서 수정 | 이 명세와 [ADR-0006](../adr/0006-mochi-elastic-architecture.md)으로 대체 |

## 부록 B. 구현 순서

구현자 1명이 `feat/mochi-elastic` worktree 1개에서 순서대로 진행합니다. 구현 PR이 병합되면 이 부록을 삭제합니다. 각 단계 끝에 `./gradlew spotlessApply spotlessCheck`를 실행합니다.

1. **`platform/media`**: 빌드 플래그, `MeshCanvas`(API 27 수정 포함), `MaskOverlaySurface`, `PhotoLibrary.decode` 기본 구현, iOS `decode` 재정의를 넣습니다. `MeshCanvasTest`, `IosPhotoDecodeTest`를 넣습니다. `./gradlew :platform:media:allTests`로 확인합니다.
2. **공통 엔진**: `MochiContract.kt`의 `MeshSpec`, `MochiAlphaMap`, `MochiMaskBuffer`, `MochiPhysicsEngine`, `MochiMeshDeformer`, `MochiRenderer`, `MochiSimulationState`를 4절에 맞춰 넣습니다. 엔진·메쉬·마스크 테스트를 넣습니다. `./gradlew :feature:editor:allTests`로 확인합니다.
3. **ViewModel**: 2절 계약과 `MochiEditViewModel`을 넣습니다. `MochiEditViewModelTest`를 넣습니다.
4. **UI와 리소스**: `MochiCanvas`, `MochiControls`, `MochiEditScreen`, `@Preview`, 팔레트, 아이콘을 넣습니다.
   - 문자열은 ko/en을 함께 넣습니다. 새 키는 탭 라벨(`칠하기`/`당기기`), 탭 상태 `사용 안 함`/`Disabled`, 영역 라벨 2개, `PaintAreaFirst`, 접근성 액션 2개, 당김 안내 2개(`ElasticPullDone`, `ElasticPullDoneReduced`), `mochi_pull_hint_title`, `mochi_pull_hint_body`, 캔버스 설명 형식입니다.
   - 두 모드의 조작 패널 높이를 같게 고정합니다(D-1). `당기기` 패널은 `mochi_pull_hint_title`과 `mochi_pull_hint_body`의 안내 카드만 둡니다.
   - 첫 안내 칩(D-2)과 브러시 커서(D-6)는 보류합니다. 이 단계에서 만들지 않습니다.
   - 짧은 창 배치는 10절의 `mochiControlsCap(B)` 규칙을 씁니다. 그 밖의 배치 수치는 Wiki UI·UX 명세와 Figma `674:2` 확정 값을 씁니다.
   - `MochiLayoutTest`, `AdaptiveTest`를 갱신합니다.
5. **`composeApp`**: `Route.MochiEdit`와 진입을 넣고 `BackStackTest`를 갱신합니다.
6. **iOS UI 테스트**: `testMochiEditFlow`를 테스트 계획대로 갱신합니다.
7. **전체 검증**: `./gradlew spotlessApply spotlessCheck`, `./gradlew assembleDebug`, `./gradlew test allTests`, iOS 프레임워크 링크와 `xcodebuild` 빌드, `IcecFlowUITests`를 실행합니다. `AC-11` 검색을 실행합니다.
8. **기기 확인**: Android API 27 에뮬레이터(가능하면 API 24도)에서 칠하기와 당기기를 확인합니다. 60/120Hz 기기에서 반동 시각을 재고 스프링 값을 튜닝합니다. 결과로 이 명세의 수치와 `NOT VERIFIED` 목록을 갱신합니다.
