package com.fmenezes.organizze_assistent.oauth;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import org.jspecify.annotations.Nullable;
import org.springaicommunity.mcp.security.client.sync.oauth2.registration.McpClientRegistrationRepository;
import org.springframework.jdbc.core.JdbcOperations;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.util.Assert;
import tools.jackson.databind.json.JsonMapper;

/**
 * Minimal JDBC-backed {@link McpClientRegistrationRepository} so DCR client metadata
 * persists alongside Spring Security's {@code JdbcOAuth2AuthorizedClientService}.
 */
public class JdbcMcpClientRegistrationRepository implements McpClientRegistrationRepository {

	private final JdbcOperations jdbcOperations;

	private final JsonMapper jsonMapper;

	public JdbcMcpClientRegistrationRepository(JdbcOperations jdbcOperations, JsonMapper jsonMapper) {
		this.jdbcOperations = jdbcOperations;
		this.jsonMapper = jsonMapper;
	}

	@Override
	public @Nullable ClientRegistration findByRegistrationId(String registrationId) {
		Assert.hasText(registrationId, "registrationId cannot be empty");
		List<StoredRow> rows = this.jdbcOperations.query(
				"SELECT resource_id, registration_json FROM mcp_client_registration WHERE registration_id = ?",
				(rs, i) -> new StoredRow(rs.getString("resource_id"), rs.getString("registration_json")),
				registrationId);
		if (rows.isEmpty()) {
			return null;
		}
		StoredRegistration stored = this.jsonMapper.readValue(rows.getFirst().json(), StoredRegistration.class);
		return toClientRegistration(stored);
	}

	@Override
	public void addClientRegistration(ClientRegistration clientRegistration, @Nullable String resourceId) {
		Assert.notNull(clientRegistration, "clientRegistration cannot be null");
		String json = this.jsonMapper.writeValueAsString(toStored(clientRegistration));
		String id = clientRegistration.getRegistrationId();
		int updated = this.jdbcOperations.update(
				"UPDATE mcp_client_registration SET resource_id = ?, registration_json = ?, updated_at = CURRENT_TIMESTAMP WHERE registration_id = ?",
				resourceId, json, id);
		if (updated == 0) {
			this.jdbcOperations.update(
					"INSERT INTO mcp_client_registration (registration_id, resource_id, registration_json) VALUES (?, ?, ?)",
					id, resourceId, json);
		}
	}

	@Override
	public void updateClientRegistration(String registrationId,
			Consumer<ClientRegistration.Builder> clientRegistrationConsumer) {
		ClientRegistration existing = findByRegistrationId(registrationId);
		if (existing == null) {
			return;
		}
		ClientRegistration.Builder builder = ClientRegistration.withClientRegistration(existing);
		clientRegistrationConsumer.accept(builder);
		addClientRegistration(builder.build(), findResourceIdByRegistrationId(registrationId));
	}

	@Override
	public @Nullable String findResourceIdByRegistrationId(String registrationId) {
		List<String> rows = this.jdbcOperations.query(
				"SELECT resource_id FROM mcp_client_registration WHERE registration_id = ?",
				(rs, i) -> rs.getString("resource_id"),
				registrationId);
		return rows.isEmpty() ? null : rows.getFirst();
	}

	private static StoredRegistration toStored(ClientRegistration reg) {
		ClientRegistration.ProviderDetails provider = reg.getProviderDetails();
		return new StoredRegistration(
				reg.getRegistrationId(),
				reg.getClientId(),
				reg.getClientSecret(),
				reg.getClientAuthenticationMethod().getValue(),
				reg.getAuthorizationGrantType().getValue(),
				reg.getRedirectUri(),
				reg.getScopes() != null ? Set.copyOf(reg.getScopes()) : Set.of(),
				reg.getClientName(),
				provider.getAuthorizationUri(),
				provider.getTokenUri(),
				provider.getJwkSetUri(),
				provider.getIssuerUri(),
				provider.getConfigurationMetadata() != null
						? new LinkedHashMap<>(provider.getConfigurationMetadata())
						: Map.of());
	}

	private static ClientRegistration toClientRegistration(StoredRegistration stored) {
		ClientRegistration.Builder builder = ClientRegistration.withRegistrationId(stored.registrationId())
			.clientId(stored.clientId())
			.clientSecret(stored.clientSecret())
			.clientAuthenticationMethod(new ClientAuthenticationMethod(stored.clientAuthenticationMethod()))
			.authorizationGrantType(new AuthorizationGrantType(stored.authorizationGrantType()))
			.redirectUri(stored.redirectUri())
			.scope(stored.scopes())
			.clientName(stored.clientName())
			.authorizationUri(stored.authorizationUri())
			.tokenUri(stored.tokenUri())
			.jwkSetUri(stored.jwkSetUri())
			.issuerUri(stored.issuerUri());
		if (stored.configurationMetadata() != null && !stored.configurationMetadata().isEmpty()) {
			builder.providerConfigurationMetadata(stored.configurationMetadata());
		}
		return builder.build();
	}

	private record StoredRow(@Nullable String resourceId, String json) {
	}

	record StoredRegistration(
			String registrationId,
			String clientId,
			@Nullable String clientSecret,
			String clientAuthenticationMethod,
			String authorizationGrantType,
			@Nullable String redirectUri,
			Set<String> scopes,
			@Nullable String clientName,
			String authorizationUri,
			String tokenUri,
			@Nullable String jwkSetUri,
			@Nullable String issuerUri,
			Map<String, Object> configurationMetadata) {
	}

}
