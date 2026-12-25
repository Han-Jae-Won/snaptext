package com.snaptext

import java.time.LocalDate

/** The face 또박이 makes while telling a tip. */
enum class Face { SMILE, WINK, SCARED, SLEEPY }

private const val ALL_TOOLS = "결과 화면 ··· → 모든 기능"
private const val CAMERA_TOOLS = "카메라 위쪽 도구 버튼"

/**
 * What 또박이, the talking sheet of paper, says on a day: one feature each, in this order.
 * The names of ··· tools come from [Tool], so renaming one there is enough. The entry names are stored
 * on the phone (the last tip told); texts and order can change freely.
 */
enum class DailyTip(val title: String, val line: String, val where: String, val face: Face = Face.SMILE, val tool: Tool? = null) {
    RECEIPT(Tool.RECEIPT, "영수증에서 금액과 날짜를 찾아 채워 드려요. 왜 샀는지는 안 물어볼게요.", Face.WINK),
    STILL("자동 촬영", "글자에 대고 1초쯤 가만히 계시면 제가 알아서 찍어요. 숨은 쉬셔도 돼요.", "설정 → 카메라 · 텍스트"),
    QUIZ(Tool.QUIZ, "읽은 글에 구멍을 뚫어서 빈칸 문제로 만들어요. 종이인 저한테는 좀 무서운 기능이에요.", Face.SCARED),
    FIND("글자 찾기", "책장이나 메뉴판을 비추면 찾는 낱말만 밝게 보여요. 줄무늬 옷 입은 친구는 못 찾아요. 글자만 돼요.", CAMERA_TOOLS),
    REDACT(Tool.REDACT, "주민번호나 카드번호를 찾아 까맣게 칠해요. 저도 가끔 놓치니까, 보내기 전에 한 번만 봐 주세요."),
    TABLE(Tool.TABLE, "엑셀에 붙이면 칸이 알아서 나뉘어요. 한 칸씩 옮겨 적던 손가락에게 휴가를 주세요.", Face.WINK),
    BATCH("연속 촬영", "여러 장을 찍으면 글 하나로 합쳐 드려요. 스테이플러는 넣어 두세요. 저 그거 아파요.", "촬영 버튼 위 → 연속", Face.SCARED),
    COUPON(Tool.COUPON, "쿠폰은 늘 서랍 속에서 조용히 만료되죠. 마지막 날이 오기 전에 제가 호들갑을 떨어 드릴게요."),
    TRANSLATE(Tool.TRANSLATE, "저 한국어, 영어, 일본어, 중국어 해요. 이력서에 쓸 데가 없어서 여기서 써요.", Face.WINK),
    PRIVATE("민감 문서", "켜 두면 찍은 사진과 글이 기록에 남지 않아요. 건망증이 아니라 의리예요.", CAMERA_TOOLS, Face.WINK),
    AMOUNTS(Tool.AMOUNTS, "영수증 금액을 더해서 사람 수로 나눠 드려요. \"오늘은 내가 살게\" 하신 날엔 못 본 척할게요."),
    WORDS("내 단어장", "제가 이름을 자꾸 틀리게 읽으면 한 번만 고쳐 주세요. 기억해 뒀다가 다음엔 제대로 부를게요.", "글을 고친 뒤 → 기억하기"),
    COMPARE(Tool.COMPARE, "\"거의 그대로예요\"라는 새 계약서, 정말일까요? 두 장을 주시면 틀린 글자 찾기 해 드릴게요."),
    SPEAK(Tool.SPEAK, "글을 소리 내어 읽어 드려요. 눈은 퇴근하고 귀만 야근하면 돼요.", Face.SLEEPY),
    QUOTES(Tool.QUOTES, "마음에 든 문장을 책 제목과 함께 모아요. 책은 반납해도 문장은 반납 안 해도 돼요."),
    PC("PC로 보내기", "읽은 글을 컴퓨터로 넘겨요. 메신저로 나에게 보내던 시절, 우리 비밀로 해요.", "결과 화면 → PC로", Face.WINK),
    BOARD(Tool.BOARD, "회의는 끝났는데 칠판은 남았죠. 누가 지우기 전에 찍으면 메모로 정리해 드려요."),
    PHOTO_TRANSLATION(Tool.PHOTO_TRANSLATION, "외국어 메뉴판의 글자 자리에 번역을 겹쳐 드려요. 이제 그림만 보고 시키지 마세요."),
    VOLUME("볼륨 버튼으로 찍기", "볼륨 버튼을 눌러도 찍혀요. 소리는 안 커지고 글자만 쌓여요.", "카메라 화면에서 볼륨 버튼"),
    TAGS(Tool.TAGS, "긴 글에서 #만 쏙쏙 골라 와요. 김밥에서 햄만 빼 먹는 기분이에요.", Face.WINK),
    SIGNATURE(Tool.SIGNATURE, "흰 종이에 쓴 서명을 배경 없는 그림으로 오려 드려요. 연습장에 하던 연예인 사인, 드디어 데뷔해요."),
    SCREEN("화면 글자 읽기", "복사가 안 되는 화면 글도 제가 읽어 와요. 꾹꾹 눌러도 소용없던 그 글, 맞아요.", "알림창 빠른 설정 → 편집해서 추가"),
    HANDWRITING(Tool.HANDWRITING, "또박또박 쓴 손글씨라면 읽어 볼게요. 급하게 쓴 메모는 쓰신 분도 못 읽으시잖아요.", Face.SCARED),
    CHAT("챗봇", "합계나 날짜를 물어보면 글에서 찾아 드려요. AI는 아니라서 연애 상담은 어려워요.", "결과 화면 → 말풍선 버튼"),
    FILE(Tool.FILE, "PDF로 저장하면 사진 속 글자도 검색돼요. '최종_진짜최종.pdf'도 내용으로 찾을 수 있어요."),
    QR("QR 코드", "찍지 말고 비추기만 하세요. 링크는 열기 전에 주소부터 보여 드려요. 제가 의심이 좀 많아요.", "카메라로 비추기"),
    NOUNS(Tool.NOUNS, "글에서 이름, 장소, 물건 같은 낱말만 남겨요. 형용사들한테는 제가 잘 말해 둘게요."),
    ;

    constructor(tool: Tool, line: String, face: Face = Face.SMILE) : this(tool.label, line, ALL_TOOLS, face, tool)

    companion object {
        /** Said once, above the very first tip. */
        const val HELLO = "안녕하세요, 글자 읽는 종이 또박이예요. 하루에 딱 하나만 말하고 갈게요."

        fun named(name: String?): DailyTip? = entries.firstOrNull { it.name == name }

        /** The one after [last], going round, and leaving out tools that were already [used] while others remain. */
        fun next(last: DailyTip?, used: Set<Tool>): DailyTip {
            val start = if (last == null) 0 else last.ordinal + 1
            val order = entries.indices.map { entries[(start + it) % entries.size] }
            return order.firstOrNull { it != last && it.tool !in used } ?: order.first()
        }

        /** Whether 또박이 still has something to say [today]. */
        fun due(settings: Settings, today: LocalDate): Boolean = settings.dailyTip && settings.tipDay != today.toString()
    }
}
