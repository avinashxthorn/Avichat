package com.avichat.app

import android.Manifest
import android.content.*
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import android.text.InputType
import android.view.*
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import io.livekit.android.LiveKit
import io.livekit.android.RoomOptions
import io.livekit.android.e2ee.E2EEOptions
import io.livekit.android.audio.ScreenAudioCapturer
import io.livekit.android.events.RoomEvent
import io.livekit.android.events.collect
import io.livekit.android.renderer.TextureViewRenderer
import io.livekit.android.room.Room
import io.livekit.android.room.participant.VideoTrackPublishDefaults
import io.livekit.android.room.track.*
import io.livekit.android.room.track.screencapture.ScreenCaptureParams
import livekit.org.webrtc.RendererCommon
import kotlinx.coroutines.*
import org.json.JSONObject
import java.net.URL
import javax.net.ssl.HttpsURLConnection

class MainActivity : ComponentActivity() {
    private val bg = Color.parseColor("#11121B")
    private val panel = Color.parseColor("#202130")
    private val ink = Color.parseColor("#F6F3FF")
    private val muted = Color.parseColor("#B1AFC6")
    private val violet = Color.parseColor("#B9A5FF")
    private val red = Color.parseColor("#EE6278")
    private var room: Room? = null
    private var observer: Job? = null
    private var connecting: Job? = null
    private var action: Job? = null
    private var audioCapture: ScreenAudioCapturer? = null
    private var microphone = true
    private var camera = true
    private var sharing = false
    private var front = true
    private var connected = false
    private var full = false
    private var manual = false
    private lateinit var endpoint: EditText
    private lateinit var credential: EditText
    private lateinit var encryptionKey: EditText
    private lateinit var status: TextView
    private lateinit var join: Button
    private lateinit var progress: ProgressBar
    private lateinit var callStatus: TextView
    private lateinit var empty: TextView
    private lateinit var remoteView: TextureViewRenderer
    private lateinit var selfView: TextureViewRenderer
    private lateinit var pipView: TextureViewRenderer
    private lateinit var selfFrame: FrameLayout
    private lateinit var pipFrame: FrameLayout
    private lateinit var controls: LinearLayout
    private lateinit var topBar: LinearLayout
    private lateinit var micButton: Button
    private lateinit var camButton: Button
    private lateinit var shareButton: Button
    private var remoteTrack: VideoTrack? = null
    private var selfTrack: VideoTrack? = null
    private var pipTrack: VideoTrack? = null
    private var viewsReady = false
    private val prefs by lazy { getSharedPreferences("settings", MODE_PRIVATE) }
    private val permissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (allowed()) connect() else setHomeStatus("Camera and microphone permissions are required.")
    }
    private val screenPermission = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK && result.data != null && connected) {
            runAction { startSharing(result.data!!) }
        } else if (connected) notify("Screen sharing was cancelled.")
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (room != null || connecting?.isActive == true) {
                    if (full) toggleFull() else android.app.AlertDialog.Builder(this@MainActivity)
                        .setTitle("Leave the call?").setNegativeButton("Stay", null)
                        .setPositiveButton("Leave") { _, _ -> leave() }.show()
                } else finish()
            }
        })
        showHome()
    }
    private fun dp(n: Int) = (n * resources.displayMetrics.density + 0.5f).toInt()
    private fun shape(color: Int, radius: Int = 18, stroke: Int? = null) = GradientDrawable().apply {
        setColor(color); cornerRadius = dp(radius).toFloat(); if (stroke != null) setStroke(dp(1), stroke)
    }
    private fun text(value: String, size: Int, color: Int = ink, bold: Boolean = false) = TextView(this).apply {
        this.text = value; textSize = size.toFloat(); setTextColor(color)
        if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun row() = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    private fun gap(parent: LinearLayout, size: Int) { parent.addView(View(this), LinearLayout.LayoutParams(1, dp(size))) }
    private fun button(label: String, color: Int = panel, foreground: Int = ink, click: () -> Unit) = Button(this).apply {
        text = label; isAllCaps = false; textSize = 14f; setTextColor(foreground)
        background = shape(color, 18); backgroundTintList = null
        minHeight = 0; minimumHeight = 0; setPadding(dp(12), dp(8), dp(12), dp(8))
        setOnClickListener { click() }
    }
    private fun field(hintValue: String, secret: Boolean = false) = EditText(this).apply {
        hint = hintValue; setSingleLine(true); textSize = 15f; setTextColor(ink); setHintTextColor(muted)
        inputType = if (secret) InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD else InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        background = shape(panel, 16); setPadding(dp(16), dp(14), dp(16), dp(14))
        importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
    }
    private fun showHome(message: String = "") {
        val scroll = ScrollView(this).apply { isFillViewport = true; setBackgroundColor(bg) }
        val body = column().apply { setPadding(dp(24), dp(26), dp(24), dp(24)); gravity = Gravity.CENTER_VERTICAL }
        val header = row()
        val logo = ImageView(this).apply { setImageResource(R.drawable.ic_avichat); background = shape(panel, 16); clipToOutline = true }
        header.addView(logo, LinearLayout.LayoutParams(dp(50), dp(50)))
        header.addView(text("  AviChat", 24, ink, true))
        body.addView(header); gap(body, 34)
        body.addView(text("TOGETHER, ANYWHERE", 12, violet, true)); gap(body, 10)
        body.addView(text("Your favorite\nperson.\nOne tap away.", 38, ink, true)); gap(body, 12)
        body.addView(text("Private video calls and shared movie nights, without a messaging inbox.", 16, muted)); gap(body, 25)
        body.addView(text(if (manual) "CONNECT WITH A ROOM TOKEN" else "CONNECT TO YOUR PRIVATE ROOM", 12, violet, true)); gap(body, 10)
        endpoint = field(if (manual) "wss://your-project.livekit.cloud" else "https://your-own-server.example.com/join")
        endpoint.setText(prefs.getString(if (manual) "server" else "endpoint", ""))
        body.addView(endpoint, LinearLayout.LayoutParams(-1, dp(56))); gap(body, 10)
        credential = field(if (manual) "Participant access token" else "Your private access code", true)
        body.addView(credential, LinearLayout.LayoutParams(-1, dp(56))); gap(body, 10)
        encryptionKey = field("Shared encryption key (32+ characters)", true)
        body.addView(encryptionKey, LinearLayout.LayoutParams(-1, dp(56))); gap(body, 14)
        join = button("Join video call", violet, bg) {
            if (connecting?.isActive == true) return@button
            if (endpoint.text.isNullOrBlank() || credential.text.isNullOrBlank() || encryptionKey.text.toString().trim().length < 32) { setHomeStatus("Enter server, access code and shared encryption key (32+ characters)."); return@button }
            if (allowed()) connect() else permissions.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
        }
        body.addView(join, LinearLayout.LayoutParams(-1, dp(56))); gap(body, 8)
        progress = ProgressBar(this).apply { visibility = View.GONE; indeterminateTintList = ColorStateList.valueOf(violet) }
        body.addView(progress, LinearLayout.LayoutParams(dp(28), dp(28)).apply { gravity = Gravity.CENTER })
        status = text(message, 14, muted); status.gravity = Gravity.CENTER
        body.addView(status); gap(body, 10)
        body.addView(button(if (manual) "Use private access code instead" else "Advanced: use a room token") { if (connecting?.isActive != true) { manual = !manual; showHome() } }, LinearLayout.LayoutParams(-1, dp(48)))
        gap(body, 16); body.addView(text("No accounts or recordings. Connect to your own AviChat server.", 12, muted))
        scroll.addView(body); setContentView(scroll)
    }
    private fun allowed() = listOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO).all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
    private fun setHomeStatus(message: String) { status.text = message }
    private suspend fun fetchAccess(address: String, code: String): Pair<String, String> = withContext(Dispatchers.IO) {
        val url = URL(address)
        require(url.protocol == "https") { "Use an HTTPS token endpoint." }
        val request = url.openConnection() as HttpsURLConnection
        try {
            request.requestMethod = "POST"; request.connectTimeout = 15000; request.readTimeout = 15000
            request.instanceFollowRedirects = false
            request.doOutput = true; request.setRequestProperty("Content-Type", "application/json")
            request.outputStream.use { it.write(JSONObject().put("code", code).toString().toByteArray(Charsets.UTF_8)) }
            if (request.responseCode != 200) error("Access denied or server unavailable (HTTP " + request.responseCode + ").")
            val result = JSONObject(request.inputStream.bufferedReader().use { it.readText() })
            result.getString("server_url") to result.getString("participant_token")
        } finally { request.disconnect() }
    }
    private fun connect() {
        val address = endpoint.text.toString().trim(); val secret = credential.text.toString().trim()
        val useManual = manual
        val privateKey = encryptionKey.text.toString().trim()
        join.isEnabled = false; progress.visibility = View.VISIBLE
        setHomeStatus("Establishing secure connection…")
        connecting = lifecycleScope.launch {
            try {
                val (url, token) = if (useManual) address to secret else fetchAccess(address, secret)
                require(url.startsWith("wss://")) { "A secure wss:// media server is required." }
                prefs.edit().putString(if (useManual) "server" else "endpoint", address).apply()
                credential.text.clear(); encryptionKey.text.clear()
                val active = LiveKit.create(applicationContext, RoomOptions(
                    adaptiveStream = true, dynacast = true, e2eeOptions = E2EEOptions(sharedKey = privateKey),
                    videoTrackCaptureDefaults = LocalVideoTrackOptions(captureParams = VideoCaptureParameter(1280, 720, 30)),
                    videoTrackPublishDefaults = VideoTrackPublishDefaults(videoEncoding = VideoEncoding(1_800_000, 30)),
                    screenShareTrackCaptureDefaults = LocalVideoTrackOptions(isScreencast = true, captureParams = VideoCaptureParameter(1920, 1080, 30, false)),
                    screenShareTrackPublishDefaults = VideoTrackPublishDefaults(videoEncoding = VideoEncoding(4_500_000, 30))
                ))
                room = active
                active.connect(url, token)
                connected = true; microphone = true; camera = true; front = true
                startForegroundService(Intent(this@MainActivity, CallService::class.java))
                showCall(active)
                observer = lifecycleScope.launch {
                    active.events.collect { event ->
                        if (room !== active) return@collect
                        when (event) {
                            is RoomEvent.Reconnecting -> callStatus.text = "Reconnecting…"
                            is RoomEvent.Reconnected -> { refresh(); callStatus.text = "Connected again" }
                            is RoomEvent.Disconnected -> { leave("Call disconnected. Join again to reconnect.") }
                            else -> refresh()
                        }
                    }
                }
                if (!active.localParticipant.setMicrophoneEnabled(true)) { microphone = false; notify("Microphone unavailable.") }
                if (!active.localParticipant.setCameraEnabled(true)) { camera = false; notify("Camera unavailable.") }
                refresh()
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { leave("Unable to connect: " + (e.message?.take(150) ?: "Check the server and access code.")) }
        }
    }
    private fun showCall(active: Room) {
        val root = column().apply { setBackgroundColor(bg) }
        topBar = row().apply { setPadding(dp(16), dp(8), dp(12), dp(8)) }
        val header = column()
        header.addView(text("AviChat", 21, ink, true))
        callStatus = text("Connected • waiting for partner", 12, violet)
        header.addView(callStatus)
        topBar.addView(header, LinearLayout.LayoutParams(0, -2, 1f))
        topBar.addView(button("Full screen") { toggleFull() }, LinearLayout.LayoutParams(-2, dp(44)))
        root.addView(topBar)
        val stage = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        remoteView = TextureViewRenderer(this)
        selfView = TextureViewRenderer(this)
        pipView = TextureViewRenderer(this)
        for (renderer in listOf(remoteView, selfView, pipView)) {
            active.initVideoRenderer(renderer)
            renderer.setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FIT)
        }
        selfView.setMirror(true)
        stage.addView(remoteView, FrameLayout.LayoutParams(-1, -1))
        empty = text("Waiting for your partner…", 17, muted).apply { gravity = Gravity.CENTER; setPadding(dp(24), 0, dp(24), 0) }
        stage.addView(empty, FrameLayout.LayoutParams(-1, -1))
        pipFrame = FrameLayout(this).apply { background = shape(panel, 16); clipToOutline = true; visibility = View.GONE }
        pipFrame.addView(pipView, FrameLayout.LayoutParams(-1, -1))
        stage.addView(pipFrame, FrameLayout.LayoutParams(dp(116), dp(150), Gravity.TOP or Gravity.START).apply { setMargins(dp(12), dp(12), 0, 0) })
        selfFrame = FrameLayout(this).apply { background = shape(panel, 16); clipToOutline = true; visibility = View.GONE }
        selfFrame.addView(selfView, FrameLayout.LayoutParams(-1, -1))
        stage.addView(selfFrame, FrameLayout.LayoutParams(dp(112), dp(148), Gravity.TOP or Gravity.END).apply { setMargins(0, dp(12), dp(12), 0) })
        stage.setOnClickListener { if (full) toggleFull() }
        root.addView(stage, LinearLayout.LayoutParams(-1, 0, 1f))
        controls = column().apply { setPadding(dp(10), dp(8), dp(10), dp(10)) }
        val first = row()
        micButton = button("Mute") { runAction {
            val target = !microphone
            if (room?.localParticipant?.setMicrophoneEnabled(target) == true) microphone = target else notify("Could not change audio.")
        } }
        camButton = button("Camera off") { runAction {
            val target = !camera
            if (room?.localParticipant?.setCameraEnabled(target) == true) camera = target else notify("Could not change camera.")
        } }
        val flip = button("Flip") { runAction {
            val local = room?.localParticipant?.getTrackPublication(Track.Source.CAMERA)?.track as? LocalVideoTrack
            if (local != null && camera) { local.switchCamera(); front = !front; selfView.setMirror(front) }
        } }
        val end = button("Leave", red, bg) { leave() }
        for (b in listOf(micButton, camButton, flip, end)) first.addView(b, LinearLayout.LayoutParams(0, dp(48), 1f).apply { setMargins(dp(3),0,dp(3),0) })
        controls.addView(first); gap(controls, 7)
        shareButton = button("Share screen + sound", violet, bg) {
            if (sharing) runAction { stopSharing() }
            else if (action?.isActive != true) {
                val capture = { screenPermission.launch(getSystemService(MediaProjectionManager::class.java).createScreenCaptureIntent()) }
                if (microphone) capture() else android.app.AlertDialog.Builder(this)
                    .setTitle("Enable audio for sharing?")
                    .setMessage("Movie sound uses the microphone audio track. Continuing will also turn your microphone back on.")
                    .setNegativeButton("Cancel", null).setPositiveButton("Continue") { _, _ -> capture() }.show()
            }
        }
        controls.addView(shareButton, LinearLayout.LayoutParams(-1, dp(48)))
        root.addView(controls); setContentView(root); viewsReady = true
    }
    private fun refresh() {
        val r = room ?: return
        if (!viewsReady) return
        val partner = r.remoteParticipants.values.firstOrNull()
        fun video(source: Track.Source): VideoTrack? {
            val p = partner?.getTrackPublication(source) ?: return null
            return if (p.muted) null else p.track as? VideoTrack
        }
        val screen = video(Track.Source.SCREEN_SHARE)
        val face = video(Track.Source.CAMERA)
        val target = screen ?: face
        if (remoteTrack !== target) {
            remoteTrack?.removeRenderer(remoteView); remoteTrack = target; target?.addRenderer(remoteView)
        }
        val inset = if (screen != null) face else null
        if (pipTrack !== inset) { pipTrack?.removeRenderer(pipView); pipTrack = inset; inset?.addRenderer(pipView) }
        pipFrame.visibility = if (inset != null) View.VISIBLE else View.GONE
        val localPub = r.localParticipant.getTrackPublication(Track.Source.CAMERA)
        val local = if (camera && localPub?.muted == false) localPub.track as? VideoTrack else null
        if (selfTrack !== local) { selfTrack?.removeRenderer(selfView); selfTrack = local; local?.addRenderer(selfView) }
        selfFrame.visibility = if (local != null && !full) View.VISIBLE else View.GONE
        empty.visibility = if (target == null) View.VISIBLE else View.GONE
        empty.text = if (partner == null) "Waiting for your partner…" else "Partner's camera is off"
        val activeShare = r.localParticipant.getTrackPublication(Track.Source.SCREEN_SHARE)?.track != null
        if (sharing && !activeShare) { cleanupAudio(); sharing = false }
        callStatus.text = when { screen != null -> "Watching together • partner's screen"; sharing -> "Sharing your screen"; partner != null -> "Connected • " + partner.connectionQuality.toString().lowercase(); else -> "Connected • waiting for partner" }
        micButton.text = if (microphone) if (sharing) "Mute all" else "Mute" else "Unmute"
        camButton.text = if (camera) "Camera off" else "Camera on"
        shareButton.text = if (sharing) "Stop sharing" else "Share screen + sound"
    }
    private fun toggleFull() {
        full = !full
        topBar.visibility = if (full) View.GONE else View.VISIBLE
        controls.visibility = if (full) View.GONE else View.VISIBLE
        if (full) { window.decorView.systemUiVisibility = 5894; selfFrame.visibility = View.GONE }
        else { window.decorView.systemUiVisibility = 0; refresh() }
    }
    private fun notify(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    private fun runAction(block: suspend () -> Unit) {
        if (action?.isActive == true || !connected) return
        action = lifecycleScope.launch {
            try { block() } catch (e: CancellationException) { throw e }
            catch (e: Exception) { notify(e.message?.take(140) ?: "Action failed. Try again.") }
            finally { refresh() }
        }
    }
    @android.annotation.SuppressLint("MissingPermission")
    private suspend fun startSharing(data: Intent) {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) { notify("Microphone permission is required for sound sharing."); return }
        val participant = room?.localParticipant ?: return
        if (!participant.setScreenShareEnabled(true, ScreenCaptureParams(data))) { notify("Screen sharing could not start."); return }
        sharing = true
        try {
            if (!participant.setMicrophoneEnabled(true)) { notify("Sharing video only: audio unavailable."); return }
            microphone = true
            val screen = participant.getTrackPublication(Track.Source.SCREEN_SHARE)?.track as? LocalVideoTrack
            val mic = participant.getTrackPublication(Track.Source.MICROPHONE)?.track as? LocalAudioTrack
            if (screen != null && mic != null) {
                audioCapture = ScreenAudioCapturer.createFromScreenShareTrack(screen)
                audioCapture?.gain = 0.65f
                if (audioCapture != null) mic.setAudioBufferCallback(audioCapture!!) else notify("Playback audio is unavailable on this device.")
            } else notify("Sharing video only: audio unavailable.")
            notify("Screen is live. Only apps allowing playback capture can share sound.")
        } catch (e: Exception) { cleanupAudio(); notify("Screen is live, but playback audio could not start.") }
    }
    private fun cleanupAudio() {
        (room?.localParticipant?.getTrackPublication(Track.Source.MICROPHONE)?.track as? LocalAudioTrack)?.setAudioBufferCallback(null)
        audioCapture?.releaseAudioResources(); audioCapture = null
    }
    private suspend fun stopSharing() {
        cleanupAudio()
        room?.localParticipant?.setScreenShareEnabled(false)
        sharing = false
    }
    private fun leave(message: String = "") {
        connecting?.cancel(); connecting = null; action?.cancel(); action = null; observer?.cancel(); observer = null
        connected = false
        runCatching { cleanupAudio() }
        if (viewsReady) {
            runCatching { remoteTrack?.removeRenderer(remoteView); selfTrack?.removeRenderer(selfView); pipTrack?.removeRenderer(pipView) }
            for (renderer in listOf(remoteView, selfView, pipView)) runCatching { renderer.release() }
        }
        viewsReady = false; remoteTrack = null; selfTrack = null; pipTrack = null
        val old = room; room = null
        runCatching { old?.disconnect() }; runCatching { old?.release() }
        stopService(Intent(this, CallService::class.java))
        sharing = false; full = false; window.decorView.systemUiVisibility = 0
        if (!isFinishing && !isDestroyed) showHome(message)
    }
    override fun onDestroy() { leave(); super.onDestroy() }
}
