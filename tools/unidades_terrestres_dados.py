"""Dados das unidades terrestres do Orbital, lidos de core/src/orbital/content/UnitTypes.java.

Este modulo nao depende do Blender: e usado pela analise, pelo gerador 3D e pela conferencia.
Cada arma repete o que o UnitType faz no init(): a arma original e, quando mirror = true, a copia
com x negado, baseRotation negado e o sprite espelhado (Weapon.flip()).

Campos de arma: (sprite, x, y, mirror, rotate, baseRotation, top)
    x = deslocamento lateral em px (positivo = direita da unidade)
    y = deslocamento frontal em px (positivo = frente)
"""

from pathlib import Path

RAIZ = Path(__file__).resolve().parent.parent
SEP = RAIZ / "sprites_separados"

# kind: mech (Mechc), legs (Legsc), tank (Tankc), hover (ElevationMovec), crawl (Crawlc)
UNITS = [
    # ---- Serpulo: mechas de assalto ----------------------------------------
    dict(name="dagger", kind="mech", line="Serpulo / assalto", tier=1, hit=8, hp=150, armor=0, speed=0.5,
         base="dagger-base", leg="dagger-leg",
         weapons=[("large-weapon", 4, 2, True, False, 0, False)]),
    dict(name="mace", kind="mech", line="Serpulo / assalto", tier=2, hit=10, hp=550, armor=4, speed=0.5,
         base="mace-base", leg="mace-leg",
         weapons=[("flamethrower", 5, 0, True, False, 0, False)]),
    dict(name="fortress", kind="mech", line="Serpulo / assalto", tier=3, hit=13, hp=900, armor=9, speed=0.43,
         base="fortress-base", leg="fortress-leg",
         weapons=[("artillery", 9, 1, True, False, 0, False)]),
    dict(name="scepter", kind="mech", line="Serpulo / assalto", tier=4, hit=22, hp=9000, armor=20, speed=0.36,
         base="scepter-base", leg="scepter-leg",
         weapons=[("scepter-weapon", 16, 1, True, False, 0, False),
                  ("scepter-mount", 8.5, 6, True, True, 0, True),
                  ("scepter-mount", 8.5, -7, True, True, 0, True)]),
    dict(name="reign", kind="mech", line="Serpulo / assalto", tier=5, hit=30, hp=24000, armor=30, speed=0.4,
         base="reign-base", leg="reign-leg",
         weapons=[("reign-weapon", 21.5, 1, True, False, 0, False)]),
    # ---- Serpulo: mechas de apoio ------------------------------------------
    dict(name="nova", kind="mech", line="Serpulo / apoio", tier=1, hit=8, hp=200, armor=1, speed=0.55,
         base="nova-base", leg="nova-leg",
         weapons=[("heal-weapon", 4.5, 0, True, False, 0, False)]),
    dict(name="pulsar", kind="mech", line="Serpulo / apoio", tier=2, hit=11, hp=320, armor=4, speed=0.7,
         base="pulsar-base", leg="pulsar-leg",
         weapons=[("heal-shotgun-weapon", 5, 0.5, True, False, 0, False)]),
    dict(name="quasar", kind="mech", line="Serpulo / apoio", tier=3, hit=13, hp=640, armor=9, speed=0.5,
         base="quasar-base", leg="quasar-leg",
         weapons=[("beam-weapon", 6.5, 0, True, False, 0, False)]),
    dict(name="vela", kind="mech", line="Serpulo / apoio", tier=4, hit=24, hp=8200, armor=16, speed=0.44,
         base="vela-base", leg="vela-leg",
         weapons=[]),  # vela-weapon nao tem regiao: o disparo e um laser (so existe -weapon-heat)
    dict(name="corvus", kind="legs", line="Serpulo / apoio", tier=5, hit=29, hp=18000, armor=14, speed=0.3,
         base="corvus-base", leg="corvus-leg", legBase="corvus-leg-base", joint="corvus-joint",
         jointBase="corvus-joint-base", foot="corvus-foot", legCount=4, legLength=14, legBaseOffset=11,
         legExtension=0, legStraightness=0, baseLegStraightness=0, lockLegBase=False, legLengthScl=1,
         weapons=[]),  # corvus-weapon nao tem regiao: laser (so existe -weapon-heat)
    # ---- Serpulo: walkers biologicos ---------------------------------------
    dict(name="crawler", kind="mech", line="Serpulo / biologico", tier=1, hit=8, hp=150, armor=0, speed=1.0,
         base="crawler-base", leg="crawler-leg",
         weapons=[]),  # arma sem sprite (explode ao morrer)
    dict(name="atrax", kind="legs", line="Serpulo / biologico", tier=2, hit=13, hp=600, armor=3, speed=0.6,
         base="atrax-base", leg="atrax-leg", legBase="atrax-leg-base", joint="atrax-joint",
         foot="atrax-foot", legCount=4, legLength=9, legBaseOffset=0, legExtension=0, legStraightness=0,
         baseLegStraightness=0, lockLegBase=False, legLengthScl=1,
         weapons=[("atrax-weapon", 7, 0, True, False, 0, False)]),
    dict(name="spiroct", kind="legs", line="Serpulo / biologico", tier=3, hit=15, hp=1000, armor=9, speed=0.54,
         leg="spiroct-leg", legBase="spiroct-leg-base", joint="spiroct-joint", foot="spiroct-foot",
         legCount=6, legLength=13, legBaseOffset=2, legExtension=0, legStraightness=0, baseLegStraightness=0,
         lockLegBase=False, legLengthScl=1,
         weapons=[("spiroct-weapon", 8.5, -1.5, True, True, 0, True),
                  ("mount-purple-weapon", 4, 3, True, True, 0, True)]),
    dict(name="arkyid", kind="legs", line="Serpulo / biologico", tier=4, hit=23, hp=8000, armor=14, speed=0.62,
         leg="arkyid-leg", legBase="arkyid-leg-base", jointBase="arkyid-joint-base", foot="arkyid-foot",
         legCount=6, legLength=30, legBaseOffset=10, legExtension=-15, legStraightness=0,
         baseLegStraightness=0, lockLegBase=False, legLengthScl=0.96,
         weapons=[("spiroct-weapon", 4, 8, True, True, 0, True),
                  ("spiroct-weapon", 9, 6, True, True, 0, True),
                  ("spiroct-weapon", 14, 0, True, True, 0, True),
                  ("large-purple-mount", 9, -7, True, True, 0, True)]),
    dict(name="toxopid", kind="legs", line="Serpulo / biologico", tier=5, hit=26, hp=22000, armor=22, speed=0.5,
         leg="toxopid-leg", legBase="toxopid-leg-base", jointBase="toxopid-joint-base", foot="toxopid-foot",
         legCount=8, legLength=75, legBaseOffset=8, legExtension=-20, legStraightness=0,
         baseLegStraightness=0, lockLegBase=False, legLengthScl=0.93,
         weapons=[("large-purple-mount", 11, -5, True, True, 0, True),
                  ("toxopid-cannon", 0, -14, False, True, 0, True)]),
    # ---- Erekir: tanques ---------------------------------------------------
    dict(name="stell", kind="tank", line="Erekir / tanque", tier=1, hit=12, hp=850, armor=6, speed=0.75,
         treads="stell-treads",
         weapons=[("stell-weapon", 0, -0.75, False, True, 0, True)]),
    dict(name="locus", kind="tank", line="Erekir / tanque", tier=2, hit=18, hp=2100, armor=8, speed=0.7,
         treads="locus-treads",
         weapons=[("locus-weapon", 0, 0, False, True, 0, True)]),
    dict(name="precept", kind="tank", line="Erekir / tanque", tier=3, hit=24, hp=5000, armor=11, speed=0.64,
         treads="precept-treads",
         weapons=[("precept-weapon", 0, -1, False, True, 0, True)]),
    dict(name="vanquish", kind="tank", line="Erekir / tanque", tier=4, hit=28, hp=11000, armor=20, speed=0.63,
         treads="vanquish-treads",
         weapons=[("vanquish-weapon", 0, 0, False, True, 0, True),
                  ("vanquish-point-weapon", 12, 8.5, True, True, 0, True),
                  ("vanquish-point-weapon", 12, -9, True, True, 0, True)]),
    dict(name="conquer", kind="tank", line="Erekir / tanque", tier=5, hit=46, hp=22000, armor=26, speed=0.48,
         treads="conquer-treads",
         weapons=[("conquer-weapon", 0, -2, False, True, 0, True)]),
    # ---- Erekir: mechas e walkers ------------------------------------------
    dict(name="merui", kind="legs", line="Erekir / mecha", tier=1, hit=9, hp=680, armor=4, speed=0.72,
         leg="merui-leg", legBase="merui-leg-base", legCount=6, legLength=8, legBaseOffset=3,
         legExtension=-2, legStraightness=0.3, baseLegStraightness=0, lockLegBase=True, legLengthScl=0.96,
         weapons=[("merui-weapon", 0, 1, False, False, 0, True)]),
    dict(name="cleroi", kind="legs", line="Erekir / mecha", tier=2, hit=14, hp=1100, armor=5, speed=0.6,
         leg="cleroi-leg", legBase="cleroi-leg-base", legCount=4, legLength=14, legBaseOffset=5,
         legExtension=-3, legStraightness=0, baseLegStraightness=0, lockLegBase=True, legLengthScl=0.95,
         weapons=[("cleroi-weapon", 3.5, 8.25, True, False, 0, True),
                  ("cleroi-point-defense", 4, -5, True, True, 0, True)]),
    dict(name="anthicus", kind="legs", line="Erekir / mecha", tier=3, hit=21, hp=2700, armor=7, speed=0.65,
         leg="anthicus-leg", legBase="anthicus-leg-base", legCount=6, legLength=18, legBaseOffset=7,
         legExtension=-3, legStraightness=0, baseLegStraightness=0, lockLegBase=True, legLengthScl=0.95,
         weapons=[("anthicus-weapon", 7.25, -2.75, True, True, 0, True)]),
    dict(name="tecta", kind="legs", line="Erekir / mecha", tier=4, hit=30, hp=6500, armor=5, speed=0.6,
         leg="tecta-leg", legBase="tecta-leg-base", foot="tecta-foot", legCount=6, legLength=15,
         legBaseOffset=5, legExtension=-5, legStraightness=0.4, baseLegStraightness=0.5, lockLegBase=True,
         legLengthScl=1,
         weapons=[("tecta-weapon", 15.5, 1, True, False, 0, False)]),
    dict(name="collaris", kind="legs", line="Erekir / mecha", tier=5, hit=44, hp=18000, armor=9, speed=1.1,
         leg="collaris-leg", legBase="collaris-leg-base", jointBase="collaris-joint-base", legCount=8,
         legLength=30, legBaseOffset=19, legExtension=-6, legStraightness=0.6, baseLegStraightness=0.5,
         lockLegBase=True, legLengthScl=1, legStraightLength=0.9,
         weapons=[("collaris-weapon", 12, -7, True, True, 0, True)]),
    # ---- Erekir: hover e neoplasma -----------------------------------------
    dict(name="elude", kind="hover", line="Erekir / hover", tier=1, hit=11, hp=600, armor=1, speed=1.8,
         weapons=[("elude-weapon", 4, -2, True, False, -35, True)]),
    dict(name="renale", kind="crawl", line="Erekir / neoplasma", tier=0, hit=9, hp=500, armor=2, speed=1.2,
         segments=3, segmentScl=3.0, segmentPhase=5.0, segmentMag=0.5, weapons=[]),
    dict(name="latum", kind="crawl", line="Erekir / neoplasma", tier=0, hit=48, hp=20000, armor=12, speed=1.0,
         segments=4, segmentScl=4.0, segmentPhase=5.0, segmentMag=0.0, weapons=[]),
]

