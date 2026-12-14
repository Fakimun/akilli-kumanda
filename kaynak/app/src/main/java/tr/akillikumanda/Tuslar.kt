package tr.akillikumanda

import android.content.Context
import android.provider.Settings
import android.util.Base64
import android.util.Log
import java.io.DataInputStream
import java.io.File
import java.io.OutputStream
import java.math.BigInteger
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.interfaces.RSAPublicKey
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import kotlin.concurrent.thread

/**
 * Yön tuşları iki yoldan gider:
 *  - Gerçek tuş: kutuda ADB (ağ hata ayıklaması) açıksa uygulama kendi kutusuna bağlanır,
 *    TusSunucu'yu başlatır ve tuşlara gerçek kumanda gibi basar. İlk seferde TV'de onay penceresi çıkar.
 *  - Odak: ADB kapalıysa erişilebilirlik servisi seçimi kaydırır (KumandaServisi.odakTasi).
 */
object Tuslar {
    private const val TAG = "AkilliKumanda"

    /** kapali | baglaniyor | onay | hazir | yok (ADB açık ama bağlanılamadı) */
    @Volatile var durum = "kapali"; private set

    private lateinit var app: Context
    @Volatile private var calisiyor = false

    /** Çalışan ADB bağlantısı. Komutlar da yanıtlar da bu bağlantının içinden gider. */
    private class Hat(val sk: Socket, val cik: OutputStream) {
        @Volatile var karsi = 0
        @Volatile var kapandi = false
        val yazIzni = Semaphore(0)                       // ADB kuralı: her yazmadan sonra OKAY beklenir
        val yanitlar = LinkedBlockingQueue<String>()
    }
    @Volatile private var hat: Hat? = null

    fun hazirla(c: Context) {
        app = c.applicationContext
        etkin = true
        baglan()
    }

    fun adbAcik(): Boolean = try {
        Settings.Global.getInt(app.contentResolver, Settings.Global.ADB_ENABLED, 0) == 1
    } catch (_: Throwable) { false }

    /** Gerçek tuş gönderebildiyse true. Değilse çağıran odak yoluna geçer. */
    fun gonder(kod: Int, uzun: Boolean = false): Boolean = komut("${if (uzun) "l" else "k"} $kod")

    /** Gerçek dokunma (uzun = basılı tut) */
    fun dokun(x: Float, y: Float, uzun: Boolean): Boolean = komut("${if (uzun) "u" else "t"} ${x.toInt()} ${y.toInt()}")

    /** Gerçek sürükleme (kaydırma) */
    fun surukle(x1: Float, y1: Float, x2: Float, y2: Float, ms: Int): Boolean =
        komut("s ${x1.toInt()} ${y1.toInt()} ${x2.toInt()} ${y2.toInt()} $ms")

    /** Deneme için: adb shell setprop debug.akillikumanda.tus 0 → gerçek tuş kapalı (güvenli mod) */
    private fun testleKapali(): Boolean = !etkin || !Ayarlar.gercekTus || try {
        Class.forName("android.os.SystemProperties").getMethod("get", String::class.java)
            .invoke(null, "debug.akillikumanda.tus") == "0"
    } catch (_: Throwable) { false }

    /** Kumanda kapatılınca false olur */
    @Volatile var etkin = true

    /** Gerçek tuş sunucusunu kapatır (kumanda kapatıldı ya da ayar değişti). Bağlantı kapanınca sunucu da biter. */
    fun durdur() {
        kapat(hat)
        // Bu arada kumanda yeniden açıldıysa gerçek tuş bağlantısını yeniden kur
        if (etkin && !testleKapali()) { Thread.sleep(500); baglan() }
    }

    private fun komut(satir: String): Boolean {
        if (!::app.isInitialized) return false
        if (testleKapali()) { durum = "kapali"; return false }
        val h = hat
        if (h == null) { baglan(); return false }
        // Yanıt beklenirken başka komut araya girmesin
        val oldu = synchronized(h) {
            try {
                h.yanitlar.clear()
                if (h.yazIzni.tryAcquire(3, TimeUnit.SECONDS)) {
                    yaz(h.cik, A_WRTE, 1, h.karsi, "$satir\n".toByteArray())
                    h.yanitlar.poll(5, TimeUnit.SECONDS) == "ok"
                } else false
            } catch (_: Throwable) { false }
        }
        if (!oldu) { kapat(h); baglan() }
        return oldu
    }

