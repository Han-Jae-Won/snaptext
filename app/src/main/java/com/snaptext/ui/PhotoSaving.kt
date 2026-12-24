package com.snaptext.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.snaptext.HistoryStore
import com.snaptext.ShareHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Runs [save] right away, or once the storage permission that Android 9 and older ask for is given. */
@Composable
internal fun rememberGallerySave(save: () -> Unit): () -> Unit {
    val context = LocalContext.current
    val current by rememberUpdatedState(save)
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) current() else toast(context, "사진을 저장하려면 저장소 권한이 필요해요.")
    }
    return {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
        ) {
            permission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        } else {
            current()
        }
    }
}

/** Saves a picture made in the app next to the other photos, as "SnapText_[what]_….jpg". */
internal suspend fun savePicture(context: Context, picture: Bitmap, what: String) {
    val ok = withContext(Dispatchers.IO) {
        HistoryStore.saveToGallery(context, "SnapText_${what}_${System.currentTimeMillis()}.jpg", "image/jpeg") { out ->
            if (!picture.compress(Bitmap.CompressFormat.JPEG, 92, out)) error("JPEG")
        }
    }
    toast(context, if (ok) "갤러리에 사진을 저장했어요." else SAVE_FAILED)
}

internal suspend fun sharePicture(context: Context, picture: Bitmap) {
    val file = withContext(Dispatchers.IO) { runCatching { ShareHelper.writeShareableImage(context, picture) }.getOrNull() }
    if (file == null) toast(context, SAVE_FAILED) else ShareHelper.openImageShareSheet(context, file)
}
