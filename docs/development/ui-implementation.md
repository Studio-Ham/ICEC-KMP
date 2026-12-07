# UI 구현 규칙

> 상태: Accepted
> SSOT: Git Repository
> 최종 검토일: 2026-12-06

이 문서는 Compose Multiplatform UI와 Android 릴리스 축소 구현 규칙을 정의합니다. 제품 요구사항과 UX 정책은 [ICEC LLM Wiki](../references/llm-wiki.md)를 따릅니다. 시각 디자인 원본은 [제품·UX·디자인 참조](../references/product-design.md)의 Figma 문서를 따릅니다. Composable 기본 규칙은 루트 [`AGENTS.md`](../../AGENTS.md) 5절을 따릅니다.

## 1. 터치 영역

- 모든 탭 대상은 가로와 세로 모두 `48.dp` 이상의 터치 영역을 가져야 합니다.
- 보이는 크기보다 터치 영역이 작으면 보이는 크기를 유지한 채 누르는 영역만 넓힙니다.
- 아이콘 버튼은 바깥 컨테이너 또는 `padding(...)` 앞의 `Modifier`에 `size(48.dp)`와 `clickable(role = Role.Button, ...)`을 적용합니다.
- 그다음 안쪽 `padding(...)`이나 자식 요소로 아이콘 여백을 맞춥니다. (`EditorScreen.kt`, `FaceAnalysisScreen.kt`, `GalleryScreen.kt`)
- 작은 텍스트 칩과 보조 액션은 바깥 `Box`에 `sizeIn(minWidth = 48.dp, minHeight = 48.dp)`와 `clickable(...)`을 둡니다.
- 시각 요소는 바깥 `Box` 안쪽에서 크기, 배경과 테두리를 그립니다. (`EditorScreen.kt` `SelectAllChip`, `SaveErrorSnackbar` 액션, `GalleryScreen.kt` `TextAction`)
- 칩 주변에 `48.dp` 사각 리플을 보이지 않으려면 `clickable`에 `interactionSource = null, indication = null`을 넘깁니다.
- 전체 폭 버튼과 다이얼로그 버튼은 `heightIn(min = 48.dp)` 이상으로 최소 높이를 보장합니다. (`ResultScreen.kt`, `EditorScreen.kt`)

## 2. 큰 글자

- 텍스트를 담은 컨테이너는 고정 `height(...)` 대신 `heightIn(min = ...)`을 사용합니다.
- 시스템 글꼴 크기를 키워도 텍스트가 잘리지 않게 컨테이너 높이가 늘어나야 합니다.
- 상단 바(`56.dp`·`57.dp`), 주요 버튼(`56.dp`), 다이얼로그 버튼(`48.dp`)과 Snackbar(`48.dp`)는 모두 `heightIn(min = ...)`을 사용합니다.
- 가로로도 글자가 커지는 액션은 `sizeIn(minWidth = 48.dp, minHeight = 48.dp)`을 사용합니다. (`GalleryScreen.kt` `TextAction`, `EditorScreen.kt` `SaveErrorSnackbar`)

## 3. Adaptive 레이아웃

- 2단 배치 판정은 `core/designsystem`의 `Adaptive.kt`에 있는 `isTwoPane()`을 사용합니다.
- `isTwoPane(width, height)`는 창 폭 `600.dp` 이상 또는 창 높이 `480.dp` 미만일 때 `true`를 반환합니다. (`AdaptiveTest.kt` 참조)
- 폭 `600.dp` 이상은 태블릿과 펼친 폴더블을 다룹니다.
- 높이 `480.dp` 미만은 가로 방향 휴대폰을 다룹니다.
- `isTwoPane()`은 `LocalWindowInfo.current.containerSize`를 `LocalDensity.current`로 `Dp` 변환해 판정합니다.
- 넓은 화면에서 버튼과 안내 문구가 과하게 늘어나지 않게 `widthIn(max = ContentMaxWidth)`(`480.dp`)를 적용합니다. (`HomeScreen.kt`, `GalleryScreen.kt`, `FaceAnalysisScreen.kt`)
- 사진 그리드는 `GridCells.Adaptive(120.dp)`를 사용합니다. (`GalleryScreen.kt`)
- 2단 편집 패널의 얼굴 목록은 `GridCells.FixedSize(84.dp)`를 사용합니다. (`EditorScreen.kt`)
- 1단 트리와 2단 트리를 전환할 때는 UI 상태를 `if (twoPane)` 분기 바깥으로 끌어올립니다.
- `rememberZoomState()`, `rememberLazyListState()`와 `rememberLazyGridState()`를 분기 바깥에 두어 회전 시 확대·이동과 스크롤 위치를 유지합니다. (`EditorContent`, `ResultContent`)

