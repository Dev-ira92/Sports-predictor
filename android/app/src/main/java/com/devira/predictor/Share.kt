package com.devira.predictor

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File

/** Builds the file in the app cache and opens Android's share sheet. */
fun shareExport(context: Context, list: List<Match>, kind: String, jalali: Boolean, h24: Boolean) {
    val dir = File(context.cacheDir, "share").apply { mkdirs() }
    val file = File(dir, "predictions.$kind")
    val mime = when (kind) {
        "xlsx" -> { file.outputStream().use { writeXlsx(list, jalali, h24, it) }
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" }
        "txt" -> { file.outputStream().use { writeTxt(list, jalali, h24, it) }; "text/plain" }
        else -> { file.outputStream().use { writePdf(list, jalali, h24, it) }; "application/pdf" }
    }
    val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
    val send = Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    send.clipData = ClipData.newRawUri("predictions", uri)
    context.startActivity(Intent.createChooser(send, L("Send file", "ارسال فایل")))
}
