# Uyulması zorunlu kurallar

Bu depoda çalışan her yapay zekâ aracı (Antigravity, Claude vb.) ve geliştirici bu kurallara uyar.
Bir kurala uyulamıyorsa iş durdurulur ve proje sahibine sorulur. Kural atlanmaz.

## İmza anahtarı

- Sürüm APK'sı yalnızca mevcut anahtarla imzalanır. Sertifika SHA-256:
  `25a2a8d6391c3e61fdae553b52381ee0a5c32eb8436b01437dfe59bef7b14286`
- Anahtar depoda değildir. Proje kökündeki `keystore.properties` (`storeFile`, `storePassword`,
  `keyAlias`, `keyPassword`) onu gösterir. Bu dosya yoksa APK imzasız çıkar: yayınlama, anahtarı iste.
- Yeni anahtar üretme. Farklı anahtarla imzalanan APK telefondakinin üstüne kurulmaz.
- Anahtarı, parolayı ve `keystore.properties` dosyasını asla commit'leme. Depo herkese açık.

## Yayınlamadan önce

1. `app/build.gradle.kts` içinde `versionCode` artır.
2. `gradle testDebugUnitTest lintRelease assembleRelease` hatasız bitsin (Gradle 8.8, JDK 17; depoda
   `gradlew` yok). Testi silme, kapatma veya atlama.
3. `apksigner verify --print-certs <apk>` yukarıdaki parmak izini göstersin.
4. APK'yı `indir/ZamanNote-v<sürüm>.apk` olarak koy (`git add -f`, çünkü `.gitignore` `*.apk` dışlıyor).
   `README.md` ve `indir/SURUM-NOTU.md` içindeki SHA-256'yı güncelle.
5. Aynı APK'yı `apk-releases` dalına koy ve `SHA256SUMS.txt` dosyasına ekle.
6. İndirme bağlantısından inen dosyanın SHA-256'sını kontrol et.

## Tarih ve saat okuma

- Yanlış okunan bir mesaj bulunursa önce hatayı gösteren testi yaz (`RelativeTimeTest`,
  `MeetingTimeAccuracyTest`, `PlanLifecycleTest`), sonra düzelt.
- "2 ay sonra 22 de" iki ay sonraki ayın 22'sidir. Saat kastediliyorsa "saat 22'de" yazılır.
- Gün belli değilse ("ileride", "martta") plan kurma, tarih uydurma.
- Erteleme ("1 saat ertelendi") kararlaştırılan saate göre hesaplanır ve aynı mesaj için bir kez uygulanır.

## Dürüstlük

- Gerçek telefonda denenmemiş sürüm "denenmedi" diye belirtilir.
- Çalıştırılmamış test veya derleme "geçti" diye yazılmaz.
