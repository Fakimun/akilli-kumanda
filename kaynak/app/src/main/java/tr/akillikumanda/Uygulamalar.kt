package tr.akillikumanda

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import java.io.ByteArrayOutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.concurrent.ConcurrentHashMap

/** TV kutusunda yüklü, açılabilen uygulamalar */
object Uygulamalar {

    data class Uyg(val paket: String, val ad: String, val tv: Boolean)

    private val acilabilir = ConcurrentHashMap<String, Boolean>()
    private val ikonlar = ConcurrentHashMap<String, ByteArray>()

    /** Ana ekranda görünen tüm uygulamalar (TV uygulamaları ve telefon uygulamaları), ada göre sıralı */
    fun liste(c: Context): List<Uyg> {
        val pm = c.packageManager
        val sonuc = LinkedHashMap<String, Uyg>()
        fun ekle(kategori: String, tv: Boolean) {
            val i = Intent(Intent.ACTION_MAIN).addCategory(kategori)
            for (r in pm.queryIntentActivities(i, 0)) {
                val p = r.activityInfo.packageName
                if (p == c.packageName) continue
                if (p in sonuc && !tv) continue
                sonuc[p] = Uyg(p, r.loadLabel(pm).toString().trim(), tv || sonuc[p]?.tv == true)
                acilabilir[p] = true
            }
        }
        ekle(Intent.CATEGORY_LEANBACK_LAUNCHER, true)
        ekle(Intent.CATEGORY_LAUNCHER, false)
        return sonuc.values.sortedBy { it.ad.lowercase() }
    }

    fun baslatilabilir(c: Context, p: String): Boolean = acilabilir.getOrPut(p) {
        val pm = c.packageManager
        (pm.getLeanbackLaunchIntentForPackage(p) ?: pm.getLaunchIntentForPackage(p)) != null
    }

    fun ad(c: Context, p: String): String = try {
        val pm = c.packageManager
        pm.getApplicationInfo(p, 0).loadLabel(pm).toString()
    } catch (_: Throwable) { p }

    /** Uygulamayı açar. TV sürümü varsa onu tercih eder. */
    fun ac(c: Context, p: String): Boolean {
        val pm = c.packageManager
        val i = pm.getLeanbackLaunchIntentForPackage(p) ?: pm.getLaunchIntentForPackage(p) ?: return false
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        // Erişilebilirlik servisi üzerinden başlatmak arka plandan açma kısıtına takılmaz
        val ctx: Context = KumandaServisi.aktif ?: c
        return try { ctx.startActivity(i); true } catch (_: Throwable) { false }
    }

    /** Telefonda gösterilecek simge (PNG, 128 px) */
    fun ikon(c: Context, p: String): ByteArray? = ikonlar[p] ?: try {
        val d = c.packageManager.getApplicationIcon(p)
        png(d, 128).also { ikonlar[p] = it }
    } catch (_: Throwable) { null }

    private fun png(d: Drawable, boy: Int): ByteArray {
        val bmp = if (d is BitmapDrawable && d.bitmap != null) Bitmap.createScaledBitmap(d.bitmap, boy, boy, true)
        else Bitmap.createBitmap(boy, boy, Bitmap.Config.ARGB_8888).also {
            val cv = Canvas(it); d.setBounds(0, 0, boy, boy); d.draw(cv)
        }
        val o = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, o)
        return o.toByteArray()
    }
}

object Ag {
    /** Kutunun yerel ağdaki IPv4 adresi (Wi-Fi veya kablo) */
    fun ip(): String? = try {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
            .firstOrNull { it.isSiteLocalAddress }?.hostAddress
    } catch (_: Throwable) { null }
}
