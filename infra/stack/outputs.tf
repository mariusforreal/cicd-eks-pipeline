output "region" {
  value = var.aws_region
}

output "cluster_name" {
  value = module.eks.cluster_name
}

output "ecr_repository_url" {
  value = aws_ecr_repository.app.repository_url
}

output "jenkins_url" {
  value = "http://${aws_eip.jenkins.public_ip}:8080"
}

output "jenkins_public_ip" {
  value = aws_eip.jenkins.public_ip
}

output "agent_public_ip" {
  value = aws_eip.agent.public_ip
}

output "sonarqube_private_ip" {
  value = aws_instance.ci["sonarqube"].private_ip
}

output "instance_ids" {
  value = { for k, i in aws_instance.ci : k => i.id }
}

output "ansible_transfer_bucket" {
  value = aws_s3_bucket.ansible_transfer.id
}

output "ci_secret_arn" {
  value = aws_secretsmanager_secret.ci.arn
}

output "admin_cidrs" {
  description = "Addresses allowed to reach Jenkins, SonarQube and the EKS API"
  value       = local.admin_cidrs
}

output "lbc_role_arn" {
  value = aws_iam_role.lbc.arn
}

output "vpc_id" {
  value = module.vpc.vpc_id
}
