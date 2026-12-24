# 코레일톡 커넥톰 수신 검사

[3.5.5.1](https://team-workspace-phi.vercel.app/issues/TEAM-954)에서 일반 Debug 앱으로 설치된 코레일톡에 맞는 화면 지도를 한 번 조회한다. [C3 목록과 파일 계약](https://github.com/LGCNS-FINALPROJECT-TEAM2/senior-guide-backend/blob/908b1bcb0b552412d6851cf6d0eb04be19b1cccd/contracts/c3-maps.openapi.yaml)과 [파일 규격](https://github.com/LGCNS-FINALPROJECT-TEAM2/senior-guide-backend/blob/908b1bcb0b552412d6851cf6d0eb04be19b1cccd/contracts/c3-connectome.schema.json)을 기준으로 한다.

## 실행

저장소 루트에서 JDK 17과 Android SDK 37로 실행한다.

```powershell
.\gradlew.bat :app:assembleDebug :app:assembleProbe :app:assembleRelease
.\gradlew.bat :app:testDebugUnitTest :app:testProbeUnitTest :app:lintDebug :app:lintProbe :app:lintRelease
```

1. 코레일톡이 설치된 시험 기기에 `app/build/outputs/apk/debug/app-debug.apk`를 설치한다. 기존 설치본과 서명 및 보존할 데이터부터 확인한다.
2. 앱 목록에서 **도토리 지도 검사**를 연다. 접근성 권한을 켜거나 안내를 시작할 필요가 없다.
3. 경로가 없는 시험 서버 HTTPS 주소와 해당 서버용 시험 인증값을 입력하고 **지도 한 번 확인**을 누른다. 입력란은 요청 시 지워진다. 화면을 닫으면 진행 중인 요청을 취소한다.
4. 목록과 파일이 각각 200이고 검사에 통과하면 설치 버전, 판 번호, 화면과 연결 수가 표시된다. 오류가 나면 단계를 확인하고 수동으로 다시 실행한다. 주소, 인증값, 원문을 기록하지 않는다.

## 판정 범위

- [APP-11-03](https://team-workspace-phi.vercel.app/issues/TEAM-344)과 12월 22일 팀 결정에 따라 목록의 각 앱과 지도 파일에 `category` 항목이 있어야 한다. 규격에 있는 분류값과 `null`은 허용한다. 항목 누락과 문자열 `"null"`은 거부한다. 분류로 앱 지원 여부를 판단하지 않는다.

- 목록에서 코레일톡 한 건만 골라 설치 버전 원문을 파일 요청의 `appVersion`으로 전달한다. 두 요청의 `X-App-Version`은 도토리 자체 빌드 번호다.
- 목록의 이름과 버전 범위는 C3 0.6.3 기준 선택값이다. 목록에 표시된 범위만 파일과 대조한다. 범위의 양 끝을 포함하며 버전 뒤의 부가 문구는 범위 비교 때만 제외한다.
- 두 응답에서 추적 번호를 확인한다. 파일 응답의 태그(`ETag`)는 패키지, 판 번호와 설치 버전 원문을 C3 방식으로 조합한 값과 따옴표까지 일치해야 한다.
- 화면 판별 조건과 버튼 선택 조건의 자료형, 허용값, 화면과 경로별 지원 버전을 검사한다. 확인 화면에서 나가거나 결제·송금 대기 화면에 들어가는 탭 동작은 확인이 필수다. 확인 단계의 말풍선을 숨긴 파일도 거부한다.
- 판 번호, 패키지, 버전 범위, 파일 규격, 주요 필수 필드와 경로 참조를 확인한다. 메모리 사용을 제한하기 위해 각 본문은 압축 해제 후 최대 4 MiB로 제한한다.
- 자동 시험은 OkHttp에서 요청을 가로채 가상 응답을 반환한다. 실제 네트워크, 인증 서버, 기기 화면과 서버의 전체 스키마 검사는 별도로 확인한다.
- 파일을 저장하거나 안내에 적용하지 않는다. 304 응답은 새 수신 성공에 포함하지 않는다. 발행본 전체와 실서버 응답 대조는 [3.5.5.2](https://team-workspace-phi.vercel.app/issues/TEAM-955)에서 진행한다.
