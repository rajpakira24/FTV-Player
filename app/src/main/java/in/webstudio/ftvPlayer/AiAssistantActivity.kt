package `in`.webstudio.ftvPlayer

import android.content.Intent
import android.os.Bundle
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton

class AiAssistantActivity : AppCompatActivity() {

    private lateinit var adapter: AiVideoAdapter
    private lateinit var queryInput: EditText
    private lateinit var resultTitle: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setTheme(MainActivity.themesList[MainActivity.themeIndex])
        setContentView(R.layout.activity_ai_assistant)

        queryInput = findViewById(R.id.aiQueryInput)
        resultTitle = findViewById(R.id.aiResultTitle)
        val recyclerView = findViewById<RecyclerView>(R.id.aiResultsRV)

        if (MainActivity.videoList.isEmpty()) {
            MainActivity.videoList = getAllVideos(this)
        }

        adapter = AiVideoAdapter(this) { position -> openAiResult(position) }
        recyclerView.layoutManager = LinearLayoutManager(this)
        recyclerView.adapter = adapter

        findViewById<MaterialButton>(R.id.aiBackBtn).setOnClickListener { finish() }
        findViewById<MaterialButton>(R.id.aiSearchBtn).setOnClickListener {
            runSearch(queryInput.text?.toString().orEmpty())
        }
        findViewById<MaterialButton>(R.id.aiChipMovie).setOnClickListener { fillAndSearch("full movie") }
        findViewById<MaterialButton>(R.id.aiChipShort).setOnClickListener { fillAndSearch("short videos") }
        findViewById<MaterialButton>(R.id.aiChipInstagram).setOnClickListener { fillAndSearch("instagram reels") }
        findViewById<MaterialButton>(R.id.aiChipCamera).setOnClickListener { fillAndSearch("camera videos") }

        queryInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                runSearch(queryInput.text?.toString().orEmpty())
                true
            } else false
        }

        showRecommendations()
    }

    private fun fillAndSearch(query: String) {
        queryInput.setText(query)
        queryInput.setSelection(query.length)
        runSearch(query)
    }

    private fun showRecommendations() {
        val results = AiVideoMatcher.recommendations(MainActivity.videoList)
        resultTitle.text = "AI recommendations"
        adapter.submitList(results)
    }

    private fun runSearch(query: String) {
        val results = AiVideoMatcher.find(query, MainActivity.videoList)
        resultTitle.text = if (query.isBlank()) "AI recommendations" else "Best matches"
        adapter.submitList(results)
        if (results.isEmpty()) {
            Toast.makeText(this, "No videos found", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openAiResult(position: Int) {
        val videos = adapter.currentVideos()
        if (position !in videos.indices) return

        MainActivity.searchList = videos
        PlayerActivity.position = position
        PlayerActivity.pipStatus = 2

        startActivity(Intent(this, PlayerActivity::class.java).apply {
            putExtra("class", "SearchedVideos")
        })
    }
}
