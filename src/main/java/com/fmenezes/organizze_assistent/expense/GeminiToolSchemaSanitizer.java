package com.fmenezes.organizze_assistent.expense;

import java.util.Map;

import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.ai.tool.definition.DefaultToolDefinition;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.ai.tool.metadata.ToolMetadata;
import org.springframework.util.StringUtils;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Sanitizes MCP tool JSON Schemas so they satisfy Google Gemini's strict schema
 * validation (for example, Gemini rejects {@code "type": "array"} properties that
 * omit an {@code "items"} definition).
 */
public class GeminiToolSchemaSanitizer {

	private final JsonMapper jsonMapper;

	public GeminiToolSchemaSanitizer(JsonMapper jsonMapper) {
		this.jsonMapper = jsonMapper;
	}

	/**
	 * Lazily wraps a {@link ToolCallbackProvider} so MCP connections are not triggered
	 * at startup, sanitizing every tool's input schema when callbacks are resolved.
	 */
	public ToolCallbackProvider wrap(ToolCallbackProvider delegate) {
		return () -> {
			ToolCallback[] callbacks = delegate.getToolCallbacks();
			ToolCallback[] sanitized = new ToolCallback[callbacks.length];
			for (int i = 0; i < callbacks.length; i++) {
				sanitized[i] = wrapCallback(callbacks[i]);
			}
			return sanitized;
		};
	}

	private ToolCallback wrapCallback(ToolCallback delegate) {
		ToolDefinition original = delegate.getToolDefinition();
		String sanitizedSchema = sanitizeSchema(original.inputSchema());
		if (sanitizedSchema.equals(original.inputSchema())) {
			return delegate;
		}
		ToolDefinition updated = new DefaultToolDefinition(
				original.name(),
				original.description(),
				sanitizedSchema);
		return new SanitizedToolCallback(delegate, updated);
	}

	public String sanitizeSchema(String inputSchema) {
		if (!StringUtils.hasText(inputSchema)) {
			return inputSchema;
		}
		try {
			JsonNode root = this.jsonMapper.readTree(inputSchema);
			if (!(root instanceof ObjectNode objectNode)) {
				return inputSchema;
			}
			boolean modified = sanitizeObjectNode(objectNode);
			return modified ? this.jsonMapper.writeValueAsString(objectNode) : inputSchema;
		}
		catch (RuntimeException ex) {
			return inputSchema;
		}
	}

	private boolean sanitizeObjectNode(ObjectNode node) {
		boolean modified = false;

		if (isArrayType(node.get("type"))) {
			JsonNode items = node.get("items");
			if (items == null || items.isNull()) {
				ObjectNode defaultItems = this.jsonMapper.createObjectNode();
				defaultItems.put("type", "string");
				node.set("items", defaultItems);
				modified = true;
			}
			else if (items instanceof ObjectNode itemsObj) {
				modified |= sanitizeObjectNode(itemsObj);
				if (isEmptySchemaObject(itemsObj)) {
					itemsObj.put("type", "string");
					modified = true;
				}
			}
			else if (items instanceof ArrayNode itemsArr) {
				modified |= sanitizeArrayNode(itemsArr);
			}
		}
		else if (node.has("items")) {
			JsonNode items = node.get("items");
			if (items instanceof ObjectNode itemsObj) {
				modified |= sanitizeObjectNode(itemsObj);
			}
			else if (items instanceof ArrayNode itemsArr) {
				modified |= sanitizeArrayNode(itemsArr);
			}
		}

		modified |= sanitizeSchemaMap(node.get("properties"));
		modified |= sanitizeSchemaMap(node.get("$defs"));
		modified |= sanitizeSchemaMap(node.get("definitions"));

		JsonNode additionalProperties = node.get("additionalProperties");
		if (additionalProperties instanceof ObjectNode additionalObj) {
			modified |= sanitizeObjectNode(additionalObj);
		}

		modified |= sanitizeArrayNode(node.get("anyOf"));
		modified |= sanitizeArrayNode(node.get("oneOf"));
		modified |= sanitizeArrayNode(node.get("allOf"));
		modified |= sanitizeArrayNode(node.get("prefixItems"));

		return modified;
	}

	private boolean sanitizeSchemaMap(JsonNode mapNode) {
		if (!(mapNode instanceof ObjectNode obj)) {
			return false;
		}
		boolean modified = false;
		for (Map.Entry<String, JsonNode> entry : obj.properties()) {
			if (entry.getValue() instanceof ObjectNode child) {
				modified |= sanitizeObjectNode(child);
			}
		}
		return modified;
	}

	private boolean sanitizeArrayNode(JsonNode arrayNode) {
		if (!(arrayNode instanceof ArrayNode arr)) {
			return false;
		}
		boolean modified = false;
		for (JsonNode element : arr) {
			if (element instanceof ObjectNode child) {
				modified |= sanitizeObjectNode(child);
			}
		}
		return modified;
	}

	private static boolean isArrayType(JsonNode typeNode) {
		if (typeNode == null) {
			return false;
		}
		if (typeNode.isString()) {
			return "array".equalsIgnoreCase(typeNode.asString());
		}
		if (typeNode instanceof ArrayNode arr) {
			for (JsonNode item : arr) {
				if (item.isString() && "array".equalsIgnoreCase(item.asString())) {
					return true;
				}
			}
		}
		return false;
	}

	private static boolean isEmptySchemaObject(ObjectNode node) {
		return !node.has("type")
				&& !node.has("properties")
				&& !node.has("anyOf")
				&& !node.has("oneOf")
				&& !node.has("allOf")
				&& !node.has("$ref");
	}

	private record SanitizedToolCallback(ToolCallback delegate, ToolDefinition toolDefinition)
			implements ToolCallback {

		@Override
		public ToolDefinition getToolDefinition() {
			return this.toolDefinition;
		}

		@Override
		public ToolMetadata getToolMetadata() {
			return this.delegate.getToolMetadata();
		}

		@Override
		public String call(String toolInput) {
			return this.delegate.call(toolInput);
		}

		@Override
		public String call(String toolInput, ToolContext toolContext) {
			return this.delegate.call(toolInput, toolContext);
		}

	}

}
