# Android 개발 환경 설정

[저장소 소개](../../README.md) · [협업 규칙](collaboration.md) · [기술 선택 근거](../adr/ADR-001-android-bootstrap.md)

목표는 새 개발 PC에서 소스 수정 없이 도토리 첫 화면을 여는 것이다. Android 저장소 하나만 받으면 된다. 다른 서비스나 PoC의 로컬 경로를 참조하지 않는다.

## 1. 프로젝트 받기

GitHub 읽기 권한이 있는 계정으로 작업할 상위 폴더에서 실행한다. 이미 내려받았다면 기존 저장소를 연다.

```bash
git clone https://github.com/LGCNS-FINALPROJECT-TEAM2/senior-guide-android.git
cd senior-guide-android
git status -sb
```

첫 PR 병합 전에 검토할 때는 PR에 올라온 작업 브랜치를 선택한다. 예를 들어 원격에 첫 PR 브랜치가 올라온 뒤에는 `git switch feat/3.7.1-android-bootstrap`으로 전환한다. 저장소 루트에 `settings.gradle.kts`와 `gradlew`가 있는지 확인한다.

## 2. JDK와 SDK 맞추기

| 항목 | 설정과 확인 방법 |
|---|---|
| JDK | 17을 설치한다. 터미널에서 `java -version`과 `javac -version`을 확인하고 `JAVA_HOME`을 JDK 루트로 지정한다. |
| Android Studio | AGP 9.2를 지원하는 버전에서 저장소 루트를 연다. Settings → Build, Execution, Deployment → Build Tools → Gradle에서 Gradle JDK를 17로 고른다. IDE 실행용 런타임은 그대로 둬도 된다. |
| SDK Manager | SDK Platforms에서 Android API 37.0, SDK Tools에서 Build Tools 36.0.0과 Platform-Tools를 설치한다. 세부 버전이 숨겨져 있으면 Show Package Details를 켠다. |
| 가상 기기 | 필요하면 Emulator와 시스템 이미지를 설치한다. 최소 지원 버전을 확인할 때는 API 30 기기를 사용한다. |
| Gradle | 저장소 Wrapper가 9.7.1을 사용한다. 별도 전역 Gradle 설치는 필요 없다. 첫 실행에는 배포 파일과 의존성을 받을 네트워크가 필요하다. |

SDK Manager에서 **Android SDK Location**을 확인한다. Android Studio가 생성한 루트 `local.properties`의 `sdk.dir`이 해당 경로와 같아야 한다. 파일이 없으면 아래 예시 중 자기 PC에 맞는 한 줄만 작성한다. 사용자 이름과 경로는 실제 설치 위치로 바꾼다.

```properties
# Windows
sdk.dir=C\:/Users/USERNAME/AppData/Local/Android/Sdk
```

```properties
# macOS
sdk.dir=/Users/USERNAME/Library/Android/sdk
```

```properties
# Linux
sdk.dir=/home/USERNAME/Android/Sdk
```

Windows에서는 드라이브 문자 뒤의 콜론을 `\:`로 적고 경로 구분에 `/`를 쓴다. `local.properties`는 [Git 제외 목록](../../.gitignore)에 있다. 개인 경로를 공유 Gradle 설정에 적지 않는다.

Android Studio에서 **Sync Project with Gradle Files**를 실행한다. 아래에서 Gradle 9.7.1, JDK 17, 루트 `Dotori`와 `:app`을 확인한다.

```powershell
.\gradlew.bat --version
.\gradlew.bat projects
```

## 3. 로컬에서 CI와 같은 검사 실행

저장소 루트에서 운영체제에 맞는 한 줄을 실행한다. `--continue`는 한 작업이 실패해도 실행 가능한 다른 검사를 계속한다. 종료 코드와 개별 결과를 모두 확인한다.

**Windows PowerShell**

