# Chester Detox

Android için **Rust çekirdekli** günlük ekran süresi ve zorunlu mod uygulaması.

Belirlediğin günlük toplam ekran süresi dolduğunda Instagram, TikTok, YouTube ve oyunlar kapatılır; yalnızca **Telefon (Arama), Mesajlar, Haritalar, Kamera, 112 Acil** ve izin verdiğin zorunlu uygulamalar açık kalır.

## İndirme

En güncel kurulum dosyası (`.apk`) için [Releases](https://github.com/Zeki-wq/Chester_Detox/releases) sayfasından **`chester-detox-v1.0.0.apk`** dosyasını indirip doğrudan Android telefonuna kurabilirsin.

Kurulum sonrası uygulama içindeki **Rapor → Güncelleme** bölümünden yeni sürümleri tek dokunuşla indirip güncelleyebilirsin.

## Özellikler

- **Toplam günlük ekran süresi limiti:** Gece yarısından itibaren saniye bazlı `UsageEvents` takibi.
- **Zorunlu mod ekranı:** Süre dolduğunda yalnızca izinli uygulamaları gösteren sade siyah OLED ekran.
- **Hızlı odak:** Günlük kotadan bağımsız `30 dk`, `1 saat`, `2 saat` süreli kilit.
- **Katı koruma:**
  - Süre dolmuşken limit artırma, korumayı kapatma veya yeni uygulama eklemeyi engeller.
  - Ayarlar / Durmaya Zorla / Kaldır ekranlarına erişimi engeller.
  - Cihaz Yöneticisi ile kaldırma koruması.
  - Monotonik saat (`elapsedRealtime`) ile telefon saatini geri alma hilesi tespiti.
  - İsteğe bağlı 4 haneli acil durum PIN'i ve özelleştirilebilir gece kilidi.
- **Uygulama içi otomatik güncelleme:** GitHub Releases üzerinden yeni sürüm kontrolü, indirme ve `FileProvider` ile doğrudan kurulum.
- **Düşük pil tüketimi:** `AccessibilityService` olay tabanlı çalışır (arka planda sürekli döngü yok); karar motoru native **Rust ARM64 (`libchester_detox_core.so`)** olarak derlenir.

## Proje Yapısı

- `rust-core/` — Native Android JNI karar, kilit, saat hilesi ve sürüm karşılaştırma motoru (Rust)
- `android-app/` — Kotlin + Jetpack Compose arayüzü, `UsageStatsManager`, `AccessibilityService`, `DeviceAdminReceiver` ve `AppUpdater`
- `build-rust-android.ps1` — `libchester_detox_core.so` çapraz derleme scripti
