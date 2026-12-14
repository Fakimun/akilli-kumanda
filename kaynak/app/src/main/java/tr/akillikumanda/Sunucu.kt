package tr.akillikumanda

import android.content.Context
import android.util.Log
import android.view.KeyEvent
import android.view.View
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.util.concurrent.Executors

/** Telefonun bağlandığı küçük web sunucusu (port 8770): kumanda sayfası ve komutlar */
object Sunucu {
    const val PORT = 8770
    private const val TAG = "AkilliKumanda"
    @Volatile private var calisiyor = false
    private lateinit var app: Context
    private val havuz = Executors.newFixedThreadPool(6)

    @Volatile private var soket: ServerSocket? = null

    /** Son telefon komutunun zamanı (TV ekranında "son kullanım") */
    @Volatile var sonKullanim = 0L; private set

    private var yanlisDeneme = 0
    private var kilitBitis = 0L

    fun baslat(c: Context) {
        app = c.applicationContext
        Ayarlar.yukle(app)
        if (calisiyor) return
        calisiyor = true
        Thread({
            try {
                val ss = ServerSocket()
                ss.reuseAddress = true
                ss.bind(InetSocketAddress(PORT))
                soket = ss
                Log.i(TAG, "Sunucu açık: $PORT")
                while (true) {
                    val s = ss.accept()
                    havuz.execute { try { isle(s) } catch (_: Throwable) {} finally { try { s.close() } catch (_: Throwable) {} } }
                }
            } catch (t: Throwable) {
                Log.i(TAG, "Sunucu kapandı: ${t.message}")
            } finally {
                calisiyor = false; soket = null
            }
        }, "sunucu").start()
    }

    fun durdur() {
        try { soket?.close() } catch (_: Throwable) {}
    }

    /** Kod isteniyorsa telefonun doğru kodu gönderip göndermediği (çerez ak_kod veya X-Kod başlığı) */
    private fun izinli(b: Map<String, String>): Boolean {
        if (!Ayarlar.kodIste) return true
        val k = b["x-kod"] ?: b["cookie"]?.split(';')?.map { it.trim() }?.firstOrNull { it.startsWith("ak_kod=") }?.substringAfter('=')
        return k == Ayarlar.kod
    }