```powershell
.\gradlew.bat --no-daemon --continue --console=plain :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

**macOS · Linux**

```bash
./gradlew --no-daemon --continue --console=plain :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

| 작업 | 성공 기준 | 생성 파일 |
|---|---|---|
| `:app:assembleDebug` | Debug APK 생성 | `app/build/outputs/apk/debug/app-debug.apk` |
| `:app:testDebugUnitTest` | 실제 실행한 테스트가 있고 실패·오류 0건 | `app/build/reports/tests/testDebugUnitTest/index.html` |
| `:app:lintDebug` | Lint 오류 0건. 경고는 원인과 영향 확인 | `app/build/reports/lint-results-debug.html` |

한 작업만 다시 검사하려면 Wrapper 뒤에 표의 작업명 하나만 넣는다. 기존 결과를 재사용하지 않고 단위 테스트를 실행할 때는 `:app:testDebugUnitTest --rerun-tasks`를 쓴다. 이는 새 PC에서 의존성을 처음 내려받는 시험과 구분한다.

## 4. 앱 실행과 확인

Android Studio에서 `app` 구성과 기기를 선택하고 Run을 누른다. 실기기는 개발자 옵션에서 USB 디버깅을 켜고 연결한 PC를 승인한다. 터미널을 쓸 때는 SDK의 `platform-tools`를 PATH에 추가한 뒤 아래 명령을 실행한다.

```bash
adb devices -l
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n kr.co.lgcns.dotori.debug/kr.co.lgcns.dotori.MainActivity
```

대상이 여러 대면 각 명령의 `adb` 뒤에 `-s 기기번호`를 붙인다. `device` 상태의 기기를 선택한다. Debug 패키지에는 `.debug`가 붙고 Activity 클래스에는 붙지 않는다.

- 첫 화면에서 도토리 제목, 한국어 소개 문구와 개발용 버전을 확인한다.
- 글자 크기를 키우고 화면을 회전한다. 스크롤로 모든 문구를 읽을 수 있고 시스템 표시줄에 가리지 않는지 확인한다.
- TalkBack이 제목과 문구를 읽는지 확인한다. 종료 후 재실행해 중복 안내나 비정상 종료가 없는지 본다.
- 실기기와 에뮬레이터 결과를 구분해 기기 모델, API 수준, 검증한 커밋, 관찰 결과를 PR에 남긴다. 이 단계의 기본 화면에는 외부 앱 접근 권한이 필요 없다.

## 문제 해결

| 증상 | 먼저 확인할 항목 |
|---|---|
| `SDK location not found` 또는 `PropertyEscape` | SDK Location과 `sdk.dir`을 비교한다. Windows 예시의 `C\:/` 표기를 확인한다. |
| `android-37.0` 또는 Build Tools를 찾지 못함 | SDK Manager에서 정확한 버전이 설치됐는지 확인한다. CI의 패키지명은 `platforms;android-37.0`과 `build-tools;36.0.0`이다. |
| IDE와 터미널의 빌드 결과가 다름 | Gradle JDK, `JAVA_HOME`, Wrapper의 `--version` 결과를 비교한다. |
| 의존성을 내려받지 못함 | Gradle 오프라인 모드, 프록시, Google Maven과 Maven Central 접속 여부를 확인한다. |
| Linux에서 `Permission denied` 또는 `^M` | `git ls-files --stage gradlew`의 모드가 `100755`인지, `git ls-files --eol gradlew`가 LF인지 확인한다. 실행 권한은 `chmod +x gradlew`로 복구한다. |
| `adb`가 `unauthorized`이거나 목록이 비어 있음 | 기기 잠금을 풀고 USB 디버깅 승인, 데이터 케이블, 선택한 기기를 확인한다. |
| 설치 시 서명 충돌 | 같은 앱 ID의 기존 설치본이 다른 키로 서명됐는지 확인한다. 데이터가 필요한 경우 삭제 전에 보존 방법을 먼저 정한다. |
