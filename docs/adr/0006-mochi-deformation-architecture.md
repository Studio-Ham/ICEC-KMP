# ADR-0006: 모찌 이미지 변형 공통 엔진·렌더링·저장 상한 아키텍처

> 상태: Proposed
> 결정일: 2026-11-30
> 대체 대상: 없음 ([ADR-0001](0001-face-analysis-route.md)·[ADR-0004](0004-common-mosaic-rendering.md)·[ADR-0005](0005-basic-photo-edit.md) 확장)
> 기준 원본: ICEC LLM Wiki `planning/mochi-deformation/feature-spec.md` (Gate 2 통과본) · [모찌 이미지 변형 Spec](../specs/mochi-deformation.md)

## Context

ICEC는 `PhotoPreview`(도구 팔레트)의 3번째 도구로 "모찌 이미지 변형"(`Route.MochiEdit`)을 추가합니다. 사용자는 정지 사진을 1손가락으로 당겨 탄성 변형하고 선택적으로 브러시·지우개·ML Kit 얼굴 자동 선택으로 변형 영역을 제한한 뒤 새 JPEG 정지 이미지로 저장합니다.

이 기능은 Architecture v1과 기존 ADR의 다음 기준을 확장하거나 바꿉니다.

1. **모듈 및 Navigation 경계**: [모듈 경계](../architecture/module-boundaries.md)와 [애플리케이션 아키텍처](../architecture/application-architecture.md)에 `Route.MochiEdit(photoId)`를 추가합니다. 신규 `:feature:mochi` 모듈을 만들지 `:feature:editor` 하위 패키지로 둘지 결정해야 합니다.
2. **메쉬 변형 렌더링 경로**: Compose Multiplatform 1.12.2에는 `DrawScope.drawVertices`가 없고 `Canvas.drawVertices`만 존재합니다. 바이트코드 및 공식 문서 검사 결과 Android `Canvas.drawVertices` 하드웨어 가속은 API 29부터 지원하고, iOS `ImageShader`는 Skia `SamplingMode.DEFAULT`(최근접 보간)를 사용합니다.
3. **고주사율 상태 분리**: 60/120fps 물리 적분 결과를 매 프레임 `StateFlow<UiState>`에 복사하면 전체 화면 recomposition과 GC 부하가 발생합니다.
4. **대용량 이미지 사전 상한 및 iOS 투명 PNG 보존**: Gate 2 결정 D5는 사후 `OutOfMemoryError` catch 대신 이미지 로드 시 플랫폼별 사전 픽셀 상한으로 저장 해상도를 결정하도록 요구합니다. 또한 기존 `IosPhotoLibrary.kt`의 `UIImageJPEGRepresentation` 변환은 PNG 알파 채널을 손실합니다.

## Options

### 결정 1: 모듈 배치

1. **신규 `:feature:mochi` + `:core:ui` 모듈 신설**: 모찌 변형 코드를 별도 Gradle 모듈로 격리합니다. 기존 `feature/editor`의 공용 UI(`SaveButton`, `ExitDialog`, `Saving`, `SaveErrorSnackbar`, `SaveError`, `saveOrError`)와 리소스 15종 이상을 `:core:ui`로 선제 이관해야 합니다. 의존성 그래프(`core:designsystem`, `platform:media`, `platform:face-detection`)는 `:feature:editor`와 동일합니다.
2. **`:feature:editor` 하위 패키지 `com.studioham.icec.feature.editor.mochi` 배치**: Gradle 모듈 수를 유지합니다. 공용 `internal` UI·리소스를 즉시 재사용하며 공개 표면은 `MochiEditScreen`과 `MochiEditViewModel` 두 개로 제한합니다.

### 결정 2: 렌더링 백엔드

