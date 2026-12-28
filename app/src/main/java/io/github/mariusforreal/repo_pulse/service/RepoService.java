package io.github.mariusforreal.repo_pulse.service;

import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

import io.github.mariusforreal.repo_pulse.github.RepoSource;
import io.github.mariusforreal.repo_pulse.model.RepoSummary;

/**
 * Looks up a repository and analyses it. Successful results are cached briefly so a popular
 * repository does not burn the GitHub rate limit; failures are never cached.
 */
@Service
public class RepoService {

	public static final String CACHE = "repoSummaries";

	private final RepoSource source;
	private final RepoAnalyzer analyzer;

	public RepoService(RepoSource source, RepoAnalyzer analyzer) {
		this.source = source;
		this.analyzer = analyzer;
	}

	@Cacheable(cacheNames = CACHE, key = "#owner.toLowerCase() + '/' + #name.toLowerCase()")
	public RepoSummary summarize(String owner, String name) {
		return analyzer.analyze(source.fetch(owner, name));
	}

}
