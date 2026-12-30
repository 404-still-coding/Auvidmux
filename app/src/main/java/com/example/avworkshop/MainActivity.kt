package com.example.avworkshop

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.PorterDuff
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.slider.RangeSlider
import com.google.android.material.slider.Slider
import java.io.File
import java.io.FileOutputStream
import kotlin.math.roundToInt

class MainActivity : AppCompatActivity() {

    private data class ProjectSnapshot(
        val label: String,
        val tab: Int,
        val videoUri: String?,
        val cachedVideoPath: String?,
        val extractedWavPath: String?,
        val activeAudioPath: String?,
        val noiseSampled: Boolean,
        val fullClipSelected: Boolean,
        val editPending: Boolean,
        val editCompleted: Boolean,
        val activeGroup: String,
        val activeReductionTool: String,
        val activeCompEqTool: String?
    )

    private val undoStack = ArrayDeque<ProjectSnapshot>()
    private val redoStack = ArrayDeque<ProjectSnapshot>()

    private var currentTab = 0
    private var selectedVideoUri: Uri? = null
    private var cachedVideoPath: String? = null
    private var extractedWavPath: String? = null
    private var activeAudioPath: String? = null
    private var noiseSampled = false
    private var fullClipSelected = false
    private var editPending = false
    private var editCompleted = false
    private var activeGroup = "reduction"
    private var activeReductionTool = "noise"
    private var activeCompEqTool: String? = null

