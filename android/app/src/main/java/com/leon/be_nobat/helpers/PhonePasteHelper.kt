package com.leon.be_nobat.helpers

import android.content.ClipboardManager
import android.content.Context
import android.widget.EditText
import com.google.android.material.textfield.TextInputLayout
import com.leon.be_nobat.R
import com.leon.be_nobat.domain.model.LoginIdentifier

/**
 * Adds a paste end-icon button to mobile number inputs.
 *
 * When tapped, reads text from the system clipboard:
 * - If it is an Iranian mobile number (`09*********`, `+989*********`, `00989*********`, `989*********`),
 *   normalizes it to `09*********` and inserts it into the input.
 * - Otherwise, if [allowNonMobileFallback] is true (e.g. login email-or-mobile field), inserts the
 *   trimmed clipboard text; if false, notifies the user with a toast.
 */
object PhonePasteHelper {

    fun extractIranianMobile(raw: String): String? {
        val cleaned = LoginIdentifier.normalizeIranianMobileDigits(raw)
        return if (LoginIdentifier.isIranianMobile(cleaned)) {
            LoginIdentifier.normalizeIranianMobileForRegister(cleaned)
        } else {
            null
        }
    }

    fun attach(
        layout: TextInputLayout?,
        editText: EditText?,
        allowNonMobileFallback: Boolean = false,
    ) {
        if (layout == null || editText == null) return
        layout.endIconMode = TextInputLayout.END_ICON_CUSTOM
        layout.setEndIconDrawable(R.drawable.ic_content_paste)
        layout.endIconContentDescription = layout.context.getString(R.string.action_paste)
        layout.setEndIconOnClickListener {
            val ctx = layout.context
            val clipboard = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            val clipText = clipboard?.primaryClip
                ?.takeIf { it.itemCount > 0 }
                ?.getItemAt(0)
                ?.coerceToText(ctx)
                ?.toString()
                ?.trim()

            if (clipText.isNullOrEmpty()) {
                AppToast.makeText(ctx, R.string.paste_clipboard_empty, 0).show()
                return@setEndIconOnClickListener
            }

            val normalized = extractIranianMobile(clipText)
            when {
                normalized != null -> {
                    editText.setText(normalized)
                    editText.setSelection(normalized.length)
                }
                allowNonMobileFallback -> {
                    editText.setText(clipText)
                    editText.setSelection(clipText.length)
                }
                else -> {
                    AppToast.makeText(ctx, R.string.paste_invalid_mobile, 0).show()
                }
            }
        }
    }
}
