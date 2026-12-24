package de.mptfire.woofwoof.core.export

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.result.contract.ActivityResultContract

data class ExportDocRequest(val suggestedFilename: String, val mimeType: String)

/** Per-format SAF creation — pickers never corrupt extensions. */
class CreateDocumentWithMime : ActivityResultContract<ExportDocRequest, Uri?>() {
    override fun createIntent(context: Context, input: ExportDocRequest): Intent =
        Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = input.mimeType
            putExtra(Intent.EXTRA_TITLE, input.suggestedFilename)
        }

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? =
        if (resultCode == Activity.RESULT_OK) intent?.data else null
}
