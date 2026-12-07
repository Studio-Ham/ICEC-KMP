# AdMob 고정형 적응형 배너

> 상태: Draft
> SSOT: Git Repository
> 관련 결정: [UX-034](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-decisions.md#ux-034), [UX-043](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-decisions.md#ux-043), [UX-057](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-decisions.md#ux-057), [UX-059](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-decisions.md#ux-059)
> 기술 경계: [ADR-0011](../adr/0011-admob-banner-boundary.md)
> 최종 검토일: 2026-12-07

## 표시 계약

| 배치 | 표시 기회 | 확인할 동작 |
| --- | --- | --- |
| [홈](https://www.figma.com/design/K8uqTjJDkBnC1lNxfuICv0/ICEC-MVP?node-id=941-1605) | 첫 진입과 홈 복귀 | 배너가 표시되어도 사진 불러오기 위치가 유지됩니다. UMP가 요구하면 하단에 광고 개인정보 설정이 표시됩니다. |
| [사진 결과](https://www.figma.com/design/K8uqTjJDkBnC1lNxfuICv0/ICEC-MVP?node-id=944-1613) | 기본 편집 또는 모자이크 사진 저장 성공으로 Result에 진입 | 저장 안내와 사진 확대·이동이 동작합니다. 다시 편집하기, 다른 사진 편집하기와 홈으로가 표시됩니다. |
| [모찌 녹화 결과](https://www.figma.com/design/K8uqTjJDkBnC1lNxfuICv0/ICEC-MVP?node-id=946-2264) | 녹화가 끝나 영상 미리보기가 열림 | 저장 상태와 관계없이 배너를 표시할 수 있습니다. 재생, 일시정지, 저장, 공유와 닫기는 기존 동작을 따릅니다. |

Figma 링크는 화면별 탐색 시안입니다. 시각 기준은 사용자 검토 후 확정합니다.

배너는 충분한 크기의 세로 단일 패널에서 표시합니다. 첫 데모의 배너 폭은 최소 320dp입니다. 창 높이 기준은 기본 640dp입니다. 글자 배율이 1.0보다 1 높을 때마다 높이 기준에 160dp를 더합니다. 가로, 두 패널과 분리 힌지가 있는 창의 슬롯은 접습니다.

홈에서 각 배치의 광고를 미리 요청합니다. 모찌 편집 화면에서도 녹화 결과의 너비로 배너를 미리 준비합니다. 홈과 모찌 녹화 결과는 광고가 준비되는 대로 표시합니다. 사진 결과는 진입할 때 준비된 광고를 선택합니다. 선택한 광고가 폐기되면 슬롯을 접습니다. 늦게 도착한 광고는 다음 표시 기회에 사용합니다. 초기 로드에 실패한 네이티브 뷰는 바로 폐기합니다. 광고가 없을 때 편집, 저장, 재생, 공유와 화면 이동은 계속 동작합니다.

## 동의와 SDK

1. Android는 앱을 시작할 때 UMP 동의 정보를 갱신합니다.
2. iOS는 홈에 처음 진입하고 앱이 활성 상태일 때 시스템 추적 권한(ATT)을 요청합니다. 이전에 권한을 결정했으면 바로 UMP 동의 정보를 갱신합니다. 새 권한 요청은 응답이 끝난 뒤 UMP 동의 정보를 갱신합니다.
3. UMP가 요구하는 지역별 동의 양식은 앱이 활성 상태일 때 표시합니다. Android는 Activity가 다시 재개되면 보류 중인 양식을 표시합니다.
4. `canRequestAds`가 참일 때 광고 SDK를 초기화합니다. 초기화가 끝나면 광고를 요청합니다. iOS에서 추적을 허용하지 않은 경우 허용 범위에서 비개인화 광고를 요청합니다.
5. 사용자가 홈에서 개인정보 옵션을 열면 준비된 광고와 진행 중인 요청을 폐기합니다. 양식이 끝난 뒤 새 동의 상태를 사용합니다.
6. iOS가 활성 상태로 돌아올 때 ATT 권한을 다시 확인합니다. 권한이 바뀌면 이전 권한으로 준비한 광고를 폐기합니다. 다음 요청에 현재 추적 권한을 사용합니다.

Android는 GMA Next-Gen 1.7.0과 UMP 4.0.0을 사용합니다. iOS는 GMA 13.13.0과 UMP 3.1.0을 SwiftPM으로 링크합니다. 광고 SDK에는 사진, 얼굴 분석 결과, 영상, 사진 ID와 파일 경로를 전달하지 않습니다.

## 빌드 설정

- 배포용 AAB와 IPA는 [채널별 패키징 명령](../development/quality.md#릴리스-빌드)으로 만듭니다. `qa`는 Google 데모 ID를 사용합니다. `production`은 아래 운영 설정을 사용합니다.
- Android 운영 설정의 기본 경로는 `~/.icec/admob/android-production.properties`입니다. 파일에 `icec.admob.appId`, `icec.admob.homeUnitId`, `icec.admob.photoResultUnitId`, `icec.admob.mochiSavedUnitId`를 넣습니다. 패키징 명령은 이 값을 Release에 전달합니다. 명시적인 `qa` Release에는 운영 속성이 전달돼도 데모 ID를 적용합니다.
- Android의 QA Release는 광고 ID 접근 권한 `AD_ID`를 제거합니다. 운영 Release는 이 권한을 유지합니다. 운영 출시 전에 Play Console의 광고 ID 선언을 패키지와 대조합니다.
- iOS 운영 설정의 기본 경로는 `~/.icec/admob/ios-production.xcconfig`입니다. 파일에 `ADMOB_APPLICATION_ID`, `ADMOB_HOME_UNIT_ID`, `ADMOB_PHOTO_RESULT_UNIT_ID`, `ADMOB_MOCHI_SAVED_UNIT_ID`를 넣습니다. 패키징 명령은 운영 빌드에서 이 파일을 Xcode에 전달합니다. 앱은 빌드에서 값을 받은 `Info.plist`를 읽습니다.
- iOS QA 패키지는 TestFlight Internal Only로 내보냅니다. 사용자가 업로드 값을 승인한 뒤 `Personal Internal`에 배정합니다. App Store 제출에는 별도의 `production` IPA를 사용합니다.

## 검증 기준

- 가짜 공급자로 동의 전 요청 차단, 중복 방지, 실패 후 재요청과 동의 철회 뒤 이전 응답 무시를 확인합니다.
- 현행 Gradle 품질 검사와 iOS 시뮬레이터 빌드 및 XCUITest를 실행합니다. iOS 네이티브 셸과 `ICECComposeNavigation=YES`를 각각 확인합니다.
- 양 플랫폼 대표 기기에서 홈 첫 진입과 복귀, 사진 저장 성공, 모찌 녹화 종료 직후와 저장 뒤의 배너 및 조작 영역을 확인합니다. iOS는 처음 홈에 들어갈 때 시스템 추적 권한 창이 먼저 표시되는지 확인합니다.
- 모찌의 첫 녹화를 짧게 끝내고 결과가 열리면 저장을 누르기 전에 데모 배너가 표시되는지 확인합니다.
- 데모 광고 실패·지연, 오프라인, 가로, 짧은 창과 큰 글자에서 기존 조작을 확인합니다.
- 운영 출시 전에는 UMP 메시지, 앱 인증, app-ads.txt, 개인정보처리방침, App Privacy와 Google Play Data safety를 대조합니다.
