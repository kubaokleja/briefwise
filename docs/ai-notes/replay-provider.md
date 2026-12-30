# Replay provider (recorded answers): CI and demo

**Problem:** tests and the demo would cost money, need an API key and give a different answer each run.

**What we use:** a Spring AI `CallAdvisor` that sits just before the provider call and returns a recorded answer.
The key is SHA-256 over feature, model, prompt version and the data block (Unicode NFC, line ends and whitespace
normalised). Sources: committed [evals/replay](../../evals/replay/README.md), then `ai_generation_log`.
`on-miss: fail` in CI and demo, `fallback` (call and record) when developing. Query embeddings are recorded the same
way. Classes: [ReplayAdvisor](../../app/src/main/java/com/briefwise/aiops/infrastructure/ai/ReplayAdvisor.java),
[ReplayKey](../../app/src/main/java/com/briefwise/aiops/domain/model/ReplayKey.java). ADRs: [0015](../decisions/0015-replay-provider.md),
[0029](../decisions/0029-embeddings-without-ollama.md).

**Why this one:** an advisor sees the feature and prompt version, which a `ChatModel` wrapper does not. CI makes zero
LLM calls (`ReplayNewsClassificationIT` asserts it). Replayed answers are not logged as calls, so cost and audit
numbers stay true.

**Alternatives:**
- WireMock recordings of raw HTTP: better for testing the adapter (timeouts, 5xx, malformed). We use both.
- A `ChatModel` decorator (the first idea in ADR 0002): invisible to adapters, but keys on the whole prompt text.
- A local model (Ollama): free and handles new inputs, but slow, variable, and never used for evals here.

**Result:** cost 0 and the same answer on every run. 11 classification and 3 summary recordings, made from synthetic
input. Latency: not measured.

**Known weakness:** call options are not part of the key. If `effort` or `max-tokens` changes without a new prompt
version, old answers keep being returned. Also, replay proves the wiring, not the quality of the model: quality comes
only from paid evals. There is no `research-answer` recording yet (moved to M6), so the demo cannot answer questions.

**In production:** replay stays a test tool. A response cache for real users would need expiry, per-user access
checks and invalidation when source documents change (suggestion).

**Interview questions:**
1. *Why hash the data block but not the system prompt?* The prompt version stands for it, and a unit test fails if
   the prompt changes without a version bump.
2. *What happens on a miss in CI?* The call fails with `ReplayMissException`; news items stay `RECEIVED`.
3. *Why not store malformed answers for replay?* A replayed bad answer would be re-asked and replayed forever.
