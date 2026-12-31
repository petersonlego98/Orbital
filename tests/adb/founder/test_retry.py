import unittest
from unittest.mock import Mock, patch

from check_retry import CONFIG, DLQ, PUSH, REVIEW, TOPIC, check
from probe_retry import inspect_batch, payload


class RetryTest(unittest.TestCase):
    def setUp(self):
        # Never present a simulated delivery or acknowledgement as remote evidence.
        silence = patch("builtins.print")
        silence.start()
        self.addCleanup(silence.stop)
        self.push = {"topic": TOPIC, "ackDeadlineSeconds": 60,
                     "retryPolicy": {"minimumBackoff": "10s", "maximumBackoff": "600s"},
                     "deadLetterPolicy": {"deadLetterTopic": DLQ, "maxDeliveryAttempts": 10},
                     "pushConfig": {"pushEndpoint": CONFIG["ENDPOINT"], "oidcToken": {
                         "serviceAccountEmail": CONFIG["SA"], "audience": CONFIG["ENDPOINT"]}}}
        self.resources = {PUSH: self.push, REVIEW: {"topic": DLQ}}
        for name, role in ((PUSH, "subscriber"), (DLQ, "publisher")):
            self.resources[name + ":getIamPolicy"] = {"bindings": [
                {"role": "roles/pubsub." + role, "members": [CONFIG["AGENT"]]}]}
        self.api = Mock()
        self.attrs = {"CloudPubSubDeadLetterSourceSubscription": CONFIG["SUB"],
                      "CloudPubSubDeadLetterSourceSubscriptionProject": CONFIG["PROJECT"],
                      "CloudPubSubDeadLetterSourceDeliveryCount": "9"}
        self.batch = {"receivedMessages": [
            {"ackId": "foreign", "message": {"data": payload("other")}},
            {"ackId": "own", "message": {"data": payload("test"), "attributes": self.attrs}}]}

    def test_config(self):
        check(self.resources.__getitem__)

    def test_wrong_retry(self):
        self.push["retryPolicy"]["maximumBackoff"] = "30s"
        self.assertRaises(ValueError, check, self.resources.__getitem__)

    def test_wrong_dlq(self):
        self.resources[REVIEW]["topic"] = TOPIC
        self.assertRaises(ValueError, check, self.resources.__getitem__)

    def test_missing_grant(self):
        self.resources[PUSH + ":getIamPolicy"]["bindings"].clear()
        self.assertRaises(ValueError, check, self.resources.__getitem__)

    def test_only_own_ack(self):
        self.assertTrue(inspect_batch(self.api, self.batch, "test"))
        self.api.assert_called_once_with(REVIEW + ":acknowledge", {"ackIds": ["own"]})

    def test_foreign(self):
        self.assertFalse(inspect_batch(self.api, self.batch, "unknown"))
        self.api.assert_not_called()

    def test_wrong_source(self):
        self.attrs["CloudPubSubDeadLetterSourceSubscription"] = "other"
        self.assertRaises(ValueError, inspect_batch, self.api, self.batch, "test")
        self.api.assert_not_called()

    def test_no_retry(self):
        self.attrs["CloudPubSubDeadLetterSourceDeliveryCount"] = "1"
        self.assertRaises(ValueError, inspect_batch, self.api, self.batch, "test")
        self.api.assert_not_called()


if __name__ == "__main__":
    unittest.main()
