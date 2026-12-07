# Architecture Decision Records

> 상태: Accepted
> SSOT: Git Repository
> 최종 검토일: 2026-12-07

ADR은 Architecture v1 이후 아키텍처 경계, 핵심 기술, 테스트·CI 정책에 의미 있는 변화가 생길 때 작성합니다. Architecture v1 자체는 현재 기준 문서로 이관했으므로 과거 결정을 소급해 여러 ADR로 만들지 않습니다.

## 파일 규칙

- 형식: `NNNN-short-title.md`
- 번호는 `0001`부터 순서대로 증가합니다.
- 상태는 `Proposed`, `Accepted`, `Superseded`, `Rejected` 중 하나입니다.
- Accepted ADR의 결정이 바뀌면 기존 결정 이력을 보존합니다.
- 새 ADR에서 어떤 결정을 대체하는지 기록합니다.
- 같은 변경에서 영향을 받는 Architecture, Spec, 코드와 테스트를 갱신합니다.

새 ADR은 [템플릿](template.md)을 복사해 작성합니다.

## 현재 ADR

- [ADR-0001: FaceAnalysis 별도 Navigation Route 도입](0001-face-analysis-route.md) — Accepted (2026-11-06)
- [ADR-0002: Android 진입점을 androidApp 모듈로 분리](0002-android-app-module.md) — Accepted (2026-11-17)
- [ADR-0003: iOS ML Kit을 Kotlin SwiftPM import로 연결](0003-ios-mlkit-swiftpm-import.md) — Accepted (2026-11-17)
- [ADR-0004: 모자이크 픽셀 처리를 공통 코드로 구현](0004-common-mosaic-rendering.md) — Accepted (2026-11-18)
- [ADR-0005: 도구 팔레트와 기본 편집을 feature/editor에 추가](0005-basic-photo-edit.md) — Accepted (2026-11-27)
- [ADR-0006: 모찌 탄성 복원의 공통 엔진과 그래픽 어댑터](0006-mochi-elastic-architecture.md) — Accepted (2026-12-02, 결정일 2026-12-01)
- [ADR-0007: 모찌 영역별 스프링과 원본 뒤·앞 레이어 렌더링](0007-mochi-region-front-layer.md) — Accepted (2026-12-02)
- [ADR-0008: 모찌 녹화 클립 저장·공유 경계, 이탈 확인과 줌·팬 녹화](0008-mochi-clip-save-and-share.md) — Accepted (2026-12-02)
- [ADR-0009: iOS 26 네이티브 화면 이동 셸](0009-ios-native-navigation-shell.md) — Accepted (2026-12-06)
- [ADR-0010: 화면 이동 구조를 core/navigation 모듈로 분리](0010-core-navigation-module.md) — Accepted (2026-12-06)
- [ADR-0011: AdMob을 플랫폼 앱 셸에 연결](0011-admob-banner-boundary.md) — Accepted (2026-12-07)
