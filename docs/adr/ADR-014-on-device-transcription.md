# ADR-014: On-Device Voice Transcription (English & Hindi)

- **Status:** ACCEPTED (`OD-008`, `OD-009` approved; final Whisper runtime selection scheduled for Phase 2C)
- **Context:** Voice journals (F23) require offline transcription of pre-recorded audio in English and Hindi on API 29+.
- **Decision:** Adopt downloadable multilingual Whisper (`whisper.cpp` / ONNX) in Phase 2C with explicit user consent, keeping Android `SpeechRecognizer` only as an optional live-dictation complement on API 33+.
- **Alternatives Considered:** Android `SpeechRecognizer` alone (lacks reliable file transcription on API 29–32 and mixed Hinglish).
- **Rationale:** Works offline across API 29+ on pre-recorded audio files for both English and Hindi.
- **Consequences:** Optional 150–500 MiB model download; capability-gated by device RAM.
- **Risks:** Inference latency on low-end CPUs; mitigated by cancellation and background WorkManager execution.
- **Dependencies:** `TRANSCRIPTION.md`.
- **Owner Approval:** Pending (`OD-008`, `OD-009`).
