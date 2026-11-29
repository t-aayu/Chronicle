# Chronicle — Physical Device Verification Checklist

The following capabilities cannot be reliably verified on JVM unit tests or headless CI and **require physical Android device verification** at their respective phases:

- [ ] **Phase 1A/1C:** Real Android Keystore `MasterKey` generation, SQLCipher DB inspection (`adb pull` / root check confirming ciphertext), TalkBack & large font scaling (`1.3x`–`2.0x`), light/dark & Android 12+ dynamic colour.
- [ ] **Phase 2A/2B/2C:** Photo Picker & SAF fallback, `RECORD_AUDIO` during incoming phone call / screen lock / process kill, Media3 audio playback & seek, offline English/Hindi speech transcription on target RAM, foreground GPS location & denial.
- [ ] **Phase 3C/5C:** `POST_NOTIFICATIONS` permission denial, Doze mode & reboot persistence for reminders/future letters, home screen quick-capture widget sizing across launchers.
- [ ] **Phase 5A/5B:** Desktop PDF inspection (Hindi Devanagari rendering, pagination), standalone HTML offline verification.
- [ ] **Phase 6A–6D:** `BiometricPrompt` enrolment & invalidation recovery, `FLAG_SECURE` screenshot blocking, SAF `OPEN_DOCUMENT_TREE` persistence + FolderSync interoperability, **cross-device `.chronicle` restore onto a second physical device with no original Keystore**.
- [ ] **Phase 4/7:** 100,000-entry cold start (`<= 1.5s`), FTS search (`<= 300ms`), and local AI model memory/thermal profiling.
