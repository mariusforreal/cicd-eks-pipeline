variable "aws_region" {
  type    = string
  default = "us-east-1"
}

variable "project_name" {
  type    = string
  default = "cicdeks"
}

variable "environment" {
  type    = string
  default = "dev"
}

variable "vpc_cidr" {
  type    = string
  default = "10.20.0.0/16"
}

variable "az_count" {
  type    = number
  default = 2
}

variable "kubernetes_version" {
  description = "EKS Kubernetes version (EKS standard support currently covers 1.35 to 1.37)"
  type        = string
  default     = "1.36"
}

variable "node_instance_types" {
  type    = list(string)
  default = ["t3.medium"]
}

variable "node_min_size" {
  type    = number
  default = 2
}

variable "node_max_size" {
  type    = number
  default = 4
}

variable "node_desired_size" {
  type    = number
  default = 2
}

variable "admin_cidrs" {
  description = <<-EOT
    CIDR blocks allowed to reach Jenkins and SonarQube in the browser and the EKS API.
    Leave empty (the default) to use the public IP of the machine running Terraform.
  EOT
  type        = list(string)
  default     = []
}

variable "jenkins_instance_type" {
  type    = string
  default = "t3.medium"
}

variable "agent_instance_type" {
  description = "Build agent (Maven, Docker, Trivy)"
  type        = string
  default     = "t3.large"
}

variable "sonarqube_instance_type" {
  description = "SonarQube needs about 4 GB of RAM"
  type        = string
  default     = "t3.medium"
}

variable "ecr_image_retention" {
  description = "Number of tagged images to keep in ECR"
  type        = number
  default     = 15
}

variable "alert_email" {
  description = "Optional address for Grafana/Alertmanager and AWS alarms (empty to skip)"
  type        = string
  default     = ""
}
