# Outbound rules. Everything the hosts need is HTTPS (package repos, GitHub, ECR, AWS APIs),
# plus HTTP for OS package mirrors and the few internal service ports.

locals {
  ci_groups = {
    jenkins   = aws_security_group.jenkins.id
    agent     = aws_security_group.agent.id
    sonarqube = aws_security_group.sonarqube.id
    ansible   = aws_security_group.ansible.id
  }
}

resource "aws_vpc_security_group_egress_rule" "https_out" {
  for_each          = local.ci_groups
  security_group_id = each.value
  description       = "HTTPS to the internet and AWS APIs"
  cidr_ipv4         = "0.0.0.0/0"
  ip_protocol       = "tcp"
  from_port         = 443
  to_port           = 443
}

resource "aws_vpc_security_group_egress_rule" "http_out" {
  for_each          = { for k, v in local.ci_groups : k => v if k != "ansible" }
  security_group_id = each.value
  description       = "HTTP for OS package mirrors"
  cidr_ipv4         = "0.0.0.0/0"
  ip_protocol       = "tcp"
  from_port         = 80
  to_port           = 80
}

resource "aws_vpc_security_group_egress_rule" "agent_to_sonar" {
  security_group_id            = aws_security_group.agent.id
  description                  = "Scanner to SonarQube"
  referenced_security_group_id = aws_security_group.sonarqube.id
  ip_protocol                  = "tcp"
  from_port                    = 9000
  to_port                      = 9000
}

resource "aws_vpc_security_group_egress_rule" "jenkins_to_sonar" {
  security_group_id            = aws_security_group.jenkins.id
  description                  = "Quality gate wait"
  referenced_security_group_id = aws_security_group.sonarqube.id
  ip_protocol                  = "tcp"
  from_port                    = 9000
  to_port                      = 9000
}

resource "aws_vpc_security_group_egress_rule" "agent_to_jenkins_public" {
  security_group_id = aws_security_group.agent.id
  description       = "Agent to controller through its public address"
  cidr_ipv4         = "${aws_eip.jenkins.public_ip}/32"
  ip_protocol       = "tcp"
  from_port         = 8080
  to_port           = 8080
}