### 도구 팔레트와 힌지

- 힌지 위치는 `core/designsystem`의 `separatingHinges()`로 읽습니다.
- `separatingHinges()`는 분리형 힌지의 창 좌표(px)를 반환합니다. Android는 `WindowInfoTracker`를 사용합니다. iOS는 빈 목록을 반환합니다.
- 힌지가 본문을 가르는지는 `hingeSplit(area, hinges)`로 판정합니다. `area`는 본문의 `boundsInWindow()`입니다. (`AdaptiveTest.kt` 참조)
- 분리형 힌지가 본문을 가르면 힌지 앞 영역에 사진을 둡니다. 힌지 뒤 영역에 팔레트를 둡니다. 이 규칙은 `isTwoPane()`보다 우선합니다.
- 힌지가 없으면 `isSideBySide()`가 `true`일 때만 팔레트와 기본 편집 조절 열을 사진 오른쪽에 둡니다. `isSideBySide()`는 `isTwoPane()`이 `true`이고 창 폭이 `580.dp` 이상일 때 `true`입니다. (`AdaptiveTest.kt` 참조)
- 폭 조건은 높이 `480.dp` 미만의 좁은 분할 창을 1단으로 유지합니다.
- 팔레트 벡터(`palette_background.xml`)와 원형 버튼은 한 Composable(`ToolPalette`)로 배치합니다. 힌지가 팔레트와 버튼 사이를 지나가지 않습니다.
- 팔레트 배율은 최대 `1.25`입니다. 배율 `0.75`에서 버튼 지름은 `48.dp`입니다. (`PhotoPreviewScreen.kt`)
- 영역이 배율 `0.75`의 팔레트보다 작으면 팔레트 그래픽을 그리지 않습니다. 이때 `48.dp` 원형 버튼 두 개만 가로로 둡니다.
- 비율 칩과 도구 버튼은 Figma 폭(`76.dp`, `104.dp`)을 최대 폭으로 사용합니다. 좁은 창에서는 같은 줄의 폭을 나눠 모두 표시합니다.
- 자르기 영역의 좌우 여백은 `WindowInsets.systemGestures`와 `16.dp` 중 큰 값을 사용합니다. 자르기 모서리가 Android 가장자리 뒤로가기 제스처 영역에 들어가지 않습니다. (`BasicEditScreen.kt` `CropPhoto`)

## 4. 확대·이동

- 확대·이동은 `core/designsystem`의 `Zoom.kt`에 있는 `ZoomState`, `fitRect()`, `rememberZoomState()`와 `Modifier.zoomable()`을 사용합니다.
- 최대 배율은 `4f`(`ZoomState.MAX_SCALE`)입니다.
- `1x` 배율에서는 한 손가락 이동을 무시합니다.
- 확대 상태에서는 `clampOffset()`으로 사진 밖 빈 영역이 보이지 않게 이동 범위를 제한합니다.
- 사진, 얼굴 가이드, 체크 배지, 모자이크 미리보기와 자르기 상자는 `Canvas` 안에서 `zoom.photoRect(imageSize, size)` 한 번의 변환으로 그립니다. (`EditorScreen.kt` `Photo`, `ResultScreen.kt` `ZoomableImage`, `BasicEditScreen.kt` `CropPhoto`)
- `Canvas` 전체를 `graphicsLayer`로 확대하지 않습니다.
- 선 두께와 배지 반지름은 화면 `dp.toPx()`를 유지합니다.
- 사진 위 탭·드래그 판정도 같은 `zoom.photoRect(imageSize, viewport)`를 호출해 좌표를 계산합니다. (`EditorScreen.kt` `Photo`, `BasicEditScreen.kt` `CropPhoto`)
- 한 손가락 드래그를 콘텐츠가 쓰는 화면은 `Modifier.zoomable(state, singleFingerPan = false)`를 사용합니다. 이때 두 손가락 이상만 확대·이동합니다.
- `singleFingerPan = false`를 쓰면 콘텐츠의 `pointerInput` 뒤에 `zoomable`을 둡니다. 핀치가 시작되면 콘텐츠의 드래그가 취소됩니다. (`BasicEditScreen.kt` 자르기 상자)
- 확대 상태의 한 손가락 이동은 콘텐츠의 드래그 처리에서 `ZoomState.onGesture(위치, 이동량, 1f, fit, viewport)`를 호출합니다. 기본 편집은 자르기 모서리가 아닌 드래그를 사진 이동으로 처리합니다.
- 얼굴 박스가 겹치면 가장 작은 박스를 선택합니다.
- `rememberZoomState()`는 `rememberSaveable`로 상태를 저장해 화면 이동과 구성 변경 뒤에도 배율과 위치를 유지합니다.

