# Наблюдаемость

Метрики: `GET /actuator/prometheus`. Суффиксы `_total`, `_seconds_count`, `_seconds_sum` добавляет Micrometer.
Все значения метрик и числовые поля логов имеют происхождение [замер этого запуска]. Настройки порогов - [параметр стенда].

| Метрика | Что говорит | Чего не подтверждает |
|---|---|---|
| `consumer_lag` | Разность последнего опубликованного offset и подтвержденного offset в выделенном топике | Применение каждого изменения, содержимое и ответ конкретному запросу |
| `consumer_position` | Последний обработанный номер outbox | Закрытие пропущенных обязательств |
| `http_server_requests_seconds_*` по `status` | Код и длительность HTTP-вызова | Версию и правильность карточки |
| `cache_hits_total / (cache_hits_total + cache_misses_total)` | Долю попаданий за выбранное окно | Актуальность содержимого попадания |
| `cache_hits_below_floor` | Случаи нарушения планки в результате атомарного чтения; ожидается ноль | Скорость прихода следующей версии |
| `cache_publish_rejected_total` | Поздние публикации отклонены | Доставку новой версии |
| `cache_floor_missing_total` | Потеря свидетельства о нижней границе | Причину потери ключа |
| `cache_guarded_miss_total` | Значение отсутствует или ниже планки | Состояние канона |
| `obligations_open`, `obligation_oldest_open_seconds` | Число и возраст ожидающих подтверждения | Версию отдельного GET |
| `obligation_violated_total` | Просрочка впервые записана наблюдателем или поздним подтверждением после commit | Последующую починку; `violated_at` сохраняется при подтверждении |
| `obligation_unconfirmed_total` | Применение завершилось DLT | Доставку: DLT обязательство не подтверждает |
| `completed_frontier` | Границу по видимым обязательствам при транзакционной сериализации выдачи номеров persons | Плотную последовательность номеров outbox |
| `token_read_completed_total{path}` | Успех по пути cache, projection, wait или canon | Отсутствие изменений после версии токена |
| `token_read_pending_total{reason}` | Отдельные причины condition_not_met и verification_unavailable | Успех; PENDING считается отдельно |
| `canon_fallback_requests_total` | Допуски резервных чтений | Успешные ответы; допустившийся запрос может завершиться PENDING |
| `canon_fallback_rps` | Среднюю частоту допусков за время жизни процесса | Частоту за короткое окно; для нее нужен `rate(canon_fallback_requests_total[1m])` |
| `canon_fallback_rejected_total`, `canon_fallback_in_flight` | Отказы без очереди и текущую работу | Здоровье всего канона |
| `canon_command_duration_seconds_*`, `canon_fallback_duration_seconds_*` | Раздельные задержки команд и резервных чтений | Переносимость измерений на другие системы |
| `guard_decisions_total{result}`, `guard_lock_wait_seconds_*` | Исход решения и ожидание employment | Полноту внешнего источника |
| `reconcile_checked_total`, `reconcile_mismatch_total`, `reconcile_deferred_total`, `reconcile_duration_seconds_*` | Результат и стоимость сравнения; разные версии отложены | Автоматическое исправление содержимого |
| `source_watermark_age_seconds` | Возраст отметки полноты, отрицательное значение означает ее отсутствие | Полноту после указанного времени |
| `external_completeness_not_claimed` | Число решений с отдельным признаком NOT_CLAIMED | Ошибочность самих решений |
| `incident_original_condition_met` | Результат последнего повтора исходного запроса | Восстановление остальных запросов |

Номера в именах сценариев, форматах и окнах запросов в этой документации - [параметр стенда].
Лог чтения содержит `person`, `revision`, `path`. PENDING содержит `revision=unknown` и `reason`.
Время `acceptedAt` в карточке относится к приему версии каноном. Оно не означает полноту внешнего источника.
Счетчики живут до перезапуска приложения. Сценарии сбрасывают данные, сохраняя накопленные счетчики.

