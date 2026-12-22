package com.fmenezes.organizze_assistent.expense;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Open endpoint that receives purchase notification payloads from the internet and
 * registers the corresponding expense in Organizze.
 */
@RestController
@RequestMapping("/api/expenses")
public class OrganizzeExpenseController {

	private final OrganizzeExpenseService expenseService;

	public OrganizzeExpenseController(OrganizzeExpenseService expenseService) {
		this.expenseService = expenseService;
	}

	@PostMapping(produces = MediaType.TEXT_PLAIN_VALUE)
	public String registerExpense(@RequestBody String payload) {
		if (!StringUtils.hasText(payload)) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Payload cannot be empty");
		}
		return this.expenseService.registerExpensePayload(payload.trim());
	}

}
