package io.github.mariusforreal.repo_pulse.github;

import java.util.Map;

/** A repository plus its language breakdown (bytes of code per language). */
public record RepoDetails(GitHubRepo repo, Map<String, Long> languages) {
}
