# ADR-0006: 모찌 탄성 복원의 공통 엔진과 그래픽 어댑터

> 상태: Accepted
> 결정일: 2026-12-01
> 승인일: 2026-12-02. 사용자가 TestFlight `1.2.0(12)`를 실기기에서 확인한 뒤 1.2.0 범위를 승인했습니다.
> 대체 대상: 없음. 이 ADR은 ADR-0004와 ADR-0005를 확장합니다.
> 후속: [ADR-0007](0007-mochi-region-front-layer.md)이 메쉬 변형 모델(전체 사진 메쉬 1개, 공용 스프링 변위, 면적 guard)을 영역별 앞 레이어로 대체합니다. 모듈 경계, 고주사율 상태 분리, Android API 24~28 `drawBitmapMesh` 가드 결정은 유지합니다.
> 후속(2): [ADR-0008](0008-mochi-clip-save-and-share.md)이 저장·공유 전면 제외, `PhotoLibrary` 확장 제한(`decode` 전용)과 `ExitDialog` 제외를 녹화 MP4 저장·시스템 공유와 작업·녹화 중 이탈 확인 범위로 개정합니다. 정지 이미지 저장 제외, `Route.Result` 미이동, 모듈 경계와 고주사율 상태 분리는 유지합니다.
> 기준 원본: [Wiki 기능 명세](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/planning/mochi-deformation/feature-spec.md) · [모찌 탄성 복원 Spec](../specs/mochi-elastic.md)
> 원본 상태: Wiki의 `main`에서 당시 기능 명세를 확인할 수 있습니다. 현재 동작은 [모찌 명세](../specs/mochi-elastic.md)를 따릅니다.

