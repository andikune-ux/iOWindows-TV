package dev.andikune.iowindowstv

import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.text.InputType
import android.view.Gravity
import android.view.KeyEvent
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject

/** SAF-based Windows file manager, limited to the folder tree granted by the user. */
internal class WindowsFileManager(private val activity: MainActivity) {
    private data class Entry(val id: String, val name: String, val mime: String, val size: Long, val parent: String) {
        val directory get() = mime == DocumentsContract.Document.MIME_TYPE_DIR
    }
    private data class TrashInfo(val parent: String, val name: String)
    private val resolver get() = activity.contentResolver
    private val prefs get() = activity.getSharedPreferences("launcher_settings", 0)
    private var tree: Uri?
        get() = prefs.getString(KEY_TREE, null)?.let { runCatching { Uri.parse(it) }.getOrNull() }
        set(value) { prefs.edit().putString(KEY_TREE, value?.toString()).apply() }
    private var dialog: AlertDialog? = null
    private var rootView: LinearLayout? = null
    private var currentId = ""
    private var currentName = "PC ini"
    private var trashMode = false
    private val parents = mutableListOf<Pair<String, String>>()

    fun openComputer() {
        val uri = usableTree()
        if (uri == null) { askForFolder(); return }
        val rootId = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull()
        if (rootId.isNullOrBlank()) {
            tree = null
            askForFolder()
            return
        }
        trashMode = false
        parents.clear()
        currentId = rootId
        currentName = "PC ini"
        show()
    }

    fun openRecycleBin() {
        if (usableTree() == null) { askForFolder(); return }
        val id = ensureTrash()
        if (id.isBlank()) { toast("Recycle Bin tidak dapat dibuat pada folder ini."); return }
        trashMode = true
        parents.clear()
        currentId = id
        currentName = "Recycle Bin"
        show()
    }

    fun onStorageTreeSelected(uri: Uri) {
        val hasReadWriteGrant = activity.contentResolver.persistedUriPermissions.any {
            it.uri == uri && it.isReadPermission && it.isWritePermission
        }
        if (!hasReadWriteGrant) {
            toast("Izin baca dan tulis folder tidak tersimpan. Pilih folder dan izinkan akses kembali.")
            tree = null
            return
        }
        tree = uri
        openComputer()
    }

    private fun usableTree(): Uri? {
        val uri = tree ?: return null
        val granted = activity.contentResolver.persistedUriPermissions.any {
            it.uri == uri && it.isReadPermission && it.isWritePermission
        }
        if (!granted) {
            tree = null
            return null
        }
        return uri
    }

    private fun askForFolder() {
        AlertDialog.Builder(activity).setTitle("PC ini")
            .setMessage("Pilih folder penyimpanan yang akan dikelola File Explorer iOWindows. Akses hanya diberikan ke folder yang Anda pilih.")
            .setPositiveButton("Pilih folder") { _, _ -> activity.requestStorageFolder() }
            .setNegativeButton("Batal", null).show()
    }

