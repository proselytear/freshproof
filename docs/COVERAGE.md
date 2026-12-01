# Покрытие доклада

Номера слайдов и коды сценариев: [параметр стенда]. Используются номера, напечатанные на слайдах.
Каждый метод интеграционного теста сценария вызывает тот же `ScenarioService`, что HTTP-обертка.
Поведение без техники считается успехом, когда проблема воспроизведена и проверена.

| Концепция | Слайды | Сценарий | Интеграционный тест | Что видит зритель |
|---|---|---|---|---|
| версия присваивается каноном и едет до ответа API | 5-6 | S01 | `ScenarioIntegrationTest.S01` | версия присваивается каноном и едет до ответа API |
| три действия, три обещания | 6 | S14 и README | `ScenarioIntegrationTest.S14` | три действия, три обещания |
| метрики компонентов молчат о конкретном ответе | 7, 10, 11 | S02 | `ScenarioIntegrationTest.S02` | метрики компонентов молчат о конкретном ответе |
| чтение из канона: когда уместно и когда нет | 8-9 | S11, политика `canon-always` | `ScenarioIntegrationTest.S11` | чтение из канона: когда уместно и когда нет |
| гонка загрузчика кэша и проекции | 12 | S03 | `ScenarioIntegrationTest.S03` | гонка загрузчика кэша и проекции |
| отложенная инвалидация не лечит; кэш теряет номер версии | 13 | S03 | `ScenarioIntegrationTest.S03` | отложенная инвалидация не лечит; кэш теряет номер версии |
| floor: raiseFloor, publishIfEligible, guardedGet | 14 | S03 | `ScenarioIntegrationTest.S03` | floor: raiseFloor, publishIfEligible, guardedGet |
| что floor дает и чего не дает; потеря floor | 15 | S03 | `ScenarioIntegrationTest.S03` | что floor дает и чего не дает; потеря floor |
| два исхода одного потока: без floor и с floor | 16 | S03, отчет | `ScenarioIntegrationTest.S03` | два исхода одного потока: без floor и с floor |
| расхождение содержимого при равных версиях | 18 | S04 | `ScenarioIntegrationTest.S04` | расхождение содержимого при равных версиях |
| эталон считается отдельно от маппера | 19 | S04 | `ScenarioIntegrationTest.S04` | эталон считается отдельно от маппера |
| цена полного обхода | 20 | S04 | `ScenarioIntegrationTest.S04` | цена полного обхода |
| лаг ноль, изменение не применено; completedFrontier | 21 | S05 | `ScenarioIntegrationTest.S05` | лаг ноль, изменение не применено; completedFrontier |
| обязательство и его статусы; DLT | 22 | S05 | `ScenarioIntegrationTest.S05` | обязательство и его статусы; DLT |
| STOP или CONTINUE; зависимые изменения | 23 | S06 | `ScenarioIntegrationTest.S06` | STOP или CONTINUE; зависимые изменения |
| токен "не старее N", поля токена, версия в ответе | 24-25 | S07 | `ScenarioIntegrationTest.S07` | токен "не старее N", поля токена, версия в ответе |
| три пути, один дедлайн | 26 | S07 | `ScenarioIntegrationTest.S07` | три пути, один дедлайн |
| PENDING как исход | 27 | S07 | `ScenarioIntegrationTest.S07` | PENDING как исход |
| токен выполнен, а команду выполнять нельзя | 28-30 | S08 | `ScenarioIntegrationTest.S08` | токен выполнен, а команду выполнять нельзя |
| check-then-act в каноне | 31 | S09 | `ScenarioIntegrationTest.S09` | check-then-act в каноне |
| guard, оба порядка, идемпотентность | 32 | S09 | `ScenarioIntegrationTest.S09` | guard, оба порядка, идемпотентность |
| цена guard | 33 | S09 | `ScenarioIntegrationTest.S09` | цена guard |
| канон еще не получил изменение | 34 | S10 | `ScenarioIntegrationTest.S10` | канон еще не получил изменение |
| полнота внешнего источника; два признака в решении | 35-36 | S10 | `ScenarioIntegrationTest.S10` | полнота внешнего источника; два признака в решении |
| модель q, u, l, C; пределы 20 % и 50 % | 37-39 | S11 | `ScenarioIntegrationTest.S11` | модель q, u, l, C; пределы 20 % и 50 % |
| резерв канона для команд | 40 | S11 | `ScenarioIntegrationTest.S11` | резерв канона для команд |
| два исхода проверки | 41 | S12 | `ScenarioIntegrationTest.S12` | два исхода проверки |
| одно состояние, разные действия, разные ответы | 42 | S12 | `ScenarioIntegrationTest.S12` | одно состояние, разные действия, разные ответы |
| поведение при перегрузке по типам действий | 43 | S12 | `ScenarioIntegrationTest.S12` | поведение при перегрузке по типам действий |
| общий дефект, скрытая очередь, ложное восстановление | 44 | S13 | `ScenarioIntegrationTest.S13` | общий дефект, скрытая очередь, ложное восстановление |
| инцидент закрывается повтором исходного запроса | 44 | S13 | `ScenarioIntegrationTest.S13` | инцидент закрывается повтором исходного запроса |
| контракт на ендпоинт, семь полей | 46 | S14 | `ScenarioIntegrationTest.S14` | контракт на ендпоинт, семь полей |

Проверка ссылок: `DocumentationTest.coverageReferencesExistingScenariosAndTests`.
Поля и привязка всех предметных ендпоинтов: `DocumentationTest.contractsHaveEveryFieldAndCoverApiMethods`.
Дополнительные проверки: `ScenarioIntegrationTest.tokenNeverReturnsOlderUnderParallelLoad`, `StandardProfileIntegrationTest.demoEndpointsAreAbsent`.