    private fun kapat(h: Hat?) {
        if (h == null) return
        h.kapandi = true
        h.yanitlar.offer("kapandi")
        try { h.sk.close() } catch (_: Throwable) {}
        if (hat === h) { hat = null; durum = "kapali" }
    }

    /** Arka planda ADB'ye bağlanıp tuş sunucusunu başlatır */
    @Synchronized
    fun baglan() {
        if (!::app.isInitialized || calisiyor || hat != null || testleKapali()) return
        if (!adbAcik()) { durum = "kapali"; return }
        calisiyor = true
        thread(name = "adb") {
            try { adbIleBaslat() } catch (t: Throwable) {
                Log.w(TAG, "ADB bağlantısı bitti: ${t.message}")
            } finally {
                if (hat == null) durum = if (adbAcik() && !testleKapali()) "yok" else "kapali"
                calisiyor = false
            }
        }
    }

    // ---------------- Küçük ADB istemcisi ----------------

    private const val A_CNXN = 0x4e584e43
    private const val A_AUTH = 0x48545541
    private const val A_OPEN = 0x4e45504f
    private const val A_OKAY = 0x59414b4f
    private const val A_CLSE = 0x45534c43
    private const val A_WRTE = 0x45545257

    private fun adbIleBaslat() {
        durum = "baglaniyor"
        val anahtar = anahtar()
        Socket().use { adbOturumu(it, anahtar) }
    }

    private fun adbOturumu(sk: Socket, anahtar: KeyPair) {
        sk.connect(InetSocketAddress("127.0.0.1", 5555), 3000)
        sk.soTimeout = 10_000
        val gir = DataInputStream(sk.getInputStream())
        val cik = sk.getOutputStream()
        yaz(cik, A_CNXN, 0x01000000, 256 * 1024, "host::\u0000".toByteArray())
        var imzaladi = false
        var bagli = false
        while (!bagli) {
            val m = oku(gir)
            when (m.komut) {
                A_AUTH -> if (!imzaladi) {
                    imzaladi = true
                    yaz(cik, A_AUTH, 2, 0, imzala(anahtar, m.veri))
                } else {
                    // Bu anahtar daha önce onaylanmamış: TV'de "USB hata ayıklamasına izin ver" penceresi çıkar
                    durum = "onay"
                    sk.soTimeout = 120_000
                    yaz(cik, A_AUTH, 3, 0, acikAnahtar(anahtar.public as RSAPublicKey))
                }
                A_CNXN -> bagli = true
            }
        }
        durum = "baglaniyor"
        val apk = app.applicationInfo.sourceDir
        // "exec:" ham akış verir: yazdığımız satırlar sunucunun girişine, yanıtları bize gelir.
        // (Ayrı bir yerel soket kullanılmaz: SELinux'u açık kutular, örneğin Mi TV Stick, onu engelliyor.)
        val komut = "exec:CLASSPATH=$apk exec app_process /system/bin tr.akillikumanda.TusSunucu\u0000"
        yaz(cik, A_OPEN, 1, 0, komut.toByteArray())
        val h = Hat(sk, cik)
        sk.soTimeout = 30_000 // sunucu bu sürede hazır olmalı
        val satir = StringBuilder()
        try {
            while (true) {
                val m = oku(gir)
                when (m.komut) {
                    A_OKAY -> { h.karsi = m.arg0; h.yazIzni.release() }
                    A_WRTE -> {
                        yaz(cik, A_OKAY, 1, m.arg0, ByteArray(0))
                        satir.append(String(m.veri))
                        while (true) {
                            val i = satir.indexOf("\n")
                            if (i < 0) break
                            val t = satir.substring(0, i).trim(); satir.delete(0, i + 1)
                            when {
                                t == TusSunucu.HAZIR -> {
                                    if (testleKapali()) return
                                    sk.soTimeout = 0
                                    hat = h; durum = "hazir"
                                    Log.i(TAG, "gerçek tuşlar hazır")
                                }
                                t.startsWith(TusSunucu.YANIT) -> h.yanitlar.offer(t.removePrefix(TusSunucu.YANIT))
                                t.isNotEmpty() -> Log.i(TAG, "tuş sunucusu: $t")
                            }
                        }
                    }
                    A_CLSE -> return
                }
            }
        } finally { kapat(h) }
    }

