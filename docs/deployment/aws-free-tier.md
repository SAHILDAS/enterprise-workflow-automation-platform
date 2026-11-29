# Deploying to AWS (free tier, Mumbai)

The whole platform runs on AWS in **ap-south-1 (Mumbai)**. After a one-time setup, you
create, stop, start, inspect and destroy the environment **from GitHub** (Actions tab, `main`
branch). Nothing needs to run on your machine after that.

When the environment comes up, the site's address is **emailed to you**. It is never printed
in GitHub's logs, and the site itself requires a password.

---

## What gets created

```text
 You (browser)
   |  https, password prompt          only from ALLOWED_CIDRS
   v
 EC2 t3.micro  (Amazon Linux 2023, Docker)  ----------------------------+
   edge (nginx: TLS + password) -> ui (nginx) -> workflow-service        |
                                              -> execution-service       |
   outbox --publish--> SNS topics --> SQS queue (+ DLQ) --> run stats    |
   |  5432 (security group: only from the instance)                     |
   v                                                                    |
 RDS PostgreSQL 16  db.t3.micro, 20 GB, private, encrypted              |
                                                                        |
 ECR (3 image repositories) . SSM Parameter Store (config + secrets)    |
 SNS topic (emails you the URL) . CloudWatch Logs (3 days) . Budget alert
```

- **Network:** the default VPC, with no NAT gateway, load balancer or Elastic IP, all of which cost money.
- **Events** go through **SNS + SQS** instead of Kafka (`MESSAGING_BROKER=sns`). Both are in AWS's always-free tier (1 million requests a month each), and this app uses a small fraction of that: mostly SQS long polling, about 130,000 requests a month.
- **State:** Terraform state lives in a private, encrypted, versioned S3 bucket.
- **GitHub access:** GitHub signs in to AWS with **OIDC**. No AWS keys are stored in GitHub.

## Cost

Everything is sized to the free tier. What that means depends on how old your AWS account is:

| Account | What "free tier" means |
| --- | --- |
| Created **before 15 July 2025** | 12 months of free allowances: 750 h/month of t3.micro, 750 h/month of db.t3.micro, 20 GB of RDS storage, 30 GB of EBS, 750 h/month of public IPv4, and 500 MB of ECR. Running this stack 24/7 stays inside them. |
| Created **on or after 15 July 2025** | The "Free plan": up to US$200 in credits for 6 months. This stack uses credits at roughly US$1/day while running and far less while stopped; the AWS Billing console shows the balance. |

Either way:

- **A budget alert emails you** if actual or forecast spend for the month goes above **US$1**. Change it with the `monthly_budget_usd` Terraform variable.
- **Stop the environment when you don't need it** (the `stop` action). While stopped, only storage counts.
- **CPU credits are capped:** `t3.micro` runs with "standard" credits, so it never bursts into paid CPU.
- **ECR keeps only the newest image** per repository, to stay under 500 MB of storage.
- **SNS and SQS** stay inside their always-free allowances; no account-age limit applies.

> Free-tier rules change. Check <https://aws.amazon.com/free/> for your account before relying
> on this.

---

## One-time setup

### 1. Tools on your machine (only for this step)

- AWS CLI v2, signed in as an administrator of the account (`aws configure` or `aws sso login`).
- Terraform 1.10 or newer.

### 2. Bootstrap the AWS account

From the repository root:

```bash
make aws-bootstrap
```

Review the plan and type `yes`. This creates:

| Resource | Purpose | Cost |
| --- | --- | --- |
| S3 bucket `workflow-platform-tfstate-<account-id>` | Terraform state and the files the instance downloads | free (a few KB) |
| IAM OIDC provider for GitHub | lets GitHub Actions sign in without keys | free |
| IAM role `workflow-platform-github-deploy` | what the workflow runs as | free |

The role can only be assumed by this repository's jobs running in the GitHub environment
`aws`. It can only manage this project's resources, and only in ap-south-1.

The command ends by printing the role ARN and the next steps.

### 3. Configure GitHub

In the repository, go to **Settings → Environments → New environment** and name it `aws`.

1. **Deployment branches and tags:** choose *Selected branches* and add `main`. This ensures only `main` can deploy.
2. *(optional)* **Required reviewers:** add yourself, so every action waits for your click.
3. Under **Environment secrets**, add:

