package com.snaptext.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.snaptext.DailyTip
import com.snaptext.HandwritingModel
import com.snaptext.PdfPages
import com.snaptext.ui.theme.AppCard
import com.snaptext.ui.theme.ChoiceChip
import com.snaptext.ui.theme.PrimaryButton
import com.snaptext.ui.theme.QuietButton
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
            "잘못 잘렸으면 결과 화면의 \"더 하기\"에서 \"사진 펴기 되돌리기\"를 누르세요.",
            "설정의 \"문서 반듯하게 펴기\"에서 끌 수 있어요.",
        ),
    ),
    HelpTopic(
        "찍은 다음에 할 일 고르기",
        listOf(
            "카메라 오른쪽 위 \"더 하기\"의 \"찍은 뒤에\"에서 골라요. 바꿔 두면 촬영 버튼 위에 표시가 나오고, 표시를 누르면 처음으로 돌아가요.",
            "글자 보여 주기: 읽은 글을 보고 고친 다음 복사하거나 보내요. 처음에는 이걸로 되어 있어요.",
            "바로 복사: 찍자마자 복사돼요. 다른 앱에 붙여 넣기만 하면 돼요.",
            "고른 앱으로 바로 보내기: 설정에서 고른 앱(카카오톡 등)으로 바로 보내요.",
            "글자 없이 사진만 공유: 글자는 읽지 않고 사진만 보내요.",
        ),
    ),
    HelpTopic(
        "여러 장 한 번에",
        listOf(
            "촬영 버튼 위 \"여러 장\"을 켜고 차례로 찍은 다음 \"한 번에 보기\"를 누르면 글 하나로 모아 줘요.",
            "\"모은 3장\"을 누르면 잘못 찍은 장을 빼거나 순서를 바꿀 수 있어요. 잘못 뺐으면 바로 뜨는 \"되돌리기\"를 누르세요.",
            "모은 글과 사진은 기록 하나로 남아요.",
        ),
    ),
    HelpTopic(
        "손글씨 읽기",
        listOf(
            "또박또박 쓴 한글 손글씨를 읽어요. 흘려 쓴 글씨는 틀리거나 못 읽을 수 있어요.",
            "처음 한 번은 손글씨 인식 파일(${HandwritingModel.sizeLabel})을 받아야 해요. 결과 화면에 안내가 나오거나, 설정의 \"손글씨 인식\"에서 받으면 돼요. 그다음부터는 인터넷이 없어도 돼요.",
            "보통은 알아서 읽어요. 먼저 인쇄 글자로 읽고, 잘 안 읽히면 손글씨로 한 번 더 읽어서 더 나은 쪽을 보여 줘요. 손글씨만 찍을 때는 촬영 버튼 위 \"손글씨\"를 켜세요.",
            "손글씨로 읽은 결과에는 \"손글씨로 읽음\"이 표시돼요. 잘못 골랐으면 \"인쇄로 다시 읽기\"를, 반대로는 \"더 하기\"의 \"손글씨로 다시 읽기\"를 누르세요.",
            "받은 파일은 설정에서 지울 수 있어요.",
            "손글씨 인식은 PaddleOCR PP-OCRv5를 바탕으로, 한국지능정보사회진흥원(NIA) AI Hub의 손글씨 데이터로 학습한 공개 모델에, 공개 손글씨 글꼴로 만든 글씨를 더 학습시켜 써요.",
        ),
    ),
    HelpTopic(
        "오프라인 한글 엔진 비교",
        listOf(
            "도구 → 읽기 돕기 → 오프라인 한글 엔진 비교, 또는 설정 → 오프라인 한글 엔진 비교에서 열 수 있어요.",
            "구글 ML Kit, PP-OCR 계열, Tesseract4Android 세 가지의 특징과 오프라인 여부를 큰 글자로 쉽게 비교해 줘요.",
            "내 문서 종류에 맞는 엔진을 바로 고르거나, 저장해 둔 사진 한 장으로 이 앱에 들어 있는 엔진을 직접 견줘 볼 수 있어요.",
            "Tesseract4Android는 앱 용량과 속도 때문에 앱에 넣지 않고 비교 안내만 보여 줘요.",
        ),
    ),
    HelpTopic(
        "# 태그만 뽑기",
        listOf(
            "카메라 오른쪽 위 \"더 하기\"에서 \"# 태그만 뽑기\"를 켜고 찍으면 #사과 같은 태그만 나와요. 켜 두면 촬영 버튼 위에 \"# 태그만\"이 보이고, 누르면 꺼져요.",
            "바로 복사, 앱으로 바로 보내기, 여러 장에서도 태그만 나가요.",
            "이미 찍은 글은 결과 화면의 \"더 하기\"에서 \"# 태그만 뽑기\"를 누르면 돼요.",
            "최근 기록에는 전체 글이 그대로 남아요.",
        ),
    ),
    HelpTopic(
        "결과 화면",
        listOf(
            "사진 위에 표시된 줄을 누르면 그 줄을 빼거나 다시 넣어요. 작아서 누르기 어려우면 사진 오른쪽 아래 버튼으로 크게 봐요.",
            "일부만 필요하면 \"일부만 읽기\"를 누르세요. 네모 틀이 나오면 모서리나 테두리를 끌어 크기를, 가운데를 끌어 위치를 맞춰요. 틀 안의 글만 남아요.",
            "글을 누르면 바로 고칠 수 있어요. 고친 글은 저절로 최근 기록에 저장돼요.",
            "글이 바뀌면 5초 동안 \"되돌리기\"가 나와요. 그 뒤에는 \"더 하기\"의 \"처음 읽은 글로 되돌리기\"를 쓰세요.",
            "맨 아래 \"복사\", \"공유\", \"다시 찍기\"는 늘 같은 자리에 있어요. 나머지는 모두 \"더 하기\"에 있어요.",
        ),
    ),
    HelpTopic(
        "챗봇",
        listOf(
            "결과 화면의 \"더 하기\"에서 \"챗봇에 물어보기\"를 누르면 읽은 글을 두고 물어볼 수 있어요. 아래로 쓸어내리면 닫혀요.",
            "핵심 문장 뽑기, 표로 정리, 합계 확인, 날짜·금액·전화번호·주소 뽑기, 번역, 줄바꿈 정리를 모두 폰 안에서 해요.",
            "\"PDF로 어떻게 저장해요?\"처럼 앱 사용법을 물어봐도 돼요.",
            "AI가 아니라서 자유로운 질문에는 답하지 못해요.",
            "대화는 폰에만 저장돼요. 휴지통 버튼을 누르거나 최근 기록에서 그 사진을 지우면 함께 지워져요.",
        ),
    ),
    HelpTopic(
        "더 하기",
        listOf(
            "결과 화면이나 최근 기록에서 \"더 하기\"를 누르면 자주 쓰는 기능이 맨 위에, 그 아래에 전부 나와요. 두 번 넘게 쓴 기능은 저절로 위로 올라와요.",
            "컴퓨터로 보내기: 읽은 글을 컴퓨터로 넘겨요. 아래 \"컴퓨터로 보내기\"를 보세요.",
            "번역: 한국어, 영어, 일본어, 중국어로 바꿔요. 처음 한 번만 인터넷이 필요해요.",
            "사진 위에 번역: 메뉴판이나 안내문 사진에서 원래 글자 자리에 번역을 겹쳐 보여 줘요.",
            "개인정보 가리기: 주민번호, 카드번호, 전화번호, 계좌번호, 이메일을 찾아 사진과 글에서 가려요. 아래 \"개인정보 가리기\"를 보세요.",
            "소리로 읽기: 폰이 글을 읽어줘요. 한 번 더 누르면 멈춰요.",
            "금액 계산: 영수증 금액을 더하고, 사람 수로 나눠줘요.",
            "명사만 뽑기: 글에서 이름, 장소, 물건 같은 낱말만 골라 줘요. 필요 없는 건 눌러서 빼요.",
            "줄바꿈 그대로 보기: 문장을 이어 붙이지 않고 사진에 있는 줄 그대로 보여 줘요. 한 번 더 누르면 다시 이어요.",
            "표로 복사: 엑셀이나 구글 시트에 붙이면 칸이 나뉘어 들어가요.",
            "파일로 저장: 텍스트 파일이나 PDF로 만들어, 고른 폴더에 저장해요. PDF 속 사진에서도 글자를 검색하고 복사할 수 있어요.",
            "위에 나온 기능은 설정의 \"더 하기\"에서 처음처럼 되돌릴 수 있어요. 쓴 횟수는 폰 안에서만 세요.",
        ),
    ),
    HelpTopic(
        "개인정보 가리기",
        listOf(
            "결과 화면이나 최근 기록의 \"더 하기\"에서 눌러요. 신분증이나 주민번호가 보이면 글 아래에 버튼이 먼저 나와요. 찾은 번호는 사진에서 검게 칠하고, 글에서는 *로 바꿔요.",
            "이름, 주소, 얼굴은 찾지 못하고, 번호도 놓칠 수 있어요. 보내기 전에 꼭 확인하고, 더 가릴 곳은 손가락으로 끌어 주세요.",
            "가린 곳을 누르면 다시 보여요. 직접 끌어 가린 곳은 사진에만 들어가고, 글에는 들어가지 않아요.",
            "최근 기록에 있는 원래 사진과 글은 기본적으로 그대로 남아요. 가린 뒤 \"가린 문서만 남기고 원본 지우기\"를 누르면 원본을 지울 수 있어요.",
        ),
    ),
    HelpTopic(
        "기록 안 남기기",
        listOf(
            "신분증, 계약서, 병원 서류를 찍기 전에 촬영 버튼 위 \"기록 안 남기기\"를 켜세요. 켜져 있는 동안 \"기록 안 남김\"으로 보여요. 한 번 더 누르면 꺼져요.",
            "사진과 글이 최근 기록에 남지 않고, 결과 화면을 닫으면 사라져요. 필요하면 닫기 전에 복사하거나 파일로 저장하세요.",
            "바로 복사나 앱으로 보내기를 골라 두었어도 글자를 먼저 보여 줘요. \"공유\"를 누르면 개인정보 가리기가 먼저 나와요.",
            "켜져 있는 동안에는 화면 캡처가 안 되고, 최근 앱 목록에도 화면이 보이지 않아요.",
            "복사, 컴퓨터로 보내기, 파일로 저장은 가리지 않은 글을 그대로 써요.",
        ),
    ),
    HelpTopic(
        "내 단어장",
        listOf(
            "자주 틀리게 읽는 이름이나 용어를 알아서 고쳐요. 결과 화면에서 글을 고치고 잠깐 기다리면 \"다음부터 자동으로 고칠까요?\"가 나와요. \"기억하기\"를 누르세요.",
            "\"김천수\"를 \"김철수\"로 기억하면 \"김천수는\", \"김천수에게\"도 고쳐요. \"김천수산\"처럼 다른 낱말의 일부면 그대로 둬요.",
            "금액이나 날짜처럼 숫자를 고친 것은 기억하지 않아요.",
            "설정이나 최근 기록의 \"도구\"에 있는 \"내 단어장\"에서 직접 넣거나 뺄 수 있어요. 백업 파일에도 들어가요.",
        ),
    ),
    HelpTopic(
        "바뀐 곳 찾기",
        listOf(
            "계약서나 안내문의 두 버전을 각각 찍은 다음, 최근 기록의 \"도구\"에서 \"바뀐 곳 찾기\"를 누르고 기록 두 개를 차례로 고르세요. 결과 화면의 \"더 하기\"에서 눌러도 돼요.",
            "최근 기록에서 두 개를 길게 눌러 골라도 돼요. 여러 장짜리 문서는 \"여러 장\"으로 찍어 기록 하나로 모은 다음 비교하세요.",
            "빠진 글자는 줄을 긋고, 더해진 글자는 굵게 보여 줘요. 띄어쓰기, 줄바꿈, 문장 끝의 점은 비교하지 않아요.",
            "사진에서 읽은 글자끼리 비교해서, 잘못 읽은 글자도 바뀐 곳으로 나올 수 있어요. 중요한 문서는 원본도 꼭 확인하세요.",
        ),
    ),
    HelpTopic(
        "사진으로 더 하기",
        listOf(
            "결과 화면의 \"더 하기\"에 있어요.",
            "서명 이미지: 흰 종이에 쓴 서명을 찍으면 배경이 투명한 그림으로 만들어요. 네모 틀을 서명에 맞추면 돼요.",
            "칠판 정리: 칠판이나 화이트보드의 글을 메모로 정리해요. 손글씨 인식 파일을 받아 두면 판서를 더 잘 읽어요.",
            "책 문장 모으기: 마음에 드는 문장을 골라 날짜, 책 제목과 함께 모아요.",
            "가계부에 적기: 영수증의 금액과 날짜를 찾아 채워 줘요. 틀릴 수 있으니 저장하기 전에 확인하세요.",
            "퀴즈 카드: 글을 빈칸 문제로 바꿔요. 빈칸이 마음에 안 들면 눌러서 다른 낱말로 바꿔요.",
            "쿠폰 지킴이: 쿠폰이나 기프티콘의 마지막 날을 찾아 두었다가, 끝나기 7일 전, 하루 전, 마지막 날에 알려 줘요. 날짜는 틀릴 수 있으니 저장하기 전에 확인하세요.",
            "모은 문장, 월별 합계, 퀴즈, 쿠폰은 최근 기록 오른쪽 위 \"도구\"에서 봐요. 폰 안에만 저장되고, 앱을 지우면 함께 지워져요.",
        ),
    ),
    HelpTopic(
        "도구",
        listOf(
            "최근 기록 오른쪽 위에 있어요. 모아 둔 책 문장, 가계부, 퀴즈, 쿠폰을 보고, 내 단어장을 고쳐요.",
            "바뀐 곳 찾기, 서명 이미지, 칠판 정리, 컴퓨터로 보내기는 찍어 둔 기록을 골라서 해요.",
            "모아 둔 것을 지우면 5초 동안 \"되돌리기\"가 나와요.",
            "문장 카드: 책 문장의 그림 버튼을 누르면 배경을 골라 이미지로 만들어요. 저장하거나 바로 공유할 수 있어요.",
            "오늘의 문장: \"위젯 놓기\"를 누르면 모은 문장이 홈 화면에 하루 하나씩 나와요.",
            "퀴즈 복습: 틀린 카드는 내일, 맞힌 카드는 3일, 7일, 14일처럼 점점 뒤에 다시 물어봐요. 알림을 켜면 복습할 날 알려 줘요.",
            "쿠폰: 누르면 바코드가 있는 사진이 화면 밝게 나와요. 쓴 다음에는 \"썼어요\"를 누르세요.",
            "알림 시간은 설정의 \"알림\"에서 바꿔요.",
        ),
    ),
    HelpTopic(
        "글자 찾기",
        listOf(
            "카메라 오른쪽 위 \"더 하기\"에서 \"글자 찾기\"를 누르고 낱말을 적은 다음 책장, 메뉴판, 성분표를 비추면 그 글자만 밝게 보여요.",
            "자주 찾는 낱말은 저장해 두고 눌러서 켜요. 여러 개를 한꺼번에 찾을 수도 있어요.",
            "작거나 흐린 글자, 세로로 한 글자씩 쓴 글은 놓칠 수 있어요. 못 찾았다고 없는 것은 아니니, 알레르기 성분은 꼭 직접 확인하세요.",
        ),
    ),
    HelpTopic(
        "바로가기 버튼",
        listOf(
            "영수증, 쿠폰, 명함, 신분증을 찍으면 가장 쓸 만한 것 하나가 글 아래에 큰 버튼으로 나와요. 영수증은 가계부에 적기, 쿠폰은 끝나기 전에 알림 받기, 명함은 연락처에 저장, 신분증은 개인정보 가리기예요.",
            "그 밖에 글 속에서 찾은 것들은 작은 버튼으로 떠요.",
            "전화번호는 전화, 링크는 열기, 계좌번호는 복사.",
            "명함은 연락처 저장, 날짜는 일정 추가, 주소는 지도.",
            "연도가 없는 날짜는 다가오는 날로 잡아요. 날짜가 여러 개면 일정 버튼도 여러 개 나와요.",
            "연락처와 일정은 내용이 채워진 화면이 먼저 열려요. 틀린 곳을 고치고 저장하면 돼요.",
            "송장번호는 택배 조회, 와이파이 비밀번호는 바로 연결.",
        ),
    ),
    HelpTopic(
        "또박이",
        listOf(
            "하루에 한 번, 카메라를 켜면 종이 친구 또박이가 나와 기능 하나를 알려 줘요. 이미 써 본 기능은 건너뛰어요.",
            "그냥 사진을 찍으면 알아서 비켜요. × 를 눌러도 돼요.",
            "앱을 처음 깔았으면 첫 사진을 찍은 다음부터 나와요.",
            "설정의 \"또박이\"에서 마지막 이야기를 다시 보거나, 나오지 않게 할 수 있어요.",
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
            "결과 화면이나 최근 기록의 \"더 하기\"에서 \"컴퓨터로 보내기\"를 누르면 돼요. 보내는 방법은 설정의 \"컴퓨터로 보내기\"에서 골라요.",
            "컴퓨터 브라우저로: 폰과 컴퓨터가 같은 Wi-Fi면 가장 빨라요. 설정에서 \"컴퓨터 브라우저로 받기\"를 켜고, 나오는 주소를 컴퓨터 브라우저에 입력한 다음 8자리 코드를 넣어요. 그 페이지를 열어 두면 \"컴퓨터로 보내기\"를 누를 때마다 글이 나타나요. 다른 컴퓨터는 보낸 뒤 잠깐 뜨는 \"다른 컴퓨터 연결\"을 누르면 주소와 코드가 나와요. 10분 동안 안 쓰면 저절로 꺼져요.",
            "나에게 메일로: 설정에 내 메일을 한 번 넣어 두면, 받는 사람이 채워진 메일이 열려요.",
            "텍스트 파일로: 글을 파일로 만들어 Quick Share 등으로 보내요. 긴 글에 좋아요.",
            "\"보낸 뒤 카메라로 돌아가기\"를 켜면 보내자마자 다음 장을 찍을 수 있어요.",
        ),
    ),
    HelpTopic(
        "윈도우 컴퓨터에 바로 붙여넣기",
        listOf(
            "갤럭시와 윈도우를 연결해 두면 폰에서 복사한 글을 컴퓨터에서 Ctrl+V로 바로 붙일 수 있어요.",
            "폰: 설정 → 연결된 기기 → Windows와 연결을 켜고 안내대로 컴퓨터와 연결해요.",
            "컴퓨터: \"휴대폰과 연결\" 앱 → 설정 → 기능에서 \"디바이스 간 복사 및 붙여넣기\"를 켜요.",
            "그다음 카메라의 \"더 하기\"에서 \"바로 복사\"를 골라 두면, 찍자마자 컴퓨터에서 붙여 넣을 수 있어요.",
        ),
    ),
    HelpTopic(
        "사진과 PDF 불러오기",
        listOf(
            "왼쪽 아래 \"불러오기\"를 누르고 \"갤러리 사진\"이나 \"PDF · 파일\"을 골라요.",
            "갤러리에서는 사진을 ${MAX_PHOTOS}장까지 한 번에 고를 수 있어요. 고른 순서대로 읽어 합쳐 줘요.",
            "다른 앱에서 사진이나 PDF를 공유할 때 \"스냅텍스트\"를 고르면 바로 읽어요. 사진은 여러 장도 돼요.",
            "PDF는 모든 쪽을 읽어 한 번에 모아 줘요. 긴 PDF는 앞 ${PdfPages.MAX_PAGES}쪽까지 읽어요.",
            "안드로이드 15부터는 PDF에 든 글자와 견주어, 잘못 읽은 글자를 바로잡아요.",
            "비밀번호가 걸린 PDF는 읽을 수 없어요.",
        ),
    ),
    HelpTopic(
        "최근 기록",
        listOf(
            "카메라 오른쪽 아래 \"기록\" 버튼이에요. 찍은 사진과 글이 함께 저장돼요.",
            "핀을 누르면 위에 고정되고, 길게 누르면 여러 개를 골라 한 번에 복사하거나 지울 수 있어요.",
            "잘못 지웠으면 바로 아래에 뜨는 \"되돌리기\"를 누르세요. 5초가 지나면 되돌릴 수 없어요.",
            "기록을 열고 이름표 버튼을 누르면 영수증, 명함, 공부 같은 이름표를 붙여요. 목록 위에서 이름표를 누르면 그 기록만 보여요.",
            "기록을 열면 \"더 하기\"에서 번역, 파일로 저장 같은 기능을 그대로 쓸 수 있어요.",
            "기록은 저절로 지워지지 않아요. 설정의 \"최근 기록 보관\"에서 개수를 정하면 오래된 것부터 지워져요.",
        ),
    ),
    HelpTopic(
        "백업과 폰 바꾸기",
        listOf(
            "설정의 \"백업\"에서 \"백업하기\"를 누르면 최근 기록과 모아 둔 것이 파일 하나로 저장돼요.",
            "새 폰으로 파일을 옮기고 \"불러오기\"를 누르면 돼요. 이미 있는 것은 그대로 두고 없는 것만 더해요.",
            "설정과 손글씨 인식 파일은 들어 있지 않아요.",
        ),
    ),
    HelpTopic(
        "잘 안 읽힐 때",
        listOf(
            "밝은 곳에서, 조금 더 가까이, 흔들리지 않게 찍어 보세요.",
            "사진이 흔들렸으면 결과 위에 알려 드려요. 자동 촬영 중이면 알아서 한 번 더 찍어요.",
            "작은 글씨, 어두운 사진, 모니터를 찍은 사진은 앱이 알아서 한두 번 더 읽어 보고 더 잘 나온 결과를 보여 줘요.",
            "어두우면 오른쪽 위 번개 버튼으로 플래시나 손전등을 켜요.",
            "영어와 숫자만 있으면 \"더 하기\"의 \"영문으로 다시 읽기\"가 더 정확해요.",
        ),
    ),
    HelpTopic(
        "얼마나 빨리 읽나요?",
        listOf(
            "설정 맨 아래 \"읽기 속도\"에서 촬영 버튼을 누르고 글이 나올 때까지 걸린 시간을 볼 수 있어요. 어느 단계가 오래 걸리는지도 나와요.",
            "사진을 찍을 때마다 저절로 재요. 시간만 폰 안에 남아요.",
        ),
    ),
    HelpTopic(
        "내 정보는 안전한가요?",
        listOf(
            "글자 읽기는 인터넷 없이 폰 안에서만 해요. 손글씨도 인식 파일만 받고, 사진과 PDF는 폰 밖으로 나가지 않아요.",
            "번역도 처음에 언어 데이터만 받고, 글은 폰 밖으로 나가지 않아요.",
            "글자 읽기에 쓰는 구글 ML Kit은 폰 기종, 처리 시간, 오류 같은 진단과 사용 정보를 구글에 보내요. 사진과 글은 들어가지 않아요. 자세한 내용은 설정의 \"개인정보처리방침\"에 있어요.",
            "컴퓨터 브라우저로 받기는 같은 Wi-Fi 안에서만 오가고, 코드를 아는 컴퓨터만 볼 수 있어요. 코드를 여러 번 틀리면 잠시 잠기고, 설정에서 \"새 코드\"로 바꿀 수 있어요. 암호화되지 않은 연결이라 카페 같은 공용 Wi-Fi에서는 메일이나 파일로 보내는 편이 안전해요.",
        ),
    ),
)

