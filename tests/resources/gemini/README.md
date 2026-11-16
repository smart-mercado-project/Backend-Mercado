# Gemini fixtures

Responses of `POST /v1beta/models/{model}:generateContent` used by `GeminiStructuredClientTest`.
They follow the documented response shape. Replace them with responses recorded from the real API
(with `GEMINI_API_KEY` set) when checking the items listed under "To verify" in the label-reading
plan: `responseJsonSchema`, `thinkingLevel: minimal`, `mediaResolution`, token counts and the
`Retry-After` behavior of HTTP 429.
