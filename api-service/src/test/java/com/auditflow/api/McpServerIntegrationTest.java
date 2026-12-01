package com.auditflow.api;

import static org.assertj.core.api.Assertions.assertThat;

import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.spec.McpSchema;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

/** A real MCP client over Streamable HTTP: handshake, tool list, a tool call and a prompt. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class McpServerIntegrationTest extends AbstractIntegrationTest {

    @LocalServerPort
    private int port;

    @Test
    void mcpClientListsAndCallsTools() {
        var transport = HttpClientStreamableHttpTransport.builder("http://localhost:" + port)
                .endpoint("/mcp")
                .build();
        try (var client = McpClient.sync(transport).build()) {
            client.initialize();

            assertThat(client.listTools().tools())
                    .extracting(McpSchema.Tool::name)
                    .contains(
                            "find_invoices",
                            "invoice_findings",
                            "monthly_spend_summary",
                            "top_suppliers",
                            "check_vat_number",
                            "search_documents");

            var result = client.callTool(
                    new McpSchema.CallToolRequest("check_vat_number", Map.of("vatNumber", "01234567897")));
            assertThat(result.isError()).isNotEqualTo(Boolean.TRUE);
            assertThat(((McpSchema.TextContent) result.content().getFirst()).text())
                    .contains("01234567897");

            assertThat(client.listPrompts().prompts())
                    .extracting(McpSchema.Prompt::name)
                    .contains("supplier_review", "month_close_check");
            var prompt =
                    client.getPrompt(new McpSchema.GetPromptRequest("supplier_review", Map.of("supplier", "Rossi")));
            assertThat(prompt.messages()).isNotEmpty();
        }
    }
}
