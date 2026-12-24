import runpy
import unittest
from pathlib import Path
from unittest.mock import Mock


class SetupTest(unittest.TestCase):
    def setUp(self):
        self.module = runpy.run_path(str(Path(__file__).with_name('setup-founder.py')))
        self.functions = self.module['configure'].__globals__
        self.cloud = self.functions['cloud'] = Mock()

    def test_wrong_project(self):
        self.cloud.return_value = {'projectNumber': '123'}
        with self.assertRaises(RuntimeError):
            self.module['configure']()
        self.assertEqual(self.cloud.call_count, 1)

    def test_existing_foreign_push(self):
        self.cloud.return_value = [{'name': self.module['PREFIX'] + '/subscriptions/' + self.module['SUB'],
                                    'topic': self.module['PREFIX'] + '/topics/' + self.module['TOPIC'],
                                    'pushConfig': {'pushEndpoint': 'https://other.invalid'}}]
        with self.assertRaises(RuntimeError):
            self.module['ensure_subscription'](self.module['SUB'], self.module['TOPIC'], True)
        self.assertEqual(self.cloud.call_count, 1)

    def test_setup(self):
        m = self.module
        def reply(*args):
            if args[0] == 'projects':
                return {'projectNumber': m['NUMBER']}
            if args[:3] == ('iam', 'service-accounts', 'list'):
                return [{'email': m['SA']}]
            return []
        self.cloud.side_effect = reply
        m['configure']()
        calls = [c.args for c in self.cloud.call_args_list]
        push = next(a for a in calls if a[:4] == ('pubsub','subscriptions','create',m['SUB']))
        for value in ('--push-auth-service-account=' + m['SA'], '--push-endpoint=' + m['ENDPOINT'],
                      '--push-auth-token-audience=' + m['ENDPOINT'], '--dead-letter-topic=' + m['TOPIC'] + '-dlq'):
            self.assertIn(value, push)
        self.assertIn(('pubsub','topics','add-iam-policy-binding',m['TOPIC'],
                       '--member=' + m['PLAY'],'--role=roles/pubsub.publisher'), calls)
        self.assertFalse(any('keys' in args for args in calls))
        self.assertIn(('iam','service-accounts','add-iam-policy-binding',m['SA'],
                       '--member=' + m['AGENT'],'--role=roles/iam.serviceAccountTokenCreator'), calls)


if __name__ == '__main__':
    unittest.main()
