# ADR-0006: 모찌 이미지 변형 공통 엔진·렌더링·저장 상한 아키텍처

> 상태: Proposed
> 결정일: 2026-11-30
> 대체 대상: 없음 ([ADR-0001](0001-face-analysis-route.md)·[ADR-0004](0004-common-mosaic-rendering.md)·[ADR-0005](0005-basic-photo-edit.md) 확장)
> 기준 원본: ICEC LLM Wiki `planning/mochi-deformation/feature-spec.md` (Gate 2 통과본, `c1f28f1`) · [모찌 이미지 변형 Spec](../specs/mochi-deformation.md)

## Context

ICEC는 `PhotoPreview`(도구 팔레트)의 3번째 도구로 "모찌 이미지 변형"(`Route.MochiEdit`)을 추가합니다. 사용자는 정지 사진을 1손가락으로 당겨 탄성 변형하고, 선택적으로 브러시·지우개·ML Kit 얼굴 자동 선택으로 변형 영역을 지정한 뒤 새 JPEG 정지 이미지로 저장합니다.

이 기능은 Architecture v1과 기존 ADR의 다음 기준을 확장합니다.

1. **모듈 및 Navigation 경계**: [모듈 경계](../architecture/module-boundaries.md)와 [애플리케이션 아키텍처](../architecture/application-architecture.md)에 `Route.MochiEdit(photoId)`를 추가합니다. 신규 `:feature:mochi` 모듈을 만들지 `:feature:editor` 하위 패키지로 둘지 결정해야 합니다. 또한 `Architecture v1`은 feature 모듈의 네이티브 `Bitmap`/`UIImage`/`CGImage` 직접 의존을 금지합니다.
2. **메쉬 변형 렌더링 경로**: Compose Multiplatform 1.12.2에는 `DrawScope.drawVertices`가 없고 `Canvas.drawVertices`만 있습니다. Android 공식 Hardware Acceleration 문서와 `android.jar` 검증 결과, `Canvas.drawVertices` 하드웨어 가속은 API 29부터 지원하고 `Canvas.drawBitmapMesh` 하드웨어 가속은 API 18부터 지원합니다. 또한 iOS `ImageShader`는 Skiko `SamplingMode.DEFAULT`(최근접 보간)를 사용합니다.
3. **고주사율 상태 분리**: 60/120fps 물리 적분 결과를 매 프레임 `StateFlow<UiState>`에 복사하면 전체 화면 recomposition과 GC 부하가 발생합니다.
4. **대용량 이미지 사전 상한과 iOS 투명 PNG 보존**: Gate 2 결정 D5는 사후 `OutOfMemoryError` catch 대신 이미지 로드 시 플랫폼별 사전 픽셀 상한으로 저장 해상도를 결정합니다. 기존 `IosPhotoLibrary.kt:343`의 `toImageBitmap()`(`UIImageJPEGRepresentation`) 변환은 PNG 알파를 손실하지만, 기존 화면의 회귀를 막아야 합니다(D12).

## Options

### 결정 1: 모듈 배치와 네이티브 그래픽 어댑터 위치

1. **신규 `:feature:mochi` + `:core:ui` 모듈 신설**: 모찌 변형 코드를 별도 Gradle 모듈로 분리합니다. 기존 `feature/editor`의 공용 UI(`SaveButton`, `ExitDialog`, `Saving`, `SaveErrorSnackbar`, `SaveError`, `saveOrError`)와 리소스를 `:core:ui`로 선제 이관해야 합니다. 의존성 그래프는 `:feature:editor`와 동일합니다.
2. **`:feature:editor` 하위 패키지 `com.studioham.icec.feature.editor.mochi` + 네이티브 그래픽 어댑터는 `:platform:media`의 `com.studioham.icec.media.graphics`에 격리**: Gradle 모듈 수를 유지합니다. `:feature:editor`는 `androidMain`/`iosMain` 없이 100% `commonMain`을 유지합니다. 네이티브 `Bitmap`/Skia를 다루는 좁은 어댑터(`com.studioham.icec.media.graphics.MeshCanvas`·`MaskOverlaySurface`, `PhotoLibrary` 상한·디코딩)는 이미 `compose.ui`와 네이티브 비트맵 경계를 소유한 `:platform:media`에 둡니다.

### 결정 2: 렌더링 백엔드와 Android API 24~28 대응

