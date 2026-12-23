package com.fmenezes.organizze_assistent.expense;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.part.ReasoningPart;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.ai.tool.metadata.ToolMetadata;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Sinks;
import tools.jackson.databind.json.JsonMapper;

/**
 * Uses the configured LLM with Organizze MCP tools to interpret incoming purchase
 * notification payloads and register expenses in Organizze.
 */
@Service
public class OrganizzeExpenseService {

	static final String SYSTEM_PROMPT = """
			Você é um assistente financeiro responsável exclusivamente por ler payloads de notificações de compra e inserir a despesa correspondente no Organizze usando as ferramentas MCP disponíveis.

			Regras:
			1. Analise o texto recebido e identifique se ele representa uma compra/despesa aprovada ou realizada.
			2. Ignore mensagens promocionais ou informações extras como cashback (ex.: "Você garantiu 1,3% de cashback!").
			3. Extraia:
			   - Valor da compra (ex.: "R$ 22,88" -> 22,88).
			   - Descrição/estabelecimento limpo (ex.: "Uber Uber * Pending" -> "Uber").
			   - Data da compra, se informada; caso contrário, use a data atual. Em hipose alguma use uma data passada ou futura.
			4. Se necessário, consulte primeiro as contas/cartões e categorias disponíveis no Organizze para escolher as opções mais adequadas.
			5. Insira a despesa no Organizze usando as ferramentas MCP disponíveis.
			6. Se o payload não representar uma compra/despesa válida (ou indicar compra negada/estornada/cancelada), não insira nada e informe o motivo.
			7. Responda de forma curta e objetiva confirmando os dados da despesa registrada (descrição, valor, data, conta/cartão e categoria, quando disponíveis).

			Data atual: {{CURRENT_DATE}}
			""";

	private static final DateTimeFormatter BR_DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

	private final ChatClient chatClient;

	private final ToolCallbackProvider toolCallbackProvider;

	public OrganizzeExpenseService(
			ChatClient.Builder chatClientBuilder,
			ToolCallbackProvider toolCallbackProvider,
			JsonMapper jsonMapper) {
		this.chatClient = chatClientBuilder.build();
		this.toolCallbackProvider = new GeminiToolSchemaSanitizer(jsonMapper).wrap(toolCallbackProvider);
	}

	public Flux<ExpenseStreamEvent> streamExpensePayload(String payload) {
		return Flux.defer(() -> {
			LocalDate today = LocalDate.now();
			String systemPrompt = SYSTEM_PROMPT.replace("{{CURRENT_DATE}}", today.format(BR_DATE));

			Sinks.Many<ExpenseStreamEvent> toolSink = Sinks.many().unicast().onBackpressureBuffer();
			ToolCallback[] observedTools = Arrays.stream(this.toolCallbackProvider.getToolCallbacks())
				.map(callback -> new ObservingToolCallback(callback, toolSink))
				.toArray(ToolCallback[]::new);

			Flux<ExpenseStreamEvent> chatEvents = this.chatClient.prompt()
				.system(systemPrompt)
				.user(payload)
				.tools((Object[]) observedTools)
				.stream()
				.chatResponse()
				.concatMapIterable(this::toEvents)
				.doFinally(signal -> toolSink.tryEmitComplete());

			return Flux.merge(toolSink.asFlux(), chatEvents);
		});
	}

	private List<ExpenseStreamEvent> toEvents(ChatResponse response) {
		if (response == null || response.getResult() == null) {
			return List.of();
		}
		AssistantMessage output = response.getResult().getOutput();
		if (output == null) {
			return List.of();
		}
		List<ExpenseStreamEvent> events = new ArrayList<>();
		for (ReasoningPart reasoning : output.getReasoning()) {
			if (StringUtils.hasLength(reasoning.text())) {
				events.add(new ExpenseStreamEvent("thinking", reasoning.text()));
			}
		}
		String text = output.getText();
		if (StringUtils.hasLength(text)) {
			events.add(new ExpenseStreamEvent("content", text));
		}
		return events;
	}

	public record ExpenseStreamEvent(String type, String text) {
	}

	private static final class ObservingToolCallback implements ToolCallback {

		private final ToolCallback delegate;

		private final Sinks.Many<ExpenseStreamEvent> sink;

		private ObservingToolCallback(ToolCallback delegate, Sinks.Many<ExpenseStreamEvent> sink) {
			this.delegate = delegate;
			this.sink = sink;
		}

		@Override
		public ToolDefinition getToolDefinition() {
			return this.delegate.getToolDefinition();
		}

		@Override
		public ToolMetadata getToolMetadata() {
			return this.delegate.getToolMetadata();
		}

		@Override
		public String call(String toolInput) {
			String name = getToolDefinition().name();
			emit("tool_call", name + "(" + toolInput + ")");
			try {
				String result = this.delegate.call(toolInput);
				emit("tool_result", name + " -> " + result);
				return result;
			}
			catch (RuntimeException ex) {
				emit("tool_result", name + " ERROR -> " + ex.getMessage());
				throw ex;
			}
		}

		@Override
		public String call(String toolInput, ToolContext toolContext) {
			String name = getToolDefinition().name();
			emit("tool_call", name + "(" + toolInput + ")");
			try {
				String result = this.delegate.call(toolInput, toolContext);
				emit("tool_result", name + " -> " + result);
				return result;
			}
			catch (RuntimeException ex) {
				emit("tool_result", name + " ERROR -> " + ex.getMessage());
				throw ex;
			}
		}

		private void emit(String type, String text) {
			this.sink.tryEmitNext(new ExpenseStreamEvent(type, text));
		}

	}

}
