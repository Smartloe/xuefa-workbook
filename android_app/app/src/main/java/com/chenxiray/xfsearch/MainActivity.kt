package com.chenxiray.xfsearch

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.provider.Settings
import org.json.JSONObject
import java.io.FileInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.School
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import kotlin.math.min
import android.os.Bundle
import android.os.SystemClock
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.Text as MlText
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import java.io.InputStream
import java.text.Normalizer
import java.util.concurrent.atomic.AtomicBoolean
import java.util.Locale

class MainActivity : ComponentActivity() {
    private lateinit var recognizer: TextRecognizer
    private val bankReady = AtomicBoolean(false)
    private val cameraRequest = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val splashStart = SystemClock.uptimeMillis()
        splashScreen.setKeepOnScreenCondition {
            val elapsed = SystemClock.uptimeMillis() - splashStart
            elapsed < 600 || (!bankReady.get() && elapsed < 1500)
        }
        splashScreen.setOnExitAnimationListener { provider ->
            provider.iconView.animate()
                .scaleX(1.12f)
                .scaleY(1.12f)
                .alpha(0f)
                .setDuration(220)
                .withEndAction { provider.remove() }
                .start()
        }

        recognizer = TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
        cameraRequest.value = intent?.getBooleanExtra("open_camera", false) == true
        setContent {
            XFTheme {
                XFApp(recognizer, cameraRequest = cameraRequest, onBankReady = { bankReady.set(true) })
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        cameraRequest.value = intent.getBooleanExtra("open_camera", false)
    }

    override fun onDestroy() {
        recognizer.close()
        super.onDestroy()
    }
}

private data class OcrLine(val text: String, val x: Float, val y: Float)
private data class Parsed(val stem: String, val options: List<String>)
private data class BatchItem(val name: String, val stem: String, val answer: String, val confidence: Int, val type: String = "")
private data class PracticeState(
    val bankId: Int = 0,
    val mode: Int = 0,
    val questionIds: List<Int> = emptyList(),
    val index: Int = 0,
    val selected: Set<String> = emptySet(),
    val answered: Boolean = false,
    val correct: Int = 0,
    val wrongIds: List<Int> = emptyList(),
    val finished: Boolean = false,
    val remaining: Int = 60,
    val elapsed: Int = 0,
    val paused: Boolean = false,
    val started: Boolean = false,
    val examAnswers: List<String> = emptyList(),
    val examStatus: List<Int> = emptyList(),
)

private data class UiState(
    val loading: Boolean = false,
    val status: String = "正在加载题库…",
    val results: List<Searcher.Result> = emptyList(),
    val queryOptions: List<String> = emptyList(),
    val ocrStem: String? = null,
    val repoHits: List<RepoIndex.Hit> = emptyList(),
)

private val NUM_PREFIX = Regex("""^(?:第\s*)?\d{1,3}\s*(?:题\s*[.、:：]?|[、)）．.]|[:：])\s*""")
private val OPT_LABEL = Regex("""^[^A-Za-z0-9一-鿿]*([A-Fa-f])\s*[、.．:：)）]\s*(.*)$""")
private val BOOL_OPT = Regex("""^(正确|错误|对|错|√|×|✓|✗)$""")
private val NOISE_RE = Regex(
    """^(?:正确|错误)\s*\d*$|^\d+\s*/\s*\d+$|^美团.*$|^在长沙.*$|^\d{1,2}:\d{2}.*$""" +
        """|^\d+%$|^[\d.]+\s*[KMG]?/s.*$|^[•·\-—\s]+$|^[0ロx×\s]+$|^图\s*\d+\s*[:：]?$"""
)
private val NOISE_WORDS = setOf(
    "顺序练习", "模拟考试", "错题复习", "收藏练习", "首页", "我的", "收藏",
    "单选", "多选", "判断", "美团", "立即查看", "美团广告", "广告",
    "立即预约", "立即购买", "立即下载", "了解详情", "跳过",
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun XFApp(
    recognizer: TextRecognizer,
    cameraRequest: MutableState<Boolean>,
    onBankReady: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    var bank by remember { mutableStateOf<List<Question>>(emptyList()) }
    var repoIndex by remember { mutableStateOf<RepoIndex?>(null) }
    var bankLoading by remember { mutableStateOf(true) }
    var mode by remember { mutableIntStateOf(0) }
    var screen by remember { mutableIntStateOf(0) }
    val store = remember { Store(context) }
    var dataVersion by remember { mutableIntStateOf(0) }
    var fontScale by remember { mutableFloatStateOf(store.fontScale()) }
    var practice by remember { mutableStateOf(PracticeState()) }
    var autoUpdateCheck by remember { mutableStateOf(store.autoUpdateCheck()) }
    var updateInfo by remember { mutableStateOf<UpdateInfo?>(null) }
    var updateDialog by remember { mutableStateOf(false) }
    var updateDownloading by remember { mutableStateOf(false) }
    var updateProgress by remember { mutableStateOf("") }
    var bankChecking by remember { mutableStateOf(false) }
    var bankStatus by remember { mutableStateOf("") }
    var bankSource by remember { mutableStateOf(Db.bankSource(context)) }
    val appVersionName = remember {
        try {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: ""
        } catch (_: Exception) {
            ""
        }
    }
    val activity = context as? ComponentActivity
    DisposableEffect(activity) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && practice.started && !practice.finished && !practice.paused) {
                practice = practice.copy(paused = true)
            }
        }
        activity?.lifecycle?.addObserver(observer)
        onDispose { activity?.lifecycle?.removeObserver(observer) }
    }
    var question by remember { mutableStateOf("") }
    var options by remember { mutableStateOf(listOf("", "", "", "")) }
    var ui by remember { mutableStateOf(UiState()) }
    var hasSearched by remember { mutableStateOf(false) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var cropBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var batchUris by remember { mutableStateOf<List<Uri>>(emptyList()) }

    fun showError(message: String) {
        scope.launch { snackbar.showSnackbar(message) }
    }

    fun checkForUpdates(silent: Boolean) {
        scope.launch {
            if (!silent) ui = ui.copy(status = "正在检查更新…")
            val info = withContext(Dispatchers.IO) { fetchUpdateInfo() }
            val current = try {
                context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode.toInt()
            } catch (_: Exception) {
                0
            }
            if (info == null) {
                if (!silent) {
                    ui = ui.copy(status = "检查更新失败")
                    showError("检查更新失败，请检查网络")
                }
                return@launch
            }
            if (info.versionCode > current) {
                updateInfo = info
                updateDialog = true
                ui = ui.copy(status = "发现新版本 ${info.versionName}")
            } else if (!silent) {
                ui = ui.copy(status = "已是最新版本")
                showError("已是最新版本")
            }
        }
    }

    fun downloadAndInstall(info: UpdateInfo) {
        updateDownloading = true
        updateProgress = "准备下载…"
        scope.launch {
            val file = downloadApk(context, info) { msg ->
                withContext(Dispatchers.Main) { updateProgress = msg }
            }
            if (file == null) {
                updateDownloading = false
                updateProgress = "下载失败"
                showError("下载失败，请检查网络")
                return@launch
            }
            val ok = withContext(Dispatchers.IO) { verifyUpdateApk(context, file, info) }
            if (!ok) {
                file.delete()
                updateDownloading = false
                updateProgress = "安装包校验失败"
                showError("安装包校验失败，已取消")
                return@launch
            }
            updateDownloading = false
            if (!context.packageManager.canRequestPackageInstalls()) {
                updateDialog = false
                showError("请允许安装未知应用后重试")
                context.startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:${context.packageName}"),
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
                return@launch
            }
            updateDialog = false
            val uri = FileProvider.getUriForFile(
                context,
                context.packageName + ".fileprovider",
                file,
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    suspend fun reloadBank(): Boolean {
        val list = withContext(Dispatchers.IO) { Db.load(context) }
        if (list.isEmpty()) return false
        withContext(Dispatchers.Default) { Searcher.prepare(list) }
        bank = list
        dataVersion++
        bankSource = Db.bankSource(context)
        return true
    }

    fun checkBankUpdate(silent: Boolean) {
        if (bankChecking) return
        bankChecking = true
        scope.launch {
            var gzFile: File? = null
            var dbFile: File? = null
            try {
                val source = Db.bankSource(context)
                if (source == "imported") {
                    bankStatus = "当前题库：自定义导入 · 未检查官方更新"
                    if (!silent) showError("当前为自定义题库，未检查官方更新")
                    return@launch
                }
                val debuggable =
                    (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
                if (!silent) bankStatus = "正在检查题库更新…"
                val urls = if (debuggable) {
                    val test = context.getSharedPreferences("xf", Context.MODE_PRIVATE)
                        .getString("bank_test_base_url", "").orEmpty()
                    if (test.isNotBlank()) listOf(test) else bankJsonUrls()
                } else {
                    bankJsonUrls()
                }
                val info = withContext(Dispatchers.IO) {
                    BankUpdater.fetchBankInfo(*urls.toTypedArray())
                }
                if (info == null) {
                    if (!silent) {
                        bankStatus = "检查题库更新失败"
                        showError("检查题库更新失败，请检查网络")
                    }
                    return@launch
                }
                if (!debuggable && (!BankUpdater.isHttpsUrl(info.dbUrl)
                            || (info.mirrorUrl.isNotBlank()
                                && !BankUpdater.isHttpsUrl(info.mirrorUrl)))) {
                    throw Exception("题库地址不是 HTTPS")
                }
                val installed = Db.installedBankVersion(context)
                val assetVersion = Db.assetBankVersion(context)
                if (!BankUpdater.isNewer(info, installed, assetVersion, source)) {
                    bankStatus = "题库已是最新 · " +
                        bankStatusText(bank.size, source, installed)
                    if (!silent) showError("题库已是最新")
                    return@launch
                }
                val dir = File(context.cacheDir, "bank_update")
                val gz = withContext(Dispatchers.IO) {
                    dir.mkdirs()
                    val dst = File(dir, "search.db.gz")
                    val candidates = listOf(info.dbUrl, info.mirrorUrl)
                        .filter { it.isNotBlank() }
                    var last: Exception? = null
                    for (u in candidates) {
                        try {
                            return@withContext BankUpdater.download(
                                u, dst, 30L * 1024 * 1024)
                        } catch (e: Exception) {
                            last = e
                        }
                    }
                    throw last ?: Exception("没有可用的题库下载地址")
                }
                gzFile = gz
                val db = withContext(Dispatchers.IO) {
                    BankUpdater.prepareDatabase(gz, info.sha256, info.count,
                        object : BankUpdater.DbVerifier {
                            override fun verify(db: File, expectedCount: Int): Boolean =
                                Db.validateDatabase(db, expectedCount)
                        })
                }
                dbFile = db
                val ok = withContext(Dispatchers.IO) {
                    Db.installRemoteDatabase(context, db, info.version, info.sha256)
                }
                if (!ok) {
                    throw Exception(
                        if (Db.bankSource(context) == "imported")
                            "当前为自定义题库，已取消更新"
                        else "题库写入失败"
                    )
                }
                if (!practice.started) {
                    if (reloadBank()) {
                        bankStatus = "题库已更新 · " +
                            bankStatusText(bank.size, "remote", info.version)
                        if (!silent) showError("题库已更新")
                    } else {
                        bankStatus = "题库已更新，但加载失败，请重启应用"
                        if (!silent) showError(bankStatus)
                    }
                } else {
                    bankStatus = "题库已更新，下次启动生效"
                    if (!silent) showError(bankStatus)
                }
            } catch (e: Exception) {
                if (!silent) {
                    bankStatus = "题库更新失败"
                    showError("题库更新失败：${e.message ?: "网络或校验错误"}")
                }
            } finally {
                runCatching { dbFile?.delete() }
                runCatching { gzFile?.delete() }
                bankChecking = false
            }
        }
    }

    fun restoreAssetBank() {
        if (bankChecking) return
        bankChecking = true
        scope.launch {
            try {
                val ok = withContext(Dispatchers.IO) { Db.restoreAsset(context) }
                if (ok && reloadBank()) {
                    bankStatus = "已恢复内置题库 · " +
                        bankStatusText(bank.size, "asset", Db.installedBankVersion(context))
                    showError("已恢复内置题库")
                } else if (ok) {
                    bankStatus = "已恢复内置题库，但加载失败，请重启应用"
                    showError(bankStatus)
                } else {
                    showError("恢复内置题库失败")
                }
            } finally {
                bankChecking = false
            }
        }
    }

    fun runSearch(stem: String, opts: List<String>, fromImage: Boolean) {
        if (bank.isEmpty()) {
            ui = ui.copy(status = "题库加载中，请稍候")
            return
        }
        ui = ui.copy(loading = true, status = "检索中…")
        scope.launch {
            val results = withContext(Dispatchers.Default) {
                Searcher.search(bank, stem, opts, 6)
            }
            val repo = repoIndex
            val hits = if (repo != null && (results.isEmpty() || results.first().confidence < 45)) {
                withContext(Dispatchers.IO) { repo.lookup(stem, opts) }
            } else {
                emptyList()
            }
            hasSearched = true
            ui = ui.copy(
                loading = false,
                results = results,
                queryOptions = opts,
                repoHits = hits,
                status = when {
                    results.isEmpty() && hits.isNotEmpty() -> "仓库索引命中 ${hits.size} 条"
                    results.isEmpty() -> "没有匹配题目"
                    hits.isNotEmpty() -> "命中 ${results.size} 条 · 仓库索引 ${hits.size} 条"
                    fromImage -> "命中 ${results.size} 条 · 本地 OCR"
                    else -> "命中 ${results.size} 条"
                }
            )
            store.addHistory(stem, opts, results.firstOrNull()?.q)
            dataVersion++
        }
    }

    fun runOcr(bitmap: Bitmap) {
        ui = ui.copy(loading = true, status = "正在识别文字…")
        val image = InputImage.fromBitmap(bitmap, 0)
        recognizer.process(image)
            .addOnSuccessListener { vision ->
                val w = bitmap.width.coerceAtLeast(1).toFloat()
                val h = bitmap.height.coerceAtLeast(1).toFloat()
                val lines = mutableListOf<OcrLine>()
                for (block in vision.textBlocks) {
                    for (line in block.lines) {
                        val rect = line.boundingBox
                        val x = if (rect == null) 0.5f else rect.centerX() / w
                        val y = if (rect == null) 0.5f else rect.centerY() / h
                        lines.add(OcrLine(line.text, x, y))
                    }
                }
                val parsed = parseScreen(lines)
                var stem = parsed.stem
                if (stem.isBlank() && parsed.options.isEmpty()) {
                    stem = vision.text.replace(Regex("\\s+"), " ").trim()
                }
                val preview = if (stem.length > 42) stem.take(42) + "…" else stem
                ui = ui.copy(ocrStem = stem, status = "识别：$preview")
                bitmap.recycle()
                runSearch(stem, parsed.options, true)
            }
            .addOnFailureListener { e ->
                bitmap.recycle()
                ui = ui.copy(loading = false, status = "识别失败：${e.message}")
            }
    }

    fun processUri(uri: Uri, autoOcr: Boolean = false) {
        ui = ui.copy(loading = true, status = "正在读取图片…")
        scope.launch {
            val bitmap = withContext(Dispatchers.IO) { decodeBitmap(context, uri, 1600) }
            if (bitmap == null) {
                ui = ui.copy(loading = false, status = "图片读取失败")
                showError("无法读取图片")
            } else if (autoOcr) {
                // 相机拍完直接识别，省掉一次裁剪确认点击
                runOcr(bitmap)
            } else {
                cropBitmap = bitmap
            }
        }
    }

    fun importPack(uri: Uri) {
        if (bankChecking) {
            showError("题库检查中，请稍后再导入")
            return
        }
        scope.launch {
            ui = ui.copy(loading = true, status = "正在导入题库…")
            val ok = withContext(Dispatchers.IO) { ImportPack.import(context, uri) }
            if (ok) {
                val list = withContext(Dispatchers.IO) { Db.load(context) }
                if (list.isNotEmpty()) {
                    withContext(Dispatchers.Default) { Searcher.prepare(list) }
                }
                bank = list
                dataVersion++
                bankSource = Db.bankSource(context)
                bankStatus = bankStatusText(
                    list.size, bankSource, Db.installedBankVersion(context))
                ui = ui.copy(loading = false, status = "题库已更新 · ${list.size} 题")
                showError("题库导入成功")
            } else {
                ui = ui.copy(loading = false, status = "导入失败")
                showError("导入失败：文件格式不正确")
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importPack(uri)
    }

    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val uri = pendingCameraUri
        pendingCameraUri = null
        if (ok && uri != null) {
            processUri(uri, autoOcr = true)
        } else if (uri != null) {
            runCatching { context.contentResolver.delete(uri, null, null) }
        }
    }

    val albumLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) processUri(uri)
    }
    val batchLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        if (uris.isNotEmpty()) batchUris = uris
    }

    fun takePhoto() {
        val uri = createCameraUri(context)
        if (uri == null) {
            showError("无法创建照片文件")
            return
        }
        pendingCameraUri = uri
        try {
            cameraLauncher.launch(uri)
        } catch (e: Exception) {
            pendingCameraUri = null
            runCatching { context.contentResolver.delete(uri, null, null) }
            showError("无法打开相机：${e.message}")
        }
    }

    LaunchedEffect(bankLoading, cameraRequest.value) {
        if (!bankLoading && cameraRequest.value) {
            cameraRequest.value = false
            takePhoto()
        }
    }

    LaunchedEffect(Unit) {
        val list = withContext(Dispatchers.IO) { Db.load(context) }
        bank = list
        if (list.isNotEmpty()) {
            withContext(Dispatchers.Default) { Searcher.prepare(list) }
        }
        repoIndex = withContext(Dispatchers.IO) { RepoIndex.open(context) }
        bankLoading = false
        bankSource = Db.bankSource(context)
        bankStatus = bankStatusText(
            list.size, bankSource, Db.installedBankVersion(context))
        ui = ui.copy(status = if (list.isEmpty()) "题库加载失败" else "题库已加载 · ${list.size} 题")
        onBankReady()
        if (store.autoUpdateCheck()) {
            checkForUpdates(true)
            if (!bankAutoChecked) {
                bankAutoChecked = true
                checkBankUpdate(true)
            }
        }
    }

    LaunchedEffect(practice.started, practice.finished, practice.paused, practice.mode, practice.answered) {
        if (practice.started && !practice.finished && !practice.paused &&
            (practice.mode != 2 || !practice.answered)) {
            while (true) {
                delay(1000)
                val p = practice
                if (!p.started || p.finished || p.paused || (p.mode == 2 && p.answered)) break
                practice = if (p.mode == 2) {
                    if (p.remaining > 1) {
                        p.copy(remaining = p.remaining - 1, elapsed = p.elapsed + 1)
                    } else {
                        val q = bank.firstOrNull { it.id == p.questionIds.getOrNull(p.index) }
                        val correctLetters = (q?.answer ?: "").uppercase(Locale.ROOT)
                            .filter { it in 'A'..'F' }.map { it.toString() }.toSet()
                        val answer = p.selected.sorted().joinToString("")
                        val status = when {
                            q == null || p.selected.isEmpty() -> 0
                            p.selected == correctLetters -> 1
                            else -> 2
                        }
                        val answers = p.examAnswers.toMutableList()
                        val statuses = p.examStatus.toMutableList()
                        if (p.index in answers.indices) answers[p.index] = answer
                        if (p.index in statuses.indices) statuses[p.index] = status
                        var correct = p.correct
                        var wrong = p.wrongIds
                        if (status == 1) correct += 1
                        if (status == 2 && q != null) {
                            if (q.id !in wrong) wrong = wrong + q.id
                            store.addWrong(q.id)
                            dataVersion++
                        }
                        if (p.index + 1 >= p.questionIds.size) {
                            p.copy(
                                finished = true,
                                remaining = 0,
                                elapsed = p.elapsed + 1,
                                correct = correct,
                                wrongIds = wrong,
                                examAnswers = answers,
                                examStatus = statuses,
                            )
                        } else {
                            p.copy(
                                index = p.index + 1,
                                selected = emptySet(),
                                answered = false,
                                remaining = 60,
                                elapsed = p.elapsed + 1,
                                correct = correct,
                                wrongIds = wrong,
                                examAnswers = answers,
                                examStatus = statuses,
                            )
                        }
                    }
                } else {
                    p.copy(elapsed = p.elapsed + 1)
                }
            }
        }
    }
    LaunchedEffect(screen) {
        if (screen != 1 && practice.started && !practice.finished && !practice.paused) {
            practice = practice.copy(paused = true)
        }
    }

    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(snackbar) },
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                    NavigationBarItem(
                        selected = screen == 0,
                        onClick = { screen = 0 },
                        icon = { Icon(Icons.Outlined.Search, null) },
                        label = { Text("搜题") },
                    )
                    NavigationBarItem(
                        selected = screen == 1,
                        onClick = { screen = 1 },
                        icon = { Icon(Icons.Outlined.School, null) },
                        label = { Text("练习") },
                    )
                    NavigationBarItem(
                        selected = screen == 2,
                        onClick = { screen = 2 },
                        icon = { Icon(Icons.Outlined.Person, null) },
                        label = { Text("我的") },
                    )
                    NavigationBarItem(
                        selected = screen == 3,
                        onClick = { screen = 3 },
                        icon = { Icon(Icons.Outlined.Settings, null) },
                        label = { Text("设置") },
                    )
                }
            },
        ) { padding ->
            if (screen == 0) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(padding),
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 30.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    item { Header(bank.size, bankLoading) }
                    item {
                        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                            SegmentedButton(
                                selected = mode == 0,
                                onClick = { mode = 0 },
                                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                                icon = { Icon(Icons.Outlined.PhotoCamera, null, Modifier.size(18.dp)) },
                                label = { Text("拍照") },
                            )
                            SegmentedButton(
                                selected = mode == 1,
                                onClick = { mode = 1 },
                                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                                icon = { Icon(Icons.Outlined.Keyboard, null, Modifier.size(18.dp)) },
                                label = { Text("文字") },
                            )
                        }
                    }
                    item {
                        Crossfade(targetState = mode, animationSpec = tween(180), label = "mode") { t ->
                            if (t == 0) {
                                PhotoPanel(
                                    enabled = !ui.loading,
                                    onCamera = ::takePhoto,
                                    onAlbum = { albumLauncher.launch("image/*") },
                                    onBatch = { batchLauncher.launch("image/*") },
                                )
                            } else {
                                TextPanel(
                                    question = question,
                                    options = options,
                                    enabled = !ui.loading,
                                    onQuestion = { question = it },
                                    onOption = { index, value ->
                                        options = options.toMutableList().also { it[index] = value }
                                    },
                                    onSearch = {
                                        val stem = question.trim()
                                        val opts = options.map { it.trim() }.filter { it.isNotEmpty() }
                                        if (stem.isEmpty() && opts.isEmpty()) {
                                            showError("请输入题干或选项")
                                        } else {
                                            runSearch(stem, opts, false)
                                        }
                                    },
                                )
                            }
                        }
                    }
                    item { StatusBlock(ui, bankLoading) }
                    if (hasSearched && ui.results.isEmpty() && ui.repoHits.isEmpty() && !ui.loading) {
                        item { EmptyState() }
                    }
                    items(ui.results, key = { it.q.id }) { result ->
                        ResultCard(result, ui.queryOptions, store, dataVersion) { dataVersion++ }
                    }
                    if (ui.repoHits.isNotEmpty()) {
                        item { RepoCard(ui.repoHits) }
                    }
                }
            } else if (screen == 1) {
                PracticeScreen(
                    bank = bank,
                    practice = practice,
                    onPracticeChange = { practice = it },
                    store = store,
                    onDataChanged = { dataVersion++ },
                    onBackToSearch = { screen = 0 },
                    modifier = Modifier.padding(padding),
                )
            } else if (screen == 2) {
                MineScreen(
                    store = store,
                    bank = bank,
                    dataVersion = dataVersion,
                    onDataChanged = { dataVersion++ },
                    onSearch = { q, opts ->
                        question = q
                        options = (opts + List(4) { "" }).take(4)
                        mode = 1
                        screen = 0
                        runSearch(q, opts, false)
                    },
                    modifier = Modifier.padding(padding),
                )
            } else {
                SettingsScreen(
                    fontScale = fontScale,
                    onFontScale = { store.setFontScale(it); fontScale = it },
                    onImport = {
                        importLauncher.launch(arrayOf(
                            "application/zip", "application/octet-stream",
                            "application/x-sqlite3", "*/*"
                        ))
                    },
                    autoUpdateCheck = autoUpdateCheck,
                    onAutoUpdateCheck = {
                        autoUpdateCheck = it
                        store.setAutoUpdateCheck(it)
                    },
                    onCheckUpdate = { checkForUpdates(false) },
                    bankStatus = bankStatus,
                    bankSource = bankSource,
                    bankChecking = bankChecking,
                    bankCount = bank.size,
                    appVersionName = appVersionName,
                    onCheckBank = { checkBankUpdate(false) },
                    onRestoreAsset = { restoreAssetBank() },
                    modifier = Modifier.padding(padding),
                )
            }
        }
        cropBitmap?.let { bmp ->
            CropDialog(
                bitmap = bmp,
                onCancel = { bmp.recycle(); cropBitmap = null },
                onConfirm = { cropped ->
                    if (cropped !== bmp) bmp.recycle()
                    cropBitmap = null
                    runOcr(cropped)
                },
            )
        }
        if (batchUris.isNotEmpty()) {
            BatchDialog(
                context = context,
                recognizer = recognizer,
                uris = batchUris,
                bank = bank,
                repoIndex = repoIndex,
                onClose = { batchUris = emptyList() },
            )
        }
        val info = updateInfo
        if (updateDialog && info != null) {
            AlertDialog(
                onDismissRequest = { if (!updateDownloading) updateDialog = false },
                title = { Text("发现新版本 ${info.versionName}") },
                text = {
                    Column {
                        Text(info.notes.ifBlank { "有新版本可用。" })
                        if (updateDownloading) {
                            Spacer(Modifier.height(8.dp))
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                            Spacer(Modifier.height(4.dp))
                            Text(
                                updateProgress,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
                confirmButton = {
                    TextButton(enabled = !updateDownloading, onClick = { downloadAndInstall(info) }) {
                        Text(if (updateDownloading) "下载中…" else "立即更新")
                    }
                },
                dismissButton = {
                    TextButton(enabled = !updateDownloading, onClick = { updateDialog = false }) { Text("稍后") }
                },
            )
        }
    }
}

@Composable
private fun Header(count: Int, loading: Boolean) {
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("学法减分练习册", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(3.dp))
                Text(
                    "本地题库 · 离线识别",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
            ) {
                Text(
                    if (loading) "加载中" else "$count 题",
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f))
    }
}

@Composable
private fun PhotoPanel(enabled: Boolean, onCamera: () -> Unit, onAlbum: () -> Unit, onBatch: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)),
    ) {
        Column(Modifier.padding(18.dp)) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(152.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)),
            ) {
                Viewfinder(Modifier.fillMaxSize())
                Column(
                    Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        Icons.Outlined.PhotoCamera,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(30.dp),
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "对准题目，包含题干和选项",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onCamera,
                    enabled = enabled,
                    modifier = Modifier.weight(1f).height(46.dp),
                    shape = RoundedCornerShape(7.dp),
                ) {
                    Icon(Icons.Outlined.PhotoCamera, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("拍照搜题")
                }
                OutlinedButton(
                    onClick = onAlbum,
                    enabled = enabled,
                    modifier = Modifier.weight(1f).height(46.dp),
                    shape = RoundedCornerShape(7.dp),
                ) {
                    Icon(Icons.Outlined.PhotoLibrary, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("从相册选择")
                }
            }
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = onBatch, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
                Text("批量选图 · 多题识别", style = MaterialTheme.typography.labelMedium)
            }
            Text(
                "照片只在本机识别，不联网",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun Viewfinder(modifier: Modifier = Modifier) {
    val color = MaterialTheme.colorScheme.primary
    Canvas(modifier) {
        val inset = 16.dp.toPx()
        val length = 22.dp.toPx()
        val stroke = 2.dp.toPx()
        fun corner(x1: Float, y1: Float, x2: Float, y2: Float) {
            drawLine(color, Offset(x1, y1), Offset(x2, y1), strokeWidth = stroke, cap = StrokeCap.Round)
            drawLine(color, Offset(x1, y1), Offset(x1, y2), strokeWidth = stroke, cap = StrokeCap.Round)
        }
        corner(inset, inset, inset + length, inset + length)
        corner(size.width - inset, inset, size.width - inset - length, inset + length)
        corner(inset, size.height - inset, inset + length, size.height - inset - length)
        corner(size.width - inset, size.height - inset, size.width - inset - length, size.height - inset - length)
        drawLine(
            color.copy(alpha = 0.22f),
            Offset(size.width * 0.28f, size.height / 2f),
            Offset(size.width * 0.72f, size.height / 2f),
            strokeWidth = 1.dp.toPx(),
        )
    }
}

@Composable
private fun TextPanel(
    question: String,
    options: List<String>,
    enabled: Boolean,
    onQuestion: (String) -> Unit,
    onOption: (Int, String) -> Unit,
    onSearch: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().imePadding()) {
        OutlinedTextField(
            value = question,
            onValueChange = onQuestion,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("题干") },
            placeholder = { Text("输入题目文字…") },
            minLines = 3,
            maxLines = 6,
            shape = RoundedCornerShape(10.dp),
        )
        Spacer(Modifier.height(10.dp))
        val letters = listOf("A", "B", "C", "D")
        for (row in 0..1) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (col in 0..1) {
                    val index = row * 2 + col
                    OutlinedTextField(
                        value = options[index],
                        onValueChange = { onOption(index, it) },
                        modifier = Modifier.weight(1f),
                        label = { Text(letters[index]) },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        Button(
            onClick = onSearch,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth().height(50.dp),
            shape = RoundedCornerShape(8.dp),
        ) {
            Icon(Icons.Outlined.Search, null, Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text("搜索")
        }
    }
}

@Composable
private fun StatusBlock(ui: UiState, bankLoading: Boolean) {
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                ui.status,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            if (ui.loading || bankLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
        if (ui.loading || bankLoading) {
            Spacer(Modifier.height(6.dp))
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        if (ui.ocrStem != null) {
            Spacer(Modifier.height(5.dp))
            Text(
                "识别  ${ui.ocrStem}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun EmptyState() {
    Column(
        Modifier.fillMaxWidth().padding(top = 28.dp, bottom = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            Icons.Outlined.Search,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
            modifier = Modifier.size(28.dp),
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "没有匹配题目，换关键词或手动输入选项试试",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun typeName(type: String?): String = when (type) {
    "单选", "单选题" -> "单选题"
    "多选", "多选题" -> "多选题"
    "判断", "判断题" -> "判断题"
    else -> type ?: ""
}

@Composable
private fun TypeBadge(type: String?) {
    val name = typeName(type)
    if (name.isEmpty()) return
    val (bg, fg) = when (name) {
        "单选题" -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        "多选题" -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
        else -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(shape = RoundedCornerShape(4.dp), color = bg) {
        Text(
            name,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelSmall,
            color = fg,
        )
    }
}

@Composable
private fun ResultCard(
    result: Searcher.Result,
    queryOptions: List<String>,
    store: Store,
    dataVersion: Int,
    onDataChanged: () -> Unit,
) {
    val context = LocalContext.current
    val q = result.q
    val options = q.options.orEmpty()
    val images = q.images.orEmpty()
    val repoAnswers = q.repoAnswers.orEmpty()
    val sources = q.sources.orEmpty()
    val reviewNotes = q.reviewNotes.orEmpty()
    val answerLetters = (q.answer ?: "").uppercase(Locale.ROOT)
    val displayStem = TextUtil.stripPh(q.stem).ifBlank { "（见配图）" }
    val displayOptions = options.map { TextUtil.stripPh(it).ifBlank { "（见图）" } }
    val mapped = TextUtil.mapAnswer(q.answer ?: "", options, queryOptions)
    val answerText = TextUtil.stripPh(TextUtil.fmtAnswer(mapped).ifBlank { q.answer ?: "" })
    var fav by remember(q.id, dataVersion) { mutableStateOf(store.isFavorite(q.id)) }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TypeBadge(q.type)
                Spacer(Modifier.width(8.dp))
                Text(
                    q.bankName,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "${result.confidence.toInt()}",
                    style = MaterialTheme.typography.labelLarge.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.width(3.dp))
                Text(
                    "匹配",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(9.dp))
            Text(
                displayStem,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (images.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                images.forEach { name ->
                    AssetImage(name, Modifier.fillMaxWidth())
                    Spacer(Modifier.height(6.dp))
                }
            }
            Spacer(Modifier.height(10.dp))
            displayOptions.forEachIndexed { index, option ->
                val letter = ('A' + index).toString()
                val hit = answerLetters.contains(letter)
                Row(
                    modifier = Modifier.padding(vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(RoundedCornerShape(4.5.dp))
                            .background(if (hit) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                            .border(
                                1.dp,
                                if (hit) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                RoundedCornerShape(4.5.dp),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            letter,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = if (hit) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(
                        option,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (hit) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.82f),
                        fontWeight = if (hit) FontWeight.SemiBold else FontWeight.Normal,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Surface(
                shape = RoundedCornerShape(5.5.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
            ) {
                Text(
                    "答案  $answerText",
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }

            val warnings = buildList {
                val status = q.reviewStatus
                if (status != null && status != "一致" && status != "仓库无对应") add("复核：$status")
                if (images.isNotEmpty()) add("图片题，请结合配图核对")
                if (result.confidence < 45) add("匹配度较低，建议手动核对")
            }
            if (warnings.isNotEmpty()) {
                Spacer(Modifier.height(9.dp))
                Row(verticalAlignment = Alignment.Top) {
                    Box(
                        Modifier
                            .padding(top = 6.dp)
                            .size(5.dp)
                            .background(MaterialTheme.colorScheme.tertiary, CircleShape),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        warnings.joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                }
            }

            val meta = buildList {
                if (repoAnswers.isNotEmpty()) add("仓库答案 " + repoAnswers.joinToString("/"))
                if (sources.isNotEmpty()) add(sources.take(2).joinToString(" · "))
            }
            if (meta.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    meta.joinToString("  |  "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (reviewNotes.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    "校订：${reviewNotes.joinToString(" / ")}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                TextButton(onClick = {
                    fav = store.toggleFavorite(q.id)
                    onDataChanged()
                }) {
                    Text(if (fav) "已收藏" else "收藏", style = MaterialTheme.typography.labelMedium)
                }
                TextButton(onClick = {
                    store.addWrong(q.id)
                    onDataChanged()
                }) {
                    Text("加入错题", style = MaterialTheme.typography.labelMedium)
                }
                TextButton(onClick = { shareAnswer(context, q, queryOptions) }) {
                    Text("分享", style = MaterialTheme.typography.labelMedium)
                }
            }

        }
    }
}

@Composable
private fun RepoCard(hits: List<RepoIndex.Hit>) {
    if (hits.isEmpty()) return
    val first = hits.first()
    val answers = hits.flatMap { it.answers }.distinct()
    val sources = hits.flatMap { it.sources }.distinctBy { it.url + "|" + it.label }.take(4)
    val needsImage = hits.any { it.needsImage }
    val notes = hits.mapNotNull { it.reviewNote.ifBlank { null } }.distinct()
    val typeLabel = when (first.matchType) {
        "exact" -> "题干 + 选项一致"
        "option-set" -> "题干一致，选项顺序不同"
        else -> "仅题干一致，选项可能不同"
    }
    val uriHandler = LocalUriHandler.current

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.55f)),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "仓库索引命中",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "${hits.size} 条",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                typeLabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (answers.isNotEmpty()) {
                Spacer(Modifier.height(9.dp))
                Surface(
                    shape = RoundedCornerShape(5.5.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                ) {
                    Text(
                        "仓库答案  " + answers.joinToString(" / "),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                    )
                }
            }
            if (needsImage) {
                Spacer(Modifier.height(8.dp))
                Text(
                    "该题在仓库中标记为需核对配图",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.tertiary,
                )
            }
            if (notes.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "校订：" + notes.joinToString(" / "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (sources.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                sources.forEach { src ->
                    Text(
                        src.label,
                        style = MaterialTheme.typography.labelSmall.copy(textDecoration = TextDecoration.Underline),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .padding(vertical = 2.dp)
                            .clickable {
                                if (src.url.isNotBlank()) {
                                    runCatching { uriHandler.openUri(src.url) }
                                }
                            },
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "仓库只存摘要，无题干原文；答案按仓库选项顺序。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SectionHeader(title: String, action: String? = null, onAction: () -> Unit = {}) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            if (action != null) {
                TextButton(onClick = onAction) {
                    Text(action, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
    }
}

@Composable
private fun Muted(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(vertical = 4.dp),
    )
}

private const val UPDATE_VERSION_URL =
    "https://raw.githubusercontent.com/Smartloe/xuefa-workbook/main/version.json"
private const val UPDATE_VERSION_URL_MIRROR =
    "https://cdn.jsdelivr.net/gh/Smartloe/xuefa-workbook@main/version.json"

private const val BANK_JSON_URL =
    "https://raw.githubusercontent.com/Smartloe/xuefa-workbook/main/bank/bank.json"
private const val BANK_JSON_MIRROR =
    "https://cdn.jsdelivr.net/gh/Smartloe/xuefa-workbook@main/bank/bank.json"

private fun bankJsonUrls(): List<String> {
    val t = System.currentTimeMillis()
    return listOf("$BANK_JSON_URL?v=$t", "$BANK_JSON_MIRROR?v=$t")
}

private fun bankSourceLabel(source: String): String = when (source) {
    "remote" -> "在线更新"
    "imported" -> "自定义导入"
    else -> "内置"
}

private var bankAutoChecked = false

private fun bankStatusText(count: Int, source: String, version: Long): String {
    val date = if (version > 0) {
        SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(Date(version * 1000))
    } else {
        ""
    }
    val base = "$count 题 · ${bankSourceLabel(source)}"
    return if (date.isNotEmpty()) "$base · $date" else base
}

private data class UpdateInfo(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    val sha256: String,
    val notes: String,
)

private fun fetchUpdateInfo(): UpdateInfo? {
    for (url in listOf(UPDATE_VERSION_URL, UPDATE_VERSION_URL_MIRROR)) {
        try {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000
                readTimeout = 8000
                requestMethod = "GET"
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "xf-workbook")
                setRequestProperty("Cache-Control", "no-cache")
            }
            try {
                if (conn.responseCode in 200..299) {
                    val text = conn.inputStream.bufferedReader().use { it.readText() }
                    val o = JSONObject(text)
                    val code = o.optInt("versionCode", 0)
                    val name = o.optString("versionName", "")
                    val apk = o.optString("apkUrl", "")
                    if (code > 0 && apk.isNotBlank()) {
                        return UpdateInfo(
                            code, name, apk,
                            o.optString("sha256", ""),
                            o.optString("notes", ""),
                        )
                    }
                }
            } finally {
                conn.disconnect()
            }
        } catch (_: Exception) {
        }
    }
    return null
}

private fun sha256File(file: File): String {
    return try {
        val md = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        md.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
    } catch (_: Exception) {
        ""
    }
}

private fun verifyUpdateApk(context: Context, file: File, info: UpdateInfo): Boolean {
    if (info.sha256.isNotBlank() && !sha256File(file).equals(info.sha256, true)) return false
    val pm = context.packageManager
    val archive = pm.getPackageArchiveInfo(file.path, PackageManager.GET_SIGNATURES) ?: return false
    if (archive.packageName != context.packageName) return false
    val current = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
    if (archive.longVersionCode <= current.longVersionCode) return false
    val currentSig = current.signatures?.firstOrNull()?.toByteArray() ?: return false
    val newSig = archive.signatures?.firstOrNull()?.toByteArray() ?: return false
    return currentSig.contentEquals(newSig)
}

private suspend fun downloadApk(
    context: Context,
    info: UpdateInfo,
    onProgress: suspend (String) -> Unit,
): File? = withContext(Dispatchers.IO) {
    try {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val file = File(dir, "update-${info.versionCode}.apk")
        if (file.exists()) file.delete()
        val conn = (URL(info.apkUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15000
            readTimeout = 30000
            requestMethod = "GET"
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "xf-workbook")
        }
        try {
            if (conn.responseCode !in 200..299) return@withContext null
            val total = conn.contentLengthLong
            var read = 0L
            var lastPct = -2
            conn.inputStream.use { input ->
                file.outputStream().use { output ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        output.write(buf, 0, n)
                        read += n
                        val pct = if (total > 0) (read * 100 / total).toInt() else -1
                        if (pct != lastPct) {
                            lastPct = pct
                            onProgress(if (pct >= 0) "下载中 $pct%" else "下载中…")
                        }
                    }
                }
            }
            file
        } finally {
            conn.disconnect()
        }
    } catch (_: Exception) {
        null
    }
}

private enum class MinePage { OVERVIEW, HISTORY, FAVORITES, WRONG, DETAIL }

@Composable
private fun questionRow(q: Question, meta: String? = null, onClick: (Question) -> Unit) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth().clickable { onClick(q) },
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TypeBadge(q.type)
            }
            Spacer(Modifier.height(4.dp))
            Text(
                TextUtil.stripPh(q.stem).ifBlank { "（见配图）" },
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "答案 ${q.answer}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (meta != null) {
                Spacer(Modifier.height(2.dp))
                Text(
                    meta,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.tertiary,
                )
            }
        }
    }
}

@Composable
private fun MineEntry(title: String, count: Int, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
    ) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Text(
                "$count",
                style = MaterialTheme.typography.labelLarge.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(8.dp))
            Text("›", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun HistoryRow(h: HistoryItem, fmt: SimpleDateFormat, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (h.type.isNotBlank()) {
                    TypeBadge(h.type)
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    h.query,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                fmt.format(Date(h.ts)) + if (h.answer.isNotBlank()) " · 答案 ${h.answer}" else "",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun DetailHeader(title: String, count: Int, onBack: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.Outlined.ArrowBack, contentDescription = "返回")
        }
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        if (count >= 0) {
            Text(
                "$count",
                style = MaterialTheme.typography.labelLarge.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f))
}

@Composable
private fun ClearButton(text: String, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
    }
}

@Composable
private fun QuestionDetailPage(q: Question, onSearch: (String, List<String>) -> Unit) {
    val options = q.options.orEmpty()
    val answerLetters = (q.answer ?: "").uppercase(Locale.ROOT)
    val mapped = TextUtil.mapAnswer(q.answer ?: "", options, emptyList())
    val answerText = TextUtil.stripPh(TextUtil.fmtAnswer(mapped).ifBlank { q.answer ?: "" })

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TypeBadge(q.type)
            Spacer(Modifier.width(8.dp))
            Text(q.bankName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(
            TextUtil.stripPh(q.stem).ifBlank { "（见配图）" },
            style = MaterialTheme.typography.titleMedium,
        )
        if (q.images.isNotEmpty()) {
            q.images.forEach { name ->
                AssetImage(name, Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
            }
        }
        options.forEachIndexed { i, o ->
            val letter = ('A' + i).toString()
            val hit = answerLetters.contains(letter)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(24.dp)
                        .border(
                            1.dp,
                            if (hit) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                            RoundedCornerShape(4.5.dp),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        letter,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = if (hit) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    TextUtil.stripPh(o).ifBlank { "（见图）" },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (hit) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.82f),
                    fontWeight = if (hit) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
        }
        Surface(shape = RoundedCornerShape(5.5.dp), color = MaterialTheme.colorScheme.primaryContainer) {
            Text(
                "答案  $answerText",
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
        Button(
            onClick = { onSearch(q.stem, emptyList()) },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(8.dp),
        ) { Text("去搜题") }
    }
}

@Composable
private fun SettingsScreen(
    fontScale: Float,
    onFontScale: (Float) -> Unit,
    onImport: () -> Unit,
    autoUpdateCheck: Boolean,
    onAutoUpdateCheck: (Boolean) -> Unit,
    onCheckUpdate: () -> Unit,
    bankStatus: String,
    bankSource: String,
    bankChecking: Boolean,
    bankCount: Int,
    appVersionName: String,
    onCheckBank: () -> Unit,
    onRestoreAsset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 30.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Column {
                Text("设置", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(3.dp))
                Text(
                    "字号、题库更新与版本检查",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(14.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f))
            }
        }
        item { SectionHeader("显示") }
        item {
            Column {
                Text("字号", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0.9f, 1.0f, 1.15f, 1.3f).forEach { scale ->
                        FilterChip(
                            selected = kotlin.math.abs(fontScale - scale) < 0.01f,
                            onClick = { onFontScale(scale) },
                            label = { Text("${(scale * 100).toInt()}%", style = MaterialTheme.typography.labelSmall) },
                        )
                    }
                }
            }
        }
        item { SectionHeader("题库") }
        item {
            Column {
                OutlinedButton(
                    onClick = onCheckBank,
                    enabled = !bankChecking,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(if (bankChecking) "正在检查题库更新…" else "检查题库更新（在线 · 约 1MB）")
                }
                if (bankStatus.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        bankStatus,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (bankSource == "imported") {
                    Spacer(Modifier.height(6.dp))
                    OutlinedButton(
                        onClick = onRestoreAsset,
                        enabled = !bankChecking,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("恢复内置题库")
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = onImport,
                    enabled = !bankChecking,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("导入题库更新包（.zip / .db）")
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "离线包需包含 search.db 或 search.db.gz；可带 images/ 目录",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item { SectionHeader("更新") }
        item {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("启动时检查更新", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "仅访问 GitHub 检查版本，不收集个人信息",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = autoUpdateCheck, onCheckedChange = onAutoUpdateCheck)
                }
                Spacer(Modifier.height(6.dp))
                OutlinedButton(onClick = onCheckUpdate, modifier = Modifier.fillMaxWidth()) {
                    Text("检查更新")
                }
            }
        }
        item { Muted("学法减分练习册 v$appVersionName · $bankCount 题 · 题库与 OCR 离线") }
    }
}

@Composable
private fun MineScreen(
    store: Store,
    bank: List<Question>,
    dataVersion: Int,
    onDataChanged: () -> Unit,
    onSearch: (String, List<String>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val history = remember(dataVersion) { store.history() }
    val favorites = remember(dataVersion) { store.favorites() }
    val wrong = remember(dataVersion) { store.wrong() }
    val wrongHistory = remember(dataVersion) { store.wrongHistory() }
    val byId = remember(bank) { bank.associateBy { it.id } }
    val fmt = remember { SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()) }
    val wrongStats = remember(wrong, wrongHistory) {
        wrongHistory.groupBy { it.id }.mapValues { (_, list) -> list.size to (list.maxOfOrNull { it.ts } ?: 0L) }
    }
    val wrongSorted = remember(wrong, wrongStats) {
        wrong.sortedByDescending { wrongStats[it]?.second ?: 0L }
    }

    var page by remember { mutableStateOf(MinePage.OVERVIEW) }
    var detail by remember { mutableStateOf<Question?>(null) }
    var detailBackPage by remember { mutableStateOf(MinePage.WRONG) }

    fun openDetail(q: Question, from: MinePage) {
        detail = q
        detailBackPage = from
        page = MinePage.DETAIL
    }

    fun back() {
        if (page == MinePage.DETAIL) {
            page = detailBackPage
        } else {
            page = MinePage.OVERVIEW
            detail = null
        }
    }

    BackHandler(enabled = page != MinePage.OVERVIEW) { back() }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 30.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (page == MinePage.OVERVIEW) {
            item {
                Column {
                    Text("我的", style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(3.dp))
                    Text(
                        "记录、收藏和错题都收在子页面里",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(14.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f))
                }
            }
            item { MineEntry("搜索历史", history.size) { page = MinePage.HISTORY } }
            item { MineEntry("收藏", favorites.size) { page = MinePage.FAVORITES } }
            item { MineEntry("错题本", wrong.size) { page = MinePage.WRONG } }
        } else {
            val title = when (page) {
                MinePage.HISTORY -> "搜索历史"
                MinePage.FAVORITES -> "收藏"
                MinePage.WRONG -> "错题本"
                else -> "题目详情"
            }
            val count = when (page) {
                MinePage.HISTORY -> history.size
                MinePage.FAVORITES -> favorites.size
                MinePage.WRONG -> wrong.size
                else -> -1
            }
            item { DetailHeader(title, count, onBack = { back() }) }

            when (page) {
                MinePage.HISTORY -> {
                    if (history.isEmpty()) {
                        item { Muted("还没有搜索记录") }
                    } else {
                        items(history, key = { "h${it.ts}${it.query}" }) { h ->
                            HistoryRow(h, fmt) { onSearch(h.query, h.options) }
                        }
                    }
                    item {
                        ClearButton("清空搜索历史") {
                            store.clearHistory(); onDataChanged()
                        }
                    }
                }
                MinePage.FAVORITES -> {
                    if (favorites.isEmpty()) {
                        item { Muted("还没有收藏") }
                    } else {
                        items(favorites, key = { "f$it" }) { id ->
                            byId[id]?.let { q -> questionRow(q) { openDetail(q, MinePage.FAVORITES) } }
                        }
                    }
                    item {
                        ClearButton("清空收藏") {
                            store.clearFavorites(); onDataChanged()
                        }
                    }
                }
                MinePage.WRONG -> {
                    item {
                        Muted("按最近答错时间排序；同一题多次答错会累计次数")
                    }
                    if (wrongSorted.isEmpty()) {
                        item { Muted("还没有错题") }
                    } else {
                        items(wrongSorted, key = { "w$it" }) { id ->
                            byId[id]?.let { q ->
                                val stat = wrongStats[id]
                                val meta = if (stat != null && stat.second > 0) {
                                    "错 ${stat.first} 次 · 最近 ${fmt.format(Date(stat.second))}"
                                } else {
                                    "历史错题"
                                }
                                questionRow(q, meta) { openDetail(q, MinePage.WRONG) }
                            }
                        }
                    }
                    item {
                        ClearButton("清空错题本") {
                            store.clearWrong(); onDataChanged()
                        }
                    }
                }
                MinePage.DETAIL -> {
                    detail?.let { q ->
                        item { QuestionDetailPage(q, onSearch) }
                    }
                }
                else -> {}
            }
        }
    }
}

@Composable
private fun ExamContent(
    practice: PracticeState,
    session: List<Question>,
    onPracticeChange: (PracticeState) -> Unit,
    onJump: (Int) -> Unit,
    onNext: () -> Unit,
    onBack: () -> Unit,
) {
    if (session.isEmpty()) return
    val q = session[practice.index.coerceIn(0, session.lastIndex)]
    var help by remember { mutableStateOf(false) }
    val total = session.size
    val columns = 10
    val rows = (total + columns - 1) / columns

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Surface(color = MaterialTheme.colorScheme.surface) {
            Column {
                Row(
                    Modifier.fillMaxWidth().height(54.dp).padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onBack) {
                        Icon(Icons.Outlined.ArrowBack, contentDescription = "返回", tint = MaterialTheme.colorScheme.onSurface)
                        Spacer(Modifier.width(2.dp))
                        Text("返回", color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.labelMedium)
                    }
                    Text(
                        "学法减分考试",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = { help = true }) {
                        Icon(Icons.Outlined.HelpOutline, contentDescription = "考试说明", tint = MaterialTheme.colorScheme.onSurface)
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
            }
        }

        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            for (r in 0 until rows) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    for (c in 0 until columns) {
                        val i = r * columns + c
                        if (i < total) {
                            val status = practice.examStatus.getOrNull(i) ?: 0
                            val bg = when (status) {
                                1 -> MaterialTheme.colorScheme.primary
                                2 -> MaterialTheme.colorScheme.error
                                else -> MaterialTheme.colorScheme.surfaceVariant
                            }
                            val fg = when (status) {
                                1 -> MaterialTheme.colorScheme.onPrimary
                                2 -> MaterialTheme.colorScheme.onError
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                            val shape = RoundedCornerShape(4.dp)
                            Box(
                                Modifier.weight(1f).aspectRatio(1f)
                                    .clip(shape)
                                    .background(bg)
                                    .then(
                                        if (i == practice.index) Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary, shape)
                                        else Modifier
                                    )
                                    .clickable { onJump(i) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    "${i + 1}",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                    ),
                                    color = fg,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        } else {
                            Spacer(Modifier.weight(1f).aspectRatio(1f))
                        }
                    }
                }
            }

            Spacer(Modifier.height(2.dp))
            val track = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
            val progress = MaterialTheme.colorScheme.primary
            Box(Modifier.size(88.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val stroke = 5.dp.toPx()
                    drawArc(track, -90f, 360f, false, style = Stroke(stroke))
                    drawArc(
                        progress,
                        -90f,
                        360f * (practice.remaining / 60f).coerceIn(0f, 1f),
                        false,
                        style = Stroke(stroke, cap = StrokeCap.Round),
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("剩余", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        "${practice.remaining}S",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "（${typeName(q.type)}）",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "${practice.index + 1}、${TextUtil.stripPh(q.stem).ifBlank { "（见配图）" }}",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (q.images.isNotEmpty()) {
                    q.images.forEach { name ->
                        AssetImage(name, Modifier.fillMaxWidth())
                        Spacer(Modifier.height(6.dp))
                    }
                }
            }

            val options = q.options.orEmpty()
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                options.forEachIndexed { i, option ->
                    val internal = ('A' + i).toString()
                    val display = if (q.type == "判断") {
                        if (i == 0) "Y" else "N"
                    } else {
                        internal
                    }
                    val picked = practice.selected.contains(internal)
                    Row(
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(enabled = !practice.answered) {
                                val next = if (q.type == "多选") {
                                    if (picked) practice.selected - internal else practice.selected + internal
                                } else {
                                    setOf(internal)
                                }
                                onPracticeChange(practice.copy(selected = next))
                            }
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier.size(22.dp).border(
                                1.dp,
                                if (picked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                CircleShape,
                            ),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (picked) {
                                Box(Modifier.size(12.dp).background(MaterialTheme.colorScheme.primary, CircleShape))
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        Text(
                            "$display：${TextUtil.stripPh(option).ifBlank { "（见图）" }}",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }

        Button(
            onClick = onNext,
            modifier = Modifier.fillMaxWidth().padding(16.dp).height(50.dp),
            shape = RoundedCornerShape(8.dp),
        ) {
            Text(if (practice.index + 1 >= session.size) "交卷" else "下一题")
        }
    }

    if (help) {
        AlertDialog(
            onDismissRequest = { help = false },
            title = { Text("考试说明") },
            text = { Text("共 20 题，每题 60 秒；答对 18 题及以上通过；未作答不计对。点击题号可以跳转查看。") },
            confirmButton = { TextButton(onClick = { help = false }) { Text("知道了") } },
        )
    }
}

@Composable
private fun PracticeScreen(
    bank: List<Question>,
    practice: PracticeState,
    onPracticeChange: (PracticeState) -> Unit,
    store: Store,
    onDataChanged: () -> Unit,
    onBackToSearch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val byId = remember(bank) { bank.associateBy { it.id } }
    val session = practice.questionIds.mapNotNull { byId[it] }
    val bankCounts = remember(bank) { bank.groupingBy { it.bankId }.eachCount() }
    var exitConfirm by remember { mutableStateOf(false) }

    fun start() {
        val pool = bank.filter { it.options.isNotEmpty() && (practice.bankId == 0 || it.bankId == practice.bankId) }
        val ids = when (practice.mode) {
            0 -> pool
            1 -> pool.shuffled()
            else -> pool.shuffled().take(20)
        }.map { it.id }
        val exam = practice.mode == 2
        onPracticeChange(
            PracticeState(
                bankId = practice.bankId,
                mode = practice.mode,
                questionIds = ids,
                remaining = 60,
                started = true,
                examAnswers = if (exam) List(ids.size) { "" } else emptyList(),
                examStatus = if (exam) List(ids.size) { 0 } else emptyList(),
            )
        )
    }

    fun exit() {
        exitConfirm = false
        onPracticeChange(PracticeState())
        onBackToSearch()
    }

    fun examJump(index: Int) {
        val answer = practice.examAnswers.getOrNull(index) ?: ""
        val answered = (practice.examStatus.getOrNull(index) ?: 0) != 0
        onPracticeChange(
            practice.copy(
                index = index,
                selected = if (answer.isBlank()) emptySet() else answer.map { it.toString() }.toSet(),
                answered = answered,
                remaining = 60,
            )
        )
    }

    fun examNext() {
        if (session.isEmpty()) return
        val q = session[practice.index.coerceIn(0, session.lastIndex)]
        if (practice.answered) {
            if (practice.index + 1 >= session.size) {
                onPracticeChange(practice.copy(finished = true))
            } else {
                onPracticeChange(
                    practice.copy(
                        index = practice.index + 1,
                        selected = emptySet(),
                        answered = false,
                        remaining = 60,
                    )
                )
            }
            return
        }
        val correctLetters = (q.answer ?: "").uppercase(Locale.ROOT)
            .filter { it in 'A'..'F' }.map { it.toString() }.toSet()
        val answer = practice.selected.sorted().joinToString("")
        val status = when {
            practice.selected.isEmpty() -> 0
            practice.selected == correctLetters -> 1
            else -> 2
        }
        val answers = practice.examAnswers.toMutableList()
        val statuses = practice.examStatus.toMutableList()
        if (practice.index in answers.indices) answers[practice.index] = answer
        if (practice.index in statuses.indices) statuses[practice.index] = status
        var correct = practice.correct
        var wrong = practice.wrongIds
        if (status == 1) correct += 1
        if (status == 2) {
            if (q.id !in wrong) wrong = wrong + q.id
            store.addWrong(q.id)
            onDataChanged()
        }
        if (practice.index + 1 >= session.size) {
            onPracticeChange(
                practice.copy(
                    finished = true,
                    correct = correct,
                    wrongIds = wrong,
                    examAnswers = answers,
                    examStatus = statuses,
                )
            )
        } else {
            onPracticeChange(
                practice.copy(
                    index = practice.index + 1,
                    selected = emptySet(),
                    answered = false,
                    remaining = 60,
                    correct = correct,
                    wrongIds = wrong,
                    examAnswers = answers,
                    examStatus = statuses,
                )
            )
        }
    }

    val examActive = practice.started && !practice.finished && practice.mode == 2 && session.isNotEmpty()
    Column(
        modifier = modifier.fillMaxSize()
            .then(
                if (examActive) Modifier
                else Modifier.verticalScroll(rememberScrollState())
            )
            .padding(
                horizontal = if (examActive) 0.dp else 20.dp,
                vertical = if (examActive) 0.dp else 10.dp,
            ),
        verticalArrangement = if (examActive) Arrangement.Top else Arrangement.spacedBy(12.dp),
    ) {
        if (!practice.started || session.isEmpty()) {
            Text("练习", style = MaterialTheme.typography.titleLarge)
            Text(
                "选择题库和模式，按顺序或随机刷题",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f))
            Text("题库", style = MaterialTheme.typography.titleMedium)
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(0 to "全部", 2 to "小车", 3 to "摩托", 4 to "客车", 5 to "货车", 99 to "补充").forEach { (id, name) ->
                    FilterChip(
                        selected = practice.bankId == id,
                        onClick = { onPracticeChange(practice.copy(bankId = id, started = false, questionIds = emptyList())) },
                        label = { Text(if (id == 0) "全部 ${bank.size}" else "$name ${bankCounts[id] ?: 0}") },
                    )
                }
            }
            Text("模式", style = MaterialTheme.typography.titleMedium)
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf("顺序", "随机", "模拟考试").forEachIndexed { i, name ->
                    FilterChip(
                        selected = practice.mode == i,
                        onClick = { onPracticeChange(practice.copy(mode = i, started = false, questionIds = emptyList())) },
                        label = { Text(name) },
                    )
                }
            }
            Text(
                if (practice.mode == 2) "模拟考试：随机 20 题，每题 60 秒，超时自动跳题" else "题目会按你选择的模式依次出现",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
                onClick = { start() },
                modifier = Modifier.fillMaxWidth().height(50.dp),
                shape = RoundedCornerShape(8.dp),
            ) { Text("开始练习") }
        } else if (practice.finished) {
            val total = session.size
            val rate = if (total == 0) 0 else practice.correct * 100 / total
            val isExam = practice.mode == 2
            val passLine = 18
            val passed = practice.correct >= passLine
            if (isExam) {
                Text("模拟考试结果", style = MaterialTheme.typography.titleLarge)
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (passed) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.errorContainer,
                ) {
                    Column(Modifier.fillMaxWidth().padding(14.dp)) {
                        Text(
                            if (passed) "考试通过" else "考试未通过",
                            style = MaterialTheme.typography.titleMedium,
                            color = if (passed) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onErrorContainer,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "答对 ${practice.correct} / $total，通过线 $passLine 题",
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (passed) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                }
            } else {
                Text("练习完成", style = MaterialTheme.typography.titleLarge)
            }
            Text("答对 ${practice.correct} / $total（$rate%）", style = MaterialTheme.typography.titleMedium)
            if (practice.wrongIds.isNotEmpty()) {
                Text(
                    "错题 ${practice.wrongIds.size} 道，已加入错题本",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.tertiary,
                )
            }
            val unanswered = if (isExam) practice.examStatus.count { it == 0 } else 0
            if (unanswered > 0) {
                Text(
                    "未作答 $unanswered 题（不计对）",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.tertiary,
                )
            }
            Text(
                "用时 ${formatTime(practice.elapsed)}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = { start() }, modifier = Modifier.weight(1f)) { Text("再来一组") }
                OutlinedButton(onClick = { exit() }, modifier = Modifier.weight(1f)) { Text("回到搜题") }
            }
        } else if (practice.mode == 2) {
            ExamContent(
                practice = practice,
                session = session,
                onPracticeChange = onPracticeChange,
                onJump = ::examJump,
                onNext = ::examNext,
                onBack = {
                    onPracticeChange(practice.copy(paused = true))
                    exitConfirm = true
                },
            )
        } else {
            val q = session[practice.index.coerceIn(0, session.lastIndex)]
            val modeName = when (practice.mode) {
                0 -> "顺序练习"
                1 -> "随机练习"
                else -> "模拟考试"
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { onPracticeChange(practice.copy(paused = true)) }) {
                    Icon(Icons.Outlined.Pause, contentDescription = "暂停")
                }
                Column(Modifier.weight(1f)) {
                    Text(modeName, style = MaterialTheme.typography.titleMedium)
                    Text(
                        "第 ${practice.index + 1} / ${session.size} 题 · 答对 ${practice.correct}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        if (practice.mode == 2) "本题剩余" else "用时",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        formatTime(if (practice.mode == 2) practice.remaining else practice.elapsed),
                        style = MaterialTheme.typography.labelLarge.copy(fontFamily = FontFamily.Monospace),
                    )
                }
                Spacer(Modifier.width(6.dp))
                TextButton(onClick = {
                    onPracticeChange(practice.copy(paused = true))
                    exitConfirm = true
                }) {
                    Text("退出", style = MaterialTheme.typography.labelMedium)
                }
            }
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TypeBadge(q.type)
                        if (q.type == "多选") {
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "可选择多个选项",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.tertiary,
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        TextUtil.stripPh(q.stem).ifBlank { "（见配图）" },
                        style = MaterialTheme.typography.titleMedium,
                    )
                    if (q.images.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        q.images.forEach { name ->
                            AssetImage(name, Modifier.fillMaxWidth())
                            Spacer(Modifier.height(6.dp))
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    val options = q.options.orEmpty()
                    val correctLetters = (q.answer ?: "").uppercase(Locale.ROOT)
                        .filter { it in 'A'..'F' }.map { it.toString() }.toSet()
                    options.forEachIndexed { i, o ->
                        val letter = ('A' + i).toString()
                        val picked = practice.selected.contains(letter)
                        val isCorrect = correctLetters.contains(letter)
                        val bg = when {
                            !practice.answered && picked -> MaterialTheme.colorScheme.primaryContainer
                            practice.answered && isCorrect -> MaterialTheme.colorScheme.primaryContainer
                            practice.answered && picked && !isCorrect -> MaterialTheme.colorScheme.errorContainer
                            else -> Color.Transparent
                        }
                        Row(
                            Modifier.fillMaxWidth()
                                .clip(RoundedCornerShape(5.5.dp))
                                .background(bg)
                                .clickable(enabled = !practice.answered) {
                                    val next = if (q.type == "多选") {
                                        if (picked) practice.selected - letter else practice.selected + letter
                                    } else {
                                        setOf(letter)
                                    }
                                    onPracticeChange(practice.copy(selected = next))
                                }
                                .padding(vertical = 9.dp, horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                Modifier.size(24.dp)
                                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(4.5.dp)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    letter,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Text(
                                TextUtil.stripPh(o).ifBlank { "（见图）" },
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (picked || (practice.answered && isCorrect)) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        }
                    }
                    if (practice.answered) {
                        Spacer(Modifier.height(10.dp))
                        val ok = practice.selected == correctLetters
                        Text(
                            if (ok) "回答正确" else "回答错误，正确答案 ${correctLetters.joinToString("")}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
            if (!practice.answered) {
                Button(
                    onClick = {
                        val correctLetters = (q.answer ?: "").uppercase(Locale.ROOT)
                            .filter { it in 'A'..'F' }.map { it.toString() }.toSet()
                        val ok = practice.selected == correctLetters
                        if (!ok) {
                            store.addWrong(q.id)
                            onDataChanged()
                        }
                        onPracticeChange(
                            practice.copy(
                                answered = true,
                                correct = practice.correct + if (ok) 1 else 0,
                                wrongIds = if (ok) practice.wrongIds else practice.wrongIds + q.id,
                            )
                        )
                    },
                    enabled = practice.selected.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(8.dp),
                ) { Text("提交") }
            } else {
                Button(
                    onClick = {
                        if (practice.index + 1 >= session.size) {
                            onPracticeChange(practice.copy(finished = true))
                        } else {
                            onPracticeChange(
                                practice.copy(
                                    index = practice.index + 1,
                                    selected = emptySet(),
                                    answered = false,
                                    remaining = 60,
                                )
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(8.dp),
                ) { Text(if (practice.index + 1 >= session.size) "完成" else "下一题") }
            }
        }
    }

    BackHandler(enabled = practice.started && !practice.finished && !exitConfirm) {
        onPracticeChange(practice.copy(paused = true))
        exitConfirm = true
    }

    if (exitConfirm) {
        AlertDialog(
            onDismissRequest = {
                exitConfirm = false
                onPracticeChange(practice.copy(paused = false))
            },
            title = { Text("退出练习？") },
            text = { Text("当前进度不会保存。") },
            confirmButton = { TextButton(onClick = { exit() }) { Text("退出") } },
            dismissButton = {
                TextButton(onClick = {
                    exitConfirm = false
                    onPracticeChange(practice.copy(paused = false))
                }) { Text("继续") }
            },
        )
    }
    if (practice.paused && !practice.finished && !exitConfirm) {
        AlertDialog(
            onDismissRequest = { onPracticeChange(practice.copy(paused = false)) },
            title = { Text("已暂停") },
            text = { Text("计时已暂停，可以继续或退出本次练习。") },
            confirmButton = {
                TextButton(onClick = { onPracticeChange(practice.copy(paused = false)) }) { Text("继续") }
            },
            dismissButton = { TextButton(onClick = { exit() }) { Text("退出") } },
        )
    }
}

private fun formatTime(seconds: Int): String =
    "%02d:%02d".format(seconds / 60, seconds % 60)

@Composable
private fun BatchDialog(
    context: Context,
    recognizer: TextRecognizer,
    uris: List<Uri>,
    bank: List<Question>,
    repoIndex: RepoIndex?,
    onClose: () -> Unit,
) {
    var progress by remember { mutableIntStateOf(0) }
    var results by remember { mutableStateOf<List<BatchItem>>(emptyList()) }
    var done by remember { mutableStateOf(false) }

    LaunchedEffect(uris) {
        val out = mutableListOf<BatchItem>()
        for ((i, uri) in uris.withIndex()) {
            val name = "图片 ${i + 1}"
            try {
                val bmp = withContext(Dispatchers.IO) { decodeBitmap(context, uri, 1400) }
                if (bmp == null) {
                    out.add(BatchItem(name, "图片读取失败", "", 0))
                } else {
                    val vision = suspendCancellableCoroutine<MlText> { cont ->
                        recognizer.process(InputImage.fromBitmap(bmp, 0))
                            .addOnSuccessListener { cont.resume(it) }
                            .addOnFailureListener { cont.resumeWithException(it) }
                    }
                    val w = bmp.width.coerceAtLeast(1).toFloat()
                    val h = bmp.height.coerceAtLeast(1).toFloat()
                    val lines = mutableListOf<OcrLine>()
                    for (block in vision.textBlocks) {
                        for (line in block.lines) {
                            val r = line.boundingBox
                            lines.add(OcrLine(
                                line.text,
                                if (r == null) 0.5f else r.centerX() / w,
                                if (r == null) 0.5f else r.centerY() / h,
                            ))
                        }
                    }
                    val parsed = parseScreen(lines)
                    var stem = parsed.stem
                    if (stem.isBlank() && parsed.options.isEmpty()) {
                        stem = vision.text.replace(Regex("\\s+"), " ").trim()
                    }
                    bmp.recycle()
                    val search = withContext(Dispatchers.Default) { Searcher.search(bank, stem, parsed.options, 1) }
                    val top = search.firstOrNull()
                    val repo = if (top == null || top.confidence < 45) {
                        repoIndex?.lookup(stem, parsed.options)?.firstOrNull()
                    } else {
                        null
                    }
                    val answer = top?.let {
                        TextUtil.stripPh(
                            TextUtil.fmtAnswer(TextUtil.mapAnswer(it.q.answer, it.q.options, parsed.options))
                                .ifBlank { it.q.answer ?: "" }
                        )
                    } ?: repo?.answers?.joinToString("/") ?: ""
                    out.add(BatchItem(
                        name,
                        TextUtil.stripPh(stem).ifBlank { "（未识别到题干）" },
                        answer,
                        top?.confidence?.toInt() ?: 0,
                        top?.q?.type ?: "",
                    ))
                }
            } catch (e: Exception) {
                out.add(BatchItem(name, "识别失败：${e.message ?: ""}", "", 0))
            }
            progress = i + 1
            results = out.toList()
        }
        done = true
    }

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().padding(20.dp)) {
                Text("批量识别", style = MaterialTheme.typography.titleLarge)
                Text(
                    "${progress}/${uris.size}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
                if (!done) LinearProgressIndicator(Modifier.fillMaxWidth())
                Spacer(Modifier.height(10.dp))
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(items = results, key = { it.name }) { item ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                        ) {
                            Column(Modifier.padding(12.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(item.name, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    if (item.type.isNotBlank()) {
                                        Spacer(Modifier.width(6.dp))
                                        TypeBadge(item.type)
                                    }
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(item.stem, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                                if (item.answer.isNotBlank()) {
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        "答案 ${item.answer}" + if (item.confidence > 0) " · ${item.confidence}" else "",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Button(onClick = onClose, modifier = Modifier.fillMaxWidth()) {
                    Text(if (done) "关闭" else "取消")
                }
            }
        }
    }
}

@Composable
private fun CropDialog(bitmap: Bitmap, onCancel: () -> Unit, onConfirm: (Bitmap) -> Unit) {
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    var start by remember { mutableStateOf<Offset?>(null) }
    var end by remember { mutableStateOf<Offset?>(null) }

    fun imageRect(w: Float, h: Float): Rect {
        val scale = min(w / bitmap.width, h / bitmap.height)
        val dw = bitmap.width * scale
        val dh = bitmap.height * scale
        val ox = (w - dw) / 2f
        val oy = (h - dh) / 2f
        return Rect(ox, oy, ox + dw, oy + dh)
    }

    fun selection(rect: Rect): Rect {
        val s = start
        val e = end
        if (s == null || e == null) return rect
        val l = min(s.x, e.x).coerceIn(rect.left, rect.right)
        val t = min(s.y, e.y).coerceIn(rect.top, rect.bottom)
        val r = maxOf(s.x, e.x).coerceIn(rect.left, rect.right)
        val b = maxOf(s.y, e.y).coerceIn(rect.top, rect.bottom)
        return if (r - l > 20 && b - t > 20) Rect(l, t, r, b) else rect
    }

    Dialog(onDismissRequest = onCancel, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(color = Color.Black, modifier = Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                Text(
                    "拖动框选题目区域",
                    color = Color.White,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(20.dp),
                )
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .onSizeChanged { boxSize = it }
                        .pointerInput(bitmap) {
                            detectDragGestures(
                                onDragStart = { start = it; end = it },
                                onDrag = { change, _ -> change.consume(); end = change.position },
                            )
                        },
                ) {
                    Image(
                        bitmap.asImageBitmap(),
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Fit,
                    )
                    Canvas(Modifier.fillMaxSize()) {
                        val rect = imageRect(size.width, size.height)
                        val sel = selection(rect)
                        val dim = Color.Black.copy(alpha = 0.55f)
                        drawRect(dim, Offset(0f, 0f), Size(size.width, sel.top))
                        drawRect(dim, Offset(0f, sel.bottom), Size(size.width, size.height - sel.bottom))
                        drawRect(dim, Offset(0f, sel.top), Size(sel.left, sel.height))
                        drawRect(dim, Offset(sel.right, sel.top), Size(size.width - sel.right, sel.height))
                        drawRect(Color.White, sel.topLeft, sel.size, style = Stroke(2.dp.toPx()))
                    }
                }
                Row(
                    Modifier.fillMaxWidth().padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    TextButton(onClick = onCancel, modifier = Modifier.weight(1f)) {
                        Text("取消", color = Color.White)
                    }
                    Button(
                        onClick = {
                            val w = boxSize.width.toFloat()
                            val h = boxSize.height.toFloat()
                            if (w <= 0f || h <= 0f) {
                                onConfirm(bitmap.copy(Bitmap.Config.ARGB_8888, false))
                            } else {
                                val rect = imageRect(w, h)
                                val sel = selection(rect)
                                val scale = rect.width / bitmap.width
                                val x = ((sel.left - rect.left) / scale).toInt().coerceIn(0, bitmap.width - 1)
                                val y = ((sel.top - rect.top) / scale).toInt().coerceIn(0, bitmap.height - 1)
                                val cw = (sel.width / scale).toInt().coerceIn(1, bitmap.width - x)
                                val ch = (sel.height / scale).toInt().coerceIn(1, bitmap.height - y)
                                onConfirm(Bitmap.createBitmap(bitmap, x, y, cw, ch))
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text("识别") }
                }
            }
        }
    }
}

private fun shareAnswer(context: Context, q: Question, queryOptions: List<String>) {
    val options = q.options.orEmpty()
    val answerText = TextUtil.stripPh(
        TextUtil.fmtAnswer(TextUtil.mapAnswer(q.answer ?: "", options, queryOptions)).ifBlank { q.answer ?: "" }
    )
    val text = buildString {
        appendLine(TextUtil.stripPh(q.stem))
        options.forEachIndexed { i, o -> appendLine("${'A' + i}、${TextUtil.stripPh(o)}") }
        appendLine("答案：$answerText")
        append("学法减分练习册 · 离线题库")
    }
    val bmp = answerCard(q, options, answerText)
    val dir = File(context.cacheDir, "shared").apply { mkdirs() }
    val file = File(dir, "answer_${q.id}.png")
    FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_TEXT, text)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, "分享答案"))
}

private fun answerCard(q: Question, options: List<String>, answerText: String): Bitmap {
    val width = 1080
    val pad = 72
    val contentWidth = width - pad * 2
    val ink = 0xFF171917.toInt()
    val muted = 0xFF5A5F57.toInt()
    val green = 0xFF0E6B4E.toInt()
    val paper = 0xFFFBFAF5.toInt()

    fun paint(size: Float, color: Int, bold: Boolean = false) = TextPaint().apply {
        isAntiAlias = true
        textSize = size
        this.color = color
        typeface = Typeface.create(Typeface.DEFAULT, if (bold) Typeface.BOLD else Typeface.NORMAL)
    }

    fun layout(text: String, p: TextPaint): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, p, contentWidth)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(0f, 1.12f)
            .setIncludePad(false)
            .build()

    val typeLabel = typeName(q.type)
    val title = layout(if (typeLabel.isEmpty()) "学法减分练习册 · 答案" else "学法减分练习册 · $typeLabel", paint(38f, muted, true))
    val stem = layout(TextUtil.stripPh(q.stem).ifBlank { "（见配图）" }, paint(48f, ink, true))
    val optionLayouts = options.mapIndexed { i, o ->
        layout("${'A' + i}、${TextUtil.stripPh(o).ifBlank { "（见图）" }}", paint(40f, ink))
    }
    val answer = layout("答案  $answerText", paint(44f, green, true))
    val footer = layout("本地题库 · 完全离线", paint(30f, muted))

    var height = pad * 2 + title.height + 28 + stem.height + 24
    optionLayouts.forEach { height += it.height + 10 }
    height += 24 + answer.height + 32 + footer.height

    val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = AndroidCanvas(bmp)
    canvas.drawColor(paper)
    var y = pad.toFloat()
    title.draw(canvas); y += title.height + 28
    canvas.save(); canvas.translate(pad.toFloat(), y); stem.draw(canvas); canvas.restore(); y += stem.height + 24
    optionLayouts.forEach { l ->
        canvas.save(); canvas.translate(pad.toFloat(), y); l.draw(canvas); canvas.restore()
        y += l.height + 10
    }
    y += 14
    canvas.save(); canvas.translate(pad.toFloat(), y); answer.draw(canvas); canvas.restore()
    y += answer.height + 32
    canvas.save(); canvas.translate(pad.toFloat(), y); footer.draw(canvas); canvas.restore()
    return bmp
}

@Composable
private fun AssetImage(name: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val bitmap = remember(name) { loadAssetBitmap(context, name) }
    var open by remember { mutableStateOf(false) }
    if (bitmap == null) {
        Text(
            "配图缺失：$name",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.tertiary,
        )
        return
    }
    Image(
        bitmap = bitmap.asImageBitmap(),
        contentDescription = "题目配图",
        modifier = modifier
            .heightIn(max = 230.dp)
            .clip(RoundedCornerShape(5.5.dp))
            .clickable { open = true },
        contentScale = ContentScale.Fit,
    )
    if (open) {
        Dialog(
            onDismissRequest = { open = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            var scale by remember { mutableFloatStateOf(1f) }
            var offset by remember { mutableStateOf(Offset.Zero) }
            val transformState = rememberTransformableState { zoomChange, panChange, _ ->
                scale = (scale * zoomChange).coerceIn(1f, 5f)
                offset += panChange
            }
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .pointerInput(Unit) { detectTapGestures { open = false } },
            ) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = "题目配图",
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(8.dp)
                        .graphicsLayer(
                            scaleX = scale,
                            scaleY = scale,
                            translationX = offset.x,
                            translationY = offset.y,
                        )
                        .transformable(transformState),
                    contentScale = ContentScale.Fit,
                )
                Text(
                    "单击关闭 · 双指缩放 · 拖动查看",
                    color = Color.White.copy(alpha = 0.8f),
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp),
                )
            }
        }
    }
}

private fun createCameraUri(context: Context): Uri? {
    return try {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "xf_${System.currentTimeMillis()}.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
        }
        context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
    } catch (e: Exception) {
        null
    }
}

private fun decodeBitmap(context: Context, uri: Uri, maxDim: Int): Bitmap? {
    val resolver = context.contentResolver
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    runCatching { resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) } }
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxDim * 2) sample *= 2

    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    var bitmap = runCatching {
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
    }.getOrNull() ?: return null

    val orientation = runCatching {
        resolver.openInputStream(uri)?.use {
            ExifInterface(it).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL,
            )
        } ?: ExifInterface.ORIENTATION_NORMAL
    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

    val matrix = Matrix()
    when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
        ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
        ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
    }
    if (!matrix.isIdentity) {
        val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (rotated !== bitmap) bitmap.recycle()
        bitmap = rotated
    }

    val max = maxOf(bitmap.width, bitmap.height)
    if (max > maxDim) {
        val scale = maxDim.toFloat() / max
        val scaled = Bitmap.createScaledBitmap(
            bitmap,
            (bitmap.width * scale).toInt().coerceAtLeast(1),
            (bitmap.height * scale).toInt().coerceAtLeast(1),
            true,
        )
        if (scaled !== bitmap) bitmap.recycle()
        bitmap = scaled
    }
    return bitmap
}

private fun parseScreen(lines: List<OcrLine>): Parsed {
    val sorted = lines.sortedWith(compareBy<OcrLine>({ it.y }, { it.x }))
    val kept = mutableListOf<String>()
    val ys = mutableListOf<Float>()
    for (line in sorted) {
        var text = Normalizer.normalize(line.text, Normalizer.Form.NFKC).trim()
        text = stripSymbols(text)
        if (text.isEmpty() || line.y < 0.055f || line.y > 0.93f || isNoise(text)) continue
        kept.add(text)
        ys.add(line.y)
    }

    val stemParts = mutableListOf<String>()
    val optionTexts = mutableListOf<String>()
    var current = -1
    var first = true
    for (i in kept.indices) {
        var text = kept[i]
        val y = ys[i]
        if (first) {
            text = NUM_PREFIX.replace(text, "").trim()
            first = false
            if (text.isEmpty()) continue
        }
        val label = OPT_LABEL.matchEntire(text)
        if (label != null) {
            optionTexts.add(label.groupValues[2].trim())
            current = optionTexts.size - 1
            continue
        }
        if (BOOL_OPT.matches(text)) {
            optionTexts.add(text)
            current = optionTexts.size - 1
            continue
        }
        if (y > 0.84f) continue
        if (current >= 0) {
            optionTexts[current] = joinText(optionTexts[current], text)
        } else {
            stemParts.add(text)
        }
    }
    val stem = stemParts.joinToString("")
    return if (optionTexts.isEmpty()) Parsed(stem, emptyList()) else Parsed(stem, optionTexts)
}

private fun stripSymbols(text: String): String {
    val symbols = "•·-— ♥◆■●○▶►▪"
    var start = 0
    while (start < text.length && symbols.indexOf(text[start]) >= 0) start++
    return text.substring(start).trim()
}

private fun isNoise(text: String): Boolean =
    text in NOISE_WORDS || NOISE_RE.matches(text)

private fun asciiAlnum(c: Char): Boolean =
    c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9'

private fun joinText(a: String, b: String): String {
    if (a.isEmpty()) return b
    if (b.isEmpty()) return a
    return if (asciiAlnum(a.last()) && asciiAlnum(b.first())) "$a $b" else a + b
}

private fun loadAssetBitmap(context: Context, name: String): Bitmap? {
    val f = File(context.filesDir, "images/$name")
    if (f.exists()) {
        return runCatching { BitmapFactory.decodeFile(f.path) }.getOrNull()
    }
    return runCatching {
        context.assets.open("images/$name").use { BitmapFactory.decodeStream(it) }
    }.getOrNull()
}

private val XFShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(10.dp),
    large = RoundedCornerShape(14.dp),
    extraLarge = RoundedCornerShape(20.dp),
)

private val XFTypography = Typography(
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Black,
        fontSize = 30.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.8).sp,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 17.sp,
        lineHeight = 25.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 16.sp,
        lineHeight = 24.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 15.sp,
        lineHeight = 23.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 18.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 17.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.1.sp,
    ),
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF0E6B4E),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD7EEE3),
    onPrimaryContainer = Color(0xFF002015),
    secondary = Color(0xFF4F5B52),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFDDE5DB),
    onSecondaryContainer = Color(0xFF101510),
    tertiary = Color(0xFFA45D00),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFDDB8),
    onTertiaryContainer = Color(0xFF341A00),
    background = Color(0xFFF5F3EC),
    onBackground = Color(0xFF171917),
    surface = Color(0xFFFBFAF5),
    onSurface = Color(0xFF171917),
    surfaceVariant = Color(0xFFE8E5DA),
    onSurfaceVariant = Color(0xFF5A5F57),
    outline = Color(0xFFC9C5B8),
    error = Color(0xFFA23B2A),
    onError = Color(0xFFFFFFFF),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF7ED7AE),
    onPrimary = Color(0xFF003825),
    primaryContainer = Color(0xFF0B4D36),
    onPrimaryContainer = Color(0xFFB7F2D6),
    secondary = Color(0xFFB8C0B6),
    onSecondary = Color(0xFF232B25),
    secondaryContainer = Color(0xFF394139),
    onSecondaryContainer = Color(0xFFD4DCD2),
    tertiary = Color(0xFFE9B05C),
    onTertiary = Color(0xFF4A2800),
    tertiaryContainer = Color(0xFF693C00),
    onTertiaryContainer = Color(0xFFFFDDB8),
    background = Color(0xFF0F1210),
    onBackground = Color(0xFFE6E9E2),
    surface = Color(0xFF161A17),
    onSurface = Color(0xFFE6E9E2),
    surfaceVariant = Color(0xFF242A25),
    onSurfaceVariant = Color(0xFFA9B0A7),
    outline = Color(0xFF3D443E),
    error = Color(0xFFF2B8AE),
    onError = Color(0xFF5F150B),
)

@Composable
private fun XFTheme(content: @Composable () -> Unit) {
    val dark = androidx.compose.foundation.isSystemInDarkTheme()
    MaterialTheme(
        colorScheme = if (dark) DarkColors else LightColors,
        typography = XFTypography,
        shapes = XFShapes,
        content = content,
    )
}
