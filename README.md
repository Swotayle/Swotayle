# Swotayle

[Read in Turkish](README.tr.md)

![Swotayle logo](assets/Swotayle-Logo.png)

Swotayle lets you view and control your Windows desktop from Android over your own Tailscale network. The Windows owner starts sharing and approves each new phone.

## Features

- Live H.264 desktop video with NVENC and fallbacks, plus RFB as an alternative.
- Touch mouse, keyboard, zoom and fullscreen. Windows offers 20, 30, 45 and 60 FPS targets.
- Independent Turkish and English language settings, light and dark themes, saved computers, device revocation and an emergency stop.

## Install and connect

1. Use Windows 10 or later and Android 8 or later (API 26). Android targets API 36. Install Tailscale on both devices and ensure they can reach each other under your tailnet policy.
2. Open the Windows panel and select **Paylaşımı aç**. For H.264, install the verified FFmpeg build from the panel and restart sharing. RFB remains available without FFmpeg.
3. If a beta APK is made available, verify the SHA-256 from the release, then install or update it. Keep phone security scanning enabled. A scan prompt for a sideloaded APK and a harmful-app verdict are different outcomes.
4. In **Cihazlar**, allow pairing for 60 seconds and reveal the PC address and code. Enter them in Swotayle on Android and approve the matching phone code on Windows.

## Connection and security

Android initiates mutually authenticated TLS sessions to the Windows agent over Tailscale. Port 54612 carries control and RFB. Port 54613 carries optional H.264 video and is tied to an authorized control session. Router port forwarding is unnecessary. The phone uses Android Keystore. Windows protects its local identity with DPAPI. Emergency stop closes sharing and active sessions. See [Security](SECURITY.md) and [Privacy](PRIVACY.md).

## Windows panel

| Dark | Light |
| --- | --- |
| ![Dark Windows panel](assets/windows-dark.png) | ![Light Windows panel](assets/windows-light.png) |

## Beta status and limitations

Two hours of idle sharing followed by reconnection were confirmed by the user. A continuous 30-minute active session and stable 60 FPS presentation remain unverified. Performance varies by capture method, encoder, network and phone. The Windows EXE has no Authenticode signature. This beta draft is not publicly available.

See the [change history](CHANGELOG.md), [release checks](docs/RELEASE-READINESS.md), [SBOM](docs/SBOM.cdx.json) and [third-party notices](THIRD_PARTY_NOTICES.md). Original Swotayle source code is licensed under the [Apache License 2.0](LICENSE). Third-party files retain their original terms.

Turkish is the default. Select English in Settings. Android applies it immediately; Windows applies it the next time the panel opens. The two preferences are independent.
