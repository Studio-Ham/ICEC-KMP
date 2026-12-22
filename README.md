<p align="center">
  <img src="./assets/readme/hero.png" width="100%" alt="ICEC (Mosaic Editor Creator) — 얼굴을 자동 검출해 고른 얼굴만 가리는 Android·iOS 사진 앱">
</p>

<p align="center">
  <a href="https://apps.apple.com/app/id6836377004"><b>App Store</b></a> ·
  <a href="https://play.google.com/store/apps/details?id=com.studioham.icec"><b>Google Play</b></a> ·
  <a href="https://studio-ham.github.io/ICEC-KMP/">홈페이지</a> ·
  <a href="https://studio-ham.github.io/ICEC-KMP/privacy/">개인정보처리방침</a> ·
  <a href="https://studio-ham.github.io/ICEC-KMP/support/">지원</a>
</p>

<p align="center">
  <a href="#앱-소개">앱 소개</a> ·
  <a href="#사용-흐름">사용 흐름</a> ·
  <a href="#주요-기능">주요 기능</a> ·
  <a href="#개인정보-보호">개인정보 보호</a> ·
  <a href="#앱-구조">앱 구조</a> ·
  <a href="#기술-선택">기술 선택</a> ·
  <a href="#기술-스택">기술 스택</a> ·
  <a href="#ai-협업-개발">AI 협업 개발</a> ·
  <a href="#빌드와-테스트">빌드와 테스트</a> ·
  <a href="#문서">문서</a>
</p>

## 앱 소개

사진 속 얼굴을 자동으로 찾고, 고른 얼굴만 모자이크로 가리는 Android·iOS 앱입니다. 현재 버전은 `1.3.0`이며 한국어와 영어를 지원합니다.

| 불편했던 점 | ICEC의 방법 |
| --- | --- |
| 단체 사진에서 얼굴을 하나씩 칠해 가려야 함 | 얼굴을 자동으로 찾고, 가릴 얼굴만 탭 |
| 개인 사진을 외부 서버에 올리기가 불안함 | 사진 처리는 모두 기기 안에서 실행 |
| 간단한 편집에도 회원가입이 필요함 | 로그인과 결제 없이 바로 사용 |

## 사용 흐름

<p align="center">
  <img src="./assets/readme/screens-flow.webp" width="100%" alt="사용 흐름 5단계 실제 화면: 앱 실행, 사진 선택, 기능 선택, 얼굴 선택, 저장 완료">
</p>

사진 한 장을 고른 뒤 **편집**, **모자이크**, **모찌** 중 하나를 선택합니다. 결과는 새 파일로 저장하므로 원본은 바뀌지 않습니다.

## 주요 기능

### 얼굴 선택 모자이크

<p align="center">
  <img src="./assets/readme/feature-mosaic.webp" width="100%" alt="얼굴 3개를 자동 검출하고, 그중 2개를 선택해 모자이크를 적용한 뒤 새 사진으로 저장한 화면">
</p>

- 얼굴을 탭하면 저장하기 전에 모자이크 결과를 바로 볼 수 있습니다.
- 작은 얼굴은 최대 4배까지 확대해서 고를 수 있습니다.

### 기본 편집

<p align="center">
  <img src="./assets/readme/feature-edit.webp" width="100%" alt="고양이 사진에 4:3 자르기, 90도 회전, 좌우 반전을 적용한 화면과 실제 편집 버튼">
</p>

- 자르기, 회전, 반전을 함께 적용해 한 번에 저장할 수 있습니다.

### 모찌

<p align="center">
  <img src="./assets/readme/feature-mochi-pull.gif" width="360" alt="고양이의 양쪽 볼을 차례로 당겼다 놓으면 튕기며 원래 모양으로 돌아오는 모찌 실행 화면">
</p>

<p align="center">
  <img src="./assets/readme/feature-mochi.webp" width="100%" alt="고양이 볼을 칠하고, 당기고, 놓은 뒤 녹화 영상을 저장·공유하는 모찌 4단계 화면">
</p>

- 칠한 부분을 당겼다 놓으면 말랑하게 튕기며 원래 모양으로 돌아옵니다.
- 직접 칠하는 대신 **얼굴 자동 선택**으로 영역을 지정할 수도 있습니다.

## 개인정보 보호

<p align="center">
  <img src="./assets/readme/privacy.svg" width="100%" alt="사진 읽기, 얼굴 검출, 편집, 저장은 기기 안에서 처리하고 광고, 오류 보고, 푸시 알림 등만 인터넷을 사용한다는 구성도">
</p>

- **자체 서버가 없습니다.** 사진과 얼굴 정보를 모으거나 보관하지 않습니다.
- **위치 정보를 지웁니다.** 저장한 사진에는 촬영 위치(GPS) 같은 메타데이터(EXIF)가 남지 않습니다.
- **오프라인에서도 동작합니다.** 단, iCloud에만 있는 사진은 내려받을 때 인터넷이 필요합니다.