1. **플랫폼별 저수준 그래픽 엔진 선제 도입 (Android AGSL/OpenGL + iOS Metal)**: 최대 GPU 성능을 얻을 수 있으나 셰이더·텍스처·오프스크린 저장 경로를 이중 구현해야 합니다.
2. **공통 `Canvas.drawVertices` 기본 + Android API 24~28 화면 미리보기는 `Canvas.drawBitmapMesh` 사용**:
   - 메쉬가 규칙 격자(`cols × rows`)이므로 `drawBitmapMesh`의 행 우선 정점 배열과 그대로 일치합니다.
   - `drawBitmapMesh`는 API 18부터 하드웨어 가속을 지원하므로 추가 `scratchBitmap`, 클리어, 좌표 재스케일이 필요 없습니다.
   - 오프스크린 저장은 소프트웨어 캔버스이므로 Android API 24~37과 iOS 모두 공통 `Canvas.drawVertices`를 사용합니다.
   - iOS `ImageShader` 최근접 보간 결함은 `:platform:media`의 `createLinearImageShader`에서 `SamplingMode.LINEAR`를 명시해 해결합니다.

### 결정 3: 사전 저장 상한과 iOS 알파 보존 (`PhotoLibrary`)

1. **`feature/editor`에 `expect` 함수로 기기 상한 조회 + 기존 `IosPhotoLibrary.toImageBitmap()` 일괄 교체**: Android에서 `Context` 주입 경로가 따로 필요하고, 기존 Gallery·PhotoPreview·Editor·BasicEdit·Result의 디코딩 경로에 회귀 위험이 생깁니다.
2. **`PhotoLibrary`(`:platform:media`)에 기본 구현을 가진 `saveResolutionCap`, `dimensions`, `decode` 추가 + iOS 알파 변환을 `decode()`에만 격리**:
   - `AndroidPhotoLibrary`가 이미 가진 `Context`로 기기 메모리 등급을 판정합니다(D8).
   - 신규 인터페이스 멤버에 기본 구현을 두어 기존 테스트 Fake 6개를 수정하지 않습니다(D9).
   - 기존 `IosPhotoLibrary.toImageBitmap()`은 유지하고 신규 `decode(id, maxSidePx)`에서만 `CGBitmapContextCreate` → Skia `ColorType.RGBA_8888`(`OPAQUE`/`PREMUL`) 변환을 수행합니다(D12).

## Decision

각 결정에서 **2번**을 선택합니다.

1. **모듈 경계**:
   - 모찌 변형 기능은 `:feature:editor`의 `com.studioham.icec.feature.editor.mochi` 패키지에 둡니다.
   - 공개 표면은 `MochiEditScreen`, `MochiEditViewModel`, `MochiSaveSnapshot`(`public` 클래스, 생성자·속성 `internal`)과 공개 시그니처 계약 타입으로 제한합니다. 계약 타입은 `MochiToolMode`, `MaskBrushTool`, `MochiParams`, `MochiNotice`, `MochiUiState`, `MochiIntent`, `MochiEffect`입니다.
   - `Route.MochiEdit(photoId)`는 `PhotoPreview` 위에 `push`하고, 저장 성공 시 기존 `Route.Result(savedPhotoId)`를 변경 없이 `push`합니다.
   - 네이티브 이미지·캔버스 어댑터(`MeshCanvas`, `MaskOverlaySurface`)는 `:platform:media`의 `com.studioham.icec.media.graphics`에 격리합니다. 이로써 `:feature:editor`는 100% `commonMain`을 유지합니다(`expect class MaskOverlaySurface`용 `-Xexpect-actual-classes` 설정).
