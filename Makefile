# One-command entry points. Run `make help` for the list.
SHELL := /usr/bin/env bash
COMPOSE := docker compose -f infrastructure/docker/docker-compose.yml
AWS_SCRIPTS := infrastructure/aws/scripts

.DEFAULT_GOAL := help

##@ Local development
.PHONY: up up-auth infra down clean logs smoke

up: ## Build and start everything locally (UI on http://localhost:8080)
	$(COMPOSE) --profile app up -d --build --wait
	@echo "UI: http://localhost:8080   Swagger: http://localhost:8081/swagger-ui  http://localhost:8082/swagger-ui"

up-auth: ## Same as `up`, plus Keycloak sign-in (admin/admin, author/author, approver/approver)
	SECURITY_ENABLED=true AUTH_ENABLED=true $(COMPOSE) --profile app --profile auth up -d --build --wait
	@echo "UI: http://localhost:8080   Keycloak: http://localhost:8180 (admin/admin)"

infra: ## Start only PostgreSQL and Kafka (run the services from your IDE)
	$(COMPOSE) up -d --wait postgres kafka

down: ## Stop the local stack (data is kept)
	$(COMPOSE) --profile app --profile auth --profile tools down

clean: ## Stop the local stack and delete its data volumes
	$(COMPOSE) --profile app --profile auth --profile tools down -v

logs: ## Follow logs of the local services
	$(COMPOSE) --profile app logs -f workflow-service execution-service ui

smoke: ## Run the end-to-end smoke test against URL (default http://localhost:8080)
	scripts/smoke-test.sh $(or $(URL),http://localhost:8080)

##@ Build and test
.PHONY: test test-backend test-frontend build

test: test-backend test-frontend ## Run every test (backend needs Docker for Testcontainers)

test-backend: ## Unit + integration tests for all Java modules
	./mvnw -B verify

test-frontend: ## Lint, typecheck and test the UI
	cd frontend && npm ci --no-audit --no-fund && npm run lint && npm run typecheck && npm test

build: ## Build the three container images
	$(COMPOSE) --profile app build

##@ AWS (free tier) - see docs/deployment/aws-free-tier.md
.PHONY: aws-bootstrap aws-bootstrap-destroy aws-deploy aws-destroy aws-pause aws-resume aws-status aws-email-url aws-logs aws-smoke

aws-bootstrap: ## One-time: state bucket + GitHub deploy role (run with admin credentials)
	$(AWS_SCRIPTS)/bootstrap.sh

aws-bootstrap-destroy: ## Remove the bootstrap too, after aws-destroy (leaves nothing behind)
	$(AWS_SCRIPTS)/bootstrap.sh --destroy

aws-deploy: ## Create or update the whole AWS stack, build and ship the images
	$(AWS_SCRIPTS)/deploy.sh

aws-destroy: ## Delete every AWS resource this project created
	$(AWS_SCRIPTS)/destroy.sh

aws-pause: ## Stop the EC2 instance and the database (stops compute charges)
	$(AWS_SCRIPTS)/pause.sh

aws-resume: ## Start them again and print the new URL
	$(AWS_SCRIPTS)/resume.sh

aws-status: ## Show what is running and where
	$(AWS_SCRIPTS)/status.sh

aws-email-url: ## Email the current URL to the registered address again
	$(AWS_SCRIPTS)/status.sh --notify

aws-logs: ## Show recent service logs from the instance
	$(AWS_SCRIPTS)/logs.sh

aws-smoke: ## Run the smoke test against the AWS deployment (needs APP_PASSWORD)
	INSECURE=1 BASIC_AUTH="admin:$$APP_PASSWORD" scripts/smoke-test.sh "$$($(AWS_SCRIPTS)/status.sh --url)"

##@ Help
.PHONY: help
help: ## Show this help
	@awk 'BEGIN {FS = ":.*##"; printf "\nUsage: make \033[36m<target>\033[0m\n"} \
		/^[a-zA-Z_-]+:.*?##/ { printf "  \033[36m%-14s\033[0m %s\n", $$1, $$2 } \
		/^##@/ { printf "\n\033[1m%s\033[0m\n", substr($$0, 5) }' $(MAKEFILE_LIST)