1. **플랫폼별 저수준 그래픽 엔진 선제 도입 (Android AGSL/OpenGL + iOS Metal)**: 최대 GPU 성능을 얻을 수 있으나 셰이더·텍스처·오프스크린 저장 경로를 플랫폼마다 이중 구현하고 픽셀 일치를 별도 유지해야 합니다.
2. **공통 Kotlin 물리·메쉬 + Compose `Canvas.drawVertices` 우선 (최소 플랫폼 `expect/actual` 보완)**: 미리보기와 오프스크린 저장이 동일한 `commonMain` 메쉬·렌더링 함수를 공유합니다([ADR-0004](0004-common-mosaic-rendering.md) 원칙). 검증된 두 플랫폼 차이(iOS `SamplingMode.LINEAR` 셰이더, Android API 24~28 소프트웨어 `scratchBitmap` 폴백)만 좁은 `expect/actual`로 격리합니다.

### 결정 3: 대용량 저장 상한과 `PhotoLibrary` 계약

1. **기존 `original(id)` 유지 + `OutOfMemoryError` 사후 catch 폴백**: 48MP(192MB) 디코딩 자체가 OOM이나 iOS Jetsam 강제 종료를 유발합니다. Gate 2 결정 D5에 위배됩니다.
2. **`PhotoLibrary`에 `dimensions(id)`와 `decode(id, maxSidePx)` 추가 + 사전 픽셀 상한 판정**: 로드 시 픽셀 디코딩 없이 헤더 크기만 읽어 플랫폼 상한 초과 여부를 사전에 판정하고, 저장 시 상한 이하로 바로 디코딩합니다. 동시에 iOS `toImageBitmap()`을 `CGBitmapContextCreate` → Skia `Bitmap` 직접 변환으로 교체해 PNG 알파를 보존합니다.

## Decision

각 항목에서 **2번**을 선택합니다.

1. **모듈 배치**: 모찌 변형 기능은 `:feature:editor`의 `com.studioham.icec.feature.editor.mochi` 패키지에 둡니다. `Route.MochiEdit(photoId)`는 `PhotoPreview` 위에 `push`하고, 저장 성공 시 기존 `Route.Result(savedPhotoId)`를 변경 없이 `push`합니다.
2. **공통 물리·메쉬와 렌더링**:
   - 감쇠 스프링 물리(`MochiPhysicsEngine`), 메쉬 변형·안티폴드(`MochiMeshDeformer`), 8비트 마스크(`MochiMaskBuffer`)는 순수 Kotlin(`commonMain`)으로 구현합니다.
   - 화면 미리보기와 오프스크린 저장은 공통 `Canvas.drawVertices(vertices, BlendMode.Modulate, paint)` + `Color.White` 정점 색을 사용합니다.
   - iOS `ImageShader` 최근접 보간 결함은 4줄 `expect/actual`(`createLinearImageShader`)로 `SamplingMode.LINEAR`를 명시해 해결합니다.
   - Android API 24~28 하드웨어 `drawVertices` 미지원은 `supportsHardwareDrawVertices()`(`SDK_INT >= 29`)로 분기해 재사용 소프트웨어 `scratchBitmap`(≤ 1024px)에 동일한 `Canvas.drawVertices`를 그린 뒤 `drawImage`로 출력합니다. Android `View` interop은 도입하지 않습니다.
   - Android `drawBitmapMesh`, iOS 직접 Skia `drawVertices`, AGSL/Metal은 AC-21 실측 근거가 생길 때만 쓰는 폴백으로 기록합니다.
