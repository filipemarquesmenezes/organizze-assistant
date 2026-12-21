package com.fmenezes.organizze_assistent.oauth;

import java.net.URI;
import java.net.http.HttpRequest;

import io.modelcontextprotocol.client.transport.customizer.McpSyncHttpClientRequestCustomizer;
import io.modelcontextprotocol.common.McpTransportContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.oauth2.client.OAuth2AuthorizeRequest;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;

/**
 * Attaches the single stored Organizze OAuth2 Bearer token to outgoing MCP requests,
 * refreshing it automatically via {@code refresh_token} when expired. Works for
 * unauthenticated incoming internet requests with no browser session.
 */
public class FixedPrincipalMcpHttpRequestCustomizer implements McpSyncHttpClientRequestCustomizer {

	private static final Logger log = LoggerFactory.getLogger(FixedPrincipalMcpHttpRequestCustomizer.class);

	private final OAuth2AuthorizedClientManager authorizedClientManager;

	private final ClientRegistrationRepository clientRegistrationRepository;

	private final String registrationId;

	private final Authentication principal;

	public FixedPrincipalMcpHttpRequestCustomizer(
			OAuth2AuthorizedClientManager authorizedClientManager,
			ClientRegistrationRepository clientRegistrationRepository,
			String registrationId,
			String principalName) {
		this.authorizedClientManager = authorizedClientManager;
		this.clientRegistrationRepository = clientRegistrationRepository;
		this.registrationId = registrationId;
		this.principal = new AnonymousAuthenticationToken(
				"organizze-mcp",
				principalName,
				AuthorityUtils.createAuthorityList("ROLE_MCP_CLIENT"));
	}

	@Override
	public void customize(HttpRequest.Builder builder, String method, URI endpoint, String body,
			McpTransportContext context) {
		if (this.clientRegistrationRepository.findByRegistrationId(this.registrationId) == null) {
			throw new IllegalStateException(
					"Organizze OAuth client is not registered yet. Open GET /oauth/organizze/connect in a browser to authorize.");
		}

		OAuth2AuthorizeRequest authorizeRequest = OAuth2AuthorizeRequest
			.withClientRegistrationId(this.registrationId)
			.principal(this.principal)
			.build();

		OAuth2AuthorizedClient authorizedClient = this.authorizedClientManager.authorize(authorizeRequest);
		if (authorizedClient == null) {
			throw new IllegalStateException(
					"Organizze MCP is not authorized yet. Open GET /oauth/organizze/connect in a browser to authorize.");
		}

		log.debug("Attaching Organizze Bearer token to {} {}", method, endpoint);
		builder.header(HttpHeaders.AUTHORIZATION, "Bearer " + authorizedClient.getAccessToken().getTokenValue());
	}

}
