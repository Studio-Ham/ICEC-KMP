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
| [모찌 저장됨](https://www.figma.com/design/K8uqTjJDkBnC1lNxfuICv0/ICEC-MVP?node-id=946-2308) | MP4가 사진 보관함에 저장되어 `MochiClipSave.Saved`가 됨 | 재생, 일시정지, 공유와 닫기를 사용할 수 있습니다. 녹화 직후, 저장 중, 저장 실패와 공유만 한 상태에서는 슬롯을 숨깁니다. |

Figma 링크는 화면별 탐색 시안입니다. 시각 기준은 사용자 검토 후 확정합니다.

배너는 충분한 크기의 세로 단일 패널에서 표시합니다. 첫 데모의 배너 폭은 최소 320dp입니다. 창 높이 기준은 기본 640dp입니다. 글자 배율이 1.0보다 1 높을 때마다 높이 기준에 160dp를 더합니다. 가로, 두 패널과 분리 힌지가 있는 창의 슬롯은 접습니다.

홈은 광고가 로드되면 표시합니다. 사진 결과와 모찌 결과는 진입할 때 준비된 광고를 선택합니다. 늦게 도착한 광고는 다음 표시 기회에 사용합니다. 광고가 없을 때 편집, 저장, 재생, 공유와 화면 이동은 계속 동작합니다.

## 동의와 SDK

1. 앱을 시작할 때 UMP 동의 정보를 갱신합니다.
2. UMP가 요구하는 동의 양식을 표시합니다.
3. `canRequestAds`가 참일 때 광고 SDK를 초기화합니다. 허용 상태에서도 초기화가 완료된 뒤 광고를 요청합니다.
4. iOS는 UMP의 IDFA 메시지에서 ATT를 표시합니다. 추적을 허용하지 않은 경우 허용 범위에서 비개인화 광고를 요청합니다.
5. 사용자가 홈에서 개인정보 옵션을 열면 준비된 광고와 진행 중인 요청을 폐기합니다. 양식이 끝난 뒤 새 동의 상태를 사용합니다.

Android는 GMA Next-Gen 1.7.0과 UMP 4.0.0을 사용합니다. iOS는 GMA 13.13.0과 UMP 3.1.0을 SwiftPM으로 링크합니다. 광고 SDK에는 사진, 얼굴 분석 결과, 영상, 사진 ID와 파일 경로를 전달하지 않습니다.

## 빌드 설정

- Android 데모는 공식 데모 단위를 사용합니다. App ID를 바꿀 때 `icec.admob.appId`를 지정합니다. 운영 Release에는 `icec.admob.liveAds=true`와 같은 게시자의 `icec.admob.homeUnitId`, `icec.admob.photoResultUnitId`, `icec.admob.mochiSavedUnitId`가 필요합니다.
- iOS 데모는 `Config.xcconfig`의 Google 데모 단위 세 개를 사용합니다. 운영 빌드에는 `ADMOB_APPLICATION_ID`와 `ADMOB_HOME_UNIT_ID`, `ADMOB_PHOTO_RESULT_UNIT_ID`, `ADMOB_MOCHI_SAVED_UNIT_ID`를 지정합니다.
- TestFlight는 Google 데모 단위만 포함합니다. Internal Only로 내보냅니다. 사용자가 업로드 값을 승인한 뒤 `Personal Internal`에 배정합니다.

## 검증 기준

- 가짜 공급자로 동의 전 요청 차단, 중복 방지, 실패 후 재요청과 동의 철회 뒤 이전 응답 무시를 확인합니다.
- 현행 Gradle 품질 검사와 iOS 시뮬레이터 빌드 및 XCUITest를 실행합니다. iOS 네이티브 셸과 `ICECComposeNavigation=YES`를 각각 확인합니다.
- 양 플랫폼 대표 기기에서 홈 첫 진입과 복귀, 사진 저장 성공, 모찌 저장 전후와 조작 영역을 확인합니다.
- 데모 광고 실패·지연, 오프라인, 가로, 짧은 창과 큰 글자에서 기존 조작을 확인합니다.
- 운영 출시 전에는 UMP 메시지, 앱 인증, app-ads.txt, 개인정보처리방침, App Privacy와 Google Play Data safety를 대조합니다.
