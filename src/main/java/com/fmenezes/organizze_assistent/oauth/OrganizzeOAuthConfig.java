package com.fmenezes.organizze_assistent.oauth;

import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springaicommunity.mcp.security.client.sync.oauth2.registration.McpClientRegistrationRepository;
import org.springframework.ai.mcp.customizer.McpClientCustomizer;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcOperations;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.oauth2.client.AuthorizedClientServiceOAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.JdbcOAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientProvider;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientProviderBuilder;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.DefaultOAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestCustomizers;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestRedirectFilter;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizedClientRepository;
import org.springframework.security.web.SecurityFilterChain;
import tools.jackson.databind.json.JsonMapper;

@Configuration
@EnableWebSecurity
@EnableConfigurationProperties(OrganizzeOAuthProperties.class)
public class OrganizzeOAuthConfig {

	@Bean
	McpClientRegistrationRepository mcpClientRegistrationRepository(
			JdbcOperations jdbcOperations, JsonMapper jsonMapper) {
		return new JdbcMcpClientRegistrationRepository(jdbcOperations, jsonMapper);
	}

	@Bean
	OAuth2AuthorizedClientService oauth2AuthorizedClientService(
			JdbcOperations jdbcOperations,
			ClientRegistrationRepository clientRegistrationRepository) {
		return new JdbcOAuth2AuthorizedClientService(jdbcOperations, clientRegistrationRepository);
	}

	@Bean
	OAuth2AuthorizedClientRepository oauth2AuthorizedClientRepository(
			OAuth2AuthorizedClientService authorizedClientService,
			OrganizzeOAuthProperties properties) {
		String principalName = properties.getPrincipalName();
		return new OAuth2AuthorizedClientRepository() {
			@Override
			public <T extends OAuth2AuthorizedClient> T loadAuthorizedClient(
					String clientRegistrationId, Authentication principal, HttpServletRequest request) {
				return authorizedClientService.loadAuthorizedClient(clientRegistrationId, principalName);
			}

			@Override
			public void saveAuthorizedClient(
					OAuth2AuthorizedClient authorizedClient, Authentication principal,
					HttpServletRequest request, HttpServletResponse response) {
				Authentication fixedPrincipal = new AnonymousAuthenticationToken(
						"organizze-mcp", principalName, AuthorityUtils.createAuthorityList("ROLE_MCP_CLIENT"));
				authorizedClientService.saveAuthorizedClient(authorizedClient, fixedPrincipal);
			}

			@Override
			public void removeAuthorizedClient(
					String clientRegistrationId, Authentication principal,
					HttpServletRequest request, HttpServletResponse response) {
				authorizedClientService.removeAuthorizedClient(clientRegistrationId, principalName);
			}
		};
	}

	@Bean
	OAuth2AuthorizedClientManager authorizedClientManager(
			ClientRegistrationRepository clientRegistrationRepository,
			OAuth2AuthorizedClientService authorizedClientService) {
		OAuth2AuthorizedClientProvider provider = OAuth2AuthorizedClientProviderBuilder.builder()
			.refreshToken()
			.build();
		var manager = new AuthorizedClientServiceOAuth2AuthorizedClientManager(
				clientRegistrationRepository, authorizedClientService);
		manager.setAuthorizedClientProvider(provider);
		return manager;
	}

	@Bean
	McpClientCustomizer<HttpClientStreamableHttpTransport.Builder> organizzeMcpTransportCustomizer(
			OAuth2AuthorizedClientManager authorizedClientManager,
			ClientRegistrationRepository clientRegistrationRepository,
			OrganizzeOAuthProperties properties) {
		return (name, transport) -> {
			if (properties.getRegistrationId().equals(name)) {
				transport.httpRequestCustomizer(new FixedPrincipalMcpHttpRequestCustomizer(
						authorizedClientManager,
						clientRegistrationRepository,
						properties.getRegistrationId(),
						properties.getPrincipalName()));
			}
		};
	}

	@Bean
	SecurityFilterChain securityFilterChain(
			HttpSecurity http,
			ClientRegistrationRepository clientRegistrationRepository,
			OAuth2AuthorizedClientRepository authorizedClientRepository) throws Exception {
		var authorizationRequestResolver = new DefaultOAuth2AuthorizationRequestResolver(
				clientRegistrationRepository,
				OAuth2AuthorizationRequestRedirectFilter.DEFAULT_AUTHORIZATION_REQUEST_BASE_URI);
		authorizationRequestResolver.setAuthorizationRequestCustomizer(OAuth2AuthorizationRequestCustomizers.withPkce());

		return http
			.csrf(AbstractHttpConfigurer::disable)
			.authorizeHttpRequests(auth -> auth.anyRequest().permitAll())
			.oauth2Client(oauth2 -> oauth2
				.authorizedClientRepository(authorizedClientRepository)
				.authorizationCodeGrant(grant -> grant
					.authorizationRequestResolver(authorizationRequestResolver)))
			.build();
	}

}
