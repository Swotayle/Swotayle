# Swotayle

[English README](README.md)

![Swotayle logosu](assets/Swotayle-Logo.png)

Swotayle, Windows masaüstünü Android üzerinden kendi Tailscale ağınızda görüntülemenizi ve kontrol etmenizi sağlar. Paylaşımı bilgisayar sahibi açar ve her yeni telefonu Windows panelinden onaylar.

## Özellikler

- NVENC ve alternatif kodlayıcılarla canlı H.264 masaüstü görüntüsü. RFB alternatif görüntü motoru.
- Dokunmatik fare, klavye, yakınlaştırma ve tam ekran. Windows’ta 20, 30, 45 ve 60 FPS hedefleri.
- Bağımsız Türkçe ve İngilizce dil ayarları, açık ve koyu tema, kayıtlı bilgisayarlar, cihaz yetkisi iptali ve Acil Kes.

## Kurulum ve bağlantı

1. Windows 10 veya üzeri ve Android 8 veya üzeri (API 26) kullanın. Android hedefi API 36. Her iki cihaza Tailscale kurun ve özel ağ kurallarınızın cihazlar arasında erişime izin verdiğini doğrulayın.
2. Windows panelinden **Paylaşımı aç** seçeneğini kullanın. H.264 için panelden doğrulanmış FFmpeg’i yükleyip paylaşımı yeniden başlatın. FFmpeg olmadan RFB kullanılabilir.
3. Beta APK dağıtıma açılırsa yayımlanan SHA-256 özetini karşılaştırın, ardından yükleyin veya yerinde güncelleyin. Telefonun güvenlik taramasını açık tutun. Mağaza dışı tarama istemi ile zararlı uygulama kararı ayrı durumlardır.
4. Windows’ta **Cihazlar** bölümünden 60 saniyelik eşleştirme izni verin. PC adresi ve kodunu Android’de girin. Windows’ta gösterilen telefon kodunu karşılaştırıp isteği onaylayın.

## Bağlantı ve güvenlik

Android, Tailscale üzerinden Windows’a karşılıklı TLS ile bağlanır. 54612 kontrol ve RFB portudur. 54613 üzerindeki isteğe bağlı H.264 akışı yetkili kontrol oturumuna bağlıdır. Modemde port yönlendirmesi gerekmez. Telefon kimliği Android Keystore, Windows kimliği DPAPI ile korunur. Acil Kes paylaşımı ve açık oturumları kapatır. [Güvenlik](SECURITY.md) ve [gizlilik](PRIVACY.md) belgelerine bakın.

## Windows paneli

| Koyu tema | Açık tema |
| --- | --- |
| ![Koyu Windows paneli](assets/windows-dark.png) | ![Açık Windows paneli](assets/windows-light.png) |

## Beta durumu ve sınırlamalar

İki saat boşta paylaşım sonrası yeniden bağlantı kullanıcı tarafından doğrulandı. Kesintisiz 30 dakika aktif oturum ve kararlı 60 FPS sunum doğrulanmadı. Performans, yakalama yöntemi, kodlayıcı, ağ ve telefona göre değişir. Windows EXE Authenticode imzası taşımaz. Bu beta taslağı henüz herkese açık değildir.

[Sürüm geçmişi](CHANGELOG.md), [yayın kontrolleri](docs/RELEASE-READINESS.md), [bağımlılık envanteri](docs/SBOM.cdx.json) ve [üçüncü taraf bildirimleri](THIRD_PARTY_NOTICES.md). Özgün Swotayle kaynak kodu [Apache License 2.0](LICENSE) ile lisanslanmıştır. Üçüncü taraf dosyalarının lisansları korunur.

Varsayılan dil Türkçe. Ayarlar’dan English seçilebilir. Android tercihi hemen uygular, Windows ise panel yeniden açıldığında uygular. İki tercih ayrı kaydedilir.
