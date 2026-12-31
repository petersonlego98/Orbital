"""Cloud Shell: send two cancellation notifications for one refunded test order."""
import base64
import getpass
import json
import subprocess
import sys
import time
import urllib.error
import urllib.request

TOPIC = "projects/orbital-play-games/topics/orbital-founder-test"


def payload(token):
    if not token or len(token) > 4096 or token.startswith("GPA.") or any(c.isspace() for c in token):
        raise ValueError("Use o token da compra de teste reembolsada, sem espaços.")
    event = {
        "version": "1.0",
        "packageName": "com.orbital.peterson.foundertest",
        "eventTimeMillis": str(int(time.time() * 1000)),
        "oneTimeProductNotification": {
            "version": "1.0", "notificationType": 2,
            "sku": "founder_test", "purchaseToken": token,
        },
    }
    data = base64.b64encode(json.dumps(event).encode()).decode()
    return json.dumps({"messages": [{"data": data}, {"data": data}]}).encode()


def main():
    if not sys.stdin.isatty():
        sys.exit("Execute em um terminal interativo do Cloud Shell.")
    auth = subprocess.check_output(["gcloud", "auth", "print-access-token"], text=True).strip()
    body = payload(getpass.getpass("Token da compra de teste já reembolsada (oculto): "))
    request = urllib.request.Request(
        f"https://pubsub.googleapis.com/v1/{TOPIC}:publish", data=body,
        headers={"Authorization": "Bearer " + auth, "Content-Type": "application/json"})
    with urllib.request.urlopen(request, timeout=20) as response:
        ids = json.load(response)["messageIds"]
    print("Mensagens aceitas pelo Pub/Sub:", len(set(ids)))


if __name__ == "__main__":
    try:
        main()
    except urllib.error.HTTPError as error:
        sys.exit(f"Pub/Sub HTTP {error.code}")
    except (OSError, subprocess.CalledProcessError, ValueError):
        sys.exit("Confira o login, o token e os logs antes de repetir.")
