package com.riz.player

import android.Manifest
import android.content.ContentUris
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.text.TextUtils
import android.util.LruCache
import android.util.Size
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.AbsListView
import android.widget.ArrayAdapter
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.PopupMenu
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import java.util.concurrent.Executors

private data class Video(val name: String, val duration: String, val uri: Uri, val folder: String)

class MainActivity : AppCompatActivity() {
    private val allVideos = mutableListOf<Video>()
    private val videos = mutableListOf<Video>()
    private val cache = LruCache<Uri, Bitmap>(60)
    private val pool = Executors.newFixedThreadPool(3)
    private lateinit var list: ListView
    private lateinit var folderBtn: TextView

    private val requestPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) loadVideos() else Toast.makeText(this, "Izin video ditolak", Toast.LENGTH_LONG).show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).isAppearanceLightStatusBars = false

        list = ListView(this).apply {
            divider = ColorDrawable(Color.TRANSPARENT)
            dividerHeight = 28
            clipToPadding = false
            setPadding(40, 16, 40, 48)
        }
        list.setOnItemClickListener { _, _, index, _ ->
            startActivity(
                Intent(this, PlayerActivity::class.java)
                    .setData(videos[index].uri)
                    .putExtra("title", videos[index].name)
            )
        }

        val title = TextView(this).apply {
            text = "Videos"
            textSize = 26f
            setTextColor(Color.WHITE)
            setShadowLayer(12f, 0f, 4f, 0x99000000.toInt())
        }

        folderBtn = TextView(this).apply {
            text = "📁 Semua ▾"
            textSize = 13f
            setTextColor(Color.WHITE)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(32, 16, 32, 16)
            apply3DGlass(32f, 12f)
            setOnClickListener { showFolderMenu() }
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(52, 40, 52, 20)
            addView(title, LinearLayout.LayoutParams(0, -2, 1f))
            addView(folderBtn, LinearLayout.LayoutParams(-2, -2))
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = appBackground()
            addView(header)
            addView(list, LinearLayout.LayoutParams(-1, 0, 1f))
        }
        setContentView(root)
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(0, bars.top, 0, bars.bottom)
            insets
        }

        requestPermission.launch(
            if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_VIDEO
            else Manifest.permission.READ_EXTERNAL_STORAGE
        )
    }

    private fun loadVideos() {
        allVideos.clear()
        val collection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        val columns = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.BUCKET_DISPLAY_NAME
        )
        contentResolver.query(collection, columns, null, null, "${MediaStore.Video.Media.DATE_ADDED} DESC")?.use {
            while (it.moveToNext()) {
                val seconds = it.getLong(2) / 1000
                val duration =
                    if (seconds >= 3600) "%d:%02d:%02d".format(seconds / 3600, seconds % 3600 / 60, seconds % 60)
                    else "%d:%02d".format(seconds / 60, seconds % 60)
                val folder = it.getString(3)?.takeIf { f -> f.isNotBlank() } ?: "Internal"
                allVideos += Video(
                    it.getString(1) ?: "Video",
                    duration,
                    ContentUris.withAppendedId(collection, it.getLong(0)),
                    folder
                )
            }
        }
        setupAdapter()
        filterVideos(null)
    }

    private fun setupAdapter() {
        list.adapter = object : ArrayAdapter<Video>(this, 0, videos) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val row = convertView as? LinearLayout ?: buildRow()
                val box = row.getChildAt(0) as FrameLayout
                val thumb = box.getChildAt(0) as ImageView
                val video = videos[position]
                (box.getChildAt(1) as TextView).text = video.duration
                (row.getChildAt(1) as TextView).text = video.name
                thumb.tag = video.uri
                thumb.setImageBitmap(cache[video.uri])
                if (cache[video.uri] == null) pool.execute {
                    val bitmap = runCatching {
                        if (Build.VERSION.SDK_INT >= 29) contentResolver.loadThumbnail(video.uri, Size(320, 192), null)
                        else null
                    }.getOrNull() ?: runCatching {
                        MediaMetadataRetriever().apply {
                            setDataSource(this@MainActivity, video.uri)
                        }.let { r ->
                            val f = r.getFrameAtTime(1_000_000)
                            r.release()
                            f
                        }
                    }.getOrNull() ?: return@execute
                    cache.put(video.uri, bitmap)
                    thumb.post { if (thumb.tag == video.uri) thumb.setImageBitmap(bitmap) }
                }
                return row
            }
        }
    }

    private fun filterVideos(folder: String?) {
        videos.clear()
        if (folder == null) {
            videos.addAll(allVideos)
            folderBtn.text = "📁 Semua ▾"
        } else {
            videos.addAll(allVideos.filter { it.folder == folder })
            folderBtn.text = "📁 $folder ▾"
        }
        (list.adapter as? ArrayAdapter<*>)?.notifyDataSetChanged()
    }

    private fun showFolderMenu() {
        if (allVideos.isEmpty()) return
        val folders = allVideos.groupingBy { it.folder }.eachCount().toList().sortedBy { it.first.lowercase() }
        val popup = PopupMenu(this, folderBtn, Gravity.END)
        popup.menu.add(0, 0, 0, "Semua Folder (${allVideos.size})")
        folders.forEachIndexed { i, (name, count) ->
            popup.menu.add(0, i + 1, 0, "$name ($count)")
        }
        popup.setOnMenuItemClickListener { item ->
            val selected = if (item.itemId == 0) null else folders[item.itemId - 1].first
            filterVideos(selected)
            true
        }
        popup.show()
    }

    private fun buildRow() = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        setPadding(20, 20, 36, 20)
        apply3DGlass(40f, 16f)
        layoutParams = AbsListView.LayoutParams(-1, -2)
        addView(FrameLayout(context).apply {
            clipToOutline = true
            outlineProvider = ViewOutlineProvider.BACKGROUND
            elevation = 8f
            background = GradientDrawable().apply {
                cornerRadius = 28f
                setColor(0x33000000.toInt())
                setStroke(2, 0x4DFFFFFF)
            }
            addView(ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER_CROP }, FrameLayout.LayoutParams(-1, -1))
            addView(TextView(context).apply {
                textSize = 11f
                setTextColor(Color.WHITE)
                setPadding(14, 4, 14, 4)
                background = glassBadge(18f)
            }, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.END).apply { setMargins(0, 0, 12, 12) })
        }, LinearLayout.LayoutParams(288, 168))
        addView(TextView(context).apply {
            textSize = 15f
            setTextColor(Color.WHITE)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            setPadding(32, 0, 0, 0)
        }, LinearLayout.LayoutParams(0, -2, 1f))
    }

    override fun onDestroy() {
        pool.shutdownNow()
        super.onDestroy()
    }
}
