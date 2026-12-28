package io.github.mariusforreal.repo_pulse.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import io.github.mariusforreal.repo_pulse.github.GitHubRepo;
import io.github.mariusforreal.repo_pulse.github.RepoDetails;
import io.github.mariusforreal.repo_pulse.github.RepoNotFoundException;
import io.github.mariusforreal.repo_pulse.github.RepoSource;
import io.github.mariusforreal.repo_pulse.model.RepoSummary;

@SpringBootTest
class RepoServiceCacheTest {

	static final AtomicInteger CALLS = new AtomicInteger();

	@TestConfiguration
	static class StubSource {
		@Bean
		@Primary
		RepoSource stubSource() {
			return (owner, name) -> {
				CALLS.incrementAndGet();
				if (name.equals("missing")) {
					throw new RepoNotFoundException(owner, name);
				}
				GitHubRepo repo = new GitHubRepo(owner + "/" + name, "d", "https://github.com/" + owner + "/" + name,
						"Java", 1, 1, 0, 0, null, List.of(), Instant.parse("2020-01-01T00:00:00Z"), Instant.now(), false,
						false);
				return new RepoDetails(repo, Map.of("Java", 10L));
			};
		}
	}

	@Autowired
	RepoService service;

	@Autowired
	CacheManager cacheManager;

	@BeforeEach
	void reset() {
		CALLS.set(0);
		cacheManager.getCache(RepoService.CACHE).clear();
	}

	@Test
	void repeatedLookupsHitTheCacheRegardlessOfCase() {
		RepoSummary first = service.summarize("Octo", "Demo");
		RepoSummary second = service.summarize("octo", "demo");
		assertEquals(1, CALLS.get());
		assertSame(first, second);
	}

	@Test
	void differentRepositoriesAreCachedSeparately() {
		service.summarize("octo", "one");
		service.summarize("octo", "two");
		assertEquals(2, CALLS.get());
	}

	@Test
	void failuresAreNeverCached() {
		assertThrows(RepoNotFoundException.class, () -> service.summarize("octo", "missing"));
		assertThrows(RepoNotFoundException.class, () -> service.summarize("octo", "missing"));
		assertEquals(2, CALLS.get());
	}

}
