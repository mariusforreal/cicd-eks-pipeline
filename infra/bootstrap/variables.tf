variable "aws_region" {
  description = "Region for the state bucket and lock table (must match the region used by ../stack)"
  type        = string
  default     = "us-east-1"
}

variable "project_name" {
  description = "Prefix for the state bucket and lock table names"
  type        = string
  default     = "cicdeks"
}
