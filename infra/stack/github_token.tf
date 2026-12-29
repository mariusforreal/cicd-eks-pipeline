# GitHub access token for Jenkins (branch scanning and checkout). Anonymous GitHub API calls are limited
# to 60 per hour, which a CI server exhausts almost immediately.
#
# Terraform owns only the (empty) secret, so the token VALUE is never written to the Terraform state.
# Load it with scripts/set-github-token.sh. `terraform destroy` deletes the secret and its value.
resource "aws_secretsmanager_secret" "github_token" {
  name                    = "${local.name}/github-token"
  description             = "GitHub token used by Jenkins. Value is set out of band; see scripts/set-github-token.sh"
  recovery_window_in_days = 0
}
