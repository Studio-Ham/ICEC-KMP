# ADR-0008: 모찌 녹화 클립 저장·공유 경계, 이탈 확인과 줌·팬 녹화

> 상태: Accepted
> 결정일: 2026-12-02
> 승인일: 2026-12-02. 사용자가 TestFlight `1.2.0(12)`를 실기기에서 확인한 뒤 1.2.0 범위를 승인했습니다.
> 대체 대상: [ADR-0006](0006-mochi-elastic-architecture.md)의 저장·공유 전면 제외, `PhotoLibrary` 확장 제한(`decode` 전용)과 `ExitDialog` 제외. 정지 이미지 저장 제외, `Route.Result` 미이동, 모듈 경계와 고주사율 상태 분리는 유지합니다.
> 영향 받는 Architecture v1 기준: [애플리케이션 아키텍처](../architecture/application-architecture.md)(`MochiEdit` 이탈 확인과 전체 화면 녹화 결과 오버레이).
>
> [플랫폼 기능 경계](../architecture/platform-capabilities.md)(`PhotoLibrary.saveVideo`, `MochiClipExporter`).
>
> [모듈 경계](../architecture/module-boundaries.md)(`platform/media` 클립 저장·공유와 `androidApp` `FileProvider`·`res/xml/mochi_share_paths.xml`·`WRITE_EXTERNAL_STORAGE`).
> 기준 원본: 2026-12-02 실기기 테스트 후 사용자 결정 7건(`1.2.0(11)` → build 12) · [모찌 탄성 복원 Spec](../specs/mochi-elastic.md) · [플랫폼 기능 경계](../architecture/platform-capabilities.md)

