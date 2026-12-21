package com.fmenezes.organizze_assistent.oauth;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.OAuth2RefreshToken;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RedisOAuthStoreTest {

	private Map<String, String> backingMap;

	private StringRedisTemplate redisTemplate;

	private JsonMapper jsonMapper;

	@BeforeEach
	@SuppressWarnings("unchecked")
	void setUp() {
		this.backingMap = new HashMap<>();
		this.redisTemplate = mock(StringRedisTemplate.class);
		ValueOperations<String, String> valueOps = mock(ValueOperations.class);
		when(this.redisTemplate.opsForValue()).thenReturn(valueOps);
		doAnswer(inv -> {
			this.backingMap.put(inv.getArgument(0), inv.getArgument(1));
			return null;
		}).when(valueOps).set(anyString(), anyString());
		when(valueOps.get(anyString())).thenAnswer(inv -> this.backingMap.get(inv.getArgument(0)));
		when(this.redisTemplate.delete(anyString()))
			.thenAnswer(inv -> this.backingMap.remove(inv.getArgument(0)) != null);
		this.jsonMapper = JsonMapper.builder().build();
	}

	@Test
	void persistsUpdatesAndReadsClientRegistration() {
		var repo = new RedisMcpClientRegistrationRepository(this.redisTemplate, this.jsonMapper);
		ClientRegistration reg = ClientRegistration.withRegistrationId("organizze")
			.clientId("client-123")
			.clientSecret("secret-456")
			.clientAuthenticationMethod(ClientAuthenticationMethod.NONE)
			.authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
			.redirectUri("http://localhost:8080/login/oauth2/code/organizze")
			.scope("organizze.write.safe")
			.clientName("organizze-assistent")
			.authorizationUri("https://mcp.organizze.com.br/oauth/authorize")
			.tokenUri("https://mcp.organizze.com.br/oauth/token")
			.build();

		repo.addClientRegistration(reg, "https://mcp.organizze.com.br/mcp");

		ClientRegistration loaded = repo.findByRegistrationId("organizze");
		assertNotNull(loaded);
		assertEquals("client-123", loaded.getClientId());
		assertEquals("secret-456", loaded.getClientSecret());
		assertEquals("organizze-assistent", loaded.getClientName());
		assertEquals("https://mcp.organizze.com.br/mcp", repo.findResourceIdByRegistrationId("organizze"));

		repo.updateClientRegistration("organizze", builder -> builder.scope("organizze.read", "organizze.write.safe"));
		ClientRegistration updated = repo.findByRegistrationId("organizze");
		assertNotNull(updated);
		assertEquals(Set.of("organizze.read", "organizze.write.safe"), updated.getScopes());
	}

	@Test
	void persistsLoadsAndRemovesAuthorizedClient() {
		var regRepo = new RedisMcpClientRegistrationRepository(this.redisTemplate, this.jsonMapper);
		ClientRegistration reg = ClientRegistration.withRegistrationId("organizze")
			.clientId("client-123")
			.clientAuthenticationMethod(ClientAuthenticationMethod.NONE)
			.authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
			.redirectUri("http://localhost:8080/login/oauth2/code/organizze")
			.scope("organizze.write.safe")
			.authorizationUri("https://mcp.organizze.com.br/oauth/authorize")
			.tokenUri("https://mcp.organizze.com.br/oauth/token")
			.build();
		regRepo.addClientRegistration(reg, "https://mcp.organizze.com.br/mcp");

		var service = new RedisOAuth2AuthorizedClientService(this.redisTemplate, regRepo, this.jsonMapper);
		var principal = new AnonymousAuthenticationToken(
				"organizze-mcp", "anonymousUser", AuthorityUtils.createAuthorityList("ROLE_MCP_CLIENT"));
		Instant now = Instant.parse("2026-12-21T18:00:00Z");
		OAuth2AuthorizedClient client = new OAuth2AuthorizedClient(
				reg,
				"anonymousUser",
				new OAuth2AccessToken(OAuth2AccessToken.TokenType.BEARER, "access-tok",
						now, now.plusSeconds(3600), Set.of("organizze.write.safe")),
				new OAuth2RefreshToken("refresh-tok", now));

		service.saveAuthorizedClient(client, principal);

		OAuth2AuthorizedClient loaded = service.loadAuthorizedClient("organizze", "anonymousUser");
		assertNotNull(loaded);
		assertEquals("anonymousUser", loaded.getPrincipalName());
		assertEquals("access-tok", loaded.getAccessToken().getTokenValue());
		assertNotNull(loaded.getRefreshToken());
		assertEquals("refresh-tok", loaded.getRefreshToken().getTokenValue());
		assertEquals(Set.of("organizze.write.safe"), loaded.getAccessToken().getScopes());

		service.removeAuthorizedClient("organizze", "anonymousUser");
		assertNull(service.loadAuthorizedClient("organizze", "anonymousUser"));
	}

}
