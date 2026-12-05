package com.r2sync.lite

import android.app.Activity
import android.app.AlertDialog
import android.app.ProgressDialog
import android.content.ContentValues
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.view.ContextMenu
import android.view.MenuItem
import android.view.View
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class MainActivity : Activity() {
    private lateinit var etServer: EditText
    private lateinit var etPass: EditText
    private lateinit var etSearch: EditText
    private lateinit var btnAuth: Button
    private lateinit var tvStatus: TextView
    private lateinit var tvPath: TextView
    private lateinit var tvDashboard: TextView
    private lateinit var tvTransfer: TextView
    private lateinit var lv: ListView
    private lateinit var btnBack: Button
    private lateinit var btnRefresh: Button
    private lateinit var btnNewFolder: Button
    private lateinit var btnUpload: Button
    private lateinit var btnPickDir: Button
    private lateinit var btnToggle: Button
    private lateinit var btnSyncHere: Button
    private lateinit var btnProfiles: Button
    private lateinit var btnSort: Button
    private lateinit var btnBackup: Button
    private lateinit var tvSync: TextView
    private lateinit var tvLog: TextView

    private val prefs by lazy { getSharedPreferences("cfg", MODE_PRIVATE) }
    private val executor = Executors.newSingleThreadExecutor()
    private val transferBusy = AtomicBoolean(false)
    private var authed = false
    private var path = ""
    private var sortByName = false

    private data class Row(val key: String, val folder: Boolean, val size: Long)
    private var rows = listOf<Row>()
    private var shownRows = listOf<Row>()

    companion object {
        private const val REQ_FILES = 1
        private const val REQ_TREE = 2
        private const val REQ_BACKUP = 3
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        etServer = findViewById(R.id.etServer)
        etPass = findViewById(R.id.etPass)
        etSearch = findViewById(R.id.etSearch)
        btnAuth = findViewById(R.id.btnAuth)
        tvStatus = findViewById(R.id.tvStatus)
        tvPath = findViewById(R.id.tvPath)
        tvDashboard = findViewById(R.id.tvDashboard)
        tvTransfer = findViewById(R.id.tvTransfer)
        lv = findViewById(R.id.lvFiles)
        btnBack = findViewById(R.id.btnBack)
        btnRefresh = findViewById(R.id.btnRefresh)
        btnNewFolder = findViewById(R.id.btnNewFolder)
        btnUpload = findViewById(R.id.btnUpload)
        btnPickDir = findViewById(R.id.btnPickDir)
        btnToggle = findViewById(R.id.btnToggle)
        btnSyncHere = findViewById(R.id.btnSyncHere)
        btnProfiles = findViewById(R.id.btnProfiles)
        btnSort = findViewById(R.id.btnSort)
        btnBackup = findViewById(R.id.btnBackup)
        tvSync = findViewById(R.id.tvSync)
        tvLog = findViewById(R.id.tvLog)

        etServer.setText(prefs.getString("server", ""))
        etPass.setText(prefs.getString("pass", ""))
        btnAuth.setOnClickListener { if (authed) logout() else login() }
        btnBack.setOnClickListener { path = parentPath(path); renderRows(); loadList() }
        btnRefresh.setOnClickListener { if (authed) loadList() else toast("Login dulu") }
        btnNewFolder.setOnClickListener { newFolder() }
        btnUpload.setOnClickListener { pickFiles() }
        btnPickDir.setOnClickListener { pickSyncDir() }
        btnToggle.setOnClickListener { toggleSync() }
        btnSyncHere.setOnClickListener { syncHere() }
        btnProfiles.setOnClickListener { showProfiles() }
        btnSort.setOnClickListener { sortByName = !sortByName; btnSort.text = if (sortByName) "URUTKAN: NAMA A-Z" else "URUTKAN: UKURAN TERBESAR"; renderRows() }
        btnBackup.setOnClickListener { pickBackupDir() }
        etSearch.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { renderRows() }
            override fun afterTextChanged(s: android.text.Editable?) {}
        })

        registerForContextMenu(lv)
        lv.setOnItemClickListener { _, _, pos, _ ->
            val r = shownRows[pos]
            if (r.folder) { path = r.key; renderRows(); loadList() } else download(r.key)
        }
        lv.setOnItemLongClickListener { _, _, pos, _ ->
            val r = shownRows[pos]
            AlertDialog.Builder(this).setTitle(r.key.substringAfterLast('/'))
                .setItems(arrayOf("Download", "Hapus")) { _, which ->
                    if (which == 0) download(r.key) else delete(r.key)
                }.show()
            true
        }
        tvSync.text = if (prefs.getBoolean("syncOn", false)) "Auto-sync: ON" else "Auto-sync: OFF"
        updateAuthUI()
    }

    private fun activeBase() = prefs.getString("server", "")!!.trimEnd('/')
    private fun activePass() = prefs.getString("pass", "")!!
    private fun parentPath(p: String): String {
        if (p.isEmpty()) return p
        val parts = p.trimEnd('/').split('/').toMutableList()
        parts.removeAt(parts.size - 1)
        return if (parts.isEmpty()) "" else parts.joinToString("/") + "/"
    }
    private fun updateAuthUI() {
        btnAuth.text = if (authed) "LOGOUT" else "LOGIN"
        tvPath.text = path.ifEmpty { "/" }
        btnBack.isEnabled = path.isNotEmpty()
        listOf(btnRefresh, btnNewFolder, btnUpload, btnPickDir, btnToggle, btnSyncHere, btnBackup).forEach { it.isEnabled = authed }
    }

    private fun login() {
        val base = etServer.text.toString().trim().trimEnd('/')
        val pw = etPass.text.toString()
        if (base.isEmpty() || pw.isEmpty()) { toast("Server & password wajib diisi"); return }
        if (!base.startsWith("https://") && !base.startsWith("http://")) { toast("URL Worker tidak valid"); return }
        tvStatus.text = "Memverifikasi..."
        executor.execute {
            try {
                val (code, body) = Http.postJson("$base/api/verify", JSONObject().put("password", pw).toString())
                val ok = code == 200 && JSONObject(String(body)).optBoolean("success")
                runOnUiThread {
                    if (ok) {
                        authed = true
                        prefs.edit().putString("server", base).putString("pass", pw).apply()
                        tvStatus.text = "Login OK"
                        loadList()
                    } else tvStatus.text = "Login gagal (HTTP $code)"
                    updateAuthUI()
                }
            } catch (e: Exception) { runOnUiThread { tvStatus.text = "Error: ${e.message}" } }
        }
    }
    private fun logout() {
        authed = false
        prefs.edit().remove("pass").apply()
        tvStatus.text = "Logged out"
        updateAuthUI()
    }

    private fun loadList() {
        if (!authed) return
        tvStatus.text = "Memuat daftar..."
        executor.execute {
            try {
                val (code, body) = Http.get("${activeBase()}/list?prefix=" + Uri.encode(path), activePass())
                if (code !in 200..299) throw IllegalStateException("HTTP $code")
                val arr = JSONArray(String(body))
                val out = mutableListOf<Row>()
                var total = 0L
                var files = 0
                var folders = 0
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val folder = o.optBoolean("isFolder")
                    val size = o.optLong("size")
                    out.add(Row(o.optString("name"), folder, size))
                    if (folder) folders++ else { files++; total += size }
                }
                runOnUiThread {
                    rows = out
                    renderRows()
                    tvStatus.text = "${out.size} item"
                    tvDashboard.text = "Folder aktif: ${path.ifEmpty { "/" }}\nItem: ${out.size}  •  File: $files  •  Folder: $folders\nUkuran daftar: ${fmtSize(total)}\nCatatan: ukuran hanya item yang dikembalikan endpoint /list."
                }
            } catch (e: Exception) { runOnUiThread { tvStatus.text = "List error: ${e.message}" } }
        }
    }

    private fun renderRows() {
        val q = etSearch.text.toString().trim().lowercase()
        shownRows = rows.filter { it.key.substringAfterLast('/').lowercase().contains(q) }
            .sortedWith(compareByDescending<Row> { it.folder }.thenBy { if (sortByName) it.key.lowercase() else "" }.thenByDescending { if (!sortByName) it.size else 0L })
        val labels = shownRows.map { r ->
            val name = r.key.removePrefix(path).trimEnd('/')
            if (r.folder) "📁 $name/" else "📄 $name  (${fmtSize(r.size)})"
        }
        lv.adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, labels)
        tvPath.text = path.ifEmpty { "/" }
    }
    private fun fmtSize(b: Long): String = when {
        b < 1024 -> "$b B"
        b < 1048576 -> "${b / 1024} KB"
        b < 1073741824 -> String.format("%.1f MB", b / 1048576.0)
        else -> String.format("%.2f GB", b / 1073741824.0)
    }

    override fun onCreateContextMenu(menu: ContextMenu, v: View, info: ContextMenu.ContextMenuInfo?) {
        super.onCreateContextMenu(menu, v, info); menu.add(0, 1, 0, "Hapus")
    }
    override fun onContextItemSelected(item: MenuItem): Boolean {
        val mi = item.menuInfo as? AdapterView.AdapterContextMenuInfo ?: return super.onContextItemSelected(item)
        if (item.itemId == 1) delete(shownRows[mi.position].key)
        return true
    }
    private fun delete(key: String) {
        executor.execute {
            val code = Http.delete("${activeBase()}/file/" + Uri.encode(key), activePass())
            runOnUiThread { toast(if (code in 200..299) "Dihapus" else "Gagal hapus ($code)"); loadList() }
        }
    }
    private fun newFolder() {
        val input = EditText(this).apply { hint = "nama-folder/" }
        AlertDialog.Builder(this).setTitle("Buat folder").setView(input)
            .setPositiveButton("Buat") { _, _ ->
                val n = input.text.toString().trim()
                if (n.isNotEmpty()) executor.execute {
                    val (code, _) = Http.putEmpty("${activeBase()}/file/" + Uri.encode(path + n.trimEnd('/') + "/"), activePass())
                    runOnUiThread { toast(if (code in 200..299) "Folder dibuat" else "Gagal ($code)"); loadList() }
                }
            }.setNegativeButton("Batal", null).show()
    }

    private fun pickFiles() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE); type = "*/*"; putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        }
        startActivityForResult(i, REQ_FILES)
    }
    private fun pickSyncDir() = startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), REQ_TREE)
    private fun pickBackupDir() = startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), REQ_BACKUP)

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        when (requestCode) {
            REQ_FILES -> {
                val uris = mutableListOf<Uri>()
                data?.clipData?.let { cd -> for (i in 0 until cd.itemCount) uris.add(cd.getItemAt(i).uri) }
                    ?: data?.data?.let { uris.add(it) }
                if (uris.isNotEmpty()) enqueueUploads(uris, path)
            }
            REQ_TREE -> data?.data?.let { uri ->
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addSyncPair(uri, path)
            }
            REQ_BACKUP -> data?.data?.let { uri ->
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                enqueueBackup(uri, path)
            }
        }
    }

    private fun enqueueUploads(uris: List<Uri>, prefix: String) {
        if (!transferBusy.compareAndSet(false, true)) { toast("Transfer sedang berjalan"); return }
        executor.execute {
            var ok = 0
            try {
                uris.forEachIndexed { index, uri ->
                    runOnUiThread { tvTransfer.text = "Upload ${index + 1}/${uris.size}" }
                    val name = queryDisplayName(uri) ?: "file-${System.currentTimeMillis()}"
                    val success = uploadUriWithRetry(uri, prefix + name)
                    if (success) ok++ else log("Upload $name gagal setelah 2 percobaan")
                }
            } catch (e: Exception) { log("Transfer gagal: ${e.message}") }
            finally {
                transferBusy.set(false)
                runOnUiThread { tvTransfer.text = "Transfer selesai: $ok/${uris.size}"; toast("Upload $ok/${uris.size}"); loadList() }
            }
        }
    }

    private fun enqueueBackup(tree: Uri, prefix: String) {
        if (!transferBusy.compareAndSet(false, true)) { toast("Transfer sedang berjalan"); return }
        executor.execute {
            var ok = 0
            var count = 0
            try {
                val found = mutableListOf<Pair<String, Uri>>()
                walkLocal(tree, DocumentsContract.getTreeDocumentId(tree), "", found)
                count = found.size
                found.forEachIndexed { i, item ->
                    runOnUiThread { tvTransfer.text = "Backup ${i + 1}/$count • ${item.first}" }
                    val success = uploadUriWithRetry(item.second, prefix + item.first)
                    if (success) ok++ else log("Backup ${item.first} gagal setelah 2 percobaan")
                }
            } catch (e: Exception) { log("Backup error: ${e.message}") }
            finally {
                transferBusy.set(false)
                runOnUiThread { tvTransfer.text = "Backup selesai: $ok/$count"; toast("Backup $ok/$count"); loadList() }
            }
        }
    }


    private fun uploadUriWithRetry(uri: Uri, key: String): Boolean {
        repeat(2) { attempt ->
            try {
                val input = contentResolver.openInputStream(uri) ?: return false
                input.use { ins ->
                    val (code, _) = Http.putStream("${activeBase()}/file/" + Uri.encode(key), activePass(), ins)
                    if (code in 200..299) return true
                    log("HTTP $code untuk $key (percobaan ${attempt + 1})")
                }
            } catch (e: Exception) {
                log("Transfer $key (percobaan ${attempt + 1}): ${e.message}")
            }
        }
        return false
    }

    private fun walkLocal(tree: Uri, docId: String, rel: String, out: MutableList<Pair<String, Uri>>) {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId)
        contentResolver.query(children, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE), null, null, null)?.use { c ->
            while (c.moveToNext()) {
                val id = c.getString(0); val name = c.getString(1); val mime = c.getString(2)
                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) walkLocal(tree, id, rel + name + "/", out)
                else out.add((rel + name) to DocumentsContract.buildDocumentUriUsingTree(tree, id))
            }
        }
    }
    private fun queryDisplayName(uri: Uri): String? {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) return c.getString(0)
        }
        return null
    }

    private fun download(key: String) {
        if (!transferBusy.compareAndSet(false, true)) { toast("Transfer sedang berjalan"); return }
        executor.execute {
            try {
                runOnUiThread { tvTransfer.text = "Download: ${key.substringAfterLast('/')}" }
                val (code, body) = Http.get("${activeBase()}/file/" + Uri.encode(key), activePass())
                if (code !in 200..299) throw IllegalStateException("HTTP $code")
                saveToDownloads(key.substringAfterLast('/'), body)
                runOnUiThread { toast("Tersimpan di Download/R2SyncLite"); tvTransfer.text = "Download selesai" }
            } catch (e: Exception) { runOnUiThread { toast("Download error: ${e.message}"); tvTransfer.text = "Download gagal" } }
            finally { transferBusy.set(false) }
        }
    }
    private fun saveToDownloads(name: String, bytes: ByteArray) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val cv = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.MIME_TYPE, "application/octet-stream")
                put(MediaStore.Downloads.RELATIVE_PATH, "Download/R2SyncLite")
            }
            val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv)!!
            contentResolver.openOutputStream(uri)!!.use { it.write(bytes) }
        } else {
            val dir = File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS), "R2SyncLite")
            dir.mkdirs(); FileOutputStream(File(dir, name)).use { it.write(bytes) }
        }
    }

    private fun addSyncPair(uri: Uri, prefix: String) {
        val pairs = JSONArray(prefs.getString("syncPairs", "[]") ?: "[]")
        pairs.put(JSONObject().put("tree", uri.toString()).put("prefix", prefix))
        prefs.edit().putString("syncPairs", pairs.toString()).putBoolean("syncOn", true).apply()
        startSyncService(true)
        tvSync.text = "Auto-sync ON • ${pairs.length()} folder lokal"
        toast("Folder sync ditambahkan (${pairs.length()} total)")
    }
    private fun toggleSync() {
        val on = prefs.getBoolean("syncOn", false)
        prefs.edit().putBoolean("syncOn", !on).apply()
        startSyncService(!on)
        tvSync.text = if (on) "Auto-sync: OFF" else "Auto-sync: ON"
        btnToggle.text = if (on) "AUTO-SYNC OFF" else "AUTO-SYNC ON"
        toast(if (on) "Auto-sync dihentikan" else "Auto-sync aktif")
    }
    private fun syncHere() {
        if (!authed) { toast("Login dulu"); return }
        val tree = prefs.getString("tree", null)
        if (tree == null) { pickSyncDir(); return }
        prefs.edit().putString("syncPrefix", path).putBoolean("syncOn", true).apply()
        startSyncService(true)
        tvSync.text = "Auto-sync ON → ${path.ifEmpty { "/" }}"
    }
    private fun startSyncService(on: Boolean) {
        val i = Intent(this, SyncService::class.java).setAction(if (on) "START" else "STOP").putExtra("prefix", path)
        if (on) { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(i) else startService(i) }
        else startService(i)
    }

    private fun showProfiles() {
        val profiles = JSONArray(prefs.getString("profiles", "[]") ?: "[]")
        val labels = mutableListOf<String>()
        for (i in 0 until profiles.length()) {
            val p = profiles.getJSONObject(i)
            labels.add("${p.optString("name")} — ${p.optString("server")}")
        }
        val options = labels.toMutableList().apply { add("＋ Tambah profile baru"); add("Simpan konfigurasi saat ini sebagai profile") }
        AlertDialog.Builder(this).setTitle("Worker Profiles").setItems(options.toTypedArray()) { _, which ->
            when {
                which < profiles.length() -> {
                    val p = profiles.getJSONObject(which)
                    etServer.setText(p.optString("server")); etPass.setText(p.optString("pass"))
                    prefs.edit().putString("server", p.optString("server")).putString("pass", p.optString("pass"))
                        .putString("profileName", p.optString("name")).apply()
                    authed = false; updateAuthUI(); login()
                }
                which == profiles.length() -> profileDialog(null)
                else -> profileDialog(JSONObject().put("server", etServer.text.toString()).put("pass", etPass.text.toString()))
            }
        }.show()
    }
    private fun profileDialog(existing: JSONObject?) {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(24, 8, 24, 0) }
        val name = EditText(this).apply { hint = "Nama profile"; setText(existing?.optString("name") ?: "") }
        val server = EditText(this).apply { hint = "https://worker.workers.dev"; setText(existing?.optString("server") ?: etServer.text) }
        val pass = EditText(this).apply { hint = "Password"; setText(existing?.optString("pass") ?: etPass.text); inputType = 0x81 }
        box.addView(name); box.addView(server); box.addView(pass)
        AlertDialog.Builder(this).setTitle("Simpan Profile").setView(box)
            .setPositiveButton("Simpan") { _, _ ->
                if (name.text.isNullOrBlank() || server.text.isNullOrBlank() || pass.text.isNullOrBlank()) { toast("Semua kolom wajib diisi"); return@setPositiveButton }
                val arr = JSONArray(prefs.getString("profiles", "[]") ?: "[]")
                arr.put(JSONObject().put("name", name.text.toString()).put("server", server.text.toString().trimEnd('/')).put("pass", pass.text.toString()))
                prefs.edit().putString("profiles", arr.toString()).putString("profileName", name.text.toString()).apply()
                toast("Profile disimpan")
            }.setNegativeButton("Batal", null).show()
    }

    private fun log(msg: String) { runOnUiThread { tvLog.append(msg + "\n") } }
    private fun toast(m: String) = Toast.makeText(this, m, Toast.LENGTH_SHORT).show()
    override fun onDestroy() { executor.shutdownNow(); super.onDestroy() }
}
