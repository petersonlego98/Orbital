"""Check the test project. Publish only with --send, never retry a publish."""
import argparse
import base64
import json
import shutil
import subprocess
import time
import urllib.error
import urllib.request
import uuid

from check_retry import CONFIG, PUSH, REVIEW, TOPIC, check


def client():
    gcloud = shutil.which("gcloud.cmd") or shutil.which("gcloud")
    if not gcloud:
        raise SystemExit("gcloud ausente")
    token = subprocess.check_output([gcloud, "auth", "print-access-token"], text=True).strip()

    def api(path, body=None):
        req = urllib.request.Request("https://pubsub.googleapis.com/v1/" + path,
                                     data=None if body is None else json.dumps(body).encode(),
                                     headers={"Authorization": "Bearer " + token, "Content-Type": "application/json"})
        with urllib.request.urlopen(req, timeout=100) as response:
            return json.load(response)
    return api


def payload(marker):
    event = {"packageName": "com.orbital.peterson.foundertest", "probe": marker,
             "testNotification": {"version": "1.0"}, "oneTimeProductNotification": {}}
    return base64.b64encode(json.dumps(event).encode()).decode()


def inspect_batch(api, batch, marker):
    for item in batch.get("receivedMessages", []):
        msg = item["message"]
        if msg.get("data") != payload(marker):
            continue
        attrs = msg.get("attributes", {})
        source = attrs.get("CloudPubSubDeadLetterSourceSubscription")
        project = attrs.get("CloudPubSubDeadLetterSourceSubscriptionProject")
        count = int(attrs.get("CloudPubSubDeadLetterSourceDeliveryCount", 0))
        if (source not in (PUSH, CONFIG["SUB"]) or project not in (CONFIG["PROJECT"], CONFIG["NUMBER"])
                or count < 2):
            raise ValueError("Origem ou reentregas não confirmadas")
        print("DLQ confirmada", source, "tentativas", count, "publicação original",
              attrs.get("CloudPubSubDeadLetterSourceTopicPublishTime"), "DLQ", msg.get("publishTime"))
        api(REVIEW + ":acknowledge", {"ackIds": [item["ackId"]]})
        print("ACK somente da sonda", marker)
        return True
    return False


def main():
    parser = argparse.ArgumentParser()
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--send", action="store_true")
    mode.add_argument("--observe", type=uuid.UUID)
    args = parser.parse_args()
    api = client()
    check(api)
    if args.send:
        marker = str(uuid.uuid4())
        print("Sonda", marker, flush=True)
        result = api(TOPIC + ":publish", {"messages": [{"data": payload(marker)}]})
        print("Publicação aceita", result["messageIds"], flush=True)
    elif args.observe:
        marker = str(args.observe)
    else:
        return
    end = time.monotonic() + 2700
    while time.monotonic() < end:
        batch = api(REVIEW + ":pull", {"maxMessages": 5})
        if inspect_batch(api, batch, marker):
            return
        if batch.get("receivedMessages"):
            raise SystemExit("Há outras mensagens na revisão. Nenhum ACK. Retomar com --observe " + marker)
        time.sleep(5)
    raise SystemExit("Sem confirmação. Retomar com --observe " + marker)


if __name__ == "__main__":
    try:
        main()
    except urllib.error.HTTPError as exc:
        raise SystemExit(f"Pub/Sub HTTP {exc.code} em {exc.url}") from None
