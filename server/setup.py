import argparse, ipaddress, os, pathlib, re, secrets

p=argparse.ArgumentParser()
p.add_argument("domain")
p.add_argument("public_ip")
a=p.parse_args()
domain=a.domain.lower().rstrip(".")
if len(domain)>253 or not re.fullmatch(r"[a-z0-9](?:[a-z0-9-]*[a-z0-9])?(?:\.[a-z0-9](?:[a-z0-9-]*[a-z0-9])?)+",domain): p.error("Use a DNS hostname")
ip=ipaddress.IPv4Address(a.public_ip)
if not ip.is_global: p.error("Public IPv4 required")
root=pathlib.Path(__file__).resolve().parent/"private"
os.umask(0o077)
root.mkdir(mode=0o700,exist_ok=False)
key="API"+secrets.token_hex(10)
secret=secrets.token_urlsafe(48)
a_code=secrets.token_urlsafe(32)
b_code=secrets.token_urlsafe(32)
room="avichat-"+secrets.token_hex(16)
def write(name,content): (root/name).write_text(content)
write("server.env",f"LIVEKIT_URL=wss://{domain}\nLIVEKIT_API_KEY={key}\nLIVEKIT_API_SECRET={secret}\nPERSON_A_CODE={a_code}\nPERSON_B_CODE={b_code}\nROOM_NAME={room}\n")
write("livekit.yaml",f"""port: 7880
rtc:
  tcp_port: 7881
  port_range_start: 50000
  port_range_end: 50100
  use_external_ip: false
  node_ip: {ip}
  stun_servers:
    - {domain}:3478
turn:
  enabled: true
  domain: {domain}
  udp_port: 3478
room:
  auto_create: true
  max_participants: 2
keys:
  {key}: {secret}
""")
write("Caddyfile",f"""{domain} {{
  handle /join {{
    reverse_proxy 127.0.0.1:8090 {{
      header_up X-AviChat-Client-IP {{remote_host}}
    }}
  }}
  handle /health {{
    reverse_proxy 127.0.0.1:8090
  }}
  handle {{
    reverse_proxy 127.0.0.1:7880
  }}
}}
""")
write("pairing.txt",f"Server: https://{domain}/join\nPerson A: {a_code}\nPerson B: {b_code}\nBoth phones: same separately generated random 32+ character encryption key. Never store it on the server.\n")
print("Private config created. Run docker compose up -d. Open private/pairing.txt privately.")
