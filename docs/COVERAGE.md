# Покрытие доклада

Номера слайдов и коды сценариев: [параметр стенда]. Используются номера, напечатанные на слайдах.
Каждый метод интеграционного теста сценария вызывает тот же `ScenarioService`, что HTTP-обертка.
Поведение без техники считается успехом, когда проблема воспроизведена и проверена.

| Концепция | Слайды | Сценарий | Интеграционный тест | Что видит зритель |
|---|---|---|---|---|
| версия присваивается каноном и едет до ответа API | 5-6 | S01 | `ScenarioIntegrationTest.S01` | Версия 41 в каноне, outbox, Kafka, проекции, кэше и HTTP-ответе |
| три действия, три обещания | 6 | S14 и README | `ScenarioIntegrationTest.S14` | Семь полей каждого контракта напечатаны рядом со сценариями-свидетельствами |
| метрики компонентов молчат о конкретном ответе | 7, 10, 11 | S02 | `ScenarioIntegrationTest.S02` | HTTP 200, лаг 0; пользователь получил 7, канон хранит 8; измерена доля попаданий |
| чтение из канона: когда уместно и когда нет | 8-9 | S11, политика `canon-always` | `ScenarioIntegrationTest.S11` | Пределы 20 %, 50 %, 20 %; измерены u, l и RPS; bulkhead сохранил резерв команд |
| гонка загрузчика кэша и проекции | 12 | S03 | `ScenarioIntegrationTest.S03` | plain и повторное удаление: 7; floor: 8; потеря floor: MISS; floor не ускоряет доставку |
| отложенная инвалидация не лечит; кэш теряет номер версии | 13 | S03 | `ScenarioIntegrationTest.S03` | plain и повторное удаление: 7; floor: 8; потеря floor: MISS; floor не ускоряет доставку |
| floor: raiseFloor, publishIfEligible, guardedGet | 14 | S03 | `ScenarioIntegrationTest.S03` | plain и повторное удаление: 7; floor: 8; потеря floor: MISS; floor не ускоряет доставку |
| что floor дает и чего не дает; потеря floor | 15 | S03 | `ScenarioIntegrationTest.S03` | plain и повторное удаление: 7; floor: 8; потеря floor: MISS; floor не ускоряет доставку |
| два исхода одного потока: без floor и с floor | 16 | S03, отчет | `ScenarioIntegrationTest.S03` | plain и повторное удаление: 7; floor: 8; потеря floor: MISS; floor не ускоряет доставку |
| расхождение содержимого при равных версиях | 18 | S04 | `ScenarioIntegrationTest.S04` | Обе версии 12, статусы разные; same-mapper пропустил дефект, независимый SQL нашел; замер обхода |
| эталон считается отдельно от маппера | 19 | S04 | `ScenarioIntegrationTest.S04` | Обе версии 12, статусы разные; same-mapper пропустил дефект, независимый SQL нашел; замер обхода |
| цена полного обхода | 20 | S04 | `ScenarioIntegrationTest.S04` | Обе версии 12, статусы разные; same-mapper пропустил дефект, независимый SQL нашел; замер обхода |
| лаг ноль, изменение не применено; completedFrontier | 21 | S05 | `ScenarioIntegrationTest.S05` | 1042: OPEN -> VIOLATED; frontier 1041 при позиции 1044; DLT: UNCONFIRMED; пропуск sequence разрешен |
| обязательство и его статусы; DLT | 22 | S05 | `ScenarioIntegrationTest.S05` | 1042: OPEN -> VIOLATED; frontier 1041 при позиции 1044; DLT: UNCONFIRMED; пропуск sequence разрешен |
| STOP или CONTINUE; зависимые изменения | 23 | S06 | `ScenarioIntegrationTest.S06` | STOP задержал другие ключи; CONTINUE применил их; полный снимок перекрыл пропуск; зависимые события припаркованы |
| токен "не старее N", поля токена, версия в ответе | 24-25 | S07 | `ScenarioIntegrationTest.S07` | Ответ не ниже 41 или PENDING; пути cache, projection, wait, canon; остаток общего дедлайна |
| три пути, один дедлайн | 26 | S07 | `ScenarioIntegrationTest.S07` | Ответ не ниже 41 или PENDING; пути cache, projection, wait, canon; остаток общего дедлайна |
| PENDING как исход | 27 | S07 | `ScenarioIntegrationTest.S07` | Ответ не ниже 41 или PENDING; пути cache, projection, wait, canon; остаток общего дедлайна |
| токен выполнен, а команду выполнять нельзя | 28-30 | S08 | `ScenarioIntegrationTest.S08` | Токен 41 выполнен, by-card записал APPROVED при каноне 42 TERMINATED; guard отказал |
| check-then-act в каноне | 31 | S09 | `ScenarioIntegrationTest.S09` | Check-then-act ошибся; guard дал оба корректных порядка; повтор command_id сохранил решение; FOR SHARE удержал увольнение |
| guard, оба порядка, идемпотентность | 32 | S09 | `ScenarioIntegrationTest.S09` | Check-then-act ошибся; guard дал оба корректных порядка; повтор command_id сохранил решение; FOR SHARE удержал увольнение |
| цена guard | 33 | S09 | `ScenarioIntegrationTest.S09` | Check-then-act ошибся; guard дал оба корректных порядка; повтор command_id сохранил решение; FOR SHARE удержал увольнение |
| канон еще не получил изменение | 34 | S10 | `ScenarioIntegrationTest.S10` | 17:30 событие, 17:32 решение, 17:33 доставка; признаки разделены; старая отметка запретила команду; решение на пересмотре |
| полнота внешнего источника; два признака в решении | 35-36 | S10 | `ScenarioIntegrationTest.S10` | 17:30 событие, 17:32 решение, 17:33 доставка; признаки разделены; старая отметка запретила команду; решение на пересмотре |
| модель q, u, l, C; пределы 20 % и 50 % | 37-39 | S11 | `ScenarioIntegrationTest.S11` | Пределы 20 %, 50 %, 20 %; измерены u, l и RPS; bulkhead сохранил резерв команд |
| резерв канона для команд | 40 | S11 | `ScenarioIntegrationTest.S11` | Пределы 20 %, 50 %, 20 %; измерены u, l и RPS; bulkhead сохранил резерв команд |
| два исхода проверки | 41 | S12 | `ScenarioIntegrationTest.S12` | Разные причины и счетчики PENDING; своя правка читается, неподтвержденная команда не выполняется |
| одно состояние, разные действия, разные ответы | 42 | S12 | `ScenarioIntegrationTest.S12` | Разные причины и счетчики PENDING; своя правка читается, неподтвержденная команда не выполняется |
| поведение при перегрузке по типам действий | 43 | S12 | `ScenarioIntegrationTest.S12` | Разные причины и счетчики PENDING; своя правка читается, неподтвержденная команда не выполняется |
| общий дефект, скрытая очередь, ложное восстановление | 44 | S13 | `ScenarioIntegrationTest.S13` | rate-only накопил работу; bulkhead ограничил ее; лаг 0 оставил старый GET; повтор исходного условия подтвердил восстановление |
| инцидент закрывается повтором исходного запроса | 44 | S13 | `ScenarioIntegrationTest.S13` | rate-only накопил работу; bulkhead ограничил ее; лаг 0 оставил старый GET; повтор исходного условия подтвердил восстановление |
| контракт на ендпоинт, семь полей | 46 | S14 | `ScenarioIntegrationTest.S14` | Семь полей каждого контракта напечатаны рядом со сценариями-свидетельствами |

