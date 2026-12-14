package tr.akillikumanda

import android.os.SystemClock
import android.view.InputDevice
import android.view.InputEvent
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.MotionEvent
import java.io.File
import java.lang.reflect.Method

/**
 * Gerçek tuş basıcı. Uygulamanın içinde değil, ADB kabuğu yetkisiyle ayrı bir süreç olarak çalışır
 * (Tuslar.kt bunu "app_process" ile başlatır). Komutları kendi ADB bağlantısından (standart giriş) okur,
 * yanıtları aynı yoldan verir; bağlantı kapanınca kendiliğinden biter. Dışarıya açık bir kapısı yoktur.
 */
object TusSunucu {
    const val HAZIR = "@hazir"
    const val YANIT = "@"

    private lateinit var enjekte: Method
    private lateinit var im: Any

    @JvmStatic
    fun main(args: Array<String>) {
        eskileriKapat()
        val sinif = Class.forName("android.hardware.input.InputManager")
        im = sinif.getDeclaredMethod("getInstance").invoke(null)!!
        enjekte = sinif.getMethod("injectInputEvent", InputEvent::class.java, Int::class.javaPrimitiveType)
        de(HAZIR)
        val oku = System.`in`.bufferedReader()
        while (true) {
            val satir = oku.readLine() ?: break
            val cevap = try { calistir(satir); "ok" } catch (_: Throwable) { "hata" }
            de(YANIT + cevap)
        }
        System.exit(0)
    }

    private fun de(s: String) { System.out.write("$s\n".toByteArray()); System.out.flush() }

    private fun calistir(satir: String) {
        val p = satir.split(' ')
        val kod = p.getOrNull(1)?.toIntOrNull() ?: 0
        val n = p.drop(1).map { it.toFloatOrNull() ?: 0f }
        when (p[0]) {
            "k" -> bas(kod, false)
            "l" -> bas(kod, true)
            "t" -> surukle(n[0], n[1], n[0], n[1], 40)
            "u" -> surukle(n[0], n[1], n[0], n[1], 900)
            "s" -> surukle(n[0], n[1], n[2], n[3], n.getOrElse(4) { 220f }.toLong())
        }
    }

    /** Önceki oturumdan ya da eski sürümden (1.1) kalmış tuş sunucularını kapatır */
    private fun eskileriKapat() {
        val ben = android.os.Process.myPid()
        File("/proc").list()?.forEach { ad ->
            val pid = ad.toIntOrNull() ?: return@forEach
            if (pid == ben) return@forEach
            try {
                val k = File("/proc/$pid/cmdline").readText().split('\u0000')
                if (k[0].endsWith("app_process") && "tr.akillikumanda.TusSunucu" in k) android.os.Process.killProcess(pid)
            } catch (_: Throwable) {}
        }
    }

    /** Dokunmatik ekran hareketi: (x1,y1)'den (x2,y2)'ye, sure ms içinde (aynı nokta = dokunma) */
    private fun surukle(x1: Float, y1: Float, x2: Float, y2: Float, sure: Long) {
        val t = SystemClock.uptimeMillis()
        fun gonder(eylem: Int, x: Float, y: Float) {
            val e = MotionEvent.obtain(t, SystemClock.uptimeMillis(), eylem, x, y, 1f, 1f, 0, 1f, 1f, 0, 0)
            e.source = InputDevice.SOURCE_TOUCHSCREEN
            enjekte.invoke(im, e, 0)
            e.recycle()
        }
        gonder(MotionEvent.ACTION_DOWN, x1, y1)
        val adim = (sure / 12).toInt().coerceAtLeast(1)
        for (i in 1..adim) {
            Thread.sleep(sure / adim)
            gonder(MotionEvent.ACTION_MOVE, x1 + (x2 - x1) * i / adim, y1 + (y2 - y1) * i / adim)
        }
        gonder(MotionEvent.ACTION_UP, x2, y2)
    }

    private fun olay(zaman: Long, eylem: Int, kod: Int, tekrar: Int, bayrak: Int) =
        KeyEvent(zaman, SystemClock.uptimeMillis(), eylem, kod, tekrar, 0,
            KeyCharacterMap.VIRTUAL_KEYBOARD, 0, bayrak, InputDevice.SOURCE_KEYBOARD)

    private fun bas(kod: Int, uzun: Boolean) {
        val t = SystemClock.uptimeMillis()
        enjekte.invoke(im, olay(t, KeyEvent.ACTION_DOWN, kod, 0, 0), 0)
        if (uzun) {
            Thread.sleep(550)
            enjekte.invoke(im, olay(t, KeyEvent.ACTION_DOWN, kod, 1, KeyEvent.FLAG_LONG_PRESS), 0)
            Thread.sleep(150)
        }
        enjekte.invoke(im, olay(t, KeyEvent.ACTION_UP, kod, 0, 0), 0)
    }
}
