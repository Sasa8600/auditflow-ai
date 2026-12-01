# 0008. Deterministic parsing first, LLM structured output as fallback

- **Status:** Accepted
- **Date:** 2026-12-01

## Context
P2 extracts invoices from three kinds of input: Italian e-invoices (FatturaPA XML), PDFs and photos/scans. An LLM could read all of them, but XML is already structured, local models make mistakes on numbers, and every LLM call costs seconds on a Mac mini. Extracted data feeds compliance checks and spend analysis, so wrong totals are worse than a slower pipeline.

## Decision
- **Strategy + chain of responsibility:** an `InvoiceExtractor` port with `supports()` / `extract()`. Implementations are tried in `@Order`: `FatturaPaXmlExtractor` first, then `LlmPdfInvoiceExtractor` and `LlmImageInvoiceExtractor`.
- **FatturaPA XML:** deterministic DOM parser (XXE-hardened), no LLM, confidence `1.0`.
- **Digital PDF:** text via Spring AI `PagePdfDocumentReader` → text model → structured output (`responseEntity(LlmInvoice.class)`, native JSON-schema mode, temperature 0).
- **Scanned PDF / image:** PDFBox renders the first pages to PNG (or the image is used as is) → multimodal `Media` → vision model (`auditflow.extraction.vision-model`).
- **Never trust the LLM blindly:** LLM output lands in a separate DTO (anti-corruption layer), confidence is capped at 0.95, and the same `InvoiceValidator` (Bean Validation + business rules: totals, VAT rates, partita IVA / codice fiscale check digits) runs on every source. Findings lower the confidence and are stored for the user.
- **Error classes drive retries:** unreadable content (`InvoiceExtractionException`, `UnsupportedDocumentException`) goes straight to the DLQ; LLM/network failures (`ExtractionUnavailableException`) are retried with back-off.

## Alternatives considered
- **LLM for everything:** one code path, but slower, non-deterministic, and wrong digits on structured XML.
- **JAXB classes generated from the FatturaPA XSD:** exact, but heavy generated code and strict schema failures on slightly non-conformant files; DOM with local names is tolerant and small.
- **OCR (Tesseract) + text model for images:** extra native dependency on the Mac; vision models read layout and tables directly.

## Consequences
- ➕ Italian e-invoices are exact, instant and free; LLM only where it adds value.
- ➕ Same validation and findings for every source, so the UI and evals can compare sources.
- ➖ Two extraction paths to maintain; vision quality depends on the local model (measured by evals in P6).
- ➖ Lot invoices (several bodies in one XML) and signed `.p7m` files are not handled yet.
