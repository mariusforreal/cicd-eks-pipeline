package io.github.mariusforreal.repo_pulse.model;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * What the API returns for a repository: the raw numbers plus a few derived insights.
 *
 * @param healthScore 0 to 100 heuristic combining activity, community and hygiene
 * @param activity    one of ACTIVE, SLOWING, DORMANT or ARCHIVED
 */
public record RepoSummary(
		String fullName,
		String description,
		String url,
		String primaryLanguage,
		long stars,
		long forks,
		long openIssues,
		long watchers,
		String license,
		List<String> topics,
		Instant createdAt,
		Instant lastPushAt,
		long daysSinceLastPush,
		String activity,
		int healthScore,
		List<LanguageShare> languages,
		Instant fetchedAt) {

	/** One language and its percentage of the repository's code. */
	public record LanguageShare(String name, long bytes, double percent) {
	}

	public Map<String, Object> asLogFields() {
		return Map.of("repo", fullName, "stars", stars, "health", healthScore, "activity", activity);
	}
}
