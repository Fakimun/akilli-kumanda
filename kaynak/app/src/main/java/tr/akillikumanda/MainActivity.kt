package tr.akillikumanda

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter

/**
 * TV'deki ekran (Apple TV ayarları tarzı): solda uygulama kimliği, durum ve QR kod;
 * sağda bölümlere ayrılmış, kumandayla gezilen ayarlar. Odaklanan satır beyaza döner ve hafifçe büyür.
 */
class MainActivity : Activity() {

    private val ARKA_UST = Color.rgb(28, 30, 38)
    private val ARKA_ALT = Color.rgb(0, 0, 0)
    private val SATIR = Color.argb(20, 255, 255, 255)
    private val SOLUK = Color.argb(150, 235, 235, 245)
    private val COK_SOLUK = Color.argb(90, 235, 235, 245)
    private val YESIL = Color.rgb(48, 209, 88)
    private val TURUNCU = Color.rgb(255, 159, 10)
    private val MAVI = Color.rgb(10, 132, 255)

    private val h = Handler(Looper.getMainLooper())
    private val yenile = object : Runnable { override fun run() { guncelle(); h.postDelayed(this, 1500) } }
    private val satirlar = mutableListOf<Satir>()

    private lateinit var durumYazi: TextView
    private lateinit var durumHap: LinearLayout
    private lateinit var durumNokta: View
    private lateinit var adresYazi: TextView
    private lateinit var sonYazi: TextView
    private lateinit var kodHap: TextView
    private lateinit var qr: ImageView
    private lateinit var qrKart: FrameLayout
    private var sonAdres: String? = null
    private var d = 1f
    private fun px(v: Number) = (v.toFloat() * d).toInt()

