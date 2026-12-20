# FaceAnalysis

> 상태: Accepted
> SSOT: Git Repository
> 관련 요구사항: [Wiki FaceAnalysis · Editor UX](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/editor.md) · [Wiki PRD](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/prd.md) · Figma 기존 분석 화면(`316:2600`, `316:2750`, `316:2774`, `340:397`). 분석 중 뒤로가기의 현재 참조는 [플랫폼 차이](#플랫폼-차이)에서 확인합니다.
> 관련 결정: [UX-002](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-decisions.md#ux-002), [UX-037~038](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-decisions.md#ux-037), [UX-040](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-decisions.md#ux-040), [UX-045](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-decisions.md#ux-045), [ADR-0001](../adr/0001-face-analysis-route.md), [ADR-0003](../adr/0003-ios-mlkit-swiftpm-import.md)
> 최종 검토일: 2026-12-20

## 목적

도구 팔레트에서 `모자이크`를 고른 사진의 얼굴을 기기 안에서 찾습니다([기본 편집 Spec](basic-edit.md)). 이 화면은 팔레트 위에 쌓입니다(2026-12-02 build 10 #2). 결과에 따라 Editor 또는 복구 화면으로 이동합니다.

## 범위

구현은 세 단계로 나뉩니다.

| 단계 | Issue | 내용 |
| --- | --- | --- |
| ① | #18 | `platform/face-detection` 모듈, Android·iOS ML Kit 연동 |
| ② | #19 | `feature/editor` 모듈, Analyzing 화면, Editor 이동 |
| ③ | #20 | NoFaceDetected·AnalysisFailed·AnalysisTimeout, Background 유지 |

## 계약

### 얼굴 검출

- `platform/face-detection`은 `FaceDetector`와 `FaceBounds`를 제공합니다. Android·iOS 구현은 이 모듈 안에 둡니다.
- `FaceDetector.detect(photoId)`는 `Photo.id`(MediaStore id, PHAsset `localIdentifier`)를 받습니다.
- 빈 목록은 분석에 성공했고 얼굴이 없다는 뜻입니다. 사진을 읽을 수 없거나 최초 검출이 실패하면 예외를 던집니다.
- `FaceBounds`는 똑바로 세운 사진 기준의 비율(0~1)입니다. 화면이나 저장 해상도에 상관없이 같은 값을 씁니다.
- 분석용 이미지는 긴 변 2048px 이하로 줄입니다. PRD가 검출 단계의 다운샘플링을 허용합니다.
- `AndroidFaceDetector`와 `IosFaceDetector`는 ML Kit `performanceMode`를 `ACCURATE`로 설정합니다(이전 기본값 `FAST`).
- 두 검출기는 `minFaceSize`를 `commonMain` `FaceDetector.kt`의 공통 상수 `MIN_FACE_SIZE`(`0.03f`)로 설정합니다(이전 기본값 `0.1`).
- 검출기는 기본값 `0.1`일 때 얼굴 폭이 이미지 폭의 10% 이상인 얼굴만 찾습니다. `0.03`은 얼굴 폭이 3% 이상인 얼굴까지 찾습니다.
- TestFlight에서 검출기가 단체 사진의 작은 얼굴과 옆얼굴을 찾지 못했습니다(#46). 이 문제를 해결하려고 `ACCURATE` 모드와 `MIN_FACE_SIZE`를 적용했습니다.
- 감도 조정 후에도 입력 이미지 상한(긴 변 2048px)과 분석 제한 시간(10초)은 그대로 유지합니다.
- 2026-11-19 Argon 환경의 iOS 시뮬레이터에서 `three-faces.jpg`를 검증했습니다. 검출기는 얼굴 3개를 찾았습니다. 1장 검출 시간은 147ms입니다.
- `IosFaceDetector.detect(image)`는 ML Kit에 넘기기 전에 `UIImage.rgbx()`로 8bit sRGB RGBX, `bytesPerRow = width × 4` 비트맵을 만듭니다.
- 실기기 ML Kit은 행 패딩이 있는 이미지를 바르게 읽지 못합니다. 폭이 4의 배수가 아닌 작은 사진에서 생깁니다.
- 단위 테스트 `convertsBgrxToRgbxAtTheSamePixelSize`는 13×8 BGRX 입력에서 출력 `bytesPerRow`가 52인지 확인합니다.
- 실기기(iPhone 15 Pro Max, 2026-11-20)에서 증명사진(JPEG 425×567)을 진단했습니다. 시뮬레이터에서는 재현되지 않았습니다.

| 입력 조건 | `bytesPerRow` | 픽셀 형식 / `bitmapInfo` | 검출 수 |
| --- | --- | --- | --- |
| `PHImageManager` 원본 CGImage | 1728 (행 패딩 28바이트) | BGRX (`kCGImageAlphaNoneSkipFirst \| kCGBitmapByteOrder32Little`, 8198) | 0개 (ACCURATE·FAST 모두) |
| 1차 수정 (RGBX, `bytesPerRow` 자동) | 패딩 남음 | RGBX | 0개 |
| 2차 수정 (RGBX, `bytesPerRow = width × 4`) | 1700 | RGBX (`kCGImageAlphaNoneSkipLast`, 5) | 1개 |

- 검출은 메인 스레드 밖에서 실행합니다.
- 시간 초과는 10초입니다(2026-11-17 사용자 결정). `FaceAnalysisViewModel`이 검출 호출에 적용합니다.

### 중복 얼굴 판별

[이슈 #104](https://github.com/Studio-Ham/ICEC-KMP/issues/104)에서 한 얼굴의 전체 영역과 눈 주변 영역이 함께 검출됐습니다. Android와 iOS는 `platform/face-detection`의 `commonMain`에서 같은 기준으로 중복을 판별합니다. 모자이크와 모찌 편집에 같은 결과를 제공합니다.

1. 최초 검출에서는 랜드마크를 끕니다. 영역이 두 개 미만이면 최초 결과를 반환합니다.
2. 두 영역의 교집합을 합집합으로 나눈 값(IoU)이 0.65 이상이면 중복 후보입니다. 작은 영역의 90% 이상이 겹치고 작은 영역의 면적이 큰 영역의 25% 이상인 쌍도 후보입니다.
3. 후보가 있을 때만 같은 입력 이미지에서 랜드마크 검출을 한 번 더 실행합니다. 후보 수에 따라 검출을 반복하지 않습니다.
4. 대표로 남길 최초 영역과 IoU가 0.80 이상인 재검출 영역이 정확히 하나여야 합니다. 이 재검출 영역의 양쪽 눈, 코 밑, 아랫입술이 모두 최초 영역 안에 있어야 합니다.

**후보 쌍과 겹치는 재검출 영역이 하나일 때** 두 영역이 서로의 유일한 후보여야 합니다. 재검출 영역과 IoU가 더 높은 최초 영역을 선택합니다. 양쪽 눈은 두 영역 모두에 있어야 합니다. 최초 두 영역의 IoU가 0.65 이상이면 코 밑과 아랫입술도 두 영역에 있어야 합니다. IoU가 더 낮으면 대표 영역이 더 크고 아랫입술이 작은 영역 아래에 있어야 합니다.

**대표 영역과 겹치는 재검출 영역이 여러 개일 때** 모든 재검출 영역의 네 특징점을 대표 영역의 특징점과 직접 비교합니다. 각 점의 가로·세로 차이는 각각 대표 영역 너비·높이의 3% 이하여야 합니다. 작은 영역은 다음 조건을 모두 충족해야 합니다.

- 해당 재검출 영역과 IoU가 0.80 이상인 최초 영역이 이 영역 하나입니다.
- 면적이 대표 영역의 25% 이상이고 대표 영역보다 작습니다.
- 코 밑은 영역 안에 있고 아랫입술은 영역 아래에 있습니다.

작은 영역 중 하나 이상이 대표 영역과 최초 중복 후보 쌍을 이뤄야 합니다. 이때 같은 특징점으로 직접 확인한 작은 영역을 함께 제거합니다. 다른 사람의 얼굴이 겹치거나 판별 근거가 부족하면 최초 영역을 보존합니다. 남은 영역의 좌표와 순서는 유지합니다.

사진을 불러오기 시작한 지 8초 이상 지났으면 재검증을 생략합니다. 재검증이 실패하거나 1.5초 안에 끝나지 않으면 최초 결과를 반환합니다. 호출자의 취소와 전체 분석 시간 초과는 그대로 전달합니다.

### FaceAnalysis 화면

- `feature/editor`가 `FaceAnalysisViewModel`과 `FaceAnalysisScreen`을 제공합니다([ADR-0001](../adr/0001-face-analysis-route.md)).
- 화면 이동 호스트는 화면 항목에 ViewModel을 연결합니다([ADR-0010](../adr/0010-core-navigation-module.md)). ViewModel이 생성될 때 한 번 분석합니다. 항목이 back stack에서 빠지면 분석을 취소합니다.
- 상태는 `Analyzing`, `Detected(faces)`, `NoFace`, `Failed`, `Timeout`입니다.
- Analyzing은 선택 사진의 썸네일(512px)을 흑백으로 바꾸고 블러 처리한 뒤 검정 60%로 덮습니다. 그 위에 회전하는 로딩 표시와 `얼굴을 찾는 중...` 안내를 둡니다(UX-002, Figma `316:2600`). 편집 입력은 없습니다.
- `Detected`이면 `composeApp`이 back stack의 FaceAnalysis를 `Route.Editor(photoId, faces)`로 바꿉니다. Editor에서 이탈을 확정하면 같은 사진의 팔레트로 돌아갑니다.
- 분석 중에는 Android와 지원하는 모든 iOS 버전에서 안전 영역 안에 상단 뒤로가기 버튼을 표시합니다. 상단·시스템 뒤로가기는 확인 없이 같은 사진의 팔레트로 돌아갑니다([FaceAnalysis UX](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/editor.md#analyzing), `UX-060`).
- Background에서 분석이 끝나면 결과를 상태로 보관합니다. 화면 이동은 화면이 다시 보일 때 실행합니다. 분석을 다시 실행하지 않습니다(UX-040).
- NoFaceDetected(Figma `316:2750`)는 상단 뒤로가기, 미검출 아이콘, 안내와 `다른 사진 선택` 버튼을 보여 줍니다.
- AnalysisFailed와 AnalysisTimeout의 아이콘과 안내는 서로 다릅니다. 두 화면에 상단 뒤로가기, 한 줄 본문, `다시 분석하기`와 `다른 사진 선택`을 표시합니다(UX-038, UX-045). 뒤로가기 배치는 [Figma 플랫폼별 내부 QA 승인 화면](https://www.figma.com/design/K8uqTjJDkBnC1lNxfuICv0/ICEC-MVP?node-id=954-1663)을 따릅니다.
- `다시 분석하기`는 같은 화면에서 같은 사진을 다시 분석합니다. `다른 사진 선택`은 Gallery의 이전 위치로 돌아갑니다. 상단·시스템 뒤로가기는 같은 사진의 팔레트로 돌아갑니다.

## 실패와 복구

| 상황 | 결과 |
| --- | --- |
| 얼굴 0개 | NoFaceDetected |
| 사진 삭제·읽기 실패·최초 검출 오류 | AnalysisFailed |
| 중복 재검증 실패·재검증 시간 초과 | 최초 검출 결과 유지 |
| 10초 초과 | AnalysisTimeout. 검출 호출을 취소합니다 |

## 플랫폼 차이

iOS 26 이상은 기본으로 네이티브 화면 이동 호스트를 사용합니다([ADR-0009](../adr/0009-ios-native-navigation-shell.md), [ADR-0010](../adr/0010-core-navigation-module.md)). FaceAnalysis의 가장자리 스와이프와 화면 전체 스와이프는 같은 사진의 팔레트로 돌아갑니다. Android와 iOS 26 미만은 [기본 화살표 참조 화면](https://www.figma.com/design/K8uqTjJDkBnC1lNxfuICv0/ICEC-MVP?node-id=933-2425)을 사용합니다. iOS 26 이상은 [Liquid Glass 승인 화면](https://www.figma.com/design/K8uqTjJDkBnC1lNxfuICv0/ICEC-MVP?node-id=873-2326)을 사용합니다. [Wiki의 화면 이동 표](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-overview.md#ios-navigation)를 따릅니다.

| 항목 | Android | iOS |
| --- | --- | --- |
| 검출기 | ML Kit `face-detection` 16.1.7(모델 포함) | ML Kit 9.0.0, 커뮤니티 SwiftPM 패키지 9.0.3([ADR-0003](../adr/0003-ios-mlkit-swiftpm-import.md)) |
| 이미지 읽기 | API 28+: `ImageDecoder`가 회전을 반영해 축소. API 24~27: `BitmapFactory` `inSampleSize` + `ExifInterface` 방향 행렬([ADR-0005](../adr/0005-basic-photo-edit.md)) | `PHImageManager`(iCloud 다운로드 허용), `imageOrientation`을 ML Kit에 전달 |
| 배경 블러 | Android 12+에서만 블러 적용. 이전 버전은 어둡게만 처리 | 블러 적용 |
| 모델 파일 | 라이브러리에 포함 | `GoogleMVFaceDetectorResources.bundle`을 앱 번들에 복사. 없으면 오류 없이 0개 |
| Background 실행 | 프로세스가 살아 있으면 ViewModel 코루틴이 계속 실행 | 분석 동안 `beginBackgroundTask`로 실행 시간을 요청. OS가 허용한 시간이 끝나면 일시 정지 |
| ML Kit 사용 통계 | [ADR-0011](../adr/0011-admob-banner-boundary.md) 적용 후 광고에 네트워크 권한을 사용합니다. 기본 CCT 등록을 제거합니다. `CrashlyticsBackendFactory`가 Crashlytics 보고서만 전달합니다. | ML Kit이 Google 서버로 전송할 수 있습니다. |

두 플랫폼의 ML Kit 모델 버전이 다릅니다. 작은 얼굴이 많은 사진에서는 검출 수가 다를 수 있습니다. 2026-11-17 같은 단체 사진에서 Android 6개, iOS 5개를 찾았습니다.

## Acceptance Criteria

### ① 얼굴 검출

- [x] Android·iOS에서 같은 테스트 사진(`platform/face-detection/fixtures/three-faces.jpg`, NASA 공개 사진)의 얼굴 3개를 찾는다
- [x] 얼굴이 없는 사진은 빈 목록을 반환한다
- [x] `IosFaceDetectorTest`가 iOS 시뮬레이터에서 실제 ML Kit으로 검출한다
- [x] `FaceDuplicateResolverTest`가 중복 영역 제거, 겹친 얼굴 보존, 재검증 횟수와 실패 처리를 검증한다
- [x] 임시 FaceAnalysis 화면이 앱에서 검출 결과 수를 보여 준다(②에서 교체)

### ② Analyzing과 Editor 이동

- [x] 사진 선택 → Analyzing(블러 배경, 로딩 표시, 안내) → 얼굴이 있으면 Editor 임시 화면
- [x] Editor 임시 화면에서 뒤로 가면 Gallery로 돌아간다(2026-12-02 build 10부터 같은 사진의 팔레트)
- [x] 분석 중 뒤로가기는 Gallery의 이전 위치로 돌아간다(2026-12-02 build 10부터 같은 사진의 팔레트)
- [x] `FaceAnalysisViewModelTest`: 검출 결과별 상태(`Detected`, `NoFace`, `Failed`)

### ③ 복구 화면과 Background 유지

- [x] 얼굴 0개는 NoFaceDetected, 처리 오류는 AnalysisFailed, 10초 초과는 AnalysisTimeout
- [x] `다시 분석하기`는 같은 사진을 다시 분석하고, `다른 사진 선택`·뒤로가기는 Gallery로 돌아간다(2026-12-02 build 10부터 뒤로가기는 같은 사진의 팔레트, `다른 사진 선택`만 Gallery)
- [x] Background 중 끝난 결과는 보관했다가 화면이 다시 보일 때 이동한다
- [x] `FaceAnalysisViewModelTest`: 시간 초과 후 재분석
