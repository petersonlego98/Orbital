"""Emblemas vetoriais dos módulos de campo de força, em coordenadas do medalhão."""
import math


def regular(n, r, start=-90):
    return [(r * math.cos(math.radians(start + i * 360 / n)),
             r * math.sin(math.radians(start + i * 360 / n))) for i in range(n)]


def halo(p, c, light, dark):
    for a in range(0, 360, 120):
        p.arc(0, 0, 13, a + 10, a + 110, 2.5, c)
    p.circle(0, 0, 8.4, width=2, color=light)
    p.poly([(0,-7), (2,-2), (6,0), (2,2), (0,7), (-2,2), (-6,0), (-2,-2)], 0, None, fill=light)


def wake(p, c, light, dark):
    for y, col in [(-12, light), (-2, c)]:
        p.poly([(0,y), (10,y+9), (10,y+14), (0,y+6), (-10,y+14), (-10,y+9)], 0, None, fill=col)


def pulse(p, c, light, dark):
    for a in range(0, 360, 60):
        p.arc(0, 0, 13, a + 7, a + 53, 3, c)
    p.line([(-6,0),(6,0)], 4.5, light)
    p.line([(0,-6),(0,6)], 4.5, light)


def bastion(p, c, light, dark):
    p.poly(regular(6, 12.6), 2.2, light)
    for a, b in zip(regular(6, 9), regular(6, 9, -30)):
        p.poly([a, b, (0,0)], 0, None, fill=c)
    p.poly(regular(6, 4.5), 1, light, fill=dark)


def aegis(p, c, light, dark):
    pts = [q for pair in zip(regular(8, 14), regular(8, 7.2, -67.5)) for q in pair]
    p.poly(pts, 1, light, fill=c)
    p.poly(regular(8, 5, -67.5), 1.4, light, fill=dark)


def prism(p, c, light, dark):
    for s in [-1, 1]:
        p.poly([(0,-13),(s*11,0),(0,13),(s*5,0)], 1, light, fill=c if s == 1 else light)
    p.poly([(0,-6),(2.6,0),(0,6),(-2.6,0)], 0, None, fill=c)


def link(p, c, light, dark):
    p.circle(0,0,10.5, width=3.5, color=c)
    for x, y in regular(3, 9):
        p.circle(x,y,5.5, fill=dark)
        p.circle(x,y,4, width=2, color=light, fill=c)


def veil(p, c, light, dark):
    p.poly([(-12,9),(-2,-9),(13,-10),(6,5)], 0, None, fill=c)
    p.poly([(-12,9),(13,-10),(1,1)], 0, None, fill=light)
    p.line([(-5,11),(8,8),(14,-3)], 1.8, light)
    p.line([(-13,3),(-6,-10),(2,-12)], 1.8, light)


DRAW = dict(alpha=halo, impulse=wake, regenerating=pulse, omega=bastion,
            blast=aegis, mirror=prism, ally=link, motion=veil)
