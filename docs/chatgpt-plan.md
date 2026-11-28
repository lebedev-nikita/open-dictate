# Use a ChatGPT plan for Luna

Save your OpenAI API key for transcription first. In Settings → Integrations,
turn on **ChatGPT** and authorize plan usage in your system browser.
Eligible accounts can use their plan allowance or credits for GPT-6 Luna text
transformation and Accurate post-processing; their model list remains Luna only.
On Android, AI agent commands also go through the plan with the model chosen for
them: GPT-6 Luna, GPT-6.1 Terra or GPT-6.2 Sol. A command fails if the account
does not offer that model.
Audio transcription still uses your API key.

Review allowance, credits and app limits in
[ChatGPT settings](https://chatgpt.com/settings/usage). Credentials stay on that
device and are never synchronized by Drive.

If sign-in, model access or plan usage fails, reconnect or check ChatGPT settings.
Post-processing preserves the original transcript on failure. The app never
silently pays for a failed ChatGPT text request using your API key. Turning the
ChatGPT switch off explicitly returns text processing to the API key and attempts
remote revocation;
if revocation cannot be confirmed, also disconnect the app in ChatGPT settings.

Finished text items are collected in request memory, including when the final
`response.completed` event has an empty output snapshot. Terminal completion is
still required; interrupted or failed streams preserve the original text.

## Protocol references

The integration uses the official public-client flow, without a client secret,
partner API key, Codex credentials or ChatGPT private endpoints:

- [Registration and signed identity validation](https://developers.openai.com/siwc/token-sharing-open-source/sign-in)
- [Account registrations, token rotation and revocation](https://developers.openai.com/siwc/token-sharing-open-source/profiles-and-sessions)
- [Model catalog and completed streaming inference](https://developers.openai.com/siwc/token-sharing-open-source/models-and-inference)
- [Supported requests and transcription exclusion](https://developers.openai.com/siwc/token-sharing-open-source/preview-limitations)
- [Plan-use consent and error recovery](https://developers.openai.com/siwc/token-sharing-open-source/errors-and-recovery)