| Secret | Value |
| --- | --- |
| `AWS_DEPLOY_ROLE_ARN` | the role ARN printed by the bootstrap |
| `NOTIFY_EMAIL` | the address that should receive the URL and cost alerts, e.g. `you@example.com` |
| `APP_PASSWORD` | the password for the site (at least 12 characters). It is never emailed. |
| `ALLOWED_CIDRS` | *optional.* Who may connect. Leave it unset for anyone (the password still applies), set e.g. `203.0.113.7/32` for your IP only, or `none` for no inbound access at all (see [Fully private access](#fully-private-access)). |

Then, under **Settings → Secrets and variables → Actions → Variables**, add the repository
variable `AWS_ENABLED` = `true`. This turns on the daily check that keeps a stopped
environment stopped.

---

## Using it

**Actions → AWS environment → Run workflow**, keep the branch on `main`, and pick an action:

| Action | What it does | Takes |
| --- | --- | --- |
| `deploy` | Creates the environment the first time; afterwards rolls out the current `main` commit. If the environment is stopped, it is started first. | ~25 min the first time, ~8 min after |
| `stop` | Stops the instance and the database. Nothing is deleted. | ~5 min |
| `start` | Starts the database and the instance and waits for the app. **The address changes**, and a new email is sent. | ~10 min |
| `status` | Shows whether things are running and the last start result (no address). | <1 min |
| `email-url` | Sends the current address to your email again. | <1 min |
| `destroy` | Deletes everything the deployment created, including the database and its data. Type `destroy` in the *confirm* box. | ~10 min |

A daily scheduled run stops the database again if AWS restarted it while the environment was
stopped. AWS restarts stopped RDS databases after 7 days.

### The email

1. After the **first** deploy, AWS sends a **"Subscription Confirmation"** email to
   `NOTIFY_EMAIL`. Click the link once. Until you do, no emails arrive.
2. If the first "running" email was sent before you confirmed, run the `email-url` action.

Every time the app starts and is healthy, you get an email titled *"Workflow Platform is
running"* with:

- the address (`https://<ip>`),
- the user name (`admin`),
- a reminder that the password is your `APP_PASSWORD` secret.

If the app fails to start, the email says so.

### Opening the site

- **Certificate warning:** the certificate is self-signed, because the instance has no domain name. The browser will warn you once per address; choose *Advanced → Continue*. The connection is still encrypted.
- **Sign-in:** enter `admin` and your `APP_PASSWORD`.

---

## Privacy: how the link is kept private

1. **Never logged:** the address is never printed by the workflow. Scripts mask it and redact every IP address and EC2 host name from Terraform output. The repository is public, and so are its Actions logs.
2. **Never committed:** `NOTIFY_EMAIL`, `APP_PASSWORD` and `ALLOWED_CIDRS` are GitHub secrets, so they are never in the repository. GitHub masks them in logs too.
3. **Password everywhere:** every page and API call needs the password, except a plain `/healthz` that returns `ok`.
4. **Internal endpoints blocked:** the internal service-to-service API and the metrics endpoints are blocked at the proxy.
5. **No indexing:** responses carry `X-Robots-Tag: noindex`.
6. **Network restriction:** with `ALLOWED_CIDRS`, the firewall only lets in the networks you list.

### Fully private access

Set `ALLOWED_CIDRS` to `none` and redeploy. The instance then accepts **no** inbound
connections at all. Reach it through an encrypted AWS Systems Manager tunnel instead. This
needs the AWS CLI and the Session Manager plugin on your machine:

```bash
aws ssm start-session --region ap-south-1 \
  --target "$(aws ec2 describe-instances --region ap-south-1 \
      --filters Name=tag:Name,Values=workflow-platform-app Name=instance-state-name,Values=running \
      --query 'Reservations[0].Instances[0].InstanceId' --output text)" \
  --document-name AWS-StartPortForwardingSession \
  --parameters portNumber=443,localPortNumber=8443
# then open https://localhost:8443
```

---

## Doing the same from your machine

Every action is also a `make` target that runs the same script. Put your inputs in
`infrastructure/aws/aws.env`, which git ignores:

```bash
NOTIFY_EMAIL=you@example.com
APP_PASSWORD='a long password'
# ALLOWED_CIDRS=203.0.113.7/32
```

| GitHub action | Local command |
| --- | --- |
| deploy | `make aws-deploy` (needs Docker) |
| stop / start | `make aws-pause` / `make aws-resume` |
| status | `make aws-status` (prints the URL locally) |
| email-url | `make aws-email-url` |
| destroy | `make aws-destroy` |
| – | `make aws-logs` (container logs from CloudWatch) |
| – | `APP_PASSWORD=... make aws-smoke` (end-to-end test against AWS) |

Only one operation should run at a time. The GitHub workflow enforces this; locally, Terraform's
state lock does.

---

## Removing everything

1. Run the `destroy` action (or `make aws-destroy`). It deletes the instance, the database (no
   final snapshot), images, logs, parameters, the notification topic and the budget.
2. To also remove the free bootstrap resources (state bucket, deploy role, OIDC provider), run
   this locally:

   ```bash
   make aws-bootstrap-destroy
   ```

3. Delete the `aws` environment and the `AWS_ENABLED` variable in GitHub.

---

## How a deploy works

1. **Wake up if paused:** if the environment is stopped, the database and the instance are started first.
2. **Image repositories:** Terraform creates the ECR repositories on the first run.
3. **Images:** they're built for linux/amd64 on the GitHub runner and tagged with the commit SHA. Tags are immutable, so an existing tag is never rebuilt.
4. **Instance files:** `infrastructure/aws/instance/` is uploaded to `s3://<state-bucket>/artifacts/`.
5. **Infrastructure:** `terraform apply` creates or updates everything and stores the image tag in SSM.
6. **Start:** the instance runs `start.sh` on boot, and again on a redeploy (triggered through SSM Run Command). The script:
   - downloads the files,
   - reads config and secrets from SSM,
   - creates the certificate and password file,
   - pulls the images and starts the containers,
   - waits until all of them are healthy,
   - records the result in SSM and emails you.
7. **Wait:** the workflow waits for that result.

| Path | What |
| --- | --- |
| `infrastructure/aws/bootstrap/` | one-time Terraform: state bucket, OIDC provider, deploy role |
| `infrastructure/aws/terraform/` | the environment |
| `infrastructure/aws/instance/` | compose file, edge proxy config, start and health scripts run on the instance |
| `infrastructure/aws/scripts/` | deploy / pause / resume / status / destroy / logs, shared by GitHub and `make` |
| `.github/workflows/aws.yml` | the GitHub workflow |

---

## Troubleshooting

| Symptom | What to do |
| --- | --- |
| `state bucket ... not found` | Run `make aws-bootstrap` first, in the same AWS account. |
| `Could not assume role` in the workflow | The job must run on `main`, in the `aws` environment, and `AWS_DEPLOY_ROLE_ARN` must be the bootstrap output. |
| No emails | Confirm the SNS subscription email, check spam, then run `email-url`. |
| Deploy waits, then "the instance reported 'unhealthy'" | Run `make aws-logs` locally, or open CloudWatch Logs → `/workflow-platform/containers`. A database that's still starting is the usual cause; run `start` again. |
| `InsufficientInstanceCapacity` | Rare in ap-south-1. Re-run, or set `TF_VAR_instance_type=t3a.micro` locally. Not free tier on legacy accounts. |
| Browser says "connection not private" | Expected (self-signed). Continue to the site. |
| Address stopped working | It changes after every stop/start; use the newest email or `email-url`. |

---

## Limitations

- **Single instance.** One EC2 instance runs everything; there's no failover.
- **SNS/SQS instead of Kafka.** Standard topics and queues don't guarantee order, so consumers are written to tolerate it. Messages that keep failing land in `workflow-platform-workflow-stats-dlq` (kept 14 days). To use Kafka instead, set `MESSAGING_BROKER=kafka` and `KAFKA_BOOTSTRAP_SERVERS`.
- **Self-signed TLS on a changing IP.** The fix is a domain name with a real certificate, using an Elastic IP or a load balancer, both of which cost money.
- **Site password instead of user accounts on AWS.** The services support OIDC sign-in (see [security](../security.md)). Cognito requires an HTTPS domain for its redirect URLs, which this setup doesn't have.
- **DNS rebinding.** The SSRF guard for HTTP steps checks addresses at call time, but DNS rebinding can still get past it. Security groups don't filter egress here.