## 5. 접근성 의미

- 화면 제목, 빈 상태·오류 제목과 다이얼로그 제목에는 `Modifier.semantics { heading() }`을 붙입니다.
- 진행 상태 안내와 오류 Snackbar에는 `Modifier.semantics { liveRegion = LiveRegionMode.Polite }`를 붙입니다. (`FaceAnalysisScreen.kt`, `EditorScreen.kt`, `GalleryScreen.kt`)
- 여러 자식 텍스트를 한 번에 알려야 하는 진행 오버레이는 `semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }`를 사용합니다. (`EditorScreen.kt` `Saving`)
- 아이콘과 여러 텍스트가 하나의 값을 이루면 상위 컨테이너에 `clearAndSetSemantics { contentDescription = ... }`를 적용해 한 문장으로 읽히게 합니다.
- 예로 `EditorScreen.kt` 상단 카운터는 검출 수와 선택 수를 `Res.string.editor_counter` 한 문장으로 합칩니다.
- 선택 가능한 얼굴 항목은 `semantics`에 `contentDescription`과 `selected` 상태를 설정하고 `Role.Checkbox`로 클릭을 연결합니다. (`EditorScreen.kt` `FaceItem`)
- 사진 그리드 타일은 썸네일 `Image`의 `contentDescription`을 `null`로 두고 타일 컨테이너에 날짜 기반 `contentDescription`과 `Role.Button`을 설정합니다. (`GalleryScreen.kt` `PhotoTile`)
- 인접 텍스트가 의미를 이미 전달하는 장식 아이콘은 `Image(..., contentDescription = null)`로 둡니다.
- 단독 아이콘 버튼(뒤로 가기, 맨 위로 버튼)과 홈 브랜드 로고에만 `stringResource(...)`로 `contentDescription`을 둡니다.

## 6. 햅틱

- 햅틱은 `LocalHapticFeedback.current`를 사용합니다.
- 햅틱은 얼굴 선택 토글과 저장 완료에만 사용합니다. (`EditorScreen.kt`)
- 얼굴을 선택할 때는 `HapticFeedbackType.ToggleOn`, 선택을 해제할 때는 `HapticFeedbackType.ToggleOff`를 호출합니다.
- 저장 완료(`EditorEffect.Saved`) 시에는 화면 이동 직전에 `HapticFeedbackType.Confirm`을 호출합니다.
- 일반 버튼 이동, 스크롤, 뒤로 가기와 오류 표시에는 햅틱을 사용하지 않습니다.

## 7. 문자열·아이콘

- UI 문자열은 각 모듈의 `src/commonMain/composeResources/` 아래 `values/strings.xml`(영어)과 `values-ko/strings.xml`(한국어)에 둡니다.
- 각 모듈 `build.gradle.kts`에서 `compose.resources { packageOfResClass = "..." }`를 지정합니다.
- 공통 UI에서는 `stringResource()`, `pluralStringResource()`와 `stringArrayResource()`로 문자열을 읽습니다.
- Composable 코드에 사용자에게 보이는 문자열을 직접 쓰지 않습니다.
- Android 런처 이름(`androidApp/src/main/res/values/strings.xml`의 `app_name`)처럼 플랫폼 매니페스트가 직접 읽는 문자열만 플랫폼 리소스에 둡니다.
- Figma에서 내보낸 SVG 아이콘과 벡터 그래픽은 Android VectorDrawable XML로 변환해 `src/commonMain/composeResources/drawable/`에 둡니다.
- 여러 모듈이 함께 쓰는 아이콘(`ic_gallery`, `ic_retry`)은 `core/designsystem/src/commonMain/composeResources/drawable/`에 둡니다.
- `core/designsystem/build.gradle.kts`에서 `publicResClass = true`를 설정해 다른 모듈이 `com.studioham.icec.designsystem.resources.Res`로 접근하게 합니다.
- 버튼 안의 아이콘은 `16.dp` 크기를 사용합니다.
- 변환한 벡터는 공통 코드에서 `painterResource(Res.drawable.<이름>)`로 읽습니다.
- 시각 에셋 원본 관리는 [제품·UX·디자인 참조](../references/product-design.md)를 따릅니다.