    private fun isle(s: Socket) {
        s.soTimeout = 15_000
        s.tcpNoDelay = true
        val gir = BufferedInputStream(s.getInputStream())
        val ilk = satir(gir) ?: return
        val p = ilk.split(' ')
        if (p.size < 2) return
        val yontem = p[0]
        val yol = p[1].substringBefore('?')
        val sorgu = p[1].substringAfter('?', "")
        val basliklar = HashMap<String, String>()
        while (true) {
            val h = satir(gir) ?: break
            if (h.isEmpty()) break
            val i = h.indexOf(':')
            if (i > 0) basliklar[h.substring(0, i).trim().lowercase()] = h.substring(i + 1).trim()
        }
        val uz = basliklar["content-length"]?.toIntOrNull() ?: 0
        val govde = ByteArray(uz.coerceIn(0, 64 * 1024))
        var okunan = 0
        while (okunan < govde.size) { val n = gir.read(govde, okunan, govde.size - okunan); if (n < 0) break; okunan += n }
        val o = s.getOutputStream()

        // Sayfanın kendisi her zaman açılır; komutlar kod isteniyorsa kod ister
        when (yol) {
            "/", "/index.html" -> { varlik(o, "kumanda.html", "text/html; charset=utf-8"); return }
            "/ikon.png" -> { varlik(o, "ikon.png", "image/png", true); return }
            "/manifest.json" -> { varlik(o, "manifest.json", "application/manifest+json", true); return }
            "/api/kod" -> {
                val simdi = System.currentTimeMillis()
                val j = try { JSONObject(String(govde, 0, okunan)) } catch (_: Throwable) { JSONObject() }
                val sonuc = JSONObject()
                when {
                    !Ayarlar.kodIste -> sonuc.put("ok", true)
                    simdi < kilitBitis -> sonuc.put("ok", false).put("bekle", (kilitBitis - simdi) / 1000 + 1)
                    j.optString("k") == Ayarlar.kod -> { yanlisDeneme = 0; sonuc.put("ok", true) }
                    else -> {
                        // 5 yanlış denemeden sonra 30 sn bekletir (kod tahminini zorlaştırır)
                        if (++yanlisDeneme >= 5) { yanlisDeneme = 0; kilitBitis = simdi + 30_000 }
                        sonuc.put("ok", false)
                    }
                }
                json(o, sonuc); return
            }
        }
        if (!izinli(basliklar)) { yanit(o, 401, "application/json", "{\"kod\":true}".toByteArray()); return }
        if (yol != "/api/state" && yol != "/api/ikon") sonKullanim = System.currentTimeMillis()
        if (KumandaServisi.aktif?.calisiyor == false) { yanit(o, 503, "application/json", "{\"kapali\":true}".toByteArray()); return }

        if (yontem == "GET") {
            when (yol) {
                "/api/state" -> json(o, durum())
                "/api/apps" -> json(o, JSONArray().apply {
                    Uygulamalar.liste(app).forEach { put(JSONObject().put("p", it.paket).put("n", it.ad).put("tv", it.tv)) }
                })
                "/api/ikon" -> {
                    val paket = URLDecoder.decode(sorgu.substringAfter("p=").substringBefore('&'), "UTF-8")
                    val b = Uygulamalar.ikon(app, paket)
                    if (b == null) yanit(o, 404, "text/plain", "yok".toByteArray())
                    else yanit(o, 200, "image/png", b, "Cache-Control: max-age=86400\r\n")
                }
                else -> yanit(o, 404, "text/plain", "Yok".toByteArray())
            }
            return
        }
        if (yontem != "POST") { yanit(o, 405, "text/plain", ByteArray(0)); return }
        // Başka web sitelerinin TV'ye komut göndermesini önler (tarayıcı bu başlığı izinsiz ekleyemez)
        if (basliklar["x-kumanda"] != "1") { yanit(o, 403, "text/plain", "izin yok".toByteArray()); return }
        val j = try { JSONObject(String(govde, 0, okunan)) } catch (_: Throwable) { JSONObject() }
        val sv = KumandaServisi.aktif
        if (sv == null) { json(o, JSONObject().put("ok", false).put("hata", "servis")); return }
        val sonuc = JSONObject()
        when (yol) {
            "/api/launch" -> sonuc.put("ok", Uygulamalar.ac(app, j.optString("p")))
            "/api/key" -> {
                val yolu = tus(sv, j.optString("k"), j.optBoolean("uzun"))
                sonuc.put("ok", yolu != "yok").put("yol", yolu)
            }
            "/api/vol" -> { sv.ses(j.optString("d")); sonuc.put("ok", true) }
            "/api/mouse" -> {
                val dx = j.optDouble("dx", 0.0).toFloat(); val dy = j.optDouble("dy", 0.0).toFloat()
                when (j.optString("c")) {
                    "move" -> sv.imlecKaydir(dx, dy)
                    "tap" -> sv.tikla(false)
                    "long" -> sv.tikla(true)
                    "scroll" -> sv.kaydir(dx, dy)
                    "page" -> sv.sayfaKaydir(j.optString("d") == "down")
                }
                sonuc.put("ok", true)
            }
            "/api/text" -> {
                var ok = sv.yaz(j.optString("t"))
                if (ok && j.optBoolean("enter")) ok = sv.yaziOnayla() || Tuslar.gonder(KeyEvent.KEYCODE_ENTER)
                sonuc.put("ok", ok)
            }
            else -> { yanit(o, 404, "text/plain", ByteArray(0)); return }
        }
        json(o, sonuc)
    }

