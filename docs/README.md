# ICEC 개발 SSOT

> 상태: Accepted
> 소유 위치: Git Repository
> 최종 검토일: 2026-12-20

이 디렉터리는 ICEC 구현에 적용되는 아키텍처, 기술 명세, 개발 규칙과 의사결정 기록의 단일 기준입니다.

## 운영 기준

현재 [1.3.0 출시 기록](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/release/submissions/1.3.0/README.md)의 Android 버전 코드는 9이고 iOS 빌드는 27입니다. [출시 소스](https://github.com/Studio-Ham/ICEC-KMP/tree/66abb9117edc7c54890cb6cbac9e974f1c7a9a68)와 [웹사이트 배포 절차](../fastlane/README.md#스토어-웹사이트)를 구분합니다.

## SSOT 소유권

| 대상 | SSOT | 역할 |
| --- | --- | --- |
| 제품 범위와 요구사항 | ICEC LLM Wiki PRD | 사용자 문제, MVP, Non-Goal |
| 사용자 흐름과 UX 정책 | ICEC LLM Wiki UX | 상태, 상호작용, 실패 복구, UX 결정 |
| 시각 디자인 | Figma | 화면, 컴포넌트, Variant, Prototype, Design Token |
| 디자인 참조와 규칙 | ICEC-Design | Figma 화면·상태 노드 대응, 화면 승인 기록, 승인 표시 규칙, 앱 아이콘 명세 |
| 기술 기준과 구현 | Git Repository | Architecture, Spec, ADR, 코드, 테스트, CI |
| 개발 백로그 | GitHub Issues | 승인된 개발 작업과 Acceptance Criteria |
| 실행 중 작업 | Orca Worktree | 작업 공간, 담당, Checkpoint |

2026-11-17 사용자 결정으로 제품·UX의 SSOT를 Notion에서 [ICEC LLM Wiki](references/llm-wiki.md)로 옮겼습니다. Notion은 더 이상 관리하지 않습니다.

같은 내용을 여러 SSOT에 장기간 중복하지 않습니다. 제품이나 UX가 변경되면 Wiki를 먼저 갱신하고, 영향을 받는 Repository 문서와 구현을 같은 변경 단위에서 맞춥니다. 시각 디자인이 변경되면 Figma를 먼저 확정한 뒤 Compose 구현 계약을 갱신합니다.

Repository 문서와 코드가 충돌하는 상태는 우선순위로 덮지 않고 결함으로 취급합니다. 실제 동작과 의도 중 무엇이 맞는지 확인한 뒤 같은 PR 또는 사용자가 승인한 동등한 변경 단위에서 함께 수정합니다.

## 문서 지도

### Architecture

- [Architecture v1](architecture/overview.md)
- [모듈 경계](architecture/module-boundaries.md)
- [애플리케이션 아키텍처](architecture/application-architecture.md)
- [플랫폼 기능 경계](architecture/platform-capabilities.md)

### Development

- [개발 워크플로우](development/workflow.md)
- [품질 전략](development/quality.md)
- [UI 구현 규칙](development/ui-implementation.md)
- [기술 백로그](development/technical-backlog.md)

### Records and contracts

- [기술 명세](specs/README.md)
- [ADR 인덱스](adr/README.md)
  - 얼굴 분석 Route는 [ADR-0001](adr/0001-face-analysis-route.md)을 확인합니다.
  - 화면 이동 호스트와 모듈은 [ADR-0009](adr/0009-ios-native-navigation-shell.md)와 [ADR-0010](adr/0010-core-navigation-module.md)을 확인합니다.
  - 광고 SDK 경계는 [ADR-0011](adr/0011-admob-banner-boundary.md)을 확인합니다.
- [제품·UX·디자인 참조](references/product-design.md)
- [ICEC LLM Wiki 참조 절차](references/llm-wiki.md)

## Agent 확인 순서

1. 루트 `AGENTS.md`
2. 이 인덱스와 작업에 관련된 Architecture 문서
3. 관련 Spec과 Accepted ADR
4. [ICEC LLM Wiki](references/llm-wiki.md)의 관련 요구사항·UX 결정
5. [제품·UX·디자인 참조](references/product-design.md#icec-design)에 연결된 승인된 Figma 노드
6. 현재 코드와 테스트

대화 기록이나 임시 작업 메모는 이 목록의 문서를 대체하지 않습니다.