    private fun show() {
        dialog?.dismiss()
        val panel = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(activity.dp(12), activity.dp(8), activity.dp(12), activity.dp(10))
        }
        val tools = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        fun addTool(label: String, description: String, action: () -> Unit) {
            tools.addView(activity.taskButton(label, description, action), LinearLayout.LayoutParams(activity.dp(42), activity.dp(40)))
        }
        addTool("‹", "Kembali") { goUp() }
        addTool("＋", "Folder baru") { newFolder() }
        addTool("↻", "Muat ulang") { render() }
        addTool("▤", "Ganti PC ini atau Recycle Bin") {
            if (trashMode) switchToComputer() else switchToTrash()
        }
        addTool("⋯", "Pilihan penyimpanan") { storageOptions() }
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
        dialog?.window?.setLayout(activity.dp(560).coerceAtMost(availableWidth), -2)
        render()
    }

    private fun switchToComputer() {
        val granted = usableTree() ?: run {
            toast("Izin penyimpanan tidak tersedia. Pilih folder kembali.")
            askForFolder()
            return
        }
        trashMode = false
        parents.clear()
        currentId = DocumentsContract.getTreeDocumentId(granted)
        currentName = "PC ini"
        dialog?.setTitle("File Explorer · This PC")
        render()
    }

    private fun switchToTrash() {
        val id = ensureTrash()
        if (id.isBlank()) { toast("Recycle Bin tidak dapat dibuka."); return }
        trashMode = true
        parents.clear()
        currentId = id
        currentName = "Recycle Bin"
        dialog?.setTitle("Recycle Bin")
        render()
    }

    private fun goUp() {
        if (parents.isNotEmpty()) {
            val item = parents.removeAt(parents.lastIndex)
            currentId = item.first; currentName = item.second; render()
        } else if (trashMode) switchToComputer() else dialog?.dismiss()
    }

    private fun render() {
        if (usableTree() == null) {
            dialog?.dismiss()
            rootView = null
            askForFolder()
            return
        }
        val panel = rootView ?: return
        panel.findViewWithTag<TextView>("explorer-path")?.text =
            (parents.map { it.second } + currentName).joinToString("  ›  ")
        val list = panel.findViewWithTag<LinearLayout>("explorer-list") ?: return
        val previousFocusTag = (0 until list.childCount)
            .mapNotNull { list.getChildAt(it).takeIf { child -> child.hasFocus() }?.tag as? String }
            .firstOrNull()
        list.removeAllViews()
        val entries = children(currentId)
            .filterNot { !trashMode && it.name == TRASH_FOLDER }
            .sortedWith(compareBy<Entry> { !it.directory }.thenBy { it.name.lowercase() })
        if (entries.isEmpty()) {
            list.addView(TextView(activity).apply {
                text = if (trashMode) "Recycle Bin kosong." else "Folder ini kosong."
                textSize = activity.scaledSp(12f); setTextColor(0xFFD7DEE8.toInt()); gravity = Gravity.CENTER
                setPadding(activity.dp(12), activity.dp(30), activity.dp(12), activity.dp(30))
            })
        }
        entries.forEach { entry ->
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                setPadding(activity.dp(8), activity.dp(5), activity.dp(8), activity.dp(5))
                background = activity.rounded(0xFF303943.toInt(), 7)
                isFocusable = true; isClickable = true
                tag = entry.id
                contentDescription = if (entry.directory) "Folder ${entry.name}" else "File ${entry.name}"
                setOnClickListener {
                    if (entry.directory && !trashMode) {
                        parents.add(currentId to currentName); currentId = entry.id; currentName = entry.name; render()
                    } else entryMenu(entry)
                }
                setOnLongClickListener { entryMenu(entry); true }
                setOnFocusChangeListener { view, focused ->
                    view.background = activity.rounded(if (focused) 0xFF465A70.toInt() else 0xFF303943.toInt(), 7)
                }
            }
            row.addView(ImageView(activity).apply { setImageResource(icon(entry)); scaleType = ImageView.ScaleType.FIT_CENTER },
                LinearLayout.LayoutParams(activity.dp(34), activity.dp(34)).apply { rightMargin = activity.dp(10) })
            row.addView(LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_VERTICAL
                addView(TextView(activity).apply {
                    text = entry.name; textSize = activity.scaledSp(11f); setTextColor(0xFFF3F6FA.toInt()); maxLines = 1
                })
                addView(TextView(activity).apply {
                    text = if (entry.directory) "Folder" else sizeLabel(entry.size)
                    textSize = activity.scaledSp(9f); setTextColor(0xFFB7C2D0.toInt())
                })
            }, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(TextView(activity).apply {
                text = "›"; textSize = activity.scaledSp(22f); setTextColor(0xFFBFC9D8.toInt()); gravity = Gravity.CENTER
            }, LinearLayout.LayoutParams(activity.dp(24), activity.dp(34)))
            list.addView(row, LinearLayout.LayoutParams(-1, activity.dp(50)).apply { bottomMargin = activity.dp(4) })
        }
        if (trashMode) {
            val empty = activity.taskButton("Kosongkan Recycle Bin", "Hapus permanen semua item") { emptyTrash() }
            empty.textSize = activity.scaledSp(11f)
            list.addView(empty, LinearLayout.LayoutParams(-1, activity.dp(40)).apply { topMargin = activity.dp(8) })
        } else if (entries.isEmpty()) {
            list.addView(activity.taskButton("Pilih lokasi lain", "Pilih folder penyimpanan lain") { activity.requestStorageFolder() },
                LinearLayout.LayoutParams(-1, activity.dp(40)))
        }
        list.post {
            val focusTarget = if (previousFocusTag != null) {
                (0 until list.childCount).map { list.getChildAt(it) }.firstOrNull { it.tag == previousFocusTag }
            } else null
            (focusTarget ?: (0 until list.childCount).map { list.getChildAt(it) }.firstOrNull { it.isFocusable })
                ?.requestFocus()
        }
    }

    private fun icon(entry: Entry): Int = when {
        entry.directory -> R.drawable.ic_file_folder
        entry.mime.startsWith("image/") -> R.drawable.ic_file_image
        entry.mime.startsWith("video/") -> R.drawable.ic_file_video
        entry.mime.startsWith("audio/") -> R.drawable.ic_file_audio
        entry.mime == "application/pdf" || entry.name.endsWith(".pdf", true) -> R.drawable.ic_file_pdf
        else -> R.drawable.ic_file_document
    }

    private fun entryMenu(entry: Entry) {
        val actions = if (trashMode) arrayOf("Pulihkan", "Hapus permanen", "Batal")
            else arrayOf("Buka", "Ganti nama", "Pindahkan ke Recycle Bin", "Batal")
        AlertDialog.Builder(activity).setTitle(entry.name).setItems(actions) { _, which ->
            if (trashMode) when (which) { 0 -> restore(entry); 1 -> permanentDelete(entry) }
            else when (which) {
                0 -> if (entry.directory) {
                    parents.add(currentId to currentName); currentId = entry.id; currentName = entry.name; render()
                } else openFile(entry)
                1 -> rename(entry)
                2 -> trash(entry)
            }
        }.show()
    }

    private fun openFile(entry: Entry) {
        val uri = docUri(entry.id) ?: return
        try {
            activity.startActivity(Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, entry.mime.ifBlank { "*/*" })
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            })
        } catch (_: Exception) { toast("Tidak ada aplikasi yang dapat membuka file ini.") }
    }

    private fun newFolder() {
        val input = EditText(activity).apply { hint = "Nama folder"; inputType = InputType.TYPE_CLASS_TEXT }
        AlertDialog.Builder(activity).setTitle("Folder baru").setView(input)
            .setPositiveButton("Buat") { _, _ ->
                val name = input.text.toString().trim()
                val parent = docUri(currentId)
                val result = if (WindowsFileManagerRules.isValidName(name)) parent?.let { runCatching {
                    DocumentsContract.createDocument(resolver, it, DocumentsContract.Document.MIME_TYPE_DIR, name)
                }.getOrNull() } else null
                if (result == null) toast("Folder tidak dapat dibuat.") else render()
            }.setNegativeButton("Batal", null).show()
    }

    private fun rename(entry: Entry) {
        val input = EditText(activity).apply { setText(entry.name); setSelection(text.length); inputType = InputType.TYPE_CLASS_TEXT }
        AlertDialog.Builder(activity).setTitle("Ganti nama").setView(input)
            .setPositiveButton("Simpan") { _, _ ->
                val name = input.text.toString().trim()
                if (!WindowsFileManagerRules.isValidName(name)) {
                    toast("Nama file atau folder tidak valid.")
                } else if (name != entry.name) {
                    val result = docUri(entry.id)?.let { runCatching { DocumentsContract.renameDocument(resolver, it, name) }.getOrNull() }
                    if (result == null) toast("Nama tidak dapat diubah.") else render()
                }
            }.setNegativeButton("Batal", null).show()
    }

    private fun trash(entry: Entry) {
        val source = docUri(entry.id) ?: return
        val sourceParent = docUri(entry.parent) ?: return
        val binId = ensureTrash()
        if (binId.isBlank()) { toast("Folder Recycle Bin tidak dapat dibuat."); return }
        val bin = docUri(binId) ?: return
        val uniqueName = "${System.currentTimeMillis()}_${entry.name}"
        var moved: Uri? = null
        if (Build.VERSION.SDK_INT >= 24) moved = runCatching {
            DocumentsContract.moveDocument(resolver, source, sourceParent, bin)
        }.getOrNull()
        if (moved == null) {
            moved = copy(source, bin, uniqueName)
            if (moved != null && !deleteTree(source)) {
                deleteTree(moved)
                moved = null
            }
        }
        if (moved == null) { toast("Item tidak dapat dipindahkan ke Recycle Bin."); return }
        val movedId = runCatching { DocumentsContract.getDocumentId(moved!!) }.getOrNull() ?: uniqueName
        saveTrash(movedId, TrashInfo(entry.parent, entry.name))
        toast("Dipindahkan ke Recycle Bin."); render()
    }

    private fun restore(entry: Entry) {
        val info = trashInfo(entry.id)
        val rootId = usableTree()?.let {
            runCatching { DocumentsContract.getTreeDocumentId(it) }.getOrDefault("")
        }.orEmpty()
        val destinationId = info?.parent?.takeIf { docUri(it) != null } ?: rootId
        val source = docUri(entry.id) ?: return
        val sourceParent = docUri(currentId) ?: return
        val destination = docUri(destinationId) ?: return
        val name = info?.name ?: entry.name.substringAfter('_', entry.name)
        var restored: Uri? = null
        if (Build.VERSION.SDK_INT >= 24) restored = runCatching {
            DocumentsContract.moveDocument(resolver, source, sourceParent, destination)
        }.getOrNull()
        if (restored == null) {
            restored = copy(source, destination, name)
            if (restored != null && !deleteTree(source)) {
                deleteTree(restored)
                restored = null
            }
        }
        if (restored == null) { toast("Item tidak dapat dipulihkan."); return }
        val renamed = runCatching { DocumentsContract.renameDocument(resolver, restored!!, name) }.getOrNull()
        if (renamed != null || runCatching { DocumentsContract.getDocumentId(restored!!) }.isSuccess) removeTrash(entry.id)
        toast("Item dipulihkan."); render()
    }

    private fun permanentDelete(entry: Entry) {
        AlertDialog.Builder(activity).setTitle("Hapus permanen?")
            .setMessage("“${entry.name}” tidak dapat dipulihkan setelah dihapus.")
            .setNegativeButton("Batal", null).setPositiveButton("Hapus") { _, _ ->
                val uri = docUri(entry.id)
                if (uri != null && deleteTree(uri)) { removeTrash(entry.id); toast("Item dihapus permanen."); render() }
                else toast("Item tidak dapat dihapus.")
            }.show()
    }

    private fun emptyTrash() {
        AlertDialog.Builder(activity).setTitle("Kosongkan Recycle Bin?")
            .setMessage("Semua item akan dihapus permanen.")
            .setNegativeButton("Batal", null).setPositiveButton("Kosongkan") { _, _ ->
                children(currentId).forEach { item ->
                    val deleted = docUri(item.id)?.let { deleteTree(it) } == true
                    if (deleted) removeTrash(item.id)
                }
                render()
            }.show()
    }

    private fun storageOptions() {
        AlertDialog.Builder(activity).setTitle("Penyimpanan")
            .setItems(arrayOf("Pilih folder penyimpanan", "Buka This PC", "Buka Recycle Bin")) { _, which ->
                when (which) {
                    0 -> activity.requestStorageFolder()
                    1 -> switchToComputer()
                    2 -> switchToTrash()
                }
            }.show()
    }

    private fun ensureTrash(): String {
        val grantedTree = usableTree() ?: return ""
        val rootId = runCatching { DocumentsContract.getTreeDocumentId(grantedTree) }.getOrDefault("")
        if (rootId.isBlank()) return ""
        children(rootId).firstOrNull { it.name == TRASH_FOLDER && it.directory }?.let { return it.id }
        val rootUri = docUri(rootId) ?: return ""
        return runCatching {
            DocumentsContract.createDocument(resolver, rootUri, DocumentsContract.Document.MIME_TYPE_DIR, TRASH_FOLDER)
                ?.let { DocumentsContract.getDocumentId(it) } ?: ""
        }.getOrDefault("")
    }

    private fun children(parentId: String): List<Entry> {
        val grantedTree = usableTree() ?: return emptyList()
        return try {
            val uri = DocumentsContract.buildChildDocumentsUriUsingTree(grantedTree, parentId)
            val columns = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE, DocumentsContract.Document.COLUMN_SIZE
            )
            val result = mutableListOf<Entry>()
            resolver.query(uri, columns, null, null, null)?.use { cursor ->
                val idCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val sizeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                if (idCol >= 0 && nameCol >= 0 && mimeCol >= 0) while (cursor.moveToNext()) {
                    val id = cursor.getString(idCol) ?: continue
                    result.add(Entry(
                        id,
                        cursor.getString(nameCol) ?: "Tanpa nama",
                        cursor.getString(mimeCol) ?: "application/octet-stream",
                        if (sizeCol >= 0 && !cursor.isNull(sizeCol)) cursor.getLong(sizeCol) else 0L,
                        parentId
                    ))
                }
            }
            result
        } catch (_: Exception) { emptyList() }
    }

    private fun docUri(id: String): Uri? = usableTree()?.let {
        runCatching { DocumentsContract.buildDocumentUriUsingTree(it, id) }.getOrNull()
    }

    private fun copy(source: Uri, destinationParent: Uri, name: String): Uri? {
        return try {
            val mime = mimeOf(source)
            if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                val folder = DocumentsContract.createDocument(resolver, destinationParent, mime, name) ?: return null
                val copiedAll = children(DocumentsContract.getDocumentId(source)).all { child ->
                    val childUri = docUri(child.id)
                    childUri != null && copy(childUri, folder, child.name) != null
                }
                if (!copiedAll) {
                    deleteTree(folder)
                    return null
                }
                folder
            } else {
                val target = DocumentsContract.createDocument(resolver, destinationParent, mime, name) ?: return null
                val copied = runCatching {
                    val input = resolver.openInputStream(source) ?: return@runCatching false
                    input.use { src ->
                        val output = resolver.openOutputStream(target, "w") ?: return@runCatching false
                        output.use { dst -> src.copyTo(dst) }
                    }
                    true
                }.getOrDefault(false)
                if (!copied) {
                    runCatching { DocumentsContract.deleteDocument(resolver, target) }
                    return null
                }
                target
            }
        } catch (_: Exception) { null }
    }

    private fun mimeOf(uri: Uri): String = runCatching {
        resolver.query(uri, arrayOf(DocumentsContract.Document.COLUMN_MIME_TYPE), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else "application/octet-stream"
        } ?: "application/octet-stream"
    }.getOrDefault("application/octet-stream")

    private fun deleteTree(uri: Uri): Boolean {
        return try {
            if (mimeOf(uri) == DocumentsContract.Document.MIME_TYPE_DIR) {
                children(DocumentsContract.getDocumentId(uri)).forEach { child ->
                    val childUri = docUri(child.id) ?: return false
                    if (!deleteTree(childUri)) return false
                }
            }
            DocumentsContract.deleteDocument(resolver, uri)
        } catch (_: Exception) { false }
    }

    private fun readTrash(): MutableList<Triple<String, String, String>> {
        val raw = prefs.getString(KEY_TRASH_INDEX, "[]") ?: "[]"
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                Triple(item.optString("id"), item.optString("parent"), item.optString("name"))
            }.toMutableList()
        }.getOrDefault(mutableListOf())
    }

    private fun trashInfo(id: String): TrashInfo? =
        readTrash().firstOrNull { it.first == id }?.let { TrashInfo(it.second, it.third) }

    private fun saveTrash(id: String, info: TrashInfo) {
        val items = readTrash()
        items.removeAll { it.first == id }
        items.add(Triple(id, info.parent, info.name))
        val array = JSONArray()
        items.forEach { (key, parent, name) -> array.put(JSONObject().put("id", key).put("parent", parent).put("name", name)) }
        prefs.edit().putString(KEY_TRASH_INDEX, array.toString()).apply()
    }

    private fun removeTrash(id: String) {
        val array = JSONArray()
        readTrash().filterNot { it.first == id }.forEach { (key, parent, name) ->
            array.put(JSONObject().put("id", key).put("parent", parent).put("name", name))
        }
        prefs.edit().putString(KEY_TRASH_INDEX, array.toString()).apply()
    }

    private fun sizeLabel(bytes: Long): String {
        if (bytes <= 0L) return "File"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        var value = bytes.toDouble(); var index = 0
        while (value >= 1024 && index < units.lastIndex) { value /= 1024; index++ }
        return String.format(java.util.Locale.US, "%.1f %s", value, units[index])
    }

    private fun toast(message: String) = Toast.makeText(activity, message, Toast.LENGTH_SHORT).show()

    companion object {
        private const val KEY_TREE = "windows_file_manager_tree_uri"
        private const val KEY_TRASH_INDEX = "windows_file_manager_trash_index"
        private const val TRASH_FOLDER = ".iowindows_recycle_bin"
    }
}


/** Small platform-independent checks shared by the SAF file manager and unit tests. */
internal object WindowsFileManagerRules {
    fun isValidName(name: String): Boolean {
        val value = name.trim()
        return value.isNotEmpty() &&
            value != "." &&
            value != ".." &&
            value.length <= 255 &&
            value.none { it == '/' || it == '\\' || it.code == 0 }
    }
}
