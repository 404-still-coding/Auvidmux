package com.example.avworkshop

import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.slider.Slider
import kotlin.math.roundToInt

class MainActivity : AppCompatActivity() {
    private var selectedVideoUri: Uri? = null

    private val pickVideo = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        selectedVideoUri = uri
        findViewById<TextView>(R.id.txtSelectedFile).text = uri?.toString() ?: "No video selected"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

                val root = findViewById<android.view.ViewGroup>(android.R.id.content).getChildAt(0)
        val basePad = (16 * resources.displayMetrics.density).roundToInt()
        if (root != null) {
            ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
                val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
                view.setPadding(
                    basePad + bars.left,
                    basePad + bars.top,
                    basePad + bars.right,
                    basePad + bars.bottom
                )
                insets
            }
        }

        findViewById<Button>(R.id.btnPickVideo).setOnClickListener {
            pickVideo.launch("video/*")
        }

        findViewById<Button>(R.id.btnProcessRemux).setOnClickListener {
            val noise = findViewById<Slider>(R.id.sliderNoise).value
            val eq = findViewById<Slider>(R.id.sliderEq).value
            val comp = findViewById<Slider>(R.id.sliderComp).value
            val status = findViewById<TextView>(R.id.txtStatus)

            if (selectedVideoUri == null) {
                status.text = "Pick a video first."
                return@setOnClickListener
            }
            status.text = "Queued DSP (noise=$noise, eq=$eq, comp=$comp) -> wire FFmpeg/Media3 next"
        }
    }
}
