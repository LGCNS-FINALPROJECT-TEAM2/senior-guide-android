# 도토리 연결 시험

Android 11 이상에서 인증이 필요 없는 HTTPS GET 경로를 시험한다. 기존 Debug 앱과 함께 설치할 수 있다. [빌드 분리와 라이브러리 선택](../adr/ADR-002-home-api-probe.md)

## 빌드와 실행

```powershell
.\gradlew.bat :app:assembleProbe :app:testProbeUnitTest :app:lintProbe
```

1. `app/build/outputs/apk/probe/app-probe.apk`를 설치하고 **도토리 연결 시험**을 연다.
2. **HTTPS 기본 주소**에 외부 서비스 주소를 입력한다. 서비스별 접두 경로를 포함할 수 있다.
3. **GET 요청 경로**를 지정한다. 예를 들어 `https://example.org/guide`와 `/actuator/health`를 입력하면 `https://example.org/guide/actuator/health`로 요청한다. 전체 URL을 기본 주소에 입력했다면 경로를 비운다.
4. 화면에 표시된 URL을 확인하고 **저장하고 연결 시험**을 누른다. 주소와 경로는 기기에 저장된다. 계정 정보, 쿼리, 퍼센트 인코딩 경로는 지원하지 않는다. 토큰이나 개인정보를 넣지 않는다.
5. HTTP 상태와 응답 시간, 본문 앞부분을 확인한다. 200이어도 로그인 페이지나 프록시 기본 HTML인지 확인한다. 응답 대기는 최대 10초이며 본문은 약 4 KiB까지만 표시한다.
6. 앱을 다시 열어 주소와 경로가 복원되는지 확인하고 **저장한 주소와 결과 지우기**로 초기화한다.

## 시험 기록

12월 17일 분리 전 시험 APK에서 `https://example.org`와 `/`를 입력했다. Android 17 실기기와 에뮬레이터 모두 HTTP 200과 HTML 본문을 표시했고 강제 종료 후 주소와 경로가 복원됐다. 요청 1회에 실기기는 256 ms, 에뮬레이터는 1,391 ms가 걸렸다.

홈서버 시험은 별도로 진행한다. 플랫폼에서 제공한 서비스별 경로로 요청하고 시험 시각, 서비스명, HTTP 상태, 응답 시간, 정상 본문 일치 여부를 기록한다. 기본 경로인 `/actuator/health`의 외부 공개 여부는 서비스별로 확인한다.
