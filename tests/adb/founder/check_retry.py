"""Read-only checks before sending a single synthetic notification."""
import runpy
from pathlib import Path

CONFIG = runpy.run_path(str(Path(__file__).with_name("setup-founder.py")))
ROOT = CONFIG["PREFIX"]
TOPIC = ROOT + "/topics/" + CONFIG["TOPIC"]
PUSH = ROOT + "/subscriptions/" + CONFIG["SUB"]
REVIEW = ROOT + "/subscriptions/" + CONFIG["TOPIC"] + "-review"
DLQ = TOPIC + "-dlq"


def check(api):
    push = api(PUSH)
    review = api(REVIEW)
    for sub, topic in ((push, TOPIC), (review, DLQ)):
        if (sub.get("topic") != topic or sub.get("state", "ACTIVE") != "ACTIVE"
                or any(sub.get(k) for k in ("filter", "messageTransforms", "bigqueryConfig", "cloudStorageConfig"))):
            raise ValueError("Assinatura incompatível: " + topic)
    if review.get("pushConfig") or review.get("deadLetterPolicy"):
        raise ValueError("Fila de revisão incompatível")
    dest = push.get("pushConfig", {})
    auth = dest.get("oidcToken", {})
    if ("noWrapper" in dest or dest.get("pushEndpoint") != CONFIG["ENDPOINT"]
            or auth.get("audience") != CONFIG["ENDPOINT"] or auth.get("serviceAccountEmail") != CONFIG["SA"]):
        raise ValueError("Destino ou identidade do push divergente")
    if (push.get("retryPolicy") != {"minimumBackoff": "10s", "maximumBackoff": "600s"}
            or push.get("ackDeadlineSeconds") != 60
            or push.get("deadLetterPolicy") != {"deadLetterTopic": DLQ, "maxDeliveryAttempts": 10}):
        raise ValueError("Conferir prazo, backoff e destino de falha")
    for resource, role in ((PUSH, "subscriber"), (DLQ, "publisher")):
        policy = api(resource + ":getIamPolicy")
        if not any(b["role"] == "roles/pubsub." + role and not b.get("condition")
                   and CONFIG["AGENT"] in b["members"] for b in policy.get("bindings", [])):
            raise ValueError("Não confirmado o vínculo direto do agente: " + role)
    print("OK push autenticado, prazo 60s, backoff 10–600s, limite configurado 10, DLQ, IAM e revisão")
