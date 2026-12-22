# 일반 앱과 P1에서 안내를 한 번 시작하기

[3.5.2.4 공통 실행 기반](https://team-workspace-phi.vercel.app/issues/TEAM-867) · [공통 설계](https://github.com/LGCNS-FINALPROJECT-TEAM2/senior-guide-android/blob/3fea7e565062693d1a92c07c0db0f912ef4ce5fd/docs/architecture/android-overview.md)

일반 앱에서 접근성 설정을 열어 **도토리 안내**를 켜고 돌아온 다음 **안내 시작**을 누릅니다. ‘안내 요청을 받았어요.’가 표시됩니다. **안내 닫기**를 누르면 다음 요청을 받을 수 있습니다. 안내 중에는 [코레일톡 화면 전환](guide-integration.md#화면-전환과-권한-해제)을 감지합니다. 실제 서버 전송은 3.5.2.3에서 연결합니다. 음성 안내 요청에서 마이크를 거부해도 일반 시작은 사용할 수 있습니다.

## 한 번만 전달하는 방법

- 석주가 관리하는 `DotoriApplication`은 프로세스 안에서 `GuideRuntime` 하나를 유지합니다. 화면 생성과 서비스 연결 자체는 시작 이벤트를 보내지 않습니다.
- 선아의 [3.2.1.1](https://team-workspace-phi.vercel.app/issues/TEAM-828)에서 토리 버튼을 누른 사실을 받으면 대기 중에는 `app.startGuide(GuideSource.TORI)`를 호출합니다. 이미 안내 중인 경우에는 기존 안내를 유지하고 306 메뉴를 여는 이벤트를 보냅니다. 화면과 서비스에서 동시에 시작하지 않습니다.
- 수경의 [3.5.1.1](https://team-workspace-phi.vercel.app/issues/TEAM-827)에서는 `DotoriApplication.startGuide`의 수신부에서 시작 출처를 엔진 이벤트로 한 번 변환합니다. 엔진이 목표와 현재 상태를 보고 동작을 결정합니다. 커넥톰이나 로그인 판단은 실행 기반에 추가하지 않습니다.

다음은 호출 규칙을 확인하는 순수 Kotlin 예시입니다. 실제 앱에서는 이미 만들어진 runtime을 사용합니다.

```kotlin
val runtime = GuideRuntime()
val received = mutableListOf<GuideSource>()
lateinit var complete: () -> Unit
val accepted = runtime.dispatch(GuideSource.HOME) { source, finish ->
    received += source
    complete = finish
}
check(accepted && received.size == 1)
check(!runtime.dispatch(GuideSource.TORI) { _, _ -> error("중복 호출") })
complete()
```

같은 요청을 처리하는 동안 두 번째 호출은 false입니다. 종료·취소 시 해당 호출의 완료 함수를 실행합니다. 이전 완료 함수가 늦게 실행돼도 다음 호출을 해제하지 않습니다. 전달 중 예외가 나면 호출을 해제하고 예외를 호출자에게 돌려줍니다. 완료 함수는 서버 종료 요청을 보내지 않습니다.

## 빌드별 범위

| 구분 | 연결과 제한 |
| --- | --- |
| 일반 앱 | MainActivity와 접근성 서비스가 같은 애플리케이션을 사용합니다. 연결이 끊기면 진행 상태를 해제합니다. [3.3.1.2 통합본](guide-integration.md)은 안내를 시작하고 화면을 명시적으로 요청할 때만 보호 검사를 거쳐 읽습니다. |
| Debug | 개발용 공급자가 실행 중인 DebugGuideConfig.configure(base, token)에 보안 주소와 시험 인증을 함께 전달합니다. 유효하지 않으면 기존 값도 해제합니다. clear() 또는 프로세스 종료로 폐기합니다. 코드는 인증값을 파일이나 로그에 쓰지 않습니다. |
| Probe | 별도 GuideActivity와 RailService만 등록합니다. 최초 발화와 목표 직접 전송은 공통 진입점에서 시작합니다. 기존 세션의 답변·재조회·종료는 새 시작이 아닙니다. 합성 입력과 진단은 이 빌드에만 둡니다. |
| Release | 개발용 공급자와 P1 화면을 포함하지 않습니다. 정식 연결 정보가 없으면 GuideTransport.newCall은 null을 반환합니다. |

[3.5.2.3](https://team-workspace-phi.vercel.app/issues/TEAM-832)에서 검사를 마친 요청만 통신에 연결합니다. newCall은 전송할 호출 객체만 만들며 스스로 전송하거나 재조회하지 않습니다. 요청 번호와 재조회 시점은 guide에서 관리합니다. [3.3.1.2](https://team-workspace-phi.vercel.app/issues/TEAM-825)에서 화면 보호와 #12·#16 충돌, #14 강조선을 통합합니다.
