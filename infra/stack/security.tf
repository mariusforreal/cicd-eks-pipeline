# Security groups for the CI hosts. Rules are standalone resources so groups can reference each other.
# There is no SSH from the internet to anything: Ansible reaches the hosts over SSM Session Manager.

resource "aws_security_group" "jenkins" {
  name        = "${local.name}-jenkins"
  description = "Jenkins controller"
  vpc_id      = module.vpc.vpc_id
  tags        = { Name = "${local.name}-jenkins" }
}

resource "aws_security_group" "agent" {
  name        = "${local.name}-agent"
  description = "Jenkins build agent"
  vpc_id      = module.vpc.vpc_id
  tags        = { Name = "${local.name}-agent" }
}

resource "aws_security_group" "sonarqube" {
  name        = "${local.name}-sonarqube"
  description = "SonarQube"
  vpc_id      = module.vpc.vpc_id
  tags        = { Name = "${local.name}-sonarqube" }
}

resource "aws_security_group" "ansible" {
  name        = "${local.name}-ansible"
  description = "Ansible controller"
  vpc_id      = module.vpc.vpc_id
  tags        = { Name = "${local.name}-ansible" }
}

# --- Jenkins UI: your IP, and GitHub's webhook ranges ---
resource "aws_vpc_security_group_ingress_rule" "jenkins_admin" {
  for_each          = toset(local.admin_cidrs)
  security_group_id = aws_security_group.jenkins.id
  description       = "Jenkins UI from an admin address"
  cidr_ipv4         = each.value
  ip_protocol       = "tcp"
  from_port         = 8080
  to_port           = 8080
}

data "http" "github_meta" {
  url             = "https://api.github.com/meta"
  request_headers = { Accept = "application/json" }
}

locals {
  github_hook_cidrs = [for c in jsondecode(data.http.github_meta.response_body).hooks : c if !strcontains(c, ":")]
}

resource "aws_vpc_security_group_ingress_rule" "jenkins_github_webhook" {
  for_each          = toset(local.github_hook_cidrs)
  security_group_id = aws_security_group.jenkins.id
  description       = "GitHub webhook deliveries"
  cidr_ipv4         = each.value
  ip_protocol       = "tcp"
  from_port         = 8080
  to_port           = 8080
}

# The agent reaches the controller through its public address (Elastic IP).
resource "aws_vpc_security_group_ingress_rule" "jenkins_from_agent_public" {
  security_group_id = aws_security_group.jenkins.id
  description       = "Build agent public address"
  cidr_ipv4         = "${aws_eip.agent.public_ip}/32"
  ip_protocol       = "tcp"
  from_port         = 8080
  to_port           = 8080
}

# --- SonarQube: only the agent (scanner) and Jenkins (quality gate) plus admins ---
resource "aws_vpc_security_group_ingress_rule" "sonar_from_agent" {
  security_group_id            = aws_security_group.sonarqube.id
  description                  = "Scanner on the build agent"
  referenced_security_group_id = aws_security_group.agent.id
  ip_protocol                  = "tcp"
  from_port                    = 9000
  to_port                      = 9000
}

resource "aws_vpc_security_group_ingress_rule" "sonar_from_jenkins" {
  security_group_id            = aws_security_group.sonarqube.id
  description                  = "Jenkins quality gate wait"
  referenced_security_group_id = aws_security_group.jenkins.id
  ip_protocol                  = "tcp"
  from_port                    = 9000
  to_port                      = 9000
}

# SonarQube calls Jenkins back when an analysis finishes (the quality-gate webhook).
resource "aws_vpc_security_group_ingress_rule" "jenkins_from_sonar" {
  security_group_id            = aws_security_group.jenkins.id
  description                  = "SonarQube quality gate webhook"
  referenced_security_group_id = aws_security_group.sonarqube.id
  ip_protocol                  = "tcp"
  from_port                    = 8080
  to_port                      = 8080
}

resource "aws_vpc_security_group_egress_rule" "sonar_to_jenkins" {
  security_group_id            = aws_security_group.sonarqube.id
  description                  = "Quality gate webhook to Jenkins"
  referenced_security_group_id = aws_security_group.jenkins.id
  ip_protocol                  = "tcp"
  from_port                    = 8080
  to_port                      = 8080
}

resource "aws_vpc_security_group_ingress_rule" "sonar_admin" {
  for_each          = toset(local.admin_cidrs)
  security_group_id = aws_security_group.sonarqube.id
  description       = "SonarQube UI from an admin address"
  cidr_ipv4         = each.value
  ip_protocol       = "tcp"
  from_port         = 9000
  to_port           = 9000
}
