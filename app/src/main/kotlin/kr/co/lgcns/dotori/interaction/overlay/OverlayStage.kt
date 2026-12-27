package kr.co.lgcns.dotori.interaction.overlay

import kr.co.lgcns.dotori.ui.tori.ToriPose

/** 토리 버튼이 다른 창과 주고받는 것. 좌표는 화면 기준 px다. */
internal interface ToriOnStage {
    /** 지금 보이는 자리. 숨었으면 null. */
    val box: Box?

    /** 사용자가 끌고 있는 동안 true. */
    val dragging: Boolean

    /** 강조와 말풍선이 [areas]를 차지하면 토리가 있을 자리. 둘 곳이 없어 숨으면 null. */
    fun boxWith(areas: List<Box>): Box?

    /** 토리의 자세. */
    var pose: ToriPose

    /** 토리 옆에 말 한마디를 띄운다. null이면 지운다. 띄웠으면 true. */
    fun say(text: String?, pose: ToriPose = ToriPose.Calm): Boolean

    /** 카드가 떠 있는 동안 버튼은 숨는다. 카드 위에 앉은 토리가 따로 있어, 화면에 토리는 늘 하나다. */
    fun hideForCard(open: Boolean)
}

/** 카드가 떴는지([cardsChanged]의 open)를 알아야 하는 창. 강조가 쓴다. */
internal fun interface CardWatcher {
    fun cardsChanged(open: Boolean)
}

/**
 * 다른 앱 위의 창(강조 · 토리 버튼 · 카드)이 서로를 아는 곳. 창은 저마다 따로 만들어지지만 한 화면에 함께 보인다.
 * 말풍선은 토리의 자리를 알아야 하고, 카드가 뜨면 토리 버튼이 숨어야 한다. 메인 스레드에서만 쓴다.
 */
internal object OverlayStage {
    private val cards = mutableSetOf<Any>()
    private val watchers = mutableSetOf<CardWatcher>()

    /** 카드가 하나라도 떠 있는가. */
    val cardOpen: Boolean get() = cards.isNotEmpty()

    /** 떠 있는 토리 버튼. 없으면 null. */
    var tori: ToriOnStage? = null
        private set

    /** 토리가 움직였을 때 다시 그릴 강조 화면. 토리는 딤보다 밝아야 해서 강조 화면이 딤 위에 한 번 더 그린다. */
    var onToriMoved: (() -> Unit)? = null

    /** 떠 있는 배너의 자리(실제로 그린 높이). 말풍선이 배너 뒤로 들어가지 않게 한다. */
    var banner: Box? = null

    /**
     * 카드가 떠 있는 동안의 강조. 강조 창을 카드 위에 띄우면 그 딤이 카드를 덮는다. 그래서 창은 내리고 카드 뒤의 딤([CardDim])이 대신 그린다.
     * 누를 곳이 없거나 강조가 없으면 null.
     */
    var behindCard: HighlightScene? = null
        set(value) {
            field = value
            onBehindCard?.invoke()
        }

    /** [behindCard]가 바뀌었을 때 다시 그릴 딤. */
    var onBehindCard: (() -> Unit)? = null

    fun watch(watcher: CardWatcher) {
        watchers += watcher
    }

    fun unwatch(watcher: CardWatcher) {
        watchers -= watcher
    }

    fun enter(tori: ToriOnStage) {
        this.tori = tori
        tori.hideForCard(cardOpen)
    }

    fun leave(tori: ToriOnStage) {
        if (this.tori === tori) this.tori = null
    }

    fun toriMoved() {
        onToriMoved?.invoke()
    }

    /** [card] 창이 떴다. 같은 창이 카드를 바꿔 띄워도 한 번으로 센다. */
    fun cardShown(card: Any) {
        cards += card
        tori?.hideForCard(true)
        watchers.toList().forEach { it.cardsChanged(true) }
    }

    fun cardGone(card: Any) {
        if (!cards.remove(card)) return
        tori?.hideForCard(cardOpen)
        if (cardOpen) return
        behindCard = null
        watchers.toList().forEach { it.cardsChanged(false) }
    }
}
