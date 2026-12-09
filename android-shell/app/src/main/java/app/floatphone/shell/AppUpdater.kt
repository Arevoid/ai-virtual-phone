package app.floatphone.shell

import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** Public release feed. Never sends website cookies, API keys or chat data. */
class AppUpdater(private val activity: AppCompatActivity) {
    private val executor = Executors.newSingleThreadExecutor()
    private val busy = AtomicBoolean(false)
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS)
        .callTimeout(10, TimeUnit.MINUTES)
        .addNetworkInterceptor { chain ->
            val url = chain.request().url
            check(url.isHttps && url.host in setOf("github.com", "release-assets.githubusercontent.com", "objects.githubusercontent.com")) {
                "更新地址不受信任"
            }
            chain.proceed(chain.request())
        }.build()
    private var pendingApk: File? = null
    private var dialog: AlertDialog? = null
    @Volatile private var closed = false
    private val installPermission = activity.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val file = pendingApk
        pendingApk = null
        if (file != null && activity.packageManager.canRequestPackageInstalls()) launchInstaller(file)
        else toast("未允许安装更新，可以稍后重新检查更新")
    }
    private data class Release(val code: Long, val name: String, val url: String, val sha256: String, val notes: String)

    fun check(manual: Boolean) {
        if (BuildConfig.DEBUG) {
            if (manual) toast("测试包使用独立数据空间；请安装正式 APK 使用覆盖更新")
            return
        }
        if (!busy.compareAndSet(false, true)) { if (manual) toast("正在检查或下载更新，请稍候"); return }
        if (manual) toast("正在检查应用更新…")
        executor.execute {
            try {
                val url = "https://github.com/${BuildConfig.UPDATE_REPOSITORY}/releases/download/android-latest/latest.json?t=${System.currentTimeMillis()}"
                val release = client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                    if (response.code == 404) {
                        if (manual) toast("尚未发布新版 APK")
                        return@execute
                    }
                    check(response.isSuccessful) { "更新服务暂不可用（${response.code}）" }
                    val json = JSONObject(response.body?.string() ?: error("更新信息为空"))
                    val apkUrl = json.getString("apkUrl")
                    val uri = Uri.parse(apkUrl)
                    check(uri.scheme == "https" && uri.host == "github.com" && uri.userInfo == null &&
                        uri.path.orEmpty().startsWith("/${BuildConfig.UPDATE_REPOSITORY}/releases/download/")) { "更新下载地址不合法" }
                    val checksum = json.getString("sha256").lowercase()
                    check(checksum.matches(Regex("[a-f0-9]{64}"))) { "更新校验信息不合法" }
                    Release(json.getLong("versionCode"), json.getString("versionName"), apkUrl, checksum, json.optString("notes"))
                }
                if (release.code <= BuildConfig.VERSION_CODE) {
                    if (manual) toast("当前已是最新版本 v${BuildConfig.VERSION_NAME}")
                } else ui {
                    dialog = AlertDialog.Builder(activity).setTitle("发现新版本 v${release.name}")
                        .setMessage(release.notes.ifBlank { "有新的安卓应用版本可用。" } + "\n\n下载后由系统确认覆盖安装，保留本地数据。")
                        .setNegativeButton("稍后", null)
                        .setPositiveButton("下载更新") { _, _ -> download(release) }.show()
                }
            } catch (error: Exception) {
                if (manual) toast("检查更新失败：${error.message ?: "请稍后重试"}")
            } finally { busy.set(false) }
        }
    }

    private fun download(release: Release) {
        if (!busy.compareAndSet(false, true)) return
        val cancelled = AtomicBoolean(false)
        val progress = android.widget.ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100; isIndeterminate = true; setPadding(32, 24, 32, 24)
        }
        val call = client.newCall(Request.Builder().url(release.url).build())
        dialog = AlertDialog.Builder(activity).setTitle("正在下载 v${release.name}").setView(progress)
            .setNegativeButton("取消") { _, _ -> cancelled.set(true); call.cancel() }
            .setOnCancelListener { cancelled.set(true); call.cancel() }.show()
        executor.execute {
            val directory = File(activity.cacheDir, "updates").apply { mkdirs() }
            val partial = File(directory, "update.part")
            val apk = File(directory, "update.apk")
            try {
                call.execute().use { response ->
                    check(response.isSuccessful) { "下载失败（${response.code}）" }
                    val body = response.body ?: error("下载内容为空")
                    val length = body.contentLength()
                    check(length <= 256L * 1024 * 1024) { "更新文件过大" }
                    val digest = MessageDigest.getInstance("SHA-256")
                    body.byteStream().use { input -> partial.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var total = 0L
                        var lastProgress = -1
                        while (true) {
                            check(!cancelled.get()) { "已取消下载" }
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count
                            check(total <= 256L * 1024 * 1024) { "更新文件过大" }
                            digest.update(buffer, 0, count)
                            output.write(buffer, 0, count)
                            val percent = if (length > 0) (total * 100 / length).toInt() else 0
                            if (percent != lastProgress) {
                                lastProgress = percent
                                ui { progress.isIndeterminate = length <= 0; progress.progress = percent }
                            }
                        }
                    } }
                    check(digest.digest().joinToString("") { "%02x".format(it) } == release.sha256) { "文件校验失败，请重新下载" }
                }
                verifyPackage(partial, release.code)
                check(!cancelled.get()) { "已取消下载" }
                check(!apk.exists() || apk.delete()) { "无法替换旧更新文件" }
                check(partial.renameTo(apk)) { "无法保存更新文件" }
                ui { dialog?.dismiss(); requestInstall(apk) }
            } catch (error: Exception) {
                partial.delete()
                ui { dialog?.dismiss() }
                if (!cancelled.get()) toast("更新失败：${error.message ?: "请稍后重试"}")
            } finally { busy.set(false) }
        }
    }

    @Suppress("DEPRECATION")
    private fun verifyPackage(file: File, expectedCode: Long) {
        val pm = activity.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val archive = pm.getPackageArchiveInfo(file.absolutePath, flags) ?: error("APK 文件无效")
        val installed = pm.getPackageInfo(activity.packageName, flags)
        check(archive.packageName == activity.packageName) { "更新包属于其他应用" }
        val code = if (Build.VERSION.SDK_INT >= 28) archive.longVersionCode else archive.versionCode.toLong()
        check(code == expectedCode && code > BuildConfig.VERSION_CODE) { "更新版本不匹配" }
        fun certificates(info: PackageInfo): Set<String> {
            val signatures = if (Build.VERSION.SDK_INT >= 28) info.signingInfo?.apkContentsSigners else info.signatures
            return signatures.orEmpty().map {
                MessageDigest.getInstance("SHA-256").digest(it.toByteArray()).joinToString("") { byte -> "%02x".format(byte) }
            }.toSet()
        }
        val current = certificates(installed)
        check(current.isNotEmpty() && current == certificates(archive)) { "APK 签名不一致，无法覆盖更新" }
    }

    private fun requestInstall(file: File) {
        if (activity.packageManager.canRequestPackageInstalls()) { launchInstaller(file); return }
        dialog = AlertDialog.Builder(activity).setTitle("允许安装应用更新")
            .setMessage("请在系统页面允许本应用安装更新，然后返回继续。")
            .setNegativeButton("取消", null).setPositiveButton("去设置") { _, _ ->
                pendingApk = file
                runCatching { installPermission.launch(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${activity.packageName}"))) }
                    .onFailure { pendingApk = null; toast("无法打开安装权限设置") }
            }.show()
    }
    private fun launchInstaller(file: File) {
        runCatching {
            val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.updates", file)
            activity.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        }.onFailure { toast("无法打开系统安装器：${it.message}") }
    }
    private fun ui(block: () -> Unit) = activity.runOnUiThread {
        if (!closed && !activity.isFinishing && !activity.isDestroyed) block()
    }
    private fun toast(message: String) = ui { Toast.makeText(activity, message, Toast.LENGTH_LONG).show() }
    fun close() {
        closed = true
        dialog?.dismiss()
        client.dispatcher.cancelAll()
        executor.shutdownNow()
    }
}
