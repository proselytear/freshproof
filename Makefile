.DEFAULT_GOAL := help
COMPOSE ?= docker compose
STACK = $(COMPOSE) --profile app --profile observability
ID ?= S03
APP_PORT ?= 8080
GRAFANA_PORT ?= 53000
export APP_PORT GRAFANA_PORT
export FRESHPROOF_URL := http://localhost:$(APP_PORT)
# Select the installed JDK for host builds on macOS; container startup needs no host JDK.
ifeq ($(shell uname -s),Darwin)
JAVA_HOME := $(shell /usr/libexec/java_home -v 21 2>/dev/null)
export JAVA_HOME
endif
.PHONY: help up down restart infra dev build test test-races demo demo-all incident-check logs status check config reports
help: ## Команды стенда
	@awk 'BEGIN {FS = ":.*## "} /^[a-z-]+:.*## / {printf "%-18s %s\n", $$1, $$2}' $(MAKEFILE_LIST)
up: ## Приложение и полный стек наблюдаемости в Docker
	$(STACK) up -d --build --wait --wait-timeout 180
	./scripts/wait-observability.sh
	@printf 'Grafana: http://localhost:$(GRAFANA_PORT)\nAPI: $(FRESHPROOF_URL)\n'
down: ## Остановить контейнеры, сохранив тома телеметрии
	$(STACK) down
restart: ## Перезапустить существующие контейнеры
	$(STACK) restart
	./scripts/wait-observability.sh
infra: ## Только PostgreSQL, Kafka, Redis для локальной разработки
	$(COMPOSE) up -d --wait postgres kafka redis
dev: infra ## Запустить приложение локально через Gradle
	./gradlew bootRun
build: ## Собрать приложение на машине
	./gradlew bootJar
test: ## Интеграционные тесты через Testcontainers
	./gradlew test
test-races: ## Повторить управляемые гонки, число - параметр стенда
	./gradlew test -Drace.repetitions=20
demo: ## Запустить сценарий: make demo ID=S07
	./demo $(ID)
demo-all: ## Все сценарии последовательно
	./demo all
incident-check: ## Повторить исходное условие сразу после S13
	./demo incident-check
logs: ## Логи контейнеров, SERVICE=app для отдельного сервиса
	$(STACK) logs -f --tail=100 $(SERVICE)
status: ## Состояние контейнеров
	$(STACK) ps
config: ## Проверить compose и синтаксис Alloy
	$(STACK) config --quiet
	$(COMPOSE) run --rm --no-deps alloy validate /etc/alloy/config.alloy
check: ## Проверить доставку метрик, логов, трейсов и дашборды (Python 3)
	python3 scripts/check-observability.py
reports: ## Забрать отчеты сценариев из контейнера в build/reports
	mkdir -p build/reports
	$(COMPOSE) cp app:/app/build/reports/scenarios build/reports/
