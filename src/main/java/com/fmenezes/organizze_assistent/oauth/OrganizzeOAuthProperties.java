package com.fmenezes.organizze_assistent.oauth;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "organizze.oauth")
public class OrganizzeOAuthProperties {

	/**
	 * OAuth2 client registration ID (matches spring.ai.mcp.client.streamable-http.connections.*).
	 */
	private String registrationId = "organizze";

	/**
	 * Organizze remote MCP server URL.
	 */
	private String mcpServerUrl = "https://mcp.organizze.com.br/mcp";

	/**
	 * Client name sent during Dynamic Client Registration (DCR).
	 */
	private String clientName = "organizze-assistent";

	/**
	 * Redirect URI registered with Organizze during DCR.
	 */
	private String redirectUri = "http://localhost:8080/login/oauth2/code/organizze";

	/**
	 * OAuth scopes requested from Organizze.
	 */
	private List<String> scopes = List.of("organizze.write.safe");

	/**
	 * Principal name under which the single authorized client is stored and refreshed.
	 * Matches Spring Security's default anonymous principal for open callback routes.
	 */
	private String principalName = "anonymousUser";

	public String getRegistrationId() {
		return registrationId;
	}

	public void setRegistrationId(String registrationId) {
		this.registrationId = registrationId;
	}

	public String getMcpServerUrl() {
		return mcpServerUrl;
	}

	public void setMcpServerUrl(String mcpServerUrl) {
		this.mcpServerUrl = mcpServerUrl;
	}

	public String getClientName() {
		return clientName;
	}

	public void setClientName(String clientName) {
		this.clientName = clientName;
	}

	public String getRedirectUri() {
		return redirectUri;
	}

	public void setRedirectUri(String redirectUri) {
		this.redirectUri = redirectUri;
	}

	public List<String> getScopes() {
		return scopes;
	}

	public void setScopes(List<String> scopes) {
		this.scopes = scopes;
	}

	public String getPrincipalName() {
		return principalName;
	}

	public void setPrincipalName(String principalName) {
		this.principalName = principalName;
	}

}
