package com.snaptext.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.snaptext.CollectionStore
import com.snaptext.Coupon
import com.snaptext.Coupons
import com.snaptext.HistoryStore
import com.snaptext.Reminders
import com.snaptext.SettingsRepository
import com.snaptext.ui.theme.AppCard
import com.snaptext.ui.theme.AppShape
import com.snaptext.ui.theme.ButtonLabel
import com.snaptext.ui.theme.PrimaryButton
import com.snaptext.ui.theme.QuietButton
import com.snaptext.ui.theme.ScreenSurface
import com.snaptext.ui.theme.ScreenTitle
import com.snaptext.ui.theme.SecondaryButton
import com.snaptext.ui.theme.Space
import com.snaptext.ui.theme.fieldColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

/** Asks to allow notifications, or opens the app's notification settings when Android doesn't ask any more. */
@Composable
internal fun rememberNotificationAsk(): () -> Unit {
    val context = LocalContext.current
    fun openSettings() {
        runCatching {
            context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
        }
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) toast(context, "알림을 받으려면 폰 설정에서 스냅텍스트 알림을 켜 주세요.")
    }
    return {
        val refusedForGood = Build.VERSION.SDK_INT < 33 || asked(context) &&
            (context as? Activity)?.shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS) == false
        when {
            Reminders.allowed(context) -> Unit
            refusedForGood -> openSettings()
            else -> {
                context.getSharedPreferences("reminders", 0).edit().putBoolean("asked", true).apply()
                launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}

private fun asked(context: android.content.Context) = context.getSharedPreferences("reminders", 0).getBoolean("asked", false)

/** Whether notifications can be shown, checked again on coming back from the phone's settings. */
@Composable
private fun notificationsAllowed(): Boolean {
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(Reminders.allowed(context)) }
    LifecycleResumeEffect(Unit) {
        allowed = Reminders.allowed(context)
        onPauseOrDispose {}
    }
    return allowed
}

/** Offers to turn a reminder on where it would be useful; gone once it works. */
@Composable
internal fun ReminderOffer(on: Boolean, text: String, onTurnOn: () -> Unit) {
    val context = LocalContext.current
    val ask = rememberNotificationAsk()
    if (on && notificationsAllowed()) return
    AppCard {
        Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            QuietButton(onClick = { onTurnOn(); Reminders.schedule(context); ask() }) { Text("알림 켜기") }
        }
    }
}

