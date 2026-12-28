package io.github.mariusforreal.repo_pulse.github;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** Reads repository data from the public GitHub REST API. */
@Component
public class GitHubRestRepoSource implements RepoSource {

	private static final Duration DEFAULT_RETRY_AFTER = Duration.ofMinutes(1);

	private final RestClient client;

	public GitHubRestRepoSource(RestClient githubRestClient) {
		this.client = githubRestClient;
	}

	@Override
	public RepoDetails fetch(String owner, String name) {
		GitHubRepo repo = get("/repos/{owner}/{name}", GitHubRepo.class, owner, name);
		if (repo == null) {
			throw new UpstreamException("GitHub returned an empty response");
		}
		return new RepoDetails(repo, fetchLanguages(owner, name));
	}

	private Map<String, Long> fetchLanguages(String owner, String name) {
		Map<String, Long> languages = get("/repos/{owner}/{name}/languages",
				new ParameterizedTypeReference<LinkedHashMap<String, Long>>() {
				}, owner, name);
		return languages == null ? Map.of() : languages;
	}

	private <T> T get(String path, Class<T> type, Object... uriVariables) {
		try {
			return client.get().uri(path, uriVariables).retrieve()
					.onStatus(HttpStatusCode::isError, (request, response) -> {
						throw translate(response.getStatusCode(), response.getHeaders(), uriVariables);
					})
					.body(type);
		} catch (RestClientException ex) {
			throw new UpstreamException("Could not reach the GitHub API", ex);
		}
	}

	private <T> T get(String path, ParameterizedTypeReference<T> type, Object... uriVariables) {
		try {
			return client.get().uri(path, uriVariables).retrieve()
					.onStatus(HttpStatusCode::isError, (request, response) -> {
						throw translate(response.getStatusCode(), response.getHeaders(), uriVariables);
					})
					.body(type);
		} catch (RestClientException ex) {
			throw new UpstreamException("Could not reach the GitHub API", ex);
		}
	}

	static RuntimeException translate(HttpStatusCode status, HttpHeaders headers, Object[] uriVariables) {
		int code = status.value();
		if (code == 404) {
			return new RepoNotFoundException(String.valueOf(uriVariables[0]), String.valueOf(uriVariables[1]));
		}
		boolean limited = code == 429 || (code == 403 && "0".equals(headers.getFirst("X-RateLimit-Remaining")));
		if (limited) {
			return new RateLimitedException(retryAfter(headers));
		}
		return new UpstreamException("GitHub responded with HTTP " + code);
	}

	private static Duration retryAfter(HttpHeaders headers) {
		String retryAfter = headers.getFirst(HttpHeaders.RETRY_AFTER);
		if (retryAfter != null) {
			try {
				return Duration.ofSeconds(Math.max(1, Long.parseLong(retryAfter.trim())));
			} catch (NumberFormatException ignored) {
				// fall through to the reset header
			}
		}
		String reset = headers.getFirst("X-RateLimit-Reset");
		if (reset != null) {
			try {
				Duration wait = Duration.between(Instant.now(), Instant.ofEpochSecond(Long.parseLong(reset.trim())));
				return wait.isNegative() || wait.isZero() ? Duration.ofSeconds(1) : wait;
			} catch (NumberFormatException ignored) {
				// fall through to the default
			}
		}
		return DEFAULT_RETRY_AFTER;
	}

}
