"""Development signaling and optional UDP relay for Orbital, on a trusted network."""
import argparse
import ipaddress
import re
import socket
import struct
import threading
import time
from http.server import BaseHTTPRequestHandler, HTTPServer


rooms = {}
header = struct.Struct("!4sBBIIQQIH")


class Signaling(BaseHTTPRequestHandler):
    def setup(self):
        super().setup()
        self.connection.settimeout(4)

    def handle_room(self):
        match = re.fullmatch(r"/rooms/([23456789ABCDEFGHJKMNPQRSTUVWXYZ]{5,6})(/ports)?", self.path)
        if not match:
            return self.send_error(404)
        code, ports = match.groups()
        ip = self.client_address[0]
        now = time.monotonic()
        for key in list(rooms):
            if rooms[key]["expires"] < now:
                del rooms[key]
        room = rooms.get(code)
        data = b""
        if self.command == "PUT" and not ports:
            if room and room["owner"] != ip:
                return self.send_error(409)
            length = self.headers.get("Content-Length", "")
            if not re.fullmatch(r"\d{1,4}", length) or not 1 <= int(length) <= 1200:
                return self.send_error(400)
            body = self.rfile.read(int(length))
            if not body.startswith(b"OMP1" + bytes([len(code)]) + code.encode()) or len(body) != int(length):
                return self.send_error(400)
            room = rooms.setdefault(code, {"owner": ip, "offers": {}})
            room.update(advert=body, expires=now + 90)
        elif not room:
            return self.send_error(404)
        elif self.command == "GET" and not ports:
            data = room["advert"]
        elif self.command == "POST" and ports:
            if self.headers.get("Content-Length") != "2":
                return self.send_error(400)
            port = self.rfile.read(2)
            if len(port) != 2 or int.from_bytes(port, "big") < 1024:
                return self.send_error(400)
            room["offers"][socket.inet_aton(ip) + port] = now + 3
        elif ip != room["owner"]:
            return self.send_error(403)
        elif self.command == "GET" and ports:
            room["expires"] = now + 90
            offers = room["offers"]
            for key in list(offers):
                if offers[key] < now:
                    del offers[key]
            data = b"".join(offers)
        elif self.command == "DELETE" and not ports:
            del rooms[code]
        else:
            return self.send_error(405)
        self.send_response(200)
        self.send_header("Content-Length", str(len(data)))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(data)

    do_GET = do_POST = do_PUT = do_DELETE = handle_room


def relay(sock):
    hosts, clients = {}, {}
    cleanup = 0
    while True:
        packet, source = sock.recvfrom(1201)
        now = time.monotonic()
        if now >= cleanup:
            for table in (hosts, clients):
                for key in list(table):
                    if table[key][1] < now:
                        del table[key]
            cleanup = now + 5
        if not header.size <= len(packet) <= 1200:
            continue
        magic, kind, _, _, _, sender, target, room, length = header.unpack_from(packet)
        if magic != b"OMT1" or not sender or length != len(packet) - header.size:
            continue
        host = hosts.get(room)
        if kind == 6:
            code = packet[header.size:]
            if not re.fullmatch(rb"[23456789ABCDEFGHJKMNPQRSTUVWXYZ]{5,6}", code):
                continue
            value = 0
            for byte in code:
                value = (31 * value + byte) & 0xffffffff
            if value == room and (not host or host[2] == sender):
                hosts[room] = source, now + 60, sender
            continue
        if not host or not 1 <= kind <= 5 or not target:
            continue
        if source == host[0] and sender == host[2]:
            peer = clients.get((room, target))
            if peer:
                sock.sendto(packet, peer[0])
        elif target == host[2] and sender != target:
            clients[room, sender] = source, now + 60
            sock.sendto(packet, host[0])


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--bind", default="127.0.0.1", type=ipaddress.IPv4Address)
    parser.add_argument("--http", type=int, default=8787)
    parser.add_argument("--relay", type=int, default=0)
    args = parser.parse_args()
    bind = str(args.bind)
    with HTTPServer((bind, args.http), Signaling) as http:
        if args.relay:
            udp = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
            udp.bind((bind, args.relay))
            threading.Thread(target=relay, args=(udp,), daemon=True).start()
        http.serve_forever()
