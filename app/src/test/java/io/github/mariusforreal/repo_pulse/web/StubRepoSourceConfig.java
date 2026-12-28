package io.github.mariusforreal.repo_pulse.web;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import io.github.mariusforreal.repo_pulse.github.GitHubRepo;
import io.github.mariusforreal.repo_pulse.github.RateLimitedException;
import io.github.mariusforreal.repo_pulse.github.RepoDetails;
import io.github.mariusforreal.repo_pulse.github.RepoNotFoundException;
import io.github.mariusforreal.repo_pulse.github.RepoSource;
import io.github.mariusforreal.repo_pulse.github.UpstreamException;

/** A repository source whose behaviour is chosen by the repository name, so each failure mode can be tested. */
@TestConfiguration
class StubRepoSourceConfig {

	@Bean
	@Primary
	RepoSource stubSource() {
		return (owner, name) -> {
			switch (name) {
				case "missing" -> throw new RepoNotFoundException(owner, name);
				case "limited" -> throw new RateLimitedException(Duration.ofSeconds(30));
				case "broken" -> throw new UpstreamException("GitHub responded with HTTP 500 secret-detail");
				case "crash" -> throw new IllegalStateException("internal secret detail");
				default -> {
					GitHubRepo repo = new GitHubRepo(owner + "/" + name, "A demo repository",
							"https://github.com/" + owner + "/" + name, "Java", 1200, 300, 12, 40,
							new GitHubRepo.License("MIT", "MIT License"), List.of("demo", "java"),
							Instant.parse("2020-01-01T00:00:00Z"), Instant.now().minusSeconds(86_400), false, false);
					return new RepoDetails(repo, Map.of("Java", 800L, "Shell", 200L));
				}
			}
		};
	}

}
