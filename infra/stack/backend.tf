# Remote state in S3 with DynamoDB locking (created by ../bootstrap). Partial configuration:
# bucket, region and table come from backend.hcl (generated, git-ignored):
#
#   terraform init -backend-config=backend.hcl
terraform {
  backend "s3" {
    key     = "cicd-eks-pipeline/terraform.tfstate"
    encrypt = true
  }
}
