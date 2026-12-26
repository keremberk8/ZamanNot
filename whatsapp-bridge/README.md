# ZamanNot — Salt-Okunur WhatsApp Bağlı Cihaz Köprüsü

Android'de WhatsApp'ın **arşivdeki** ve **bildirimleri susturulmuş** sohbetleri için bildirim üretmemesi nedeniyle, bu küçük köprü servisi WhatsApp'ın **Bağlı Cihazlar (Linked Devices)** protokolüyle çalışarak arşivli ve sessiz dahil **tüm grup ve birebir mesajları anlık olarak** ZamanNot'a aktarır.

- **Salt-okunurdur:** Hiçbir zaman mesaj göndermez (`sendMessage` çağrısı içermez).
- **Eski mesajları atlar:** İlk kurulumdan önceki sohbetleri aktarmaz; köprü kapalıyken gelen mesajları (en fazla 48 saat) yeniden açılınca alır.
- **8 haneli kodla eşleşir:** QR okutmaya bile gerek kalmadan telefon numaranla bağlanır.

## Seçenek 1: Doğrudan Android Telefonda (Termux ile — Bilgisayar Gerekmez)
1. **Termux** kur (F-Droid'den; Play Store sürümü eski). Komutları **tek tek** çalıştır, soru sorarsa yanıtla:
   ```bash
   pkg update
   pkg install nodejs git -y
   node -v
   cd ~
   git clone https://github.com/keremberk8/ZamanNot.git
   cd ~/ZamanNot/whatsapp-bridge
   npm install --ignore-scripts
   node server.js
   ```
   `node -v` 20 veya üstü olmalı. Depoyu telefonun ortak depolamasına (`/sdcard`) klonlama.
2. Ekranda yazan `BRIDGE_TOKEN` değerini kopyala.
3. ZamanNot **Ayarlar → WhatsApp Takibi → Arşivli & Sessiz Sohbetler** bölümüne:
   - URL: `http://127.0.0.1:8787`
   - Token: ekrandaki `BRIDGE_TOKEN`
   - Telefon numaranı ülke koduyla (`90555...`) yazıp **8 Haneli Kod Al**'a bas ve WhatsApp → *Bağlı Cihazlar → Telefon numarasıyla bağla* ekranına kodu gir!

## Seçenek 2: Bilgisayar / Docker ile
```bash
docker build -t zamannot-bridge .
docker run -d --name zamannot-bridge -p 8787:8787 \
  -e BRIDGE_TOKEN="uzun-rastgele-token" \
  -v $(pwd)/data:/data zamannot-bridge
```
Aynı Wi-Fi'daysan URL olarak bilgisayarın yerel IP'sini (`http://192.168.1.X:8787`) gir.
