# AviChat 2 — self-hosted private video calls

Native Android, own media server, no LiveKit Cloud, Firebase, Supabase, Cloudflare Workers, external API account or database. Uses open-source LiveKit WebRTC server and Android library, not direct P2P.

## One-time setup
You need a Linux PC/server with Docker Compose v2, Python 3, reachable public IPv4 and DNS hostname pointing to that IP. A home connection behind carrier-grade NAT cannot normally host this without a reachable relay. A VPS, electricity and bandwidth can cost money. Choose a host near both users.

Clone repository and run in server directory:
```sh
python3 setup.py YOUR_DNS_HOSTNAME YOUR_PUBLIC_IPV4
docker compose up -d
docker compose logs --tail=100
```
Host/router/cloud firewall: allow inbound TCP 80,443 (TLS), TCP 7881 (ICE fallback), UDP 3478 (TURN/STUN), UDP 50000–50100 (media). Keep TCP 7880 and 8090 inaccessible publicly. Restrict SSH. Caddy obtains a public TLS certificate. TURN/TLS is not included, so restrictive networks may fail. Check https://YOUR_DNS_HOSTNAME/health for admission health; test media with two devices. Generated credentials are excluded from Git; protect server/private/. Do not rerun setup over an existing config.

## APK
GitHub Actions → latest successful Build AviChat APK → AviChat-Android artifact. Extract and install debug APK on both Android 10+ phones. Open server/private/pairing.txt on your host. Enter the server URL and distinct access codes on the two phones. Both use the same separate encryption key, generated locally e.g. python3 -c 'import secrets; print(secrets.token_urlsafe(32))'. Exchange privately, do not store it on server. Tokens are generated automatically and expire after 15 minutes for joining. No API account setup. Both open the app and join; no incoming call push ringing.

## Media
720p/30 camera, 1080p/30 screen targets, adaptive bitrate and reconnect, internal audio where Android permits, full-screen view, mute and camera controls. Shared key enables SDK frame encryption; not independently audited. No recordings. DRM-protected media may not capture. Actual quality depends on bandwidth, host location and device. Test on two physical devices including rotation, screen sound, reconnection, wrong encryption keys and long calls. This deployment has not yet been tested on a live host.

## Maintenance
docker compose logs -f; docker compose down; docker compose up -d. Update pinned images after review. No Redis necessary for single node.
