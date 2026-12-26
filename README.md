# ZamanNot (Android)

ZamanNot, **çevrimdışı öncelikli WhatsApp toplantı/etkinlik takibi**, **uygulama içi gerçek alarm ve takvim**, ve **Notion görev + bitiş tarihi hatırlatıcıları** için geliştirilmiş yerli bir Android uygulamasıdır (Kotlin + Jetpack Compose + Material 3).

## İmzalı Release APK İndirme (v2.0.0)

- **Direkt İndirme:** [ZamanNot-v2.0.0.apk](https://raw.githubusercontent.com/keremberk8/ZamanNot/apk-releases/ZamanNot-v2.0.0.apk)
- **Sürüm Sayfası:** [GitHub Release v2.0.0](https://github.com/keremberk8/ZamanNot/releases/tag/v2.0.0)

## v2.0.0 Öne Çıkan Özellikler

1. **Çevrimdışı Öncelikli WhatsApp Toplantı Takibi (Grup + Kişi)**
   - **API anahtarı gerekmeden** cihaz içi gelişmiş Türkçe analiz motoru (`OfflineTurkishMeetingAnalyzer`) ile tam çevrimdışı çalışır.
   - `NotificationListenerService` ile hem `com.whatsapp` hem `com.whatsapp.w4b` bildirimlerini gerçek zamanlı izler; kendi yanıtlarını (`"Ben"`) da dahil eder.
   - **Esnek Takip Modu:** Varsayılan olarak tüm WhatsApp **grup ve kişi** sohbetlerini takip eder (istemediğin sohbeti tek dokunuşla sessize alabilirsin) veya *Sadece Seçtiğim Grup/Kişiler* moduna geçebilirsin.
   - **40+ Özelleştirilebilir Anahtar Kelime:** `toplantı`, `buluşma`, `görüşme`, `sunum`, `ders`, `sınav`, `vize`, `final`, `ödev`, `teslim`, `mülakat`, `staj`, `randevu`, `halı saha`, `zoom`, `meet`, `discord`, `teams`, `sprint`, `hackathon` ve kendi ekleyeceğin kelimelerle Türkçe ek toleranslı çalışır.
   - **İki Aşamalı Algılama:** Tartışılan saatleri amber kartta gösterir (alarm önermez); saat kesinleştiğinde kaynak WhatsApp mesaj alıntısıyla yeşil kartta kaydeder ve tek dokunuşla alarm kurmanı önerir.
   - **Opsiyonel Gemini AI:** İsteğe bağlı olarak Ayarlar > *Gelişmiş* altından Gemini API anahtarı girildiğinde `gemini-helium` / `gemini-3.5-flash-lite` ile bulut destekli analiz devreye girer (`v1` → `v1beta` otomatik yedekli); anahtar yoksa veya internet kesilirse çevrimdışı motor kesintisiz devam eder.

2. **Bağımsız Uygulama İçi Alarm Sistemi**
   - Harici bir Saat uygulamasına ihtiyaç duymaz; `AlarmManager.setAlarmClock()`, `AlarmRingingService` ve `AlarmRingingActivity` ile doğrudan ZamanNot içinden kilit ekranında çalar.
   - Zil sesi (`USAGE_ALARM`), titreşim, **Alarmı Kapat** ve **10 dk Ertele** kontrollerine sahiptir; cihaz yeniden başlatıldığında aktif alarmlar otomatik olarak yeniden kurulur.
   - `Bugün` sekmesindeki **Alarmlarım** bölümünden manuel alarm ekleyebilir, açıp kapatabilir veya silebilirsin.

3. **Bağımsız Uygulama İçi Takvim (`Takvim` Sekmesi)**
   - Harici takvim uygulaması gerektirmez; Pazartesi başlangıçlı Türkçe aylık takvim ızgarasında renkli göstergelerle **WhatsApp toplantılarını**, **Notion bitiş tarihlerini** ve **kişisel etkinlik/alarmları** tek yerde toplar.
   - Seçili günün kronolojik ajandasında Notion görevlerinin **`"şu zaman bitiyor"`** geri sayımları görünür; `+ Ekle` butonuyla tek dokunuşla kişisel etkinlik ve bağlı alarm eklenebilir.

4. **Notion Görev Kutusu, Öncelikli Bildirim ve Bitiş Hatırlatıcıları**
   - Çalışma alanındaki paylaşılmış tüm veritabanı ve sayfaları tarar; ilk taramada mevcut görevleri sessizce kaydeder.
   - Genel Notion bildirimleri ile öncelikli eşleşmeleri (`Sana atandı`, `Senden bahsedildi`, `İlgi alanı`) açıkça ayırır.
   - **Yaklaşan Bitiş Hatırlatıcıları:** Ayarladığın süre (`30 dk` / `2 saat` / `1 gün` önce) içinde bitişi yaklaşan tamamlanmamış görevler için bildirim atar; `Bugün` sekmesinde 24 saat içinde biten Notion görevleri ve geri sayımları gösterilir.
   - Yerel **Tamamlandı** işaretleme, filtreler (`Tümü`, `Bana Atanan`, `Yaklaşanlar`, `Tamamlanan`), tek dokunuşla alarm ve **Bağlantıyı Test Et & Kullanıcıları Getir** tanı raporu içerir.

## 4 Sekmeli Sade Arayüz

- **Bugün:** Sıradaki plan özeti, 24 saat içinde biten Notion görevleri, tartışılan/kesinleşen WhatsApp toplantıları ve **Alarmlarım** yönetimi.
- **Takvim:** Türkçe aylık takvim, günlük ajanda, Notion geri sayımları ve `+ Ekle` ile kişisel etkinlik/alarm ekleme.
- **Notion:** Filtrelenebilir görev kutusu, öncelik rozetleri, geri sayımlar, yerel tamamlama kutucuğu ve alarm kurma.
- **Ayarlar:** WhatsApp takip modu + grup/kişi listesi + anahtar kelimeler, Notion bağlantısı ve test aracı, Android izinleri (Kısıtlanmış Ayar rehberi ve Android 14+ Tam Ekran Alarm izni dahil) ve varsayılan olarak kapalı **Opsiyonel Gemini AI** bölümü.

## Telefonda Kurulum Adımları (Engel Çıkarsa)

1. **Bilinmeyen Kaynaklar:** İnen `ZamanNot-v2.0.0.apk` dosyasına dokun → uyarı çıkarsa **Ayarlar → Bu kaynaktan izin ver** seçeneğini aç.
2. **Google Play Protect uyarısı çıkarsa:** **`Diğer ayrıntılar` → `Yine de yükle`** seçeneğine dokun.
3. **Samsung (One UI 6+) ise:** `Ayarlar → Güvenlik ve Gizlilik → Otomatik Engelleyici` açıksa geçici olarak kapat, kurulum sonrası tekrar açabilirsin.
4. **Bildirim Erişimi kilitli (gri) görünürse (Android 13/14/15 Kısıtlanmış Ayarlar):**
   - Uygulama içindeki **1. Kısıtlı Ayarı Aç** butonuna dokun → sağ üst 3 nokta (⋮) → **Kısıtlanmış ayarlara izin ver** (Xiaomi/HyperOS'ta sayfanın en altındadır).
   - Ardından **2. Bildirim Erişimini Aç** butonundan ZamanNot'u etkinleştir.
5. **Android 14/15 Kilit Ekranı Alarmı:** Ayarlar sekmesindeki **Tam Ekran Alarm İzni**, **Bildirim Gönderme** ve **Tam Zamanlı Alarm** izinlerini aç.

## Derleme ve Test

```bash
gradle testDebugUnitTest
gradle assembleRelease
```

> Not: Release imzalama için proje kök dizininde `keystore.properties` (git dışı) dosyası beklenir; `storeFile`, `storePassword`, `keyAlias`, `keyPassword` alanlarını içerir.
