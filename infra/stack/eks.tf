module "eks" {
  source  = "terraform-aws-modules/eks/aws"
  version = "~> 21.31"

  name               = "${local.name}-eks"
  kubernetes_version = var.kubernetes_version

  vpc_id     = module.vpc.vpc_id
  subnet_ids = module.vpc.private_subnets

  # Jenkins (in the public subnet) and your laptop talk to the API over the internet, so the public
  # endpoint stays on, but only the admin CIDRs and the Jenkins NAT/EIP below may reach it.
  endpoint_public_access       = true
  endpoint_public_access_cidrs = concat(local.admin_cidrs, ["${aws_eip.jenkins.public_ip}/32", "${aws_eip.agent.public_ip}/32"])
  endpoint_private_access      = true

  # API-based access (no aws-auth ConfigMap): who may administer the cluster is explicit IAM.
  authentication_mode                      = "API"
  enable_cluster_creator_admin_permissions = true

  access_entries = {
    jenkins_agent = {
      principal_arn = aws_iam_role.agent.arn
      policy_associations = {
        admin = {
          policy_arn   = "arn:aws:eks::aws:cluster-access-policy/AmazonEKSClusterAdminPolicy"
          access_scope = { type = "cluster" }
        }
      }
    }
  }

  # Envelope-encrypt Kubernetes Secrets with a customer-managed KMS key (created by the module).
  encryption_config = {
    resources = ["secrets"]
  }

  enabled_log_types                      = ["api", "audit", "authenticator"]
  cloudwatch_log_group_retention_in_days = 14

  addons = {
    coredns                = {}
    kube-proxy             = {}
    vpc-cni                = { before_compute = true }
    eks-pod-identity-agent = { before_compute = true }
    aws-ebs-csi-driver = {
      pod_identity_association = [{
        role_arn        = aws_iam_role.ebs_csi.arn
        service_account = "ebs-csi-controller-sa"
      }]
    }
  }

  eks_managed_node_groups = {
    default = {
      ami_type       = "AL2023_x86_64_STANDARD"
      instance_types = var.node_instance_types
      capacity_type  = "ON_DEMAND"

      min_size     = var.node_min_size
      max_size     = var.node_max_size
      desired_size = var.node_desired_size

      # Nodes accept IMDSv2 only, and a hop limit of 1 keeps pods from reaching the node's role.
      metadata_options = {
        http_endpoint               = "enabled"
        http_tokens                 = "required"
        http_put_response_hop_limit = 1
      }

      block_device_mappings = {
        xvda = {
          device_name = "/dev/xvda"
          ebs = {
            volume_size = 30
            volume_type = "gp3"
            encrypted   = true
          }
        }
      }

      labels = { workload = "general" }
    }
  }
}

# Inside the VPC the cluster endpoint resolves to private addresses, so the build agent reaches the Kubernetes
# API through the cluster security group. Allow exactly that: HTTPS from the agent's security group.
resource "aws_vpc_security_group_ingress_rule" "eks_api_from_agent" {
  security_group_id            = module.eks.cluster_security_group_id
  description                  = "Jenkins build agent to the Kubernetes API"
  referenced_security_group_id = aws_security_group.agent.id
  ip_protocol                  = "tcp"
  from_port                    = 443
  to_port                      = 443
}

# ---------------------------------------------------------------------------
# EBS CSI driver role (persistent volumes for Prometheus and Grafana)
# ---------------------------------------------------------------------------
data "aws_iam_policy_document" "pods_assume" {
  statement {
    actions = ["sts:AssumeRole", "sts:TagSession"]

    principals {
      type        = "Service"
      identifiers = ["pods.eks.amazonaws.com"]
    }
  }
}

resource "aws_iam_role" "ebs_csi" {
  name               = "${local.name}-ebs-csi"
  assume_role_policy = data.aws_iam_policy_document.pods_assume.json
}

resource "aws_iam_role_policy_attachment" "ebs_csi" {
  role       = aws_iam_role.ebs_csi.name
  policy_arn = "arn:aws:iam::aws:policy/service-role/AmazonEBSCSIDriverPolicy"
}
