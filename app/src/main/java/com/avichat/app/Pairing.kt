package com.avichat.app
import java.util.Base64
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

object Pairing {
    data class Code(val type: String, val session: String, val sdp: String)
    private const val PREFIX = "AV3."
    fun encode(type: String, session: String, sdp: String): String {
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { it.write(JSONObject().put("type",type).put("session",session).put("sdp",sdp).toString().toByteArray(Charsets.UTF_8)) }
        return PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(out.toByteArray())
    }
    fun decode(raw: String, expected: String): Code {
        require(raw.length<=150000) { "Pairing code too large" }
        val value=raw.filterNot { it.isWhitespace() }
        require(value.startsWith(PREFIX) && value.length <= 100000) { "Invalid AviChat pairing code" }
        val zipped=Base64.getUrlDecoder().decode(value.removePrefix(PREFIX))
        val out=ByteArrayOutputStream()
        GZIPInputStream(zipped.inputStream()).use { stream ->
            val buffer=ByteArray(4096)
            while (true) {
                val n=stream.read(buffer)
                if(n<0) break
                require(out.size()+n <= 200000) { "Pairing code too large" }
                out.write(buffer,0,n)
            }
        }
        val obj=JSONObject(out.toString("UTF-8"))
        val type=obj.getString("type")
        val session=obj.getString("session")
        val sdp=obj.getString("sdp")
        require(type==expected && session.matches(Regex("[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}")) && sdp.startsWith("v=0") && sdp.contains("a=fingerprint:") && sdp.contains("a=candidate:")) { "Wrong or invalid pairing code" }
        return Code(type,session,sdp)
    }
}