> 정책 개정: 영상 결과의 플랫폼별 뒤로가기는 [UX-059](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-decisions.md#ux-059)를 따릅니다. 현재 동작은 [모찌 Spec](../specs/mochi-elastic.md#1-화면과-back-stack)에서 확인합니다.

## Context

2026-12-02 `1.2.0(11)` 실기기 테스트 후 사용자가 다음 요구를 확정했습니다.

- 녹화 결과 오버레이에서 MP4를 기기 사진 보관함(iOS Photos, Android `Movies/ICEC`)에 저장합니다.
- 녹화 결과 오버레이에서 MP4를 OS 시스템 공유 시트로 공유합니다. 인스타그램 등 특정 앱 전용 API는 쓰지 않습니다.
- 녹화 중 핀치 줌·팬으로 1배 사진 사각형 안에 보이는 장면을 영상에 반영합니다. 출력 크기와 사진 전용 프레이밍은 유지합니다.
- 칠한 영역이 있거나 녹화가 준비·진행·마무리 중일 때 상단·시스템 뒤로가기는 공용 `ExitDialog`로 이탈을 확인합니다(결정 6).

기존 [ADR-0006](0006-mochi-elastic-architecture.md)은 저장·공유·내보내기와 이탈 확인 Dialog를 모두 제외하고 `PhotoLibrary`에 `decode`만 두기로 결정했습니다. 새 요구는 다음 Architecture v1 기준에 닿습니다.

1. Architecture v1(`module-boundaries.md`, `platform-capabilities.md`)은 `MediaStore`, `FileProvider`, `PHAssetChangeRequest`, `UIActivityViewController` 같은 네이티브 API를 `platform/*` 뒤에 격리합니다.
2. Android 공유 시트는 `content://` URI가 필요하며 `androidApp` 매니페스트에 `FileProvider`와 `res/xml/mochi_share_paths.xml`을 등록해야 합니다. API 28 이하의 `MediaStore.Video` 저장에는 기존 `WRITE_EXTERNAL_STORAGE` 선언을 함께 씁니다.
3. `application-architecture.md`의 `MochiEdit` 뒤로가기 규칙이 즉시 복귀에서 작업·녹화 중 `ExitDialog` 확인으로 바뀌고, 결과 오버레이에서 저장·공유를 수행합니다.
4. 녹화 결과 오버레이의 `닫기`, 이탈 `나가기`, 화면 폐기는 임시 MP4를 삭제합니다. 진행 중인 저장·공유가 임시 파일 삭제와 경합하지 않아야 합니다.

## Options

### 결정 1: 영상 저장과 시스템 공유 모듈 경계

1. 새 `:platform:share` 모듈을 추가합니다. 공유 기능 하나 때문에 모듈과 의존성 조립이 늘어납니다.
2. `:platform:media`에 `PhotoLibrary.saveVideo(path)`와 `MochiClipExporter`를 둡니다. Android `FileProvider` 등록만 `androidApp`에 둡니다.

### 결정 2: 임시 클립 생명주기와 내보내기 파일 격리

1. 임시 녹화 경로를 사진 보관함 저장과 공유 시트에 직접 넘깁니다. 결과 화면을 닫거나 이탈하면 임시 파일이 삭제되어 진행 중인 작업이 깨질 수 있습니다.
2. `MochiClipExporter`가 저장과 공유마다 임시 클립과 분리된 전용 사본(하드링크 또는 복사)을 만든 뒤 처리합니다. `onPause`는 활성 녹화 시도만 취소하고 열린 결과 화면은 유지합니다.

### 결정 3: 녹화 중 핀치 줌·팬 반영

1. 화면 뷰포트 전체를 캡처합니다. 체커보드, 직각 테두리와 여백이 영상에 섞이고 출력 비율이 창에 따라 바뀝니다.
2. 순수 함수 `recordedPhotoRect(shown, fit, photoSize)`로 1배 사진 사각형 안에 보이는 줌·팬 영역을 계산합니다. `GraphicsLayer`가 이 장면만 고정 출력 크기로 기록하고, 화면에는 사진 콘텐츠를 직접 그립니다.

### 결정 4: 작업·녹화 중 이탈 확인 (결정 6)

1. 모찌 전용 Dialog를 새로 만듭니다. Edit·모자이크와 스타일·문구 구조가 갈라집니다.
2. 기존 `ExitDialog`를 재사용하고 `mochi_exit_body`만 넘깁니다. `MochiUiState.exitDialog`와 `RequestBack(recordingActive)`·`ConfirmExit`·`KeepEditing`으로 상태를 관리합니다.

## Decision

모든 결정에서 **2번**을 선택합니다.

1. **영상 저장 계약**: `:platform:media`의 `PhotoLibrary`에 `suspend fun saveVideo(path: String): String`을 추가합니다. 기본 구현은 `UnsupportedOperationException`을 던지므로 기존 테스트 Fake를 수정하지 않습니다.
   - Android는 `MediaStore.Video`로 저장합니다. API 29 이상에서는 `Movies/ICEC`와 `IS_PENDING`을 사용합니다.
   - iOS는 `PHAssetChangeRequest.creationRequestForAssetFromVideoAtFileURL`을 사용합니다. 기존 `save()`와 같은 iOS 백그라운드 시간 보호를 공유합니다.
   - 공간 부족과 권한 부족은 `SaveException.NoSpace`, `SaveException.NoPermission`으로 매핑합니다.
2. **클립 내보내기 계약**: `:platform:media`에 `MochiClipExporter`(`save(path)`, `share(path)`)와 `@Composable expect fun rememberMochiClipExporter()`를 둡니다. `:feature:editor`는 네이티브 타입에 의존하지 않습니다.
   - iOS는 `tmp/mochi-export/save/`(저장 후 `NonCancellable` `finally`에서 삭제)와 `tmp/mochi-export/share/`(다음 공유 시 이전 사본 삭제)에 `ICEC-mochi-yyyyMMdd-HHmmss.mp4` 하드링크 사본(실패 시 복사)을 만듭니다. 공유는 `UIActivityViewController`를 띄우고 iPad에서는 최상위 컨트롤러 뷰 중앙에 popover 소스를 설정합니다.
   - Android `save(path)`는 `prepareSaveCopy`로 `cacheDir/mochi-save/save-*.mp4` 하드링크(`Os.link`, 실패 시 전체 복사)를 만들고 `NonCancellable` `finally`에서 삭제합니다.
   - Android `share(path)`는 `cacheDir/mochi-share/ICEC-mochi-yyyyMMdd-HHmmss.mp4` 사본을 만들고 이전 사본을 삭제합니다. `androidApp` 매니페스트의 `androidx.core.content.FileProvider`(권한 `${applicationId}.fileprovider`, `res/xml/mochi_share_paths.xml`) URI로 `ACTION_SEND` chooser를 읽기 권한(`FLAG_GRANT_READ_URI_PERMISSION`)과 함께 실행합니다.
3. **범위 유지와 이탈 확인 (결정 6)**: 정지 이미지 저장과 `Route.Result` 이동은 계속 제외합니다. 결과 오버레이의 저장(`Ready` → `Saving` → `Saved`)·공유 상태와 실패 안내는 `feature/editor`의 `MochiClipActions`가 소유합니다. 칠한 영역(`hasRawMask`)이 있거나 녹화가 준비·진행·마무리 중이면 상단·시스템 뒤로가기가 공용 `ExitDialog`(`mochi_exit_body`)를 엽니다. `ConfirmExit`은 활성 녹화를 중단·삭제하고 `PhotoPreview`로 돌아가며, `KeepEditing`은 Dialog만 닫고 녹화를 유지합니다. `exitDialog`가 열려 있거나 녹화 결과 오버레이(`recording?.preview != null`)가 열린 동안 편집 `Column`은 `clearAndSetSemantics {}`로 뒤 화면의 스크린 리더 접근을 막습니다.
4. **줌·팬 녹화**: `MochiCanvas`가 `fitRect(imageSize, size)`를 `drawMochiPhoto`에 넘기고, `recordedPhotoRect(shown, fit, photoSize)`가 1배 사진 사각형 기준의 녹화 영역을 계산합니다. `GraphicsLayer`는 사진 콘텐츠(변형 메쉬와 `칠하기` 오버레이)만 고정 출력 크기로 기록합니다.

## Consequences

### 긍정적 영향

- Gradle 모듈 수를 유지하면서 영상 저장과 OS 공유를 `:platform:media` 뒤에 격리합니다.
- 양 플랫폼 모두 저장과 공유에 임시 클립과 분리된 사본을 쓰므로 `닫기`·이탈 뒤에도 진행 중인 저장·공유가 안전합니다.
- 공유 시트나 권한 창으로 `onPause`가 발생해도 열린 결과 오버레이가 닫히지 않습니다.
- 핀치 줌·팬이 영상에 반영되면서도 출력 치수와 사진 전용 프레이밍이 유지됩니다.
- 기존 `ExitDialog`를 재사용해 Edit·모자이크·모찌의 이탈 확인 경험을 통일합니다.

### 비용과 위험

- `androidApp` 매니페스트에 `FileProvider`와 `res/xml/mochi_share_paths.xml` 계약이 추가됩니다. `platform/media`의 authority 문자열(`${packageName}.fileprovider`)과 매니페스트가 일치해야 합니다.
- iOS `tmp/mochi-export/share/`와 Android `cacheDir/mochi-share/`에 마지막 공유 사본 1개가 다음 공유 또는 앱 재시작 시 정리 전까지 남습니다.
- 녹화 중에는 `GraphicsLayer` 기록과 화면 직접 그리기를 함께 수행합니다. 실기기 60fps 프레임 시간은 `NOT VERIFIED`입니다.

## Verification

- 공통 단위 테스트: `MochiClipActionsTest`(저장 상태 전이·재시도·오류 매핑·공유 중복 방지), `MochiRecordedFrameTest`(`recordedPhotoRect` 1x·2x·팬·빈 rect), `MochiClipPlaybackTest`, `MochiEditViewModelTest`(이탈 확인 `ExitDialog`, `RequestBack`·`ConfirmExit`·`KeepEditing`).
- Android 호스트 테스트: `MochiClipExportAndroidTest`(파일명, API 29+ `Movies/ICEC`·`IS_PENDING`, API 24~28 분기, `SaveException` 매핑, `prepareSaveCopy` `cacheDir/mochi-save` 하드링크·복사 폴백, `cacheDir/mochi-share` 격리와 이전 사본 삭제, `ACTION_SEND` chooser 플래그, `FileProvider` authority).
- iOS UI 테스트: `IcecFlowUITests.testMochiEditFlow`(`Back` → `ExitDialog` `Leave` → 팔레트), `IcecFlowUITests.testMochiRecordingKeepsZoom`(격자 사진 녹화 중 핀치 줌 → 결과 화면 `Recording complete`·`Save`·`Share`, `tmp/mochi-recordings` 클립 프레임 검사).
- 수동 확인(`NOT VERIFIED`): iOS Photos 영상 저장과 백그라운드 완료. iOS·iPad의 `UIActivityViewController` 공유. Android `Movies/ICEC` 저장(API 29+ 및 API 24~28)과 `FileProvider` 공유 시트. 줌·팬 녹화 출력과 60fps 프레임 시간.
