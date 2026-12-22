package com.fmenezes.organizze_assistent;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication(
		excludeName = "org.springaicommunity.mcp.security.client.boot.HttpClientStreamableHttpTransportAutoConfiguration")
public class OrganizzeAssistantApplication {

	static void main(String[] args) {
		SpringApplication.run(OrganizzeAssistantApplication.class, args);
	}

}
