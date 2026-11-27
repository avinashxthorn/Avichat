// Deploy as a Cloudflare Worker; no database or third-party npm dependencies.
const enc = new TextEncoder();
const b64 = bytes => btoa(String.fromCharCode(...bytes)).replace(/=/g,"").replace(/\+/g,"-").replace(/\//g,"_");
const json64 = obj => b64(enc.encode(JSON.stringify(obj)));
async function equal(a,b) {
  if (typeof a !== "string" || typeof b !== "string") return false;
  const x = new Uint8Array(await crypto.subtle.digest("SHA-256",enc.encode(a)));
  const y = new Uint8Array(await crypto.subtle.digest("SHA-256",enc.encode(b)));
  let diff=0; for(let i=0;i<x.length;i++) diff |= x[i]^y[i]; return diff===0;
}
const answer=(body,status=200)=>new Response(JSON.stringify(body),{status,headers:{"Content-Type":"application/json","Cache-Control":"no-store"}});
export default {
  async fetch(request, env) {
    if (request.method !== "POST") return answer({error:"POST only"},405);
    if (![env.LIVEKIT_URL,env.LIVEKIT_API_KEY,env.LIVEKIT_API_SECRET,env.PERSON_A_CODE,env.PERSON_B_CODE,env.ROOM_NAME].every(Boolean) ||
        env.PERSON_A_CODE.length<24 || env.PERSON_B_CODE.length<24 || env.PERSON_A_CODE===env.PERSON_B_CODE || !env.LIVEKIT_URL.startsWith("wss://")) return answer({error:"Server not configured"},503);
    let code;
    try { const body=await request.text(); if(body.length>4096) return answer({error:"Too large"},413); code=JSON.parse(body).code; } catch {return answer({error:"Invalid request"},400);}
    const [a,b]=await Promise.all([equal(code,env.PERSON_A_CODE),equal(code,env.PERSON_B_CODE)]);
    if (!a&&!b) return answer({error:"Access denied"},403);
    const now=Math.floor(Date.now()/1000);
    const header=json64({alg:"HS256",typ:"JWT"});
    const payload=json64({iss:env.LIVEKIT_API_KEY,sub:a?"person-a":"person-b",name:a?"Partner A":"Partner B",nbf:now-5,exp:now+3600,video:{room:env.ROOM_NAME,roomJoin:true,canPublish:true,canSubscribe:true,canPublishData:false}});
    const key=await crypto.subtle.importKey("raw",enc.encode(env.LIVEKIT_API_SECRET),{name:"HMAC",hash:"SHA-256"},false,["sign"]);
    const signature=b64(new Uint8Array(await crypto.subtle.sign("HMAC",key,enc.encode(header+"."+payload))));
    return answer({server_url:env.LIVEKIT_URL,participant_token:header+"."+payload+"."+signature});
  }
};
