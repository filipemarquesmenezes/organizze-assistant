package com.fmenezes.organizze_assistent.expense;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.security.oauth2.client.autoconfigure.OAuth2ClientAutoConfiguration;
import org.springframework.boot.security.oauth2.client.autoconfigure.servlet.OAuth2ClientWebSecurityAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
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
	void registersExpenseSynchronously() throws Exception {
		String payload = """
				Você garantiu 1,3% de cashback!
				Compra de R$ 22,88 em Uber Uber * Pending APROVADA.
				""";
		String response = "Despesa registrada: Uber - R$ 22,88";
		when(this.expenseService.registerExpensePayload(payload.trim())).thenReturn(response);

		this.mockMvc.perform(post("/api/expenses")
				.contentType(MediaType.TEXT_PLAIN)
				.content(payload))
			.andExpect(status().isOk())
			.andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_PLAIN))
			.andExpect(content().string(response));

		verify(this.expenseService).registerExpensePayload(payload.trim());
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
