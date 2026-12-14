package tr.akillikumanda

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Kumandanın kalbi. Android'in erişilebilirlik servisi olarak çalışır: kutu açılınca sistem bunu
 * kendisi başlatır (bir kez etkinleştirmek yeter). Telefon sunucusunu açar, imleci çizer,
 * dokunma/kaydırma hareketlerini ve Geri/Ana ekran tuşlarını uygular.
 */
class KumandaServisi : AccessibilityService() {

    companion object {
        const val TAG = "AkilliKumanda"
        @Volatile var aktif: KumandaServisi? = null
    }

    private val main = Handler(Looper.getMainLooper())
    private lateinit var wm: WindowManager
    private lateinit var audio: AudioManager
    private var imlec: ImlecView? = null
    private var imlecParams: WindowManager.LayoutParams? = null
    private var hosgeldin: View? = null
    private var ekranW = 1920
    private var ekranH = 1080
    @Volatile var x = 960f; private set
    @Volatile var y = 540f; private set

    /** Ön plandaki uygulama (telefonda "Açık: ..." olarak görünür) */
    @Volatile var acikPaket: String? = null; private set

    override fun onServiceConnected() {
        super.onServiceConnected()
        aktif = this
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        audio = getSystemService(AUDIO_SERVICE) as AudioManager
        ekranBoyutu()
        x = ekranW / 2f; y = ekranH / 2f
        Ayarlar.yukle(this)
        // "Kutu açılınca başlasın" kapalıysa servis uykuda bekler; TV'deki uygulamadan açılır
        if (Ayarlar.otomatik) baslat(acilis = true)
        Log.i(TAG, "Servis bağlandı (otomatik=${Ayarlar.otomatik}), ekran ${ekranW}x$ekranH")
    }

    /** Kumanda şu an telefona açık mı */
    @Volatile var calisiyor = false; private set

    fun baslat(acilis: Boolean = false) {
        calisiyor = true
        Sunucu.baslat(applicationContext)
        Tuslar.hazirla(applicationContext)
        // TV ekranından elle açılınca bildirim gösterilmez (kullanıcı zaten ayarlar ekranında)
        if (acilis && Ayarlar.bildirim) hosgeldinGoster()
    }

    fun durdur() {
        calisiyor = false
        Sunucu.durdur()
        Tuslar.etkin = false
        Thread { Tuslar.durdur() }.start()
        main.post { imlecGizle(); hosgeldinKaldir() }
    }

    /** Ayarlar ekranında bir şey değişince */
    fun ayarDegisti() = main.post {
        imlecGizle() // boyut değiştiyse yeniden çizilsin
        if (!Ayarlar.gercekTus) Thread { Tuslar.durdur() }.start()
        else if (calisiyor) { Tuslar.etkin = true; Tuslar.baglan() }
    }

    override fun onDestroy() {
        aktif = null
        imlecGizle()
        super.onDestroy()
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        aktif = null
        return super.onUnbind(intent)
    }

