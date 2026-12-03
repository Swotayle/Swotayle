# Privacy

Swotayle uses Android Keystore for the phone identity and Windows DPAPI for the Windows identity. The Android app stores saved PC addresses and certificate pins in local application preferences. The Windows app stores authorized device pins and a protected identity in the current Windows user profile.

Local session logs contain timestamps and fixed event categories. They are bounded and do not intentionally record screen contents, keyboard contents, pairing codes, or private keys. The Tailscale service may process network metadata under its own policies. Swotayle does not intentionally add telemetry.

Removing the Android app can remove its local pairing state and Keystore identity. Revoke a lost phone from the Windows panel.