2. **공통 물리·메쉬와 렌더링**:
   - 감쇠 스프링 물리(`MochiPhysicsEngine`), 메쉬 변형·안티폴드(`MochiMeshDeformer`, `displacementUv` 정본), 8비트 마스크(`MochiMaskBuffer`, `vertexWeights` 소유)는 순수 Kotlin(`commonMain`)으로 구현합니다.
   - 공통 삼각형 인덱스 `mochiMeshIndices`와 역변환 `toOriginal`은 Android `drawBitmapMesh`와 같은 좌상–우하 분할 `(v00, v01, v11)`·`(v00, v11, v10)`으로 통일합니다(D01).
   - 화면 미리보기(Android API 29+, iOS)와 오프스크린 저장(Android API 24~37, iOS)은 공통 `Canvas.drawVertices(vertices, BlendMode.Modulate, paint)` + `Color.White` 정점 색을 사용합니다. 커스텀 마스크 저장 시 `MochiSaveSnapshot`의 `maskWeights`로 가중치 0 픽셀을 원본으로 복원하는 이진 합성(`DstIn`·`DstOver`)을 추가합니다(D02).
   - Android API 24~28 화면 미리보기는 `com.studioham.icec.media.graphics.drawMeshGrid`에서 지연 평가로 `Vertices`와 `BitmapShader` 생성을 건너뜁니다. `paint.shader = null`과 `FilterQuality.Low`(`isFilterBitmap = true`)를 설정해 `nativeCanvas.drawBitmapMesh`를 호출합니다(API 18+ 하드웨어 가속, 추가 비트맵 없음).
   - iOS `ImageShader`는 `com.studioham.icec.media.graphics.createLinearImageShader`에서 `SamplingMode.LINEAR`를 명시하고 `.asComposeShader()`로 변환합니다.
   - 마스크 오버레이는 `com.studioham.icec.media.graphics.MaskOverlaySurface`가 단일 버퍼를 재사용해 프레임당 힙 할당을 0으로 유지합니다. Android는 dirty rect `setPixels`를 사용하고, iOS는 dirty rect만 Kotlin 버퍼에 premultiplied `BGRA_8888`로 기록한 뒤 전체 `ByteArray`를 `installPixels`로 재연결합니다.
   - 변형 사진 위 오버레이 렌더링은 두 번째 `MochiRenderer`(`MochiSimulationState.maskRenderer`)를 공유하며, iOS 픽셀 변경 시 `invalidate(imageChanged = true)`로 셰이더를 재생성합니다(D01).
   - Reduce Motion 감지는 Compose 공통 `MotionDurationScale.scaleFactor == 0f`를 읽고 `LaunchedEffect(reduceMotion)` 안에서 `MochiIntent.UpdateReduceMotion`으로 전달합니다(별도 `expect/actual` 없음, D13).
3. **고주사율 상태 분리**: `MochiUiState`(`StateFlow`)와 60/120fps 시뮬레이션 버퍼(`MochiSimulationState`, draw-phase `frameTick`, `runsFrameLoop`/`runFrames`, `MochiRenderer` 내부 `Vertices`·`Shader` 캐시)를 분리합니다. `withFrameNanos` 루프는 물리 활성 및 포그라운드 상태에서만 실행하고 정착·백그라운드 시 `0fps`로 중단합니다.
4. **사전 픽셀 상한, 백그라운드 저장 유지와 iOS 알파 보존**:
   - `PhotoLibrary`에 기본 구현이 있는 `saveResolutionCap`, `dimensions(id)`, `decode(id, maxSidePx)`, `keepAlive(block)`을 추가합니다(D9·D04).
   - 플랫폼 사전 픽셀 상한은 일반 기기(4GiB 이상) `16,777,216px` / `4,096px`, 저메모리·구버전 기기 `12,600,000px` / `4,096px`로 정합니다.
   - `IosPhotoLibrary.keepAlive`는 `beginBackgroundTaskWithExpirationHandler`~`endBackgroundTask`로 실행 시간을 확보합니다. `MochiEditViewModel.save()`가 저장 전체(`decode`·렌더·`save`)를 감싸고 `IosPhotoLibrary.save()`도 재사용합니다(D04).
   - 기존 `IosPhotoLibrary.toImageBitmap()`은 수정하지 않습니다. 신규 `decode()`에서만 회전 전 원본 `CGImage` 알파를 판별한 뒤 `CGBitmapContext`(`kCGImageAlphaPremultipliedLast`) → Skia `ColorType.RGBA_8888`(`OPAQUE`/`PREMUL`) 변환을 사용합니다.

## Consequences

### 긍정적 영향

- Gradle 모듈 수, 기존 `EditorScreen`/`BasicEditScreen` 코드, 기존 `IosPhotoLibrary` 디코딩 경로, 기존 테스트 Fake 6개를 건드리지 않습니다.
- `:feature:editor`가 네이티브 `Bitmap`/Skia 의존성 없는 순수 `commonMain`을 유지해 Architecture v1의 모듈 경계 원칙을 지킵니다.
- Android API 24~28에서 추가 비트맵 없이 하드웨어 가속 미리보기를 제공하고, iOS 최근접 보간 계단 현상과 PNG 알파 손실, 48MP OOM·Jetsam 위험을 설계 단계에서 차단합니다.

