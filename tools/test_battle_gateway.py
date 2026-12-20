import socket
import threading
import unittest
from urllib.request import Request, urlopen

from battle_gateway import HTTPServer, Signaling, header, relay


class GatewayTest(unittest.TestCase):
    def test_room(self):
        with HTTPServer(("127.0.0.1", 0), Signaling) as server:
            threading.Thread(target=server.serve_forever, daemon=True).start()
            try:
                url = f"http://127.0.0.1:{server.server_port}/rooms/ABC234"
                body = b"OMP1\x06ABC234" + bytes(40)
                with urlopen(Request(url, body, method="PUT"), timeout=2) as reply:
                    self.assertEqual(reply.status, 200)
                with urlopen(url, timeout=2) as reply:
                    self.assertEqual(reply.read(), body)
                with urlopen(url + "/ports", b"\x23\x45", timeout=2) as reply:
                    self.assertEqual(reply.status, 200)
                with urlopen(url + "/ports", timeout=2) as reply:
                    self.assertEqual(reply.read(), b"\x7f\0\0\1\x23\x45")
                with urlopen(Request(url, method="DELETE"), timeout=2) as reply:
                    self.assertEqual(reply.status, 200)
            finally:
                server.shutdown()

    def test_udp_round_trip(self):
        gateway = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        gateway.bind(("127.0.0.1", 0))
        threading.Thread(target=relay, args=(gateway,), daemon=True).start()
        host, client = [socket.socket(socket.AF_INET, socket.SOCK_DGRAM) for _ in range(2)]
        with host, client:
            for sock in (host, client):
                sock.settimeout(2)
                sock.connect(gateway.getsockname())
            code = b"ABC234"
            room = sum(v * 31 ** i for i, v in enumerate(reversed(code)))

            def packet(kind, sender, target, data=b""):
                return header.pack(b"OMT1", kind, 0, 0, 0, sender, target, room, len(data)) + data

            host.send(packet(6, 1, 0, code))
            client.send(packet(1, 2, 1, b"input"))
            self.assertEqual(host.recv(1200), packet(1, 2, 1, b"input"))
            host.send(packet(1, 1, 2, b"snapshot"))
            self.assertEqual(client.recv(1200), packet(1, 1, 2, b"snapshot"))
