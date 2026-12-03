# Cryptography and quantum migration assessment

Current Android control code creates an EC P-256 signing identity in Android Keystore. The code checks that a PrivateKey is returned and that its format is unavailable, but this does not establish hardware-backed TEE or StrongBox storage. Windows creates an RSA-2048 self-signed identity and protects its PFX bytes with DPAPI CurrentUser. TLS implementation and key schedule are delegated to Android JSSE and Windows Schannel.

Android enables TLS 1.3 and TLS 1.2 when supported, and restricts suites to ECDHE/RSA with AES-GCM for TLS 1.2 and AES-GCM/ChaCha20-Poly1305 for TLS 1.3. Windows uses TLS 1.3 only on supported build numbers and TLS 1.2 on older Windows versions. Locally, Windows and the isolated client negotiated TLS 1.3 with mutual authentication. A production Android-to-Windows TLS 1.3 handshake and fallback matrix were not run for SEC-04.

The Windows client authorization uses the full certificate SHA-256 pin. Android displays/checks the first 96 bits of the Windows certificate hash. First pairing therefore requires reading and comparing the code on the owner-controlled Windows display. The certificates are self-signed and validated by pin and validity period rather than public PKI. No application-layer session ticket is present. Fresh connections perform a new TLS handshake. Key rotation requires a new user-approved pairing followed by revocation of the old identity.

No post-quantum algorithm is active. Android JSSE and the targeted Windows Schannel compatibility set were not demonstrated to negotiate a NIST-standard hybrid KEM. Do not add a custom cryptographic layer. A future evaluation should test a supported hybrid TLS group in both stacks and separately assess hybrid certificate authentication, device pairing, session resumption, downgrade behavior, and two-channel consistency.

NIST FIPS 203 specifies ML-KEM, FIPS 204 specifies ML-DSA, and FIPS 205 specifies SLH-DSA. NIST published an errata notice for FIPS 203 in November 2025. Recheck the current errata and official implementation guidance before designing a migration. This assessment makes no claim of quantum resistance.
