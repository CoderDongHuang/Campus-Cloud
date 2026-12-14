"""Prepare existing or fresh local infrastructure. Run from the repository root."""
import json
import os
from pathlib import Path
import re
import subprocess
from urllib.parse import urlencode
from urllib.request import Request, urlopen


def environment():
    for line in Path(".env").read_text(encoding="utf-8-sig").splitlines():
        if line.strip() and not line.lstrip().startswith("#") and "=" in line:
            key, value = line.split("=", 1)
            os.environ.setdefault(key.strip(), value.strip().strip('"').strip("'"))
    for key in ("DB_PASSWORD", "MQ_USER", "MQ_PASSWORD", "CANAL_DB_PASSWORD", "CAMPUS_STREAM_SHARED_KEY"):
        if not os.environ.get(key):
            raise SystemExit(f"Set {key} in .env or process environment")


def docker(*arguments, data=None):
    result = subprocess.run(["docker", *arguments], input=data, text=True, encoding="utf-8",
                            stdout=subprocess.PIPE, stderr=subprocess.PIPE, check=False)
    if result.returncode:
        raise RuntimeError("Docker command failed: " + result.stderr)
    return result.stdout


def property_value(value):
    return value.replace("\\", "\\\\").replace("\n", "\\n").replace("\r", "\\r").replace(" ", "\\ ")


def prepare():
    environment()
    if len(os.environ["CANAL_DB_PASSWORD"].encode("utf-8")) > 32:
        raise SystemExit("CANAL_DB_PASSWORD must be at most 32 UTF-8 bytes for MySQL replica registration")
    runtime = Path("logs/canal-runtime")
    (runtime / "example").mkdir(parents=True, exist_ok=True)
    for name, destination in (("canal.properties", runtime / "canal.properties"),
                              ("instance.properties", runtime / "example/instance.properties")):
        template = Path("campus-scripts/canal", name).read_text(encoding="utf-8")
        rendered = re.sub(r"\$\{([A-Z_]+)\}", lambda match: property_value(os.environ[match[1]]), template)
        destination.write_text(rendered, encoding="utf-8")
    password = os.environ["CANAL_DB_PASSWORD"].replace("\\", "\\\\").replace("'", "''")
    statements = [f"CREATE USER IF NOT EXISTS canal@'%' IDENTIFIED WITH mysql_native_password BY '{password}'",
                  f"ALTER USER canal@'%' IDENTIFIED WITH mysql_native_password BY '{password}'",
                  "GRANT SELECT, REPLICATION SLAVE, REPLICATION CLIENT ON *.* TO canal@'%'"]
    sql = "".join("SET @stmt = CONVERT(0x" + statement.encode().hex() + " USING utf8mb4); "
                  "PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s; " for statement in statements)
    # Password is passed via stdin and container environment, without command-line disclosure.
    docker("exec", "-i", "campus-mysql", "sh", "-c",
           'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot --default-character-set=utf8mb4', data=sql)
    docker("exec", "-i", "campus-mysql", "sh", "-c",
           'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot --default-character-set=utf8mb4',
           data=Path("campus-scripts/sql/V27__product_cqrs.sql").read_text(encoding="utf-8"))
    docker("exec", "campus-rabbitmq", "rabbitmqctl", "set_policy", "product-projection-dlx",
           "^(canal.data.sync.queue|db.sync.product.queue)$",
           json.dumps({"dead-letter-exchange": "dead.letter.exchange", "dead-letter-routing-key": "dead.letter.product"}),
           "--apply-to", "queues")
    # Both rule documents are persisted in Nacos and update running gateways via listeners.
    for filename in ("campus-gateway-flow.json", "campus-gateway-degrade.json"):
        body = urlencode({"tenant": os.environ.get("NACOS_NAMESPACE", "campus-cloud"), "group": "DEFAULT_GROUP", "dataId": filename,
                          "type": "json", "content": Path("campus-scripts/nacos", filename).read_text()}).encode()
        request = Request(os.environ.get("NACOS_URL", "http://localhost:8848") + "/nacos/v1/cs/configs",
                          body, method="POST")
        token = os.environ.get("NACOS_ACCESS_TOKEN")
        if token:
            request.full_url += "?" + urlencode({"accessToken": token})
        with urlopen(request, timeout=10) as response:
            if response.read() != b"true":
                raise RuntimeError("Nacos rule publication failed")
    es = os.environ.get("ELASTICSEARCH_URL", "http://localhost:9200")
    try:
        with urlopen(es + "/campus_product_spu", timeout=10):
            pass
    except __import__("urllib.error", fromlist=["HTTPError"]).HTTPError as error:
        if error.code != 404:
            raise
        request = Request(es + "/campus_product_spu", Path("campus-scripts/es/product_spu_mapping.json").read_bytes(),
                          {"Content-Type": "application/json"}, method="PUT")
        with urlopen(request, timeout=10):
            pass
    print("Migration, Canal credentials, MQ dead lettering, Nacos rules and ES index prepared")


if __name__ == "__main__":
    prepare()