private val quickFaqs = listOf(
    "인터넷 없이 되나요" to "네. 인쇄 글자 읽기와 손글씨 인식(파일 한 번 받은 뒤) 모두 인터넷 없이 폰 안에서만 동작해요.",
    "문서는 어디에 남나요" to "찍은 사진과 읽은 글은 이 폰의 최근 기록에만 저장돼요. 앱 서버로 보내지 않으며, '기록 안 남기기'를 켜면 아예 저장하지 않아요.",
    "손글씨가 틀리면 어떻게 고치나요" to "결과 화면의 글자 칸을 눌러 바로 고칠 수 있어요. '원본 보기' 버튼으로 사진과 번갈아 보며 확인하고, 자주 틀리는 말은 '내 단어장'에 기억시켜 두세요.",
)

/** Plain-language help: quick FAQ buttons, sample document test, and one short card per feature. */
@Composable
fun HelpScreen(
    onTrySample: () -> Unit = {},
    onClose: () -> Unit,
) {
    BackHandler(onBack = onClose)
    var selectedFaq by remember { mutableStateOf(0) }
    var showTips by remember { mutableStateOf(false) }
    val tipsByPlace = remember { DailyTip.entries.groupBy { it.where } }
    ScreenSurface {
        ScreenTitle("도움말", onBack = onClose)
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = Space.edge, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(Space.item),
        ) {
            AppCard {
                Column(Modifier.padding(Space.card), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("자주 묻는 질문", style = MaterialTheme.typography.titleMedium)
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        quickFaqs.forEachIndexed { index, (question, _) ->
                            ChoiceChip(
                                selected = selectedFaq == index,
                                onClick = { selectedFaq = index },
                                label = { Text(question) },
                            )
                        }
                    }
                    Text(quickFaqs[selectedFaq].second, style = MaterialTheme.typography.bodyMedium)
                }
            }
            AppCard {
                Column(Modifier.padding(Space.card), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("예시 문서로 시험하기", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "개인정보가 없는 예시 문서로 글자 읽기, 고치기, 개인정보 가리기, PDF 만들기까지 차례로 시험해 볼 수 있어요.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    PrimaryButton(onClick = onTrySample, modifier = Modifier.fillMaxWidth()) {
                        Text("예시 문서 열어 보기")
                    }
                }
            }
            AppCard {
                Column(Modifier.padding(Space.card), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("또박이의 지난 안내 모음 (${DailyTip.entries.size}개)", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        QuietButton(onClick = { showTips = !showTips }) {
                            Text(if (showTips) "접기" else "모두 보기")
                        }
                    }
                    if (!showTips) {
                        Text(
                            "하루에 하나씩 알려 준 기능을 주제별로 다시 볼 수 있어요.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        tipsByPlace.forEach { (place, tips) ->
                            Text(
                                place,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(top = 6.dp),
                            )
                            tips.forEach { tip ->
                                Text("• ${tip.title}: ${tip.line}", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }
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
