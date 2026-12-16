package com.openassist.app

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri

object ClipboardHelper {
    fun copyText(context: Context, text: String, label: String = "OpenAssist"): Boolean {
        return try {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText(label, text))
            true
        } catch (e: Exception) {
            false
        }
    }

    fun copy(context: Context, s: Staged, label: String = "OpenAssist"): Boolean {
        return try {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val desc = ClipDescription(label, arrayOf(s.mime))
            cm.setPrimaryClip(ClipData(desc, ClipData.Item(s.uri)))
            true
        } catch (e: Exception) {
            false
        }
    }

    fun saveAndCopy(context: Context, bitmap: Bitmap): Staged? {
        val s = StagedFiles.stageBitmap(context, bitmap) ?: return null
        StagedFiles.lastSelection = s
        return if (copy(context, s)) s else null
    }

    fun copyTextAndFiles(context: Context, text: String?, files: List<Staged>): Boolean {
        return try {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val cleanText = text?.trim().orEmpty()
            if (files.isNotEmpty()) {
                val mimes = mutableListOf<String>()
                files.map { it.mime }.distinct().forEach { mimes.add(it) }
                if (cleanText.isNotEmpty()) {
                    mimes.add(ClipDescription.MIMETYPE_TEXT_PLAIN)
                }
                val desc = ClipDescription("OpenAssist", mimes.toTypedArray())
                val clip = ClipData(desc, ClipData.Item(files.first().uri))
                for (i in 1 until files.size) {
                    clip.addItem(ClipData.Item(files[i].uri))
                }
                if (cleanText.isNotEmpty()) {
                    clip.addItem(ClipData.Item(cleanText))
                }
                cm.setPrimaryClip(clip)
                true
            } else if (cleanText.isNotEmpty()) {
                cm.setPrimaryClip(ClipData.newPlainText("OpenAssist", cleanText))
                true
            } else {
                false
            }
        } catch (e: Exception) {
            if (files.isNotEmpty()) {
                copy(context, files.first())
            } else if (!text.isNullOrBlank()) {
                copyText(context, text)
            } else {
                false
            }
        }
    }

    fun copyImage(context: Context, bitmap: Bitmap): Boolean {
        return saveAndCopy(context, bitmap) != null
    }

    fun clipboardFileUris(context: Context): List<Uri> {
        return try {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clip = cm.primaryClip ?: return emptyList()
            val desc = clip.description
            val isText = desc.mimeTypeCount > 0 &&
                (0 until desc.mimeTypeCount).all { desc.getMimeType(it).startsWith("text/") }
            if (isText) return emptyList()
            (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).uri }
        } catch (e: Exception) {
            emptyList()
        }
    }
}