    private class Mesaj(val komut: Int, val arg0: Int, val arg1: Int, val veri: ByteArray)

    private fun oku(g: DataInputStream): Mesaj {
        val b = ByteArray(24); g.readFully(b)
        val bb = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
        val komut = bb.int; val a0 = bb.int; val a1 = bb.int; val uz = bb.int
        val veri = ByteArray(uz); g.readFully(veri)
        return Mesaj(komut, a0, a1, veri)
    }

    private fun yaz(o: OutputStream, komut: Int, a0: Int, a1: Int, veri: ByteArray) {
        var toplam = 0
        for (x in veri) toplam += x.toInt() and 0xff
        val bb = ByteBuffer.allocate(24 + veri.size).order(ByteOrder.LITTLE_ENDIAN)
        bb.putInt(komut).putInt(a0).putInt(a1).putInt(veri.size).putInt(toplam).putInt(komut.inv()).put(veri)
        synchronized(o) { o.write(bb.array()); o.flush() } // iki iş parçacığı yazabilir
    }

    /** Uygulamaya özel RSA anahtarı (ilk seferde üretilir, TV onayı bu anahtara verilir) */
    private fun anahtar(): KeyPair {
        val gizli = File(app.filesDir, "adbkey"); val acik = File(app.filesDir, "adbkey.pub")
        if (gizli.exists() && acik.exists()) try {
            val kf = KeyFactory.getInstance("RSA")
            return KeyPair(kf.generatePublic(X509EncodedKeySpec(acik.readBytes())),
                kf.generatePrivate(PKCS8EncodedKeySpec(gizli.readBytes())))
        } catch (_: Throwable) {}
        val kp = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        gizli.writeBytes(kp.private.encoded); acik.writeBytes(kp.public.encoded)
        return kp
    }

    private val SHA1_ONEK = byteArrayOf(0x30, 0x21, 0x30, 0x09, 0x06, 0x05, 0x2b, 0x0e, 0x03, 0x02, 0x1a, 0x05, 0x00, 0x04, 0x14)

    /** ADB'nin istediği imza: PKCS#1 v1.5, SHA-1 başlığı + 20 baytlık jeton */
    private fun imzala(kp: KeyPair, jeton: ByteArray): ByteArray {
        val blok = ByteArray(256)
        blok[0] = 0; blok[1] = 1
        val veri = SHA1_ONEK + jeton
        val dolgu = 256 - 3 - veri.size
        for (i in 0 until dolgu) blok[2 + i] = 0xff.toByte()
        blok[2 + dolgu] = 0
        System.arraycopy(veri, 0, blok, 3 + dolgu, veri.size)
        val c = Cipher.getInstance("RSA/ECB/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, kp.private)
        return c.doFinal(blok)
    }

    /** Android'in adbkey.pub biçimi */
    private fun acikAnahtar(k: RSAPublicKey): ByteArray {
        val n = k.modulus
        val r32 = BigInteger.ONE.shiftLeft(32)
        val n0inv = r32.subtract(n.mod(r32).modInverse(r32))
        val rr = BigInteger.ONE.shiftLeft(4096).mod(n)
        val bb = ByteBuffer.allocate(524).order(ByteOrder.LITTLE_ENDIAN)
        bb.putInt(64).putInt(n0inv.toInt())
        val maske = BigInteger.valueOf(0xffffffffL)
        for (i in 0 until 64) bb.putInt(n.shiftRight(32 * i).and(maske).toInt())
        for (i in 0 until 64) bb.putInt(rr.shiftRight(32 * i).and(maske).toInt())
        bb.putInt(k.publicExponent.toInt())
        val s = Base64.encodeToString(bb.array(), Base64.NO_WRAP) + " akillikumanda@tv\u0000"
        return s.toByteArray()
    }
}
