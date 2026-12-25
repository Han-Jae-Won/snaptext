package com.snaptext

import java.time.LocalDate

/** The one thing most likely wanted for a photo. */
sealed interface Suggestion {
    data class Receipt(val guess: ReceiptGuess) : Suggestion
    data class CouponUntil(val guess: CouponGuess) : Suggestion
    /** A paper with a number that identifies a person: to be covered before it goes anywhere. */
    data class Personal(val idCard: Boolean) : Suggestion
    data class Card(val contact: SmartAction) : Suggestion
}

/** Tells receipts, coupons, business cards and papers with an ID number from other text. When unsure it says nothing: a wrong big button is worse than none. */
object Suggestions {
    private val paid = Regex("합\\s*계|총\\s*(?:금\\s*)?액|결\\s*제\\s*(?:금\\s*)?액|받을\\s*금\\s*액|승\\s*인\\s*금\\s*액|(?i)\\btotal")
    /** Each is something a receipt says and other papers with a sum mostly do not. */
    private val receiptCues = listOf(
        Regex("영\\s*수\\s*증|매출\\s*전표|(?i)receipt"),
        Regex("(?<!\\d)\\d{3}-\\d{2}-\\d{5}(?!\\d)"),
        Regex("승인\\s*(?:번호|일시|금액)|카드\\s*(?:번호|결제|승인)|신용\\s*카드|일시불|가맹점"),
        Regex("부\\s*가\\s*세|부가\\s*가치세|과세|면세|공급\\s*가"),
        Regex("거스름|받은\\s*(?:돈|금액)|현금\\s*영수|(?i)\\bchange\\b"),
        Regex("단가|수량|(?i)\\bqty\\b"),
        Regex("(?i)\\bPOS\\b|계산원|캐셔|테이블|주문\\s*번호"),
    )
    private val notReceipt = Regex("견\\s*적|계\\s*약\\s*(?:서|금)|급여|고지서|청구서|제안서|메뉴판|세금\\s*계산서")
    private val idCard = Regex("(?m)^\\s*(?:주\\s*민\\s*등\\s*록\\s*증|(?:자\\s*동\\s*차\\s*)?운\\s*전\\s*면\\s*허\\s*증|외\\s*국\\s*인\\s*등\\s*록\\s*증)\\s*(?:\\(.*)?$")
    private val coupon = Regex("쿠\\s*폰|교환권|기프티콘|기프트|상품권|이용권|금액권|관람권|(?i)gift\\s*card|coupon|voucher")
    private val until = Regex("유효\\s*기[간한]|사용\\s*기[간한]|교환\\s*기[간한]|만료|까지|(?i)expir|valid")

    fun of(text: String, today: LocalDate = LocalDate.now()): Suggestion? {
        if (text.isBlank() || text.length > MAX_LENGTH) return null
        return personal(text) ?: receipt(text, today) ?: coupon(text, today) ?: card(text, today)
    }

    private fun personal(text: String): Suggestion? {
        // Articles name these cards too; a card itself is short.
        val card = idCard.containsMatchIn(text) && lines(text) <= CARD_LINES && text.length <= CARD_LENGTH && text.any(Char::isDigit)
        if (!card && PersonalInfo.find(text).none { it.kind == PersonalInfo.Kind.ID }) return null
        return Suggestion.Personal(card)
    }

    private fun receipt(text: String, today: LocalDate): Suggestion? {
        if (notReceipt.containsMatchIn(text) || !paid.containsMatchIn(text)) return null
        if (receiptCues.count { it.containsMatchIn(text) } < 2) return null
        return Receipts.read(text, today).takeIf { it.amount != null }?.let(Suggestion::Receipt)
    }

    private fun coupon(text: String, today: LocalDate): Suggestion? {
        if (!coupon.containsMatchIn(text) || !until.containsMatchIn(text) || lines(text) > COUPON_LINES) return null
        // Nothing to be reminded of once it is over.
        return Coupons.read(text, today).takeIf { it.until != null && it.until >= today }?.let(Suggestion::CouponUntil)
    }

    private fun card(text: String, today: LocalDate): Suggestion? {
        // A poster or a letter can name a company and a phone number as well; a card is short.
        if (lines(text) > CARD_LINES || text.length > CARD_LENGTH) return null
        val contact = SmartActions.extract(text, today = today).firstOrNull { it.type == SmartActionType.CONTACT } ?: return null
        return Suggestion.Card(contact).takeIf { "name" in contact.extras || "email" in contact.extras }
    }

    private fun lines(text: String) = text.lines().count(String::isNotBlank)

    private const val MAX_LENGTH = 4_000
    private const val COUPON_LINES = 40
    private const val CARD_LINES = 14
    private const val CARD_LENGTH = 400
}
