package com.fmenezes.organizze_assistent.expense;

import com.fmenezes.organizze_assistent.expense.OrganizzeExpenseService.ExpenseStreamEvent;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.security.oauth2.client.autoconfigure.OAuth2ClientAutoConfiguration;
import org.springframework.boot.security.oauth2.client.autoconfigure.servlet.OAuth2ClientWebSecurityAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import reactor.core.publisher.Flux;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(
		controllers = OrganizzeExpenseController.class,
		excludeAutoConfiguration = { OAuth2ClientAutoConfiguration.class, OAuth2ClientWebSecurityAutoConfiguration.class })
@AutoConfigureMockMvc(addFilters = false)
class OrganizzeExpenseControllerTest {

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private OrganizzeExpenseService expenseService;

	@Test
	void streamsThinkingAndFinalContentAsSse() throws Exception {
		String payload = """
				Você garantiu 1,3% de cashback!
				Compra de R$ 22,88 em Uber Uber * Pending APROVADA.
				""";
		when(this.expenseService.streamExpensePayload(payload.trim()))
			.thenReturn(Flux.just(
					new ExpenseStreamEvent("thinking", "Analisando compra no Uber..."),
					new ExpenseStreamEvent("tool_call", "list_accounts({})"),
					new ExpenseStreamEvent("tool_result", "list_accounts -> [{\"id\":1,\"name\":\"Cartão\"}]"),
					new ExpenseStreamEvent("content", "Despesa registrada: Uber - R$ 22,88")));

		MvcResult mvcResult = this.mockMvc.perform(post("/api/expenses")
				.contentType(MediaType.TEXT_PLAIN)
				.content(payload))
			.andExpect(request().asyncStarted())
			.andReturn();

		this.mockMvc.perform(asyncDispatch(mvcResult))
			.andExpect(status().isOk())
			.andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_EVENT_STREAM))
			.andExpect(content().string(containsString("event:thinking")))
			.andExpect(content().string(containsString("Analisando compra no Uber...")))
			.andExpect(content().string(containsString("event:tool_call")))
			.andExpect(content().string(containsString("list_accounts({})")))
			.andExpect(content().string(containsString("event:tool_result")))
			.andExpect(content().string(containsString("event:content")))
			.andExpect(content().string(containsString("Despesa registrada: Uber - R$ 22,88")))
			.andExpect(content().string(containsString("event:done")));

		verify(this.expenseService).streamExpensePayload(payload.trim());
	}

	@Test
	void rejectsBlankPayload() throws Exception {
		this.mockMvc.perform(post("/api/expenses")
				.contentType(MediaType.TEXT_PLAIN)
				.content("   "))
			.andExpect(status().isBadRequest());

		verifyNoInteractions(this.expenseService);
	}

}
