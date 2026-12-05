package com.r2sync.lite

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.provider.DocumentsContract
import org.json.JSONArray
import org.json.JSONObject
import kotlin.concurrent.thread

class SyncService : Service() {
    companion object {
        @Volatile var running = false
            private set
        private const val CHANNEL = "r2sync"
        private const val NOTIF_ID = 10
        private const val INTERVAL_MS = 30_000L
    }
    private var worker: Thread? = null
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "STOP") { stopAll(); return START_NOT_STICKY }
        intent?.getStringExtra("prefix")?.let {
            getSharedPreferences("cfg", MODE_PRIVATE).edit().putString("syncPrefix", it).apply()
        }
        startForegroundNotification()
        if (running) return START_STICKY
        running = true
        worker = thread(name = "r2sync-worker") {
            while (running) {
                try { syncOnce() } catch (_: Exception) {}
                try { Thread.sleep(INTERVAL_MS) } catch (_: InterruptedException) { break }
            }
            running = false
        }
        return START_STICKY
    }

    private fun startForegroundNotification() {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "R2 Sync", NotificationManager.IMPORTANCE_LOW))
        val prefs = getSharedPreferences("cfg", MODE_PRIVATE)
        val pairs = JSONArray(prefs.getString("syncPairs", "[]") ?: "[]")
        val count = if (pairs.length() > 0) pairs.length() else if (prefs.getString("tree", null) != null) 1 else 0
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) Notification.Builder(this, CHANNEL) else Notification.Builder(this)
        val n = builder.setContentTitle("R2 Sync Lite Pro")
            .setContentText("Smart Sync aktif • $count folder")
            .setSmallIcon(android.R.drawable.stat_sys_upload).setOngoing(true).build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else startForeground(NOTIF_ID, n)
    }

    private data class Found(val rel: String, val uri: Uri, val size: Long, val mod: Long)
    private fun syncOnce() {
        val prefs = getSharedPreferences("cfg", MODE_PRIVATE)
        val base = prefs.getString("server", "")?.trimEnd('/') ?: return
        val pw = prefs.getString("pass", "") ?: return
        val pairs = JSONArray(prefs.getString("syncPairs", "[]") ?: "[]")
        if (pairs.length() > 0) {
            for (i in 0 until pairs.length()) {
                val pair = pairs.optJSONObject(i) ?: continue
                syncTree(base, pw, Uri.parse(pair.optString("tree")), pair.optString("prefix"), "pair$i")
            }
        } else {
            val tree = prefs.getString("tree", null) ?: return
            syncTree(base, pw, Uri.parse(tree), prefs.getString("syncPrefix", "") ?: "", "legacy")
        }
    }
    private fun syncTree(base: String, pw: String, tree: Uri, prefix: String, bucket: String) {
        val records = JSONObject(getSharedPreferences("cfg", MODE_PRIVATE).getString("rec_$bucket", "{}") ?: "{}")
        val files = mutableListOf<Found>()
        walk(tree, DocumentsContract.getTreeDocumentId(tree), "", files)
        for (f in files) {
            if (!running) return
            val signature = "${f.size}:${f.mod}"
            if (records.optString(f.rel) == signature) continue
            contentResolver.openInputStream(f.uri)?.use { ins ->
                val (code, _) = Http.putStream("$base/file/" + Uri.encode(prefix + f.rel), pw, ins)
                if (code in 200..299) records.put(f.rel, signature)
            }
        }
        getSharedPreferences("cfg", MODE_PRIVATE).edit().putString("rec_$bucket", records.toString()).apply()
    }
    private fun walk(tree: Uri, docId: String, rel: String, out: MutableList<Found>) {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId)
        contentResolver.query(children, arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        ), null, null, null)?.use { c ->
            while (c.moveToNext()) {
                val id = c.getString(0); val name = c.getString(1)
                val size = if (c.isNull(2)) 0L else c.getLong(2)
                val mod = if (c.isNull(3)) 0L else c.getLong(3)
                val mime = c.getString(4)
                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) walk(tree, id, rel + name + "/", out)
                else out.add(Found(rel + name, DocumentsContract.buildDocumentUriUsingTree(tree, id), size, mod))
            }
        }
    }
    private fun stopAll() {
        running = false
        worker?.interrupt()
        worker = null
        stopSelf()
    }
    override fun onDestroy() { running = false; super.onDestroy() }
}
