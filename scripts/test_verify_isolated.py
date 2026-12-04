#!/usr/bin/env python3
"""Read-only/mocked safety checks. Also run with python3 -B -O."""
import copy
import importlib.util
import json
from pathlib import Path
from types import SimpleNamespace
import sys
import unittest
from unittest.mock import patch

sys.dont_write_bytecode = True
spec = importlib.util.spec_from_file_location('verification', Path(__file__).with_name('verify-isolated.py'))
verification = importlib.util.module_from_spec(spec)
spec.loader.exec_module(verification)


class IsolationOwnershipTests(unittest.TestCase):
    def setUp(self):
        self.context = {'name': 'marketing-benefit-t02b-fixture-123456abcdef', 'token': '123456abcdef',
                        'container_id': 'a' * 64,
                        'env': {'MYSQL_HOST': '127.0.0.1', 'MYSQL_PORT': '23456', 'DB_SERVER_UUID': 'fixture-uuid'}}
        self.item = {'Id': 'a' * 64, 'State': {'Running': True},
                     'Config': {'Labels': {'marketing-benefit.verification': '123456abcdef'}},
                     'HostConfig': {'PortBindings': {'3306/tcp': [{'HostIp': '127.0.0.1', 'HostPort': '23456'}]}},
                     'Mounts': [{'Destination': '/var/lib/mysql', 'Name': self.context['name'] + '-data'}]}

    def test_original_name_and_port_are_refused_before_any_docker_operation(self):
        for field, value in [('name', 'marketing-benefit-service-mysql'), ('MYSQL_PORT', '13306'),
                             ('MYSQL_HOST', 'example.invalid'), ('DB_SERVER_UUID', '')]:
            c = copy.deepcopy(self.context)
            if field == 'name': c[field] = value
            else: c['env'][field] = value
            with self.subTest(field=field), patch.object(verification, 'run') as command:
                with self.assertRaises(RuntimeError): verification.sql(c, 'CREATE TABLE forbidden_probe(id BIGINT)')
                command.assert_not_called()

    def test_identity_label_state_port_and_volume_mismatches_refuse_before_write(self):
        items = []
        for mutate in [lambda x: x.update(Id='b' * 64),
                       lambda x: x['State'].update(Running=False),
                       lambda x: x['Config'].update(Labels={}),
                       lambda x: x['HostConfig']['PortBindings'].update({'3306/tcp': []}),
                       lambda x: x['Mounts'][0].update(Name='marketing-benefit-service-mysql-data')]:
            item = copy.deepcopy(self.item); mutate(item); items.append(item)
        for item in items:
            with self.subTest(item=item), patch.object(verification, 'run', return_value=SimpleNamespace(stdout=json.dumps([item]))) as command:
                with self.assertRaises(RuntimeError): verification.sql(self.context, 'DELETE FROM coupon_template')
                self.assertEqual(command.call_count, 1)
                self.assertEqual(command.call_args.args[0][:2], ['docker', 'inspect'])

    def test_actual_server_uuid_mismatch_refuses_before_fixture_sql(self):
        with patch.object(verification, 'run', side_effect=[SimpleNamespace(stdout=json.dumps([self.item])),
                                                          SimpleNamespace(stdout='other-uuid\t8.4.11')]) as command:
            with self.assertRaises(RuntimeError): verification.sql(self.context, 'DELETE FROM coupon_template')
            self.assertEqual(command.call_count, 2)
            self.assertIn('SELECT @@server_uuid,VERSION()', command.call_args.args[0][-1])

    def test_matching_isolation_identity_is_accepted(self):
        with patch.object(verification, 'run', side_effect=[SimpleNamespace(stdout=json.dumps([self.item])),
                                                          SimpleNamespace(stdout='fixture-uuid\t8.4.11')]):
            verification.owned(self.context)

    def test_unexpected_schema_is_refused_before_fixture_sql(self):
        with patch.object(verification, 'owned'), patch.object(verification, 'run') as command:
            with self.assertRaises(RuntimeError): verification.sql(self.context, 'DELETE FROM coupon_template', 'mysql')
            command.assert_not_called()


if __name__ == '__main__':
    unittest.main(verbosity=2)
