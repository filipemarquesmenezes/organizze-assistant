package com.fmenezes.organizze_assistent.oauth;

import java.time.Instant;
import java.util.Set;

import org.jspecify.annotations.Nullable;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.OAuth2RefreshToken;
import org.springframework.util.Assert;
import tools.jackson.databind.json.JsonMapper;

/**
 * {@link OAuth2AuthorizedClientService} backed by Redis using JSON serialization.
 */
public class RedisOAuth2AuthorizedClientService implements OAuth2AuthorizedClientService {

	static final String KEY_PREFIX = "organizze:oauth:authorized-client:";

	private final StringRedisTemplate redisTemplate;

	private final ClientRegistrationRepository clientRegistrationRepository;

	private final JsonMapper jsonMapper;

	public RedisOAuth2AuthorizedClientService(
			StringRedisTemplate redisTemplate,
			ClientRegistrationRepository clientRegistrationRepository,
			JsonMapper jsonMapper) {
		Assert.notNull(redisTemplate, "redisTemplate cannot be null");
		Assert.notNull(clientRegistrationRepository, "clientRegistrationRepository cannot be null");
		Assert.notNull(jsonMapper, "jsonMapper cannot be null");
		this.redisTemplate = redisTemplate;
		this.clientRegistrationRepository = clientRegistrationRepository;
		this.jsonMapper = jsonMapper;
	}

	@Override
	@SuppressWarnings("unchecked")
	public <T extends OAuth2AuthorizedClient> @Nullable T loadAuthorizedClient(
			String clientRegistrationId, String principalName) {
		Assert.hasText(clientRegistrationId, "clientRegistrationId cannot be empty");
		Assert.hasText(principalName, "principalName cannot be empty");
		ClientRegistration registration = this.clientRegistrationRepository.findByRegistrationId(clientRegistrationId);
		if (registration == null) {
			return null;
		}
		String json = this.redisTemplate.opsForValue().get(key(clientRegistrationId, principalName));
		if (json == null) {
			return null;
		}
		StoredAuthorizedClient stored = this.jsonMapper.readValue(json, StoredAuthorizedClient.class);
		OAuth2AccessToken accessToken = new OAuth2AccessToken(
				OAuth2AccessToken.TokenType.BEARER,
				stored.accessTokenValue(),
				stored.accessTokenIssuedAt(),
				stored.accessTokenExpiresAt(),
				stored.accessTokenScopes());
		OAuth2RefreshToken refreshToken = stored.refreshTokenValue() != null
				? new OAuth2RefreshToken(stored.refreshTokenValue(), stored.refreshTokenIssuedAt())
				: null;
		return (T) new OAuth2AuthorizedClient(registration, stored.principalName(), accessToken, refreshToken);
	}

	@Override
	public void saveAuthorizedClient(OAuth2AuthorizedClient authorizedClient, Authentication principal) {
		Assert.notNull(authorizedClient, "authorizedClient cannot be null");
		Assert.notNull(principal, "principal cannot be null");
		String registrationId = authorizedClient.getClientRegistration().getRegistrationId();
		String principalName = principal.getName();
		OAuth2AccessToken access = authorizedClient.getAccessToken();
		OAuth2RefreshToken refresh = authorizedClient.getRefreshToken();
		StoredAuthorizedClient stored = new StoredAuthorizedClient(
				registrationId,
				principalName,
				access.getTokenValue(),
				access.getIssuedAt(),
				access.getExpiresAt(),
				access.getScopes() != null ? Set.copyOf(access.getScopes()) : Set.of(),
				refresh != null ? refresh.getTokenValue() : null,
				refresh != null ? refresh.getIssuedAt() : null);
		String json = this.jsonMapper.writeValueAsString(stored);
		this.redisTemplate.opsForValue().set(key(registrationId, principalName), json);
	}

	@Override
	public void removeAuthorizedClient(String clientRegistrationId, String principalName) {
		Assert.hasText(clientRegistrationId, "clientRegistrationId cannot be empty");
		Assert.hasText(principalName, "principalName cannot be empty");
		this.redisTemplate.delete(key(clientRegistrationId, principalName));
	}

	private static String key(String clientRegistrationId, String principalName) {
		return KEY_PREFIX + clientRegistrationId + ":" + principalName;
	}

	record StoredAuthorizedClient(
			String registrationId,
			String principalName,
			String accessTokenValue,
			@Nullable Instant accessTokenIssuedAt,
			@Nullable Instant accessTokenExpiresAt,
			Set<String> accessTokenScopes,
			@Nullable String refreshTokenValue,
			@Nullable Instant refreshTokenIssuedAt) {
	}

}
