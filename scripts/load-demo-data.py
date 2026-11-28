#!/usr/bin/env python3
"""Load src/main/resources/demo-data.sql into the deployed RDS database.

Dry run by default: everything runs inside one transaction that is rolled back, and the
script prints what would be added. Pass --apply to commit.

Credentials come from the ignored .env.rds (the app user written by bootstrap-rds.py:
RDS_HOSTNAME, RDS_PORT, RDS_DB_NAME, RDS_USERNAME, RDS_PASSWORD, AWS_REGION). The password is
passed to the mysql client through MYSQL_PWD, never argv, and is redacted from any error.
The connection verifies AWS's TLS certificate and hostname, like the app does.

--env-file and --local-rehearsal exist only to rehearse against a local MySQL; the rehearsal
mode skips the RDS hostname check and certificate download and uses an encrypted connection
without identity verification.
"""
import argparse
import os
import re
import shutil
import subprocess
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
TABLES = ["users", "providers", "services", "availability_slots", "appointments"]
COUNTS = "SELECT " + ", ".join(f"(SELECT COUNT(*) FROM {t})" for t in TABLES) + ";"


def read_env(path):
    result = {}
    for line in path.read_text().splitlines():
        if not line.strip() or line.lstrip().startswith("#"):
            continue
        key, value = line.split("=", 1)
        result[key.strip()] = value.strip()
    return result


def main():
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--apply", action="store_true", help="commit instead of rolling back")
    parser.add_argument("--env-file", default=str(ROOT / ".env.rds"))
    parser.add_argument("--local-rehearsal", action="store_true", help=argparse.SUPPRESS)
    args = parser.parse_args()

    config = read_env(Path(args.env_file))
    host = config["RDS_HOSTNAME"]
    port = config.get("RDS_PORT", "3306")
    database = config.get("RDS_DB_NAME", "tutorconnect")
    user = config["RDS_USERNAME"]
    password = config.get("RDS_PASSWORD", "")
    if not password:
        raise SystemExit("RDS_PASSWORD is missing from the env file.")

    if args.local_rehearsal:
        tls = ["--ssl-mode=REQUIRED"]
    else:
        if not re.fullmatch(r"[a-z0-9.-]+\.rds\.amazonaws\.com", host):
            raise SystemExit("RDS_HOSTNAME must be the AWS RDS endpoint.")
        region = config.get("AWS_REGION", "us-east-2")
        if region not in {"us-east-1", "us-east-2", "us-west-1", "us-west-2"}:
            raise SystemExit("Unsupported AWS_REGION.")
        ca = ROOT / ".local" / "rds-ca.pem"
        if not ca.exists():
            ca.parent.mkdir(exist_ok=True)
            url = f"https://truststore.pki.rds.amazonaws.com/{region}/{region}-bundle.pem"
            with urllib.request.urlopen(url, timeout=20) as response:
                ca.write_bytes(response.read())
        tls = ["--ssl-mode=VERIFY_IDENTITY", f"--ssl-ca={ca}"]

    client = shutil.which("mysql")
    if not client:
        raise SystemExit("Install the mysql command-line client (for example: brew install mysql-client).")

    demo = (ROOT / "src/main/resources/demo-data.sql").read_text()
    script = "\n".join(
        [
            "SET time_zone = '+00:00';",
            "START TRANSACTION;",
            COUNTS,
            demo,
            COUNTS,
            "COMMIT;" if args.apply else "ROLLBACK;",
        ]
    )
    command = [client, "--batch", "--skip-column-names", "--connect-timeout=10", *tls,
               "-h", host, "-P", port, "-u", user, database]
    result = subprocess.run(command, input=script, text=True, capture_output=True,
                            env={**os.environ, "MYSQL_PWD": password}, timeout=120)
    if result.returncode != 0:
        raise SystemExit("mysql failed: " + result.stderr.replace(password, "[redacted]").strip())

    rows = [line.split("\t") for line in result.stdout.strip().splitlines()]
    before, after = [int(v) for v in rows[0]], [int(v) for v in rows[-1]]
    print(f"{'table':<20}{'before':>8}{'after':>8}{'added':>8}")
    for table, b, a in zip(TABLES, before, after):
        print(f"{table:<20}{b:>8}{a:>8}{a - b:>8}")
    if args.apply:
        print("Committed.")
    else:
        print("Dry run: rolled back, nothing was saved. Run again with --apply to commit.")


if __name__ == "__main__":
    main()
