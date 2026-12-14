#!/usr/bin/env python3
"""Tiny client for Orbital's dev-only agent protocol (orbital.agent.AgentServer).

Desktop: start the game with ORBITAL_AGENT_PORT=7331 (or -Dorbital.agent.port=7331).
Android over USB: push a port file, forward it, then run this client as usual:
    adb push agent-port.txt /sdcard/Android/data/com.orbital.peterson.debug/files/
    adb forward tcp:7331 tcp:7331

    python tools/agent_client.py            # ping + state summary + one demo move order
    python tools/agent_client.py state      # only print the current snapshot summary
    python tools/agent_client.py move 1 2 3 : move unit ids to world x,y (x,y come last)

The protocol is newline-delimited JSON over a loopback TCP socket; this client is a
starting point for wiring your own agent loop, not a bot by itself.
"""
import json
import socket
import sys
import time


class Agent:
    def __init__(self, port=7331):
        self.sock = socket.create_connection(("127.0.0.1", port), timeout=30)
        self.buf = self.sock.makefile("rwb", buffering=0)

    def send(self, obj):
        self.buf.write((json.dumps(obj) + "\n").encode())
        line = self.buf.readline()
        if not line:
            raise RuntimeError("game closed the connection")
        return json.loads(line)

    def state(self):
        return self.send({"cmd": "state"})

    def close(self):
        self.sock.close()


def summary(s):
    player = s.get("player") or {}
    core = s.get("core") or {}
    return (
        f"screen={s.get('screen')} sector={s.get('sector')} tick={s.get('tick')} "
        f"player={player.get('type')}@({player.get('x')},{player.get('y')}) hp={player.get('hp')} "
        f"allied={s.get('alliedCount')} enemy={s.get('enemyCount')} core_items={core.get('items')}"
    )


def demo(agent):
    print("ping:", agent.send({"cmd": "ping"}))
    s = agent.state()
    print("state:", summary(s))

    if s.get("screen") == "menu":
        print("entering Quatia sector 0...")
        print(agent.send({"cmd": "playSector", "planet": "qatia", "id": 0}))
        for _ in range(30):
            time.sleep(2)
            s = agent.state()
            if s.get("screen") == "game":
                break
        print("state:", summary(s))

    # order the first non-player allied unit 400 world units east of the player
    player = s.get("player") or {}
    target = next((u for u in s.get("units", []) if u.get("team") == "sharded" and u.get("id") != player.get("id")), None)
    if not target:
        print("no AI unit to move (showcase spawns on a fresh sector)")
        return

    before = (target["x"], target["y"])
    dest = {"x": before[0] + 400, "y": before[1] + 400}
    print("move:", agent.send({"cmd": "move", "ids": [target["id"]], **dest}))
    time.sleep(5)
    s = agent.state()
    after = next((u for u in s.get("units", []) if u.get("id") == target["id"]), None)
    print("unit before:", before, "after:", (after or {}).get("x"), (after or {}).get("y"))


def main():
    args = sys.argv[1:]
    port = 7331
    if "--port" in args:
        i = args.index("--port")
        port = int(args[i + 1])
        del args[i:i + 2]

    agent = Agent(port)
    try:
        if not args or args[0] == "demo":
            demo(agent)
        elif args[0] == "state":
            print(summary(agent.state()))
        elif args[0] == "move" and len(args) >= 4:
            ids = [int(v) for v in args[1:-2]]
            print(agent.send({"cmd": "move", "ids": ids, "x": float(args[-2]), "y": float(args[-1])}))
        else:
            print(__doc__)
    finally:
        agent.close()


if __name__ == "__main__":
    main()
