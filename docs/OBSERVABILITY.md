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
| `obligation_violated_total` | Наблюдатель нашел просроченное обязательство | Последующую починку; `violated_at` сохраняется при подтверждении |
| `obligation_unconfirmed_total` | Применение завершилось DLT | Доставку: DLT обязательство не подтверждает |
| `completed_frontier` | Границу по устойчиво видимым обязательствам, с фильтром txid | Плотную последовательность номеров outbox |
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
