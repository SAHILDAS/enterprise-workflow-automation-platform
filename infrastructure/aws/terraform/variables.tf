variable "region" {
  description = "AWS region (Mumbai)"
  type        = string
  default     = "ap-south-1"
}

variable "project" {
  description = "Prefix for every resource name"
  type        = string
  default     = "workflow-platform"
}

variable "artifacts_bucket" {
  description = "Bucket created by the bootstrap stack; instance files are read from <bucket>/artifacts/"
  type        = string
}

variable "image_tag" {
  description = "Tag of the images to run (the git commit SHA)"
  type        = string
  default     = "unset"
}

variable "notify_email" {
  description = "Receives the site URL after every start, and cost alerts. Kept out of the repository."
  type        = string
  default     = ""
  sensitive   = true
}

variable "app_username" {
  description = "User name for the site's password prompt"
  type        = string
  default     = "admin"
}

variable "app_password" {
  description = "Password for the site's password prompt (set from a GitHub secret)"
  type        = string
  default     = ""
  sensitive   = true
}

variable "allowed_cidrs" {
  description = "Networks allowed to reach the site on 80/443. Empty list = no inbound access at all (use an SSM tunnel)."
  type        = list(string)
  default     = ["0.0.0.0/0"]
}

variable "instance_type" {
  description = "Free-tier eligible in ap-south-1"
  type        = string
  default     = "t3.micro"
}

variable "db_instance_class" {
  description = "Free-tier eligible RDS class"
  type        = string
  default     = "db.t3.micro"
}

variable "db_skip_final_snapshot" {
  description = "Destroy the database without a final snapshot (snapshots beyond the free allowance cost money)"
  type        = bool
  default     = true
}

variable "monthly_budget_usd" {
  description = "Email an alert when actual or forecast monthly spend exceeds this"
  type        = number
  default     = 1
}

variable "docker_compose_version" {
  type    = string
  default = "v5.8.1"
}
