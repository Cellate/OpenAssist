package com.openassist.app

import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri

object AppLaunchHelper {
    sealed class LaunchResult {
        data class Launched(val method: String, val clipboardSynced: Boolean) : LaunchResult()
        data class NotInstalled(val appName: String, val serviceId: String) : LaunchResult()
        object FallbackToWeb : LaunchResult()
    }

    fun launchNativeApp(
        context: Context,
        service: AiService,
        rawText: String?,
        files: List<Staged>
    ): LaunchResult {
        val pkg = service.packageName?.trim()?.takeIf { it.isNotEmpty() }
            ?: return LaunchResult.FallbackToWeb

        if (!AiServices.isAppInstalled(context, pkg)) {
            return LaunchResult.NotInstalled(service.name, service.id)
        }

        val cleanText = rawText?.trim()?.takeIf { it.isNotEmpty() }
        val clipboardSynced = ClipboardHelper.copyTextAndFiles(context, cleanText, files)

        // 1. If attachments (cropped image / staged files) exist, prioritize ACTION_SEND / ACTION_SEND_MULTIPLE
        if (files.isNotEmpty()) {
            val shareIntent = buildShareIntent(context, pkg, cleanText, files)
            if (tryStartResolvedIntent(context, shareIntent, pkg)) {
                return LaunchResult.Launched("share_files", clipboardSynced)
            }
        }

        // 2. If no attachments and deepLinkTemplate exists, try ACTION_VIEW within the target package
        if (files.isEmpty()) {
            val deepLink = service.getAppDeepLinkUri(cleanText ?: "")
            if (!deepLink.isNullOrBlank()) {
                val viewIntent = Intent(Intent.ACTION_VIEW, Uri.parse(deepLink)).apply {
                    setPackage(pkg)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                if (tryStartResolvedIntent(context, viewIntent, pkg)) {
                    return LaunchResult.Launched("deep_link", clipboardSynced)
                }
            }
        }

        // 3. If text query exists without files, try text/plain ACTION_SEND directly into the app
        if (files.isEmpty() && cleanText != null) {
            val textShareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                setPackage(pkg)
                putExtra(Intent.EXTRA_TEXT, cleanText)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (tryStartResolvedIntent(context, textShareIntent, pkg)) {
                return LaunchResult.Launched("share_text", clipboardSynced)
            }
        }

        // 4. Fail-safe fallback: Launch the target app's main launcher activity with clipboard pre-populated
        val launchIntent = try {
            context.packageManager.getLaunchIntentForPackage(pkg)?.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            }
        } catch (e: Exception) {
            null
        }
        if (launchIntent != null) {
            try {
                context.startActivity(launchIntent)
                return LaunchResult.Launched("launcher_clipboard", clipboardSynced)
            } catch (e: Exception) {
                // Fall through to web fallback
            }
        }

        return LaunchResult.FallbackToWeb
    }

    private fun buildShareIntent(
        context: Context,
        pkg: String,
        cleanText: String?,
        files: List<Staged>
    ): Intent {
        val allImages = files.all { it.isImage }
        val mime = when {
            allImages -> "image/*"
            files.size == 1 -> files.first().mime
            else -> "*/*"
        }

        val intent = if (files.size == 1) {
            Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, files.first().uri)
            }
        } else {
            val uris = ArrayList<Uri>(files.size)
            files.forEach { uris.add(it.uri) }
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = mime
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            }
        }

        intent.setPackage(pkg)
        if (cleanText != null) {
            intent.putExtra(Intent.EXTRA_TEXT, cleanText)
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)

        try {
            val clip = ClipData.newUri(context.contentResolver, "OpenAssist", files.first().uri)
            for (i in 1 until files.size) {
                clip.addItem(ClipData.Item(files[i].uri))
            }
            intent.clipData = clip
        } catch (e: Exception) {
            // Best-effort ClipData
        }

        for (f in files) {
            try {
                context.grantUriPermission(pkg, f.uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (e: Exception) {
                // Best-effort grant
            }
        }

        return intent
    }

    private fun tryStartResolvedIntent(context: Context, intent: Intent, pkg: String): Boolean {
        return try {
            val pm = context.packageManager
            val matches = pm.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
            val best = matches.firstOrNull { it.activityInfo?.packageName == pkg }
                ?: matches.firstOrNull()
            if (best?.activityInfo != null) {
                val explicit = Intent(intent).apply {
                    component = ComponentName(best.activityInfo.packageName, best.activityInfo.name)
                }
                context.startActivity(explicit)
                true
            } else if (intent.resolveActivity(pm) != null) {
                context.startActivity(intent)
                true
            } else {
                false
            }
        } catch (e: Exception) {
            false
        }
    }
}
