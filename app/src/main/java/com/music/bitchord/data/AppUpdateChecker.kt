package com.music.bitchord.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.music.bitchord.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Request
import java.io.File
import java.security.MessageDigest

/**
 * BitChord ships as a sideloaded APK off GitHub Releases rather than through
 * a store, so there's nothing to push an update notice on its own — this
 * polls the repo's "latest release" once per launch and compares its tag
 * against the running build.
 *
 * The update itself is also handled here: the release's `.apk` asset is
 * downloaded into the app's cache and handed to the system package installer,
 * so the whole round trip stays inside the app instead of bouncing out to a
 * browser.
 */
object AppUpdateChecker {

    data class UpdateInfo(
        val version: String,
        val releaseUrl: String,
        val apkUrl: String?,
        /** SHA-256 GitHub published for the asset, without the `sha256:` prefix. */
        val apkSha256: String? = null,
        val apkSize: Long? = null,
        /** The release's own Markdown body, shown as this update's "what's new". */
        val notes: String?,
    )

    internal data class UpdateAsset(
        val name: String,
        val url: String,
        val sha256: String?,
        val size: Long?,
    )

    internal data class ReleaseEntry(
        val version: String,
        val notes: String?,
        val release: JsonObject,
    )

    private const val CACHE_SUBDIR = "updates"

    private const val RELEASES_URL =
        "https://api.github.com/repos/NayanChavare/PrismTube/releases?per_page=50"

    private val json = Json { ignoreUnknownKeys = true }

    private val _available = MutableStateFlow<UpdateInfo?>(null)
    val available = _available.asStateFlow()

    /** Where this update's APK download currently stands, for the dialog's progress row. */
    sealed interface DownloadState {
        data object Idle : DownloadState
        data class Downloading(val fraction: Float) : DownloadState
        data class Ready(val file: File) : DownloadState
        data class Failed(val message: String) : DownloadState
    }

    private val _download = MutableStateFlow<DownloadState>(DownloadState.Idle)
    val download = _download.asStateFlow()

    /** Set from the UI thread when the user cancels; polled between network reads. */
    @Volatile
    private var downloadCancelled = false

