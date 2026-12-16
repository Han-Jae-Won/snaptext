package com.snaptext

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.widget.Toast

data class ShareTarget(val packageName: String, val label: String, val icon: Drawable?)

object ShareHelper {
    fun copyToClipboard(context: Context, text: String, toast: String = "클립보드에 복사되었습니다.") {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("SnapText OCR", text))
        Toast.makeText(context, toast, Toast.LENGTH_SHORT).show()
    }

    fun openShareSheet(context: Context, text: String) {
        context.startActivity(Intent.createChooser(sendIntent(text), null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** Sends to [targetPackage]; if that app is missing or can't take text, copies instead. */
    fun shareOrCopy(context: Context, text: String, targetPackage: String?) {
        if (text.isBlank()) return
        if (!targetPackage.isNullOrEmpty()) {
            val intent = sendIntent(text).setPackage(targetPackage).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (intent.resolveActivity(context.packageManager) != null) {
                runCatching { context.startActivity(intent) }.onSuccess { return }
            }
            copyToClipboard(context, text, "지정된 앱을 찾을 수 없어 클립보드에 복사했습니다.")
            return
        }
        copyToClipboard(context, text)
    }

    /** Installed apps that accept shared text, for the settings picker. */
    fun textTargets(context: Context): List<ShareTarget> {
        val pm = context.packageManager
        val infos = if (android.os.Build.VERSION.SDK_INT >= 33) {
            pm.queryIntentActivities(sendIntent(""), PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION") pm.queryIntentActivities(sendIntent(""), 0)
        }
        return infos
            .filter { it.activityInfo.packageName != context.packageName }
            .distinctBy { it.activityInfo.packageName }
            .map { ShareTarget(it.activityInfo.packageName, it.activityInfo.applicationInfo.loadLabel(pm).toString(), it.loadIcon(pm)) }
            .sortedBy { it.label }
    }

    private fun sendIntent(text: String) = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
}
