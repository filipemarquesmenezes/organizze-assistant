package com.fmenezes.organizze_assistent.oauth;

import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.Set;

import org.jspecify.annotations.Nullable;
import org.springaicommunity.mcp.security.client.sync.oauth2.registration.DynamicClientRegistrationRequest;
import org.springaicommunity.mcp.security.client.sync.oauth2.registration.McpClientRegistrationRepository;
import org.springaicommunity.mcp.security.client.sync.oauth2.registration.McpOAuth2DcrClientManager;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationResponseType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * One-time browser authorization and status endpoints for Organizze remote MCP.
 */
@RestController
public class OrganizzeOAuthController {

	private final McpOAuth2DcrClientManager dcrClientManager;

	private final McpClientRegistrationRepository registrationRepository;

	private final OAuth2AuthorizedClientService authorizedClientService;

	private final OrganizzeOAuthProperties properties;

	public OrganizzeOAuthController(
			McpOAuth2DcrClientManager dcrClientManager,
			McpClientRegistrationRepository registrationRepository,
			OAuth2AuthorizedClientService authorizedClientService,
			OrganizzeOAuthProperties properties) {
		this.dcrClientManager = dcrClientManager;
		this.registrationRepository = registrationRepository;
		this.authorizedClientService = authorizedClientService;
		this.properties = properties;
	}

	/**
	 * Performs Dynamic Client Registration against Organizze (if not already registered)
	 * and redirects the browser to start the OAuth 2.0 Authorization Code + PKCE flow.
	 */
	@GetMapping("/oauth/organizze/connect")
	public ResponseEntity<Void> connect() {
		String registrationId = this.properties.getRegistrationId();
		if (this.registrationRepository.findByRegistrationId(registrationId) == null) {
			DynamicClientRegistrationRequest request = DynamicClientRegistrationRequest.builder()
				.clientName(this.properties.getClientName())
				.redirectUris(List.of(this.properties.getRedirectUri()))
				.grantTypes(List.of(AuthorizationGrantType.AUTHORIZATION_CODE, AuthorizationGrantType.REFRESH_TOKEN))
				.responseTypes(List.of(OAuth2AuthorizationResponseType.CODE))
				.tokenEndpointAuthMethod(ClientAuthenticationMethod.NONE)
				.scope(this.properties.getScopes())
				.build();
			this.dcrClientManager.registerMcpClient(registrationId, this.properties.getMcpServerUrl(), request);
		}
		return ResponseEntity.status(HttpStatus.FOUND)
			.location(URI.create("/oauth2/authorization/" + registrationId))
			.build();
	}

	/**
	 * Returns current OAuth registration and token status without exposing secrets.
	 */
	@GetMapping("/oauth/organizze/status")
	public OAuthStatusResponse status() {
		String registrationId = this.properties.getRegistrationId();
		ClientRegistration registration = this.registrationRepository.findByRegistrationId(registrationId);
		OAuth2AuthorizedClient authorizedClient = this.authorizedClientService.loadAuthorizedClient(
				registrationId, this.properties.getPrincipalName());

		return new OAuthStatusResponse(
				registration != null,
				authorizedClient != null,
				this.properties.getPrincipalName(),
				authorizedClient != null && authorizedClient.getAccessToken().getScopes() != null
						? authorizedClient.getAccessToken().getScopes()
						: Set.of(),
				authorizedClient != null ? authorizedClient.getAccessToken().getExpiresAt() : null,
				authorizedClient != null && authorizedClient.getRefreshToken() != null);
	}

	/**
	 * Handles the post-grant redirect emitted by {@code OAuth2AuthorizationCodeGrantFilter}
	 * when no {@code SavedRequest} exists in the session (forwarding back to {@code /}
	 * with any OAuth error parameters preserved).
	 */
	@GetMapping("/login/oauth2/code/{registrationId}")
	public ResponseEntity<Void> oauthCallbackLanding(
			@PathVariable String registrationId,
			@RequestParam(required = false) String error,
			@RequestParam(name = "error_description", required = false) String errorDescription) {
		UriComponentsBuilder target = UriComponentsBuilder.fromPath("/");
		if (error != null) {
			target.queryParam("error", error);
			if (errorDescription != null) {
				target.queryParam("error_description", errorDescription);
			}
		}
		return ResponseEntity.status(HttpStatus.FOUND)
			.location(target.build().encode().toUri())
			.build();
	}

	public record OAuthStatusResponse(
			boolean registered,
			boolean authorized,
			String principalName,
			Set<String> scopes,
			@Nullable Instant tokenExpiresAt,
			boolean hasRefreshToken) {
	}

}