번호 메모: 병합하지 않은 [PR #66](https://github.com/Studio-Ham/ICEC-KMP/pull/66)도 `0006`을 사용했습니다. 그 문서(`0006-mochi-deformation-architecture.md`)는 고정점·저장 모델입니다. 2026-12-01 사용자 결정이 그 모델을 대체했습니다. 이 브랜치의 다음 빈 번호는 `0006`입니다. 그래서 이 ADR이 `0006`을 사용합니다. PR #66은 병합하지 않습니다.

## Context

2026-12-01 사용자는 모찌 기능을 다음 규칙으로 확정했습니다.

- 사용자는 움직일 영역을 먼저 칠합니다. 칠한 영역만 당길 수 있습니다.
- 손가락을 놓으면 칠한 영역이 짧게 튕긴 뒤 원본으로 돌아갑니다. 반동 중에도 다시 잡을 수 있습니다.
- 저장, 녹화, GIF, 동영상, 공유, 내보내기, 고정점이 없습니다.

이 기능은 Architecture v1의 다음 기준에 닿습니다.

1. `feature/editor`가 새 Route `MochiEdit`를 소유해야 하는지 결정해야 합니다.
2. 메쉬 변형과 마스크 오버레이는 네이티브 비트맵·Skia API가 필요합니다. Architecture v1은 플랫폼 타입을 `platform/*`에 격리합니다.
3. Compose Multiplatform `Canvas.drawVertices`는 Android에서 API 29부터 하드웨어 가속을 지원합니다. API 24~28의 `drawVertices` JNI는 정점 색 배열을 좌표 float 수만큼 요구합니다. Compose `Vertices`는 정점당 색 1개만 가지므로 프로세스가 중단됩니다(`SIGABRT`). iOS 기본 `ImageShader`는 최근접 보간입니다.
4. 60/120fps 물리 결과를 매 프레임 `StateFlow<UiState>`로 방출하면 전체 recomposition과 GC 부하가 생깁니다. Architecture v1은 "ViewModel이 하나의 `UiState`를 갱신"한다고 정합니다.
5. 투명 PNG 체커보드와 잡기 판정에는 미리보기 알파가 필요합니다. iOS `preview()`는 JPEG를 거쳐 알파를 잃습니다.

이전 초안(`mochi-kmp@96064a3`)에 엔진·메쉬·마스크·어댑터 구현이 있습니다. 같은 문제를 이미 풀었으므로 재사용을 우선합니다.

## Options

### 결정 1: 모듈 배치

1. 새 `:feature:mochi` 모듈. 공용 UI와 리소스를 `:core:ui`로 먼저 옮겨야 합니다. 의존성 그래프는 `:feature:editor`와 같습니다.
2. `:feature:editor`의 `com.studioham.icec.feature.editor.mochi` 패키지. 네이티브 그래픽 어댑터는 `:platform:media`의 `com.studioham.icec.media.graphics`에 둡니다. Gradle 모듈 수가 그대로입니다.

### 결정 2: 렌더링 경로

1. 플랫폼별 GPU 셰이더(AGSL/OpenGL, Metal). 두 플랫폼에 별도 구현이 필요합니다.
2. 공통 `Canvas.drawVertices` + Android API 24~28은 모든 캔버스에서 `drawBitmapMesh`. 마스크 오버레이는 메쉬 없이 `drawImageRect`.

### 결정 3: 고주사율 상태

1. 프레임 결과를 `MochiUiState`에 넣습니다.
2. 프레임 버퍼를 `MochiSimulationState`에 분리하고 draw phase에서 `frameTick`을 읽습니다.

### 결정 4: 알파 보존 디코딩

1. iOS `preview()`를 알파 보존으로 바꿉니다. 팔레트, Editor, Result의 기존 표시가 바뀔 수 있습니다.
2. `PhotoLibrary.decode(id, maxSidePx)` 1개를 추가합니다. 기본 구현은 `preview() ?: error`이고 iOS만 재정의합니다.

## Decision

모든 결정에서 **2번**을 선택합니다.

1. **모듈 배치**: 모찌 코드는 `:feature:editor`의 `mochi` 패키지 `commonMain`에만 둡니다. `:feature:editor`에 `androidMain`을 추가하지 않습니다. 공개 표면은 `MochiEditScreen`, `MochiEditViewModel`과 계약 타입(`MochiToolMode`, `MaskBrushTool`, `MochiNotice`, `MochiUiState`, `MochiIntent`, `MochiEffect`)입니다. `Route.MochiEdit(photoId)`는 팔레트 위에 `push`하고 `pop`으로 끝납니다. `Route.Result`로 가지 않습니다.
2. **렌더링**:
   - `:platform:media`의 `graphics` 패키지가 `createLinearImageShader`, `Canvas.drawMeshGrid`, `expect class MaskOverlaySurface`를 제공합니다. `expect class` 때문에 `platform/media`에 `-Xexpect-actual-classes`를 설정합니다.
   - Android API 24~28(`SDK_INT < Q`)은 `isHardwareAccelerated`와 관계없이 `drawBitmapMesh(colors = null)`를 씁니다.
   - iOS 셰이더는 `SamplingMode.LINEAR`를 씁니다.
   - 저장이 없으므로 오프스크린 렌더 경로를 만들지 않습니다.
   - `칠하기` 모드의 메쉬는 항상 원본입니다. 그래서 오버레이는 두 번째 메쉬 렌더러 없이 `drawImageRect`로 그립니다. 이것으로 API 27 가변 비트맵의 메쉬 그리기 경로가 없어집니다.
3. **고주사율 상태**: `MochiUiState`(`StateFlow`)는 저주기 상태만 가집니다. 물리·메쉬·마스크 버퍼는 `MochiSimulationState`가 가집니다. `withFrameNanos` 루프는 물리가 활성이고 포그라운드일 때만 실행합니다. 정착하거나 백그라운드로 가면 `0fps`입니다. 이 예외는 이 화면에만 적용합니다.
4. **디코딩**: `PhotoLibrary`에 `decode(id, maxSidePx)`만 추가합니다. Android는 재정의하지 않습니다. iOS 재정의는 초안의 알파 보존 변환을 이식합니다. `saveResolutionCap`, `dimensions`, `keepAlive`는 추가하지 않습니다.

공통 물리 엔진의 동작(놓기 목표 `(0, 0)`, 반동 스프링, 재잡기, 정지 상태 원본 일치)은 이 ADR의 결정이 아닙니다. 그 계약은 [Spec](../specs/mochi-elastic.md) 4절에 둡니다.

## Consequences

### 긍정적 영향

- Gradle 모듈 수가 그대로입니다. `:feature:editor`는 네이티브 타입 없이 `commonMain`만 유지합니다.
- 초안에서 테스트를 통과한 엔진·메쉬·마스크·어댑터 코드를 재사용합니다. 저장·고정점 코드를 제거하므로 초안보다 코드가 줄어듭니다.
- Android API 24~28에서 `drawVertices` 중단 경로가 없습니다. iOS 계단 현상과 PNG 알파 손실이 없습니다.
- Android `PhotoLibrary`와 기존 테스트 Fake는 변경하지 않습니다.

### 비용과 위험

- `:feature:editor`는 Route 5개(`PhotoPreview`, `BasicEdit`, `FaceAnalysis`, `Editor`, `MochiEdit`)를 소유합니다. 변경 이유가 실제로 분리되면 모듈 분리를 다시 검토합니다.
- 프레임 버퍼를 `UiState` 밖에 두므로 이 화면의 시각 상태는 `MochiUiState`만으로 재현할 수 없습니다. 엔진 단위 테스트가 이 부분을 검증합니다.
- Compose `Vertices`는 활성 프레임마다 내부 배열(`40×60` 기준 약 `79KB`)을 할당합니다. 120Hz에서 `p95 > 11.1ms`이면 메쉬 칸 수를 줄이거나 다른 경로를 검토하는 후속 ADR을 씁니다.
- Android API 27의 오버레이(`setPixels` + `drawImageRect`)와 API 24~28 `drawBitmapMesh` 화질은 `NOT VERIFIED`입니다.
- iOS에서 `MotionDurationScale`이 실행 중 Reduce Motion 변경을 바로 반영하는지는 `NOT VERIFIED`입니다.

## Verification

- 공통 단위 테스트: `MochiPhysicsEngineTest`, `MochiMeshDeformerTest`, `MochiMaskBufferTest`, `MochiEditViewModelTest`, `MochiLayoutTest`, `BackStackTest`, `AdaptiveTest`.
- iOS 테스트: `MeshCanvasTest`(단위 메쉬 원본 일치, 선형 샘플링, 오버레이), `IosPhotoDecodeTest`(알파 보존), 정지 픽셀 비교, `IcecFlowUITests.testMochiEditFlow`.
- 명령: `./gradlew spotlessApply spotlessCheck`, `./gradlew assembleDebug`, `./gradlew test allTests`, iOS 프레임워크 링크와 `xcodebuild` 빌드.
- 수동 확인(`NOT VERIFIED`): Android API 27 에뮬레이터 `칠하기 → 당기기 → 반동`, 크래시 0건. 60/120Hz 기기 `p95` 프레임 시간과 유휴 `0fps`.
- 이 ADR을 `Accepted`로 올릴 때 위 결과를 이 절에 기록합니다.