/** Adds a coupon with the photo of the result screen, or changes [start]. */
@Composable
internal fun CouponDialog(text: String, photo: Bitmap?, start: Coupon?, onDelete: (() -> Unit)? = null, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { CollectionStore.get(context) }
    val ask = rememberNotificationAsk()
    val today = remember { LocalDate.now() }
    val guess = remember(text) { Coupons.read(text, today) }
    var name by remember { mutableStateOf(start?.name ?: guess.name) }
    var until by remember { mutableStateOf(start?.until ?: guess.until) }
    var pickDay by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }

    fun save() {
        val day = until ?: return
        saving = true
        scope.launch {
            val coupon = Coupon(start?.id ?: CollectionStore.newId(), name.trim(), day, start?.used ?: false)
            val ok = if (start == null && photo != null) store.addCoupon(coupon, photo) else store.coupons.put(coupon)
            saving = false
            if (!ok) {
                toast(context, SAVE_FAILED)
                return@launch
            }
            Reminders.schedule(context)
            toast(context, "쿠폰을 모음에 넣었어요 · ${Coupons.status(coupon, today)}")
            if (SettingsRepository.get(context).settings.value.couponReminder) ask()
            onDismiss()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (start == null) "쿠폰 지킴이" else "고치기") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    colors = fieldColors(),
                    value = name,
                    onValueChange = { name = it.take(Coupons.MAX_NAME) },
                    label = { Text("쿠폰 이름") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                SecondaryButton(onClick = { pickDay = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(until?.let { "마지막 날  ${it.label()}" } ?: "마지막 날 고르기")
                }
                val day = until
                Text(
                    when {
                        day == null -> "유효기간을 찾지 못했어요. 마지막 날을 골라 주세요."
                        day < today -> "이미 지난 날짜예요. 쿠폰과 같은지 확인해 주세요."
                        start == null -> "쿠폰에 적힌 날짜와 같은지 확인해 주세요. 사진도 함께 저장돼요."
                        else -> Coupons.status(Coupon(0, "", day), today)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { PrimaryButton(enabled = until != null && !saving, onClick = ::save) { Text("저장") } },
        dismissButton = {
            Row {
                if (onDelete != null) QuietButton(onClick = onDelete) { Text("삭제") }
                QuietButton(onClick = onDismiss) { Text("닫기") }
            }
        },
    )
    if (pickDay) DayPicker(until ?: today, onPick = { until = it; pickDay = false }, onDismiss = { pickDay = false })
}

@Composable
internal fun CouponList(coupons: List<Coupon>, onOpen: (Coupon) -> Unit) {
    val context = LocalContext.current
    val repo = remember { SettingsRepository.get(context) }
    val settings by repo.settings.collectAsStateWithLifecycle()
    val today = LocalDate.now()
    LazyColumn(
        contentPadding = PaddingValues(horizontal = Space.edge, vertical = Space.item),
        verticalArrangement = Arrangement.spacedBy(Space.item),
    ) {
        item(key = "offer") {
            ReminderOffer(settings.couponReminder, "끝나기 전에 알려 드릴까요?") { repo.update { it.copy(couponReminder = true) } }
        }
        items(Coupons.sorted(coupons, today), key = { it.id }) { c ->
            val live = !c.used && c.until >= today
            val ink = if (live) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
            AppCard(Modifier.clickable { onOpen(c) }) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(c.name.ifEmpty { "쿠폰" }, color = ink, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${c.until.label()} 까지", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(Coupons.status(c, today), color = ink, style = if (live) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

/** The coupon to show at the counter: its photo, large and bright. */
@Composable
internal fun CouponScreen(coupon: Coupon, store: CollectionStore, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    val photo by produceState<Bitmap?>(null, coupon.id) {
        value = withContext(Dispatchers.IO) { HistoryStore.thumbnail(store.couponPhoto(coupon.id), maxSide = 1600) }
    }
    // Barcode readers need a bright screen.
    DisposableEffect(Unit) {
        val window = (context as? Activity)?.window
        fun brightness(value: Float) { window?.attributes = window?.attributes?.apply { screenBrightness = value } }
        brightness(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_FULL)
        onDispose { brightness(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE) }
    }
    ScreenSurface {
        ScreenTitle(coupon.name.ifEmpty { "쿠폰" }, onBack = onClose) {
            QuietButton(onClick = { editing = true }) { Text("고치기") }
        }
        Text(
            "${coupon.until.label()} 까지 · ${Coupons.status(coupon, LocalDate.now())}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = Space.edge),
        )
        Box(
            Modifier.weight(1f).fillMaxWidth().padding(horizontal = Space.edge, vertical = 12.dp).clip(AppShape).background(Color.White),
            contentAlignment = Alignment.Center,
        ) {
            photo?.let { Image(remember(it) { it.asImageBitmap() }, contentDescription = "쿠폰 사진", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize()) }
        }
        val change = {
            scope.launch {
                if (!store.coupons.put(coupon.copy(used = !coupon.used))) toast(context, SAVE_FAILED) else if (!coupon.used) onClose()
            }
            Unit
        }
        val wide = Modifier.fillMaxWidth().padding(start = Space.edge, end = Space.edge, bottom = 12.dp)
        if (coupon.used) SecondaryButton(onClick = change, modifier = wide) { ButtonLabel("아직 안 썼어요") }
        else PrimaryButton(onClick = change, modifier = wide) { ButtonLabel("썼어요") }
    }
    if (editing) CouponDialog("", null, coupon, onDelete = { editing = false; deleting = true }, onDismiss = { editing = false })
    if (deleting) {
        ConfirmDelete(coupon.name.ifEmpty { "쿠폰" }, onDismiss = { deleting = false }) { store.removeCoupon(coupon.id) }
    }
}
