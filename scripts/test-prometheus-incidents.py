"""Recette SAD-62 sur une application et une base Docker de test isolées.
Les incidents sont exécutés seulement avec --run-incidents. Aucun secret écrit.
"""
import argparse
from concurrent.futures import ThreadPoolExecutor
from html.parser import HTMLParser
from http.cookiejar import CookieJar
import json
import os
from pathlib import Path
import subprocess
import threading
import time
import urllib.error
import urllib.parse
import urllib.request

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("--app-url", default="http://localhost:8080")
parser.add_argument("--prometheus-url", default="http://localhost:9090")
parser.add_argument("--project", required=True)
parser.add_argument("--compose-file", action="append", required=True)
parser.add_argument("--app-service", default="app")
parser.add_argument("--db-service", default="db")
parser.add_argument("--output", required=True)
parser.add_argument("--run-incidents", action="store_true")
args = parser.parse_args()
if not args.run_incidents:
    parser.error("Indiquer --run-incidents uniquement pour une recette Docker isolée.")
for url in (args.app_url, args.prometheus_url):
    if urllib.parse.urlsplit(url).hostname not in ("localhost", "127.0.0.1"):
        parser.error("Cette recette accepte uniquement des URLs locales.")
output = Path(args.output)
output.mkdir(parents=True, exist_ok=True)
compose = ["docker", "compose", "-p", args.project]
for file in args.compose_file:
    compose += ["-f", str(Path(file).resolve())]

def command(*words):
    subprocess.run(compose + list(words), check=True, capture_output=True, text=True)

def save(name, value):
    text = value if isinstance(value, str) else json.dumps(value, ensure_ascii=False, indent=2)
    (output / name).write_text(text, encoding="utf-8")

def api(path):
    with urllib.request.urlopen(args.prometheus_url + path, timeout=10) as response:
        return json.load(response)

def query(expression):
    result = api("/api/v1/query?" + urllib.parse.urlencode({"query": expression}))
    if result["status"] != "success":
        raise RuntimeError(result)
    return result

def state(name):
    return next((a["state"] for a in api("/api/v1/alerts")["data"]["alerts"]
                 if a["labels"]["alertname"] == name), "inactive")

def wait(message, condition, timeout=240):
    print(message, flush=True)
    end = time.monotonic() + timeout
    while time.monotonic() < end:
        try:
            if condition():
                return
        except (OSError, urllib.error.URLError, KeyError):
            pass
        time.sleep(5)
    raise TimeoutError(message)

def is_up():
    rows = query('up{job="stockflow"}')["data"]["result"]
    return bool(rows) and all(row["value"][1] == "1" for row in rows)

class Csrf(HTMLParser):
    value = None
    def handle_starttag(self, tag, attrs):
        values = dict(attrs)
        if tag == "input" and values.get("name") == "_csrf":
            self.value = values.get("value")

user = os.environ["STOCKFLOW_TEST_EMAIL"]
password = os.environ["STOCKFLOW_TEST_PASSWORD"]
opener = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(CookieJar()))
html = opener.open(args.app_url + "/login", timeout=10).read().decode()
csrf = Csrf()
csrf.feed(html)
if not csrf.value:
    raise RuntimeError("Jeton CSRF absent du formulaire de connexion.")
body = urllib.parse.urlencode({"username": user, "password": password, "_csrf": csrf.value}).encode()
response = opener.open(args.app_url + "/login", body, timeout=10)
if urllib.parse.urlsplit(response.url).path != "/":
    raise RuntimeError("Connexion refusée ou changement de mot de passe requis.")
# Prove that the session can actually access a database-backed page.
response = opener.open(args.app_url + "/produits", timeout=10)
if response.status != 200 or "/produits" not in response.url:
    raise RuntimeError("Le compte de recette ne peut pas consulter les produits.")

