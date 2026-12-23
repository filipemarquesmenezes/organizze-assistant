package com.fmenezes.organizze_assistent.expense;

import org.junit.jupiter.api.Test;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.ai.tool.definition.DefaultToolDefinition;
import org.springframework.ai.tool.definition.ToolDefinition;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class GeminiToolSchemaSanitizerTest {

	private final JsonMapper jsonMapper = JsonMapper.builder().build();

	private final GeminiToolSchemaSanitizer sanitizer = new GeminiToolSchemaSanitizer(this.jsonMapper);

	@Test
	void addsDefaultStringItemsToArrayPropertiesMissingItems() {
		String schema = """
				{
				  "type": "object",
				  "properties": {
				    "transaction_uuids": { "type": "array", "description": "UUIDs" },
				    "transaction_ids": { "type": "array" },
				    "tags": { "type": "array", "items": { "type": "integer" } },
				    "empty_items": { "type": "array", "items": {} }
				  }
				}
				""";

		String sanitized = this.sanitizer.sanitizeSchema(schema);
		JsonNode root = this.jsonMapper.readTree(sanitized);

		assertThat(root.path("properties").path("transaction_uuids").path("items").path("type").asString())
			.isEqualTo("string");
		assertThat(root.path("properties").path("transaction_ids").path("items").path("type").asString())
			.isEqualTo("string");
		assertThat(root.path("properties").path("tags").path("items").path("type").asString())
			.isEqualTo("integer");
		assertThat(root.path("properties").path("empty_items").path("items").path("type").asString())
			.isEqualTo("string");
	}

	@Test
	void wrapsProviderLazilyAndDelegatesToolCalls() {
		ToolCallbackProvider delegateProvider = mock(ToolCallbackProvider.class);
		ToolCallback delegateCallback = mock(ToolCallback.class);
		ToolDefinition originalDef = new DefaultToolDefinition(
				"bulk_action",
				"Bulk action",
				"{\"type\":\"object\",\"properties\":{\"transaction_ids\":{\"type\":\"array\"}}}");

		ToolCallbackProvider wrapped = this.sanitizer.wrap(delegateProvider);
		verifyNoInteractions(delegateProvider);

		when(delegateProvider.getToolCallbacks()).thenReturn(new ToolCallback[] { delegateCallback });
		when(delegateCallback.getToolDefinition()).thenReturn(originalDef);
		when(delegateCallback.call("{\"transaction_ids\":[\"1\"]}")).thenReturn("ok");

		ToolCallback[] callbacks = wrapped.getToolCallbacks();
		assertThat(callbacks).hasSize(1);
		assertThat(callbacks[0].getToolDefinition().name()).isEqualTo("bulk_action");
		JsonNode sanitized = this.jsonMapper.readTree(callbacks[0].getToolDefinition().inputSchema());
		assertThat(sanitized.path("properties").path("transaction_ids").path("items").path("type").asString())
			.isEqualTo("string");

		assertThat(callbacks[0].call("{\"transaction_ids\":[\"1\"]}")).isEqualTo("ok");
		verify(delegateCallback).call("{\"transaction_ids\":[\"1\"]}");
	}

}
