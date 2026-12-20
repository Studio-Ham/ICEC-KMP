# fastlane 스토어 메타데이터

```
metadata/android/{ko-KR,en-US}/  title, short_description, full_description, images/icon.png(512px)
metadata/ios/{ko,en-US}/         name, subtitle, promotional_text, description, keywords, privacy_url, support_url, marketing_url
check_lengths.py                 글자 수 제한 확인 (초과 시 exit 1)
```

## 원본 문서

현재 운영판은 [ICEC 1.3.0](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/release/submissions/1.3.0/README.md)입니다. Android 버전 코드는 9입니다. iOS 빌드 번호는 27입니다.

- 스토어별 확정 문구는 Wiki의 [App Store](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/release/submissions/1.3.0/app-store-copy.json)와 [Google Play](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/release/submissions/1.3.0/google-play-copy.json) 제출 기록에 있습니다. 다음 버전의 문구는 `metadata/`에서 준비합니다.
- [개인정보처리방침 게시 원본](../site/privacy/index.html)은 2026-12-08부터 광고·오류 진단·알림을 포함합니다. [Wiki 방침](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/release/privacy-policy.md)에서 적용 범위를 확인합니다.
- [스토어 등록 정보](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/release/store-listing.md)에서 언어별 출처를 확인합니다. 광고 도입 전 자료는 이력으로만 사용합니다.

## 갱신 방법

1. 대상 스토어와 출시 버전을 확인합니다.
2. 해당 언어의 `metadata/` 파일을 수정합니다. 업데이트 문구는 버전별로 준비합니다.
3. `python3 fastlane/check_lengths.py`를 실행합니다.
4. 개인정보처리방침 변경 시 게시 원본의 한국어와 영어 본문을 함께 검토합니다. [지원 페이지](../site/support/index.html)의 설명도 대조합니다.
5. [Wiki 제출 규칙](https://github.com/Studio-Ham/ICEC-LLM-WiKi/blob/main/docs/release/submission-rules.md)에 따라 실제 제출본을 버전별로 보관합니다. 이전 버전의 기록을 유지합니다.

## 스토어 웹사이트

[Pages 워크플로](../.github/workflows/pages.yml)는 `develop`의 [site/](../site/)를 [ICEC 기본 주소](https://studio-ham.github.io/ICEC-KMP/)에 배포합니다.
배포 전에 판매자, 문의 이메일, 개인정보 담당자, 시행일과 스토어 링크를 확인합니다.
웹 페이지를 변경하면 `develop`에서 워크플로를 수동으로 실행합니다.
배포 후 [개인정보처리방침](https://studio-ham.github.io/ICEC-KMP/privacy/)과 [지원 페이지](https://studio-ham.github.io/ICEC-KMP/support/)를 확인합니다.

## AdMob 판매자 파일

[site/app-ads.txt](../site/app-ads.txt)가 원본입니다.
ICEC의 Pages 워크플로는 이 파일을 `/ICEC-KMP/app-ads.txt`에 배포합니다.
[AdMob](https://support.google.com/admob/answer/9363762?hl=ko)은 [도메인 루트의 파일](https://studio-ham.github.io/app-ads.txt)을 읽습니다.
[조직 Pages 저장소](https://github.com/Studio-Ham/studio-ham.github.io)의 `main` 브랜치가 루트 파일을 제공합니다.

1. AdMob에서 발급한 판매자 정보를 원본에 반영합니다.
2. 원본 변경을 `develop`에 병합합니다.
3. 최신 `develop`에서 [`tools/verify_app_ads.sh`](../tools/verify_app_ads.sh)를 실행합니다.
4. 검사 결과가 `differs`이면 원본을 조직 Pages 저장소의 `app-ads.txt`에 그대로 복사합니다.
5. 복사한 파일의 변경을 검토합니다.
6. 검토한 변경을 조직 저장소의 `main`에 반영합니다.
7. 조직 Pages 배포 후 같은 검사 명령을 다시 실행합니다.
8. [AdMob의 app-ads.txt 화면](https://admob.google.com/v2/apps/appadstxt)에서 앱별 최종 크롤링 시각과 상태를 확인합니다.

검사 결과가 `matches`이면 4~7단계를 건너뜁니다.
요청이 실패하거나 응답 형식이 다르면 먼저 루트 URL과 조직 Pages의 배포 상태를 확인합니다.
