package com.snaptext

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatToolsTest {
    private val receipt = """
        스냅마트 강남점
        2026-12-24 19:30
        아메리카노 2 9,000
        치즈케이크 1 6,500
        합계 15,500
        카드 15,500
    """.trimIndent()

    private val card = "(주)스냅\n김민수 팀장\n010-1234-5678\nminsu@snap.co.kr\n서울 강남구 테헤란로 123"

    private fun facts(vararg f: Fact) = ChatIntent.Facts(f.toSet())

    @Test
    fun alwaysShowsFourChipsThatFitTheDocument() {
        assertEquals(DocKind.RECEIPT, ChatTools.kindOf(receipt))
        assertEquals(DocKind.CARD, ChatTools.kindOf(card))
        assertEquals(DocKind.GENERAL, ChatTools.kindOf("내일 회의는 세 시에 시작합니다."))
        DocKind.entries.forEach { assertEquals(4, ChatTools.chipsFor(it).size) }
        assertTrue(ChatChip.TOTAL in ChatTools.chipsFor(DocKind.RECEIPT))
        assertTrue(ChatChip.CONTACT in ChatTools.chipsFor(DocKind.CARD))
    }

    @Test
    fun answersTheQuestionsInTheDesignOnThePhone() {
        assertEquals(ChatIntent.Summary, ChatTools.parse("세 줄로 요약해줘"))
        assertEquals(ChatIntent.Summary, ChatTools.parse("핵심 문장"))
        assertEquals(facts(Fact.DATE, Fact.AMOUNT), ChatTools.parse("날짜와 금액만 모아줘"))
        assertEquals(facts(Fact.PHONE, Fact.ADDRESS), ChatTools.parse("전화번호와 주소만 뽑아줘"))
        assertEquals(facts(Fact.EMAIL), ChatTools.parse("메일 주소 알려줘"))
        assertEquals(ChatIntent.Table, ChatTools.parse("표로 정리해줘"))
        assertEquals(ChatIntent.Translate("ja"), ChatTools.parse("일본어로 번역해줘"))
        assertEquals(ChatIntent.Translate(null), ChatTools.parse("번역해줘"))
        assertEquals(ChatIntent.TidyLines, ChatTools.parse("줄바꿈 정리해줘"))
        assertEquals(ChatIntent.Total, ChatTools.parse("합계 얼마야?"))
        assertEquals(ChatIntent.Contact, ChatTools.parse("연락처에 저장해줘"))
    }

    @Test
    fun admitsWhatItCannotAnswer() {
        listOf(
            "이 계약에서 조심할 점이 뭐야?",
            "환불 금액 조건을 설명해줘",
            "영어로 요약해줘",
            "회의 내용 중 내가 할 일만 요약해줘",
            "제일 비싼 게 뭐야?",
            "오탈자 고쳐줘",
        ).forEach { assertEquals(it, ChatIntent.Unknown, ChatTools.parse(it)) }
    }

    @Test
    fun answersHowToQuestions() {
        assertTrue((ChatTools.parse("PDF로 어떻게 저장해요?") as ChatIntent.Help).answer.contains("파일로 저장"))
        assertTrue((ChatTools.parse("PDF 글자는 어떻게 뽑아요?") as ChatIntent.Help).answer.contains("PDF · 파일"))
        assertTrue((ChatTools.parse("이 문장을 파일로 저장하는 방법은?") as ChatIntent.Help).answer.contains("폴더"))
        assertTrue((ChatTools.parse("기록은 어디서 봐요?") as ChatIntent.Help).answer.contains("오른쪽 아래"))
        assertTrue(ChatTools.parse("뭐 할 수 있어?") is ChatIntent.Help)
        assertNull(ChatHelp.answer("전화번호가 어떻게 되나요?"))
        assertNull(ChatHelp.answer("표로 정리해줘"))
    }

    @Test
    fun collectsFactsOnce() {
        val text = "접수 2026.12.24 / 마감 12월 31일\n참가비 30,000원, 식비 10,000원\n문의 02-123-4567, 02-123-4567"
        val f = ChatTools.facts(text, setOf(Fact.DATE, Fact.AMOUNT, Fact.PHONE))
        assertEquals(listOf("2026년 12월 24일", "12월 31일"), f[Fact.DATE])
        assertEquals(listOf("참가비 30,000원", "식비 10,000원"), f[Fact.AMOUNT])
        assertEquals(listOf("02-123-4567"), f[Fact.PHONE])
        assertNull(ChatTools.factsText("안녕하세요", setOf(Fact.DATE)))
        assertEquals("날짜\n- 12월 31일\n\n전화번호\n찾지 못했어요.", ChatTools.factsText("12월 31일", setOf(Fact.DATE, Fact.PHONE)))
    }

    @Test
    fun comparesThePrintedTotalWithTheItems() {
        assertTrue(ChatTools.totalText(receipt)!!.contains("더한 값과 같아요"))
        assertTrue(ChatTools.totalText(receipt.replace("6,500", "5,500"))!!.contains("14,500원"))
        assertNull(ChatTools.totalText("금액 없음"))
    }

    @Test
    fun usesThePhotoLayoutForTablesAndFallsBackToAmounts() {
        assertEquals("품명\t가격\n사과\t1,000", ChatTools.table("품명\t가격\n사과\t1,000", ""))
        assertEquals("항목\t금액\n사과\t1,000원\n배\t2,000원", ChatTools.table("사과 1,000\n배 2,000", "사과 1,000\n배 2,000"))
        assertNull(ChatTools.table("그냥 글", "그냥 글"))
    }

    @Test
    fun picksKeySentencesInOriginalOrder() {
        val text = "신제품 출시 회의를 진행했습니다. 점심은 맛있었습니다. 신제품 출시 일정은 3월로 정했습니다. " +
            "날씨가 흐렸습니다. 출시 전 신제품 시험을 두 번 합니다."
        assertEquals(
            listOf("신제품 출시 회의를 진행했습니다.", "신제품 출시 일정은 3월로 정했습니다.", "출시 전 신제품 시험을 두 번 합니다."),
            ChatTools.keySentences(text),
        )
        assertTrue(ChatTools.keySentences("").isEmpty())
    }

    @Test
    fun joinsOnlyLinesCutMidSentence() {
        val text = "공지 사항\n\n\n이번 주 금요일에 진행하는 정기 점검으로 인해\n서비스 이용이 잠시 중단될 수 있습니다.\n- 점검 시간  02:00\n- 대상 전체"
        assertEquals(
            "공지 사항\n\n이번 주 금요일에 진행하는 정기 점검으로 인해 서비스 이용이 잠시 중단될 수 있습니다.\n- 점검 시간 02:00\n- 대상 전체",
            ChatTools.tidyLines(text),
        )
        assertEquals(receipt, ChatTools.tidyLines(receipt))
    }

    @Test
    fun diffRebuildsBothSides() {
        val before = "오늘 회의는\n세시에 시작 합니다"
        val after = "오늘 회의는 세 시에 시작합니다"
        val parts = ChatTools.diff(before, after)
        assertEquals(before, parts.filter { it.op != DiffPart.Op.ADDED }.joinToString("") { it.text })
        assertEquals(after, parts.filter { it.op != DiffPart.Op.REMOVED }.joinToString("") { it.text })
        assertEquals(listOf(DiffPart("같은 글", DiffPart.Op.SAME)), ChatTools.diff("같은 글", "같은 글"))
    }

    @Test
    fun helpKnowsTheCollectingFeatures() {
        mapOf(
            "서명은 어떻게 저장해요?" to "서명 이미지",
            "칠판 정리는 어디서 해요?" to "칠판 정리",
            "가계부는 어디에 있어요?" to "가계부에 적기",
            "퀴즈는 어떻게 만들어요?" to "퀴즈 카드",
            "책 문장은 어떻게 모아요?" to "책 문장 모으기",
        ).forEach { (question, answer) ->
            assertTrue(question, (ChatTools.parse(question) as ChatIntent.Help).answer.contains(answer))
        }
    }
}
