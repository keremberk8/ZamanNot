## Zaman Note 3.0.0

> Gerçek telefonda henüz denenmedi.

### Yenilikler
- WhatsApp'ta kesinleşen planların alarmı kendiliğinden kurulur; saat değişirse taşınır, iptal olursa kalkar.
- Bir sohbette birden çok plan; "toplantı" demeyen ortak planlar da yakalanır.
- Notion: toplantı görevlerine alarm, "Bana Atanan" ve "Olduğum Yerler" ayrı listeler.
- Sade yeni tasarım ve yeni ad.
- "2 ay sonra 22'sinde", "3 güne", "yarım saat sonra", "1 saat ertelendi" gibi göreli zaman ifadeleri doğru okunur.

### Kurulum
**2.x yüklüyse önce kaldırman gerekir** (imza anahtarı değişti). Kaldırınca uygulamadaki kayıtlar, ayarlar ve Notion bağlantısı silinir.
`ZamanNote-v3.0.0.apk` dosyasını indirip aç, uygulamada bildirim erişimini ver.

### Sessiz ve arşivli sohbetler
WhatsApp bu sohbetler için bildirim üretmediğinden telefonun bildirimlerinden okunamaz. Aşağıdaki salt-okunur köprü gerekir (Termux, F-Droid):

```bash
pkg update && pkg install nodejs git -y
git clone --depth 1 https://github.com/keremberk8/ZamanNot.git
cd ZamanNot/whatsapp-bridge && npm install && node server.js
```
Uygulamada Ayarlar → WhatsApp Takibi → Arşivli & Sessiz Sohbetler: URL `http://127.0.0.1:8787`, ekrandaki token, sonra 8 haneli kodla eşleştir.
Termux açık kalmalı (pil kısıtlamasını kapat).

**Risk:** Köprü, WhatsApp'ın resmi olmayan bir istemci kütüphanesini (Baileys) kullanır. WhatsApp bunu kurallarına aykırı sayıp numarayı kısıtlayabilir veya kapatabilir. Köprü mesaj göndermez, yine de risk sıfır değildir.

SHA-256: `7b2ed5b09b0d4aae5c7c5517376e831f12cb2a47f4892ac1a2fd25b19f898d8d`
