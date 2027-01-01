package com.flue.launcher.applist.iconstore

import android.content.Context
import android.net.Uri
import com.flue.launcher.watchface.editor.WatchEditorImageCropper
import com.flue.launcher.watchface.editor.WatchEditorSourceRect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 把相册里选中的图片按 [sourceRect] 裁出来，写进 [CustomIconStore]。
 *
 * 和 `cropAndStoreAppListBackground` 同一套做法：解码与写盘都在 IO 线程，
 * 失败只返回 `false`（由调用方给 Toast），不向 UI 抛异常。
 */
suspend fun cropAndStoreCustomIcon(
    context: Context,
    uri: Uri,
    sourceRect: WatchEditorSourceRect,
    componentKey: String,
): Boolean = withContext(Dispatchers.IO) {
    try {
        val bitmap = WatchEditorImageCropper.cropRegion(context.contentResolver, uri, sourceRect)
        CustomIconStore.save(context, componentKey, bitmap)
    } catch (_: Exception) {
        false
    }
}
