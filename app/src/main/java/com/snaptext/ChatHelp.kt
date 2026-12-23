package com.snaptext

/** "How do I …?" answers for the chat. Keep them in step with ui/HelpScreen.kt when a feature changes. */
object ChatHelp {
    private const val ABILITIES = "핵심 문장 뽑기, 표로 정리, 날짜·금액·전화번호·주소 뽑기, 합계 확인, 번역, 줄바꿈 정리를 할 수 있어요."
    /** For questions that would need a language model. */
    const val CANNOT = "그 질문에는 답할 수 없어요. $ABILITIES"

    private class Entry(val words: Regex, val answer: String)

    // A question about using the app, rather than about the text in the photo.
    private val howCue = Regex("어떻게|어디서|어디에|어디\\s*있|방법|하는\\s*법|쓰는\\s*법|사용법|도움말|할\\s*수\\s*있|되나요|돼요\\?|되요\\?|가능해|가능한가")
    private val general = Regex("^(?:도움말|사용법|뭐\\s*할\\s*수\\s*있\\S*|무엇을?\\s*할\\s*수\\s*있\\S*|뭘\\s*할\\s*수\\s*있\\S*)[?!.\\s]*(?:알려\\s*줘|알려\\s*주세요)?[?!.]*$")

    // The first match wins, so narrower topics come first.
    private val entries = listOf(
        Entry(Regex("(?i)pdf(?!로).{0,16}(?:열|읽|뽑|불러|가져|추출)"), "카메라 화면 왼쪽 아래 사진 버튼을 누르고 \"PDF · 파일\"을 고르세요. 다른 앱에서 PDF를 스냅텍스트로 공유해도 돼요."),
        Entry(Regex("(?i)pdf|txt|텍스트\\s*파일|파일로|폴더"), "결과 화면의 ··· 메뉴에서 \"파일로 저장\"을 누르고 텍스트 파일이나 PDF를 고르세요. 저장할 폴더는 그다음에 골라요. PDF 속 사진에서도 글자를 검색할 수 있어요."),
        Entry(Regex("반듯|기울|비스듬|배경|잘렸|잘린|잘려|자르기"), "종이를 찾으면 알아서 잘라 반듯하게 펴요. 잘못 잘렸으면 결과 화면의 ··· 메뉴에서 \"자르기 전 사진으로 읽기\"를 누르고, 설정의 \"문서 반듯하게 펴기\"에서 끌 수 있어요."),
        Entry(Regex("손\\s*글씨|필기"), "카메라의 자동 · 인쇄 · 손글씨에서 \"손글씨\"를 고르고 찍거나, 결과 화면의 ··· 메뉴에서 \"손글씨로 다시 읽기\"를 누르세요. 처음 한 번은 인식 파일을 받아야 하고, 또박또박 쓴 글씨에 맞춰져 있어요."),
        Entry(Regex("기록|예전에\\s*찍|지난\\s*사진"), "카메라 화면 오른쪽 위 시계 버튼이 최근 기록이에요. 찍은 사진과 글이 함께 저장돼 있어요."),
        Entry(Regex("(?i)요약|api\\s*키|제미나이|gemini"), "글을 구글로 보내던 AI 요약은 뺐어요. 대신 아래 \"핵심 문장\"을 누르면 폰 안에서 중요한 문장을 골라 줘요."),
        Entry(Regex("서버|인터넷|개인\\s*정보|안전"), "글자 읽기와 이 대화는 폰 안에서만 처리해요. 사진과 글을 서버로 보내지 않아요."),
        Entry(Regex("엑셀|표로"), "아래 \"표로 정리\"를 누르거나 \"표로 정리해줘\"라고 적으세요. 복사해서 엑셀이나 구글 시트에 붙이면 칸이 나뉘어요."),
        Entry(Regex("번역"), "아래 \"번역\"을 누르거나 \"일본어로 번역해줘\"처럼 적으세요. 언어마다 처음 한 번만 데이터를 받아요."),
        Entry(Regex("(?i)pc|컴퓨터|노트북"), "결과 화면의 \"PC로\" 버튼을 누르세요. 보내는 방법은 설정의 \"PC로 보내기\"에서 골라요."),
        Entry(Regex("갤러리|앨범|저장된\\s*사진"), "카메라 화면 왼쪽 아래 사진 버튼을 누르고 \"갤러리 사진\"을 고르세요."),
        Entry(Regex("태그"), "카메라 위쪽의 \"# 태그만\"을 켜고 찍거나, 결과 화면의 ··· 메뉴에서 \"# 태그만 뽑기\"를 누르세요."),
        Entry(Regex("명사"), "결과 화면의 ··· 메뉴에서 \"명사만 뽑기\"를 누르세요."),
        Entry(Regex("소리|읽어"), "결과 화면의 ··· 메뉴에서 \"소리로 읽기\"를 누르세요."),
        Entry(Regex("연속|여러\\s*장"), "셔터 위 글자를 옆으로 밀어 \"연속\"을 고르고 찍은 다음 \"합쳐서 보기\"를 누르세요."),
        Entry(Regex("일부|부분"), "결과 화면의 \"부분 선택\"을 누르고 네모 틀을 끌어 맞추세요. 틀 안의 글만 남아요."),
        Entry(Regex("자동\\s*촬영"), "설정에서 \"자동 촬영\"을 켜세요. 글자가 보이게 대고 1초쯤 가만히 있으면 찍혀요."),
        Entry(Regex("플래시|손전등|어두"), "카메라 화면의 촬영 버튼 오른쪽 번개 버튼으로 플래시나 손전등을 켜세요."),
        Entry(Regex("다크|어둡게|테마"), "설정의 \"화면 테마\"에서 골라요."),
        Entry(Regex("대화.{0,6}(?:지우|삭제)"), "대화창 위쪽의 휴지통 버튼을 누르면 이 대화가 지워져요."),
        Entry(Regex("공유"), "결과 화면 아래 \"공유\"를 누르고 앱을 고르세요. 늘 같은 앱이면 설정의 \"찍은 뒤에\"에서 정해 둘 수 있어요."),
        Entry(Regex("복사"), "결과 화면 아래 \"복사\"를 누르세요. 찍자마자 복사하려면 셔터 위에서 \"바로 복사\"를 고르세요."),
        Entry(Regex("(?:글|글자|텍스트|내용|결과)[을를]?\\s*(?:직접\\s*)?(?:고치|고쳐|수정|편집)"), "결과 화면의 글을 누르면 바로 고칠 수 있어요."),
    )

    fun answer(question: String): String? {
        val q = question.trim()
        if (general.matches(q)) {
            return "$ABILITIES \"PDF로 어떻게 저장해요?\"처럼 앱 사용법도 물어보세요."
        }
        if (!howCue.containsMatchIn(q)) return null
        return entries.firstOrNull { it.words.containsMatchIn(q) }?.answer
    }
}
