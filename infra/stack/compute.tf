# Latest Ubuntu 24.04 LTS (Canonical's SSM parameter, so no hardcoded AMI IDs).
data "aws_ssm_parameter" "ubuntu" {
  name = "/aws/service/canonical/ubuntu/server/24.04/stable/current/amd64/hvm/ebs-gp3/ami-id"
}

# Stable public addresses for Jenkins and the agent, so allow-lists (security groups, the EKS API
# and GitHub's webhook target) never go stale.
resource "aws_eip" "jenkins" {
  domain = "vpc"
  tags   = { Name = "${local.name}-jenkins" }
}

resource "aws_eip" "agent" {
  domain = "vpc"
  tags   = { Name = "${local.name}-agent" }
}

locals {
  instances = {
    ansible = {
      type      = "t3.small"
      subnet    = module.vpc.private_subnets[0]
      sg        = aws_security_group.ansible.id
      disk      = 20
      public_ip = false
      role      = "ansible-controller"
    }
    jenkins = {
      type      = var.jenkins_instance_type
      subnet    = module.vpc.public_subnets[0]
      sg        = aws_security_group.jenkins.id
      disk      = 30
      public_ip = true
      role      = "jenkins-controller"
    }
    agent = {
      type      = var.agent_instance_type
      subnet    = module.vpc.public_subnets[0]
      sg        = aws_security_group.agent.id
      disk      = 50
      public_ip = true
      role      = "jenkins-agent"
    }
    sonarqube = {
      type      = var.sonarqube_instance_type
      subnet    = module.vpc.private_subnets[0]
      sg        = aws_security_group.sonarqube.id
      disk      = 30
      public_ip = false
      role      = "sonarqube"
    }
  }
}

resource "aws_instance" "ci" {
  for_each = local.instances

  ami                         = data.aws_ssm_parameter.ubuntu.value
  instance_type               = each.value.type
  subnet_id                   = each.value.subnet
  vpc_security_group_ids      = [each.value.sg]
  iam_instance_profile        = aws_iam_instance_profile.ci[each.key].name
  associate_public_ip_address = each.value.public_ip
  monitoring                  = true

  # IMDSv2 only, with a hop limit of 1 so containers on the host cannot reach the instance role.
  # The Docker-based agent needs hop limit 2 because its builds run inside containers.
  metadata_options {
    http_endpoint               = "enabled"
    http_tokens                 = "required"
    http_put_response_hop_limit = each.key == "agent" ? 2 : 1
  }

  root_block_device {
    volume_size = each.value.disk
    volume_type = "gp3"
    encrypted   = true
  }

  # Minimal boot: make sure the SSM agent is up. Everything else is Ansible's job.
  user_data = <<-EOT
    #!/bin/bash
    set -eu
    snap list amazon-ssm-agent > /dev/null 2>&1 || snap install amazon-ssm-agent --classic
    systemctl enable --now snap.amazon-ssm-agent.amazon-ssm-agent.service
  EOT

  tags = {
    Name = "${local.name}-${each.key}"
    Role = each.value.role
  }

  lifecycle {
    ignore_changes = [ami]
  }
}

resource "aws_eip_association" "jenkins" {
  instance_id   = aws_instance.ci["jenkins"].id
  allocation_id = aws_eip.jenkins.id
}

resource "aws_eip_association" "agent" {
  instance_id   = aws_instance.ci["agent"].id
  allocation_id = aws_eip.agent.id
}
