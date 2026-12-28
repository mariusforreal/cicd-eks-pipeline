# Instance roles. No access keys exist anywhere in this project: every AWS call from a CI host is
# made with short-lived credentials from its instance role.

data "aws_iam_policy_document" "ec2_assume" {
  statement {
    actions = ["sts:AssumeRole"]

    principals {
      type        = "Service"
      identifiers = ["ec2.amazonaws.com"]
    }
  }
}

locals {
  ci_roles = {
    ansible   = "Ansible controller"
    jenkins   = "Jenkins controller"
    agent     = "Jenkins build agent"
    sonarqube = "SonarQube"
  }
}

resource "aws_iam_role" "ansible" {
  name               = "${local.name}-ansible"
  assume_role_policy = data.aws_iam_policy_document.ec2_assume.json
}

resource "aws_iam_role" "jenkins" {
  name               = "${local.name}-jenkins"
  assume_role_policy = data.aws_iam_policy_document.ec2_assume.json
}

resource "aws_iam_role" "agent" {
  name               = "${local.name}-agent"
  assume_role_policy = data.aws_iam_policy_document.ec2_assume.json
}

resource "aws_iam_role" "sonarqube" {
  name               = "${local.name}-sonarqube"
  assume_role_policy = data.aws_iam_policy_document.ec2_assume.json
}

locals {
  all_ci_roles = {
    ansible   = aws_iam_role.ansible.name
    jenkins   = aws_iam_role.jenkins.name
    agent     = aws_iam_role.agent.name
    sonarqube = aws_iam_role.sonarqube.name
  }
}

# Session Manager: the way Ansible and humans reach the hosts (no SSH port is open).
resource "aws_iam_role_policy_attachment" "ssm" {
  for_each   = local.all_ci_roles
  role       = each.value
  policy_arn = "arn:aws:iam::aws:policy/AmazonSSMManagedInstanceCore"
}

resource "aws_iam_instance_profile" "ci" {
  for_each = local.all_ci_roles
  name     = "${local.name}-${each.key}"
  role     = each.value
}

# ---------------------------------------------------------------------------
# Build agent: push images to this repository only, and deploy to this cluster.
# ---------------------------------------------------------------------------
data "aws_iam_policy_document" "agent" {
  statement {
    sid       = "EcrLogin"
    actions   = ["ecr:GetAuthorizationToken"]
    resources = ["*"]
  }

  statement {
    sid = "EcrPushPull"
    actions = [
      "ecr:BatchCheckLayerAvailability",
      "ecr:BatchGetImage",
      "ecr:CompleteLayerUpload",
      "ecr:DescribeImages",
      "ecr:DescribeImageScanFindings",
      "ecr:GetDownloadUrlForLayer",
      "ecr:InitiateLayerUpload",
      "ecr:PutImage",
      "ecr:UploadLayerPart",
    ]
    resources = [aws_ecr_repository.app.arn]
  }

  statement {
    sid       = "DescribeCluster"
    actions   = ["eks:DescribeCluster"]
    resources = [module.eks.cluster_arn]
  }
}

resource "aws_iam_role_policy" "agent" {
  name   = "build-and-deploy"
  role   = aws_iam_role.agent.id
  policy = data.aws_iam_policy_document.agent.json
}

# ---------------------------------------------------------------------------
# Jenkins controller and SonarQube read their generated secrets from Secrets Manager.
# ---------------------------------------------------------------------------
data "aws_iam_policy_document" "read_ci_secrets" {
  statement {
    actions   = ["secretsmanager:GetSecretValue"]
    resources = ["arn:aws:secretsmanager:${var.aws_region}:${data.aws_caller_identity.current.account_id}:secret:${local.name}/*"]
  }
}

data "aws_caller_identity" "current" {}

resource "aws_iam_role_policy" "read_ci_secrets" {
  for_each = local.all_ci_roles
  name     = "read-ci-secrets"
  role     = each.value
  policy   = data.aws_iam_policy_document.read_ci_secrets.json
}

# Ansible reads the instance inventory (to find hosts by tag) and starts SSM sessions.
data "aws_iam_policy_document" "ansible" {
  statement {
    actions = [
      "ec2:DescribeInstances",
      "ssm:DescribeInstanceInformation",
      "ssm:DescribeInstanceProperties",
      "ssm:DescribeSessions",
      "ssm:GetConnectionStatus",
      "ssm:StartSession",
      "ssm:ResumeSession",
      "ssm:TerminateSession",
      "ssm:SendCommand",
      "ssm:GetCommandInvocation",
      "ssm:ListCommandInvocations",
    ]
    resources = ["*"]
  }

  # Ansible's SSM connection stages files through this bucket.
  statement {
    actions   = ["s3:PutObject", "s3:GetObject", "s3:DeleteObject", "s3:ListBucket", "s3:GetBucketLocation"]
    resources = [aws_s3_bucket.ansible_transfer.arn, "${aws_s3_bucket.ansible_transfer.arn}/*"]
  }
}

resource "aws_iam_role_policy" "ansible" {
  name   = "inventory-and-ssm"
  role   = aws_iam_role.ansible.id
  policy = data.aws_iam_policy_document.ansible.json
}
