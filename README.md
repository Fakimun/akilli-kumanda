# Akıllı Kumanda

**[Türkçe](#türkçe) · [English](#english)**

## Türkçe

Android TV kutunuzu telefonunuzdan yönetin. Telefona uygulama kurulmaz: TV'deki kodu okutun, kumanda tarayıcıda açılsın. iPhone ve Android'de çalışır.

![Telefondaki kumanda: Tuşlar, Kaydır, Fare ve Uygulamalar](ekran-goruntuleri/telefon-kumanda.png)

| TV: ayarlar | TV: ADB açıklaması |
|---|---|
| ![TV ayarlar ekranı](ekran-goruntuleri/tv-ayarlar.png) | ![ADB açıklaması](ekran-goruntuleri/tv-adb.png) |

### Neler yapar?

- **Üç kullanım biçimi:** yön tuşları, parmakla kaydırma ve ekranda imleç gösteren fare.
- **Uygulama açma:** TV'deki uygulamaları telefonda listeler, arar, sık kullandıklarınızı sabitler.
- **Ses, oynat/duraklat, ileri/geri sar, Geri, Ana ekran, Menü.**
- **TV'ye yazma:** TV'de seçili arama kutusuna telefonun klavyesiyle yazarsınız.
- **Kutu açılınca kendiliğinden başlar** (isterseniz kapatılır).
- **Erişim kodu:** isterseniz yeni bağlanan telefonlardan 4 haneli kod istenir.
- **Türkçe ve İngilizce:** TV'de cihazın, telefonda telefonun diline göre kendiliğinden seçilir.
- Küçüktür (yaklaşık 200 KB), reklam ve hesap yoktur.

### Kurulum

1. [Sürümler](../../releases/latest) sayfasından APK dosyasını indirip TV'ye kurun (bilinmeyen kaynaklara izin vermeniz gerekebilir).
2. Uygulamayı açın, **"Erişilebilirlik iznini açın"** satırına basıp listeden Akıllı Kumanda'yı açın. Uygulama TV'yi bu izinle yönetir.
3. Telefonun kamerasıyla ekrandaki kodu okutun. Telefon ve TV aynı Wi-Fi'de olmalı.
4. iPhone'da Safari → Paylaş → **Ana Ekrana Ekle** derseniz kumanda bir uygulama gibi açılır.

TV'nizde erişilebilirlik menüsü yoksa izni bilgisayardan ADB ile verebilirsiniz (bu komut, açık olan başka erişilebilirlik servislerinin yerine geçer):

```bash
adb shell settings put secure enabled_accessibility_services tr.akillikumanda/tr.akillikumanda.KumandaServisi
adb shell settings put secure accessibility_enabled 1
```

Gereken: Android 7.0 veya üstü TV kutusu ya da çubuğu.

### ADB açık mı, kapalı mı?

| | ADB (ağ hata ayıklaması, port 5555) açık | ADB kapalı |
|---|---|---|
| Yön tuşları | Her uygulamada gerçek kumanda gibi | Menülerde çalışır; YouTube gibi ekranlarda Fare'yi kullanın |
| Ses, Geri, Ana ekran, uygulama açma | Çalışır | Çalışır |
| Güvenlik | Aynı ağdaki biri kutuya bağlanabilir | Daha güvenli |

ADB açıksa uygulama kutunun içinden kendi ADB'sine bağlanır. Cihazınız ilk seferde TV'de onay sorabilir; "her zaman izin ver"i seçin.

### Güvenlik

- Yalnızca güvendiğiniz ev ağında kullanın. Telefon ile TV arasındaki bağlantı şifreli değildir.
- Erişim kodu başlangıçta **kapalıdır**: aynı Wi-Fi'daki herkes kumandayı açabilir. Ayarlar → Güvenlik'ten açabilirsiniz.
- ADB'yi açık bırakmak, aynı ağdaki başka cihazların da kutuya bağlanmayı denemesine izin verir. Bazı kutular bunun için onay bile sormaz.
- Uygulama internete veri göndermez; sunucusu TV'nin içinde çalışır (port 8770).

### Bilinen sınırlar

- Mi TV Stick (Android 9) ve Hiremco Matador Pro (Android 11) üzerinde denendi. TV'ye yazma özelliği gerçek cihazda henüz denenmedi.

### Derleme

Android SDK 35 ve JDK 17 gerekir:

```bash
cd kaynak
bash derle.sh
```

`kaynak/keystore.properties` yoksa APK hata ayıklama anahtarıyla imzalanır.

## English

Control your Android TV box from your phone. Nothing to install on the phone: scan the code on the TV and the remote opens in your browser. Works on iPhone and Android.

![Phone remote: buttons, swipe, mouse and apps](ekran-goruntuleri/phone-remote.png)

### Features

- **Three modes:** direction buttons, swipe pad, and a mouse with an on-screen cursor.
- **App launcher:** lists and searches the TV's apps on your phone; pin the ones you use most.
- **Volume, play/pause, rewind/fast-forward, Back, Home, Menu.**
- **Type on the TV** with your phone keyboard, into the selected search box.
- **Starts with the TV** (can be turned off) and has an optional 4-digit access code.
- **English and Turkish:** Turkish on devices set to Turkish, English everywhere else. The TV and the phone choose separately.
- Small (about 200 KB), no ads, no account.

### Install

1. Download the APK from [Releases](../../releases/latest) and install it on the TV.
2. Open the app, select **"Allow accessibility access"** and turn on Akıllı Kumanda. The app controls the TV through this permission. If your TV has no accessibility menu, use the two ADB commands [above](#kurulum); they replace any other enabled accessibility service.
3. Scan the code on the TV with your phone camera. Both must be on the same Wi-Fi.
4. On iPhone, Safari → Share → **Add to Home Screen** makes it open like an app.

Requires Android 7.0+.

### ADB on or off?

With ADB network debugging on (port 5555), the app connects to the box's own ADB and sends real key presses, so the direction buttons work in every app. With ADB off, they work in regular menus only; use the mouse in apps such as YouTube. Volume, Back, Home and launching apps work either way.

### Security

- Use it only on a home network you trust. Traffic between the phone and the TV is not encrypted.
- The access code is **off by default**: anyone on the same Wi-Fi can open the remote. Turn it on under Settings → Security.
- Leaving ADB on lets other devices on your network try to connect to the box. Some boxes do not even ask for approval.
- The app sends no data to the internet; its server runs on the TV (port 8770).

### Known limits

- Tested on Mi TV Stick (Android 9) and Hiremco Matador Pro (Android 11). Typing on the TV has not been tested on a real device yet.

### Build

Requires Android SDK 35 and JDK 17: `cd kaynak && bash derle.sh`. Without `kaynak/keystore.properties` the APK is signed with the debug key.

## Lisans / License

[GPL-3.0](LICENSE). QR kodu / QR code: [ZXing](https://github.com/zxing/zxing) (Apache-2.0).
