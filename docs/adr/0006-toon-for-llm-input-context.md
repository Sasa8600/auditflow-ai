# 0006. TOON for LLM input context, JSON for outputs

- **Status:** Accepted
- **Date:** 2026-12-01

## Context
Prompts include tabular data (invoice lists, aggregation results, tool results). JSON repeats keys per row and wastes tokens — costly for providers and slow for local models.

## Decision
- Encode **uniform tabular** context and tool results as **TOON** (Token-Oriented Object Notation) via a `ToonEncoder` in `common`.
- Keep **JSON** for structured output (`.entity()`), tool arguments, and deeply nested/irregular data.
- Measure: benchmark tokens/latency/accuracy JSON vs TOON on the eval set (reported in README).

## Alternatives considered
- **JSON everywhere:** simplest, most tokens.
- **CSV / Markdown tables:** compact, but no nesting/length markers.

## Consequences
- ➕ Fewer tokens (expected 30-60% on tabular data), measurable result for README.
- ➖ Custom encoder to maintain; models may be less familiar with TOON → covered by evals.
