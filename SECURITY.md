# Security

## Reporting
Please report vulnerabilities privately via GitHub Security Advisories, not public issues.

## Practices
- **Secrets:** never committed; `.env` is git-ignored, only `.env.example` is versioned. GitHub secret scanning + push protection enabled.
- **Local LLM port:** Ollama must listen on `127.0.0.1:11434` only. Do not set `OLLAMA_HOST=0.0.0.0`, do not publish the port in Docker or on the router. Verify: `lsof -nP -iTCP:11434 -sTCP:LISTEN`. Remote access only through SSH tunnel or Tailscale.
- **AuthN/Z:** OAuth2/OIDC (Keycloak), role-based access, tenant isolation on every query.
- **PII:** redaction advisor runs before every LLM call; prompts in the audit log are stored as hashes.
- **Text-to-Mongo:** read-only, allow-listed aggregation stages, collection allow-list, result size limits.
- **Supply chain:** Dependabot, CodeQL, OWASP dependency check; models pulled only from the official Ollama library (GGUF), never pickle files.
- **GDPR:** export/delete endpoints, retention job for raw documents.