    /** Tuşu gönderir; hangi yoldan gittiğini döndürür: tus (gerçek), odak, sistem, yok */
    private fun tus(sv: KumandaServisi, ad: String, uzun: Boolean): String {
        val yon = mapOf(
            "up" to (KeyEvent.KEYCODE_DPAD_UP to View.FOCUS_UP),
            "down" to (KeyEvent.KEYCODE_DPAD_DOWN to View.FOCUS_DOWN),
            "left" to (KeyEvent.KEYCODE_DPAD_LEFT to View.FOCUS_LEFT),
            "right" to (KeyEvent.KEYCODE_DPAD_RIGHT to View.FOCUS_RIGHT),
        )[ad]
        if (yon != null) return when {
            Tuslar.gonder(yon.first, uzun) -> "tus"
            sv.odakTasi(yon.second) -> "odak"
            else -> "yok"
        }
        return when (ad) {
            "ok" -> when {
                Tuslar.gonder(KeyEvent.KEYCODE_DPAD_CENTER, uzun) -> "tus"
                sv.odakTikla() -> "odak"
                else -> "yok"
            }
            "back", "home", "recents", "notifications" -> if (sv.genelTus(ad)) "sistem" else "yok"
            "menu" -> if (Tuslar.gonder(KeyEvent.KEYCODE_MENU)) "tus" else "yok"
            "enter" -> if (Tuslar.gonder(KeyEvent.KEYCODE_ENTER)) "tus" else if (sv.yaziOnayla()) "odak" else "yok"
            "playpause", "next", "prev", "ff", "rew", "stop" -> {
                val kod = when (ad) {
                    "playpause" -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
                    "next" -> KeyEvent.KEYCODE_MEDIA_NEXT
                    "prev" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
                    "ff" -> KeyEvent.KEYCODE_MEDIA_FAST_FORWARD
                    "rew" -> KeyEvent.KEYCODE_MEDIA_REWIND
                    else -> KeyEvent.KEYCODE_MEDIA_STOP
                }
                if (Tuslar.gonder(kod)) "tus" else { sv.medyaTusu(kod); "sistem" }
            }
            else -> "yok"
        }
    }

    private fun durum(): JSONObject {
        val sv = KumandaServisi.aktif
        val j = JSONObject().put("servis", sv != null).put("tus", Tuslar.durum).put("adb", Tuslar.adbAcik())
        if (sv != null) {
            val (c, m, sessiz) = sv.sesDurumu()
            j.put("ses", c).put("sesMax", m).put("sessiz", sessiz)
            sv.acikPaket?.let { j.put("app", JSONObject().put("p", it).put("n", Uygulamalar.ad(app, it))) }
        }
        return j
    }

    private fun satir(g: BufferedInputStream): String? {
        val sb = StringBuilder()
        while (true) {
            val c = g.read()
            if (c < 0) return if (sb.isEmpty()) null else sb.toString()
            if (c == '\n'.code) return sb.toString().trimEnd('\r')
            sb.append(c.toChar())
            if (sb.length > 8192) return null
        }
    }

    private fun varlik(o: OutputStream, ad: String, tur: String, onbellek: Boolean = false) {
        val b = try { app.assets.open(ad).use { it.readBytes() } } catch (_: Throwable) { null }
        if (b == null) yanit(o, 404, "text/plain", ByteArray(0))
        else yanit(o, 200, tur, b, if (onbellek) "Cache-Control: max-age=86400\r\n" else "Cache-Control: no-cache\r\n")
    }

    private fun json(o: OutputStream, v: Any) =
        yanit(o, 200, "application/json; charset=utf-8", v.toString().toByteArray(), "Cache-Control: no-store\r\n")

    private fun yanit(o: OutputStream, kod: Int, tur: String, b: ByteArray, ek: String = "") {
        val bas = "HTTP/1.1 $kod ${if (kod == 200) "OK" else "Hata"}\r\nContent-Type: $tur\r\nContent-Length: ${b.size}\r\n${ek}Connection: close\r\n\r\n"
        o.write(bas.toByteArray()); o.write(b); o.flush()
    }
}
