# fastlane 스토어 메타데이터

```
metadata/android/{ko-KR,en-US}/  title, short_description, full_description, images/icon.png(512px)
metadata/ios/{ko,en-US}/         name, subtitle, promotional_text, description, keywords, privacy_url, support_url
check_lengths.py                 글자 수 제한 확인 (초과 시 exit 1)
```

## 원본 문서

- 스토어 문구: ICEC-Project-Knowledge `docs/release/store-listing.md`
- 개인정보처리방침: ICEC-Project-Knowledge `docs/release/privacy-policy.md` (`site/privacy/`에 반영)

## 갱신 방법

1. 원본 문서를 먼저 고칩니다.
2. 바뀐 문구를 이 폴더의 `.txt`에 옮깁니다.
3. `python3 fastlane/check_lengths.py`를 실행합니다.

## 스토어 웹사이트

[Pages 워크플로](../.github/workflows/pages.yml)는 `develop`의 [site/](../site/)를 [ICEC 기본 주소](https://studio-ham.github.io/ICEC-KMP/)에 배포합니다.
배포 전에 판매자, 문의 이메일, 개인정보 담당자, 시행일과 스토어 링크의 미정 표시를 모두 채웁니다.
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
