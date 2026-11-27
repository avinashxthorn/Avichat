# AviChat 3.1 device acceptance checklist

CI checks Kotlin compilation, Android lint and JVM tests for pairing validation and PCM audio mixing. Passing these does not prove real-world media capture or connectivity.

Use two Android 10+ devices with the same version. Do not distribute pairing codes publicly.

| Scenario | Required observation |
|---|---|
| Same Wi-Fi | Pair and connect both directions, clear voice and camera |
| Separate Wi-Fi networks | Pair successfully where direct ICE permits; actionable failure otherwise |
| Wi-Fi to mobile data and mobile to mobile | Test each combination; carrier NAT may block direct connection |
| Permissions denied | No crash, meaningful explanation, no camera/mic opened |
| Camera off/on and flip | Camera sensor stops and restarts; preview and remote track recover |
| Movie sharing | Use non-protected local video; remote video and movie audio audible; voice still audible |
| Mic muted before capture | Explicit consent before reenabling; mute all stops outgoing audio |
| Screen capture revoked from system UI | Screen sharing stops and camera resumes only if previously enabled |
| Repeat screen sharing five times | No permission reuse, stale callback or leaked capture |
| Rotation and full-screen | Correct aspect ratio, no stretched/cropped movie beyond capture policy |
| App backgrounded during movie | Foreground service remains, capture continues where OS permits |
| Network drops | Status updates, recovery where ICE supports it; otherwise re-pair |
| End call, leave and rejoin | Camera/mic stop, notification removed, new pairing works |
| 30–60 minute call | Check heat, battery, audio/video drift, freezes and dropped connection |
| DRM protected sources | Black video or silent audio is an expected OS restriction, not bypassed |

Known limitations: no TURN relay, no unattended incoming calls, no independent device or security certification. On restrictive networks, manual pairing cannot fix missing network reachability. Actual quality is adaptive, not guaranteed. Hardware and OS may limit simultaneous microphone and playback capture.
