import base64, hashlib, hmac, json, unittest
from token_server import jwt, identify, Limiter
class Tests(unittest.TestCase):
    def test_signature(self):
        h,p,s=jwt("key","secret","person-a","room",now=1000).split(".")
        decode=lambda x:base64.urlsafe_b64decode(x+"="*(-len(x)%4))
        self.assertEqual(decode(s),hmac.new(b"secret",(h+"."+p).encode(),hashlib.sha256).digest())
        claims=json.loads(decode(p))
        self.assertEqual(claims["sub"],"person-a")
        self.assertEqual(claims["exp"],1900)
        self.assertEqual(claims["video"]["room"],"room")
    def test_access(self):
        self.assertEqual(identify("a","a","b"),"person-a")
        self.assertEqual(identify("b","a","b"),"person-b")
        self.assertIsNone(identify("wrong","a","b"))
        self.assertIsNone(identify(None,"a","b"))
    def test_limit(self):
        r=Limiter()
        self.assertTrue(all(r.allow("ip") for _ in range(20)))
        self.assertFalse(r.allow("ip"))
        self.assertTrue(r.allow("other"))
