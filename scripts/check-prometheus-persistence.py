"""Vérifier le reload et la persistance de l'historique de Prometheus (SC-03.11)."""
import argparse
import json
from pathlib import Path
import subprocess
import time
import urllib.parse
import urllib.request

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("--url", default="http://localhost:9090")
parser.add_argument("--project", required=True)
parser.add_argument("--compose-file", action="append", required=True)
parser.add_argument("--output", required=True)
args = parser.parse_args()
if urllib.parse.urlsplit(args.url).hostname not in ("localhost", "127.0.0.1"):
    parser.error("La vérification est réservée à une recette locale.")

def query(expression, timestamp=None):
    params = {"query": expression}
    if timestamp is not None:
        params["time"] = str(timestamp)
    with urllib.request.urlopen(args.url + "/api/v1/query?" + urllib.parse.urlencode(params), timeout=10) as response:
        data = json.load(response)
    if data["status"] != "success":
        raise RuntimeError(data)
    return data

moment = time.time() - 30
before = query('up{job="stockflow"}', moment)
if not before["data"]["result"]:
    raise RuntimeError("Pas de série historique : laisser Prometheus collecter avant ce test.")
with urllib.request.urlopen(urllib.request.Request(args.url + "/-/reload", data=b"", method="POST"), timeout=10) as response:
    reload_status = response.status
if query("prometheus_config_last_reload_successful")["data"]["result"][0]["value"][1] != "1":
    raise RuntimeError("Le rechargement de configuration a échoué.")
compose = ["docker", "compose", "-p", args.project]
for file in args.compose_file:
    compose += ["-f", str(Path(file).resolve())]
subprocess.run(compose + ["restart", "prometheus"], check=True)
for attempt in range(30):
    try:
        with urllib.request.urlopen(args.url + "/-/ready", timeout=3) as response:
            if response.status == 200:
                break
    except OSError:
        time.sleep(2)
else:
    raise TimeoutError("Prometheus n'est pas prêt après redémarrage.")
after = query('up{job="stockflow"}', moment)
if before["data"]["result"] != after["data"]["result"]:
    raise AssertionError("L'historique antérieur au redémarrage n'a pas été conservé.")
output = Path(args.output)
output.mkdir(parents=True, exist_ok=True)
(output / "11-reload-persistence.json").write_text(json.dumps({
    "reload_http_status": reload_status,
    "historical_timestamp": moment,
    "before_restart": before,
    "after_restart": after,
    "history_preserved": True
}, ensure_ascii=False, indent=2), encoding="utf-8")
print("SC-03.11 : reload HTTP 200, redémarrage réussi et historique conservé.")