    override fun onAccessibilityEvent(e: AccessibilityEvent?) {
        if (e?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val p = e.packageName?.toString() ?: return
        // Sistem arayüzü (ses çubuğu, bildirimler) ve klavye ön plan sayılmaz
        if (p == "com.android.systemui" || p == packageName || p.contains("inputmethod") || p.contains("keyboard")) return
        if (Uygulamalar.baslatilabilir(this, p)) acikPaket = p
    }

    override fun onInterrupt() {}

    private fun ekranBoyutu() {
        if (Build.VERSION.SDK_INT >= 30) {
            val b = wm.maximumWindowMetrics.bounds
            ekranW = b.width(); ekranH = b.height()
        } else {
            val m = android.util.DisplayMetrics()
            @Suppress("DEPRECATION") wm.defaultDisplay.getRealMetrics(m)
            ekranW = m.widthPixels; ekranH = m.heightPixels
        }
    }

    // ---------------- Fare imleci ----------------

    private val gizleIs = Runnable { imlecGizle() }

    /** Telefondaki parmak hareketi kadar imleci kaydırır (dx/dy telefon pikseli) */
    fun imlecKaydir(dx: Float, dy: Float) { main.post {
        val k = ekranW / 640f * Ayarlar.hizCarpani // telefon yüzeyi ~ 640 birim genişlik kabul edilir
        x = (x + dx * k).coerceIn(0f, ekranW - 1f)
        y = (y + dy * k).coerceIn(0f, ekranH - 1f)
        imlecGoster()
    } }

    private fun imlecGoster() {
        val boy = (ekranH / 22 * Ayarlar.boyutCarpani).toInt().coerceAtLeast(24)
        if (imlec == null) {
            val v = ImlecView(this, boy)
            val lp = WindowManager.LayoutParams(
                boy, boy,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
            ).apply { gravity = Gravity.TOP or Gravity.START }
            try { wm.addView(v, lp); imlec = v; imlecParams = lp } catch (t: Throwable) { Log.w(TAG, "imleç eklenemedi", t); return }
        }
        imlecParams?.let { it.x = x.toInt(); it.y = y.toInt(); try { wm.updateViewLayout(imlec, it) } catch (_: Throwable) {} }
        main.removeCallbacks(gizleIs)
        main.postDelayed(gizleIs, Ayarlar.gizleSn * 1000L)
    }

    private fun imlecGizle() {
        imlec?.let { try { wm.removeView(it) } catch (_: Throwable) {} }
        imlec = null; imlecParams = null
    }

    // ---------------- Dokunma hareketleri ----------------

    private fun hareket(path: Path, sure: Long) {
        val g = GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0, sure)).build()
        main.post {
            val ok = dispatchGesture(g, object : GestureResultCallback() {
                override fun onCancelled(d: GestureDescription?) { Log.w(TAG, "hareket iptal") }
            }, null)
            if (!ok) Log.w(TAG, "hareket gönderilemedi")
        }
    }

    /** İmlecin olduğu yere dokunur (uzun = basılı tutma) */
    fun tikla(uzun: Boolean = false) {
        main.post { imlecGoster() }
        // 1) Gerçek dokunma (ADB açıkken), 2) imlecin altındaki öğeye tıkla, 3) Android'in hareket özelliği
        if (Tuslar.dokun(x, y, uzun)) return
        if (ogeyeTikla(uzun)) return
        hareket(Path().apply { moveTo(x, y) }, if (uzun) 900 else 40)
    }

    /** İmlecin altındaki en küçük tıklanabilir öğeyi bulup ona tıklar */
    private fun ogeyeTikla(uzun: Boolean): Boolean {
        val n = noktadaki { if (uzun) it.isLongClickable else it.isClickable } ?: return false
        return n.performAction(if (uzun) AccessibilityNodeInfo.ACTION_LONG_CLICK else AccessibilityNodeInfo.ACTION_CLICK)
    }

    private fun noktadaki(sart: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo? {
        val kokler = try { windows.mapNotNull { it.root } } catch (_: Throwable) { emptyList() }
            .ifEmpty { listOfNotNull(rootInActiveWindow) }
        val r = Rect()
        val px = x.toInt(); val py = y.toInt()
        for (kok in kokler) {
            var bulunan: AccessibilityNodeInfo? = null
            fun gez(n: AccessibilityNodeInfo, derinlik: Int) {
                if (derinlik > 40) return
                n.getBoundsInScreen(r)
                if (!r.contains(px, py) || !n.isVisibleToUser) return
                if (sart(n)) bulunan = n
                for (i in 0 until n.childCount) n.getChild(i)?.let { gez(it, derinlik + 1) }
            }
            gez(kok, 0)
            if (bulunan != null) return bulunan
        }
        return null
    }

    /** Telefondaki iki parmak kaydırması: içerik parmakla aynı yöne gider */
    fun kaydir(dx: Float, dy: Float) {
        val k = ekranW / 640f * 1.6f
        val bx = x.coerceIn(ekranW * 0.1f, ekranW * 0.9f)
        val by = y.coerceIn(ekranH * 0.15f, ekranH * 0.85f)
        val ex = (bx + dx * k).coerceIn(1f, ekranW - 2f)
        val ey = (by + dy * k).coerceIn(1f, ekranH - 2f)
        if (kotlin.math.abs(ex - bx) < 2 && kotlin.math.abs(ey - by) < 2) return
        if (Tuslar.surukle(bx, by, ex, ey, 220)) return
        // Güvenli mod: imlecin altındaki kaydırılabilir listeye "kaydır" komutu (parmak yukarı = ileri)
        val liste = noktadaki { it.isScrollable }
        val ileri = if (kotlin.math.abs(dy) >= kotlin.math.abs(dx)) dy < 0 else dx < 0
        if (liste != null && liste.performAction(
                if (ileri) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)) return
        hareket(Path().apply { moveTo(bx, by); lineTo(ex, ey) }, 220)
    }

    /** Telefondaki kaydırma düğmeleri: her basışta ekranın yaklaşık üçte biri kadar tek, yumuşak bir kaydırma */
    fun sayfaKaydir(asagi: Boolean) {
        val bx = x.coerceIn(ekranW * 0.1f, ekranW * 0.9f)
        val ust = ekranH * 0.3f; val alt = ekranH * 0.7f
        // İçerik aşağı insin (sayfanın altı görünsün) = parmak aşağıdan yukarı
        val (y1, y2) = if (asagi) alt to ust else ust to alt
        if (Tuslar.surukle(bx, y1, bx, y2, 300)) return
        val liste = noktadaki { it.isScrollable }
        if (liste != null && liste.performAction(
                if (asagi) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)) return
        hareket(Path().apply { moveTo(bx, y1); lineTo(bx, y2) }, 300)
    }

    // ---------------- Tuşlar ----------------

    fun genelTus(ad: String): Boolean = when (ad) {
        "back" -> performGlobalAction(GLOBAL_ACTION_BACK)
        "home" -> performGlobalAction(GLOBAL_ACTION_HOME)
        "recents" -> performGlobalAction(GLOBAL_ACTION_RECENTS)
        "notifications" -> performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
        else -> false
    }

    /**
     * ADB yokken yön tuşları: uygulamadaki seçili öğeden o yöndeki öğeye odak taşınır.
     * Çoğu TV uygulamasında çalışır; kendi çizimini yapan bazı uygulamalarda (oyunlar, YouTube) tutmayabilir.
     */
    fun odakTasi(yon: Int): Boolean {
        val kok = rootInActiveWindow ?: return false
        val odak = kok.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        if (odak == null) {
            val ilk = ilkOdaklanabilir(kok) ?: return false
            return ilk.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        }
        val sonraki = try { odak.focusSearch(yon) } catch (_: Throwable) { null }
        if (sonraki != null && sonraki.performAction(AccessibilityNodeInfo.ACTION_FOCUS)) return true
        // Android bulamadıysa: ekrandaki konumlara bakıp o yöndeki en yakın öğeyi seç
        enYakin(kok, odak, yon)?.let { if (it.performAction(AccessibilityNodeInfo.ACTION_FOCUS)) return true }
        // Odak gidemediyse listeyi kaydırmayı dene
        val ileri = yon == View.FOCUS_DOWN || yon == View.FOCUS_RIGHT
        var n: AccessibilityNodeInfo? = odak
        while (n != null) {
            if (n.isScrollable) return n.performAction(
                if (ileri) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)
            n = n.parent
        }
        return false
    }

    /** ADB yokken Tamam tuşu: seçili öğeye tıklar */
    fun odakTikla(): Boolean {
        val kok = rootInActiveWindow ?: return false
        val odak = kok.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
        var n: AccessibilityNodeInfo? = odak
        while (n != null) {
            if (n.isClickable && n.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
            n = n.parent
        }
        // Tıklanabilir değilse ortasına dokun
        val r = Rect(); odak.getBoundsInScreen(r)
        if (r.isEmpty) return false
        hareket(Path().apply { moveTo(r.exactCenterX(), r.exactCenterY()) }, 40)
        return true
    }

    /** Odaklı öğeden verilen yöndeki en yakın odaklanabilir öğe (Android'in FocusFinder mantığına benzer) */
    private fun enYakin(kok: AccessibilityNodeInfo, odak: AccessibilityNodeInfo, yon: Int): AccessibilityNodeInfo? {
        val o = Rect(); odak.getBoundsInScreen(o)
        var enIyi: AccessibilityNodeInfo? = null
        var enIyiPuan = Long.MAX_VALUE
        val r = Rect()
        val kuyruk = ArrayDeque<AccessibilityNodeInfo>(); kuyruk.add(kok)
        var sayac = 0
        while (kuyruk.isNotEmpty() && sayac++ < 1500) {
            val n = kuyruk.removeFirst()
            for (i in 0 until n.childCount) n.getChild(i)?.let { kuyruk.add(it) }
            if (!n.isFocusable || !n.isVisibleToUser || n == odak) continue
            n.getBoundsInScreen(r)
            if (r.isEmpty || r.contains(o) || o.contains(r)) continue
            // ana eksende ilerleme ve yan eksende kayma
            val (ana, yan) = when (yon) {
                View.FOCUS_RIGHT -> (r.left - o.right).toLong() to (r.centerY() - o.centerY()).toLong()
                View.FOCUS_LEFT -> (o.left - r.right).toLong() to (r.centerY() - o.centerY()).toLong()
                View.FOCUS_DOWN -> (r.top - o.bottom).toLong() to (r.centerX() - o.centerX()).toLong()
                else -> (o.top - r.bottom).toLong() to (r.centerX() - o.centerX()).toLong()
            }
            // Öğe gerçekten o yönde olmalı (biraz örtüşmeye izin ver)
            val ileri = when (yon) {
                View.FOCUS_RIGHT -> r.centerX() > o.centerX() + o.width() / 4
                View.FOCUS_LEFT -> r.centerX() < o.centerX() - o.width() / 4
                View.FOCUS_DOWN -> r.centerY() > o.centerY() + o.height() / 4
                else -> r.centerY() < o.centerY() - o.height() / 4
            }
            if (!ileri) continue
            val a = ana.coerceAtLeast(0)
            val puan = 13 * a * a + yan * yan
            if (puan < enIyiPuan) { enIyiPuan = puan; enIyi = n }
        }
        return enIyi
    }

    private fun ilkOdaklanabilir(n: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val kuyruk = ArrayDeque<AccessibilityNodeInfo>()
        kuyruk.add(n)
        var sayac = 0
        while (kuyruk.isNotEmpty() && sayac++ < 400) {
            val d = kuyruk.removeFirst()
            if (d.isFocusable && d.isVisibleToUser) return d
            for (i in 0 until d.childCount) d.getChild(i)?.let { kuyruk.add(it) }
        }
        return null
    }

    /** Seçili yazı kutusuna metin yazar */
    fun yaz(metin: String): Boolean {
        val kok = rootInActiveWindow ?: return false
        val odak = kok.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
        if (!odak.isEditable) return false
        val b = android.os.Bundle()
        b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, metin)
        return odak.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b)
    }

    /** Yazı kutusunda "Ara/Git" (Android 11+) */
    fun yaziOnayla(): Boolean {
        if (Build.VERSION.SDK_INT < 30) return false
        val kok = rootInActiveWindow ?: return false
        val odak = kok.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
        return odak.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
    }

    // ---------------- Ses ve medya ----------------

    fun ses(ad: String) {
        val yon = when (ad) {
            "up" -> AudioManager.ADJUST_RAISE
            "down" -> AudioManager.ADJUST_LOWER
            else -> AudioManager.ADJUST_TOGGLE_MUTE
        }
        audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, yon, AudioManager.FLAG_SHOW_UI)
    }

    fun sesDurumu(): Triple<Int, Int, Boolean> {
        val m = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val c = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        val sessiz = if (Build.VERSION.SDK_INT >= 23) audio.isStreamMute(AudioManager.STREAM_MUSIC) else false
        return Triple(c, m, sessiz)
    }

    /** Oynat/duraklat, ileri/geri sar: o an çalan oynatıcıya gider (ADB gerekmez) */
    fun medyaTusu(kod: Int) {
        val t = SystemClock.uptimeMillis()
        audio.dispatchMediaKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, kod, 0))
        audio.dispatchMediaKeyEvent(KeyEvent(t, t + 20, KeyEvent.ACTION_UP, kod, 0))
    }

    // ---------------- Açılış bildirimi ----------------

    private fun hosgeldinGoster(deneme: Int = 0) { main.postDelayed({
        val ip = Ag.ip()
        // Kutu yeni açıldıysa ağ birkaç saniye sonra gelir: 40 sn'ye kadar bekle
        if (ip == null && deneme < 8) { hosgeldinGoster(deneme + 1); return@postDelayed }
        hosgeldinKaldir()
        val d = resources.displayMetrics.density
        fun px(v: Number) = (v.toFloat() * d).toInt()
        // Apple TV tarzı bildirim: koyu, yuvarlak köşeli kart; solda uygulama simgesi
        val kutu = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(px(14), px(14), px(22), px(14))
            background = GradientDrawable().apply { cornerRadius = 22 * d; setColor(Color.argb(240, 30, 30, 34)) }
        }
        kutu.addView(android.widget.ImageView(this).apply {
            setImageResource(R.drawable.ic_launcher); scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
            clipToOutline = true; background = GradientDrawable().apply { cornerRadius = 11 * d; setColor(Color.DKGRAY) }
        }, LinearLayout.LayoutParams(px(46), px(46)).apply { rightMargin = px(14) })
        val yazilar = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        kutu.addView(yazilar)
        fun satir(s: String, boy: Float, renk: Int, kalin: Boolean = false) = TextView(this).apply {
            text = s; textSize = boy; setTextColor(renk)
            if (kalin) typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
        }.also { yazilar.addView(it) }
        satir(L("Akıllı Kumanda hazır", "Akıllı Kumanda is ready"), 17f, Color.WHITE, true)
        satir(if (ip != null) L("Telefonda açın: ", "Open on your phone: ") + "$ip:${Sunucu.PORT}" else L("Ağ bağlantısı bekleniyor…", "Waiting for the network…"), 14f, Color.argb(160, 235, 235, 245))
        kutu.alpha = 0f; kutu.translationY = -20 * d
        kutu.animate().alpha(1f).translationY(0f).setStartDelay(100).setDuration(350).start()
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = (32 * d).toInt(); y = (32 * d).toInt()
        }
        try { wm.addView(kutu, lp); hosgeldin = kutu } catch (t: Throwable) { Log.w(TAG, "bildirim gösterilemedi", t) }
        main.postDelayed({ hosgeldinKaldir() }, 10_000)
    }, if (deneme == 0) 1500L else 5000L) }

    private fun hosgeldinKaldir() {
        hosgeldin?.let { try { wm.removeView(it) } catch (_: Throwable) {} }
        hosgeldin = null
    }

    /** Ok biçimli fare imleci */
    private class ImlecView(c: Context, val boy: Int) : View(c) {
        private val dolgu = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.FILL }
        private val kenar = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK; style = Paint.Style.STROKE; strokeWidth = boy / 14f; strokeJoin = Paint.Join.ROUND
        }
        private val ok = Path()
        override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
            val s = boy / 24f
            ok.reset()
            ok.moveTo(2 * s, 1 * s); ok.lineTo(2 * s, 19 * s); ok.lineTo(6.5f * s, 14.5f * s)
            ok.lineTo(9.5f * s, 21.5f * s); ok.lineTo(12.5f * s, 20.2f * s); ok.lineTo(9.6f * s, 13.4f * s)
            ok.lineTo(15.5f * s, 13.4f * s); ok.close()
        }
        override fun onDraw(c: Canvas) { c.drawPath(ok, dolgu); c.drawPath(ok, kenar) }
    }
}
