# Chronicle — On-Device Transcription Contract (Phase 2C)

**Approved Direction (`OD-008`):** Multilingual **Whisper**-based offline transcription. Final runtime (`whisper.cpp`, ONNX, etc.) will be selected and validated on target hardware during **Phase 2C**.  
**Approved Languages (`OD-009`):** **English** and **Hindi** initially supported and validated; mixed English-Hindi (Hinglish) supported best-effort and explicitly tested.

## 1. Language Capability & Labelling
Additional languages supported by a multilingual Whisper model may be exposed when device capabilities permit, provided the UI accurately distinguishes:
- **Supported and validated:** English, Hindi.
- **Available but experimental:** Additional model-supported languages not yet validated with Chronicle fixtures.
- **Unsupported:** Languages unavailable on the device/model.

## 2. Mandatory Behaviour & Phase 2C Evaluation
- 100% on-device execution; **no hidden cloud fallback**; optional model download with explicit consent; original encrypted audio preserved; editable transcript; explicit cancellation; graceful unsupported-device handling.
- Phase 2C will benchmark EN/HI/Hinglish accuracy, speed, peak RAM, model size, battery, thermal behaviour, API 29 compatibility, and encrypted managed-audio streaming.
