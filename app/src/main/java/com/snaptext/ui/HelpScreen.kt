package com.snaptext.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private class HelpTopic(val title: String, val lines: List<String>)

private val topics = listOf(
    HelpTopic(
        "찍기",
        listOf(
            "글자에 카메라를 대고 가운데 동그라미를 누르면 돼요.",
            "볼륨 버튼으로도 찍혀요.",
            "화면을 톡 누르면 초점이 맞고, 두 손가락으로 벌리면 커져요.",
        ),
    ),
    HelpTopic(
        "찍은 다음에 할 일 고르기",
        listOf(
            "셔터 위 글자를 누르거나 옆으로 밀어서 골라요.",
            "결과 보기: 읽은 글을 보고 고친 다음 복사하거나 보내요.",
            "바로 복사: 찍자마자 복사돼요. 다른 앱에 붙여 넣기만 하면 돼요.",
            "앱으로: 설정에서 고른 앱(카카오톡 등)으로 바로 보내요.",
            "사진 공유: 글자는 읽지 않고 사진만 보내요.",
            "연속: 여러 장을 찍고 \"합쳐서 보기\"로 한 번에 모아요.",
        ),
    ),
    HelpTopic(
        "# 태그만 뽑기",
        listOf(
            "카메라 위쪽의 \"# 태그만\"을 눌러 노랗게 켜고 찍으면 #사과 같은 태그만 나와요. 다시 누르면 꺼져요.",
            "바로 복사, 앱으로, 연속 촬영에서도 태그만 나가요.",
            "이미 찍은 글은 결과 화면의 ··· 메뉴에서 \"# 태그만 뽑기\"를 누르면 돼요.",
            "최근 기록에는 전체 글이 그대로 남아요.",
        ),
    ),
    HelpTopic(
        "결과 화면",
        listOf(
            "사진 위 파란 줄을 누르면 그 줄을 빼거나 다시 넣어요.",
            "일부만 필요하면 \"부분 선택\"을 누르세요. 네모 틀이 나오면 모서리나 테두리를 끌어 크기를, 가운데를 끌어 위치를 맞춰요. 틀 안의 글만 남아요.",
            "아래 글은 직접 고칠 수 있어요.",
            "\"문단 합치기\"를 누르면 줄바꿈을 그대로 둘지, 문장을 이어 붙일지 바뀌어요.",
        ),
    ),
    HelpTopic(
        "챗봇",
        listOf(
            "결과 화면 아래 말풍선 버튼을 누르면 읽은 글을 두고 물어볼 수 있어요. 아래로 쓸어내리면 닫혀요.",
            "중요 문장 뽑기, 표로 정리, 날짜·금액·전화번호·주소 뽑기, 번역, 줄바꿈 정리는 폰 안에서 해요.",
            "\"PDF로 어떻게 저장해요?\"처럼 앱 사용법을 물어봐도 돼요.",
            "AI 요약, 오탈자 고치기, 자유로운 질문은 서버 AI가 필요해요. 설정에 Gemini API 키를 넣어야 하고, 보내기 전에 매번 물어봐요.",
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
            "그 밖에 영문으로 다시 읽기, PDF로 저장, AI 요약이 있어요.",
        ),
    ),
    HelpTopic(
        "바로가기 버튼",
        listOf(
            "글 속에서 찾은 것들이 글 아래에 버튼으로 떠요.",
            "전화번호는 전화, 링크는 열기, 계좌번호는 복사.",
            "명함은 연락처 저장, 날짜는 일정 추가, 주소는 지도.",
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
            "PC 브라우저로: 폰과 PC가 같은 Wi-Fi면 가장 빨라요. 설정에서 \"PC 브라우저로 받기\"를 켜고, 나오는 주소를 PC 브라우저에 입력한 다음 8자리 코드를 넣어요. 그 페이지를 열어 두면 \"PC로\"를 누를 때마다 글이 나타나요. 10분 동안 안 쓰면 저절로 꺼져요.",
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
        "갤러리 사진, 다른 앱 사진",
        listOf(
            "왼쪽 아래 사진 버튼으로 갤러리 사진을 읽어요.",
            "다른 앱에서 사진을 공유할 때 \"스냅텍스트\"를 고르면 바로 읽어요.",
        ),
    ),
    HelpTopic(
        "최근 기록",
        listOf(
            "오른쪽 아래 시계 버튼이에요. 찍은 사진과 글이 함께 저장돼요.",
            "핀을 누르면 위에 고정되고, 길게 누르면 여러 개를 골라 한 번에 복사하거나 지울 수 있어요.",
        ),
    ),
    HelpTopic(
        "잘 안 읽힐 때",
        listOf(
            "밝은 곳에서, 조금 더 가까이, 흔들리지 않게 찍어 보세요.",
            "사진이 흔들렸으면 결과 위에 알려 드려요. 자동 촬영 중이면 알아서 한 번 더 찍어요.",
            "작은 글씨, 어두운 사진, 모니터를 찍은 사진은 앱이 알아서 한두 번 더 읽어 보고 더 잘 나온 결과를 보여 줘요.",
            "어두우면 왼쪽 위 번개 버튼으로 플래시나 손전등을 켜요.",
            "영어와 숫자만 있으면 ··· 메뉴의 \"영문으로 다시 읽기\"가 더 정확해요.",
        ),
    ),
    HelpTopic(
        "내 정보는 안전한가요?",
        listOf(
            "글자 읽기는 인터넷 없이 폰 안에서만 해요.",
            "번역도 처음에 언어 데이터만 받고, 글은 폰 밖으로 나가지 않아요.",
            "PC 브라우저로 받기는 같은 Wi-Fi 안에서만 오가고, 코드를 아는 PC만 볼 수 있어요. 코드를 여러 번 틀리면 잠시 잠기고, 설정에서 \"새 코드\"로 바꿀 수 있어요. 암호화되지 않은 연결이라 카페 같은 공용 Wi-Fi에서는 메일이나 파일로 보내는 편이 안전해요.",
            "AI 요약을 쓰거나 챗봇에서 \"보내기\"를 누를 때만 글이 구글로 보내져요. 무료 API 키로 보낸 글은 구글이 제품 개선에 쓸 수 있으니 민감한 글은 보내지 마세요.",
        ),
    ),
)

/** Plain-language help: one short card per feature. */
@Composable
fun HelpScreen(onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).statusBarsPadding().navigationBarsPadding(),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "뒤로") }
            Text("도움말", style = MaterialTheme.typography.titleLarge)
        }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            topics.forEach { topic ->
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 6.dp)
                        .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(16.dp))
                        .padding(16.dp),
                ) {
                    Text(topic.title, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    Spacer(Modifier.height(6.dp))
                    topic.lines.forEach { line ->
                        Text("·  $line", fontSize = 15.sp, lineHeight = 22.sp, modifier = Modifier.padding(vertical = 2.dp))
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
