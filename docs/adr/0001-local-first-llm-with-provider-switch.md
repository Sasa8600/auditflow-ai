# 0001. Local-first LLM with configuration-only provider switch

- **Status:** Accepted
- **Date:** 2026-12-01

## Context
Financial and compliance documents contain PII and confidential data. We want zero data sharing and zero cost by default, but must be able to use a hosted model (quality, cloud demo) without code changes. Hardware: Mac mini, 16 GB unified memory.

## Decision
- Default runtime is **Ollama** on the host (`127.0.0.1:11434`, Metal GPU), models `qwen3:8b`, `nomic-embed-text`, `qwen2.5vl:7b`.
- Both Ollama and OpenAI starters are on the classpath; selection via `spring.ai.model.chat` / `spring.ai.model.embedding` and a `provider` Spring profile.
- Application code depends only on `ChatClient`, `ChatModel`, `EmbeddingModel`, `VectorStore`.
- Model names live in YAML only.

## Alternatives considered
- **MLX server:** faster on Apple Silicon, but no Spring AI starter and needs Python.
- **llama.cpp server:** more control, more ops work; Ollama wraps it.
- **Provider only:** simplest, but violates the privacy/cost goal.

## Consequences
- ➕ Privacy by default, no API cost, provider swap is a profile switch (demoable).
- ➖ Local quality and speed are lower than frontier models; mitigated by deterministic parsing, evals, fallback model.
- ➖ Changing the embedding model changes vector dimension → full re-index (documented runbook).
- Ollama port must never be exposed (see SECURITY.md).