## 앱 구조

Kotlin Multiplatform(KMP)으로 화면과 로직을 한 번만 작성해 Android와 iOS에서 함께 사용합니다.

### 모듈 구성

<p align="center">
  <img src="./assets/readme/architecture-modules.svg" width="100%" alt="앱 실행, 화면 연결, 기능 화면, 공통 모듈, OS 기능으로 나눈 모듈 구성도">
</p>

- 기능 화면끼리는 서로 참조하지 않습니다. 화면 연결은 `composeApp`이 맡습니다.
- 얼굴 검출 모듈은 `feature/editor`만 사용합니다. 광고 SDK는 `androidApp`과 `iosApp`에만 있습니다.

### 상태 관리

<p align="center">
  <img src="./assets/readme/state-flow.svg" width="100%" alt="화면의 입력을 ViewModel이 처리해 상태를 바꾸고, 바뀐 상태로 화면을 다시 그리는 단방향 데이터 흐름">
</p>

- MVVM과 단방향 데이터 흐름(UDF)을 사용합니다. 화면은 상태를 보여 주고, 로직은 ViewModel이 처리합니다.

### Android와 iOS 구현 차이

| 기능 | 플랫폼별 구현 |
| --- | --- |
| 사진 읽기 · 저장 | **Android** MediaStore<br>**iOS** PhotoKit |
| 모찌 영상 녹화 | **Android** MediaCodec · MediaMuxer<br>**iOS** AVAssetWriter |
| 화면 이동 | **Android** Navigation 3<br>**iOS** 26 이상은 UIKit, 이전 버전은 Navigation 3 |

## 기술 선택

개발하면서 부딪힌 문제와 해결 방법입니다. 비교한 대안은 [기술 결정 기록(ADR)](docs/adr/README.md)에 남겼습니다.

<p align="center">
  <img src="./assets/readme/decisions.svg" width="100%" alt="모자이크, iOS 얼굴 검출, iOS 화면 이동, 모찌에서 겪은 문제와 선택한 방법을 나란히 비교한 그림">
</p>

### 모자이크를 공통 코드로 처리

- **이유:** 미리보기에서 본 모자이크가 저장한 사진에도 똑같이 나와야 합니다. 플랫폼마다 따로 만들면 같은 규칙을 여러 번 구현하고 결과도 따로 비교해야 합니다.
- **감수한 점:** 원본 크기의 이미지 두 장을 메모리에 올립니다. 1,200만 화소 사진은 약 96MB를 씁니다.
- **기록:** [ADR-0004](docs/adr/0004-common-mosaic-rendering.md)

### iOS 얼굴 검출을 SwiftPM으로 연결

- **이유:** Android와 같은 ML Kit을 쓰면서 시뮬레이터와 CI에서도 실제 검출을 테스트하기 위해서입니다. Apple Vision은 Android와 검출 결과가 달라져 제외했습니다.
- **감수한 점:** 비공식 패키지와 Kotlin 실험 기능에 의존합니다. 문제가 생기면 공식 배포본으로 되돌리는 방법도 정해 두었습니다.
- **기록:** [ADR-0003](docs/adr/0003-ios-mlkit-swiftpm-import.md)

### iOS 26 화면 이동을 UIKit으로 전환

- **이유:** SwiftUI로 옮기면 화면 이동 상태가 Swift와 Kotlin에 나뉩니다. UIKit의 `UINavigationController`를 쓰면 상태를 Kotlin 한 곳에서 관리할 수 있습니다.
- **감수한 점:** 화면마다 Compose 화면을 따로 만들어 비용이 늘어납니다.
- **기록:** [ADR-0009](docs/adr/0009-ios-native-navigation-shell.md)

### 모찌의 움직임을 영역별로 분리

- **이유:** 떨어져 칠한 영역은 따로 움직이고, 칠하지 않은 부분은 원본 그대로 남아야 합니다.
- **성능:** 프레임마다 바뀌는 값을 화면 상태(StateFlow)에서 분리해, 매번 화면 전체를 다시 구성하지 않게 했습니다.
- **감수한 점:** 움직이는 영역이 많을수록 그리는 비용이 늘어납니다. Android 9 이하에서는 대각선으로 당길 때 덜 늘어납니다.
- **기록:** [ADR-0006](docs/adr/0006-mochi-elastic-architecture.md) · [ADR-0007](docs/adr/0007-mochi-region-front-layer.md)

## 기술 스택

| 분류 | 사용 기술 |
| --- | --- |
| 언어 | Kotlin · Swift |
| UI | Compose Multiplatform · iOS 26 Liquid Glass 버튼 |
| 비동기 처리 | Coroutines · Flow |
| 의존성 주입(DI) | Metro |
| 얼굴 검출 | Google ML Kit |
| 광고 · 운영 | AdMob · Firebase Crashlytics · Firebase Cloud Messaging |
| 테스트 · CI | kotlin.test · XCUITest · Spotless(ktlint) · GitHub Actions |
| 지원 버전 | Android 7.0(API 24) 이상 · iOS 15.5 이상 |

