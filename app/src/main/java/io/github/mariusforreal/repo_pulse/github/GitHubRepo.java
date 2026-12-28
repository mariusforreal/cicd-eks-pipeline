package io.github.mariusforreal.repo_pulse.github;

import java.time.Instant;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/** The subset of GitHub's "get a repository" response that this service uses. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record GitHubRepo(
		@JsonProperty("full_name") String fullName,
		String description,
		@JsonProperty("html_url") String htmlUrl,
		String language,
		@JsonProperty("stargazers_count") long stars,
		@JsonProperty("forks_count") long forks,
		@JsonProperty("open_issues_count") long openIssues,
		@JsonProperty("subscribers_count") long watchers,
		License license,
		List<String> topics,
		@JsonProperty("created_at") Instant createdAt,
		@JsonProperty("pushed_at") Instant pushedAt,
		boolean archived,
		boolean fork) {

	@JsonIgnoreProperties(ignoreUnknown = true)
	public record License(@JsonProperty("spdx_id") String spdxId, String name) {
	}
}