## 8. 릴리스 축소 (R8)

- `androidApp/build.gradle.kts`의 `release` 빌드는 `isMinifyEnabled = true`와 `isShrinkResources = true`를 켭니다.
- AGP 8 기본값인 R8 full mode는 코드에서 직접 참조하지 않는 생성자와 클래스를 제거합니다.
- ML Kit은 Firebase `ComponentDiscovery`가 매니페스트 메타데이터에서 Registrar 클래스 이름을 읽어 리플렉션으로 기본 생성자를 호출합니다. (`FaceRegistrar`, `CommonComponentRegistrar`, `VisionCommonRegistrar`)
- 라이브러리 consumer 규칙이 이 생성자를 보존하지 않으면 릴리스 빌드 실행 시 `NullPointerException`이 발생합니다.
- 따라서 `androidApp/proguard-rules.pro`에 다음 keep 규칙을 유지합니다.

```proguard
-keep class * implements com.google.firebase.components.ComponentRegistrar { <init>(); }
```

- Metro는 컴파일 타임에 의존성 그래프를 생성하므로 리플렉션용 keep 규칙이 필요하지 않습니다.
- Compose Multiplatform 리소스는 `assets/composeResources/`에 들어가므로 `isShrinkResources`가 제거하지 않습니다.
- `androidApp/proguard-rules.pro`는 최소로 유지합니다.
- 릴리스 빌드 크래시나 누락 클래스 보고를 확인한 경우에만 keep 규칙을 추가합니다.
- 새 라이브러리를 추가하거나 DI·리플렉션·네이티브 SDK 구성을 바꾸면 Debug 빌드 외에 Release APK를 빌드해 실제 실행을 확인합니다.

## 9. iOS 네이티브 내비게이션 버튼