BY_NAME = {u["name"]: u for u in UNITS}


def sprite_path(name):
    return SEP / f"{name}.png"


def parts_of(unit):
    """Lista ordenada (de baixo para cima, como o UnitType.draw desenha) de partes com sprite."""
    name = unit["name"]
    out = []
    if unit["kind"] == "crawl":
        for i in range(unit["segments"]):
            out.append(dict(role="segment", index=i, sprite=f"{name}-segment{i}"))
        return out
    if unit["kind"] == "mech":
        out.append(dict(role="leg", sprite=unit["leg"]))
        out.append(dict(role="base", sprite=unit["base"]))
    elif unit["kind"] == "legs":
        if unit.get("foot"):
            out.append(dict(role="foot", sprite=unit["foot"]))
        out.append(dict(role="leg", sprite=unit["leg"]))
        if unit.get("legBase"):
            out.append(dict(role="legBase", sprite=unit["legBase"]))
        if unit.get("joint"):
            out.append(dict(role="joint", sprite=unit["joint"]))
        if unit.get("jointBase"):
            out.append(dict(role="jointBase", sprite=unit["jointBase"]))
        if unit.get("base"):
            out.append(dict(role="base", sprite=unit["base"]))
    elif unit["kind"] == "tank":
        out.append(dict(role="treads", sprite=unit["treads"]))
    out.append(dict(role="body", sprite=name))
    for w in unit["weapons"]:
        sprite, x, y, mirror, rotate, baseRot, top = w
        out.append(dict(role="weapon", sprite=sprite, x=x, y=y, mirror=mirror, rotate=rotate, baseRotation=baseRot, top=top))
    return out


def model_name(sprite):
    """Nome do asset 3D (sem colisao com os modelos da batalha, como toxopid-leg)."""
    return "unit-" + sprite


# Sprites de 2x3 totalmente transparentes (nao tem geometria; o Blender nao tem PIL para medir).
VAZIOS = {"merui-weapon"}


def assets(unit):
    """Todos os sprites distintos que viram modelo 3D para esta unidade (sem sprites vazios)."""
    out = []
    for s in dict.fromkeys(p["sprite"] for p in parts_of(unit)):
        p = SEP / f"{s}.png"
        if not p.exists():
            raise FileNotFoundError(f"sprite ausente: {p}")
        if s in VAZIOS:
            continue
        out.append(s)
    return out
