# 0002. Polyglot persistence: MongoDB + PostgreSQL/pgvector

- **Status:** Accepted
- **Date:** 2026-12-01

## Context
Invoices and documents arrive in many shapes (FatturaPA XML, PDFs, photos, contracts); extracted fields differ per supplier. We also need an append-only audit trail and chat memory. Retrieval needs vector **and** keyword (hybrid) search with metadata filters.

## Decision
- **MongoDB:** raw document metadata, extracted invoices (flexible schema + JSON Schema validation), chat memory, AI audit log (append-only collection), eval results.
- **PostgreSQL + pgvector:** document chunks with embeddings and a `tsvector` full-text index; hybrid ranking (vector similarity + `ts_rank`) via reciprocal rank fusion.
- Link via `documentId` (string UUID) across stores.

## Alternatives considered
- **Mongo only (Atlas Vector Search via atlas-local):** fewer moving parts; hybrid search possible but less common in target job market, local image heavier.
- **Postgres only (JSONB):** valid; loses the flexible-document showcase and the team's Mongo strength.
- **Dedicated vector DB (Qdrant):** extra service on a 16 GB machine.

## Consequences
- ➕ Each store used for what it is best at; demonstrates both technologies.
- ➖ No cross-store transactions → rely on events + idempotency (ADR 0003).
- ➖ Two backups / two migration tools (Mongock, Flyway).