stop = threading.Event()
lock = threading.Lock()
counts = {"200": 0, "500": 0, "other": 0}
def traffic():
    while not stop.is_set():
        try:
            result = opener.open(args.app_url + "/produits", timeout=8)
            code = str(result.status)
            result.read()
        except urllib.error.HTTPError as error:
            code = str(error.code)
            error.close()
        except OSError:
            code = "other"
        with lock:
            counts[code if code in counts else "other"] += 1
        stop.wait(0.1)

app_stopped = db_stopped = False
try:
    wait("SC-03.1 : cible UP", is_up)
    with urllib.request.urlopen(args.prometheus_url + "/-/ready") as response:
        save("01-prometheus-ready.txt", response.read().decode())
    save("02-targets.json", api("/api/v1/targets"))
    save("03-up-query.json", query('up{job="stockflow"}'))
    save("04-rules.json", api("/api/v1/rules"))
    command("stop", args.app_service)
    app_stopped = True
    wait("SC-03.6 : StockFlowDown pending", lambda: state("StockFlowDown") == "pending")
    save("05a-alerts-pending.json", api("/api/v1/alerts"))
    wait("SC-03.6 : StockFlowDown firing", lambda: state("StockFlowDown") == "firing")
    save("05-alerts-firing.json", api("/api/v1/alerts"))
    command("up", "-d", args.app_service)
    app_stopped = False
    wait("SC-03.6 : application rétablie et alerte résolue", lambda: is_up() and state("StockFlowDown") == "inactive")
    save("06-alerts-resolved.json", api("/api/v1/alerts"))
    # The HTTP session survives this JVM restart only after signing in again.
    csrf = Csrf()
    csrf.feed(opener.open(args.app_url + "/login").read().decode())
    opener.open(args.app_url + "/login", urllib.parse.urlencode({"username":user,"password":password,"_csrf":csrf.value}).encode()).read()
    with ThreadPoolExecutor(max_workers=4) as pool:
        futures = [pool.submit(traffic) for _ in range(4)]
        try:
            time.sleep(30)
            save("03b-request-rate.json", query('sum(rate(http_server_requests_seconds_count{job="stockflow"}[1m]))'))
            command("stop", args.db_service)
            db_stopped = True
            wait("SC-03.7 : erreurs 5xx et HighErrorRate pending", lambda: state("HighErrorRate") == "pending", 180)
            save("07a-errors-pending.json", api("/api/v1/alerts"))
            wait("SC-03.7 : HighErrorRate firing (durée réelle de 5 min)", lambda: state("HighErrorRate") == "firing", 480)
            save("07-errors-5xx.json", {"query":query('sum(rate(http_server_requests_seconds_count{job="stockflow",status=~"5.."}[5m]))'),"alerts":api("/api/v1/alerts"),"http_responses":dict(counts)})
            command("up", "-d", args.db_service)
            db_stopped = False
            wait("SC-03.7 : HighErrorRate résolue après retour DB et trafic sain", lambda: state("HighErrorRate") == "inactive", 480)
            save("07b-errors-resolved.json", api("/api/v1/alerts"))
            save("08-latency-p95.json", query('histogram_quantile(0.95, sum by (le) (rate(http_server_requests_seconds_bucket{job="stockflow"}[5m])))'))
            save("08b-request-rate.json", query('sum(rate(http_server_requests_seconds_count{job="stockflow"}[5m]))'))
            save("08c-heap.json", query('sum(jvm_memory_used_bytes{job="stockflow",area="heap"}) / sum(jvm_memory_max_bytes{job="stockflow",area="heap"})'))
            save("08d-observed-alerts.json", api("/api/v1/alerts"))
        finally:
            stop.set()
            for future in futures:
                future.result()
    print("SC-03.1 à SC-03.9 : observations et incidents enregistrés.", flush=True)
finally:
    stop.set()
    if db_stopped:
        command("up", "-d", args.db_service)
    if app_stopped:
        command("up", "-d", args.app_service)
