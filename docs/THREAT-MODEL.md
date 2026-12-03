# Tehdit modeli

## Varlıklar

- Android Keystore cihaz özel anahtarı ve eşleşme sertifikası.
- Windows DPAPI ile korunan bilgisayar kimliği.
- Windows üzerindeki cihaz yetki listesi.
- Canlı masaüstü görüntüsü ve fare/klavye girdileri.
- H.264 ve RFB oturumlarının kullanılabilirliği.

## Sınırlar ve güven ilişkileri

Telefonun Tailscale ağına girebilmesi Swotayle yetkisi sağlamaz. Kontrol ve video kanalları karşılıklı TLS ve eşleşmiş cihaz izi gerektirir. İlk eşleştirme Windows sahibinin onayını gerektirir. Android'in bilgisayar sertifikasını kısa kod üzerinden doğrulaması, kodun güvenilir Windows ekranında elle karşılaştırılmasına bağlıdır. Windows aynı kullanıcı hesabı altında çalışan zararlı bir süreç DPAPI ile açılan kimliğe erişebilir.

## Saldırgan yetenekleri

- Tailnet içine yetkisiz cihaz eklemek veya yetkili bir Android cihazı çalmak.
- Bağlantı soketini kesmek, geciktirmek veya çok sayıda bağlantı denemek.
- TLS sonrası RFB/H.264 akışına hatalı veri göndermek.
- Kaynak ve ikili dosyaları yeniden paketleyerek taklit güncelleme dağıtmak.
- Android veya Windows kullanıcı hesabına erişmek.

## Mevcut kontroller

Karşılıklı TLS, sertifika izi eşlemesi, Windows'ta manuel ilk onay, izin iptali, bağlantı deneme sınırları, 10 saniye TLS el sıkışma süresi, küçük yerel log, Android yedekleme ve açık metin trafiğin kapatılması, Tailscale arayüzüne bağlama, Acil Kes ve güvenli ağ geri dönüşü.

## Açık tehditler

İmzalı Windows dağıtım ve güncelleme kanalı yoktur. Aynı Windows kullanıcı hesabındaki zararlı süreç sınır dışında değildir. Ağ ayrıştırıcıları kapsamlı fuzz edilmedi. Mobil OS arka planı ve pil yönetimi ile Tailscale/WARP birlikte çalışma fiziki cihazda doğrulanmadı. Anahtar iptali Windows yeniden başlatmasıyla değil yeni Host nesnesiyle test edildi. Eşleştirme kısa kodu 96 bitlik PC özetinden oluşur. Sosyal mühendislik veya Windows sahibinin yanlış onayı teknik olarak engellenmez.
