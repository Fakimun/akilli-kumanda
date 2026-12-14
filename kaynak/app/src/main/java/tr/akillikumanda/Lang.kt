package tr.akillikumanda

import java.util.Locale

/**
 * Uygulama iki dillidir: cihaz dili Türkçeyse Türkçe, değilse İngilizce.
 * Yazılar kodun içinde yan yana durur: L("Açık", "On").
 */
object Lang {
    val isTr: Boolean get() = Locale.getDefault().language == "tr"
}

fun L(tr: String, en: String): String = if (Lang.isTr) tr else en
