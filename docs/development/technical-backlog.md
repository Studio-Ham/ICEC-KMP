# 기술 백로그

> 상태: Planned
> SSOT: Git Repository
> 최종 검토일: 2026-11-30

아래 항목은 Architecture v1의 확정 구현 규칙이 아닙니다. 구현 전에 설계를 구체화하고, 확정 결과를 Spec 또는 ADR로 승격해야 합니다.

확정된 사용자 동작은 ICEC LLM Wiki의 화면별 UX와 UX 결정을 따릅니다. 아래에서 검토하는 대상은 해당 동작의 구현 방법입니다.

## 세션과 작업 수명주기

- [UX-034](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-decisions.md#ux-034)·[UX-040](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/ux-decisions.md#ux-040)에 따른 프로세스 생존 중 작업 유지, 프로세스 종료 후 새 세션 시작과 Navigation 초기화 구현
- [Editor UX](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/editor.md)의 분석·저장 결과 보관, Foreground 복귀 시 반영과 중복 실행 방지
- OS 일시 정지·실행 시간 만료·프로세스 종료 구분과 플랫폼별 실행 제약 처리
- 분석 취소 가능 범위, 이전 결과 무효화와 재시도·Timeout 경합 처리
- [Gallery UX](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/gallery.md)의 권한·목록 재조회, 유효한 스크롤 anchor 유지와 삭제된 anchor 복구 구현
- [Result UX](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/policies/result.md)의 저장 직전 Editor 세션·Zoom/Pan 복원과 back stack 조립
- 기존 결함(모찌 이전, 2026-11-17부터): Android에서 글자 크기·언어 같은 설정 변경으로 `MainActivity`가 재생성되면 인메모리 `backStack`(`App.kt:69`)이 저장되지 않고 `AndroidManifest.xml:31` `configChanges`에 `fontScale`·`locale`이 없어 편집 세션이 사라지고 Home으로 돌아갑니다. 모찌 기능 범위 밖이므로 별도 Issue로 추적합니다.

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

## 모찌 이미지 변형 (알려진 제약과 미검증)

기준 명세: [모찌 이미지 변형 Spec](../specs/mochi-deformation.md) · [ADR-0006](../adr/0006-mochi-deformation-architecture.md) (두 문서 모두 `Proposed`).

### 미검증 (`NOT VERIFIED`)

- **AC-21 실기기 벤치마크**: 60/120Hz 드래그·정착 fps 및 `p95` 프레임 시간, 12MP 저장 1.5초, 48MP·파노라마 OOM 0건. 에뮬레이터 참고값(Pixel_10_Pro API 37: `p95 21ms`, 유휴 `0fps`)만 확보했습니다.
- **Android API 24~27 `drawBitmapMesh` 경로**: 에뮬레이터·실기기 수동 호환성(크래시 0건, 경계 줄 0px, 색 오차 `≤ ±2/255`).
- **접근성·생명주기 실기기 점검**: TalkBack/VoiceOver 수동 점검, iOS 글자 200%, iOS Reduce Motion 앱 실행 중 실시간 반영, iOS `PhotoLibrary.keepAlive` 백그라운드 연장.
- **메쉬 칸 수 확정 실험**: `32×48`, `40×60`, `48×72` 120Hz 실기기 `p95`와 4배 확대 윤곽 품질 비교.

### 알려진 제약

- **지우개 최외곽 링 잔류 (MVP 허용)**: 같은 크기 지우개로 같은 위치를 지울 때 스탬프 최외곽 링(약 `r > 0.95R`, 값 ≤ `13/255`)이 남을 수 있습니다. 가중치 5% 이하로 시각 영향과 잡기 판정 영향이 미미해 MVP에서 허용합니다.
- **저메모리 Undo 마스크 정리 미구현**: Wiki `feature-spec.md` 5절의 저메모리 경고 시 오래된 Undo 마스크 정리는 구현하지 않았습니다(기술 명세 범위 외, 20단계 상한 ≤ `5MB`, MAIN TASK 승인).
- **커스텀 마스크 저장-미리보기 경계 차이 (N02, MAIN TASK 결정)**: 저장은 가중치 0 픽셀을 원본으로 되돌리는 이진 합성(`DstIn`·`DstOver`)을 적용하지만, 미리보기는 프레임 비용 때문에 이 합성을 넣지 않고 메쉬만 그립니다. 마스크 경계에서 차이는 최대 약 4.6 미리보기 px(약 화면 1pt)입니다(D02·N02).
- **`accessibilityPoint()` 얇은 영역 제약 해소 및 폴백 스캔 비용 (N01)**: 기존 512px 맵 해상도 미감지 제약은 FIX3(`6d3a4d2`)에서 맵에 후보가 없을 때만 미리보기 실제 알파·마스크를 행 단위로 스캔하는 `previewPoint()` 폴백을 추가해 해소했습니다. 단, 512px 맵에 후보가 없는 드문 상태에서는 `publish()`마다 미리보기 전체 행 스캔 비용이 발생합니다(개선 후보는 아래 `N05` 참조).
- **iPhone 17 Pro 캔버스 사진 높이 트레이드오프 (D07·FIX2·FIX4, 디자인 검토 대상)**: 본문 높이 `722dp`(안전 영역·앱 바 제외)에서 `mochiRoomy(722.dp) == false`로 Figma 간격(`828dp` 기준)을 적용하지 않고 사진 크기를 우선합니다. 조작 영역을 자연 높이로 스크롤 없이 표시하면서 사진 열은 약 `206dp`, 캔버스 사진 높이는 약 `135dp`입니다. 디자인 검토에서 여백·간격 조정 여부를 결정합니다.

### 개선 후보

- **`accessibilityPoint()` 대체점 캐시 및 조건부 무효화 (N05, minor, MAIN TASK 결정)**: 512px 맵에 후보가 없는 얇은 불투명 영역에서 `AccessibilityAddCenterDeform` 액션 시작(`MochiEditViewModel.kt:427-441`)과 직후 `publish()`(`MochiEditViewModel.kt:496-513`, `MochiSimulationState.kt:136-180`)가 메인 스레드에서 대체점을 두 번 다시 찾습니다(`2048²` 입력 기준 행 4,096회 읽기, 기기 입력 지연 미측정). 이번 범위에서는 수정하지 않고, 이미지·마스크가 바뀔 때만 대체점을 무효화하고 고정점·파라미터 갱신에서는 계산된 좌표를 재사용하는 개선 후보로 기록합니다.
