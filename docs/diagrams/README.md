# Diagrams
Rendered from the Mermaid blocks in `architecture.md` and `data-model.md` (sources in `src/`).
Re-render: `npx -p @mermaid-js/mermaid-cli mmdc -i src/<name>.mmd -o <name>.svg -b white`

| File | Shows |
|---|---|
| context | C4 L1 system context |
| containers | C4 L2 containers |
| components | C4 L3 api-service components + advisor chain |
| flow-ingestion | Upload → Kafka → extraction → indexing sequence |
| flow-chat | Chat with cache, RAG, tools, audit sequence |
| provider-switch | Ollama ↔ provider via config |
| deployment-local | Mac mini Docker Compose deployment |
| mongo-erd | MongoDB collections |
