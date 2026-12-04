package com.example.util

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.core.net.toUri
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

enum class SocialChannel(
    val displayName: String,
    val packageName: String?,
    val secondaryPackage: String? = null
) {
    WHATSAPP("WhatsApp", "com.whatsapp", "com.whatsapp.w4b"),
    FACEBOOK("Facebook", "com.facebook.katana"),
    INSTAGRAM("Instagram", "com.instagram.android"),
    TELEGRAM("Telegram", "org.telegram.messenger"),
    TWITTER("X / Twitter", "com.twitter.android"),
    SYSTEM_SHEET("More Apps", null)
}

object ShareAndInstallHelper {

    const val PORTAL_HOME_URL = "https://younismobileshahdara.blogspot.com/p/example2.html?m=0"

    fun copyToClipboard(context: Context, label: String, text: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    fun shareText(
        context: Context,
        message: String,
        url: String,
        channel: SocialChannel = SocialChannel.SYSTEM_SHEET
    ): String? {
        val composed = if (message.isBlank()) url else "$message\n\n$url"
        val baseIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.app_name))
            putExtra(Intent.EXTRA_TEXT, composed)
        }

        val targetPackage = resolveInstalledPackage(context, channel.packageName, channel.secondaryPackage)
        if (channel != SocialChannel.SYSTEM_SHEET && targetPackage != null) {
            val targetedIntent = Intent(baseIntent).apply {
                setPackage(targetPackage)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val started = runCatching {
                context.startActivity(targetedIntent)
                true
            }.getOrDefault(false)
            if (started) return null
        }

        val chooser = Intent.createChooser(baseIntent, "Share via").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(chooser) }

        return if (channel != SocialChannel.SYSTEM_SHEET && targetPackage == null) {
            context.getString(R.string.toast_app_not_installed, channel.displayName)
        } else {
            null
        }
    }

    suspend fun shareAppApk(context: Context): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val sourceApk = File(context.applicationInfo.sourceDir)
            require(sourceApk.exists()) { "Source APK file not accessible" }

            val shareDir = File(context.cacheDir, "shared_apk").apply { mkdirs() }
            val outApk = File(shareDir, "Younis_Mobile.apk")
            sourceApk.inputStream().use { input ->
                outApk.outputStream().use { output ->
                    input.copyTo(output)
                }
            }

            val authority = "${context.packageName}.fileprovider"
            val apkUri = FileProvider.getUriForFile(context, authority, outApk)

            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/vnd.android.package-archive"
                putExtra(Intent.EXTRA_STREAM, apkUri)
                putExtra(Intent.EXTRA_SUBJECT, "Install Younis Mobile App")
                putExtra(
                    Intent.EXTRA_TEXT,
                    "Install the Younis Mobile Shahdara app or visit: $PORTAL_HOME_URL"
                )
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }

            withContext(Dispatchers.Main) {
                val chooser = Intent.createChooser(shareIntent, "Share Younis Mobile APK").apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(chooser)
            }
        }
    }

    fun requestPinHomeShortcut(context: Context): Boolean {
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(context)) {
            return false
        }
        val launchIntent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = PORTAL_HOME_URL.toUri()
        }
        val shortcut = ShortcutInfoCompat.Builder(context, "younis_mobile_portal_shortcut")
            .setShortLabel(context.getString(R.string.app_name))
            .setLongLabel("${context.getString(R.string.app_name)} Portal")
            .setIcon(IconCompat.createWithResource(context, R.mipmap.ic_launcher))
            .setIntent(launchIntent)
            .build()
        return ShortcutManagerCompat.requestPinShortcut(context, shortcut, null)
    }

    fun openExternalUri(context: Context, url: String): Boolean {
        return runCatching {
            val uri = Uri.parse(url)
            val intent = if (url.startsWith("intent://", ignoreCase = true)) {
                Intent.parseUri(url, Intent.URI_INTENT_SCHEME)
            } else {
                Intent(Intent.ACTION_VIEW, uri)
            }
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        }.getOrElse {
            if (url.startsWith("intent://", ignoreCase = true)) {
                runCatching {
                    val parsed = Intent.parseUri(url, Intent.URI_INTENT_SCHEME)
                    val fallback = parsed.getStringExtra("browser_fallback_url")
                    if (!fallback.isNullOrBlank()) {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, fallback.toUri())
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                        true
                    } else {
                        false
                    }
                }.getOrDefault(false)
            } else {
                false
            }
        }
    }

    fun isSocialOrExternalUri(url: String): Boolean {
        val lower = url.lowercase()
        if (lower.startsWith("tel:") ||
            lower.startsWith("mailto:") ||
            lower.startsWith("sms:") ||
            lower.startsWith("geo:") ||
            lower.startsWith("whatsapp:") ||
            lower.startsWith("tg:") ||
            lower.startsWith("fb:") ||
            lower.startsWith("instagram:") ||
            lower.startsWith("intent:") ||
            lower.startsWith("market:")
        ) {
            return true
        }
        val host = runCatching { Uri.parse(lower).host.orEmpty() }.getOrDefault("")
        return host.contains("wa.me") ||
            host.contains("api.whatsapp.com") ||
            host.contains("chat.whatsapp.com") ||
            host.contains("t.me") ||
            host.contains("play.google.com") ||
            host.endsWith("facebook.com") ||
            host.endsWith("fb.com") ||
            host.endsWith("instagram.com") ||
            host.endsWith("youtube.com") ||
            host.endsWith("youtu.be")
    }

    private fun resolveInstalledPackage(
        context: Context,
        primary: String?,
        secondary: String?
    ): String? {
        val candidates = listOfNotNull(primary, secondary)
        for (pkg in candidates) {
            if (isPackageInstalled(context, pkg)) return pkg
        }
        return null
    }

    private fun isPackageInstalled(context: Context, packageName: String): Boolean {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    packageName,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(packageName, 0)
            }
            true
        }.getOrDefault(false)
    }
}