    /**
     * Ayarlar listesindeki bir satır. OK veya sağ ile ileri, sol ile geri değişir.
     * [bolum] doluysa satırın üstüne küçük bir bölüm başlığı gelir.
     */
    private inner class Satir(
        val baslik: String,
        val bolum: String? = null,
        val aciklama: () -> String = { "" },
        /** Satır seçiliyken gösterilen uzun açıklama (boşsa normal açıklama) */
        val ayrinti: () -> String = { "" },
        val deger: () -> String = { "" },
        val gorunur: () -> Boolean = { true },
        val secenekli: Boolean = false,
        val uyari: Boolean = false,
        val degistir: (yon: Int) -> Unit,
    ) {
        lateinit var gorunum: LinearLayout
        var bolumV: TextView? = null
        lateinit var baslikV: TextView
        lateinit var aciklamaV: TextView
        lateinit var degerV: TextView
        var odakta = false

        fun kur(liste: LinearLayout) {
            if (bolum != null) {
                bolumV = TextView(this@MainActivity).apply {
                    text = bolum.uppercase(java.util.Locale(if (Lang.isTr) "tr" else "en")); textSize = 12.5f; setTextColor(COK_SOLUK)
                    letterSpacing = 0.08f; typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                    setPadding(px(18), px(18), 0, px(8))
                }
                liste.addView(bolumV)
            }
            gorunum = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                isFocusable = true
                minimumHeight = px(56)
                setPadding(px(18), px(11), px(18), px(11))
                setOnClickListener { degistir(+1); yenidenYaz() }
                setOnKeyListener { _, kod, e ->
                    if (e.action != KeyEvent.ACTION_DOWN) return@setOnKeyListener false
                    when (kod) {
                        KeyEvent.KEYCODE_DPAD_RIGHT -> { degistir(+1); yenidenYaz(); true }
                        KeyEvent.KEYCODE_DPAD_LEFT -> { degistir(-1); yenidenYaz(); true }
                        else -> false
                    }
                }
                setOnFocusChangeListener { v, f ->
                    odakta = f
                    val s = if (f) 1.035f else 1f
                    v.animate().scaleX(s).scaleY(s).translationZ(if (f) px(10).toFloat() else 0f).setDuration(150).start()
                    yenidenYaz()
                    // Seçilince uzayan satır ekrandan taşmasın: yeni boyuta göre görünür alana getir
                    if (f) v.post { v.requestRectangleOnScreen(android.graphics.Rect(0, 0, v.width, v.height), false) }
                }
            }
            val sol = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.VERTICAL }
            baslikV = TextView(this@MainActivity).apply {
                textSize = 17f; typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            }
            aciklamaV = TextView(this@MainActivity).apply { textSize = 13f; setPadding(0, px(2), 0, 0); setLineSpacing(0f, 1.18f) }
            sol.addView(baslikV); sol.addView(aciklamaV)
            degerV = TextView(this@MainActivity).apply {
                textSize = 16f; gravity = Gravity.END or Gravity.CENTER_VERTICAL
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            }
            gorunum.addView(sol, LinearLayout.LayoutParams(0, -2, 1f))
            gorunum.addView(degerV, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = px(16) })
            liste.addView(gorunum, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = px(6) })
            yenidenYaz()
        }

        fun yenidenYaz() {
            val a = ayrinti().takeIf { odakta && it.isNotEmpty() } ?: aciklama(); val dg = deger()
            val gor = gorunur()
            gorunum.visibility = if (gor) View.VISIBLE else View.GONE
            bolumV?.visibility = if (gor) View.VISIBLE else View.GONE
            baslikV.text = baslik
            aciklamaV.text = a; aciklamaV.visibility = if (a.isEmpty()) View.GONE else View.VISIBLE
            // Çok seçenekli satırda odaktayken "‹ değer ›" gösterilir: sağ/sol ile değiştiği anlaşılsın
            degerV.text = if (odakta && secenekli && dg.isNotEmpty()) "‹  $dg  ›" else dg
            degerV.visibility = if (dg.isEmpty()) View.GONE else View.VISIBLE
            if (odakta) {
                gorunum.background = yuvarlak(Color.WHITE, 14)
                baslikV.setTextColor(Color.BLACK)
                aciklamaV.setTextColor(Color.argb(150, 0, 0, 0))
                degerV.setTextColor(when (dg) { L("Açık", "On") -> Color.rgb(36, 138, 61); else -> Color.argb(170, 0, 0, 0) })
            } else {
                gorunum.background = yuvarlak(if (uyari) Color.argb(60, 255, 159, 10) else SATIR, 14)
                baslikV.setTextColor(Color.WHITE)
                aciklamaV.setTextColor(SOLUK)
                degerV.setTextColor(when (dg) { L("Açık", "On") -> YESIL; else -> SOLUK })
            }
        }
    }

    private fun yuvarlak(renk: Int, r: Number) = GradientDrawable().apply { setColor(renk); cornerRadius = px(r).toFloat() }
    private fun acKapa(b: Boolean) = if (b) L("Açık", "On") else L("Kapalı", "Off")
    private val sv get() = KumandaServisi.aktif

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Ayarlar.yukle(this)
        d = resources.displayMetrics.density

        val kok = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(px(56), px(36), px(48), px(28))
            // Sabit (bir kez çizilen) dikey geçiş: üstte hafif gri, altta siyah
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(ARKA_UST, ARKA_ALT))
        }

        // ---------- Sol: kimlik, durum, bağlantı ----------
        val sol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        val baslik = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        baslik.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_launcher); scaleType = ImageView.ScaleType.CENTER_CROP
            clipToOutline = true; background = yuvarlak(Color.DKGRAY, 12)
        }, LinearLayout.LayoutParams(px(48), px(48)).apply { rightMargin = px(14) })
        baslik.addView(TextView(this).apply {
            text = "Akıllı Kumanda"; textSize = 26f; setTextColor(Color.WHITE)
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
        })
        sol.addView(baslik, LinearLayout.LayoutParams(-1, -2))

        durumHap = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(px(12), px(6), px(14), px(6))
            background = yuvarlak(Color.argb(28, 255, 255, 255), 20)
        }
        durumNokta = View(this)
        durumHap.addView(durumNokta, LinearLayout.LayoutParams(px(9), px(9)).apply { rightMargin = px(8) })
        durumYazi = TextView(this).apply { textSize = 14f; setTextColor(Color.WHITE) }
        durumHap.addView(durumYazi)
        sol.addView(durumHap, LinearLayout.LayoutParams(-2, -2).apply { topMargin = px(14); gravity = Gravity.START })

        qrKart = FrameLayout(this).apply {
            setPadding(px(14), px(14), px(14), px(14)); background = yuvarlak(Color.WHITE, 22)
            elevation = px(12).toFloat()
        }
        qr = ImageView(this)
        qrKart.addView(qr, FrameLayout.LayoutParams(-1, -1))
        sol.addView(qrKart, LinearLayout.LayoutParams(px(186), px(186)).apply { topMargin = px(26) })

        sol.addView(TextView(this).apply {
            text = L("Telefonun kamerasıyla okutun", "Scan with your phone camera"); textSize = 13f; setTextColor(SOLUK); gravity = Gravity.CENTER
            setPadding(0, px(14), 0, px(2))
        })
        adresYazi = TextView(this).apply {
            textSize = 19f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        sol.addView(adresYazi)
        kodHap = TextView(this).apply {
            textSize = 14f; setTextColor(Color.BLACK); gravity = Gravity.CENTER
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setPadding(px(14), px(5), px(14), px(5)); background = yuvarlak(TURUNCU, 20)
        }
        sol.addView(kodHap, LinearLayout.LayoutParams(-2, -2).apply { topMargin = px(10) })

        // Boşluk, sonra alt bilgiler
        sol.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
        sonYazi = TextView(this).apply { textSize = 13f; setTextColor(SOLUK); gravity = Gravity.CENTER }
        sol.addView(sonYazi)
        sol.addView(TextView(this).apply {
            text = L("iPhone'da Safari → Paylaş → \"Ana Ekrana Ekle\"\nile kumanda bir uygulama gibi açılır.", "On iPhone: Safari → Share → \"Add to Home Screen\"\nopens the remote like an app.")
            textSize = 12f; setTextColor(COK_SOLUK); gravity = Gravity.CENTER; setPadding(0, px(6), 0, 0)
            setLineSpacing(0f, 1.15f)
        })
        kok.addView(sol, LinearLayout.LayoutParams(px(290), -1))

        // ---------- Sağ: ayarlar ----------
        val sag = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        sag.addView(TextView(this).apply {
            text = L("Ayarlar", "Settings"); textSize = 26f; setTextColor(Color.WHITE)
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            setPadding(px(14), 0, 0, px(2))
        })
        // Büyüyen (odaktaki) satır kesilmesin diye listede kenar boşluğu var; kaydırma alanı ise başlığın üstüne taşmasın diye kırpılır
        val liste = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(px(14), px(6), px(14), px(30))
            clipChildren = false; clipToPadding = false
        }

        satirlar += Satir(L("Erişilebilirlik iznini açın", "Allow accessibility access"), uyari = true,
            aciklama = { L("Kumandanın çalışması için gerekli. OK'ye basın, Akıllı Kumanda'yı açın.", "Required for the remote to work. Press OK, then turn on Akıllı Kumanda.") },
            gorunur = { !servisAcik() }) {
            try { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) } catch (_: Throwable) {}
        }
        satirlar += Satir(L("Kumanda", "Remote"), bolum = L("Kumanda", "Remote"),
            aciklama = { if (sv?.calisiyor == true) L("Telefondan kullanılabilir", "Ready to use from your phone") else L("Kapalı: telefon bağlanamaz", "Off: phones cannot connect") },
            deger = { acKapa(sv?.calisiyor == true) }, gorunur = { servisAcik() }) {
            val s = sv ?: return@Satir
            if (s.calisiyor) s.durdur() else s.baslat()
            h.postDelayed({ guncelle() }, 400)
        }
        satirlar += Satir(L("Kutu açılınca otomatik başlasın", "Start with the TV"),
            aciklama = { if (Ayarlar.otomatik) L("TV her açıldığında kumanda kendiliğinden çalışır", "The remote starts whenever the TV turns on") else L("Kullanmak için bu ekrandan Kumanda'yı açın", "To use it, turn on Remote from this screen") },
            deger = { acKapa(Ayarlar.otomatik) }) { Ayarlar.otomatik = !Ayarlar.otomatik }
        satirlar += Satir(L("Açılış bildirimi", "Startup message"),
            aciklama = { L("Kutu açılınca sağ üstte kısa bir bildirim", "A short message at the top right when the TV turns on") },
            deger = { acKapa(Ayarlar.bildirim) }) { Ayarlar.bildirim = !Ayarlar.bildirim }
        satirlar += Satir(L("Gerçek kumanda tuşları", "Real remote buttons"),
            aciklama = {
                when {
                    !Ayarlar.gercekTus -> L("Kapalı: yön tuşları seçimi kaydırarak çalışır", "Off: direction buttons move the selection instead")
                    Tuslar.durum == "hazir" -> L("Tuşlar her uygulamada gerçek kumanda gibi çalışır", "Buttons work like a real remote in every app")
                    !adbAcik() -> L("ADB (ağ hata ayıklaması) kapalı olduğu için kullanılamıyor", "Unavailable because ADB (network debugging) is off")
                    else -> L("Hazırlanıyor…", "Getting ready…")
                }
            },
            deger = { acKapa(Ayarlar.gercekTus) }) { Ayarlar.gercekTus = !Ayarlar.gercekTus; sv?.ayarDegisti() }

        satirlar += Satir(L("ADB (ağ hata ayıklaması)", "ADB (network debugging)"),
            aciklama = {
                (if (adbAcik()) L("Tuşlar her uygulamada çalışır", "Buttons work in every app") else L("Güvenli mod: bazı ekranlarda sınırlı", "Safe mode: limited on some screens")) +
                    L(" · farkı görmek için OK", " · press OK to compare")
            },
            deger = { acKapa(adbAcik()) }) { adbPenceresi() }

        satirlar += Satir(L("Hız", "Speed"), bolum = L("İmleç", "Cursor"), secenekli = true,
            deger = { arrayOf(L("Yavaş", "Slow"), L("Normal", "Normal"), L("Hızlı", "Fast"))[Ayarlar.hiz] }) {
            Ayarlar.hiz = (Ayarlar.hiz + it + 3) % 3
        }
        satirlar += Satir(L("Boyut", "Size"), secenekli = true, deger = { arrayOf(L("Küçük", "Small"), L("Normal", "Normal"), L("Büyük", "Large"))[Ayarlar.boyut] }) {
            Ayarlar.boyut = (Ayarlar.boyut + it + 3) % 3; sv?.ayarDegisti()
        }
        val sureler = intArrayOf(5, 10, 30, 60)
        satirlar += Satir(L("Gizlenme süresi", "Hide after"), secenekli = true,
            aciklama = { L("Fare kullanılmayınca imleç bu süre sonra kaybolur", "The cursor disappears after this long without use") },
            deger = { L("${Ayarlar.gizleSn} sn", "${Ayarlar.gizleSn} s") }) {
            val i = sureler.indexOf(Ayarlar.gizleSn).coerceAtLeast(0)
            Ayarlar.gizleSn = sureler[(i + it + sureler.size) % sureler.size]
        }

        satirlar += Satir(L("Telefonda erişim kodu iste", "Ask for an access code"), bolum = L("Güvenlik", "Security"),
            aciklama = { if (Ayarlar.kodIste) L("Yeni bağlanan telefon ${Ayarlar.kod} kodunu girmeli", "New phones must enter the code ${Ayarlar.kod}") else L("Aynı Wi-Fi'daki herkes kumandayı açabilir", "Anyone on the same Wi-Fi can open the remote") },
            deger = { acKapa(Ayarlar.kodIste) }) { Ayarlar.kodIste = !Ayarlar.kodIste }
        satirlar += Satir(L("Yeni kod oluştur", "Create a new code"),
            aciklama = { L("Eski kodla bağlanmış telefonlardan yeniden kod istenir", "Phones that used the old code must enter the new one") },
            gorunur = { Ayarlar.kodIste }) { Ayarlar.yeniKod() }

        satirlar += Satir(L("Sürüm", "Version"), bolum = L("Hakkında", "About"), deger = { surum() }) { }

        satirlar.forEach { it.kur(liste) }
        val kaydir = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            isVerticalFadingEdgeEnabled = true; setFadingEdgeLength(px(24))
            addView(liste)
        }
        sag.addView(kaydir, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = px(8) })
        kok.addView(sag, LinearLayout.LayoutParams(0, -1, 1f).apply { leftMargin = px(44) })
        setContentView(kok)
        h.post { satirlar.firstOrNull { it.gorunum.visibility == View.VISIBLE }?.gorunum?.requestFocus() }
    }

    /** ADB açık / kapalı farkını iki küçük kartta gösteren pencere */
    private fun adbPenceresi() {
        val pencere = android.app.Dialog(this)
        pencere.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        val kutu = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(30), px(26), px(30), px(24))
            background = yuvarlak(Color.rgb(28, 28, 30), 26)
        }
        kutu.addView(TextView(this).apply {
            text = L("ADB ne işe yarar?", "What is ADB for?"); textSize = 22f; setTextColor(Color.WHITE)
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
        })
        kutu.addView(TextView(this).apply {
            text = L("Kumanda, gerçek tuş basabilmek için Android'in geliştirici bağlantısını (ADB) kullanır.", "The remote uses Android's developer connection (ADB) to send real button presses.")
            textSize = 13.5f; setTextColor(SOLUK); setPadding(0, px(4), 0, px(18))
        })
        val kartlar = LinearLayout(this)
        fun kart(baslik: String, nokta: Int, acik: Boolean, satirlar: List<Pair<String, Int>>): View {
            val k = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(px(18), px(16), px(18), px(16))
                background = yuvarlak(Color.rgb(44, 44, 46), 18)
            }
            val bas = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
            bas.addView(View(this).apply { background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(nokta) } },
                LinearLayout.LayoutParams(px(9), px(9)).apply { rightMargin = px(8) })
            bas.addView(TextView(this).apply {
                text = baslik; textSize = 16f; setTextColor(Color.WHITE)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            })
            if (acik == adbAcik()) bas.addView(TextView(this).apply {
                text = L("ŞU AN", "NOW"); textSize = 10f; setTextColor(Color.BLACK); letterSpacing = 0.06f
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                setPadding(px(7), px(2), px(7), px(2)); background = yuvarlak(nokta, 8)
            }, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = px(10) })
            k.addView(bas)
            satirlar.forEach { (yazi, renk) ->
                k.addView(TextView(this).apply {
                    text = yazi; textSize = 13.5f; setTextColor(renk); setPadding(0, px(9), 0, 0)
                })
            }
            return k
        }
        kartlar.addView(kart(L("ADB açık", "ADB on"), YESIL, true, listOf(
            L("✓  Tuşlar her uygulamada çalışır", "✓  Buttons work in every app") to Color.WHITE,
            L("✓  YouTube ve oyunlar dahil", "✓  Including YouTube and games") to Color.WHITE,
            L("!  Aynı Wi-Fi'daki biri kutuya bağlanabilir", "!  Others on your Wi-Fi may connect to the TV") to TURUNCU,
        )), LinearLayout.LayoutParams(px(300), -1).apply { rightMargin = px(12) })
        kartlar.addView(kart(L("ADB kapalı", "ADB off"), Color.rgb(142, 142, 147), false, listOf(
            L("✓  Daha güvenli", "✓  More secure") to Color.WHITE,
            L("✓  Menülerde yön tuşları çalışır", "✓  Direction buttons work in menus") to Color.WHITE,
            L("–  YouTube gibi ekranlarda Fare'yi kullanın", "–  Use Mouse in apps such as YouTube") to SOLUK,
        )), LinearLayout.LayoutParams(px(300), -1))
        kutu.addView(kartlar)
        kutu.addView(TextView(this).apply {
            text = L("Ses, Geri, Ana ekran, uygulama açma ve yazı her iki durumda da çalışır.", "Volume, Back, Home, opening apps and typing work either way.")
            textSize = 12.5f; setTextColor(COK_SOLUK); setPadding(px(2), px(14), 0, px(18))
        })
        val dugmeler = LinearLayout(this).apply { gravity = Gravity.END }
        fun dugme(yazi: String, eylem: () -> Unit) = TextView(this).apply {
            text = yazi; textSize = 15f; gravity = Gravity.CENTER; isFocusable = true
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setPadding(px(22), px(10), px(22), px(10))
            fun boya(f: Boolean) { background = yuvarlak(if (f) Color.WHITE else Color.rgb(58, 58, 60), 22); setTextColor(if (f) Color.BLACK else Color.WHITE) }
            boya(false)
            setOnFocusChangeListener { v, f -> boya(f); v.animate().scaleX(if (f) 1.06f else 1f).scaleY(if (f) 1.06f else 1f).setDuration(120).start() }
            setOnClickListener { eylem() }
        }
        val ayarlar = dugme(L("Geliştirici seçeneklerini aç", "Open developer options")) {
            pencere.dismiss()
            val acildi = try { startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)); true } catch (_: Throwable) { false }
            if (!acildi) try { startActivity(Intent(Settings.ACTION_SETTINGS)) } catch (_: Throwable) {}
        }
        val kapat = dugme(L("Tamam", "OK")) { pencere.dismiss() }
        dugmeler.addView(ayarlar, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = px(10) })
        dugmeler.addView(kapat)
        kutu.addView(dugmeler, LinearLayout.LayoutParams(-1, -2))
        pencere.setContentView(kutu)
        pencere.window?.apply {
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
            setDimAmount(0.7f)
        }
        pencere.show()
        kapat.requestFocus()
    }

    override fun onResume() { super.onResume(); h.post(yenile) }
    override fun onPause() { h.removeCallbacks(yenile); super.onPause() }

    private fun surum() = try { packageManager.getPackageInfo(packageName, 0).versionName ?: "" } catch (_: Throwable) { "" }

    private fun adbAcik() = try { Settings.Global.getInt(contentResolver, Settings.Global.ADB_ENABLED, 0) == 1 } catch (_: Throwable) { false }

    private fun servisAcik(): Boolean {
        val s = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        val ben = ComponentName(this, KumandaServisi::class.java)
        return s.split(':').any { ComponentName.unflattenFromString(it) == ben }
    }

    private fun guncelle() {
        val calisiyor = sv?.calisiyor == true
        val (yazi, renk) = when {
            !servisAcik() -> L("İzin bekleniyor", "Waiting for permission") to TURUNCU
            !calisiyor -> L("Kumanda kapalı", "Remote is off") to TURUNCU
            Tuslar.durum == "hazir" -> L("Çalışıyor · gerçek tuşlar", "Running · real buttons") to YESIL
            else -> L("Çalışıyor", "Running") to YESIL
        }
        durumYazi.text = yazi
        durumNokta.background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(renk) }

        val ip = Ag.ip()
        val adres = if (ip != null) "http://$ip:${Sunucu.PORT}" else null
        adresYazi.text = adres?.removePrefix("http://") ?: L("Ağ bağlantısı yok", "No network connection")
        if (adres != sonAdres) { sonAdres = adres; qr.setImageBitmap(adres?.let { qrCiz(it, 320) }) }
        qrKart.alpha = if (calisiyor) 1f else 0.25f
        kodHap.text = L("Erişim kodu  ${Ayarlar.kod}", "Access code  ${Ayarlar.kod}")
        kodHap.visibility = if (Ayarlar.kodIste) View.VISIBLE else View.GONE
        val son = Sunucu.sonKullanim
        sonYazi.text = if (son == 0L) L("Henüz telefondan kullanılmadı", "Not used from a phone yet")
            else sonKullanimYazi(System.currentTimeMillis() - son)
        satirlar.forEach { it.yenidenYaz() }
    }

    private fun sonKullanimYazi(ms: Long): String {
        val dk = ms / 60_000
        return when {
            dk < 1 -> L("Az önce kullanıldı", "Used just now")
            dk < 60 -> L("$dk dakika önce kullanıldı", "Used $dk min ago")
            dk < 1440 -> L("${dk / 60} saat önce kullanıldı", "Used ${dk / 60} h ago")
            else -> L("${dk / 1440} gün önce kullanıldı", "Used ${dk / 1440} d ago")
        }
    }

    private fun qrCiz(s: String, boy: Int): Bitmap {
        val m = QRCodeWriter().encode(s, BarcodeFormat.QR_CODE, boy, boy, mapOf(EncodeHintType.MARGIN to 0))
        val p = IntArray(boy * boy)
        for (y in 0 until boy) for (x in 0 until boy) p[y * boy + x] = if (m[x, y]) Color.BLACK else Color.WHITE
        return Bitmap.createBitmap(p, boy, boy, Bitmap.Config.RGB_565)
    }
}
