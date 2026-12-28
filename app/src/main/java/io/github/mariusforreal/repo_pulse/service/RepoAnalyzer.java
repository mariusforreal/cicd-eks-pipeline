package io.github.mariusforreal.repo_pulse.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

import io.github.mariusforreal.repo_pulse.github.GitHubRepo;
import io.github.mariusforreal.repo_pulse.github.RepoDetails;
import io.github.mariusforreal.repo_pulse.model.RepoSummary;
import io.github.mariusforreal.repo_pulse.model.RepoSummary.LanguageShare;

/** Pure logic that turns raw GitHub data into insights. No I/O, so it is trivially testable. */
@Component
public class RepoAnalyzer {

	private final Clock clock;

	public RepoAnalyzer(Clock clock) {
		this.clock = clock;
	}

	public RepoSummary analyze(RepoDetails details) {
		GitHubRepo repo = details.repo();
		Instant now = clock.instant();
		long daysSincePush = repo.pushedAt() == null ? Long.MAX_VALUE
				: Math.max(0, Duration.between(repo.pushedAt(), now).toDays());
		String activity = activity(repo.archived(), daysSincePush);

		return new RepoSummary(
				repo.fullName(),
				repo.description(),
				repo.htmlUrl(),
				repo.language(),
				repo.stars(),
				repo.forks(),
				repo.openIssues(),
				repo.watchers(),
				repo.license() == null ? null : repo.license().spdxId(),
				repo.topics() == null ? List.of() : List.copyOf(repo.topics()),
				repo.createdAt(),
				repo.pushedAt(),
				daysSincePush == Long.MAX_VALUE ? -1 : daysSincePush,
				activity,
				healthScore(repo, daysSincePush),
				languageShares(details.languages()),
				now);
	}

	static String activity(boolean archived, long daysSincePush) {
		if (archived) {
			return "ARCHIVED";
		}
		if (daysSincePush <= 30) {
			return "ACTIVE";
		}
		if (daysSincePush <= 180) {
			return "SLOWING";
		}
		return "DORMANT";
	}

	/**
	 * A transparent 0-100 heuristic, not a scientific measure:
	 * up to 40 for recent activity, 30 for community (stars and forks, log-scaled),
	 * 15 for having a licence, 15 for having a description and topics.
	 */
	static int healthScore(GitHubRepo repo, long daysSincePush) {
		double score = 0;

		if (repo.archived()) {
			score += 0;
		} else if (daysSincePush <= 30) {
			score += 40;
		} else if (daysSincePush <= 90) {
			score += 30;
		} else if (daysSincePush <= 180) {
			score += 20;
		} else if (daysSincePush <= 365) {
			score += 10;
		}

		double community = Math.log10(1 + repo.stars()) * 4 + Math.log10(1 + repo.forks()) * 3.5;
		score += Math.min(30, community);

		if (repo.license() != null && repo.license().spdxId() != null
				&& !"NOASSERTION".equals(repo.license().spdxId())) {
			score += 15;
		}
		if (repo.description() != null && !repo.description().isBlank()) {
			score += 8;
		}
		if (repo.topics() != null && !repo.topics().isEmpty()) {
			score += 7;
		}
		return (int) Math.round(Math.min(100, score));
	}

	static List<LanguageShare> languageShares(Map<String, Long> bytesByLanguage) {
		long total = bytesByLanguage.values().stream().mapToLong(Long::longValue).sum();
		if (total <= 0) {
			return List.of();
		}
		List<LanguageShare> shares = new ArrayList<>();
		bytesByLanguage.entrySet().stream()
				.sorted(Map.Entry.<String, Long>comparingByValue().reversed())
				.forEach(e -> shares.add(new LanguageShare(e.getKey(), e.getValue(),
						Math.round(e.getValue() * 1000.0 / total) / 10.0)));
		return List.copyOf(shares);
	}

}
