# Diagrams
Rendered from the Mermaid blocks in `architecture.md` and `data-model.md` (sources in `src/`).
Keep `src/` in sync with the Mermaid blocks (same order as in `architecture.md`). Re-render: `npx -p @mermaid-js/mermaid-cli mmdc -i src/<name>.mmd -o <name>.svg -b white` (PNG: `-o <name>.png -s 2 -w 784`)

| File | Shows |
|---|---|
| context | C4 L1 system context |
| containers | C4 L2 containers |
| components | C4 L3 api-service components + advisor chain |
| flow-ingestion | Upload → Kafka → extraction → indexing sequence |
| flow-chat | Chat: routing, advisor chain, RAG, tools, audit sequence |
| provider-switch | Ollama ↔ provider via config |
| deployment-local | Mac mini: services on the host, infra in Docker Compose |
| deployment-k8s | Kubernetes (Helm chart, kind / AKS / EKS) |
| mongo-erd | MongoDB collections |
