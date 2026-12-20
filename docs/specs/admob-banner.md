# AdMob 고정형 적응형 배너

> 상태: Draft
> SSOT: Git Repository
> 적용 범위: [1.3.0 공개 기록](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/release/submissions/1.3.0/README.md) · [배너 정책](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/admob-qa.md) · [내부 QA 결정 UX-061](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-decisions.md#ux-061)
> 관련 결정: [UX-034](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-decisions.md#ux-034), [UX-043](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-decisions.md#ux-043), [UX-057](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-decisions.md#ux-057), [UX-059](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-decisions.md#ux-059)
> 기술 경계: [ADR-0011](../adr/0011-admob-banner-boundary.md)
> 최종 검토일: 2026-12-20

1.3.0 운영판(Android 버전 코드 9, iOS 빌드 27)은 세 배치에 운영 광고 단위 ID를 사용합니다. 내부 QA는 Google 데모 ID로 같은 배치를 확인합니다. `Draft`는 명세의 검토 상태입니다. 홈·사진 결과의 배너 시안은 탐색 상태입니다. 모찌 배너 시안의 승인은 내부 QA에 한합니다.

다음 운영 심사 전에 [Wiki 제출 규칙](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/release/submission-rules.md)에 따라 개인정보처리방침과 스토어 신고를 함께 검토합니다.

## 표시 계약

| 배치 | 표시 기회 | 확인할 동작 |
| --- | --- | --- |
| [홈](https://www.figma.com/design/K8uqTjJDkBnC1lNxfuICv0/ICEC-MVP?node-id=941-1605) | 첫 진입과 홈 복귀 | 배너가 표시되어도 `사진 불러오기` 위치가 유지됩니다. UMP가 요구하면 하단에 `광고 개인정보 설정`을 표시합니다. |
| [사진 결과](https://www.figma.com/design/K8uqTjJDkBnC1lNxfuICv0/ICEC-MVP?node-id=944-1613) | 기본 편집 또는 모자이크 저장 성공 후 Result 진입 | 저장 안내와 사진의 확대·이동을 사용할 수 있습니다. `다시 편집하기`, `다른 사진 편집하기`, `홈으로`를 표시합니다. |
| [모찌 녹화 결과](https://www.figma.com/design/K8uqTjJDkBnC1lNxfuICv0/ICEC-MVP?node-id=951-2294) | 녹화가 끝나 영상 미리보기가 열림 | 저장 전부터 준비된 배너를 표시할 수 있습니다. 저장 후에도 같은 표시 조건을 적용합니다. 재생, 일시정지, 저장, 공유와 닫기는 기존 동작을 따릅니다. |

Figma의 모찌 56pt 시안은 내부 QA 시각 기준입니다. [저장 전](https://www.figma.com/design/K8uqTjJDkBnC1lNxfuICv0/ICEC-MVP?node-id=951-2294)과 [저장 후](https://www.figma.com/design/K8uqTjJDkBnC1lNxfuICv0/ICEC-MVP?node-id=946-2310)를 함께 확인합니다. [116pt 참조](https://www.figma.com/design/K8uqTjJDkBnC1lNxfuICv0/ICEC-MVP?node-id=956-2299)와 [배너가 없는 비교 화면](https://www.figma.com/design/K8uqTjJDkBnC1lNxfuICv0/ICEC-MVP?node-id=946-2264)에서 조작 영역을 대조합니다. 준비된 배너 높이에 따라 영상 영역을 조정합니다.

배너는 세로 단일 패널에서 표시합니다. 슬롯 폭은 최소 320dp입니다. 창 높이 기준은 글자 배율 1.0일 때 640dp입니다. 글자 배율이 1.0보다 크면 `160dp × (글자 배율 - 1)`을 높이 기준에 더합니다. 가로 창, 두 패널과 분리 힌지가 있는 창에서는 슬롯을 접습니다.

[홈](https://www.figma.com/design/K8uqTjJDkBnC1lNxfuICv0/ICEC-MVP?node-id=942-1760) · [사진 결과](https://www.figma.com/design/K8uqTjJDkBnC1lNxfuICv0/ICEC-MVP?node-id=944-1815) · [모찌 결과](https://www.figma.com/design/K8uqTjJDkBnC1lNxfuICv0/ICEC-MVP?node-id=946-2735)의 탐색 보드에서 390 × 560dp 예시는 모두 슬롯이 접힌 상태입니다. 홈은 안전 영역 맨 위에 배너를 겹쳐 표시합니다. 두 결과 화면은 헤더 앞에 배너를 넣고 미디어 영역을 줄입니다.

홈에서 세 배치의 광고를 미리 요청합니다. 모찌 편집 중에는 녹화 결과의 너비로 배너를 준비합니다. 홈과 모찌 결과는 배너가 준비되는 대로 표시합니다. 사진 결과는 진입할 때 준비된 배너를 선택합니다. 선택한 배너를 폐기하면 슬롯을 접습니다. 늦게 준비된 사진 결과 배너는 다음 진입 때 사용합니다.

초기 로드에 실패한 네이티브 뷰는 폐기합니다. 광고가 없으면 슬롯을 접습니다. 이때도 편집, 저장, 재생, 공유와 화면 이동을 사용할 수 있습니다.

## 동의와 SDK

1. Android는 스플래시에서 UMP 동의 정보를 갱신합니다.
2. iOS는 스플래시에서 앱이 활성 상태일 때 ATT를 확인합니다. 권한을 묻는 경우 사용자 응답을 기다립니다. 그 후 UMP 동의 정보를 갱신합니다.
3. UMP가 요구하는 양식은 앱이 활성 상태일 때 표시합니다. Android는 Activity가 재개되면 보류 중인 양식을 표시합니다.
4. `canRequestAds`가 참이면 광고 SDK를 초기화합니다. 초기화가 끝나면 광고를 요청합니다. iOS에서 추적을 허용하지 않으면 허용 범위에서 비개인화 광고를 요청합니다.
5. 홈에서 개인정보 옵션을 열면 준비된 광고와 진행 중인 요청을 폐기합니다. 양식이 끝나면 새 동의 상태를 사용합니다.
6. iOS가 활성화될 때 ATT 권한을 다시 확인합니다. 권한이 바뀌면 이전 요청과 광고를 폐기합니다. 다음 요청에 현재 권한을 사용합니다.

Android는 GMA Next-Gen 1.7.0과 UMP 4.0.0을 사용합니다. iOS는 SwiftPM으로 GMA 13.13.0과 UMP 3.1.0을 링크합니다. 앱은 광고 SDK에 사진, 얼굴 분석 결과, 영상, 사진 ID와 파일 경로를 전달하지 않습니다.

### 스플래시에서 홈으로 이동

- 광고 동의 단계가 끝나면 운영 앱과 QA 앱에서 알림 권한을 확인합니다. 처음 권한이 필요한 경우 시스템 알림 권한 창을 표시합니다.
- UMP 갱신이나 양식이 실패해도 알림 권한 단계로 이동합니다. 사용자의 알림 선택이 끝나면 홈을 엽니다.
- Android 12 이하에서는 앱의 현재 알림 허용 상태를 사용합니다. iOS는 알림을 허용한 기기의 APNs 토큰을 Firebase Messaging에 전달합니다.
- 운영 앱과 QA 앱은 각 앱에 등록된 Firebase 설정을 사용합니다.

## 빌드 설정

[채널별 패키징 명령](../development/quality.md#릴리스-빌드)으로 패키지를 만듭니다. `qa`는 Google 데모 ID를 사용합니다. `production`은 저장소 밖의 운영 설정을 사용합니다.

| 플랫폼 | 운영 설정 기본 경로 | 키 |
| --- | --- | --- |
| Android | `~/.icec/admob/android-production.properties` | `icec.admob.appId`, `icec.admob.homeUnitId`, `icec.admob.photoResultUnitId`, `icec.admob.mochiSavedUnitId` |
| iOS | `~/.icec/admob/ios-production.xcconfig` | `ADMOB_APPLICATION_ID`, `ADMOB_HOME_UNIT_ID`, `ADMOB_PHOTO_RESULT_UNIT_ID`, `ADMOB_MOCHI_SAVED_UNIT_ID` |

두 플랫폼에서 모찌 설정 키는 `MochiResult` 배치의 광고 단위 ID를 지정합니다. iOS 빌드는 광고 ID를 앱의 `Info.plist`에 넣습니다.

Android `qa`는 데모 ID를 사용합니다. QA APK의 `AD_ID` 권한을 제거합니다. 운영 AAB에는 권한을 유지합니다. Google Play 운영 심사 전에 광고 ID 선언을 최종 AAB와 대조합니다.

iOS `iosApp-QA`는 데모 ID를 사용합니다. `iosApp` Release는 운영 ID를 사용합니다.

## 검증 기준

- `BannerInventoryTest`로 동의 전 요청 차단과 중복 방지를 확인합니다. 실패 후 재요청과 동의 철회 뒤 이전 응답이 무시되는지 확인합니다.
- Gradle 품질 검사와 iOS 시뮬레이터 빌드를 확인합니다. iOS UI 테스트에서는 기본 네이티브 호스트와 `ICECComposeNavigation=YES` 경로를 각각 확인합니다.
- 두 플랫폼의 대표 기기에서 홈 진입과 복귀를 확인합니다. 사진 저장 결과의 배너와 조작 영역을 확인합니다. iOS는 최초 실행 시 스플래시에서 ATT 요청 조건을 확인합니다. 요청이 필요하면 사용자 응답 후 UMP와 알림 권한을 거쳐 홈이 열리는지 확인합니다. 기존 선택이 있으면 중복 요청이 없는지 확인합니다.
- 모찌의 첫 녹화와 다시 녹화를 끝냅니다. 저장 전부터 배너가 표시되는지 확인합니다. 저장 뒤 조작 영역도 확인합니다.
- 데모 광고 실패와 지연, 오프라인, 가로, 짧은 창과 큰 글자에서 화면 조작을 확인합니다.
- 운영 심사 전에 UMP 메시지와 앱 인증을 확인합니다. [판매자 파일 확인 절차](../../fastlane/README.md#admob-판매자-파일)에 따라 `site/app-ads.txt`와 개발자 사이트 루트의 배포본을 대조합니다. 개인정보처리방침, App Privacy와 Google Play Data safety를 제출할 빌드와 대조합니다.

### 2026-12-07 개발 빌드 검증

| 환경 | 확인한 항목 |
| --- | --- |
| Android 에뮬레이터 · Pixel 10 Pro | Google 데모 배너를 홈, 첫 녹화 저장 전과 두 번째 녹화 저장 전·후에서 확인했습니다. 시스템 뒤로가기는 저장하지 않은 영상의 삭제 확인을 열었습니다. `계속 보기`는 결과로 복귀했습니다. `삭제`는 편집기로 복귀했습니다. |
| iOS 27 시뮬레이터 · Xcode 27 | 녹화 중 확대, 결과 화면의 스와이프 차단, 갤러리와 편집기의 뒤로가기 및 이탈 확인을 UI 테스트로 확인했습니다. 첫 녹화와 두 번째 녹화에서 저장 전 조작을 확인했습니다. 두 번째 녹화에서는 저장 후 조작도 확인했습니다. 세 상태의 데모 배너를 테스트 캡처에서 확인했습니다. |

실기기에서는 설치한 QA 패키지의 배너 배치와 접근성을 확인합니다. ATT 선택에 따른 요청, UMP 지역별 양식과 선택 변경을 확인합니다. Figma의 슬롯 크기는 대표 예시입니다. 기기별 배너 크기는 SDK가 결정합니다.