## Полный локальный стек

```bash
make up
make demo ID=S03
make check
make reports
```

`make up` собирает приложение внутри Docker. `make check` требует Python, запускает S01, S03, S07, S09 и S12 и меняет синтетические данные. Проверка опрашивает API хранилищ с ограниченным сроком ожидания, затем сохраняет результат в `build/reports/observability/check.json`.

Пути доставки:

```mermaid
flowchart LR
    App["freshproof"] -->|"/actuator/prometheus"| Scrape["Alloy: scrape"]
    Scrape -->|"remote_write"| Mimir["Mimir"]
    App -->|"JSON-файл"| Logs["Alloy: file + JSON"]
    Logs --> Loki["Loki"]
    App -->|"OTLP HTTP"| OTLP["Alloy: receiver, limiter, batch"]
    OTLP -->|"OTLP gRPC"| Tempo["Tempo"]
    Mimir --> Grafana["Grafana"]
    Loki --> Grafana
    Tempo --> Grafana
```

Alloy читает только выделенный том логов приложения. Доступ к Docker socket и сбор логов остальных контейнеров ему не нужны. Метрики самого Alloy, Loki, Mimir и Tempo опрашиваются отдельно; `up` показывает результат сбора, а не корректность предметных данных.

### Адреса и хранение

Числа портов, объемов, интервалов, вероятности выборки и срока хранения - [параметр стенда].

| Компонент | Адрес с машины | Режим |
|---|---|---|
| Grafana | `http://localhost:53000` | Просмотр без входа; локальный admin / freshproof_local |
| Loki | `http://localhost:53100` | Одиночный процесс, файловое хранилище |
| Mimir | `http://localhost:59009` | Одиночный процесс, файловое хранилище |
| Tempo | `http://localhost:53200` | Одиночный процесс, локальные WAL и блоки |
| Alloy | `http://localhost:52345` | Компоненты и readiness |
| OTLP HTTP Alloy | `http://localhost:14318` | Прием трейсов, путь `/v1/traces` |

Опубликованные порты привязаны к localhost. Внутренний адрес приложения доступен контейнерам сети compose; наружу опубликован только локальный порт.

Метрики приложения собираются через 5 с, компонентов - через 15 с. У Alloy есть WAL remote_write, файловые позиции и ограничение памяти приемника трейсов. JSON-файл приложения ротируется по 10 МБ с пределом 70 МБ. Для хранилищ задан срок 24 ч. Очистка данных выполняется фоновыми механизмами хранилищ и не обязана сработать точно в момент истечения срока.

`make down` сохраняет именованные тома телеметрии и отчетов. Сценарии очищают предметные данные, но не удаляют историю из Loki, Mimir и Tempo. Счетчики приложения обнуляются при его перезапуске; PromQL `rate` и `increase` учитывают сбросы. Отдельной команды необратимого удаления томов Makefile не содержит.

### Дашборды

| UID | Содержание | Сценарии |
|---|---|---|
| `freshproof-overview` | HTTP RPS и p95, лаг, позиция и frontier, обязательства, кэш, JVM, сбор компонентов наблюдаемости | S02, S03, S05, S13 |
| `freshproof-contracts` | Пути токена, раздельные причины PENDING, guard, бюджет, сверка, полнота | S04, S07, S09, S10, S11, S12 |
| `freshproof-logs` | Логи чтений и PENDING, поиск трейсов, переход по TraceID | S01, S03, S07, S12 |

Часть таймеров появляется после первого обращения к соответствующему участку кода. Для данных сверки нужен S04, для отметки полноты - S10. Пустая панель остается пустой; значение не подменяется нулем. Короткие состояния сценариев могут полностью пройти между опросами. Итог сценария и счетчики остаются отдельными свидетельствами.

