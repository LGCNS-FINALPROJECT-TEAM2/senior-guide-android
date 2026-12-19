package kr.co.lgcns.dotori.interaction.overlay

/**
 * 오버레이 버튼이 안내 상태 관리(M01·M02)로 보내는 이벤트.
 *
 * 버튼은 눌린 사실만 알리고, 무엇을 할지는 받는 쪽이 현재 상태를 보고 정한다.
 * 예: [ToriTapped]를 대기 중에 받으면 호출(202), 안내 중에 받으면 306 메뉴를 연다.
 * 이름은 12/19 수경과 맞춘 제안이다. 306 메뉴 구성은 화면 명세 확정본(12/17)을 따른다.
 */
sealed interface OverlayEvent {
    /** 201 토리 버튼을 눌렀다. */
    data object ToriTapped : OverlayEvent

    /** 306 「다시 듣기」 */
    data object MenuReplay : OverlayEvent

    /** 306 「수정하기」 → 204 「무엇을 바꿀까요?」 */
    data object MenuEdit : OverlayEvent

    /** 306 「모르겠어요」 → 307 */
    data object MenuDontKnow : OverlayEvent

    /** 306 「끝내기」 → 503 */
    data object MenuEnd : OverlayEvent

    /** 306 닫기 */
    data object MenuClose : OverlayEvent
}