- `core/designsystem`의 `NavigationButton`은 뒤로가기와 갤러리 맨 위로 버튼에만 적용합니다.
- iOS 26 이상은 `iosMain`의 `UIVisualEffectView`와 인터랙티브 `UIGlassEffect`를 사용합니다.
- Android와 iOS 26 미만은 호출부의 기존 Compose 버튼을 표시합니다.
- feature는 공통 리소스의 접근성 이름과 기존 클릭 동작을 전달합니다.
- UIKit 타입과 OS 버전 검사는 `iosMain` 내부에 둡니다.
- 버튼의 터치 영역은 `48.dp`를 유지합니다.
- iOS 네이티브 유리 원의 지름은 뒤로가기 `36pt`, 갤러리 맨 위로 `44pt`입니다(`NavigationIcon.glassSize`). 유리 원은 `48.dp` 터치 영역의 가운데에 놓입니다.
- SF Symbol 크기는 뒤로가기 `18pt`, 맨 위로 `17pt`입니다.
- 네이티브 버튼은 SF Symbols와 시스템 Glass 표현을 사용합니다.
- 사진과 도구 패널의 배치는 유지합니다.
- `UIKitInteropProperties.placedAsOverlay`는 네이티브 버튼을 Compose 위에 배치합니다.
- 이탈 확인, 저장 중 화면 또는 모찌 영상 결과가 열리면 호출부는 `useNativeGlass = false`를 전달합니다.
- 이 상태에서는 iOS 26 이상도 네이티브 대신 Compose로 그린 유리 모양(반투명 원과 같은 글리프)이 오버레이 아래에 남습니다.
- 네이티브 유리는 같은 화면 안의 Compose 애니메이션을 따라가지 못하고 항상 Compose 위에 그려집니다.
- iOS 26 이상의 기본 경로는 화면마다 `ComposeUIViewController`를 두는 `core/navigation`의 `NativeNavHost`입니다. 네이티브 유리는 시스템 push·pop과 함께 움직입니다([ADR-0009](../adr/0009-ios-native-navigation-shell.md)).
- iOS 26 미만과 `ICECComposeNavigation` 되돌리기 경로는 `ComposeNavHost`를 사용합니다. 전환 중인 화면에는 `LocalEntrySettled`가 `false`입니다. `RouteContent`는 이 값을 `LocalNativeGlassEnabled`에 연결합니다. 되돌리기 경로에서는 전환이 끝나면 네이티브 유리를 다시 표시할 수 있습니다([ADR-0010](../adr/0010-core-navigation-module.md)).
- 버튼의 VoiceOver 이름과 클릭 역할은 네이티브 접근성 속성(`accessibilityLabel`, `UIAccessibilityTraitButton`)으로 전달합니다.
- 홈과 사진 결과에는 네이티브 유리를 적용하지 않습니다.
- 투명도 줄이기와 동작 줄이기는 UIKit 시스템 표현을 따릅니다.
- iOS 26의 승인 화면과 대체된 노드는 [ICEC-Design의 작은 버튼 승인 기록](https://github.com/Studio-Ham/ICEC-Design/blob/main/docs/references.md#ios-liquid-glass-2026-12-06)에서 확인합니다.
- 원형 외형은 `UICornerConfiguration.capsuleConfiguration()`을 사용하고, 다크 캔버스 위 유리 질감을 위해 어두운 특성(`UIUserInterfaceStyleDark`)과 반사 하이라이트(투명도 줄이기 시 숨김)를 적용합니다.
- `UIGlassEffect`는 다크 특성을 먼저 고정한 뒤 애니메이션 없이 연결해 라이트 모드 기기에서도 화면 전환 시 밝은 유리 플래시가 생기지 않게 합니다.
- `UIGlassEffect.setInteractive(true)`와 `UIKitInteropInteractionMode.NonCooperative`로 iOS 26 물방울 터치 반응(굴절·광택·복원)을 지연 없이 제공합니다.
- Figma Pressed 변형의 외형은 뒤로가기 40pt와 갤러리 맨 위로 50pt입니다. 앱은 누름 효과를 UIKit에 위임합니다. 실제 최대 지름과 접근성 설정에 따른 효과는 iOS 실기기에서 검증합니다.
- 각 화면의 `NavigationGlassView`가 자신의 클릭 콜백과 터치 추적을 독립 소유하며 `UIButton`의 highlighted 상태를 사용하지 않습니다.
- iOS 26의 화면 이동 정책은 [Wiki의 화면 이동 표](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-overview.md#ios-navigation)를 따릅니다. 얼굴 분석 중·모찌 녹화 중의 시각 기준은 [ICEC-Design의 Adaptive 승인 기록](https://github.com/Studio-Ham/ICEC-Design/blob/main/docs/references.md#ios-adaptive-2026-12-06)에서 확인합니다.

### 9.0 iOS 26 화면 이동과 이탈 확인

- 네이티브 내비게이션 바는 숨깁니다. 화면은 승인된 Compose 상단 바를 그립니다.
- 가장자리 스와이프의 네이티브 pop은 Gallery, PhotoPreview와 FaceAnalysis에서만 시작합니다.
- BasicEdit, Editor, MochiEdit와 Result에서는 `NavigationBackHandler`가 가장자리 스와이프를 받습니다. 화면과 저장 상태에 따른 동작은 Wiki 화면 이동 표를 따릅니다. 모찌 영상 결과에서 iOS 스와이프를 차단합니다([UX-059](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-decisions.md#ux-059)).
- 화면 전체 스와이프는 Gallery와 FaceAnalysis에서만 켭니다.
- 다른 전환 중에는 스와이프를 시작하지 않습니다.
- `ExitDialog`는 iOS 26 이상에서 `SystemConfirmDialog`를 씁니다. `SystemConfirmDialog`는 어두운 `UIAlertController`에 `나가기`(destructive)와 `계속 편집`(cancel)을 둡니다. 확인 창은 기존 제목과 본문을 유지합니다.
- 화면 전환 중에는 전환이 끝난 뒤 확인 창을 표시합니다. 표시할 수 없으면 취소로 처리합니다. 사용자는 다음 뒤로가기에서 다시 확인 창을 봅니다.
- Android와 iOS 26 미만은 Compose `ExitDialog`를 유지합니다.
- 화면 컨트롤러의 Compose 내용은 지역 값만 캡처합니다. 셸이나 항목을 캡처하면 Kotlin/Native가 수거하지 못하는 참조 순환이 생깁니다.

### 9.1 iOS 유리 표면 (`GlassSurface`)

- `GlassSurface`는 Compose 내용을 iOS 26 유리 캡슐 위에 표시합니다.
- 캡슐은 레이아웃 크기를 채웁니다. 모서리 반지름은 짧은 변의 절반입니다.
- iOS는 내용을 `GraphicsLayer`로 그린 뒤 이미지로 바꿔 유리 위에 올립니다. 내용은 자체 레이어에 둡니다. 부모만 다시 그려지면 이미지를 다시 만들지 않습니다. 내용이 바뀌면 이미지를 바꿉니다.
- `glassInset`은 레이아웃 안쪽으로 유리 캡슐을 줄입니다. 터치 영역은 레이아웃 크기를 유지합니다.
- 첫 이미지가 올라가기 전에는 Compose가 내용을 직접 그립니다.
- `actions`가 있으면 유리가 터치에 반응합니다. 폭을 동작 수로 똑같이 나누고, 손가락 아래 구간의 동작을 실행합니다.
- `actions`가 있으면 Compose 내용의 접근성 정보를 지웁니다. 라벨이 있는 동작마다 네이티브 접근성 버튼을 만듭니다.
- 라벨이 없는 동작은 접근성에 노출하지 않습니다. 편집 분기 도구 원은 이름 텍스트가 포함된 Compose 항목이 접근성을 맡습니다.
- `actions`가 없으면 유리는 장식입니다. 터치는 Compose로 가고 Compose 접근성 정보를 유지합니다.
- Android와 iOS 26 미만은 Compose 내용만 표시합니다. `isLiquidGlassAvailable`이 `false`이면 호출부는 기존 배경과 테두리를 그립니다.
- 적용 위치:
  - 편집 분기: 도구 원 64dp.
  - 모자이크 편집: `얼굴 N · 모자이크 M` 캡슐(장식, 높이 36dp). 상단 바 배경과 구분선은 그리지 않습니다.
  - 모찌: 실행 취소·다시 실행 캡슐(터치 96 x 48dp, `glassInset` 8.8 x 4dp)과 녹화 버튼 캡슐(52 x 48dp 이상).
- 갤러리 상단 바 배경은 Compose로 그립니다. iOS 26 이상에서는 바 아래 48dp까지 검정 92%에서 투명으로 바뀌는 그라데이션을 적용합니다. 사진 목록은 바 아래로 스크롤됩니다. 뒤로가기와 맨 위로 버튼은 `NavigationButton`을 사용합니다.
- 떠 있는 갤러리 상단 바는 자신 위의 터치를 받습니다. 아래 사진으로 터치가 넘어가지 않습니다. VoiceOver는 사진 목록보다 상단 바를 먼저 읽습니다.
- 이탈 확인과 저장 중 화면, 모찌 영상 결과가 열리면 호출부는 `useNativeGlass = false`를 전달합니다. 이때와 `NavDisplay` 경로의 화면 전환 중에는 Compose 유리 모양 캡슐(흰색 10% 채움, 25% 테두리)에 내용을 그립니다.
- 모찌 실행 취소·다시 실행 아이콘은 유리 캡슐 안에서 16dp입니다. 녹화 버튼의 라벨은 12sp입니다. 녹화할 수 없으면 녹화 표시는 빨간색을 유지하고 라벨만 회색으로 표시합니다([ICEC-Design 승인 기록](https://github.com/Studio-Ham/ICEC-Design/blob/main/docs/references.md#ui-polish-2026-12-06)).
- 모찌 영상 결과의 `닫기`는 영상 저장 중 비활성입니다. 버튼은 저장 작업이 끝나면 다시 활성화합니다. 플랫폼별 뒤로가기는 [모찌 Spec](../specs/mochi-elastic.md#1-화면과-back-stack)을 따릅니다.
