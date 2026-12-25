package com.snaptext.ui

import android.content.Intent
import android.net.Uri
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.snaptext.HandwritingModel
import com.snaptext.ShareHelper
import com.snaptext.ui.theme.AppCard
import com.snaptext.ui.theme.QuietButton
import com.snaptext.ui.theme.ScreenSurface
import com.snaptext.ui.theme.ScreenTitle
import com.snaptext.ui.theme.Space

/** Still to be filled in by the developer before a release; the same goes for the copy on the web. */
private object PolicyBlanks {
    const val DEVELOPER = "[개발자 이름 또는 상호]"
    const val OFFICER = "[이름]"
    const val EMAIL = "[문의 이메일]"
    const val START = "[시행일]"
    const val AGE = "[대상 연령]"
}

private class PolicyPart(val title: String, val lines: List<String>, val links: List<Pair<String, String>> = emptyList())

/** The same text as the policy on the web. Change both together, also when a library starts sending something else. */
private val parts = listOf(
    PolicyPart(
        "요약",
        listOf(
            "시행일: ${PolicyBlanks.START}",
            "${PolicyBlanks.DEVELOPER}(이하 '개발자')는 안드로이드 앱 '스냅텍스트'(이하 '앱')가 이용자의 정보를 어떻게 다루는지 아래와 같이 알립니다.",
            "앱은 사진과 문서의 글자를 휴대전화 안에서 읽습니다. 개발자는 이용자의 사진, 문서, 글을 받지 않으며, 이를 모으는 서버도 없습니다.",
            "사진과 글은 이용자가 공유하거나 보낼 때, 또는 보내도록 설정했을 때만 휴대전화 밖으로 나갑니다.",
            "앱에 들어 있는 Google ML Kit은 기기 정보와 사용 정보를 Google에 보냅니다. 사진과 글은 여기에 들어가지 않습니다.",
            "회원 가입이 없고, 앱에 광고를 넣지 않았습니다.",
        ),
    ),
    PolicyPart(
        "1. 휴대전화 안에서 다루는 정보",
        listOf(
            "아래 정보는 이용자의 휴대전화에만 저장되며 개발자에게 전송되지 않습니다.",
            "• 찍거나 불러온 사진과 PDF, 거기서 읽은 글, 이용자가 붙인 이름표: 글자 읽기와 최근 기록에 씁니다.",
            "• 챗봇과 나눈 대화: 읽은 글에 대한 답을 보여 주는 데 쓰며, 휴대전화 안에서 처리합니다.",
            "• 책 문장, 가계부, 퀴즈, 쿠폰(사진 포함), 내 단어장: 이용자가 모은 내용을 보관하고, 알리고, 잘못 읽은 말을 고치는 데 씁니다.",
            "• 이용자가 입력한 본인 메일 주소, 고른 앱, 찾을 낱말, 그 밖의 설정: 설정한 기능에 씁니다.",
            "• 기능별 사용 횟수, 최근 사진 50장의 처리 시간: 자주 쓰는 기능과 읽기 속도를 보여 주는 데 씁니다.",
            "이용자가 찍은 문서에는 주민등록번호, 건강 정보 같은 민감한 내용이 들어 있을 수 있습니다. 앱은 이런 내용도 휴대전화 안에서만 처리합니다.",
        ),
    ),
    PolicyPart(
        "2. 휴대전화 밖으로 나가는 정보: Google ML Kit",
        listOf(
            "앱은 글자 읽기, QR 코드 읽기, 언어 확인, 번역에 Google의 ML Kit을 씁니다. 사진과 글은 휴대전화 안에서 처리되고 Google로 전송되지 않습니다. 다만 ML Kit은 아래 정보를 Google에 보냅니다.",
            "• 기기 정보: 제조사, 기종, 운영체제 버전, 사용할 수 있는 연산 장치",
            "• 앱 정보: 앱 이름(패키지 이름)과 버전",
            "• 기기 또는 설치별 식별자",
            "• 처리 시간 등 성능 정보, 기능 설정, 입력과 출력의 크기, 이벤트 종류, 오류 코드",
            "• 번역할 때 고른 언어, 언어 확인에서 찾은 언어",
            "Google은 이 정보를 성능 측정, 오류 해결, 기능 유지와 개선, 오용 방지에 쓰며, 전송할 때 HTTPS로 암호화한다고 안내합니다. 이 정보는 대한민국 밖에 있는 Google 서버에서 처리될 수 있습니다.",
            "앱 안에는 이 전송을 끄는 기능이 없으며, 원하지 않으면 앱을 삭제해야 합니다.",
        ),
        listOf(
            "ML Kit 데이터 공개" to "https://developers.google.com/ml-kit/android-data-disclosure",
            "ML Kit 약관" to "https://developers.google.com/ml-kit/terms",
            "Google 개인정보처리방침" to "https://policies.google.com/privacy",
        ),
    ),
    PolicyPart(
        "2. 휴대전화 밖으로 나가는 정보: 내려받기",
        listOf(
            "아래 파일을 받을 때는 일반적인 인터넷 접속처럼 IP 주소 같은 접속 정보가 파일을 제공하는 곳에 전달됩니다. 사진과 글은 보내지 않습니다.",
            "• 손글씨 인식 파일(${HandwritingModel.sizeLabel}): 이용자가 '받기'를 누를 때 GitHub와 Hugging Face에서 받습니다.",
            "• 번역 언어 데이터(언어마다 약 30MB): 그 언어를 처음 번역할 때 Google에서 받습니다.",
        ),
    ),
    PolicyPart(
        "2. 휴대전화 밖으로 나가는 정보: 이용자가 직접 보낼 때",
        listOf(
            "• 공유, 메일, 파일 저장: 이용자가 고른 앱이나 저장 위치로 글, 사진, 파일이 전달됩니다. '찍은 뒤에'를 앱으로 보내기로 설정하면 찍을 때마다 고른 앱으로 글이 전달됩니다. 그 뒤의 처리는 해당 앱의 방침을 따릅니다.",
            "• 복사: 글이 휴대전화의 클립보드에 들어갑니다. 휴대전화 설정에 따라 연결된 다른 기기에도 전달될 수 있습니다.",
            "• 컴퓨터 브라우저로 받기: 이용자가 켰을 때 같은 네트워크 안에서 글을 컴퓨터로 직접 보냅니다. 8자리 코드를 넣어야 볼 수 있고, 10분 동안 쓰지 않으면 꺼집니다. 이 연결은 암호화되지 않으므로 공용 Wi-Fi에서는 쓰지 않는 것이 좋습니다.",
            "• 글에서 찾은 버튼: 누른 항목만 전달됩니다. 송장번호는 네이버 검색으로, 주소는 지도 앱으로, 링크는 브라우저로, 전화번호와 연락처와 일정은 해당 앱으로 넘어갑니다.",
            "• 소리로 읽기: 휴대전화에 설정된 음성 엔진으로 글이 전달됩니다. 엔진에 따라 인터넷을 쓸 수 있습니다.",
        ),
    ),
    PolicyPart(
        "3. 보관과 삭제",
        listOf(
            "최근 기록은 이용자가 지울 때까지 보관됩니다. 설정에서 보관할 개수를 정하면 고정하지 않은 오래된 기록부터 지워집니다.",
            "기록과 모아 둔 것은 앱에서 하나씩 지울 수 있습니다. 기록을 지우면 사진, 글, 챗봇 대화가 함께 지워집니다. 잘못 지웠을 때를 위해 5초 동안 되돌릴 수 있습니다.",
            "'기록 안 남기기'를 켜면 사진과 글이 최근 기록에 저장되지 않습니다. 처리하는 동안 만든 임시 사진은 결과를 닫으면 지워집니다. 이용자가 직접 복사, 저장, 공유하거나 모아 둔 내용은 남습니다.",
            "공유하려고 만든 임시 파일은 앱의 임시 저장 공간에 잠시 남을 수 있습니다. 휴대전화 설정에서 앱의 캐시를 지우면 삭제됩니다.",
            "앱을 삭제하면 앱 안에 저장된 정보가 모두 지워집니다. 갤러리나 다른 폴더에 저장한 파일, 백업 파일, 다른 앱으로 보낸 내용은 이용자가 따로 지워야 합니다.",
            "개발자는 이용자의 정보를 보관하지 않으므로 따로 파기할 정보가 없습니다. Google이 받은 정보의 보관 기간은 Google의 방침을 따릅니다.",
        ),
    ),
    PolicyPart(
        "4. 제3자 제공과 처리 위탁",
        listOf("개발자는 이용자의 개인정보를 받지 않으며, 다른 곳에 팔거나 제공하지 않습니다. Google ML Kit이 보내는 정보는 2번에 적었습니다."),
    ),
    PolicyPart(
        "5. 앱이 쓰는 권한",
        listOf(
            "• 카메라: 문서 촬영, 글자 찾기, QR 코드 읽기",
            "• 알림(선택): 쿠폰 기한과 퀴즈 복습 알림",
            "• 화면 캡처(쓸 때마다 물어봄): '화면 글자 읽기'를 누른 때의 화면 한 장에서 글자 읽기",
            "• 인터넷, 네트워크 상태: 파일 내려받기, 컴퓨터로 보내기, ML Kit",
            "• 휴대전화를 켤 때 실행: 다시 켠 뒤 알림 예약 되살리기",
            "• 저장 공간(안드로이드 9 이하): 갤러리에 사진 저장",
            "앱은 위치, 연락처, 마이크 권한을 요청하지 않습니다. 연락처와 일정은 내용을 채운 화면만 열고, 저장은 이용자가 합니다.",
        ),
    ),
    PolicyPart(
        "6. 이용자의 권리",
        listOf(
            "이용자는 앱에서 자신의 정보를 언제든지 보고, 고치고, 지우고, 백업 파일로 내보낼 수 있습니다. 개발자에게 저장된 정보가 없어 개발자가 대신 찾아 주거나 지울 수는 없습니다. 궁금한 점은 8번의 연락처로 문의할 수 있으며, 법정대리인도 같은 방법으로 문의할 수 있습니다.",
            "앱의 이용 대상 연령은 ${PolicyBlanks.AGE}입니다.",
        ),
    ),
    PolicyPart(
        "7. 안전하게 지키는 방법",
        listOf(
            "기록은 다른 앱이 볼 수 없는 앱 전용 저장 공간에 둡니다. 앱이 기록을 따로 암호화하지는 않으므로 휴대전화의 화면 잠금을 쓰는 것이 좋습니다.",
            "앱의 정보가 안드로이드의 자동 백업에 들어가지 않게 설정했습니다.",
            "손글씨 인식 파일은 암호화된 연결로 받고, 바뀌지 않았는지 확인한 뒤 씁니다.",
            "'기록 안 남기기'를 켠 동안에는 앱 화면을 캡처할 수 없습니다.",
            "백업 파일은 암호화되지 않습니다. 안전한 곳에 보관해야 합니다.",
        ),
    ),
    PolicyPart(
        "8. 개인정보 보호책임자와 문의",
        listOf(
            "개인정보 보호책임자: ${PolicyBlanks.OFFICER}",
            "이메일: ${PolicyBlanks.EMAIL}",
            "개인정보 침해에 대한 상담이나 분쟁 조정은 아래 기관에 신청할 수 있습니다.",
            "• 개인정보분쟁조정위원회: 1833-6972, www.kopico.go.kr",
            "• 개인정보침해신고센터: 118, privacy.kisa.or.kr",
            "• 대검찰청: 1301, www.spo.go.kr",
            "• 경찰청: 182, ecrm.cyber.go.kr",
        ),
    ),
    PolicyPart(
        "9. 방침의 변경",
        listOf("이 방침을 바꾸면 시행일과 바뀐 내용을 이 화면과 방침을 올린 웹페이지에 알립니다."),
    ),
)

/** "개인정보처리방침": Play asks for it inside the app as well as in the store. Readable without internet. */
@Composable
fun PrivacyScreen(onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val context = LocalContext.current
    ScreenSurface {
        ScreenTitle("개인정보처리방침", onBack = onClose)
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = Space.edge, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(Space.item),
        ) {
            parts.forEach { part ->
                AppCard {
                    Column(Modifier.padding(Space.card), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(part.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
                        part.lines.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
                        part.links.forEach { (label, url) ->
                            QuietButton(onClick = {
                                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                                    .onFailure { ShareHelper.copyToClipboard(context, url, "링크를 복사했어요.") }
                            }) { Text(label) }
                        }
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
