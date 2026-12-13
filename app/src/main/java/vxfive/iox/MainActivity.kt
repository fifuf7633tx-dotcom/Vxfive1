package vxfive.iox

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.concurrent.thread

data class Video(val id: String, val title: String, val channel: String, val thumb: String)

class MainActivity : AppCompatActivity() {
    private val items = mutableListOf<Video>()
    private lateinit var adapter: VideoAdapter
    private lateinit var status: TextView
    private val prefs by lazy { getSharedPreferences("vxfive", Context.MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        status = findViewById(R.id.tvStatus)
        val et = findViewById<EditText>(R.id.etSearch)
        adapter = VideoAdapter(items) { showActions(it) }
        findViewById<RecyclerView>(R.id.list).apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = this@MainActivity.adapter
        }
        findViewById<View>(R.id.btnSearch).setOnClickListener { search(et.text.toString()) }
        et.setOnEditorActionListener { _, id, _ ->
            if (id == EditorInfo.IME_ACTION_SEARCH) { search(et.text.toString()); true } else false
        }
        findViewById<View>(R.id.btnSettings).setOnClickListener { showSettings() }
    }

    private fun search(q: String) {
        if (q.isBlank()) return
        status.text = "Searching..."
        thread {
            try {
                val url = "https://www.youtube.com/results?sp=EgIQAQ%253D%253D&search_query=" +
                    URLEncoder.encode(q, "UTF-8")
                val html = get(url)
                val marker = "ytInitialData = "
                val m = html.indexOf(marker)
                if (m < 0) throw Exception("Could not read results")
                val start = html.indexOf('{', m)
                val end = html.indexOf(";</script>", start)
                val data = JSONObject(html.substring(start, end))
                val list = mutableListOf<Video>()
                collect(data, list)
                runOnUiThread {
                    items.clear(); items.addAll(list.distinctBy { it.id }); adapter.notifyDataSetChanged()
                    status.text = "${items.size} results"
                }
            } catch (e: Exception) {
                runOnUiThread { status.text = "Error: ${e.message}" }
            }
        }
    }

    private fun collect(node: Any?, out: MutableList<Video>) {
        when (node) {
            is JSONObject -> {
                val vr = node.optJSONObject("videoRenderer")
                if (vr != null) {
                    val id = vr.optString("videoId")
                    val title = vr.optJSONObject("title")?.optJSONArray("runs")?.optJSONObject(0)?.optString("text") ?: ""
                    val ch = vr.optJSONObject("ownerText")?.optJSONArray("runs")?.optJSONObject(0)?.optString("text") ?: ""
                    if (id.isNotEmpty() && title.isNotEmpty())
                        out.add(Video(id, title, ch, "https://i.ytimg.com/vi/$id/mqdefault.jpg"))
                }
                val keys = node.keys()
                while (keys.hasNext()) collect(node.opt(keys.next()), out)
            }
            is JSONArray -> for (i in 0 until node.length()) collect(node.opt(i), out)
        }
    }

    private fun showActions(v: Video) {
        AlertDialog.Builder(this)
            .setTitle(v.title)
            .setItems(arrayOf("Download via GitHub", "Open in YouTube")) { _, which ->
                if (which == 0) dispatchDownload(v) else
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=${v.id}")))
            }.show()
    }

    private fun dispatchDownload(v: Video) {
        val repo = prefs.getString("repo", "") ?: ""
        val token = prefs.getString("token", "") ?: ""
        if (repo.isBlank() || token.isBlank()) { toast("Add GitHub repo and token in Settings"); showSettings(); return }
        toast("Sending to GitHub...")
        thread {
            try {
                val c = URL("https://api.github.com/repos/$repo/actions/workflows/download.yml/dispatches")
                    .openConnection() as HttpURLConnection
                c.requestMethod = "POST"
                c.setRequestProperty("Authorization", "Bearer $token")
                c.setRequestProperty("Accept", "application/vnd.github+json")
                c.doOutput = true
                val json = """{"ref":"main","inputs":{"url":"https://www.youtube.com/watch?v=${v.id}"}}"""
                c.outputStream.use { it.write(json.toByteArray()) }
                val code = c.responseCode
                runOnUiThread {
                    if (code == 204) {
                        toast("Download started on GitHub")
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/$repo/actions")))
                    } else toast("GitHub error $code")
                }
            } catch (e: Exception) { runOnUiThread { toast("Error: ${e.message}") } }
        }
    }

    private fun showSettings() {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 24, 48, 0) }
        fun field(hint: String, key: String) = EditText(this).apply {
            this.hint = hint; setText(prefs.getString(key, "")); setSingleLine(); box.addView(this)
        }
        val repo = field("GitHub repo (owner/name)", "repo")
        val token = field("GitHub token (Actions access)", "token")
        AlertDialog.Builder(this).setTitle("Settings").setView(box)
            .setPositiveButton("Save") { _, _ ->
                prefs.edit().putString("repo", repo.text.toString().trim())
                    .putString("token", token.text.toString().trim()).apply()
            }.setNegativeButton("Cancel", null).show()
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    private fun get(u: String): String {
        val c = URL(u).openConnection() as HttpURLConnection
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/120.0 Mobile Safari/537.36")
        c.setRequestProperty("Accept-Language", "en-US,en;q=0.9")
        c.setRequestProperty("Cookie", "CONSENT=YES+1; SOCS=CAI")
        c.connectTimeout = 15000; c.readTimeout = 20000
        if (c.responseCode != 200) throw Exception("HTTP ${c.responseCode}")
        return c.inputStream.bufferedReader().readText()
    }
}

class VideoAdapter(private val items: List<Video>, private val onClick: (Video) -> Unit) :
    RecyclerView.Adapter<VideoAdapter.VH>() {
    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val thumb: ImageView = v.findViewById(R.id.thumb)
        val title: TextView = v.findViewById(R.id.title)
        val channel: TextView = v.findViewById(R.id.channel)
    }
    override fun onCreateViewHolder(p: ViewGroup, t: Int) =
        VH(LayoutInflater.from(p.context).inflate(R.layout.item_video, p, false))
    override fun getItemCount() = items.size
    override fun onBindViewHolder(h: VH, i: Int) {
        val v = items[i]
        h.title.text = v.title
        h.channel.text = v.channel
        h.thumb.setImageBitmap(null)
        h.thumb.tag = v.thumb
        thread {
            try {
                val bmp: Bitmap = BitmapFactory.decodeStream(URL(v.thumb).openStream())
                h.thumb.post { if (h.thumb.tag == v.thumb) h.thumb.setImageBitmap(bmp) }
            } catch (_: Exception) {}
        }
        h.itemView.setOnClickListener { onClick(v) }
    }
}
