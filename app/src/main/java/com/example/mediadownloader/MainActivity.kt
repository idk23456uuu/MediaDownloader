package com.example.mediadownloader

import android.Manifest
import android.app.AlertDialog
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.Gravity
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.concurrent.Executors
import org.json.JSONObject

class MainActivity : AppCompatActivity() {

    private lateinit var urlInput: EditText
    private lateinit var modeSpinner: Spinner
    private lateinit var imageFormatSpinner: Spinner
    private lateinit var statusText: TextView
    private lateinit var downloadBtn: Button
    private lateinit var updateEngineBtn: Button
    private lateinit var loginXBtn: Button

    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val httpClient = OkHttpClient()
    private var isEngineReady = false

    private val cookiesFile: File
        get() = File(filesDir, "cookies.txt")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupUi()
        checkStoragePermission()
        initEngines()
        handleIncomingShare(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingShare(intent)
    }

    private fun setupUi() {
        val root = ScrollView(this)
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 48, 48, 48)
        }

        val title = TextView(this).apply {
            text = "All-in-One Media Downloader"
            textSize = 22f
            setPadding(0, 0, 0, 24)
        }

        urlInput = EditText(this).apply {
            hint = "Dán link video, ảnh hoặc bài viết vào đây..."
            minLines = 2
        }

        val modeLabel = TextView(this).apply {
            text = "1. Chọn loại nội dung muốn tải:"
            setPadding(0, 24, 0, 8)
        }

        modeSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@MainActivity,
                android.R.layout.simple_spinner_dropdown_item,
                listOf(
                    "Video chất lượng cao (MP4)",
                    "Ảnh tĩnh tùy chỉnh định dạng",
                    "Ảnh động (GIF)"
                )
            )
        }

        val formatLabel = TextView(this).apply {
            text = "2. Đuôi ảnh (nếu chọn tải Ảnh tĩnh):"
            setPadding(0, 24, 0, 8)
        }

        imageFormatSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@MainActivity,
                android.R.layout.simple_spinner_dropdown_item,
                listOf("PNG", "JPG", "WEBP")
            )
        }

        downloadBtn = Button(this).apply {
            text = "Bắt đầu tải xuống"
            setOnClickListener { startDownload() }
        }

        loginXBtn = Button(this).apply {
            text = if (cookiesFile.exists()) "Đăng nhập lại X (Đã có Cookie)" else "Đăng nhập X (Tải bài 18+)"
            setOnClickListener { openXLoginDialog() }
        }

        updateEngineBtn = Button(this).apply {
            text = "Cập nhật nhân yt-dlp mới nhất"
            setOnClickListener { updateYoutubeDL() }
        }

        statusText = TextView(this).apply {
            text = "Đang khởi tạo bộ giải mã..."
            textSize = 14f
            gravity = Gravity.START
            setPadding(0, 32, 0, 0)
        }

        container.addView(title)
        container.addView(urlInput)
        container.addView(modeLabel)
        container.addView(modeSpinner)
        container.addView(formatLabel)
        container.addView(imageFormatSpinner)
        container.addView(downloadBtn)
        container.addView(loginXBtn)
        container.addView(updateEngineBtn)
        container.addView(statusText)

        root.addView(container)
        setContentView(root)
    }

    private fun openXLoginDialog() {
        val webView = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.userAgentString =
                "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"
            webViewClient = WebViewClient()
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                1100
            )
            loadUrl("https://x.com/i/flow/login")
        }

        val wrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(webView)
        }

        val dialog = AlertDialog.Builder(this)
            .setTitle("Đăng nhập X để lấy Cookie")
            .setView(wrapper)
            .setPositiveButton("Lưu Cookie & Xong") { _, _ ->
                saveXCookies()
                webView.destroy()
            }
            .setNegativeButton("Đóng") { _, _ ->
                webView.destroy()
            }
            .create()

        dialog.show()
        dialog.window?.clearFlags(
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM
        )
    }

    private fun saveXCookies() {
        val cookieManager = CookieManager.getInstance()
        cookieManager.flush()

        val rawX = cookieManager.getCookie("https://x.com").orEmpty()
        val rawTwitter = cookieManager.getCookie("https://twitter.com").orEmpty()
        val combined = listOf(rawX, rawTwitter).filter { it.isNotBlank() }.joinToString("; ")

        if (combined.isBlank()) {
            updateStatus("Chưa lấy được Cookie. Hãy đăng nhập xong trang chủ X rồi mới bấm Lưu.")
            return
        }

        val sb = StringBuilder("# Netscape HTTP Cookie File\n")
        val seenKeys = mutableSetOf<String>()

        for (part in combined.split(";")) {
            val trimmed = part.trim()
            val eqIdx = trimmed.indexOf('=')
            if (eqIdx <= 0) continue
            val name = trimmed.substring(0, eqIdx).trim()
            val value = trimmed.substring(eqIdx + 1).trim()
            if (seenKeys.add(name)) {
                sb.append(".x.com\tTRUE\t/\tTRUE\t2147483647\t$name\t$value\n")
                sb.append(".twitter.com\tTRUE\t/\tTRUE\t2147483647\t$name\t$value\n")
            }
        }

        cookiesFile.writeText(sb.toString())
        val hasAuth = seenKeys.contains("auth_token")
        loginXBtn.text = "Đăng nhập lại X (Đã có Cookie)"
        updateStatus(
            if (hasAuth) "Đã lưu Cookie X thành công! Bạn có thể tải video ngay."
            else "Đã lưu Cookie tạm (chưa thấy auth_token, nếu vẫn lỗi hãy đăng nhập lại)."
        )
    }

    private fun normalizeUrl(rawUrl: String): String {
        var url = rawUrl.trim()

        // Chuẩn hóa tên miền phụ xhamster
        url = url.replace(
            Regex("https?://([a-z0-9-]+\\.)?xhamster[0-9]*\\.[a-z.]+"),
            "https://xhamster.com"
        )

        // Làm sạch link X/Twitter: bỏ /video/1 và các tham số ?a=...&s=19
        val xMatch = Regex("https?://(www\\.)?(x|twitter)\\.com/([^/]+)/status/(\\d+)").find(url)
        if (xMatch != null) {
            val user = xMatch.groupValues[3]
            val tweetId = xMatch.groupValues[4]
            url = "https://x.com/$user/status/$tweetId"
        }

        return url
    }

    private fun applyCommonOptions(request: YoutubeDLRequest) {
        request.addOption(
            "--user-agent",
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
        )
        if (cookiesFile.exists() && cookiesFile.length() > 0L) {
            request.addOption("--cookies", cookiesFile.absolutePath)
        }
    }

    private fun handleIncomingShare(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT) ?: return
            val urlRegex = "(https?://\\S+)".toRegex()
            val extractedUrl = urlRegex.find(sharedText)?.value ?: sharedText
            urlInput.setText(extractedUrl)
            updateStatus("Đã nhận link chia sẻ: $extractedUrl")
        }
    }

    private fun initEngines() {
        executor.execute {
            try {
                YoutubeDL.getInstance().init(this)
                FFmpeg.getInstance().init(this)
                isEngineReady = true
                updateStatus("Sẵn sàng! Nếu tải bài 18+ trên X, hãy bấm Đăng nhập X trước.")
            } catch (e: Exception) {
                updateStatus("Lỗi khởi tạo: ${e.message}")
            }
        }
    }

    private fun updateYoutubeDL() {
        if (!isEngineReady) return
        setBusy(true)
        updateStatus("Đang kiểm tra và tải bản vá yt-dlp từ GitHub...")
        executor.execute {
            try {
                val status = YoutubeDL.getInstance().updateYoutubeDL(
                    applicationContext,
                    YoutubeDL.UpdateChannel._STABLE
                )
                updateStatus("Kết quả cập nhật: $status")
            } catch (e: Exception) {
                updateStatus("Cập nhật thất bại: ${e.message}")
            } finally {
                setBusy(false)
            }
        }
    }

    private fun startDownload() {
        val rawUrl = urlInput.text.toString().trim()
        if (rawUrl.isEmpty()) {
            updateStatus("Vui lòng dán đường dẫn trước khi tải.")
            return
        }
        if (!isEngineReady) {
            updateStatus("Bộ giải mã chưa sẵn sàng, vui lòng đợi vài giây.")
            return
        }

        val cleanUrl = normalizeUrl(rawUrl)
        val modeIndex = modeSpinner.selectedItemPosition
        val selectedImgExt = imageFormatSpinner.selectedItem.toString()

        setBusy(true)
        executor.execute {
            try {
                when (modeIndex) {
                    0 -> downloadVideo(cleanUrl)
                    1 -> downloadCustomImage(cleanUrl, selectedImgExt)
                    2 -> downloadOrCreateGif(cleanUrl)
                }
            } catch (e: Exception) {
                updateStatus("Lỗi tải xuống: ${e.message}")
            } finally {
                setBusy(false)
            }
        }
    }

    private fun downloadVideo(url: String) {
        updateStatus("Đang bóc tách và tải video...")
        val tempDir = File(cacheDir, "video_dl").apply {
            deleteRecursively()
            mkdirs()
        }

        val request = YoutubeDLRequest(url).apply {
            applyCommonOptions(this)
            addOption("-f", "bestvideo[ext=mp4]+bestaudio[ext=m4a]/best[ext=mp4]/best")
            addOption("--merge-output-format", "mp4")
            addOption("-o", "${tempDir.absolutePath}/%(title).60s.%(ext)s")
        }

        YoutubeDL.getInstance().execute(request) { progress, _, _ ->
            if (progress >= 0) {
                updateStatus("Đang tải video: ${progress.toInt()}%")
            }
        }

        val downloadedFile = tempDir.listFiles()?.firstOrNull()
            ?: throw IllegalStateException("Không tìm thấy file video sau khi tải.")

        saveToPublicDownloads(downloadedFile, "video/mp4")
        downloadedFile.delete()
        updateStatus("Đã lưu video vào thư mục Downloads/MediaDownloader!")
    }

    private fun downloadCustomImage(url: String, ext: String) {
        updateStatus("Đang lấy dữ liệu ảnh...")
        var bytes = fetchBytes(url)
        var bitmap = bytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }

        if (bitmap == null) {
            updateStatus("Đang trích xuất ảnh gốc từ bài đăng...")
            val infoReq = YoutubeDLRequest(url).apply { applyCommonOptions(this) }
            val info = YoutubeDL.getInstance().getInfo(infoReq)
            val thumbUrl = info.thumbnail
                ?: throw IllegalStateException("Không tìm thấy ảnh trong đường dẫn này.")
            bytes = fetchBytes(thumbUrl)
            bitmap = bytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
                ?: throw IllegalStateException("Không thể giải mã dữ liệu ảnh.")
        }

        val mimeType = when (ext) {
            "PNG" -> "image/png"
            "WEBP" -> "image/webp"
            else -> "image/jpeg"
        }
        val compressFormat = when (ext) {
            "PNG" -> Bitmap.CompressFormat.PNG
            "WEBP" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Bitmap.CompressFormat.WEBP_LOSSLESS
            } else {
                @Suppress("DEPRECATION")
                Bitmap.CompressFormat.WEBP
            }
            else -> Bitmap.CompressFormat.JPEG
        }

        val fileName = "IMG_${System.currentTimeMillis()}.${ext.lowercase()}"
        saveBitmapToGallery(bitmap, fileName, mimeType, compressFormat)
        updateStatus("Đã lưu ảnh $fileName vào thư viện Pictures/MediaDownloader!")
    }

    private fun downloadOrCreateGif(url: String) {
        updateStatus("Đang kiểm tra nguồn GIF...")
        val directGifBytes = fetchGifIfDirect(url)
        if (directGifBytes != null) {
            val tempGif = File(cacheDir, "direct_${System.currentTimeMillis()}.gif")
            tempGif.writeBytes(directGifBytes)
            saveToPublicPictures(tempGif, "image/gif", "GIF_${System.currentTimeMillis()}.gif")
            tempGif.delete()
            updateStatus("Đã tải trực tiếp file GIF gốc vào Pictures/MediaDownloader!")
            return
        }

        updateStatus("Đang tải luồng video ngắn để chuyển sang GIF...")
        val tempDir = File(cacheDir, "gif_dl").apply {
            deleteRecursively()
            mkdirs()
        }

        val request = YoutubeDLRequest(url).apply {
            applyCommonOptions(this)
            addOption("-f", "best[ext=mp4]/best")
            addOption("-o", "${tempDir.absolutePath}/source.%(ext)s")
        }
        YoutubeDL.getInstance().execute(request)

        val sourceVideo = tempDir.listFiles()?.firstOrNull()
            ?: throw IllegalStateException("Không lấy được nguồn video để tạo GIF.")

        val outputGif = File(tempDir, "converted_${System.currentTimeMillis()}.gif")
        updateStatus("Đang render ảnh động GIF bằng FFmpeg...")

        val ffmpegDir = File(noBackupFilesDir, "youtubedl-android/packages/ffmpeg")
        val ffmpegBin = File(ffmpegDir, "usr/bin/ffmpeg")
        val ffmpegLib = File(ffmpegDir, "usr/lib")

        val pb = ProcessBuilder(
            ffmpegBin.absolutePath,
            "-y",
            "-i", sourceVideo.absolutePath,
            "-vf", "fps=15,scale=480:-1:flags=lanczos,split[s0][s1];[s0]palettegen[p];[s1][p]paletteuse",
            outputGif.absolutePath
        )
        pb.environment()["LD_LIBRARY_PATH"] = ffmpegLib.absolutePath
        pb.redirectErrorStream(true)

        val process = pb.start()
        val logOutput = process.inputStream.bufferedReader().readText()
        val exitCode = process.waitFor()

        if (exitCode != 0 || !outputGif.exists() || outputGif.length() == 0L) {
            throw IllegalStateException("Chuyển đổi GIF thất bại (mã $exitCode): ${logOutput.takeLast(150)}")
        }

        saveToPublicPictures(outputGif, "image/gif", outputGif.name)
        tempDir.deleteRecursively()
        updateStatus("Đã tạo và lưu ${outputGif.name} vào Pictures/MediaDownloader!")
    }

    private fun fetchBytes(targetUrl: String): ByteArray? {
        return try {
            val req = Request.Builder()
                .url(targetUrl)
                .header("User-Agent", "Mozilla/5.0")
                .build()
            httpClient.newCall(req).execute().use { res ->
                if (res.isSuccessful) res.body?.bytes() else null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchGifIfDirect(targetUrl: String): ByteArray? {
        return try {
            val req = Request.Builder()
                .url(targetUrl)
                .header("User-Agent", "Mozilla/5.0")
                .build()
            httpClient.newCall(req).execute().use { res ->
                val contentType = res.header("Content-Type").orEmpty()
                if (res.isSuccessful && (contentType.contains("image/gif") || targetUrl.lowercase().endsWith(".gif"))) {
                    res.body?.bytes()
                } else {
                    null
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun saveToPublicDownloads(sourceFile: File, mimeType: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, sourceFile.name)
                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/MediaDownloader")
            }
            val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Không thể tạo file trong Downloads.")
            contentResolver.openOutputStream(uri)?.use { out ->
                FileInputStream(sourceFile).use { input -> input.copyTo(out) }
            }
        } else {
            @Suppress("DEPRECATION")
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "MediaDownloader")
            dir.mkdirs()
            sourceFile.copyTo(File(dir, sourceFile.name), overwrite = true)
        }
    }

    private fun saveToPublicPictures(sourceFile: File, mimeType: String, displayName: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
                put(MediaStore.Images.Media.MIME_TYPE, mimeType)
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/MediaDownloader")
            }
            val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Không thể tạo file trong Pictures.")
            contentResolver.openOutputStream(uri)?.use { out ->
                FileInputStream(sourceFile).use { input -> input.copyTo(out) }
            }
        } else {
            @Suppress("DEPRECATION")
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "MediaDownloader")
            dir.mkdirs()
            sourceFile.copyTo(File(dir, displayName), overwrite = true)
        }
    }

    private fun saveBitmapToGallery(
        bitmap: Bitmap,
        displayName: String,
        mimeType: String,
        format: Bitmap.CompressFormat
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
                put(MediaStore.Images.Media.MIME_TYPE, mimeType)
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/MediaDownloader")
            }
            val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Không thể lưu ảnh vào MediaStore.")
            contentResolver.openOutputStream(uri)?.use { out ->
                bitmap.compress(format, 100, out)
            }
        } else {
            @Suppress("DEPRECATION")
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "MediaDownloader")
            dir.mkdirs()
            FileOutputStream(File(dir, displayName)).use { out ->
                bitmap.compress(format, 100, out)
            }
        }
    }

    private fun checkStoragePermission() {
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED
            ) {
                ActivityCompat.requestPermissions(
                    this,
                    arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE),
                    100
                )
            }
        }
    }

    private fun updateStatus(message: String) {
        mainHandler.post {
            statusText.text = message
        }
    }

    private fun setBusy(busy: Boolean) {
        mainHandler.post {
            downloadBtn.isEnabled = !busy
            updateEngineBtn.isEnabled = !busy
            loginXBtn.isEnabled = !busy
        }
    }
}
