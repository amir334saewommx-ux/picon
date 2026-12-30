package ir.tasvirpak.app

import android.app.Activity
import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import java.io.IOException
import java.util.UUID
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private val worker = Executors.newSingleThreadExecutor()
    private lateinit var status: TextView
    private lateinit var progress: ProgressBar
    private lateinit var pickButton: Button

    companion object {
        private const val PICK_IMAGE = 4101
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildScreen()
    }

    private fun buildScreen() {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(24), dp(42), dp(24), dp(24))
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }

        val title = TextView(this).apply {
            text = "تصویرپاک"
            textSize = 30f
            setTextColor(0xFF292238.toInt())
            gravity = Gravity.CENTER
            typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD)
        }
        page.addView(title, matchWrap())

        val subtitle = TextView(this).apply {
            text = "پردازش سریع و ذخیره‌سازی تصویر"
            textSize = 15f
            setTextColor(0xFF6B6675.toInt())
            gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, dp(34))
        }
        page.addView(subtitle, matchWrap())

        pickButton = Button(this).apply {
            text = "انتخاب تصویر از گالری"
            textSize = 16f
            isAllCaps = false
            setOnClickListener { openPicker() }
        }
        page.addView(pickButton, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(56)
        ))

        progress = ProgressBar(this).apply { visibility = View.GONE }
        val progressParams = LinearLayout.LayoutParams(dp(42), dp(42)).apply {
            gravity = Gravity.CENTER
            topMargin = dp(28)
        }
        page.addView(progress, progressParams)

        status = TextView(this).apply {
            text = "یک تصویر انتخاب کنید تا نسخه پردازش‌شده ذخیره شود."
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(0xFF514B5B.toInt())
            setPadding(0, dp(20), 0, dp(12))
        }
        page.addView(status, matchWrap())

        val note = TextView(this).apply {
            text = "تصاویر روی گوشی پردازش می‌شوند و به اینترنت ارسال نمی‌شوند. اطلاعات مکانی و متادیتای قابل‌حمل در فایل خروجی باقی نمی‌مانند."
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(0xFF77717F.toInt())
            setPadding(dp(8), dp(28), dp(8), 0)
        }
        page.addView(note, matchWrap())

        setContentView(page)
    }

    private fun openPicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "image/*"
        }
        startActivityForResult(intent, PICK_IMAGE)
    }

    @Deprecated("Using activity result for broad Android 8 compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == PICK_IMAGE && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            processImage(uri)
        }
    }

    private fun processImage(uri: Uri) {
        pickButton.isEnabled = false
        progress.visibility = View.VISIBLE
        status.text = "در حال پردازش تصویر…"

        worker.execute {
            try {
                val mime = contentResolver.getType(uri)?.lowercase() ?: "image/jpeg"
                val bitmap = contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it)
                } ?: throw IOException("خواندن تصویر ناموفق بود.")

                val isPng = mime.contains("png")
                val format = if (isPng) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
                val extension = if (isPng) "png" else "jpg"
                val fileName = "TasvirPak_${UUID.randomUUID()}.$extension"

                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Images.Media.MIME_TYPE, if (isPng) "image/png" else "image/jpeg")
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/TasvirPak")
                        put(MediaStore.Images.Media.IS_PENDING, 1)
                    }
                }

                val outputUri = contentResolver.insert(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values
                ) ?: throw IOException("ساخت فایل خروجی ناموفق بود.")

                try {
                    contentResolver.openOutputStream(outputUri, "w")?.use { output ->
                        val quality = if (isPng) 100 else 100
                        if (!bitmap.compress(format, quality, output)) {
                            throw IOException("ذخیره تصویر ناموفق بود.")
                        }
                        output.flush()
                    } ?: throw IOException("باز کردن فایل خروجی ناموفق بود.")

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val done = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
                        contentResolver.update(outputUri, done, null, null)
                    }
                } catch (e: Exception) {
                    contentResolver.delete(outputUri, null, null)
                    throw e
                } finally {
                    bitmap.recycle()
                }

                runOnUiThread {
                    progress.visibility = View.GONE
                    pickButton.isEnabled = true
                    status.text = "تصویر با موفقیت ذخیره شد:\n$fileName"
                    Toast.makeText(this, "تصویر در گالری ذخیره شد", Toast.LENGTH_LONG).show()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    progress.visibility = View.GONE
                    pickButton.isEnabled = true
                    status.text = "خطا در پردازش تصویر: ${e.message ?: "خطای نامشخص"}"
                }
            }
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun matchWrap() = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
    )

    override fun onDestroy() {
        worker.shutdown()
        super.onDestroy()
    }
}
