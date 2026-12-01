# freshproof

Учебный стенд к докладу ["Верить нельзя проверить"](https://highload.ru/moscow/2026/abstracts/11141043).

Автор: 

PostgreSQL - канон. Изменение проходит через outbox, Kafka, consumer, проекцию и Redis в API.
Сценарии показывают проблему, технику и ее границу. Все данные синтетические.
Измерения относятся к текущему запуску на этой машине. Стенд не делает заявлений о других системах.

## Первый запуск

Цель знакомства - первый сценарий за 5 минут [параметр стенда]. Время загрузки образов и зависимостей зависит от сети.
Нужны работающий Docker, JDK 21 [параметр стенда] и curl. `JAVA_HOME` должен указывать на этот JDK.
Gradle устанавливается через wrapper. На macOS JDK можно выбрать командой `export JAVA_HOME=$(/usr/libexec/java_home -v 21)`.

```bash
docker compose up -d
./gradlew bootRun
```

В другом терминале того же каталога:

```bash
./demo list
./demo S03
# Остальные сценарии последовательно:
./demo all
./demo incident-check
```

Команды очистки и сценарии работают только с выделенной базой стенда. Каждый сценарий готовит свое состояние.
Во время сценария оставьте ручные вызовы изменения данных до его окончания.
Порты приложения и инфраструктуры привязаны к localhost. Профиль по умолчанию - `demo`.
Вне `demo` и `test` ендпоинты `/demo/**` отсутствуют:

```bash
./gradlew bootRun --args='--spring.profiles.active=standard'
```

Если локальные порты заняты, параметры инфраструктуры задаются в `compose.yaml`; соответствующие настройки приложения доступны через `DB_URL`, `REDIS_PORT`, `KAFKA_BOOTSTRAP`, `SERVER_PORT`.
Для другой HTTP-точки CLI задайте `FRESHPROOF_URL`.
Остановка стенда: `docker compose down`. Данные контейнера PostgreSQL при пересоздании не сохраняются.

## Сценарии

Коды сценариев, номера слайдов, версии и время исходных примеров в таблице - [параметр стенда].
Используются номера, напечатанные на слайдах. Промежуточные кадры PPTX не меняют номера.

| Сценарий | Слайды | Наблюдаемый исход |
|---|---|---|
| S01 | 5-6 | Единая версия проходит весь конвейер |
| S02 | 7, 10-11 | Лаг ноль и успешный HTTP при старом ответе |
| S03 | 12-16 | plain и повторное удаление возвращают 7; floor возвращает 8; потеря floor дает MISS |
| S04 | 18-20 | Равные версии скрывают ошибку статуса; независимый SQL находит ее; цена обхода |
| S05 | 21-22 | Пропуск 1042 при нулевом лаге; обязательство VIOLATED; DLT и пропуски sequence |
| S06 | 23 | STOP, CONTINUE, перекрывающий снимок и парковка по ключу |
| S07 | 24-27 | Токен не старее 41, пути чтения, один дедлайн и разные PENDING |
| S08 | 28-30 | Токен выполнен, команда по старой карточке все равно ошибочна |
| S09 | 31-33 | Check-then-act, оба порядка guard, повторы команды и FOR SHARE |
| S10 | 34-36 | Окно внешнего события, отметка полноты и пересмотр решения |
| S11 | 37-40 | Формула цены, измеренная нагрузка и резерв канона для команд |
| S12 | 41-43 | Два исхода проверки и политика для разных действий |
| S13 | 44 | Общий дефект, скрытая работа, ложное восстановление, повтор исходного GET |
| S14 | 46 | Контракты действий с полями и сценариями-свидетельствами |

Три действия имеют разные обещания:

| Действие | Обещание | Свидетельство |
|---|---|---|
| Открыть карточку | Доставка изменения в пределах 30 с [параметр стенда]; отдельный GET может отдать старое | Обязательство закрыто в срок |
| Перечитать свою правку | Правка учтена | Версия ответа не ниже токена |
| Подтвердить командировку | Сотрудник ACTIVE в точке решения | Guard и решение в одной транзакции |

## Как читать вывод

`[параметр стенда]` - заданное исходное состояние или настройка.
`[расчет]` - формула из параметров.
`[замер этого запуска]` - результат работы приложения на этой машине.
Номера шагов, сотрудников и версий тоже имеют происхождение, указанное в строках и заголовке отчета.

В небезопасном режиме ожидается строка "проблема воспроизведена". Это успешная проверка сценария.
В конце выводятся "итог:" и "что это подтверждает / чего не подтверждает".
Отчеты каждого прогона: `build/reports/scenarios/<id>.md` и `<id>.html`.
Отчет для слайда гонки: [S03.html](build/reports/scenarios/S03.html). Он содержит все режимы и границы, пригоден для снимка без сети.

## API

```bash
curl -sS http://localhost:8080/persons/42
curl -sS -X PATCH http://localhost:8080/persons/42/phone \
  -H 'Content-Type: application/json' -d '{"phone":"+1-202-555-0141"}'
# token берется из PATCH:
curl -sS http://localhost:8080/persons/42 -H "X-Min-Revision-Token: $token"
curl -sS -X POST http://localhost:8080/trips/1/approve \
  -H 'Content-Type: application/json' -d '{"person":42,"commandId":"example-command"}'
curl -sS http://localhost:8080/actuator/prometheus
```

Все числа HTTP-примеров - [параметр стенда]. Сначала запустите S01 для создания карточки.
GET без токена возвращает карточку с `revision`, `epoch`, `acceptedAt`.
PATCH возвращает принятую версию и подписанный токен.
GET с токеном возвращает `status`, `reason`, `card`, `path`, `remainingMs`; при успехе версия лежит в `card.revision`.
HTTP 202 [параметр стенда] означает PENDING. `reason=condition_not_met` отличается от `verification_unavailable`.
При PENDING карточка отсутствует. Ошибочный токен отклоняется.
Команда возвращает APPROVED, REJECTED с причиной condition_not_met или UNAVAILABLE с причиной verification_unavailable.
В решении есть `basisRevision`, время и отдельный признак полноты внешнего источника.

Управление сбоями, только demo: `POST /demo/faults/consumer/skip/{seq}`, `fail/{seq}`, `stop`, `resume`, `unblock/{person}`;
`/demo/faults/mapper/{enabled}`; `/demo/faults/canon` с JSON `{"unavailable":true,"delayMs":0}`;
`/demo/faults/redis/lose-floor/{person}`; `/demo/faults/external/delay` с `person` и `delayMs`; `/demo/faults/reset`.
Числовые настройки в этих примерах - [параметр стенда].

## Параметры

Значения этой таблицы - [параметр стенда]. Они доступны через свойства Spring в `application.yaml` или переменные окружения.

| Свойство | По умолчанию |
|---|---|
| `freshproof.cache.mode` | floor; также plain, delayed-invalidation |
| `freshproof.cache.value-ttl`, `floor-ttl` | 60 с, 86400 с |
| `freshproof.consumer.on-failure` | continue; также stop |
| `freshproof.read.policy` | projection-then-canon; также cache-only, canon-always, canon-first |
| `freshproof.read.deadline-ms`, `canon-reserve-ms` | 300 мс, 100 мс |
| `freshproof.approve.mode` | guard; также by-card, check-then-act |
| `freshproof.reconcile.reference`, `rows` | independent; также same-mapper; 100000 карточек |
| `freshproof.budget.mode`, `rate`, `concurrent`, `scale` | rate-and-bulkhead; также none, rate-only; 200 RPS, 20, 0.1 |
| `freshproof.external.watermark`, `max-age-seconds` | off; также required; 30 с |

Сценарии временно меняют режимы и возвращают конфигурацию после прогона.
Часы обязательств и внешнего источника в demo управляемые. Дедлайн чтения измеряется монотонным временем.

## Проверки и структура

```bash
./gradlew test
./gradlew test -Drace.repetitions=20
postman collection run postman/freshproof.postman_collection.json --no-report-events
```

Количество повторов - [параметр стенда]. Тесты поднимают собственные PostgreSQL, Kafka и Redis через Testcontainers.
Отсутствие Docker завершает тесты ошибкой. `ScenarioIntegrationTest` запускает те же шаги, что `./demo`.
Гонки используют DemoGate, а guard - настоящие блокировки строк. Thread.sleep для порядка событий не используется.

Пакеты в `src/main/java/dev/freshproof`: `canon`, `outbox`, `consumer`, `projection`, `cache`, `api`, `token`, `obligation`, `reconcile`, `guard`, `external`, `budget`, `demo`, `config`.
Изменения БД - SQL в `src/main/resources/db/migration`. Все записи кэша проходят `CardCache`; Lua в `src/main/resources/lua`.
Проекцию пишет consumer. Пулы канона, проекции и резервных чтений разделены.

[Матрица покрытия](docs/COVERAGE.md), [контракты](docs/contracts), [метрики](docs/OBSERVABILITY.md), [границы](docs/LIMITS.md), [план и допущения](docs/PLAN.md).

[Фактически выполненные проверки и отклонения](docs/VERIFICATION.md).
