# 모듈 경계

> 상태: Accepted
> SSOT: Git Repository
> 원본: [Architecture v1](overview.md)
> 최종 검토일: 2026-12-20

ICEC 1.3.0의 Gradle 모듈은 [settings.gradle.kts](../../settings.gradle.kts)에서 확인합니다. `iosApp`은 별도 Xcode 프로젝트입니다.

```text
androidApp
composeApp
iosApp

core/
  designsystem
  navigation

feature/
  gallery
  editor
  result

platform/
  face-detection
  media
```

## 책임

- `androidApp`: Android 진입점(`MainActivity`, 매니페스트, applicationId). Android 플랫폼 구현을 만들어 `composeApp`의 앱 그래프에 넘기고 `App()`을 호출합니다([ADR-0002](../adr/0002-android-app-module.md)). MP4 시스템 공유용 `androidx.core.content.FileProvider`(`${applicationId}.fileprovider`, `res/xml/mochi_share_paths.xml`)와 API 28 이하 저장 권한(`WRITE_EXTERNAL_STORAGE`)을 매니페스트에 선언합니다([ADR-0008](../adr/0008-mochi-clip-save-and-share.md), `Accepted`).
- `composeApp`: 공통 UI 진입점(`App()`), iOS 프레임워크와 전체 의존성 조립. Route 목록과 화면별 스와이프 정책(`Route.kt`), Route별 화면 연결과 앱 흐름(`App.kt`)을 소유합니다. iOS 진입점은 호스트를 고릅니다([ADR-0010](../adr/0010-core-navigation-module.md)).
- `iosApp`: iOS 진입점 Xcode 프로젝트. `composeApp` 프레임워크를 링크합니다.
- `androidApp`과 `iosApp`은 광고 SDK와 UMP 연동을 소유합니다. 두 앱은 `composeApp`에 배너 제공자를 전달합니다. iOS의 `IosBannerBridge`와 `UIView`는 `composeApp`의 `iosMain`과 Swift 앱의 접점입니다. [ADR-0011](../adr/0011-admob-banner-boundary.md)
- `core/navigation`은 화면 이동과 화면 항목의 수명을 관리합니다. `Navigator<K>`, `ComposeNavHost`, `NativeNavHost`, `BackGesture`, `LocalEntrySettled`를 제공합니다. `UINavigationController`와 화면 이동 delegate는 `iosMain`에 둡니다. iOS 앱 진입점에는 `UIViewController`를 제공합니다([ADR-0009](../adr/0009-ios-native-navigation-shell.md), [ADR-0010](../adr/0010-core-navigation-module.md)).
- `core/designsystem`: Compose로 표현되는 디자인 토큰과 재사용 컴포넌트 계약. iOS 26 유리(`NavigationButton`, `GlassSurface`)와 시스템 확인 창(`SystemConfirmDialog`)의 UIKit 구현은 `iosMain`에 둡니다.
- 홈은 `composeApp`의 `home` 패키지에 둡니다. 사진 처리와 저장은 `platform/media`에 둡니다.
- `feature/*`: 기능별 화면, `Action`, `UiState`, `Effect`, ViewModel과 UI 로직.
- `feature/editor`: 초기에는 `FaceAnalysis`(얼굴 검출·복구)와 `Editor`(얼굴 선택·모자이크·저장)의 **서로 다른 Navigation Route**를 함께 소유합니다. 별도 Gradle 모듈을 추가하지 않으며 Route별 상태와 책임을 혼동하지 않습니다([ADR-0001](../adr/0001-face-analysis-route.md)). 2026-11-27부터 `PhotoPreview`(도구 팔레트)와 `BasicEdit`(기본 편집) Route도 소유합니다([ADR-0005](../adr/0005-basic-photo-edit.md)). 모찌 탄성 복원(`Route.MochiEdit`)은 `com.studioham.icec.feature.editor.mochi` 패키지의 `commonMain`에 둡니다([ADR-0006](../adr/0006-mochi-elastic-architecture.md), `Accepted`).
- `platform/*`: Android/iOS SDK, 이미지 타입, 권한, 저장과 시스템 공유 API 같은 네이티브 기능 경계.
  - `platform/media`: 사진·영상 목록·디코딩·저장(`PhotoLibrary.save`, `PhotoLibrary.saveVideo`), 모찌 무음 녹화·로컬 재생(`MochiRecorder`, `MochiClipPlayer`), 클립 저장·공유(`MochiClipExporter`, `rememberMochiClipExporter`)와 모찌 메쉬·마스크 그래픽 어댑터(`com.studioham.icec.media.graphics`)를 소유합니다. 그래서 `feature/editor`는 네이티브 비트맵, Skia, `MediaStore`, `FileProvider`, `PHAssetChangeRequest`, `UIActivityViewController`에 직접 의존하지 않습니다([ADR-0006](../adr/0006-mochi-elastic-architecture.md), [ADR-0008](../adr/0008-mochi-clip-save-and-share.md), `Accepted`).

## 의존성 규칙

```mermaid
flowchart TD
    Android["androidApp"] --> App["composeApp"]
    IOS["iosApp"] --> App
    App --> Editor["feature/editor"]
    App --> Other["feature/gallery · feature/result"]
    App --> Navigation["core/navigation"]
    App --> DesignSystem["core/designsystem"]
    Other --> DesignSystem
    Editor --> DesignSystem
    Other --> Media["platform/media"]
    Editor --> Media
    Android --> Media
    Android --> Face["platform/face-detection"]
    Editor --> Face
```

- feature 사이에는 직접 의존성을 만들지 않습니다.
- feature는 플랫폼 구현체 대신 `platform/*`이 제공하는 공통 계약에 의존합니다.
- `composeApp`은 `Navigator`를 만들고 feature 콜백을 연결합니다. `androidApp`과 `iosApp`은 앱 시작과 플랫폼 SDK 연동을 담당합니다.
- feature는 `core/navigation`과 Route에 의존하지 않습니다. 화면은 사건 콜백만 내보냅니다.
- `core/navigation`은 feature, platform과 `core/designsystem`에 의존하지 않습니다.
- 패키지는 모듈의 목적을 반영하고, 초기에는 불필요한 `data/domain/presentation` 하위 계층을 만들지 않습니다.
- 파일 수와 변경 이유가 실제로 분리될 때만 모듈 또는 하위 패키지를 추가합니다.
- `core/ui`, `core/model`, `feature/home`, `platform/image`는 초기 설계의 분리 후보입니다. 1.3.0에서는 독립 모듈로 등록하지 않습니다.
