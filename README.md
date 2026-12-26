# Zaman Note (Android)

ZamanNot, **çevrimdışı öncelikli WhatsApp toplantı/etkinlik takibi (normal, sessiz ve arşivli sohbetler)**, **uygulama içi gerçek alarm ve takvim**, ve **Notion görev + bitiş tarihi hatırlatıcıları** için geliştirilmiş yerli bir Android uygulamasıdır (Kotlin + Jetpack Compose + Material 3).

## İndir: Zaman Note 3.0.0

**[ZamanNote-v3.0.0.apk indir](https://raw.githubusercontent.com/keremberk8/ZamanNot/main/indir/ZamanNote-v3.0.0.apk)** (imzalı, 2.1 MB; gerçek telefonda henüz denenmedi)

- **2.x yüklüyse önce kaldır:** imza anahtarı değişti. Kaldırınca uygulamadaki kayıtlar ve ayarlar silinir.
- **Sessiz ve arşivli sohbetler** bildirim üretmediği için `whatsapp-bridge/README.md` içindeki köprü gerekir. Köprü resmi olmayan bir WhatsApp istemcisi kullanır; numaranın kısıtlanma riski vardır.
- SHA-256: `eb5874a165983a72d41863df953feeece935422fa034542a78613cdb6312fa0d`

## v3.0.0: Uygulamanın asıl işi

- **Notion toplantıları:** adında, etiketinde veya veritabanında "toplantı/görüşme/sunum/randevu" geçen ve tarihi olan göreve alarm kendiliğinden kurulur; tarih değişirse taşınır, görev kapanırsa kalkar.
- **Notion listeleri:** "Bana Atanan" ve "Olduğum Yerler" ayrı. Mevcut bir görev sonradan sana atanırsa yine bildirilir.

Uygulamanın yeni adı **Zaman Note**; paket kimliği aynı kaldı. Ana ekran sade bir ajanda görünümünde: solda saat, ortada plan, sağda alarm.

**WhatsApp'ta planı yakala → göster → zamanında hatırlat.**

- **Alarm kendiliğinden kurulur.** Kesinleşen her plan için (varsayılan 15 dk önce). Saat değişirse alarm taşınır, iptal olursa kalkar. Bildirimden **Alarmı Kaldır** veya **Plan Değil** denebilir; ayarlardan tamamen kapatılabilir.
- **Bir sohbette birden çok plan.** Pazartesi sınav ve çarşamba toplantı ayrı tutulur; mesaj ilgili plana uygulanır.
- **"Toplantı" demeden de anlar.** Gün/saat belli ortak planlar (maç, yemek, yolculuk, "yarın 8'de bizde"). Emin değilse **Kesin mi?** diye sorar.
- **Göreli zamanı anlar:** "2 ay sonra 22'sinde", "3 güne", "yarım saat sonra", "ay sonunda", "toplantı 1 saat ertelendi". "2 ay sonra 22'de" ayın 22'si sayılır; saat için "saat 22'de" yaz.
- **Saati belli olmayan gün** ("pazartesi sınav var", "ödev cumaya kadar") kaydedilir; akşam 20:00'de önceden hatırlatır.
- Güncellemede mevcut kayıtlar korunur (veritabanı 3→4 geçişi).

## v2.1.0 Yenilikleri

- **Arşivli ve Sessiz WhatsApp Sohbetleri:**
  - **Sunucusuz Dışa Aktarım / Paylaşım:** WhatsApp'tan herhangi bir sohbeti **Paylaş / Sohbeti Dışa Aktar → ZamanNot** ile gönderdiğinde `.txt`, `.zip` veya kopyalanan metin içindeki son 48 saate ait mesajlar taranır ve kesinleşen/tartışılan toplantılar listelenir.
  - **Opsiyonel Salt-Okunur Bağlı Cihaz Köprüsü (`whatsapp-bridge/`):** Termux veya Docker üzerinde çalışan hafif Node.js/Baileys köprüsü sayesinde **arşivli ve sessiz** tüm grup/kişi sohbetleri gerçek zamanlı izlenir. Köprü yalnızca okuma yapar (mesaj göndermez veya değiştirmez); Ayarlar → *WhatsApp Takibi → Arşivli & Sessiz Sohbetler* altından 8 haneli kodla eşleştirilir. Kurulum rehberi: [whatsapp-bridge/README.md](whatsapp-bridge/README.md).
- **Toplantı Linki Algılama ve Tek Tuşla Katıl:** Zoom, Google Meet, Microsoft Teams, Discord, Jitsi Meet, Webex ve Whereby linkleri mesaj penceresinden otomatik çıkarılır; toplantı kartında, Takvim'de, bildirimde ve kilit ekranı alarmında **"Katıl"** butonu görünür.
- **Ana Ekran Widget'ı:** Sıradaki toplantıyı (geri sayımla) ve yaklaşan Notion görev bitişini ana ekrandan tek bakışta takip edebilir, yenile butonuyla güncelleyebilirsin.
- **Sabah Özeti Bildirimi:** Varsayılan olarak `08:30` (ayarlardan `07:30`, `08:00`, `08:30`, `09:00`) saatinde bugünkü toplantıları, kişisel etkinlikleri ve Notion bitişlerini tek bildirimde özetler.
- **Tekrarlayan Alarmlar & Haftalık Takvim Etkinlikleri:** `Tek sefer`, `Hafta içi`, `Her gün` veya özel günler (`Pzt–Paz`) seçerek tekrarlayan alarm ve takvim etkinliği ekleyebilirsin; haftalık etkinlikler aylık takvim ızgarasında otomatik gösterilir.
- **Veri Koruma (Room Migration 2→3):** v2.0.0'dan yükseltmede mevcut toplantı notları, alarmlar ve takvim kayıtları korunur.

## Temel Özellikler

1. **Çevrimdışı Öncelikli WhatsApp Toplantı Takibi (Grup + Kişi)**
   - **API anahtarı gerekmeden** cihaz içi gelişmiş Türkçe analiz motoru (`OfflineTurkishMeetingAnalyzer`) ile tam çevrimdışı çalışır.
   - `NotificationListenerService` ile hem `com.whatsapp` hem `com.whatsapp.w4b` bildirimlerini gerçek zamanlı izler; kendi yanıtlarını (`"Ben"`) da dahil eder.
   - **Esnek Takip Modu:** Varsayılan olarak tüm WhatsApp **grup ve kişi** sohbetlerini takip eder (istemediğin sohbeti tek dokunuşla sessize alabilirsin) veya *Sadece Seçtiğim Grup/Kişiler* moduna geçebilirsin.
   - **40+ Özelleştirilebilir Anahtar Kelime:** `toplantı`, `buluşma`, `görüşme`, `sunum`, `ders`, `sınav`, `vize`, `final`, `ödev`, `teslim`, `mülakat`, `staj`, `randevu`, `halı saha`, `zoom`, `meet`, `discord`, `teams`, `sprint`, `hackathon` ve kendi ekleyeceğin kelimelerle Türkçe ek toleranslı çalışır.
   - **İki Aşamalı Algılama:** Tartışılan saatleri amber kartta gösterir (alarm önermez); saat kesinleştiğinde kaynak WhatsApp mesaj alıntısıyla yeşil kartta kaydeder ve alarmı kendiliğinden kurar.
   - **Opsiyonel Gemini AI:** İsteğe bağlı olarak Ayarlar > *Gelişmiş* altından Gemini API anahtarı girildiğinde `gemini-helium` / `gemini-3.5-flash-lite` ile bulut destekli analiz devreye girer (`v1` → `v1beta` otomatik yedekli); anahtar yoksa veya internet kesilirse çevrimdışı motor kesintisiz devam eder.

2. **Bağımsız Uygulama İçi Alarm Sistemi**
   - Harici bir Saat uygulamasına ihtiyaç duymaz; `AlarmManager.setAlarmClock()`, `AlarmRingingService` ve `AlarmRingingActivity` ile doğrudan ZamanNot içinden kilit ekranında çalar.
   - Zil sesi (`USAGE_ALARM`), titreşim, **Alarmı Kapat**, **10 dk Ertele** ve varsa **Toplantıya Katıl / Notion'da Aç** kontrollerine sahiptir; cihaz yeniden başlatıldığında aktif ve tekrarlayan alarmlar otomatik olarak yeniden kurulur.
   - `Bugün` sekmesindeki **Alarmlarım** bölümünden tek seferlik veya haftalık tekrarlayan alarm ekleyebilir, açıp kapatabilir veya silebilirsin.

3. **Bağımsız Uygulama İçi Takvim (`Takvim` Sekmesi)**
   - Harici takvim uygulaması gerektirmez; Pazartesi başlangıçlı Türkçe aylık takvim ızgarasında renkli göstergelerle **WhatsApp toplantılarını**, **Notion bitiş tarihlerini** ve **kişisel etkinlik/alarmları** (haftalık tekrarlayanlar dahil) tek yerde toplar.
   - Seçili günün kronolojik ajandasında Notion görevlerinin **`"şu zaman bitiyor"`** geri sayımları görünür; `+ Ekle` butonuyla tek dokunuşla kişisel etkinlik ve bağlı alarm eklenebilir.

4. **Notion Görev Kutusu, Öncelikli Bildirim ve Bitiş Hatırlatıcıları (Salt Okunur)**
   - Çalışma alanındaki paylaşılmış tüm veritabanı ve sayfaları tarar; ilk taramada mevcut görevleri sessizce kaydeder.
   - Genel Notion bildirimleri ile öncelikli eşleşmeleri (`Sana atandı`, `Senden bahsedildi`, `İlgi alanı`) açıkça ayırır.
   - **Yaklaşan Bitiş Hatırlatıcıları:** Ayarladığın süre (`30 dk` / `2 saat` / `1 gün` önce) içinde bitişi yaklaşan tamamlanmamış görevler için bildirim atar; `Bugün` sekmesinde 24 saat içinde biten Notion görevleri ve geri sayımları gösterilir.
   - Yerel **Tamamlandı** işaretleme, filtreler (`Tümü`, `Bana Atanan`, `Yaklaşanlar`, `Tamamlanan`), tek dokunuşla alarm ve **Bağlantıyı Test Et & Kullanıcıları Getir** tanı raporu içerir.

## 4 Sekmeli Sade Arayüz

- **Bugün:** Sıradaki plan özeti, 24 saat içinde biten Notion görevleri, tartışılan/kesinleşen WhatsApp toplantıları (link varsa **Katıl** butonuyla) ve **Alarmlarım** yönetimi.
- **Takvim:** Türkçe aylık takvim, günlük ajanda, Notion geri sayımları, toplantıya katılma ve `+ Ekle` ile tek seferlik/tekrarlayan etkinlik & alarm ekleme.
- **Notion:** Filtrelenebilir görev kutusu, öncelik rozetleri, geri sayımlar, yerel tamamlama kutucuğu ve alarm kurma.
- **Ayarlar:** WhatsApp takip modu + grup/kişi listesi + anahtar kelimeler + sessiz/arşivli sohbet köprüsü, Notion bağlantısı ve test aracı, Android izinleri + **Sabah Özeti Bildirimi** ve varsayılan olarak kapalı **Opsiyonel Gemini AI** bölümü.

## Telefonda Kurulum Adımları (Engel Çıkarsa)

1. **Bilinmeyen Kaynaklar:** İnen `ZamanNote-v3.0.0.apk` dosyasına dokun → uyarı çıkarsa **Ayarlar → Bu kaynaktan izin ver** seçeneğini aç.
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
cd whatsapp-bridge && npm test
```

> Not: Release imzalama için proje kök dizininde `keystore.properties` (git dışı) dosyası beklenir; `storeFile`, `storePassword`, `keyAlias`, `keyPassword` alanlarını içerir.
