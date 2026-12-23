package com.fmenezes.organizze_assistent.expense;

import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Flux;
import tools.jackson.databind.json.JsonMapper;

/**
 * Open endpoint that receives purchase notification payloads from the internet and
 * streams LLM thinking, tool calls, and final result over Server-Sent Events (SSE).
 */
@RestController
@RequestMapping("/api/expenses")
public class OrganizzeExpenseController {

	private final OrganizzeExpenseService expenseService;

	private final JsonMapper jsonMapper;

	public OrganizzeExpenseController(OrganizzeExpenseService expenseService, JsonMapper jsonMapper) {
		this.expenseService = expenseService;
		this.jsonMapper = jsonMapper;
	}

	@PostMapping(produces = MediaType.TEXT_EVENT_STREAM_VALUE)
	public Flux<ServerSentEvent<String>> registerExpense(@RequestBody String payload) {
		if (!StringUtils.hasText(payload)) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Payload cannot be empty");
		}
		return this.expenseService.streamExpensePayload(payload.trim())
			.map(event -> sse(event.type(), event.text()))
			.concatWithValues(sse("done", ""))
			.onErrorResume(error -> Flux.just(
					sse("error", error.getMessage() != null ? error.getMessage() : "Erro interno")));
	}

	private ServerSentEvent<String> sse(String eventName, String text) {
		return ServerSentEvent.<String>builder()
			.event(eventName)
			.data(this.jsonMapper.writeValueAsString(Map.of("text", text)))
			.build();
	}

}
