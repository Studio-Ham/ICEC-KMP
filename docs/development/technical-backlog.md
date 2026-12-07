# 기술 백로그

> 상태: Planned
> SSOT: Git Repository
> 최종 검토일: 2026-12-01

아래 항목은 Architecture v1의 확정 구현 규칙이 아닙니다. 구현 전에 설계를 구체화하고, 확정 결과를 Spec 또는 ADR로 승격해야 합니다.

확정된 사용자 동작은 ICEC LLM Wiki의 화면별 UX와 UX 결정을 따릅니다. 아래에서 검토하는 대상은 해당 동작의 구현 방법입니다.

## 세션과 작업 수명주기

- [UX-034](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-decisions.md#ux-034)·[UX-040](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-decisions.md#ux-040)에 따른 프로세스 생존 중 작업 유지, 프로세스 종료 후 새 세션 시작과 Navigation 초기화 구현
- [Editor UX](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/editor.md)의 분석·저장 결과 보관, Foreground 복귀 시 반영과 중복 실행 방지
- OS 일시 정지·실행 시간 만료·프로세스 종료 구분과 플랫폼별 실행 제약 처리
- 분석 취소 가능 범위, 이전 결과 무효화와 재시도·Timeout 경합 처리
- [Gallery UX](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/gallery.md)의 권한·목록 재조회, 유효한 스크롤 anchor 유지와 삭제된 anchor 복구 구현
- [Result UX](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/result.md)의 저장 직전 Editor 세션·Zoom/Pan 복원과 back stack 조립

## Editor

- Pinch Zoom과 Pan의 상태 모델 및 제스처 우선순위
- 이미지 좌표계와 화면 좌표계 변환, inverse transform과 얼굴 hit-test
- Zoom/Pan 중 사진, Bounding Box와 Mosaic Preview의 정합성
- 선택된 얼굴, Zoom/Pan과 저장 직전 상태의 생명주기 및 복원 범위

## 미디어와 렌더링

- EXIF orientation과 Android/iOS 좌표계 차이: 원본·검출 정규화는 [ADR-0005](../adr/0005-basic-photo-edit.md)로 확정. Android API 24~28 썸네일과 `preview()`는 디코딩 전에 긴 변을 제한하고 같은 방향 행렬을 사용(2026-11-28, `DecodeSizeTest` 계산 검증). 구형 에뮬레이터 실측은 미실행
- 48MP급·파노라마 사진의 기본 편집 저장 메모리와 시간
- 고해상도 이미지의 decode, downsampling, memory pressure와 OOM 대응
- 대용량 사진 저장의 메모리 상한. 현재는 원본 해상도 이미지 두 장을 메모리에 올립니다([ADR-0004](../adr/0004-common-mosaic-rendering.md))
- MediaStore와 Photos 저장 결과의 공통 모델 및 오류 매핑

## 플랫폼 연동

- Android/iOS 제한 사진 접근 권한과 재요청 가능 상태 모델
- iOS 26 Liquid Glass 적용 범위와 하위 버전 폴백
- Metro의 iOS 그래프 조립과 빌드 호환성

## 검증 기반

- 대표 Android/iOS 기준 기기
- 승인된 테스트 이미지와 골든 이미지 세트
- 벤치마크 반복 횟수, warm-up과 회귀 허용 범위
- CI에서 실행할 iOS 통합 테스트의 blocking 범위

## 모찌 탄성 복원 (미검증)

기준 문서: [모찌 탄성 복원 Spec](../specs/mochi-elastic.md) (`Accepted`) · [ADR-0006](../adr/0006-mochi-elastic-architecture.md) (`Accepted`) · [ADR-0007](../adr/0007-mochi-region-front-layer.md) (`Accepted`) · [ADR-0008](../adr/0008-mochi-clip-save-and-share.md) (`Accepted`). 아래 항목은 2026-12-02 사용자 승인 뒤에도 기기 실측 전입니다. 구현 후 결과를 Spec과 ADR에 옮기고 이 절을 지웁니다.

- 반동 스프링의 현재 구현값은 `7.5Hz`, `ζ 0.28`입니다([모찌 Spec](../specs/mochi-elastic.md#41-좌표계와-고정-상수)). Build 10은 시뮬레이션 값 `ζ 0.22`를 사용했습니다. 이전 튜닝 후보는 `f = 7~8Hz`, `ζ = 0.20~0.25`였습니다. 60/120Hz 기기에서 현재 값과 후보를 대조합니다(`NOT VERIFIED`).
- Android API 24~28 `drawBitmapMesh`: 에뮬레이터·기기 크래시 0건, 경계 줄, 색 오차(`NOT VERIFIED`).
- Android API 27 칠하기 오버레이: `setPixels` + `drawImageRect` + 둥근 모서리 클립의 안정성과 화질(`NOT VERIFIED`).
- 성능: 60Hz `≥ 55fps`(`p95 ≤ 16.7ms`), 120Hz `≥ 90fps`(`p95 ≤ 11.1ms`), 유휴 `0fps`, 메쉬 칸 수 확정(`NOT VERIFIED`).
- 접근성: TalkBack/VoiceOver, `48dp`, 글꼴 200%, 대비, iOS Reduce Motion 실행 중 반영(`NOT VERIFIED`).
- 물리 상수와 자리 넘김: `r 0.20`은 초안 슬라이더 중간값이고 `L 0.9`, `DEAD 1.5`는 2026-12-02 기술 실험 값입니다. 기기 실측으로 정합니다. 영역별 앞 레이어의 표시 이동량, `0.15` 당김 정착 약 `525ms`, Android API 24~28 사진 격자 fallback의 대각선 한계도 확인합니다([4.4절](../specs/mochi-elastic.md#44-앞-레이어-메쉬와-정지-상태-원본-일치), [ADR-0007](../adr/0007-mochi-region-front-layer.md)). [자리 넘김 검증](../specs/mochi-elastic.md#자리-넘김-검증)의 입력으로 교체 직전과 직후 정점의 최대 화면 이동을 기록합니다. 기기에서는 표시 프레임 사이의 이동과 시인성도 확인합니다(`NOT VERIFIED`).
- 칠하기 오버레이 알파 `45%`의 시인성(디자인 D-3, 알려진 문제)을 기기에서 확인합니다.