Панели показывают измерения. Интервалы поиска, частота обновления и пороги панелей заданы конфигурацией. Отрицательный возраст отметки означает ее отсутствие. Значение incident_original_condition_met относится к последнему повтору сохраненного запроса; его нельзя распространять на все чтения.

### Связь логов и трейсов

Профиль `observability` включает Micrometer Tracing с OpenTelemetry и экспортом OTLP через Alloy. Выборка трейсов равна 1.0 [параметр стенда] для учебного потока. HTTP-сервер и Kafka template/listener включают наблюдения. Отсутствие выборки части запросов здесь не используется для оценки надежности.

Spring добавляет `traceId` и `spanId` в MDC. JSON-логи сохраняют их вместе с сообщением. У логов чтения в `message` есть сотрудник, версия и путь. Поля высокой кардинальности не используются как метки Loki или Prometheus.

Анонимный Viewer просматривает дашборды и логи. Для Explore и перехода к трейсу войдите в локальную Grafana как admin / freshproof_local; права Viewer не расширяются.

В дашборде логов разверните запись чтения и выберите поле TraceID, чтобы открыть соответствующий трейс в Tempo. Из трейса настроен обратный запрос в Loki по тому же идентификатору и сервису. Условие перехода проверяется скриптом `make check`: идентификатор из настоящего JSON-лога должен находить трейс приложения в Tempo.

Контекст передается по наблюдаемым HTTP/Kafka-операциям. Явно создаваемые executor-потоки и ручной Java HttpClient могут начинать отдельный контекст. Наличие трейса HTTP-запроса не доказывает, что в нем собраны все фоновые этапы, SQL-запросы и Lua-операции. Календарные часы demo не изменяют временные метки телеметрии.

### Запросы для Explore

```promql
up{job="freshproof"}
cache_hits_below_floor{job="freshproof"}
sum by(reason) (increase(token_read_pending_total{job="freshproof"}[5m]))
sum by(path) (increase(token_read_completed_total{job="freshproof"}[5m]))
rate(canon_fallback_requests_total{job="freshproof"}[1m])
```

```logql
{service_name="freshproof"} |= "read person="
{service_name="freshproof"} |= "path=pending"
{service_name="freshproof"} | json | traceId="ИДЕНТИФИКАТОР_ИЗ_ЛОГА"
```

```traceql
{ resource.service.name = "freshproof" }
```

Окна запросов - [параметр стенда]. Конфигурации и закрепленные версии образов находятся в `compose.yaml` и `observability/`. Обновление provisioning требует запуска Grafana с соответствующими файлами; UI-копия дашборда не заменяет версию в репозитории.

### Проверка конфигурации и диагностика

```bash
make config
make status
make logs SERVICE=alloy
make logs SERVICE=mimir
make logs SERVICE=tempo
make logs SERVICE=loki
make logs SERVICE=app
```

`make config` проверяет compose и синтаксис Alloy. `make check` проверяет фактическую доставку и запросы PromQL панелей. Ни одна из этих проверок не заменяет функциональные сценарии предметного контракта.

Для исходного режима разработки без телеметрии используйте `make dev`. Не держите его одновременно с контейнерным приложением на той же базе. Профиль observability можно запустить на машине отдельно, но штатный scrape-адрес Alloy и том логов настроены на приложение из compose.

Использованные первичные справочники: [Micrometer Tracing в Spring Boot](https://docs.spring.io/spring-boot/3.5/reference/actuator/tracing.html), [структурированные логи Spring Boot](https://docs.spring.io/spring-boot/3.5/reference/features/logging.html), [прием трейсов Alloy](https://grafana.com/docs/tempo/latest/set-up-for-tracing/instrument-send/set-up-collector/grafana-alloy/), [монолитный Mimir](https://grafana.com/docs/mimir/latest/get-started/), [provisioning Grafana](https://grafana.com/docs/grafana/latest/administration/provisioning/).
