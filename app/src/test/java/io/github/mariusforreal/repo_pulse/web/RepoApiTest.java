package io.github.mariusforreal.repo_pulse.web;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(properties = "repopulse.rate-limit.per-minute=1000")
@AutoConfigureMockMvc
@Import(StubRepoSourceConfig.class)
class RepoApiTest {

	@Autowired
	MockMvc mvc;

	@Autowired
	CacheManager cacheManager;

	@BeforeEach
	void clearCache() {
		cacheManager.getCacheNames().forEach(n -> cacheManager.getCache(n).clear());
	}

	@Test
	void returnsASummaryForAValidRepository() throws Exception {
		mvc.perform(get("/api/v1/repos/octo/demo"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.fullName", equalTo("octo/demo")))
				.andExpect(jsonPath("$.stars", equalTo(1200)))
				.andExpect(jsonPath("$.activity", equalTo("ACTIVE")))
				.andExpect(jsonPath("$.license", equalTo("MIT")))
				.andExpect(jsonPath("$.languages[0].name", equalTo("Java")))
				.andExpect(jsonPath("$.languages[0].percent", equalTo(80.0)))
				.andExpect(jsonPath("$.healthScore").isNumber());
	}

	@Test
	void unknownRepositoryIsA404Problem() throws Exception {
		mvc.perform(get("/api/v1/repos/octo/missing"))
				.andExpect(status().isNotFound())
				.andExpect(content().contentTypeCompatibleWith("application/problem+json"))
				.andExpect(jsonPath("$.title", equalTo("Repository not found")))
				.andExpect(jsonPath("$.type", containsString("repo-not-found")));
	}

	@Test
	void upstreamRateLimitIsA429WithRetryAfter() throws Exception {
		mvc.perform(get("/api/v1/repos/octo/limited"))
				.andExpect(status().isTooManyRequests())
				.andExpect(header().string("Retry-After", "30"))
				.andExpect(jsonPath("$.type", containsString("rate-limited")));
	}

	@Test
	void upstreamFailureIsA502AndLeaksNoInternalDetail() throws Exception {
		mvc.perform(get("/api/v1/repos/octo/broken"))
				.andExpect(status().isBadGateway())
				.andExpect(content().string(not(containsString("secret-detail"))))
				.andExpect(jsonPath("$.type", containsString("upstream-unavailable")));
	}

	@Test
	void unexpectedErrorsAreA500AndLeakNothing() throws Exception {
		mvc.perform(get("/api/v1/repos/octo/crash"))
				.andExpect(status().isInternalServerError())
				.andExpect(content().string(not(containsString("secret detail"))))
				.andExpect(content().string(not(containsString("IllegalStateException"))))
				.andExpect(jsonPath("$.title", equalTo("Internal error")));
	}

	@Test
	void invalidOwnerIsRejectedBeforeAnyLookup() throws Exception {
		mvc.perform(get("/api/v1/repos/-bad-/demo"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.type", containsString("invalid-request")));
		mvc.perform(get("/api/v1/repos/bad--double/demo")).andExpect(status().isBadRequest());
	}

	@Test
	void invalidRepositoryNameIsRejected() throws Exception {
		mvc.perform(get("/api/v1/repos/octo/bad name")).andExpect(status().isBadRequest());
		mvc.perform(get("/api/v1/repos/octo/bad$name")).andExpect(status().isBadRequest());
	}

	@Test
	void dotSegmentsAreRejected() throws Exception {
		mvc.perform(get("/api/v1/repos/octo/..")).andExpect(status().is4xxClientError());
	}

	@Test
	void overlongOwnerIsRejected() throws Exception {
		mvc.perform(get("/api/v1/repos/" + "a".repeat(40) + "/demo")).andExpect(status().isBadRequest());
	}

}
