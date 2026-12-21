package com.fmenezes.organizze_assistent.oauth;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import org.jspecify.annotations.Nullable;
import org.springaicommunity.mcp.security.client.sync.oauth2.registration.McpClientRegistrationRepository;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.util.Assert;
import tools.jackson.databind.json.JsonMapper;

/**
 * {@link McpClientRegistrationRepository} backed by Redis using JSON serialization.
 */
public class RedisMcpClientRegistrationRepository implements McpClientRegistrationRepository {

	static final String KEY_PREFIX = "organizze:oauth:registration:";

	private final StringRedisTemplate redisTemplate;

	private final JsonMapper jsonMapper;

	public RedisMcpClientRegistrationRepository(StringRedisTemplate redisTemplate, JsonMapper jsonMapper) {
		Assert.notNull(redisTemplate, "redisTemplate cannot be null");
		Assert.notNull(jsonMapper, "jsonMapper cannot be null");
		this.redisTemplate = redisTemplate;
		this.jsonMapper = jsonMapper;
	}

	@Override
	public @Nullable ClientRegistration findByRegistrationId(String registrationId) {
		Assert.hasText(registrationId, "registrationId cannot be empty");
		StoredClientRegistration stored = loadStored(registrationId);
		return stored != null ? toClientRegistration(stored) : null;
	}

	@Override
	public void addClientRegistration(ClientRegistration clientRegistration, @Nullable String resourceId) {
		Assert.notNull(clientRegistration, "clientRegistration cannot be null");
		StoredClientRegistration stored = toStored(clientRegistration, resourceId);
		String json = this.jsonMapper.writeValueAsString(stored);
		this.redisTemplate.opsForValue().set(key(clientRegistration.getRegistrationId()), json);
	}

	@Override
	public void updateClientRegistration(String registrationId,
			Consumer<ClientRegistration.Builder> clientRegistrationConsumer) {
		Assert.hasText(registrationId, "registrationId cannot be empty");
		Assert.notNull(clientRegistrationConsumer, "clientRegistrationConsumer cannot be null");
		StoredClientRegistration existing = loadStored(registrationId);
		if (existing == null) {
			return;
		}
		ClientRegistration.Builder builder = ClientRegistration.withClientRegistration(toClientRegistration(existing));
		clientRegistrationConsumer.accept(builder);
		addClientRegistration(builder.build(), existing.resourceId());
	}

	@Override
	public @Nullable String findResourceIdByRegistrationId(String registrationId) {
		Assert.hasText(registrationId, "registrationId cannot be empty");
		StoredClientRegistration stored = loadStored(registrationId);
		return stored != null ? stored.resourceId() : null;
	}

	private @Nullable StoredClientRegistration loadStored(String registrationId) {
		String json = this.redisTemplate.opsForValue().get(key(registrationId));
		if (json == null) {
			return null;
		}
		return this.jsonMapper.readValue(json, StoredClientRegistration.class);
	}

	private static String key(String registrationId) {
		return KEY_PREFIX + registrationId;
	}

	private static StoredClientRegistration toStored(ClientRegistration reg, @Nullable String resourceId) {
		ClientRegistration.ProviderDetails provider = reg.getProviderDetails();
		return new StoredClientRegistration(
				reg.getRegistrationId(),
				reg.getClientId(),
				reg.getClientSecret(),
				reg.getClientAuthenticationMethod().getValue(),
				reg.getAuthorizationGrantType().getValue(),
				reg.getRedirectUri(),
				reg.getScopes() != null ? Set.copyOf(reg.getScopes()) : Set.of(),
				reg.getClientName(),
				resourceId,
				provider.getAuthorizationUri(),
				provider.getTokenUri(),
				provider.getJwkSetUri(),
				provider.getIssuerUri(),
				provider.getConfigurationMetadata() != null
						? new LinkedHashMap<>(provider.getConfigurationMetadata())
						: Map.of());
	}

	private static ClientRegistration toClientRegistration(StoredClientRegistration stored) {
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

	record StoredClientRegistration(
			String registrationId,
			String clientId,
			@Nullable String clientSecret,
			String clientAuthenticationMethod,
			String authorizationGrantType,
			@Nullable String redirectUri,
			Set<String> scopes,
			@Nullable String clientName,
			@Nullable String resourceId,
			String authorizationUri,
			String tokenUri,
			@Nullable String jwkSetUri,
			@Nullable String issuerUri,
			Map<String, Object> configurationMetadata) {
	}

}