    private val pickVideo = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@registerForActivityResult
        recordUndo("Pick video")
        selectedVideoUri = uri
        cachedVideoPath = null
        extractedWavPath = null
        activeAudioPath = null
        editCompleted = false
        txtVideoPreview.text = "Selected video:\n$uri"
        txtStatus.text = "Video selected. Tap Extract."
        refreshUi()
    }

    private lateinit var panelExtract: LinearLayout
    private lateinit var panelEdit: LinearLayout
    private lateinit var panelRemux: LinearLayout
    private lateinit var subReductionMenu: LinearLayout
    private lateinit var subCompEqMenu: LinearLayout

    private lateinit var tabExtract: Button
    private lateinit var tabEdit: Button
    private lateinit var tabRemux: Button

    private lateinit var btnGroupReduction: Button
    private lateinit var btnGroupCompEq: Button
    private lateinit var btnToolNoiseReduction: Button
    private lateinit var btnToolClickRemoval: Button
    private lateinit var btnOptEq: Button
    private lateinit var btnOptDeEsser: Button
    private lateinit var btnOptCompressor: Button
    private lateinit var btnOptNormalizer: Button

    private lateinit var txtVideoPreview: TextView
    private lateinit var txtExtractedFile: TextView
    private lateinit var txtActiveAudio: TextView
    private lateinit var txtToolDetails: TextView
    private lateinit var txtRemuxSummary: TextView
    private lateinit var txtStatus: TextView

    private lateinit var noiseProfileRange: RangeSlider
    private lateinit var sliderNoiseStrength: Slider
    private lateinit var btnSampleNoise: Button
    private lateinit var btnSelectAgain: Button
    private lateinit var btnFullClip: Button
    private lateinit var progressEdit: ProgressBar
    private lateinit var progressRemux: ProgressBar

    private lateinit var btnPrimaryAction: Button
    private lateinit var editActionBar: LinearLayout
    private lateinit var btnApplyAction: Button
    private lateinit var btnGoToRemuxAction: Button
    private lateinit var btnSaveAudioAction: Button
    private lateinit var btnSecondaryAction: Button
    private lateinit var btnUndo: Button
    private lateinit var btnRedo: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val root = findViewById<View>(R.id.rootContainer)
        val basePad = (12 * resources.displayMetrics.density).roundToInt()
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

        bindViews()
        wireEvents()
        refreshUi()
    }

    private fun bindViews() {
        tabExtract = findViewById(R.id.tabExtract)
        tabEdit = findViewById(R.id.tabEdit)
        tabRemux = findViewById(R.id.tabRemux)

        btnGroupReduction = findViewById(R.id.btnGroupReduction)
        btnGroupCompEq = findViewById(R.id.btnGroupCompEq)
        btnToolNoiseReduction = findViewById(R.id.btnToolNoiseReduction)
        btnToolClickRemoval = findViewById(R.id.btnToolClickRemoval)
        btnOptEq = findViewById(R.id.btnOptEq)
        btnOptDeEsser = findViewById(R.id.btnOptDeEsser)
        btnOptCompressor = findViewById(R.id.btnOptCompressor)
        btnOptNormalizer = findViewById(R.id.btnOptNormalizer)

        panelExtract = findViewById(R.id.panelExtract)
        panelEdit = findViewById(R.id.panelEdit)
        panelRemux = findViewById(R.id.panelRemux)
        subReductionMenu = findViewById(R.id.subReductionMenu)
        subCompEqMenu = findViewById(R.id.subCompEqMenu)

        txtVideoPreview = findViewById(R.id.txtVideoPreview)
        txtExtractedFile = findViewById(R.id.txtExtractedFile)
        txtActiveAudio = findViewById(R.id.txtActiveAudio)
        txtToolDetails = findViewById(R.id.txtToolDetails)
        txtRemuxSummary = findViewById(R.id.txtRemuxSummary)
        txtStatus = findViewById(R.id.txtStatus)

        noiseProfileRange = findViewById(R.id.noiseProfileRange)
        noiseProfileRange.setValues(10f, 30f)
        sliderNoiseStrength = findViewById(R.id.sliderNoiseStrength)
        sliderNoiseStrength.value = 50f

        btnSampleNoise = findViewById(R.id.btnSampleNoise)
        btnSelectAgain = findViewById(R.id.btnSelectAgain)
        btnFullClip = findViewById(R.id.btnFullClip)
        progressEdit = findViewById(R.id.progressEdit)
        progressRemux = findViewById(R.id.progressRemux)

        btnPrimaryAction = findViewById(R.id.btnPrimaryAction)
        editActionBar = findViewById(R.id.editActionBar)
        btnApplyAction = findViewById(R.id.btnApplyAction)
        btnGoToRemuxAction = findViewById(R.id.btnGoToRemuxAction)
        btnSaveAudioAction = findViewById(R.id.btnSaveAudioAction)
        btnSecondaryAction = findViewById(R.id.btnSecondaryAction)
        btnUndo = findViewById(R.id.btnUndo)
        btnRedo = findViewById(R.id.btnRedo)
    }

    private fun wireEvents() {
        tabExtract.setOnClickListener { switchTab(0) }
        tabEdit.setOnClickListener { switchTab(1) }
        tabRemux.setOnClickListener { switchTab(2) }

        btnUndo.setOnClickListener { performUndo() }
        btnRedo.setOnClickListener { performRedo() }

        btnGroupReduction.setOnClickListener {
            activeGroup = "reduction"
            subReductionMenu.visibility = View.VISIBLE
            subCompEqMenu.visibility = View.GONE
            refreshUi()
        }

        btnGroupCompEq.setOnClickListener {
            activeGroup = "compeq"
            if (activeCompEqTool == null) activeCompEqTool = "eq"
            subReductionMenu.visibility = View.GONE
            subCompEqMenu.visibility = View.VISIBLE
            refreshUi()
        }

        btnToolNoiseReduction.setOnClickListener {
            activeGroup = "reduction"
            activeReductionTool = "noise"
            noiseSampled = false
            fullClipSelected = false
            noiseProfileRange.visibility = View.VISIBLE
            sliderNoiseStrength.visibility = View.GONE
            btnSampleNoise.visibility = View.VISIBLE
            btnSelectAgain.visibility = View.GONE
            btnFullClip.visibility = View.GONE
            txtToolDetails.text = "Slide left/right handles to mark a silent profile, then tap Sample."
            refreshUi()
        }

        btnToolClickRemoval.setOnClickListener {
            activeGroup = "reduction"
            activeReductionTool = "click"
            noiseProfileRange.visibility = View.GONE
            sliderNoiseStrength.visibility = View.VISIBLE
            btnSampleNoise.visibility = View.GONE
            btnSelectAgain.visibility = View.GONE
            btnFullClip.visibility = View.GONE
            txtToolDetails.text = "Click/pop removal ready. Adjust sensitivity and tap Apply."
            editPending = true
            refreshUi()
        }

        btnSampleNoise.setOnClickListener {
            recordUndo("Sample noise profile")
            noiseSampled = true
            btnSampleNoise.visibility = View.GONE
            btnSelectAgain.visibility = View.VISIBLE
            btnFullClip.visibility = View.VISIBLE
            txtToolDetails.text = "Noise profile sampled (${noiseProfileRange.values}). Tap Reselect or Full clip."
            refreshUi()
        }

        btnSelectAgain.setOnClickListener {
            recordUndo("Reset noise profile selection")
            noiseSampled = false
            fullClipSelected = false
            sliderNoiseStrength.visibility = View.GONE
            btnSampleNoise.visibility = View.VISIBLE
            btnSelectAgain.visibility = View.GONE
            btnFullClip.visibility = View.GONE
            txtToolDetails.text = "Selection reset. Slide handles and tap Sample."
            refreshUi()
        }

        btnFullClip.setOnClickListener {
            recordUndo("Select full clip for noise reduction")
            fullClipSelected = true
            btnSelectAgain.visibility = View.GONE
            btnFullClip.visibility = View.GONE
            sliderNoiseStrength.visibility = View.VISIBLE
            txtToolDetails.text = "Full clip highlighted (noise reduction mode). Set strength and tap Apply."
            refreshUi()
        }

        btnOptEq.setOnClickListener {
            activeGroup = "compeq"
            activeCompEqTool = "eq"
            markEditPending("Equalizer adjusted")
        }
        btnOptDeEsser.setOnClickListener {
            activeGroup = "compeq"
            activeCompEqTool = "deesser"
            markEditPending("De-esser adjusted")
        }
        btnOptCompressor.setOnClickListener {
            activeGroup = "compeq"
            activeCompEqTool = "comp"
            markEditPending("Compressor adjusted")
        }
        btnOptNormalizer.setOnClickListener {
            activeGroup = "compeq"
            activeCompEqTool = "norm"
            markEditPending("Normalizer set to YouTube -14 LUFS")
        }

        findViewById<Button>(R.id.btnPlayOriginal).setOnClickListener {
            txtStatus.text = "Previewing original video audio (wire MediaPlayer/ExoPlayer next)."
        }
        findViewById<Button>(R.id.btnPlayEdited).setOnClickListener {
            txtStatus.text = "Previewing edited audio: ${activeAudioPath ?: "none"}"
        }

        btnPrimaryAction.setOnClickListener { onPrimaryActionClicked() }
        btnApplyAction.setOnClickListener { onApplyEditClicked() }
        btnGoToRemuxAction.setOnClickListener {
            recordUndo("Go to Re-mux tab")
            switchTab(2)
        }
        btnSaveAudioAction.setOnClickListener { saveEditedAudio() }
        btnSecondaryAction.setOnClickListener { onSecondaryActionClicked() }
    }

    private fun markEditPending(msg: String) {
        editPending = true
        txtStatus.text = "$msg — tap Apply or Re-mux tab."
        refreshUi()
    }

    private fun onPrimaryActionClicked() {
        when (currentTab) {
            0 -> {
                if (selectedVideoUri == null) {
                    pickVideo.launch("video/*")
                } else if (extractedWavPath == null) {
                    runCacheAndExtractStub()
                } else {
                    switchTab(1)
                }
            }
            2 -> {
                AlertDialog.Builder(this)
                    .setMessage("This action will replace original audio with edited audio. Proceed?")
                    .setPositiveButton("Yes") { _, _ ->
                        runSimulatedProgress(progressRemux, "Re-mux") {
                            recordUndo("Re-mux video")
                            val muxed = File(cacheDir, "remuxed_${System.currentTimeMillis()}.mp4")
                            muxed.writeText("placeholder-remuxed-mp4")
                            val outputDir = getExternalFilesDir(null) ?: cacheDir
                            val savedVideo = File(outputDir, "remuxed_${System.currentTimeMillis()}.mp4")
                            muxed.copyTo(savedVideo, overwrite = true)
                            cachedVideoPath = savedVideo.absolutePath
                            txtStatus.text = "Remuxed & saved -> ${savedVideo.name}"
                        }
                    }
                    .setNegativeButton("No") { dialog, _ ->
                        dialog.dismiss()
                    }
                    .show()
            }
        }
    }

    private fun onApplyEditClicked() {
        if (activeGroup == "reduction" && activeReductionTool == "noise" && fullClipSelected && !editCompleted) {
            runSimulatedProgress(progressEdit, "Clear noise") {
                recordUndo("Clear noise")
                val out = File(cacheDir, "edited_nr_${System.currentTimeMillis()}.wav")
                out.writeText("placeholder-nr-wav")
                activeAudioPath = out.absolutePath
                sliderNoiseStrength.visibility = View.GONE
                editCompleted = true
                editPending = false
                txtStatus.text = "Noise reduced -> ${out.name}"
            }
        } else {
            runSimulatedProgress(progressEdit, "Apply audio edit") {
                recordUndo("Apply audio edit")
                val out = File(cacheDir, "edited_dsp_${System.currentTimeMillis()}.wav")
                out.writeText("placeholder-dsp-wav")
                activeAudioPath = out.absolutePath
                editPending = false
                editCompleted = true
                txtStatus.text = "Applied edit -> ${out.name}"
            }
        }
    }

    private fun saveEditedAudio() {
        val saved = File(getExternalFilesDir(null) ?: cacheDir, "saved_${System.currentTimeMillis()}.wav")
        saved.writeText(activeAudioPath ?: "saved-audio-placeholder")
        txtStatus.text = "Saved audio to ${saved.absolutePath}"
    }

    private fun onSecondaryActionClicked() {
        if (currentTab == 1) {
            saveEditedAudio()
        }
    }

        private fun runCacheAndExtractStub() {
        val uri = selectedVideoUri ?: return
        btnPrimaryAction.isEnabled = false
        txtStatus.text = "Caching video & extracting WAV..."

        Thread {
            try {
                val inputFile = File(cacheDir, "input_video.mp4")
                contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(inputFile).use { output -> input.copyTo(output) }
                } ?: throw IllegalStateException("Cannot open video URI")

                val shortId = Integer.toHexString(uri.toString().hashCode())
                val wavFile = File(cacheDir, "extracted_$shortId.wav")
                val result = WavExtractor.extractToWav(inputFile, wavFile)

                runOnUiThread {
                    recordUndo("Extract audio")
                    cachedVideoPath = inputFile.absolutePath
                    extractedWavPath = result.wavFile.absolutePath
                    activeAudioPath = result.wavFile.absolutePath
                    val sec = if (result.sampleRate > 0 && result.channels > 0) {
                        result.pcmBytes.toDouble() / (result.sampleRate * result.channels * 2)
                    } else {
                        0.0
                    }
                    txtExtractedFile.text =
                        "extracted ${result.wavFile.name} (${result.sampleRate}Hz, ${result.channels}ch, ${"%.1f".format(sec)}s)"
                    txtStatus.text = "Extracted ${result.wavFile.name} (${result.mime}). Tap Go to edit."
                    btnPrimaryAction.isEnabled = true
                    refreshUi()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    txtStatus.text = "Extract failed: ${e.message}"
                    btnPrimaryAction.isEnabled = true
                }
            }
        }.start()
    }


    private fun runSimulatedProgress(bar: ProgressBar, label: String, onDone: () -> Unit) {
        bar.visibility = View.VISIBLE
        bar.progress = 0
        btnPrimaryAction.isEnabled = false
        btnApplyAction.isEnabled = false
        btnGoToRemuxAction.isEnabled = false
        btnSaveAudioAction.isEnabled = false
        btnSecondaryAction.isEnabled = false

        Thread {
            for (p in 20..100 step 20) {
                Thread.sleep(120)
                runOnUiThread {
                    bar.progress = p
                    txtStatus.text = "$label: $p%"
                }
            }
            runOnUiThread {
                onDone()
                bar.visibility = View.GONE
                btnPrimaryAction.isEnabled = true
                btnApplyAction.isEnabled = true
                btnGoToRemuxAction.isEnabled = true
                btnSaveAudioAction.isEnabled = true
                btnSecondaryAction.isEnabled = true
                refreshUi()
            }
        }.start()
    }

    private fun switchTab(tab: Int) {
        currentTab = tab
        refreshUi()
    }

    private fun snapshot(label: String) = ProjectSnapshot(
        label = label,
        tab = currentTab,
        videoUri = selectedVideoUri?.toString(),
        cachedVideoPath = cachedVideoPath,
        extractedWavPath = extractedWavPath,
        activeAudioPath = activeAudioPath,
        noiseSampled = noiseSampled,
        fullClipSelected = fullClipSelected,
        editPending = editPending,
        editCompleted = editCompleted,
        activeGroup = activeGroup,
        activeReductionTool = activeReductionTool,
        activeCompEqTool = activeCompEqTool
    )

    private fun applySnapshot(s: ProjectSnapshot) {
        currentTab = s.tab
        selectedVideoUri = s.videoUri?.let(Uri::parse)
        cachedVideoPath = s.cachedVideoPath
        extractedWavPath = s.extractedWavPath
        activeAudioPath = s.activeAudioPath
        noiseSampled = s.noiseSampled
        fullClipSelected = s.fullClipSelected
        editPending = s.editPending
        editCompleted = s.editCompleted
        activeGroup = s.activeGroup
        activeReductionTool = s.activeReductionTool
        activeCompEqTool = s.activeCompEqTool
        subReductionMenu.visibility = if (activeGroup == "reduction") View.VISIBLE else View.GONE
        subCompEqMenu.visibility = if (activeGroup == "compeq") View.VISIBLE else View.GONE
        refreshUi()
    }

    private fun recordUndo(label: String) {
        undoStack.addLast(snapshot(label))
        redoStack.clear()
    }

    private fun performUndo() {
        if (undoStack.isEmpty()) {
            Toast.makeText(this, "Nothing to undo", Toast.LENGTH_SHORT).show()
            return
        }
        val prev = undoStack.removeLast()
        redoStack.addLast(snapshot(prev.label))
        applySnapshot(prev)
        Toast.makeText(this, "Reverted: ${prev.label}", Toast.LENGTH_SHORT).show()
        txtStatus.text = "Reverted: ${prev.label}"
    }

    private fun performRedo() {
        if (redoStack.isEmpty()) {
            Toast.makeText(this, "Nothing to redo", Toast.LENGTH_SHORT).show()
            return
        }
        val next = redoStack.removeLast()
        undoStack.addLast(snapshot(next.label))
        applySnapshot(next)
        Toast.makeText(this, "Redid: ${next.label}", Toast.LENGTH_SHORT).show()
        txtStatus.text = "Redid: ${next.label}"
    }

    private fun buttonTint(active: Boolean, enabled: Boolean): ColorStateList {
        val baseHex = when {
            !enabled -> "#080808"
            active -> "#1B4332"
            else -> "#0A0A0A"
        }
        val pressedHex = if (enabled) "#1B4332" else "#080808"
        val states = arrayOf(
            intArrayOf(android.R.attr.state_pressed),
            intArrayOf(-android.R.attr.state_enabled),
            intArrayOf()
        )
        val colors = intArrayOf(
            Color.parseColor(pressedHex),
            Color.parseColor("#080808"),
            Color.parseColor(baseHex)
        )
        return ColorStateList(states, colors)
    }

    private fun textTint(enabled: Boolean): ColorStateList {
        val baseColor = if (enabled) Color.WHITE else Color.parseColor("#7A7F85")
        val states = arrayOf(
            intArrayOf(android.R.attr.state_pressed),
            intArrayOf(-android.R.attr.state_enabled),
            intArrayOf()
        )
        val colors = intArrayOf(
            Color.WHITE,
            Color.parseColor("#7A7F85"),
            baseColor
        )
        return ColorStateList(states, colors)
    }

    private fun styleButton(btn: Button, active: Boolean) {
        val enabled = btn.isEnabled
        btn.isClickable = enabled
        btn.isSelected = active
        btn.stateListAnimator = null
        ViewCompat.setBackgroundTintList(btn, buttonTint(active, enabled))
        btn.backgroundTintMode = PorterDuff.Mode.SRC_IN
        btn.setTextColor(textTint(enabled))
    }

    private fun applyButtonStyles() {
        val tabs = listOf(tabExtract, tabEdit, tabRemux)
        tabs.forEachIndexed { idx, tab ->
            styleButton(tab, active = idx == currentTab)
        }

        styleButton(btnGroupReduction, active = activeGroup == "reduction")
        styleButton(btnGroupCompEq, active = activeGroup == "compeq")

        styleButton(btnToolNoiseReduction, active = activeGroup == "reduction" && activeReductionTool == "noise")
        styleButton(btnToolClickRemoval, active = activeGroup == "reduction" && activeReductionTool == "click")

        styleButton(btnOptEq, active = activeGroup == "compeq" && activeCompEqTool == "eq")
        styleButton(btnOptDeEsser, active = activeGroup == "compeq" && activeCompEqTool == "deesser")
        styleButton(btnOptCompressor, active = activeGroup == "compeq" && activeCompEqTool == "comp")
        styleButton(btnOptNormalizer, active = activeGroup == "compeq" && activeCompEqTool == "norm")

        val actionButtons = listOf(
            btnPrimaryAction,
            btnApplyAction,
            btnGoToRemuxAction,
            btnSaveAudioAction,
            btnSecondaryAction,
            btnSampleNoise,
            btnSelectAgain,
            btnFullClip,
            findViewById<Button>(R.id.btnPlayOriginal),
            findViewById<Button>(R.id.btnPlayEdited)
        )
        for (btn in actionButtons) {
            styleButton(btn, active = false)
        }

        btnUndo.isEnabled = undoStack.isNotEmpty()
        btnRedo.isEnabled = redoStack.isNotEmpty()
        styleButton(btnUndo, active = false)
        styleButton(btnRedo, active = false)
    }

    private fun refreshUi() {
        tabExtract.isSelected = currentTab == 0
        tabEdit.isSelected = currentTab == 1
        tabRemux.isSelected = currentTab == 2

        panelExtract.visibility = if (currentTab == 0) View.VISIBLE else View.GONE
        panelEdit.visibility = if (currentTab == 1) View.VISIBLE else View.GONE
        panelRemux.visibility = if (currentTab == 2) View.VISIBLE else View.GONE

        btnUndo.isEnabled = undoStack.isNotEmpty()
        btnRedo.isEnabled = redoStack.isNotEmpty()

        val activeName = activeAudioPath?.substringAfterLast('/') ?: "none"
        txtActiveAudio.text = "Extracted file name: $activeName"
        txtRemuxSummary.text = "Original: ${cachedVideoPath ?: "none"}\nEdited audio: $activeName"

        btnSecondaryAction.visibility = View.GONE

        when (currentTab) {
            0 -> {
                btnPrimaryAction.visibility = View.VISIBLE
                editActionBar.visibility = View.GONE
                btnPrimaryAction.text = when {
                    selectedVideoUri == null -> "Pick video"
                    extractedWavPath == null -> "Extract"
                    else -> "Go to edit"
                }
            }
            1 -> {
                btnPrimaryAction.visibility = View.GONE
                editActionBar.visibility = View.VISIBLE
                btnApplyAction.isEnabled = true
                btnGoToRemuxAction.isEnabled = true
                btnSaveAudioAction.isEnabled = true
            }
            2 -> {
                btnPrimaryAction.visibility = View.VISIBLE
                editActionBar.visibility = View.GONE
                btnPrimaryAction.text = "Re-mux"
            }
        }

        applyButtonStyles()
    }
}
