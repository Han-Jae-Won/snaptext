package com.snaptext.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.snaptext.HandwritingModel
import com.snaptext.PdfPages
import com.snaptext.ui.theme.AppCard
import com.snaptext.ui.theme.ScreenSurface
import com.snaptext.ui.theme.ScreenTitle
import com.snaptext.ui.theme.Space

private class HelpTopic(val title: String, val lines: List<String>)

private val topics = listOf(
    HelpTopic(
        "찍기",
        listOf(
            "글자에 카메라를 대고 아래 청록색 동그라미를 누르면 돼요.",
            "볼륨 버튼으로도 찍혀요.",
            "화면을 톡 누르면 초점이 맞고, 두 손가락으로 벌리면 커져요.",
        ),
    ),
    HelpTopic(
        "종이 반듯하게 펴기",
        listOf(
            "비스듬히 찍어도 종이를 찾아 배경을 잘라내고 반듯하게 펴서 읽어요. 카메라에 보이는 흰 선이 찾은 종이예요.",
            "종이가 바닥보다 밝고 네 귀퉁이가 다 보여야 잘 찾아요. 못 찾으면 사진 그대로 읽어요.",
            "잘못 잘렸으면 결과 화면의 ··· 메뉴에서 \"자르기 전 사진으로 읽기\"를 누르세요.",
            "설정의 \"문서 반듯하게 펴기\"에서 끌 수 있어요.",
        ),
    ),
    HelpTopic(
        "찍은 다음에 할 일 고르기",
        listOf(
            "촬영 버튼 위 글자를 누르거나 옆으로 밀어서 골라요.",
            "결과 보기: 읽은 글을 보고 고친 다음 복사하거나 보내요.",
            "바로 복사: 찍자마자 복사돼요. 다른 앱에 붙여 넣기만 하면 돼요.",
            "앱으로: 설정에서 고른 앱(카카오톡 등)으로 바로 보내요.",
            "사진 공유: 글자는 읽지 않고 사진만 보내요.",
            "연속: 여러 장을 찍고 \"합쳐서 보기\"로 한 번에 모아요.",
        ),
    ),
    HelpTopic(
        "손글씨 읽기",
        listOf(
            "또박또박 쓴 한글 손글씨를 읽어요. 흘려 쓴 글씨는 틀리거나 못 읽을 수 있어요.",
            "처음 한 번은 손글씨 인식 파일(${HandwritingModel.sizeLabel})을 받아야 해요. 결과 화면에 안내가 나오거나, 설정의 \"손글씨 인식\"에서 받으면 돼요. 그다음부터는 인터넷이 없어도 돼요.",
            "카메라의 자동 · 인쇄 · 손글씨에서 골라요. 자동은 먼저 인쇄 글자로 읽고, 잘 안 읽히면 손글씨로 한 번 더 읽어서 더 나은 쪽을 보여 줘요.",
            "손글씨로 읽은 결과에는 \"손글씨로 읽음\"이 표시돼요. 잘못 골랐으면 \"인쇄로 다시 읽기\"를, 반대로는 ··· 메뉴의 \"손글씨로 다시 읽기\"를 누르세요.",
            "받은 파일은 설정에서 지울 수 있어요.",
            "손글씨 인식은 PaddleOCR PP-OCRv5를 바탕으로, 한국지능정보사회진흥원(NIA) AI Hub의 손글씨 데이터로 학습한 공개 모델에, 공개 손글씨 글꼴로 만든 글씨를 더 학습시켜 써요.",
        ),
    ),
    HelpTopic(
        "# 태그만 뽑기",
        listOf(
            "카메라 위쪽의 \"# 태그만\"을 눌러 하얗게 켜고 찍으면 #사과 같은 태그만 나와요. 다시 누르면 꺼져요.",
            "바로 복사, 앱으로, 연속 촬영에서도 태그만 나가요.",
            "이미 찍은 글은 결과 화면의 ··· 메뉴에서 \"# 태그만 뽑기\"를 누르면 돼요.",
            "최근 기록에는 전체 글이 그대로 남아요.",
        ),
    ),
    HelpTopic(
        "결과 화면",
        listOf(
            "사진 위에 표시된 줄을 누르면 그 줄을 빼거나 다시 넣어요. 작아서 누르기 어려우면 사진 오른쪽 아래 버튼으로 크게 봐요.",
            "일부만 필요하면 \"부분 선택\"을 누르세요. 네모 틀이 나오면 모서리나 테두리를 끌어 크기를, 가운데를 끌어 위치를 맞춰요. 틀 안의 글만 남아요.",
            "아래 글은 직접 고칠 수 있어요.",
            "\"문단 합치기\"를 누르면 줄바꿈을 그대로 둘지, 문장을 이어 붙일지 바뀌어요.",
        ),
    ),
    HelpTopic(
        "챗봇",
        listOf(
            "결과 화면 아래 말풍선 버튼을 누르면 읽은 글을 두고 물어볼 수 있어요. 아래로 쓸어내리면 닫혀요.",
            "핵심 문장 뽑기, 표로 정리, 합계 확인, 날짜·금액·전화번호·주소 뽑기, 번역, 줄바꿈 정리를 모두 폰 안에서 해요.",
            "\"PDF로 어떻게 저장해요?\"처럼 앱 사용법을 물어봐도 돼요.",
            "AI가 아니라서 자유로운 질문에는 답하지 못해요.",
            "대화는 폰에만 저장돼요. 휴지통 버튼을 누르거나 최근 기록에서 그 사진을 지우면 함께 지워져요.",
        ),
    ),
    HelpTopic(
        "··· 메뉴",
        listOf(
            "결과 화면 오른쪽의 ··· 를 누르면 더 많은 기능이 나와요.",
            "번역: 한국어, 영어, 일본어, 중국어로 바꿔요. 처음 한 번만 인터넷이 필요해요.",
            "소리로 읽기: 폰이 글을 읽어줘요. 한 번 더 누르면 멈춰요.",
            "금액 계산: 영수증 금액을 더하고, 사람 수로 나눠줘요.",
            "명사만 뽑기: 글에서 이름, 장소, 물건 같은 낱말만 골라 줘요. 필요 없는 건 눌러서 빼요.",
            "표로 복사: 엑셀이나 구글 시트에 붙이면 칸이 나뉘어 들어가요.",
            "파일로 저장: 텍스트 파일이나 PDF로 만들어, 고른 폴더에 저장해요. PDF 속 사진에서도 글자를 검색하고 복사할 수 있어요.",
            "그 밖에 영문으로 다시 읽기가 있어요.",
        ),
    ),
    HelpTopic(
        "활용하기",
        listOf(
            "결과 화면의 ··· 메뉴 맨 아래 \"활용하기\"에 다섯 가지가 있어요.",
            "서명 이미지: 흰 종이에 쓴 서명을 찍으면 배경이 투명한 그림으로 만들어요. 네모 틀을 서명에 맞추면 돼요.",
            "칠판 정리: 칠판이나 화이트보드의 글을 메모로 정리해요. 손글씨 인식 파일을 받아 두면 판서를 더 잘 읽어요.",
            "책 문장 모으기: 마음에 드는 문장을 골라 날짜, 책 제목과 함께 모아요.",
            "가계부에 적기: 영수증의 금액과 날짜를 찾아 채워 줘요. 틀릴 수 있으니 저장하기 전에 확인하세요.",
            "퀴즈 카드: 글을 빈칸 문제로 바꿔요. 빈칸이 마음에 안 들면 눌러서 다른 낱말로 바꿔요.",
            "모은 문장, 월별 합계, 퀴즈는 최근 기록 오른쪽 위 \"모음\"에서 봐요. 폰 안에만 저장되고, 앱을 지우면 함께 지워져요.",
        ),
    ),
    HelpTopic(
        "바로가기 버튼",
        listOf(
            "글 속에서 찾은 것들이 글 아래에 버튼으로 떠요.",
            "전화번호는 전화, 링크는 열기, 계좌번호는 복사.",
            "명함은 연락처 저장, 날짜는 일정 추가, 주소는 지도.",
            "연락처와 일정은 내용이 채워진 화면이 먼저 열려요. 틀린 곳을 고치고 저장하면 돼요.",
            "송장번호는 택배 조회, 와이파이 비밀번호는 바로 연결.",
        ),
    ),
    HelpTopic(
        "QR 코드",
        listOf(
            "카메라에 QR 코드를 비추면 위쪽에 버튼이 생겨요. 누르면 열리거나 와이파이에 연결돼요.",
            "설정의 \"실시간 글자 감지\"가 켜져 있어야 해요.",
        ),
    ),
    HelpTopic(
        "자동 촬영",
        listOf(
            "설정에서 \"자동 촬영\"을 켜면 버튼을 안 눌러도 돼요.",
            "글자가 보이게 대고 1초쯤 가만히 있으면 알아서 찍어요.",
        ),
    ),
    HelpTopic(
        "폰 화면 글자 읽기",
        listOf(
            "카톡 사진이나 복사가 안 되는 화면의 글도 가져올 수 있어요.",
            "처음 한 번: 알림창을 두 번 내리고 연필(편집)을 눌러 \"화면 글자 읽기\"를 끌어다 놓아요.",
            "그다음부터는 그 버튼만 누르면 지금 화면의 글이 복사돼요.",
            "\"화면 캡처를 허용할까요?\"가 나오면 \"전체 화면\"을 골라 주세요.",
        ),
    ),
    HelpTopic(
        "컴퓨터로 보내기",
        listOf(
            "결과 화면의 \"PC로\" 버튼을 누르면 돼요. 보내는 방법은 설정의 \"PC로 보내기\"에서 골라요.",
            "PC 브라우저로: 폰과 PC가 같은 Wi-Fi면 가장 빨라요. 설정에서 \"PC 브라우저로 받기\"를 켜고, 나오는 주소를 PC 브라우저에 입력한 다음 8자리 코드를 넣어요. 그 페이지를 열어 두면 \"PC로\"를 누를 때마다 글이 나타나요. 다른 PC는 보낸 뒤 잠깐 뜨는 \"다른 PC 연결\"을 누르면 주소와 코드가 나와요. 10분 동안 안 쓰면 저절로 꺼져요.",
            "나에게 메일로: 설정에 내 메일을 한 번 넣어 두면, 받는 사람이 채워진 메일이 열려요.",
            "텍스트 파일로: 글을 파일로 만들어 Quick Share 등으로 보내요. 긴 글에 좋아요.",
            "\"보낸 뒤 카메라로 돌아가기\"를 켜면 보내자마자 다음 장을 찍을 수 있어요.",
        ),
    ),
    HelpTopic(
        "윈도우 PC에 바로 붙여넣기",
        listOf(
            "갤럭시와 윈도우를 연결해 두면 폰에서 복사한 글을 PC에서 Ctrl+V로 바로 붙일 수 있어요.",
            "폰: 설정 → 연결된 기기 → Windows와 연결을 켜고 안내대로 PC와 연결해요.",
            "PC: \"휴대폰과 연결\" 앱 → 설정 → 기능에서 \"디바이스 간 복사 및 붙여넣기\"를 켜요.",
            "그다음 스냅텍스트를 \"바로 복사\" 모드로 두면, 찍자마자 PC에서 붙여 넣을 수 있어요.",
        ),
    ),
    HelpTopic(
        "사진과 PDF 불러오기",
        listOf(
            "왼쪽 아래 사진 버튼을 누르고 \"갤러리 사진\"이나 \"PDF · 파일\"을 골라요.",
            "다른 앱에서 사진이나 PDF를 공유할 때 \"스냅텍스트\"를 고르면 바로 읽어요.",
            "PDF는 모든 쪽을 읽어 한 번에 모아 줘요. 긴 PDF는 앞 ${PdfPages.MAX_PAGES}쪽까지 읽어요.",
            "안드로이드 15부터는 PDF에 든 글자와 견주어, 잘못 읽은 글자를 바로잡아요.",
            "비밀번호가 걸린 PDF는 읽을 수 없어요.",
        ),
    ),
    HelpTopic(
        "최근 기록",
        listOf(
            "카메라 오른쪽 위 시계 버튼이에요. 찍은 사진과 글이 함께 저장돼요.",
            "핀을 누르면 위에 고정되고, 길게 누르면 여러 개를 골라 한 번에 복사하거나 지울 수 있어요.",
        ),
    ),
    HelpTopic(
        "잘 안 읽힐 때",
        listOf(
            "밝은 곳에서, 조금 더 가까이, 흔들리지 않게 찍어 보세요.",
            "사진이 흔들렸으면 결과 위에 알려 드려요. 자동 촬영 중이면 알아서 한 번 더 찍어요.",
            "작은 글씨, 어두운 사진, 모니터를 찍은 사진은 앱이 알아서 한두 번 더 읽어 보고 더 잘 나온 결과를 보여 줘요.",
            "어두우면 촬영 버튼 오른쪽 번개 버튼으로 플래시나 손전등을 켜요.",
            "영어와 숫자만 있으면 ··· 메뉴의 \"영문으로 다시 읽기\"가 더 정확해요.",
        ),
    ),
    HelpTopic(
        "내 정보는 안전한가요?",
        listOf(
            "글자 읽기는 인터넷 없이 폰 안에서만 해요. 손글씨도 인식 파일만 받고, 사진과 PDF는 폰 밖으로 나가지 않아요.",
            "번역도 처음에 언어 데이터만 받고, 글은 폰 밖으로 나가지 않아요.",
            "PC 브라우저로 받기는 같은 Wi-Fi 안에서만 오가고, 코드를 아는 PC만 볼 수 있어요. 코드를 여러 번 틀리면 잠시 잠기고, 설정에서 \"새 코드\"로 바꿀 수 있어요. 암호화되지 않은 연결이라 카페 같은 공용 Wi-Fi에서는 메일이나 파일로 보내는 편이 안전해요.",
        ),
    ),
)

/** Plain-language help: one short card per feature. */
@Composable
fun HelpScreen(onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    ScreenSurface {
        ScreenTitle("도움말", onBack = onClose)
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = Space.edge, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(Space.item),
        ) {
            topics.forEach { topic ->
                AppCard {
                    Column(Modifier.padding(Space.card), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(topic.title, style = MaterialTheme.typography.titleMedium)
                        topic.lines.forEach { line -> Text(line, style = MaterialTheme.typography.bodyMedium) }
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
