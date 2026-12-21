package com.fmenezes.organizze_assistent.expense;

import java.io.IOException;
import java.time.Duration;
import java.util.Map;

import com.fmenezes.organizze_assistent.expense.OrganizzeExpenseService.ExpenseStreamEvent;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import reactor.core.Disposable;
import reactor.core.scheduler.Schedulers;
import tools.jackson.databind.json.JsonMapper;

/**
 * Open endpoint that receives purchase notification payloads from the internet and
 * streams LLM thinking and final result over Server-Sent Events (SSE).
 */
@RestController
@RequestMapping("/api/expenses")
public class OrganizzeExpenseController {

	private static final long STREAM_TIMEOUT_MS = Duration.ofMinutes(5).toMillis();

	private final OrganizzeExpenseService expenseService;

	private final JsonMapper jsonMapper;

	public OrganizzeExpenseController(OrganizzeExpenseService expenseService, JsonMapper jsonMapper) {
		this.expenseService = expenseService;
		this.jsonMapper = jsonMapper;
	}

	@PostMapping(produces = MediaType.TEXT_EVENT_STREAM_VALUE)
	public SseEmitter registerExpense(@RequestBody String payload) {
		if (!StringUtils.hasText(payload)) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Payload cannot be empty");
		}
		SseEmitter emitter = new SseEmitter(STREAM_TIMEOUT_MS);
		Disposable subscription = this.expenseService.streamExpensePayload(payload.trim())
			.subscribeOn(Schedulers.boundedElastic())
			.subscribe(
					event -> sendEvent(emitter, event),
					error -> {
						sendRawEvent(emitter, "error", error.getMessage() != null ? error.getMessage() : "Erro interno");
						emitter.complete();
					},
					() -> {
						sendRawEvent(emitter, "done", "");
						emitter.complete();
					});
		emitter.onCompletion(subscription::dispose);
		emitter.onTimeout(() -> {
			subscription.dispose();
			emitter.complete();
		});
		emitter.onError(ex -> subscription.dispose());
		return emitter;
	}

	private void sendEvent(SseEmitter emitter, ExpenseStreamEvent event) {
		sendRawEvent(emitter, event.type(), event.text());
	}

	private void sendRawEvent(SseEmitter emitter, String eventName, String text) {
		try {
			String json = this.jsonMapper.writeValueAsString(Map.of("text", text));
			emitter.send(SseEmitter.event().name(eventName).data(json, MediaType.APPLICATION_JSON));
		}
		catch (IOException | IllegalStateException ex) {
			emitter.completeWithError(ex);
		}
	}

}