Проверка ссылок: `DocumentationTest.coverageReferencesExistingScenariosAndTests`.
Поля и привязка всех предметных ендпоинтов: `DocumentationTest.contractsHaveEveryFieldAndCoverApiMethods`.
Дополнительные проверки: `ScenarioIntegrationTest.tokenNeverReturnsOlderUnderParallelLoad`, `StandardProfileIntegrationTest.demoEndpointsAreAbsent`.

## Регрессии после ревью

Все перечисленные интеграционные проверки выполняются на PostgreSQL, Kafka и Redis через Testcontainers.

| Поведение | Проверки |
|---|---|
| Потеря floor при позднем загрузчике и публикации с токеном | `ScenarioIntegrationTest.lostFloorRejectsDelayedSnapshot`, `ScenarioIntegrationTest.tokenPublicationRecoversFloorFromCurrentProjection` |
| Конкурентный ремонт и отсутствующая проекция | `ScenarioIntegrationTest.concurrentFloorRecoveryAndMissingProjection`, `ScenarioIntegrationTest.floorRecoveryUsesTokenDeadlineWhileProjectionLocked` |
| Порядок XID и seq, откат, пропуск от TRIP | `ScenarioIntegrationTest.completedFrontierRespectsInFlightTransactionVisibility` |
| Позднее подтверждение, граница срока, повтор и откат счетчика | `ScenarioIntegrationTest.lateConfirmationRecordsViolationOnce`, `ScenarioIntegrationTest.observationAndDeadlineBoundaryDoNotDoubleCount` |
| Пауза listener после ошибки и возобновление | `ScenarioIntegrationTest.stopPolicyBlocksFollowingRecordWithoutArmedGate` |
| Сохранение состояния при ошибке id сценария | `ScenarioIntegrationTest.unknownScenarioPreservesEpochAndData` |
| Последовательный и конкурентный конфликт владельцев | `ScenarioIntegrationTest.tripOwnerConflictReturns409WithoutAction`, `ScenarioIntegrationTest.concurrentTripOwnersKeepOneDecisionAndAction` |
| Реальный HTTP при проверке инцидента и обработка отказов | `ScenarioIntegrationTest.incidentCheckTraversesHttp`, `IncidentCheckTest.httpAndDecodingFailuresClearPreviousSuccess` |
| Реестр сценариев и матрица покрытия | `ScenarioIntegrationTest.coverageUsesRegisteredScenarios` |
| Допустимые режимы и ошибочная конфигурация | `DocumentationTest.invalidModesFailDuringConfiguration`, `DocumentationTest.documentedModesAreAccepted` |
| Измерения S03 с другими версиями и экранирование HTML | `DocumentationTest.comparisonRendersObservedVersionsAndEscapesHtml` |
