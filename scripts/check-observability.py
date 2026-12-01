#!/usr/bin/env python3
"""Local end-to-end telemetry check. Runs demo scenarios, resetting their synthetic data."""
import json
import os
import re
import time
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path

APP = os.getenv('FRESHPROOF_URL', 'http://localhost:8080').rstrip('/')
GRAFANA = 'http://localhost:' + os.getenv('GRAFANA_PORT', '53000')
MIMIR = 'http://localhost:59009'
LOKI = 'http://localhost:53100'
TEMPO = 'http://localhost:53200'
ALLOY = 'http://localhost:52345'
RESULTS = []
RUN_START_NS = time.time_ns()


def fetch(url, method='GET', raw=False):
    req = urllib.request.Request(url, data=b'' if method == 'POST' else None, method=method)
    with urllib.request.urlopen(req, timeout=30) as response:
        body = response.read().decode()
        return body if raw else json.loads(body)


def eventually(label, check, timeout=120):
    end = time.monotonic() + timeout
    last = 'not ready'
    while time.monotonic() < end:
        try:
            value = check()
            if value:
                RESULTS.append(label)
                print('OK:', label, '[замер этого запуска]', flush=True)
                return value
            last = 'empty result'
        except (urllib.error.URLError, TimeoutError, ValueError, AssertionError, KeyError) as error:
            last = str(error)
        time.sleep(1)
    raise RuntimeError(label + ': ' + last)


def prom(query):
    data = fetch(MIMIR + '/prometheus/api/v1/query?' + urllib.parse.urlencode({'query': query}))
    assert data['status'] == 'success', data
    return data['data']['result']


def logs():
    query = '{service_name="freshproof"} |= "read person="'
    data = fetch(LOKI + '/loki/api/v1/query_range?' + urllib.parse.urlencode({'query': query, 'limit': 1000, 'start': RUN_START_NS}))
    assert data['status'] == 'success', data
    return [json.loads(line) for stream in data['data']['result'] for _, line in stream['values']]


def correlated_trace():
    for record in logs():
        trace_id = record.get('traceId', '')
        if re.fullmatch('[a-f0-9]{32}', trace_id):
            try:
                trace = fetch(TEMPO + '/api/traces/' + trace_id)
                if 'freshproof' in json.dumps(trace):
                    return {'traceId': trace_id, 'message': record['message']}
            except urllib.error.URLError:
                continue
    return None


for name, url in [('API', APP + '/actuator/health'), ('Grafana', GRAFANA + '/api/health')]:
    eventually(name, lambda url=url: fetch(url))
for name, url in [('Loki', LOKI + '/ready'), ('Mimir', MIMIR + '/ready'), ('Tempo', TEMPO + '/ready'), ('Alloy', ALLOY + '/-/ready')]:
    eventually(name, lambda url=url: fetch(url, raw=True))

for scenario in ['S01', 'S03', 'S07', 'S09', 'S12']:
    report = fetch(APP + '/demo/scenarios/' + scenario, method='POST', raw=True)
    assert 'итог:' in report and 'что это подтверждает / чего не подтверждает:' in report, report
    print('OK:', scenario, '[замер этого запуска]', flush=True)

eventually('Alloy -> Mimir: app up', lambda: any(float(x['value'][1]) == 1 for x in prom('up{job="freshproof"}')))
for reason in ['condition_not_met', 'verification_unavailable']:
    eventually('Mimir: PENDING ' + reason, lambda reason=reason: any(float(x['value'][1]) > 0 for x in prom('token_read_pending_total{job="freshproof",reason="' + reason + '"}')))
rows = prom('cache_hits_below_floor{job="freshproof"}')
assert rows and all(float(x['value'][1]) == 0 for x in rows), rows
print('OK: cache_hits_below_floor = 0 [замер этого запуска]', flush=True)
eventually('JSON file -> Alloy -> Loki: read logs', logs)
correlation = eventually('Loki traceId -> Tempo: same read trace', correlated_trace)

datasources = fetch(GRAFANA + '/api/datasources')
assert {'freshproof-mimir', 'freshproof-loki', 'freshproof-tempo'} <= {d['uid'] for d in datasources}
by_uid = {d['uid']: d for d in datasources}
assert by_uid['freshproof-loki']['jsonData']['derivedFields'][0]['url'] == '${__value.raw}'
assert '${__span.traceId}' in by_uid['freshproof-tempo']['jsonData']['tracesToLogsV2']['query']
for uid in ['freshproof-overview', 'freshproof-contracts', 'freshproof-logs']:
    dashboard = fetch(GRAFANA + '/api/dashboards/uid/' + uid)['dashboard']
    assert dashboard['panels'], dashboard
    for panel in dashboard['panels']:
        for target in panel.get('targets', []):
            if panel.get('datasource', {}).get('uid') == 'freshproof-mimir':
                expr = target['expr'].replace('$__rate_interval', '1m').replace('$__range', '5m')
                prom(expr)  # Reject syntax errors even for panels awaiting a scenario.
    print('OK: provisioned dashboard', uid, '[замер этого запуска]', flush=True)
# Check the actual Tempo search used by the dashboard, not only direct trace lookup.
search = fetch(TEMPO + '/api/search?' + urllib.parse.urlencode({'q': '{resource.service.name="freshproof"}', 'limit': 20}))
assert search.get('traces'), search

out = Path('build/reports/observability')
out.mkdir(parents=True, exist_ok=True)
(out / 'check.json').write_text(json.dumps({'checks': RESULTS, 'correlation': correlation, 'dashboards': 3}, ensure_ascii=False, indent=2) + '\n')
print('итог: метрики, логи, трейсы и дашборды проверены [замер этого запуска]')
print('что это подтверждает / чего не подтверждает: локальная доставка телеметрии подтверждена; версия и условия действий проверяются отдельно')
