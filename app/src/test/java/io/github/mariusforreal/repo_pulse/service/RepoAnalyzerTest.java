package io.github.mariusforreal.repo_pulse.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import io.github.mariusforreal.repo_pulse.github.GitHubRepo;
import io.github.mariusforreal.repo_pulse.github.RepoDetails;
import io.github.mariusforreal.repo_pulse.model.RepoSummary;

class RepoAnalyzerTest {

	private static final Instant NOW = Instant.parse("2026-12-28T12:00:00Z");
	private final RepoAnalyzer analyzer = new RepoAnalyzer(Clock.fixed(NOW, ZoneOffset.UTC));

	private static GitHubRepo repo(Instant pushedAt, boolean archived, long stars, long forks, String spdx,
			String description, List<String> topics) {
		GitHubRepo.License license = spdx == null ? null : new GitHubRepo.License(spdx, spdx);
		return new GitHubRepo("octo/demo", description, "https://github.com/octo/demo", "Java", stars, forks, 3, 7,
				license, topics, Instant.parse("2020-01-01T00:00:00Z"), pushedAt, archived, false);
	}

	private RepoSummary analyze(GitHubRepo repo, Map<String, Long> languages) {
		return analyzer.analyze(new RepoDetails(repo, languages));
	}

	@Test
	void recentlyPushedRepositoryIsActive() {
		RepoSummary summary = analyze(repo(NOW.minusSeconds(5 * 86_400L), false, 10, 1, "MIT", "d", List.of("x")), Map.of());
		assertEquals("ACTIVE", summary.activity());
		assertEquals(5, summary.daysSinceLastPush());
	}

	@Test
	void activityBandsFollowTheDaysSinceLastPush() {
		assertEquals("ACTIVE", RepoAnalyzer.activity(false, 30));
		assertEquals("SLOWING", RepoAnalyzer.activity(false, 31));
		assertEquals("SLOWING", RepoAnalyzer.activity(false, 180));
		assertEquals("DORMANT", RepoAnalyzer.activity(false, 181));
		assertEquals("ARCHIVED", RepoAnalyzer.activity(true, 1));
	}

	@Test
	void repositoryThatWasNeverPushedIsDormantWithUnknownAge() {
		RepoSummary summary = analyze(repo(null, false, 0, 0, null, null, null), Map.of());
		assertEquals("DORMANT", summary.activity());
		assertEquals(-1, summary.daysSinceLastPush());
		assertNull(summary.license());
		assertTrue(summary.topics().isEmpty());
	}

	@Test
	void futureTimestampIsClampedToZeroDays() {
		RepoSummary summary = analyze(repo(NOW.plusSeconds(3600), false, 1, 1, "MIT", "d", List.of()), Map.of());
		assertEquals(0, summary.daysSinceLastPush());
	}

	@Test
	void healthScoreRewardsActivityCommunityAndHygiene() {
		int healthy = analyze(repo(NOW.minusSeconds(86_400L), false, 50_000, 10_000, "Apache-2.0", "A project",
				List.of("k8s")), Map.of()).healthScore();
		int neglected = analyze(repo(NOW.minusSeconds(900 * 86_400L), false, 2, 0, null, null, null), Map.of())
				.healthScore();
		assertTrue(healthy >= 90, "healthy repo should score high but was " + healthy);
		assertTrue(neglected <= 10, "neglected repo should score low but was " + neglected);
		assertTrue(healthy > neglected);
	}

	@Test
	void healthScoreIsAlwaysBetweenZeroAndOneHundred() {
		int max = analyze(repo(NOW, false, Long.MAX_VALUE / 4, Long.MAX_VALUE / 4, "MIT", "d", List.of("t")), Map.of())
				.healthScore();
		int min = analyze(repo(null, true, 0, 0, null, null, null), Map.of()).healthScore();
		assertEquals(100, max);
		assertEquals(0, min);
	}

	@Test
	void unknownLicenceDoesNotEarnTheLicencePoints() {
		int withLicence = analyze(repo(NOW, false, 0, 0, "MIT", null, null), Map.of()).healthScore();
		int noAssertion = analyze(repo(NOW, false, 0, 0, "NOASSERTION", null, null), Map.of()).healthScore();
		assertEquals(15, withLicence - noAssertion);
	}

	@Test
	void archivedRepositoriesGetNoActivityPoints() {
		int active = analyze(repo(NOW, false, 0, 0, null, null, null), Map.of()).healthScore();
		int archived = analyze(repo(NOW, true, 0, 0, null, null, null), Map.of()).healthScore();
		assertEquals(40, active - archived);
	}

	@Test
	void languagesAreSortedAndConvertedToPercentages() {
		Map<String, Long> bytes = new LinkedHashMap<>();
		bytes.put("Shell", 100L);
		bytes.put("Java", 700L);
		bytes.put("HTML", 200L);
		RepoSummary summary = analyze(repo(NOW, false, 1, 1, "MIT", "d", List.of()), bytes);

		assertEquals(3, summary.languages().size());
		assertEquals("Java", summary.languages().get(0).name());
		assertEquals(70.0, summary.languages().get(0).percent());
		assertEquals("HTML", summary.languages().get(1).name());
		assertEquals("Shell", summary.languages().get(2).name());
	}

	@Test
	void emptyLanguageDataYieldsNoShares() {
		assertTrue(RepoAnalyzer.languageShares(Map.of()).isEmpty());
		assertTrue(RepoAnalyzer.languageShares(Map.of("Java", 0L)).isEmpty());
	}

	@Test
	void summaryCarriesFetchTimeAndIdentity() {
		RepoSummary summary = analyze(repo(NOW, false, 4, 2, "MIT", "d", List.of("a", "b")), Map.of());
		assertEquals(NOW, summary.fetchedAt());
		assertEquals("octo/demo", summary.fullName());
		assertEquals(List.of("a", "b"), summary.topics());
		assertEquals("MIT", summary.license());
		assertEquals("ACTIVE", summary.asLogFields().get("activity"));
	}

}