3. **고주사율 상태 분리**: `MochiUiState`(`StateFlow`)와 60/120fps 시뮬레이션 버퍼(`MochiSimulationState`, draw-phase `frameTick`)를 분리합니다. `withFrameNanos` 루프는 물리 활성 및 포그라운드 상태에서만 실행하고 정착·백그라운드 시 0fps로 중단합니다.
4. **사전 픽셀 상한과 iOS 알파 보존**:
   - `PhotoLibrary`에 `dimensions(id): IntSize?`와 `decode(id, maxSidePx): ImageBitmap`을 추가합니다.
   - 플랫폼 사전 픽셀 상한은 일반 기기 `16.7MP` / `4,096px`, 저메모리·구버전 기기 `12.6MP` / `4,096px`로 정해 12MP 표준 카메라 사진(`4032×3024`, `4080×3072`)의 원본 해상도를 보장하고 48MP·초대형 파노라마를 사전에 축소합니다.
   - `IosPhotoLibrary`의 `UIImageJPEGRepresentation` 경유 변환을 `CGBitmapContextCreate` → Skia `Bitmap` 직접 변환으로 교체해 PNG 알파를 보존하고 저장 시 피크 메모리를 줄입니다.

## Consequences

### 긍정적 영향

- Gradle 모듈 수와 기존 `EditorScreen`/`BasicEditScreen` 코드를 건드리지 않고 공용 저장·이탈 UI와 테스트 인프라를 재사용합니다.
- 미리보기와 저장이 동일한 `commonMain` 메쉬 수식과 `drawVertices`를 사용하므로 결과 일치를 `commonTest`와 `iosTest`로 자동 검증할 수 있습니다.
- Android API 24~28 빈 화면 위험, iOS 최근접 보간 계단 현상, iOS PNG 알파 소실, 48MP OOM·Jetsam 위험을 구현 전에 설계 단계에서 차단합니다.

### 비용과 위험

- `:feature:editor`는 총 5개 Route(`PhotoPreview`, `BasicEdit`, `FaceAnalysis`, `Editor`, `MochiEdit`)를 소유합니다. 2차 확장(v2)에서 MP4·GIF 녹화(`AnimatedMediaExporter`)를 추가할 때 `:core:ui`와 `:feature:mochi` 분리를 재검토합니다.
- Compose `Vertices` 생성자는 매 활성 프레임마다 내부 배열(`40×60` 기준 약 69KB)을 새로 할당합니다. 120Hz 기기에서 GC 지연이 `p95 > 11.1ms`를 유발하면 메쉬 칸 수를 `32×48`로 낮추거나 플랫폼 직접 `FloatArray` 경로로 전환하는 후속 ADR을 작성합니다.
- `PhotoLibrary` 인터페이스에 2개 메서드가 추가되므로 기존 테스트의 `FakeLibrary` 구현체(`GalleryViewModelTest`, `EditorSaveTest`, `BasicEditSaveTest` 등)에 2줄씩 구현 또는 기본 구현을 추가해야 합니다.
- 본 ADR이 `Accepted`로 승격될 때 [모듈 경계](../architecture/module-boundaries.md), [애플리케이션 아키텍처](../architecture/application-architecture.md), [플랫폼 기능 경계](../architecture/platform-capabilities.md)의 현재 기준 문서를 같은 변경 단위에서 함께 갱신합니다.

## Verification

- `./gradlew spotlessCheck assembleDebug test allTests`: `MochiPhysicsEngineTest`, `MochiMeshDeformerTest`, `MochiMaskBufferTest`, `SaveResolutionPolicyTest`, `MochiEditViewModelTest`, `BackStackTest`, `DecodeSizeTest` 통과
- `./gradlew :feature:editor:iosSimulatorArm64Test`: `MochiRenderSaveTest`(Skia `drawVertices` 변형·고정 영역 보존 ±2/255·투명 PNG `#FFFFFF` ±2/255·사전 축소 크기·iOS PNG 알파 보존) 통과
- Android API 24·27·28·34 에뮬레이터/실기기 호환성 확인: 크래시 0건, 경계 줄 0px, 기준 대비 채널 색 오차 ≤ ±2/255
- AC-21 실기기 벤치마크: 60Hz ≥ 55fps(p95 ≤ 16.7ms), 120Hz ≥ 90fps(p95 ≤ 11.1ms), 유휴 0fps, 12MP 저장 ≤ 1.5초, 48MP·파노라마 OOM 0건
