# WWE Quick Answer

A native Android app for fast WWE trivia answers. It captures the latest
screen frame, sends the question to an AI vision model, applies the chosen
answer format, copies successful answers automatically, and shows UNSURE
when it cannot answer reliably.

## Build

GitHub Actions runs `scripts/split_pasted_files.py`, builds the APK, and
publishes a release. Paste each source block into `code`, `update`,
`update2`, or `update3`; later files override earlier files.

## Supported providers

- Google Gemini
- OpenAI
- Anthropic
- Custom OpenAI-compatible API
