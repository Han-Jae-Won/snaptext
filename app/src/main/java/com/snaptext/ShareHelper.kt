package com.snaptext

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import android.os.PersistableBundle
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File
import java.io.OutputStream

data class ShareTarget(val packageName: String, val label: String, val icon: Drawable?)

object ShareHelper {
    fun copyToClipboard(context: Context, text: String, toast: String = "클립보드에 복사되었습니다.") {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = ClipData.newPlainText("SnapText OCR", text)
        if (SettingsRepository.get(context).settings.value.privateMode) {
            // Keyboards and the copy notice of the system then don't show the text. The name of
            // ClipDescription.EXTRA_IS_SENSITIVE, which older Android versions don't have.
            clip.description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
        }
        clipboard.setPrimaryClip(clip)
        Toast.makeText(context, toast, Toast.LENGTH_SHORT).show()
    }

    fun openShareSheet(context: Context, text: String) {
        context.startActivity(Intent.createChooser(sendIntent(text), null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** Saves a captured photo into cacheDir/share so it can be shared directly via FileProvider. */
    fun writeShareableImage(context: Context, bitmap: Bitmap): File = shareFile(context, "jpg") { out ->
        if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)) error("JPEG 압축에 실패했어요.")
    }

    /** Like [writeShareableImage], but keeps transparent parts. */
    fun writeShareablePng(context: Context, bitmap: Bitmap): File = shareFile(context, "png") { out ->
        if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) error("PNG 압축에 실패했어요.")
    }

    private fun shareFile(context: Context, extension: String, write: (OutputStream) -> Unit): File {
        val dir = File(context.cacheDir, "share").apply { mkdirs() }
        // Keep only the latest few cached images so active shares stay valid without growing cache.
        dir.listFiles()
            ?.sortedByDescending { it.lastModified() }
            ?.drop(4)
            ?.forEach { it.delete() }
        val file = File(dir, "SnapText_${System.currentTimeMillis()}.$extension")
        file.outputStream().use(write)
        return file
    }

    fun openImageShareSheet(context: Context, file: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = if (file.extension == "png") "image/png" else "image/jpeg"
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri("SnapText Photo", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, null).addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION,
        )
        context.startActivity(chooser)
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
