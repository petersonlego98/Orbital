"""Run in Google Cloud Shell with python3 setup-founder.py. No private keys."""
import json
import os
import re
import subprocess
import time

PROJECT = "orbital-play-games"
NUMBER = "774194875196"
TOPIC = "orbital-founder-test"
SUB = TOPIC + "-push"
SA = SUB + "@" + PROJECT + ".iam.gserviceaccount.com"
REF = os.environ["FOUNDER_TEST_PROJECT_REF"]
if not re.fullmatch("[a-z0-9]{20}", REF):
    raise ValueError("Invalid FOUNDER_TEST_PROJECT_REF")
ENDPOINT = f"https://{REF}.supabase.co/functions/v1/founder-notifications"
PREFIX = "projects/" + PROJECT
AGENT = "serviceAccount:service-" + NUMBER + "@gcp-sa-pubsub.iam.gserviceaccount.com"
PLAY = "serviceAccount:google-play-developer-notifications@system.gserviceaccount.com"


def cloud(*args):
    result = subprocess.run(["gcloud", *args, "--project=" + PROJECT, "--format=json", "--quiet"],
                            check=True, text=True, stdout=subprocess.PIPE)
    return json.loads(result.stdout or "null")


def ensure_topic(name):
    if not any(t["name"] == PREFIX + "/topics/" + name for t in cloud("pubsub", "topics", "list")):
        cloud("pubsub", "topics", "create", name)


def ensure_subscription(name, topic, push=False):
    existing = next((s for s in cloud("pubsub", "subscriptions", "list")
                     if s["name"] == PREFIX + "/subscriptions/" + name), None)
    options = ["--expiration-period=never"]
    if push:
        options += ["--push-endpoint=" + ENDPOINT, "--push-auth-service-account=" + SA,
                    "--push-auth-token-audience=" + ENDPOINT, "--ack-deadline=60",
                    "--dead-letter-topic=" + TOPIC + "-dlq", "--max-delivery-attempts=10",
                    "--min-retry-delay=10s", "--max-retry-delay=600s"]
    if not existing:
        cloud("pubsub", "subscriptions", "create", name, "--topic=" + topic, *options)
    else:
        config = existing.get("pushConfig", {})
        if (existing["topic"] != PREFIX + "/topics/" + topic
                or config.get("pushEndpoint", "") != (ENDPOINT if push else "")
                or "noWrapper" in config or "bigqueryConfig" in existing or "cloudStorageConfig" in existing
                or existing.get("filter") or existing.get("messageTransforms")
                or (push and config.get("oidcToken", {}).get("serviceAccountEmail") != SA)):
            raise RuntimeError("Assinatura existente incompatível: " + name)
        if push:
            cloud("pubsub", "subscriptions", "update", name, *options)


def configure():
    if str(cloud("projects", "describe", PROJECT)["projectNumber"]) != NUMBER:
        raise RuntimeError("Número de projeto inesperado")
    cloud("services", "enable", "pubsub.googleapis.com", "iam.googleapis.com")
    cloud("beta", "services", "identity", "create", "--service=pubsub.googleapis.com")
    if not any(a["email"] == SA for a in cloud("iam", "service-accounts", "list")):
        cloud("iam", "service-accounts", "create", SUB, "--display-name=Orbital Founder RTDN")
        time.sleep(10)
    cloud("iam", "service-accounts", "add-iam-policy-binding", SA,
          "--member=" + AGENT, "--role=roles/iam.serviceAccountTokenCreator")
    ensure_topic(TOPIC)
    ensure_topic(TOPIC + "-dlq")
    ensure_subscription(TOPIC + "-review", TOPIC + "-dlq")
    cloud("pubsub", "topics", "add-iam-policy-binding", TOPIC + "-dlq",
          "--member=" + AGENT, "--role=roles/pubsub.publisher")
    ensure_subscription(SUB, TOPIC, True)
    cloud("pubsub", "subscriptions", "add-iam-policy-binding", SUB,
          "--member=" + AGENT, "--role=roles/pubsub.subscriber")
    cloud("pubsub", "topics", "add-iam-policy-binding", TOPIC,
          "--member=" + PLAY, "--role=roles/pubsub.publisher")
    print("Tópico para o Google Play:", PREFIX + "/topics/" + TOPIC)
    print("FOUNDER_PUSH_EMAIL=" + SA)
    print("FOUNDER_PUSH_AUDIENCE=" + ENDPOINT)
    print("FOUNDER_PUSH_SUBSCRIPTION=" + PREFIX + "/subscriptions/" + SUB)


if __name__ == "__main__":
    configure()
