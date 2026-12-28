package io.github.mariusforreal.repo_pulse.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings for the upstream GitHub REST API client.
 *
 * @param baseUrl        API root, overridable so tests can point at a stub server
 * @param token          optional token; anonymous calls are limited to 60 requests/hour per IP
 * @param connectTimeout how long to wait to open a connection
 * @param readTimeout    how long to wait for a response once connected
 */
@ConfigurationProperties(prefix = "repopulse.github")
public record GitHubProperties(
		@DefaultValue("https://api.github.com") String baseUrl,
		String token,
		@DefaultValue("2s") Duration connectTimeout,
		@DefaultValue("5s") Duration readTimeout) {
}
