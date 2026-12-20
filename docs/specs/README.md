# 기술 명세

> 상태: Accepted
> SSOT: Git Repository
> 최종 검토일: 2026-12-20

Spec은 승인된 제품·UX 요구사항을 구현 가능한 계약으로 표현합니다. 사용자 정책을 새로 결정하거나 Wiki 정책 내용을 그대로 복제하지 않습니다.

## 작성 기준

- 하나의 기능 또는 플랫폼 기능 경계를 대상으로 합니다.
- 관련 PRD, UX 문서, `UX-###`, Figma 노드와 ADR을 연결합니다.
- 입력, 출력, 상태 전이, 플랫폼 차이, 실패 처리와 Acceptance Criteria를 기록합니다.
- 구현 파일이나 라이브러리 내부 세부사항보다 외부에서 지켜야 할 동작과 경계를 설명합니다.
- 코드 변경으로 계약이 달라지면 같은 변경 단위에서 Spec을 갱신합니다.
- 미확정 항목은 Spec에 확정값처럼 쓰지 않고 [기술 백로그](../development/technical-backlog.md)에 둡니다.

새 Spec은 [템플릿](template.md)으로 작성합니다.

## 현재 Spec

- [Gallery](gallery.md) — Accepted (2026-11-17)
- [FaceAnalysis](face-analysis.md) — Accepted (2026-11-17)
- [Editor](editor.md) — Accepted (2026-11-19)
- [Result](result.md) — Accepted (2026-11-19)
- [도구 팔레트와 기본 편집](basic-edit.md) — Accepted (2026-11-27)
- [모찌 탄성 복원](mochi-elastic.md) — Accepted (2026-12-02)

## 검토 중인 Spec

- [AdMob 고정형 적응형 배너](admob-banner.md) — Draft (2026-12-07). 1.3.0 운영판과 내부 QA의 배치, 동의 순서와 채널별 설정을 기록합니다.
