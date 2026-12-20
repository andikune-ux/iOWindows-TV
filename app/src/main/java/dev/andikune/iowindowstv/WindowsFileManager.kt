package dev.andikune.iowindowstv

import android.Manifest
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.KeyEvent
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.FileProvider
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

/** File Explorer rooted at shared internal storage; Android access restrictions are shown per folder. */
internal class WindowsFileManager(private val activity: MainActivity) {
    private data class TrashInfo(val originalPath: String, val originalName: String)
    private val prefs get() = activity.getSharedPreferences("launcher_settings", 0)
    private val trashIndex get() = prefs.getString(KEY_TRASH_INDEX, "[]") ?: "[]"
    private var dialog: AlertDialog? = null
    private var rootView: LinearLayout? = null
    private var current = Environment.getExternalStorageDirectory()
    private var trashMode = false
    private val parents = mutableListOf<File>()
    private val bin get() = File(Environment.getExternalStorageDirectory(), TRASH_FOLDER)
    private var accessNoticeShown = false

    fun openComputer() {
        val root = Environment.getExternalStorageDirectory()
        current = root
        parents.clear()
        trashMode = false
        show()
        if (Build.VERSION.SDK_INT >= 30 && !Environment.isExternalStorageManager() && !accessNoticeShown) {
            accessNoticeShown = true
            AlertDialog.Builder(activity).setTitle("Akses penyimpanan terbatas")
                .setMessage("File Explorer langsung membuka Penyimpanan Internal. Tanpa izin 'Kelola semua file', Android dapat menyembunyikan sebagian isi folder dan operasi perubahan dinonaktifkan. Anda tetap dapat melihat folder yang diizinkan.")
                .setPositiveButton("Aktifkan akses lengkap") { _, _ -> requestAllFilesAccess() }
                .setNegativeButton("Lanjutkan read-only", null).show()
        } else if (Build.VERSION.SDK_INT in 23..29 && !hasLegacyStoragePermission()) {
            requestLegacyStoragePermission()
        }
    }

    fun openRecycleBin() {
        current = bin
        parents.clear()
        trashMode = true
        if (hasWriteAccess()) {
            runCatching { if (!bin.exists()) bin.mkdirs() }
        }
        show()
    }

    fun onPermissionResult(grantResults: IntArray) {
        if (grantResults.any { it == PackageManager.PERMISSION_GRANTED }) openComputer()
        else toast("Izin penyimpanan tidak diberikan. File Explorer tetap dalam mode read-only.")
    }

    fun onResume() {
        if (dialog?.isShowing == true) render()
    }

    private fun hasLegacyStoragePermission(): Boolean =
        Build.VERSION.SDK_INT >= 30 ||
            activity.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

    private fun hasWriteAccess(): Boolean = when {
        Build.VERSION.SDK_INT >= 30 -> Environment.isExternalStorageManager()
        Build.VERSION.SDK_INT >= 23 -> activity.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        else -> true
    }

