import zlib, struct, math, os

GOLD = (212, 175, 55)
BG = (5, 5, 5)

def point_in_tri(p, t):
    def sign(p1, p2, p3):
        return (p1[0]-p3[0])*(p2[1]-p3[1]) - (p2[0]-p3[0])*(p1[1]-p3[1])
    d1 = sign(p, t[0], t[1]); d2 = sign(p, t[1], t[2]); d3 = sign(p, t[2], t[0])
    neg = (d1 < 0) or (d2 < 0) or (d3 < 0)
    pos = (d1 > 0) or (d2 > 0) or (d3 > 0)
    return not (neg and pos)

def color_at(fx, fy, S, round_icon):
    cx = cy = S / 2.0
    if round_icon:
        inside = (fx-cx)**2 + (fy-cy)**2 <= (S/2.0 - 0.5)**2
    else:
        r = S * 0.22
        dx = max(abs(fx-cx) - (S/2.0 - r), 0.0)
        dy = max(abs(fy-cy) - (S/2.0 - r), 0.0)
        inside = dx*dx + dy*dy <= r*r
    if not inside:
        return (0, 0, 0, 0)
    d = math.hypot(fx-cx, fy-cy)
    if abs(d - S*0.30) <= S*0.052/2:
        return GOLD + (255,)
    tri = [(S*0.415, S*0.335), (S*0.735, S*0.5), (S*0.415, S*0.665)]
    if point_in_tri((fx, fy), tri):
        return GOLD + (255,)
    return BG + (255,)

def render(S, round_icon, path):
    SS = 3
    out = bytearray()
    for y in range(S):
        out.append(0)
        for x in range(S):
            ar = ag = ab = aa = 0.0
            for sy in range(SS):
                for sx in range(SS):
                    c = color_at(x + (sx+0.5)/SS, y + (sy+0.5)/SS, S, round_icon)
                    a = c[3]
                    ar += c[0]*a; ag += c[1]*a; ab += c[2]*a; aa += a
            n = SS*SS
            a = aa / n
            if a <= 0.5:
                out += bytes((0, 0, 0, 0))
            else:
                out += bytes((int(ar/aa), int(ag/aa), int(ab/aa), int(round(a))))
    def chunk(t, d):
        return struct.pack('>I', len(d)) + t + d + struct.pack('>I', zlib.crc32(t+d) & 0xffffffff)
    png = (b'\x89PNG\r\n\x1a\n'
           + chunk(b'IHDR', struct.pack('>IIBBBBB', S, S, 8, 6, 0, 0, 0))
           + chunk(b'IDAT', zlib.compress(bytes(out), 9))
           + chunk(b'IEND', b''))
    open(path, 'wb').write(png)

base = 'app/src/main/res'
for folder, size in [('mdpi', 48), ('hdpi', 72), ('xhdpi', 96), ('xxhdpi', 144), ('xxxhdpi', 192)]:
    d = os.path.join(base, 'mipmap-' + folder)
    os.makedirs(d, exist_ok=True)
    render(size, False, os.path.join(d, 'ic_launcher.png'))
    render(size, True, os.path.join(d, 'ic_launcher_round.png'))
print('icons written')
