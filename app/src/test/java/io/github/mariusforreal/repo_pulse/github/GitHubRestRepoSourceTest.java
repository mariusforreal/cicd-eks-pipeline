package io.github.mariusforreal.repo_pulse.github;

import static io.github.mariusforreal.repo_pulse.github.StubGitHubServer.REPO_JSON;
import static io.github.mariusforreal.repo_pulse.github.StubGitHubServer.isLanguages;
import static io.github.mariusforreal.repo_pulse.github.StubGitHubServer.reply;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.github.mariusforreal.repo_pulse.config.AppConfig;
import io.github.mariusforreal.repo_pulse.config.GitHubProperties;

class GitHubRestRepoSourceTest {

	private StubGitHubServer stub;

	@BeforeEach
	void start() throws IOException {
		stub = new StubGitHubServer();
	}

	@AfterEach
	void stop() {
		stub.close();
	}

	private GitHubRestRepoSource source() {
		return stub.source(null, Duration.ofSeconds(2));
	}

	@Test
	void fetchesRepositoryAndLanguages() {
		stub.responder = exchange -> {
			if (isLanguages(exchange)) {
				reply(exchange, 200, "{\"Java\":900,\"Shell\":100}");
			} else {
				reply(exchange, 200, REPO_JSON);
			}
		};
		RepoDetails details = source().fetch("octo", "demo");

		assertEquals("octo/demo", details.repo().fullName());
		assertEquals(42, details.repo().stars());
		assertEquals("MIT", details.repo().license().spdxId());
		assertNotNull(details.repo().pushedAt());
		assertEquals(900L, details.languages().get("Java"));
	}

	@Test
	void sendsBearerTokenOnlyWhenConfigured() {
		stub.responder = exchange -> reply(exchange, 200, isLanguages(exchange) ? "{}" : REPO_JSON);

		stub.source("s3cret", Duration.ofSeconds(2)).fetch("octo", "demo");
		assertEquals("Bearer s3cret", stub.lastAuthorization.get());

		stub.lastAuthorization.set("untouched");
		stub.source("", Duration.ofSeconds(2)).fetch("octo", "demo");
		assertNull(stub.lastAuthorization.get());
	}

	@Test
	void notFoundBecomesRepoNotFound() {
		stub.responder = exchange -> reply(exchange, 404, "{\"message\":\"Not Found\"}");
		RepoNotFoundException ex = assertThrows(RepoNotFoundException.class, () -> source().fetch("octo", "nope"));
		assertTrue(ex.getMessage().contains("octo/nope"));
	}

	@Test
	void rateLimitWith403AndZeroRemainingBecomesRateLimited() {
		stub.responder = exchange -> reply(exchange, 403, "{}", "X-RateLimit-Remaining", "0", "Retry-After", "42");
		RateLimitedException ex = assertThrows(RateLimitedException.class, () -> source().fetch("octo", "demo"));
		assertEquals(Duration.ofSeconds(42), ex.getRetryAfter());
	}

	@Test
	void status429UsesTheResetHeaderWhenThereIsNoRetryAfter() {
		long reset = Instant.now().plusSeconds(90).getEpochSecond();
		stub.responder = exchange -> reply(exchange, 429, "{}", "X-RateLimit-Reset", String.valueOf(reset));
		RateLimitedException ex = assertThrows(RateLimitedException.class, () -> source().fetch("octo", "demo"));
		assertTrue(ex.getRetryAfter().toSeconds() > 60 && ex.getRetryAfter().toSeconds() <= 90);
	}

	@Test
	void aResetTimeInThePastWaitsOneSecond() {
		long reset = Instant.now().minusSeconds(30).getEpochSecond();
		stub.responder = exchange -> reply(exchange, 429, "{}", "X-RateLimit-Reset", String.valueOf(reset));
		RateLimitedException ex = assertThrows(RateLimitedException.class, () -> source().fetch("octo", "demo"));
		assertEquals(Duration.ofSeconds(1), ex.getRetryAfter());
	}

	@Test
	void unparseableRateLimitHeadersFallBackToOneMinute() {
		stub.responder = exchange -> reply(exchange, 429, "{}", "Retry-After", "soon", "X-RateLimit-Reset", "later");
		RateLimitedException ex = assertThrows(RateLimitedException.class, () -> source().fetch("octo", "demo"));
		assertEquals(Duration.ofMinutes(1), ex.getRetryAfter());
	}

	@Test
	void forbiddenWithRemainingQuotaIsAnUpstreamError() {
		stub.responder = exchange -> reply(exchange, 403, "{}", "X-RateLimit-Remaining", "10");
		assertThrows(UpstreamException.class, () -> source().fetch("octo", "demo"));
	}

	@Test
	void serverErrorsBecomeUpstreamErrors() {
		stub.responder = exchange -> reply(exchange, 500, "{\"message\":\"boom\"}");
		UpstreamException ex = assertThrows(UpstreamException.class, () -> source().fetch("octo", "demo"));
		assertTrue(ex.getMessage().contains("500"));
	}


	@Test
	void aSlowUpstreamTimesOutInsteadOfHanging() {
		stub.responder = exchange -> {
			try {
				Thread.sleep(1500);
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
			reply(exchange, 200, REPO_JSON);
		};
		GitHubRestRepoSource impatient = stub.source(null, Duration.ofMillis(300));
		long start = System.nanoTime();
		assertThrows(UpstreamException.class, () -> impatient.fetch("octo", "demo"));
		long elapsedMillis = (System.nanoTime() - start) / 1_000_000;
		assertTrue(elapsedMillis < 1400, "should give up after the read timeout, took " + elapsedMillis + "ms");
	}

	@Test
	void anUnreachableUpstreamBecomesAnUpstreamError() {
		GitHubProperties props = new GitHubProperties("http://127.0.0.1:1", null, Duration.ofMillis(300),
				Duration.ofMillis(300));
		GitHubRestRepoSource unreachable = new GitHubRestRepoSource(new AppConfig().githubRestClient(props));
		assertThrows(UpstreamException.class, () -> unreachable.fetch("octo", "demo"));
	}

	@Test
	void emptyBodyIsRejected() {
		stub.responder = exchange -> reply(exchange, 200, "");
		assertThrows(UpstreamException.class, () -> source().fetch("octo", "demo"));
	}

	@Test
	void missingLanguageBodyIsTreatedAsNoLanguages() {
		stub.responder = exchange -> {
			if (isLanguages(exchange)) {
				reply(exchange, 200, "");
			} else {
				reply(exchange, 200, REPO_JSON);
			}
		};
		assertTrue(source().fetch("octo", "demo").languages().isEmpty());
	}

}
