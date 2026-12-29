# CI/CD to Amazon EKS with Jenkins, Ansible and Terraform

A complete delivery pipeline for a hardened Spring Boot service, built from scratch as code: Terraform builds the
AWS platform, Ansible configures Jenkins and SonarQube, and every `git push` is built, tested, analysed, scanned,
published to ECR and rolled out to EKS with automatic rollback.

(Full write-up, architecture and screenshots are added once the end-to-end run is complete.)
