# freshproof

Учебный стенд на синтетических данных. Условия исходного задания приоритетнее общих рекомендаций.

## Команды

Нужен JDK 21 [параметр стенда], `JAVA_HOME` указывает на него.

```bash
docker compose up -d
./gradlew bootRun
./demo list
./demo S03
./demo all
./demo incident-check
./gradlew test
./gradlew test -Drace.repetitions=20
postman collection run postman/freshproof.postman_collection.json --no-report-events
```

Количество повторов гонок в последней команде - [параметр стенда]. Тесты требуют Docker, ошибки доступа не скрываются пропуском тестов.
Не отправлять изменения в удаленный репозиторий без отдельного поручения.

## Структура

`src/main/java/dev/freshproof`: canon, outbox, consumer, projection, cache, api, token, obligation, reconcile, guard, external, budget, demo, config.
SQL миграций: `src/main/resources/db/migration`. Lua: `src/main/resources/lua`.
Сценарии и проверки исходов: `demo/ScenarioService`. Те же методы вызывают интеграционные тесты и HTTP API.
Отчеты: `build/reports/scenarios`. Контракты: `docs/contracts`. Матрица: `docs/COVERAGE.md`.

## Инварианты

- Источник, единая версия, outbox и обязательство создаются одной транзакцией.
- Проекцию пишет consumer, включая пакетную подготовку начального снимка для сверки.
- Все записи Redis проходят CardCache. Floor, публикация и чтение атомарны через Lua.
- Consumer подтверждает обязательство после фиксации проекции и успешного raiseFloor.
- Нет свидетельства - нет подтверждения. `verification_unavailable` и `condition_not_met` имеют разные значения и счетчики.
- При токене версия ниже требуемой не возвращается. Один дедлайн на всю цепочку.
- Guard и увольнение блокируют одну строку employment. `command_id` идемпотентен.
- Для гонок использовать DemoGate и реальные блокировки. Thread.sleep запрещен.
- `/demo/**` доступен только в demo/test. Обычный профиль standard проверяется отдельным HTTP-тестом.
- Тексты на русском: е, прямые кавычки, дефис. Каждое число в выводе помечать происхождением.
- Не добавлять имена людей, компании, контакты, реальные данные и утверждения о применимости измерений к другим системам.

<!-- postman-cli:installation:start -->
Postman CLI is installed on this device, and can be used for API Engineering work.
<!-- postman-cli:installation:end -->