    private fun requestLegacyStoragePermission() {
        if (Build.VERSION.SDK_INT in 23..29) {
            activity.requestPermissions(
                arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE),
                PERMISSION_REQUEST
            )
        }
    }

    private fun requestAllFilesAccess() {
        if (Build.VERSION.SDK_INT < 30) return
        try {
            activity.startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                data = Uri.parse("package:${activity.packageName}")
            })
        } catch (_: Exception) {
            try { activity.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) }
            catch (_: Exception) { toast("Pengaturan akses semua file tidak tersedia pada perangkat ini.") }
        }
    }

    private fun show() {
        dialog?.dismiss()
        val panel = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(activity.dp(12), activity.dp(8), activity.dp(12), activity.dp(10))
        }
        val tools = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        fun addTool(label: String, description: String, action: () -> Unit) {
            tools.addView(activity.taskButton(label, description, action),
                LinearLayout.LayoutParams(activity.dp(42), activity.dp(40)))
        }
        addTool("‹", "Kembali") { goUp() }
        addTool("＋", "Folder baru") { newFolder() }
        addTool("↻", "Muat ulang") { render() }
        addTool("▤", "Ganti This PC atau Recycle Bin") {
            if (trashMode) switchToComputer() else switchToTrash()
        }
        addTool("⋯", "Izin penyimpanan") { storageOptions() }
        panel.addView(tools, LinearLayout.LayoutParams(-1, activity.dp(42)))
        panel.addView(TextView(activity).apply {
            tag = "explorer-path"
            textSize = activity.scaledSp(11f)
            setTextColor(0xFFBFC9D8.toInt())
            setPadding(activity.dp(5), activity.dp(5), activity.dp(5), activity.dp(8))
        })
        val list = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; tag = "explorer-list" }
        panel.addView(ScrollView(activity).apply { isFillViewport = true; addView(list) },
            LinearLayout.LayoutParams(-1, activity.dp(360)))
        rootView = panel
        dialog = AlertDialog.Builder(activity)
            .setTitle(if (trashMode) "Recycle Bin" else "File Explorer · This PC")
            .setView(panel).setNegativeButton("Tutup", null).create()
        dialog?.show()
        dialog?.setOnKeyListener { _, keyCode, event ->
            if (keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_ESCAPE) {
                if (event.action == KeyEvent.ACTION_UP) goUp()
                true
            } else false
        }
        val availableWidth = (activity.resources.displayMetrics.widthPixels - activity.dp(32)).coerceAtLeast(activity.dp(280))
        dialog?.window?.setLayout(activity.dp(620).coerceAtMost(availableWidth), -2)
        render()
    }

    private fun switchToComputer() {
        trashMode = false
        parents.clear()
        current = Environment.getExternalStorageDirectory()
        dialog?.setTitle("File Explorer · This PC")
        render()
    }

    private fun switchToTrash() {
        trashMode = true
        parents.clear()
        current = bin
        if (hasWriteAccess() && !bin.exists()) runCatching { bin.mkdirs() }
        dialog?.setTitle("Recycle Bin")
        render()
    }

    private fun goUp() {
        if (parents.isNotEmpty()) {
            current = parents.removeAt(parents.lastIndex)
            render()
        } else if (trashMode) switchToComputer() else dialog?.dismiss()
    }

    private fun listFiles(folder: File): List<File>? = try {
        folder.listFiles()?.filterNot { !trashMode && folder.absolutePath == Environment.getExternalStorageDirectory().absolutePath && it.name == TRASH_FOLDER }
    } catch (_: SecurityException) { null }

    private fun render() {
        val panel = rootView ?: return
        panel.findViewWithTag<TextView>("explorer-path")?.text =
            (parents.map { it.name } + current.name.ifBlank { "Penyimpanan Internal" }).joinToString("  ›  ")
        val list = panel.findViewWithTag<LinearLayout>("explorer-list") ?: return
        val previousFocusTag = (0 until list.childCount)
            .mapNotNull { list.getChildAt(it).takeIf { child -> child.hasFocus() }?.tag as? String }.firstOrNull()
        list.removeAllViews()
        val items = listFiles(current)
        val entries = items.orEmpty().sortedWith(compareBy<File> { !it.isDirectory }.thenBy { it.name.lowercase(Locale.ROOT) }).toMutableList()
        if (current.absolutePath == Environment.getExternalStorageDirectory().absolutePath) {
            val knownFolders = arrayOf("Alarms", "Android", "Audiobooks", "DCIM", "Documents", "Download", "Movies", "Music", "Notifications", "Pictures", "Podcasts", "Ringtones")
            knownFolders.forEach { name ->
                val known = File(current, name)
                if (known.exists() && entries.none { it.absolutePath == known.absolutePath }) entries.add(known)
            }
            entries.sortWith(compareBy<File> { !it.isDirectory }.thenBy { it.name.lowercase(Locale.ROOT) })
        }
        if (items == null) {
            list.addView(infoText("Android membatasi daftar isi folder ini. Folder penyimpanan standar yang dikenali tetap ditampilkan; isi yang dibatasi hanya dapat dibaca setelah izin tersedia."))
        } else if (entries.isEmpty()) {
            list.addView(infoText(if (trashMode) "Recycle Bin kosong." else "Folder ini kosong."))
        }
        entries.forEach { file ->
            val readable = file.canRead()
            val writable = hasWriteAccess() && file.canWrite()
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(activity.dp(8), activity.dp(5), activity.dp(8), activity.dp(5))
                background = activity.rounded(0xFF303943.toInt(), 7)
                isFocusable = true
                isClickable = true
                tag = file.absolutePath
                contentDescription = (if (file.isDirectory) "Folder " else "File ") + file.name
                setOnClickListener {
                    if (file.isDirectory) {
                        if (!readable) toast("Android membatasi akses ke folder ini.")
                        else { parents.add(current); current = file; render() }
                    } else entryMenu(file)
                }
                setOnLongClickListener { entryMenu(file); true }
                setOnFocusChangeListener { view, focused ->
                    view.background = activity.rounded(if (focused) 0xFF465A70.toInt() else 0xFF303943.toInt(), 7)
                }
            }
            row.addView(ImageView(activity).apply {
                setImageResource(icon(file))
                scaleType = ImageView.ScaleType.FIT_CENTER
                alpha = if (readable) 1f else 0.45f
            }, LinearLayout.LayoutParams(activity.dp(34), activity.dp(34)).apply { rightMargin = activity.dp(10) })
            row.addView(LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_VERTICAL
                addView(TextView(activity).apply {
                    text = file.name
                    textSize = activity.scaledSp(11f)
                    setTextColor(0xFFF3F6FA.toInt())
                    maxLines = 1
                })
                addView(TextView(activity).apply {
                    text = when {
                        !readable -> "Akses dibatasi Android · read-only"
                        file.isDirectory -> "Folder"
                        else -> sizeLabel(file.length())
                    }
                    textSize = activity.scaledSp(9f)
                    setTextColor(0xFFB7C2D0.toInt())
                })
            }, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(TextView(activity).apply {
                text = "›"
                textSize = activity.scaledSp(22f)
                setTextColor(0xFFBFC9D8.toInt())
                gravity = Gravity.CENTER
            }, LinearLayout.LayoutParams(activity.dp(24), activity.dp(34)))
            list.addView(row, LinearLayout.LayoutParams(-1, activity.dp(50)).apply { bottomMargin = activity.dp(4) })
        }
        if (!hasWriteAccess()) list.addView(activity.taskButton("Aktifkan akses semua file", "Buka pengaturan izin Android") {
            requestAllFilesAccess()
        }, LinearLayout.LayoutParams(-1, activity.dp(40)).apply { topMargin = activity.dp(8) })
        if (trashMode && hasWriteAccess()) {
            list.addView(activity.taskButton("Kosongkan Recycle Bin", "Hapus permanen semua item") { emptyTrash() },
                LinearLayout.LayoutParams(-1, activity.dp(40)).apply { topMargin = activity.dp(8) })
        }
        list.post {
            val focusTarget = if (previousFocusTag != null) {
                (0 until list.childCount).map { list.getChildAt(it) }.firstOrNull { it.tag == previousFocusTag }
            } else null
            (focusTarget ?: (0 until list.childCount).map { list.getChildAt(it) }.firstOrNull { it.isFocusable })?.requestFocus()
        }
    }

    private fun infoText(message: String) = TextView(activity).apply {
        text = message
        textSize = activity.scaledSp(11f)
        setTextColor(0xFFD7DEE8.toInt())
        gravity = Gravity.CENTER
        setPadding(activity.dp(16), activity.dp(22), activity.dp(16), activity.dp(22))
    }

    private fun icon(file: File): Int {
        if (file.isDirectory) return R.drawable.ic_file_folder
        val name = file.name.lowercase(Locale.ROOT)
        return when {
            name.endsWith(".jpg") || name.endsWith(".jpeg") || name.endsWith(".png") || name.endsWith(".webp") -> R.drawable.ic_file_image
            name.endsWith(".mp4") || name.endsWith(".mkv") || name.endsWith(".webm") -> R.drawable.ic_file_video
            name.endsWith(".mp3") || name.endsWith(".m4a") || name.endsWith(".wav") || name.endsWith(".ogg") -> R.drawable.ic_file_audio
            name.endsWith(".pdf") -> R.drawable.ic_file_pdf
            else -> R.drawable.ic_file_document
        }
    }

    private fun entryMenu(file: File) {
        if (!hasWriteAccess()) {
            if (!file.isDirectory) openFile(file)
            else toast("Mode read-only: operasi perubahan memerlukan izin penyimpanan.")
            return
        }
        val actions = if (trashMode) arrayOf("Pulihkan", "Hapus permanen", "Batal")
            else if (file.isDirectory) arrayOf("Buka", "Ganti nama", "Pindahkan ke Recycle Bin", "Batal")
            else arrayOf("Buka", "Ganti nama", "Pindahkan ke Recycle Bin", "Batal")
        AlertDialog.Builder(activity).setTitle(file.name).setItems(actions) { _, which ->
            if (trashMode) when (which) { 0 -> restore(file); 1 -> permanentDelete(file) }
            else when (which) {
                0 -> if (file.isDirectory) { parents.add(current); current = file; render() } else openFile(file)
                1 -> rename(file)
                2 -> trash(file)
            }
        }.show()
    }

    private fun openFile(file: File) {
        try {
            val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.fileprovider", file)
            val mime = android.webkit.MimeTypeMap.getSingleton()
                .getMimeTypeFromExtension(file.extension.lowercase(Locale.ROOT)) ?: "*/*"
            activity.startActivity(Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            })
        } catch (_: Exception) { toast("Tidak ada aplikasi yang dapat membuka file ini.") }
    }

    private fun newFolder() {
        if (!hasWriteAccess()) { toast("Izin tulis diperlukan untuk membuat folder."); return }
        val input = EditText(activity).apply { hint = "Nama folder"; inputType = InputType.TYPE_CLASS_TEXT }
        AlertDialog.Builder(activity).setTitle("Folder baru").setView(input)
            .setPositiveButton("Buat") { _, _ ->
                val name = input.text.toString().trim()
                if (!WindowsFileManagerRules.isValidName(name)) toast("Nama folder tidak valid.")
                else if (!File(current, name).mkdir()) toast("Folder tidak dapat dibuat.")
                else render()
            }.setNegativeButton("Batal", null).show()
    }

    private fun rename(file: File) {
        val input = EditText(activity).apply { setText(file.name); setSelection(text.length); inputType = InputType.TYPE_CLASS_TEXT }
        AlertDialog.Builder(activity).setTitle("Ganti nama").setView(input)
            .setPositiveButton("Simpan") { _, _ ->
                val name = input.text.toString().trim()
                if (!WindowsFileManagerRules.isValidName(name)) toast("Nama file atau folder tidak valid.")
                else if (name != file.name) {
                    val target = File(file.parentFile, name)
                    if (target.exists() || !file.renameTo(target)) toast("Nama tidak dapat diubah.")
                    else render()
                }
            }.setNegativeButton("Batal", null).show()
    }

    private fun trash(file: File) {
        if (!hasWriteAccess()) { toast("Izin tulis diperlukan."); return }
        if (file.absolutePath == bin.absolutePath || file.absolutePath.startsWith(bin.absolutePath + File.separator)) return
        if (!bin.exists() && !bin.mkdirs()) { toast("Recycle Bin tidak dapat dibuat."); return }
        val target = uniqueTarget(bin, file.name)
        val moved = file.renameTo(target) || (copyRecursivelySafe(file, target) && deleteRecursivelySafe(file))
        if (!moved) {
            deleteRecursivelySafe(target)
            toast("Item tidak dapat dipindahkan ke Recycle Bin.")
            return
        }
        saveTrash(target, TrashInfo(file.absolutePath, file.name))
        toast("Dipindahkan ke Recycle Bin.")
        render()
    }

    private fun restore(file: File) {
        val info = trashInfo(file)
        val parent = info?.originalPath?.let { File(it).parentFile }?.takeIf { it.isDirectory && it.canWrite() }
            ?: Environment.getExternalStorageDirectory()
        val desired = info?.originalName ?: file.name
        val target = uniqueTarget(parent, desired)
        val restored = file.renameTo(target) || (copyRecursivelySafe(file, target) && deleteRecursivelySafe(file))
        if (!restored) { deleteRecursivelySafe(target); toast("Item tidak dapat dipulihkan."); return }
        removeTrash(file)
        toast(if (target.name == desired) "Item dipulihkan." else "Dipulihkan sebagai ${target.name} karena nama asal sudah digunakan.")
        render()
    }

    private fun permanentDelete(file: File) {
        AlertDialog.Builder(activity).setTitle("Hapus permanen?")
            .setMessage("“${file.name}” tidak dapat dipulihkan setelah dihapus.")
            .setNegativeButton("Batal", null).setPositiveButton("Hapus") { _, _ ->
                if (deleteRecursivelySafe(file)) { removeTrash(file); toast("Item dihapus permanen."); render() }
                else toast("Item tidak dapat dihapus.")
            }.show()
    }

    private fun emptyTrash() {
        AlertDialog.Builder(activity).setTitle("Kosongkan Recycle Bin?")
            .setMessage("Semua item akan dihapus permanen.")
            .setNegativeButton("Batal", null).setPositiveButton("Kosongkan") { _, _ ->
                bin.listFiles()?.forEach { item -> if (deleteRecursivelySafe(item)) removeTrash(item) }
                render()
            }.show()
    }

    private fun storageOptions() {
        val actions = if (Build.VERSION.SDK_INT >= 30)
            arrayOf("Aktifkan akses semua file", "Lanjutkan read-only", "Buka This PC", "Buka Recycle Bin")
        else arrayOf("Minta izin penyimpanan", "Buka This PC", "Buka Recycle Bin")
        AlertDialog.Builder(activity).setTitle("Penyimpanan Internal").setItems(actions) { _, which ->
            if (Build.VERSION.SDK_INT >= 30) when (which) {
                0 -> requestAllFilesAccess()
                1 -> render()
                2 -> switchToComputer()
                3 -> switchToTrash()
            } else when (which) {
                0 -> requestLegacyStoragePermission()
                1 -> switchToComputer()
                2 -> switchToTrash()
            }
        }.show()
    }

    private fun uniqueTarget(parent: File, name: String): File {
        var target = File(parent, name)
        if (!target.exists()) return target
        val base = name.substringBeforeLast('.', name)
        val ext = name.substringAfterLast('.', "").takeIf { it.isNotEmpty() }?.let { ".$it" } ?: ""
        var index = 1
        while (target.exists()) { target = File(parent, "$base ( $index )$ext"); index++ }
        return target
    }

    private fun copyRecursivelySafe(source: File, target: File): Boolean = try {
        if (source.isDirectory) {
            if (!target.mkdir()) return false
            val children = source.listFiles() ?: return false
            for (child in children) {
                if (!copyRecursivelySafe(child, File(target, child.name))) {
                    deleteRecursivelySafe(target)
                    return false
                }
            }
        } else {
            source.inputStream().use { input ->
                target.outputStream().use { output -> input.copyTo(output) }
            }
        }
        true
    } catch (_: Exception) { deleteRecursivelySafe(target); false }

    private fun deleteRecursivelySafe(file: File): Boolean = try {
        if (file.isDirectory) {
            val children = file.listFiles() ?: return false
            for (child in children) if (!deleteRecursivelySafe(child)) return false
        }
        !file.exists() || file.delete()
    } catch (_: Exception) { false }

    private fun readTrash(): MutableList<Triple<String, String, String>> = runCatching {
        val array = JSONArray(trashIndex)
        (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            Triple(item.optString("path"), item.optString("original"), item.optString("name"))
        }.toMutableList()
    }.getOrDefault(mutableListOf())

    private fun trashInfo(file: File): TrashInfo? =
        readTrash().firstOrNull { it.first == file.absolutePath }?.let { TrashInfo(it.second, it.third) }

    private fun saveTrash(file: File, info: TrashInfo) {
        val entries = readTrash()
        entries.removeAll { it.first == file.absolutePath }
        entries.add(Triple(file.absolutePath, info.originalPath, info.originalName))
        persistTrash(entries)
    }

    private fun removeTrash(file: File) {
        persistTrash(readTrash().filterNot { it.first == file.absolutePath })
    }

    private fun persistTrash(entries: List<Triple<String, String, String>>) {
        val array = JSONArray()
        entries.forEach { (path, original, name) ->
            array.put(JSONObject().put("path", path).put("original", original).put("name", name))
        }
        prefs.edit().putString(KEY_TRASH_INDEX, array.toString()).apply()
    }

    private fun sizeLabel(bytes: Long): String {
        if (bytes <= 0L) return "File"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        var value = bytes.toDouble()
        var index = 0
        while (value >= 1024 && index < units.lastIndex) { value /= 1024; index++ }
        return String.format(Locale.US, "%.1f %s", value, units[index])
    }

    private fun toast(message: String) = Toast.makeText(activity, message, Toast.LENGTH_SHORT).show()

    companion object {
        const val PERMISSION_REQUEST = 4105
        private const val KEY_TRASH_INDEX = "windows_file_manager_file_trash_index"
        private const val TRASH_FOLDER = ".iowindows_recycle_bin"
    }
}

/** Small platform-independent checks shared by the file manager and unit tests. */
internal object WindowsFileManagerRules {
    fun isValidName(name: String): Boolean {
        val value = name.trim()
        return value.isNotEmpty() && value != "." && value != ".." && value.length <= 255 &&
            value.none { it == '/' || it == '\\' || it.code == 0 }
    }
}