    suspend fun check(context: Context? = null) = withContext(Dispatchers.IO) {
        context?.let {
            // Drop legacy cacheDir copies and any APK whose version is already installed.
            runCatching { File(it.cacheDir, CACHE_SUBDIR).deleteRecursively() }
            pruneInstalledOrIncomplete(it)
        }
        runCatching {
            val request = Request.Builder().url(RELEASES_URL).build()
            val body = Http.client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) null else response.body.string()
            } ?: return@runCatching
            val entries = json.parseToJsonElement(body).jsonArray
                .mapNotNull { it as? JsonObject }
                .filter { obj ->
                    obj["draft"]?.jsonPrimitive?.booleanOrNull != true &&
                        obj["prerelease"]?.jsonPrimitive?.booleanOrNull != true
                }
                .mapNotNull { obj ->
                    val tag = obj["tag_name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                    ReleaseEntry(
                        version = tag.removePrefix("v"),
                        notes = obj["body"]?.jsonPrimitive?.contentOrNull,
                        release = obj,
                    )
                }
            val latestEntry = entries.maxWithOrNull { a, b -> compareVersions(a.version, b.version) }
                ?: return@runCatching
            val latest = latestEntry.version
            if (isNewer(latest, BuildConfig.VERSION_NAME)) {
                val url = latestEntry.release["html_url"]?.jsonPrimitive?.contentOrNull ?: return@runCatching
                val asset = selectUpdateApk(
                    latestEntry.release,
                    Build.SUPPORTED_ABIS.toList(),
                    BuildConfig.UPDATE_APK_PREFIX,
                )
                val notes = combineReleaseNotes(
                    releases = entries,
                    installedVersion = BuildConfig.VERSION_NAME,
                    latestVersion = latest,
                ) ?: latestEntry.notes
                val info = UpdateInfo(
                    version = latest,
                    releaseUrl = url,
                    apkUrl = asset?.url,
                    apkSha256 = asset?.sha256,
                    apkSize = asset?.size,
                    notes = notes,
                )
                _available.value = info
                if (context != null) reconcileExistingApk(context, info)
            } else if (context != null) {
                updatesDir(context).deleteRecursively()
                _download.value = DownloadState.Idle
            }
        }
    }

    private fun updatesDir(context: Context): File = File(context.filesDir, CACHE_SUBDIR)

    /**
     * Frees installers for versions already running (or older) and partial temp files from
     * interrupted downloads, without deleting a valid pending update APK.
     */
    private fun pruneInstalledOrIncomplete(context: Context) {
        val dir = updatesDir(context)
        dir.listFiles()?.forEach { file ->
            val name = file.name
            if (name.endsWith(".part") || !name.startsWith("prismtube-") || !name.endsWith(".apk")) {
                file.delete()
                return@forEach
            }
            val fileVersion = name.removePrefix("prismtube-").removeSuffix(".apk")
            if (!isNewer(fileVersion, BuildConfig.VERSION_NAME)) {
                file.delete()
            }
        }
    }

    /**
     * Restores [DownloadState.Ready] if the matching update APK is already downloaded and verified,
     * and deletes any stale files for superseded versions.
     */
    private fun reconcileExistingApk(context: Context, info: UpdateInfo) {
        val dir = updatesDir(context)
        val expectedName = "prismtube-${info.version}.apk"
        dir.listFiles()?.forEach { file ->
            if (file.name != expectedName) file.delete()
        }
        val target = File(dir, expectedName)
        if (!target.isFile) return
        if (verifyApkFile(context, target, info) == null) {
            _download.value = DownloadState.Ready(target)
        } else {
            target.delete()
        }
    }

    suspend fun clearCache(context: Context) = withContext(Dispatchers.IO) {
        File(context.cacheDir, CACHE_SUBDIR).deleteRecursively()
        updatesDir(context).deleteRecursively()
    }

    /**
     * One release carries the phone app and the TV app, each as a universal
     * APK plus per-ABI splits:
     *
     *     BitChord-v1.8.apk     BitChord-v1.8_arm64-v8a.apk     ...
     *     BitChordTV-v1.8.apk   BitChordTV-v1.8_arm64-v8a.apk   ...
     *
     * so this app's APKs are the ones named with its own
     * [BuildConfig.UPDATE_APK_PREFIX] — "BitChord-" never matches a TV file,
     * since the prefix ends at the hyphen. The universal build (no `_ABI`
     * suffix) is taken first, as it installs anywhere; failing that, the split
     * for this device's ABI. A release with neither leaves
     * [UpdateInfo.apkUrl] null and the UI falls back to opening the releases
     * page.
     */
    /**
     * Pick this device's APK: its own ABI split first, then the universal file.
     * Every asset's published digest and size travel with it so the download
     * can be verified before the installer sees it.
     */
    internal fun selectUpdateApk(
        release: JsonObject,
        supportedAbis: List<String>,
        prefix: String,
    ): UpdateAsset? {
        val apks = release["assets"]?.jsonArray
            ?.mapNotNull { it as? JsonObject }
            ?.mapNotNull { asset ->
                val name = asset["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val url = asset["browser_download_url"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val ours = name.startsWith(prefix, ignoreCase = true) &&
                    name.endsWith(".apk", ignoreCase = true) &&
                    asset["state"]?.jsonPrimitive?.contentOrNull == "uploaded"
                if (!ours) return@mapNotNull null
                val digest = asset["digest"]?.jsonPrimitive?.contentOrNull
                    ?.removePrefix("sha256:")
                    ?.takeIf { it.length == 64 }
                val size = asset["size"]?.jsonPrimitive?.contentOrNull?.toLongOrNull()
                UpdateAsset(name, url, digest, size)
            }
            .orEmpty()

        supportedAbis.forEach { abi ->
            apks.firstOrNull { it.name.substringBeforeLast('.').endsWith("_$abi", ignoreCase = true) }
                ?.let { return it }
        }
        return apks.firstOrNull { asset ->
            asset.name.substringBeforeLast('.').substringAfter(prefix).none { it == '_' }
        }
    }

    /**
     * Streams the current update's APK into the app cache, reporting progress
     * through [download]. A finished file survives a cancelled dialog: until
     * the state is reset, "Install Now" comes straight back without a second
     * download.
     */
    suspend fun downloadApk(context: Context): Unit = withContext(Dispatchers.IO) {
        val info = _available.value ?: return@withContext
        val url = info.apkUrl ?: return@withContext
        downloadCancelled = false
        _download.value = DownloadState.Downloading(0f)

        runCatching {
            val dir = updatesDir(context).apply { mkdirs() }
            val expectedName = "prismtube-${info.version}.apk"
            val target = File(dir, expectedName)
            if (target.isFile && verifyApkFile(context, target, info) == null) {
                _download.value = DownloadState.Ready(target)
                return@withContext
            }
            // Drop stale files before streaming to a `.part` temp file so an interrupted run never leaves a fake-ready APK.
            dir.listFiles()?.forEach { it.delete() }
            val partFile = File(dir, "$expectedName.part")

            val request = Request.Builder().url(url).build()
            val digest = MessageDigest.getInstance("SHA-256")
            var readTotal = 0L
            Http.client.newCall(request).execute().use { response ->
                check(response.isSuccessful) { "Download failed: HTTP ${response.code}" }
                val body = response.body
                val total = body.contentLength().takeIf { it > 0 }

                body.byteStream().use { input ->
                    partFile.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            if (downloadCancelled) {
                                partFile.delete()
                                _download.value = DownloadState.Idle
                                return@withContext
                            }
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            digest.update(buffer, 0, read)
                            readTotal += read
                            total?.let {
                                _download.value =
                                    DownloadState.Downloading((readTotal.toFloat() / it).coerceIn(0f, 1f))
                            }
                        }
                    }
                }
            }
            val actual = digest.digest().joinToString("") { "%02x".format(java.util.Locale.ROOT, it) }
            val expectedSize = info.apkSize
            val archive = runCatching { context.packageManager.getPackageArchiveInfo(partFile.absolutePath, 0) }.getOrNull()
            val failure = when {
                expectedSize != null && readTotal != expectedSize -> "Downloaded APK size does not match the release"
                info.apkSha256 != null && !info.apkSha256.equals(actual, ignoreCase = true) ->
                    "Downloaded APK failed its SHA-256 check"
                !isExpectedPackage(archive?.packageName, context.packageName) ->
                    "Downloaded APK is not ${context.packageName}"
                else -> null
            }
            if (failure != null || !partFile.renameTo(target)) {
                partFile.delete()
                target.delete()
                error(failure ?: "Could not finalize downloaded APK")
            }
            _download.value = DownloadState.Ready(target)
        }.onFailure { error ->
            _download.value = if (downloadCancelled) {
                DownloadState.Idle
            } else {
                DownloadState.Failed(error.message ?: "Download failed")
            }
        }
    }

    private fun verifyApkFile(context: Context, file: File, info: UpdateInfo): String? {
        if (!file.isFile) return "Downloaded APK is missing"
        val expectedSize = info.apkSize
        if (expectedSize != null && file.length() != expectedSize) {
            return "Downloaded APK size does not match the release"
        }
        val expectedSha = info.apkSha256
        if (expectedSha != null && !expectedSha.equals(sha256Hex(file), ignoreCase = true)) {
            return "Downloaded APK failed its SHA-256 check"
        }
        val archive = runCatching { context.packageManager.getPackageArchiveInfo(file.absolutePath, 0) }.getOrNull()
        if (!isExpectedPackage(archive?.packageName, context.packageName)) {
            return "Downloaded APK is not ${context.packageName}"
        }
        return null
    }

    private fun sha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buf)
                if (read == -1) break
                digest.update(buf, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(java.util.Locale.ROOT, it) }
    }

    /** Stops an in-flight download; the next read loop sees this and bails. */
    fun cancelDownload() {
        downloadCancelled = true
    }

    /** Back to square one after a failure, so the dialog offers Download again. */
    fun resetDownload() {
        _download.value = DownloadState.Idle
    }

    /**
     * Hands a downloaded APK to the system installer.
     *
     * Sideloaded apps need the user's blessing per app ("install unknown apps");
     * without it the installer intent silently does nothing on most ROMs, so
     * the user is sent to that one switch first and taps Install again after.
     * Some TV builds have no such settings screen; there the installer is
     * launched anyway and shows its own "not allowed" prompt with a way in.
     */
    fun installApk(context: Context, file: File) {
        if (!file.isFile) {
            _download.value = DownloadState.Failed("Downloaded APK is no longer present; please download again")
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            val opened = runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES)
                        .setData(Uri.parse("package:${context.packageName}"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }.isSuccess
            if (opened) return
        }
        // Digest and size are checked before this point; also refuse an APK
        // that is a different package, which would otherwise hand the user a
        // silent failed install after a 100 MB download.
        //
        // Reported through the download state, never thrown: both the phone
        // and TV dialogs call this straight from a click handler, so an
        // exception here would crash the app (e.g. a dev build offered the
        // release package).
        val archive = runCatching { context.packageManager.getPackageArchiveInfo(file.absolutePath, 0) }.getOrNull()
        if (!isExpectedPackage(archive?.packageName, context.packageName)) {
            file.delete()
            _download.value = DownloadState.Failed("Downloaded APK is not ${context.packageName}")
            return
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        context.startActivity(
            Intent(Intent.ACTION_INSTALL_PACKAGE)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .putExtra(Intent.EXTRA_NOT_UNKNOWN_SOURCE, true)
                .putExtra(Intent.EXTRA_RETURN_RESULT, true)
                .addFlags(
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        Intent.FLAG_ACTIVITY_NEW_TASK,
                ),
        )
    }

    /** Whether a downloaded APK's package is the one installed; an unreadable archive is not. */
    internal fun isExpectedPackage(archivePackage: String?, ownPackage: String): Boolean =
        archivePackage != null && archivePackage == ownPackage

    /**
     * Parsed comparable version: [parts] covers `[major, minor, patch, hotfix]` (with trailing
     * `-hotfixN` / `-hfN` folded into the 4th segment), [stageRank] orders prerelease stages
     * (`alpha` = 0, `beta` = 1, `rc` = 2, other prerelease = 1, final/hotfix = 3), and [stageNum]
     * orders numbered builds within the same stage (e.g. `beta9` < `beta10`).
     */
    private data class ParsedVersion(
        val parts: List<Int>,
        val stageRank: Int,
        val stageNum: Int,
    )

    private fun parseVersion(raw: String): ParsedVersion {
        val cleaned = raw.trim().removePrefix("v").removePrefix("V")
        val dash = cleaned.indexOf('-')
        val baseStr = if (dash >= 0) cleaned.substring(0, dash) else cleaned
        val suffixStr = if (dash >= 0) cleaned.substring(dash + 1) else ""
        val rawParts = baseStr.split(".").map { it.toIntOrNull() ?: 0 }.toMutableList()
        while (rawParts.size < 3) rawParts.add(0)

        val tokens = if (suffixStr.isBlank()) emptyList() else suffixStr.split('-').filter { it.isNotBlank() }
        var hotfixNum = 0
        val preTokens = ArrayList<String>()
        for (token in tokens) {
            val low = token.lowercase(java.util.Locale.ROOT)
            val hfMatch = HOTFIX_TOKEN_REGEX.matchEntire(low)
            if (hfMatch != null) {
                hotfixNum = hfMatch.groupValues[1].toIntOrNull() ?: 1
            } else {
                preTokens += low
            }
        }
        val parts = if (hotfixNum > 0 && rawParts.size == 3) {
            rawParts + hotfixNum
        } else {
            rawParts
        }
        if (preTokens.isEmpty()) {
            return ParsedVersion(parts = parts, stageRank = 3, stageNum = 0)
        }
        val stageToken = preTokens.last()
        val stageRank = when {
            stageToken.startsWith("alpha") -> 0
            stageToken.startsWith("beta") -> 1
            stageToken.startsWith("rc") -> 2
            else -> 1
        }
        val stageNum = TRAILING_INT_REGEX.find(stageToken)?.value?.toIntOrNull() ?: 0
        return ParsedVersion(parts = parts, stageRank = stageRank, stageNum = stageNum)
    }

    /**
     * Merges release notes for every published version strictly newer than
     * [installedVersion] up to [latestVersion], newest first.
     */
    internal fun combineReleaseNotes(
        releases: List<ReleaseEntry>,
        installedVersion: String,
        latestVersion: String,
    ): String? {
        val inRange = releases
            .filter { entry ->
                isNewer(entry.version, installedVersion) &&
                    !isNewer(entry.version, latestVersion) &&
                    !entry.notes.isNullOrBlank()
            }
            .distinctBy { parseVersion(it.version) }
            .sortedWith { a, b -> compareVersions(b.version, a.version) }
        return when (inRange.size) {
            0 -> null
            1 -> inRange.first().notes?.trim()
            else -> inRange.joinToString("\n\n---\n\n") { entry ->
                "### v${entry.version.removePrefix("v")}\n\n${entry.notes?.trim().orEmpty()}"
            }
        }
    }

    private fun compareVersions(a: String, b: String): Int {
        val pa = parseVersion(a)
        val pb = parseVersion(b)
        for (i in 0 until maxOf(pa.parts.size, pb.parts.size)) {
            val x = pa.parts.getOrElse(i) { 0 }
            val y = pb.parts.getOrElse(i) { 0 }
            if (x != y) return x.compareTo(y)
        }
        if (pa.stageRank != pb.stageRank) return pa.stageRank.compareTo(pb.stageRank)
        return pa.stageNum.compareTo(pb.stageNum)
    }

    internal fun isNewer(latest: String, current: String): Boolean =
        compareVersions(latest, current) > 0

    private val HOTFIX_TOKEN_REGEX = Regex("^(?:hotfix|hf|patch)(\\d+)?$")
    private val TRAILING_INT_REGEX = Regex("\\d+$")
}
