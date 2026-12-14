package tr.akillikumanda

import android.content.Context
import android.content.SharedPreferences

/** Kullanıcının TV'deki ayarlar ekranından değiştirdiği seçenekler */
object Ayarlar {
    private lateinit var p: SharedPreferences

    fun yukle(c: Context) {
        if (!::p.isInitialized) p = c.applicationContext.getSharedPreferences("ayarlar", Context.MODE_PRIVATE)
    }

    /** Kutu açılınca kumanda kendiliğinden başlasın */
    var otomatik: Boolean
        get() = p.getBoolean("otomatik", true)
        set(v) = p.edit().putBoolean("otomatik", v).apply()

    /** Açılışta sağ üstte "Akıllı Kumanda açıldı" bildirimi */
    var bildirim: Boolean
        get() = p.getBoolean("bildirim", true)
        set(v) = p.edit().putBoolean("bildirim", v).apply()

    /** ADB açıksa gerçek tuş kullan */
    var gercekTus: Boolean
        get() = p.getBoolean("gercekTus", true)
        set(v) = p.edit().putBoolean("gercekTus", v).apply()

    /** İmleç hızı: 0 yavaş, 1 normal, 2 hızlı */
    var hiz: Int
        get() = p.getInt("hiz", 1)
        set(v) = p.edit().putInt("hiz", v).apply()

    /** İmleç boyutu: 0 küçük, 1 normal, 2 büyük */
    var boyut: Int
        get() = p.getInt("boyut", 1)
        set(v) = p.edit().putInt("boyut", v).apply()

    /** İmleç kaç saniye kullanılmayınca gizlensin */
    var gizleSn: Int
        get() = p.getInt("gizleSn", 10)
        set(v) = p.edit().putInt("gizleSn", v).apply()

    /** Telefondan bağlanırken TV'deki 4 haneli kod sorulsun */
    var kodIste: Boolean
        get() = p.getBoolean("kodIste", false)
        set(v) = p.edit().putBoolean("kodIste", v).apply()

    val kod: String
        get() = p.getString("kod", null) ?: yeniKod()

    fun yeniKod(): String {
        val k = (1000 + java.security.SecureRandom().nextInt(9000)).toString()
        p.edit().putString("kod", k).apply()
        return k
    }

    val hizCarpani get() = floatArrayOf(0.6f, 1f, 1.6f)[hiz.coerceIn(0, 2)]
    val boyutCarpani get() = floatArrayOf(0.75f, 1f, 1.4f)[boyut.coerceIn(0, 2)]
}