### 비용과 위험

- `:feature:editor`는 총 5개 Route(`PhotoPreview`, `BasicEdit`, `FaceAnalysis`, `Editor`, `MochiEdit`)를 소유합니다. 2차 확장(v2)에서 `AnimatedMediaExporter`가 추가될 때 `:core:ui`, `:feature:mochi`, `:platform:image` 분리를 재검토합니다.
- Compose `Vertices` 생성자는 활성 프레임마다 내부 배열(`40×60` 기준 약 `79KB`)을 새로 할당합니다. 120Hz 실측에서 `p95 > 11.1ms`이면 메쉬 칸 수를 `32×48`로 조정하거나 직접 `FloatArray` 경로로 전환하는 후속 ADR을 작성합니다.
- `MotionDurationScale`이 iOS 앱 실행 중 설정 변경을 실시간 반영하는지는 실기기에서 확인해야 합니다(`NOT VERIFIED`).
- 본 ADR이 `Accepted`로 승격될 때 [애플리케이션 아키텍처](../architecture/application-architecture.md), [Spec 인덱스](../specs/README.md), [ADR 인덱스](README.md)를 함께 갱신합니다([모듈 경계](../architecture/module-boundaries.md)와 [플랫폼 기능 경계](../architecture/platform-capabilities.md)에는 `:platform:media`의 `com.studioham.icec.media.graphics`와 `keepAlive` 책임을 사전 동기화했습니다).

## Verification

### 확인 완료 (T1~T8 · FIX1~FIX4, `feat/mochi-deformation` `3f7323e`, P6-A3 Gate PASS WITH ISSUES)

- `./gradlew spotlessCheck assembleDebug :androidApp:bundleRelease test allTests`: 총 246건 통과(`commonTest` 107건 × Android/iOS + `androidHostTest` 6건 + `iosTest` 26건).
  - 모찌 공통 단위 테스트: `SaveResolutionPolicyTest` 5, `MochiPhysicsEngineTest` 12, `MochiMeshDeformerTest` 7, `MochiMaskBufferTest` 10, `MochiEditViewModelTest` 24, `MochiLayoutTest` 2.
  - 연동·Android 테스트: `BackStackTest` 7, `AdaptiveTest` 4, `ZoomTest` 5, `DecodeSizeTest` 6건 통과.
- `./gradlew :platform:media:iosSimulatorArm64Test :feature:editor:iosSimulatorArm64Test`:
  - `IosPhotoDecodeTest` 5건, `MeshCanvasTest` 4건(반투명 오버레이 premultiplied RGB 오차 포함) 통과.
  - `MochiRenderSaveTest` 5건(마스크 가중치 0 픽셀 원본 복원 포함), `MochiViewModelSaveTest` 2건 통과.
- iOS UI 테스트 (iPhone 17 Pro, iOS 26.4.1): FIX3 후 `IcecFlowUITests` 6/6 통과, FIX4 후 `testMochiEditFlow` 통과(Swift 파일 무변경). 검증 흐름은 드래그 변형, Undo/Redo, 원본 비교, 저장, Result `Edit again`, 핀치 줌 AC-06, 얼굴 자동 선택 AC-08, 이탈 Dialog입니다.

### 승격 전 확인 예정 · 미검증 (`NOT VERIFIED`)

- Android API 24·27 에뮬레이터·실기기 수동 검증(`NOT VERIFIED`): 크래시 0건, 경계 줄 0px, 기준 렌더 대비 채널 색 오차 `≤ ±2/255`.
- AC-21 실기기 벤치마크(`NOT VERIFIED`, Pixel_10_Pro API 37 에뮬레이터 참고값 `p95 21ms`·유휴 `0fps`만 확보):
  - 목표: 60Hz ≥ 55fps(`p95 ≤ 16.7ms`), 120Hz ≥ 90fps(`p95 ≤ 11.1ms`), 유휴 `0fps`, 12MP 저장 ≤ 1.5초, 48MP·파노라마 OOM 0건.
  - 메쉬 칸 수(`32×48`·`40×60`·`48×72`) 확정 실험.
- TalkBack/VoiceOver 수동 점검, iOS 글자 200%, iOS Reduce Motion 실시간 반영, iOS `keepAlive` 백그라운드 연장(`NOT VERIFIED`).
