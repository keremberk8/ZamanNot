# ZamanNot (Android)

ZamanNot, **Notion görev bildirimleri** ve **seçili WhatsApp gruplarından anlık toplantı/etkinlik saati takibi** için geliştirilmiş yerli bir Android uygulamasıdır (Kotlin + Jetpack Compose + Material 3).

## İmzalı Release APK İndirme

- **Direkt İndirme:** [ZamanNot-v1.0.0.apk](https://raw.githubusercontent.com/keremberk8/ZamanNot/apk-releases/ZamanNot-v1.0.0.apk)
- **Sürüm Sayfası:** [GitHub Release v1.0.0](https://github.com/keremberk8/ZamanNot/releases/tag/v1.0.0)

## Temel Özellikler

1. **WhatsApp Grup Toplantı Takibi (Sadece Seçtiğin Gruplar)**
   - `NotificationListenerService` ile `com.whatsapp` ve `com.whatsapp.w4b` bildirimlerini gerçek zamanlı izler.
   - Bir grubu takibe aldığın andan (`enabledAtMillis`) **önceki eski mesajları**, özet bildirimleri (`"3 yeni mesaj"`), tekrar eden bildirimleri ve geçmişte kalmış toplantıları (`"dünkü toplantı"`) kesinlikle yoksayar.
   - **İki Aşamalı Takip:**
     - **Şu saatler tartışılıyor (Sarı Kart):** Saat henüz soruluyor/tartışılıyorsa aday saatleri gösterir ama alarm önermez ve kesinleşmiş notlara yazmaz.
     - **Bu saat kesinleşti / kararlaştırıldı (Yeşil Kart):** Saat netleştiğinde uygulama içine otomatik not eder, **saati bildiren gerçek mesajı** (grup, gönderen, saat ve tam alıntı) gösterir ve sana **bildirim + tek tuşla alarm kurma** seçeneği sunar. Onayın olmadan sessizce alarm kurmaz.

2. **Hibrit Türkçe Analiz Motoru (Online Gemini AI + Offline Kural Motoru)**
   - İnternet varsa ve Ayarlar'da Gemini API anahtarı giriliyse modern **Gemini Interactions API** (`gemini-helium` / `gemini-3.5-flash-lite`) ile çok mesajlı konuşmaları analiz eder.
   - İnternet yoksa, API anahtarı girilmemişse veya hata/zaman aşımı olursa otomatik olarak cihaz içi **`OfflineTurkishMeetingAnalyzer`** Türkçe motoruna geçer.

3. **Tek Tuşla Gerçek Android Alarmı**
   - 24 saat içindeki toplantılar için Android Saat uygulamasına gerçek alarm kurar (`AlarmClock.ACTION_SET_ALARM`).
   - 24 saatten ileri tarihli toplantılar için `AlarmManager.setAlarmClock()` ile tam tarih ve saatte çalan alarm kurar.
   - Bildirim üzerinden `"Alarm Kur"` veya `"15 dk Önce Kur"` aksiyonlarıyla uygulamayı açmadan bile kurulum yapılabilir.

4. **Tüm Notion Çalışma Alanında Görev Bildirimi**
   - Notion API (`2022-06-28`) ile entegrasyona paylaşılmış tüm veritabanı ve sayfaları tarar.
   - İlk taramada mevcut görevleri sessizce kaydeder (bildirim seli oluşturmaz). Sonraki yeni görevlerde:
     - Sana atanmışsa (`Sana atandı`),
     - Görevde senden bahsediliyorsa,
     - İlgi alanı kelimelerinle (`bilgisayarcılar`, `bilgisayar`, `yazılım` vb. — Türkçe ek toleranslı) veya opsiyonel Gemini AI anlamsal analiziyle eşleşiyorsa anında bildirim atar.

5. **Dahili Canlı Test / Simülatör**
   - `Gruplar` sekmesindeki simülatör ile gerçek WhatsApp mesajı beklemeden tartışma → kesinleşme, eski toplantı reddi, saat değişikliği ve iptal senaryolarını hemen deneyebilirsin.

## Telefonda Kurulum Adımları (Engel Çıkarsa)

1. **Bilinmeyen Kaynaklar:** İnen `ZamanNot-v1.0.0.apk` dosyasına dokun → uyarı çıkarsa **Ayarlar → Bu kaynaktan izin ver** seçeneğini aç.
2. **Google Play Protect uyarısı çıkarsa:** "Tamam"a basma; **`Diğer ayrıntılar` → `Yine de yükle`** seçeneğine dokun.
3. **Samsung (One UI 6+) ise:** `Ayarlar → Güvenlik ve Gizlilik → Otomatik Engelleyici` açıksa geçici olarak kapat, APK'yı kurduktan sonra tekrar açabilirsin.
4. **Bildirim Erişimi kilitli (gri) görünürse (Android 13/14/15 Kısıtlanmış Ayarlar):** `Ayarlar → Uygulamalar → ZamanNot → sağ üst 3 nokta (⋮) → Kısıtlanmış ayarlara izin ver` (Xiaomi/HyperOS'ta uygulama bilgi ekranının alt kısmında yer alır). Ardından uygulama içindeki **Ayarlar** sekmesinden *WhatsApp Bildirim Erişimi*, *Bildirim Gönderme* ve *Tam Zamanlı Alarm* izinlerini aç.

## Derleme ve Test

```bash
gradle testDebugUnitTest
gradle assembleRelease
```

> Not: Release imzalama için proje kök dizininde `keystore.properties` (git dışı) dosyası beklenir; `storeFile`, `storePassword`, `keyAlias`, `keyPassword` alanlarını içerir.
