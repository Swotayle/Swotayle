# Release readiness

## Evidence and artifact identity

- The owner confirmed reconnecting after two hours of idle sharing. Independent continuous logging for that run is unavailable.
- A 30-minute active session and stable 60 FPS presentation are unverified. Earlier isolated tests verified certificate rejection, device revocation and emergency stop.
- APK SHA-256 is 674D3B8FEA48F6C11FCF852015E9DE5BE22E2A29412CD4550C016B0D305F8B2F. APK v2/v3 verification passed. Signing certificate SHA-256 is 26F2D802BD8875878640E578BE413BC47D6F1C26D8585FEC66B7DD718A28C6ED.
- EXE SHA-256 is B854B23F02A7255151786F945F0E932655ACC72940103F1F92AE8B490B64D4B1. Authenticode status is NotSigned. Microsoft Defender reported no threats in a custom scan of this exact file.
- Selected Windows user path, private-key and token patterns matched neither these binaries nor the unpacked APK entries. This is a targeted static check, not a malware verdict. Keep Play Protect enabled. A request to scan an unfamiliar APK is distinct from a harmful-app verdict. A prior user-reported scan passed on an earlier build, with no verdict captured for this hash. See [Play Protect help](https://support.google.com/googleplay/answer/2812853/).

## Decisions before publication

- The copyright holder approved Apache-2.0 for original Swotayle source files. noVNC MPL-2.0 files, including modifications, retain their notices and corresponding source disclosure obligations. pako MIT and Windows DLL notices remain with their components. [MPL 2.0 FAQ](https://www.mozilla.org/en-US/MPL/2.0/FAQ/)
- FFmpeg is downloaded separately from Gyan with version, archive size and both SHA-256 digests pinned. The 9.1 essentials build is GPLv3. The source draft and proposed release assets omit FFmpeg. If distributing that executable, provide applicable notices, license and corresponding source for that exact build under GPL conditions. Review the distribution arrangement before release. [Gyan builds](https://www.gyan.dev/ffmpeg/builds/) · [FFmpeg legal guidance](https://ffmpeg.org/legal.html)
- The SBOM includes the shipped DLLs and vendored browser code, platform requirements, and optional FFmpeg with its internal component versions. Exact versions of all static dependencies inside the optional upstream FFmpeg executable have not been verified. A clean independent GitHub build and full transitive scan are pending.
- Public source publication and executable releases require separate approval. Windows publisher signing and final binary checks remain open. Keep the beta private until the outstanding decisions are made.

The artifact checks above apply to the current bilingual build. Final physical Samsung tests remain open.