라이브러리 버전은 [libs.versions.toml](gradle/libs.versions.toml)에서 확인할 수 있습니다.

## AI 협업 개발

기획 정리, 디자인, 구현, 테스트, 스토어 제출 준비를 AI 에이전트와 함께 진행했습니다. AI는 새 대화를 시작하면 이전 결정을 알지 못합니다. 그래서 결정을 대화가 아닌 문서에 남기고, 작업할 때마다 필요한 문서를 찾아 읽게 했습니다.

### 문서를 셋으로 나눈 이유

<p align="center">
  <img src="./assets/readme/ai-docs.svg" width="100%" alt="기획은 사용자 승인 후, 디자인은 Figma에서 먼저 확정한 뒤, 개발은 PR과 ADR로 변경하는 기준 문서 구성">
</p>

- **기획:** AI는 제품 정책을 직접 고치지 않고 제안만 남깁니다. 구현에 맞춰 요구사항이 바뀌는 일을 막습니다.
- **디자인:** 화면 이름에 `[승인]`이나 `[탐색]`을 붙여, 시안을 최종 화면으로 착각하지 않게 합니다.
- **개발:** 기술 명세와 결정 이유를 코드와 함께 두고, 코드가 바뀌면 같은 PR에서 문서도 고칩니다.

실제로 얼굴 분석을 별도 화면으로 바꾼 기획 결정이 기술 문서와 충돌한 적이 있습니다. 구현 전에 두 문서를 대조하다 발견해 [ADR-0001](docs/adr/0001-face-analysis-route.md)로 맞췄습니다.

### 문제별로 선택한 방법

| 막으려는 문제 | 선택한 방법 |
| --- | --- |
| 문서마다 내용이 달라짐 | **단일 기준 문서(SSOT)**<br>항목마다 원본을 한 곳에만 두고, 다른 문서에서는 링크로 연결 |
| AI가 모르는 내용을 추측함 | **컨텍스트 엔지니어링**<br>작업에 필요한 문서만 검색해 전달하고, 근거가 없으면 사용자에게 확인 |
| 이미 바뀐 결정을 따름 | **문서 관계 그래프(DAG)**<br>대체된 결정을 기록해 검색할 때 경고하고, 끊긴 링크와 순환을 자동 검사 |
| AI 도구마다 작업 방식이 다름 | **에이전트 규칙과 스킬**<br>[AGENTS.md](AGENTS.md)와 공용 스킬을 함께 사용 |
| 동시에 작업하면 변경이 섞임 | **Git Worktree**<br>작업마다 폴더와 브랜치를 분리 |
| 한쪽 플랫폼에서만 동작함 | **피드백 루프**<br>PR마다 Android와 iOS를 모두 빌드하고 테스트하며, 실패하면 고친 뒤 다시 검사 |
| AI가 기준을 임의로 바꿈 | **사용자 승인(Human-in-the-loop)**<br>정책과 디자인 변경, `main` 병합은 사용자가 최종 결정 |

문서 검색에는 벡터 DB 대신 Python 표준 라이브러리로 만든 검색 명령을 씁니다. 패키지 설치나 API 키 없이 어떤 AI 도구에서도 실행할 수 있습니다.

### 작업 순서

<p align="center">
  <img src="./assets/readme/ai-workflow.svg" width="100%" alt="요구사항 확인, 작업 등록, 작업 공간 분리, AI 구현, 자동 검사, 사용자 승인의 6단계와 각 단계를 둔 이유">
</p>

## 빌드와 테스트

JDK 21 이상과 Android SDK가 필요합니다. iOS 빌드에는 macOS와 Xcode도 필요합니다.

```shell
./gradlew assembleDebug       # Android 앱 빌드
./gradlew test allTests       # 공통·플랫폼 테스트
./gradlew spotlessCheck       # 코드 형식 검사
```

iOS 앱은 `iosApp/iosApp.xcodeproj`를 Xcode로 열어 실행합니다. 자세한 명령은 [품질 전략](docs/development/quality.md#로컬-검증)에 있습니다.

## 문서

| 문서 | 내용 |
| --- | --- |
| [문서 목록](docs/README.md) | 저장소 전체 문서 안내 |
| [앱 구조](docs/architecture/overview.md) · [모듈 구성](docs/architecture/module-boundaries.md) | 설계 원칙과 모듈별 역할 |
| [기능 명세](docs/specs/README.md) | 화면별 동작과 예외 처리 |
| [기술 결정 기록(ADR)](docs/adr/README.md) | 기술을 선택한 이유와 대안 |
| [개발 절차](docs/development/workflow.md) | 브랜치, 커밋, PR 규칙 |
