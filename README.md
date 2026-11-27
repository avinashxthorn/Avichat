# AviChat

Private two-person native Android video calling and movie-night screen sharing. No messaging, database, or media storage.

## APK
Open **Actions → Build AviChat APK → latest successful run → AviChat-Android**. Extract the APK and install on both Android 10+ phones. This is a debug APK for personal testing, not a production release. Alternatively use JDK 17, Android SDK 36 and Gradle 8.13, then run `gradle :app:assembleDebug`.

## Quick test (no token backend)
1. Create a project at https://cloud.livekit.io/ and copy its WSS project URL.
2. Generate **two distinct participant tokens for the same room**, with unique identities and permission to publish and subscribe (LiveKit CLI or Cloud token generator).
3. In AviChat choose Advanced: use a room token. Enter the URL and a different token on each phone.
4. Join on both phones. Use Share screen + sound, then approve Android screen capture.

## Permanent private access codes (optional, no database)
Deploy backend/worker.mjs as a Cloudflare Worker, using Wrangler from backend/ or the dashboard. Configure these as Worker secrets, never in Git or APK:
- LIVEKIT_URL (wss:// project address)
- LIVEKIT_API_KEY and LIVEKIT_API_SECRET (server credentials)
- PERSON_A_CODE and PERSON_B_CODE (different random 32+ character secrets)
- ROOM_NAME (random private room identifier)

For CLI deployment, run `npx wrangler deploy` in backend, and `npx wrangler secret put VARIABLE_NAME` for each secret. Redeploy if necessary. In the app use the HTTPS Worker URL on both phones and the appropriate private code. Tokens last an hour for joining; connected calls may continue. Rotate the codes if exposed. Enable rate limiting on the endpoint for public deployment. Fixed identities restrict the Worker-issued tokens to two identities; joining from a second device using the same code can displace the first device. The media service is not configured automatically.

## Media
Adaptive WebRTC bitrate and simulcast; 720p/30 camera and up to 1080p/30 screen capture targets, dependent on actual bandwidth, device, OS and codec. Screen audio is mixed with microphone using Android 10+ playback capture; mute all mutes both. Use headphones for less echo. Screen content and audio blocked by DRM or source-app restrictions cannot be shared. Native full-screen viewer, camera preview, camera flip, reconnect status, and foreground call service. No incoming-call push ringing in this room-based initial release. No E2EE key exchange; WebRTC transport encryption is not end-to-end encryption across an SFU.

## Device checks before relying on the app
Test both devices on Wi-Fi and mobile data, join/leave and reconnect, microphone/camera toggles, screen rotation, screen sharing with an unprotected local video, internal sound and voice mixing, stop sharing from Android notification, and resource cleanup. Actual quality and long-call reliability require physical device testing. 
