# AviChat 4 — simple private video calls

Install the same Android 10+ APK on both phones.

1. Tap **New video call**, then **Send invitation**. Share the small .avichat attachment privately using your existing messaging app.
2. Your partner opens the attachment with AviChat (or shares it to AviChat from their file manager). Tap **Join**, then **Send reply**.
3. Open their reply with AviChat and tap **Connect**. Keep the original call open while exchanging files.
4. Tap **Watch together** during a call to share your screen and supported playback audio.

If your messaging app does not offer AviChat when opening a file, save the attachment, then use Join a call → Open invitation or Open reply inside AviChat to select it. The Android Share menu also supports importing. Copy instead / Paste invitation / Paste reply are fallback options. Files are bounded and validated; incoming invitations require confirmation. The two phones communicate directly using WebRTC and public STUN discovery; no account or server credentials required by default. The optional relay settings are for networks where direct connections fail. A relay is not provided and long-distance calls cannot be guaranteed on every network. Protected video and audio may be blocked by Android. Media is encrypted but partner identity depends on trusted invitation exchange. No push ringing, recordings or database. APK build and real-device checks are separate.

Previous implementation notes follow for reference:
# AviChat 3 — phone-to-phone
Native Android APK with direct WebRTC, manual offer/answer pairing, DTLS-SRTP encrypted media. No LiveKit cloud account, API key, database, signaling backend, media server, subscription, laptop or hosting required. Uses the existing open-source Android WebRTC library bundled by the LiveKit SDK; only its local screen-audio capture helper is used, not any hosted service or LiveKit room API.

## Install
GitHub Actions → latest successful Build AviChat APK → AviChat-Android artifact. Extract the APK and install on both phones (Android 10+). Debug build for personal testing.

## Connect
1. Open AviChat on phone A; tap Create a private call, grant camera/microphone permissions.
2. Wait for the invitation. Copy or share the code through a trusted private channel.
3. On phone B paste invitation, tap Join with invitation and grant permissions. Wait for response code.
4. Send response code back to A. A pastes response and taps Connect with response.
5. Once connected use camera, mute, flip, full screen and Share screen + sound. Android asks permission before screen capture. Stop sharing restores camera.

Pairing codes contain network addresses and cryptographic session fingerprints; keep them private and exchange via an authenticated channel. They are fresh per call. No ongoing automatic signaling. Internet mode uses a public Google STUN address without registration; same Wi-Fi mode omits STUN. Set same Wi-Fi mode on both devices if desired. No TURN relay: direct connection can fail with carrier-grade NAT or restrictive Wi-Fi. Try different networks or same Wi-Fi; no guarantee across mobile data. Reconnection may recover brief interruption; otherwise repeat pairing. No background incoming-call ringing.

## Quality and limits
Camera 720p/30 target; screen up to 1080p/30 target, adaptive WebRTC congestion control. Screen replaces outgoing camera feed while voice remains available. Playback audio capture depends on Android and the source app's policy; protected movies may show black or silent. Mute disables both voice and mixed sound. Use headphones. Screen capture rotation and physical device behavior require testing. App window is protected against capture to avoid leaking pairing codes; use Android capture permission and then switch to the movie app. No remote video recording.

## Verify
Test same Wi-Fi first with an ordinary local video, then independent Wi-Fi and mobile data. Check pairing, mic, camera, screen, playback audio, rotation, mute, stopping capture, and teardown. Actual connection and device performance are not verified by APK compilation alone. The prior self-hosted variant remains on the self-hosted-v2 branch.

## Version 3.2: simplified experience
Home has Start video call and Join a call; technical options live in Settings. Invite and reply codes are hidden from the main screen and are shared using Android's share sheet or clipboard. Separate waiting and in-call views. Default internet mode uses two public STUN servers (Google and Cloudflare); no API key. Optional authenticated TURN relay addresses, username and password can be entered in Settings on both phones, retained in process memory only. Use a trusted relay provider, do not embed secrets in the APK. TURN is not provisioned with this app; discovery redundancy is not a substitute for TURN and cannot guarantee long-distance connectivity. The existing P2P calls remain encrypted over TURN. Try independent networks before relying on the app.
