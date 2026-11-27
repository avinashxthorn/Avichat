"""Private room admission, Python standard library."""
import base64, hashlib, hmac, json, os, threading, time
from collections import deque
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

def b64(raw):
    return base64.urlsafe_b64encode(raw).decode().rstrip("=")

def jwt(key, secret, identity, room, now=None):
    now=int(time.time()) if now is None else now
    def encode(obj): return b64(json.dumps(obj,separators=(",",":")).encode())
    data=encode({"alg":"HS256","typ":"JWT"})+"."+encode({"iss":key,"sub":identity,"nbf":now-5,"exp":now+900,"video":{"room":room,"roomJoin":True,"canPublish":True,"canSubscribe":True,"canPublishData":False}})
    return data+"."+b64(hmac.new(secret.encode(),data.encode(),hashlib.sha256).digest())

def identify(code,a,b):
    if not isinstance(code,str): return None
    first=hmac.compare_digest(code.encode(),a.encode())
    second=hmac.compare_digest(code.encode(),b.encode())
    return "person-a" if first else "person-b" if second else None

class Limiter:
    def __init__(self):
        self.lock=threading.Lock()
        self.hits={}
    def allow(self,ip):
        now=time.monotonic()
        with self.lock:
            if len(self.hits)>=4096:
                self.hits={k:v for k,v in self.hits.items() if v and now-v[-1]<60}
                if len(self.hits)>=4096 and ip not in self.hits: return False
            q=self.hits.setdefault(ip,deque())
            while q and now-q[0]>=60: q.popleft()
            if len(q)>=20: return False
            q.append(now)
            return True
LIMIT=Limiter()

class Handler(BaseHTTPRequestHandler):
    def setup(self):
        super().setup()
        self.connection.settimeout(8)
    def log_message(self,*args): pass
    def respond(self,status,body):
        raw=json.dumps(body,separators=(",",":")).encode()
        self.send_response(status)
        self.send_header("Content-Type","application/json")
        self.send_header("Cache-Control","no-store")
        self.send_header("Content-Length",str(len(raw)))
        self.end_headers()
        self.wfile.write(raw)
    def do_GET(self):
        self.respond(200,{"status":"ok"}) if self.path=="/health" else self.respond(404,{"error":"Not found"})
    def do_POST(self):
        if self.path!="/join": return self.respond(404,{"error":"Not found"})
        if not LIMIT.allow(self.headers.get("X-AviChat-Client-IP",self.client_address[0])): return self.respond(429,{"error":"Try later"})
        try:
            size=int(self.headers.get("Content-Length","0"))
            if not 0<size<=2048: return self.respond(400,{"error":"Invalid size"})
            identity=identify(json.loads(self.rfile.read(size)).get("code"),os.environ["PERSON_A_CODE"],os.environ["PERSON_B_CODE"])
        except (ValueError,AttributeError,UnicodeError):
            return self.respond(400,{"error":"Invalid request"})
        if not identity: return self.respond(403,{"error":"Access denied"})
        token=jwt(os.environ["LIVEKIT_API_KEY"],os.environ["LIVEKIT_API_SECRET"],identity,os.environ["ROOM_NAME"])
        self.respond(200,{"server_url":os.environ["LIVEKIT_URL"],"participant_token":token})

if __name__=="__main__":
    for name in ("PERSON_A_CODE","PERSON_B_CODE","LIVEKIT_API_KEY","LIVEKIT_API_SECRET","ROOM_NAME","LIVEKIT_URL"):
        if not os.environ.get(name): raise SystemExit("Missing "+name)
    if min(len(os.environ["PERSON_A_CODE"]),len(os.environ["PERSON_B_CODE"]))<32 or os.environ["PERSON_A_CODE"]==os.environ["PERSON_B_CODE"]: raise SystemExit("Invalid codes")
    ThreadingHTTPServer(("127.0.0.1",8090),Handler).serve_forever()
