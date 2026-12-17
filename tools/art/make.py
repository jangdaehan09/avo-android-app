# Makes each theme's background image and card texture for a:vo. Everything is drawn here, no downloads.
import numpy as np, cv2, sys, os
OUT = sys.argv[1]
W, H = 1080, 2340
rng = np.random.default_rng(7)

def noise(h, w, cell, seed=0):
    r = np.random.default_rng(seed).random((max(2, h // cell + 2), max(2, w // cell + 2))).astype(np.float32)
    return cv2.resize(r, (w + cell, h + cell), interpolation=cv2.INTER_CUBIC)[:h, :w]

def fbm(h, w, cell=256, oct=5, seed=0):
    out = np.zeros((h, w), np.float32); amp = 1; tot = 0
    for i in range(oct):
        out += amp * noise(h, w, max(2, cell >> i), seed + i); tot += amp; amp *= 0.5
    return out / tot

def tileable(img):  # blend with rolled copy so it repeats without seams
    h, w = img.shape[:2]
    m = np.minimum(np.linspace(0, 1, w)[None, :], np.linspace(1, 0, w)[None, :]) * 2
    m = np.clip(m, 0, 1)
    rolled = np.roll(img, w // 2, axis=1)
    img = img * m[..., None] + rolled * (1 - m[..., None]) if img.ndim == 3 else img * m + rolled * (1 - m)
    m2 = np.clip(np.minimum(np.linspace(0, 1, h)[:, None], np.linspace(1, 0, h)[:, None]) * 2, 0, 1)
    rolled = np.roll(img, h // 2, axis=0)
    return img * m2[..., None] + rolled * (1 - m2[..., None]) if img.ndim == 3 else img * m2 + rolled * (1 - m2)

def col(hexs): return np.array([int(hexs[i:i + 2], 16) for i in (5, 3, 1)], np.float32)  # BGR

def grad(top, bot, h=H, w=W):
    t = np.linspace(0, 1, h, dtype=np.float32)[:, None, None]
    return np.broadcast_to(col(top) * (1 - t) + col(bot) * t, (h, w, 3)).copy()

def light(img, cx, cy, r, c, a):
    yy, xx = np.mgrid[0:img.shape[0], 0:img.shape[1]].astype(np.float32)
    d = np.sqrt((xx - cx) ** 2 + (yy - cy) ** 2) / r
    k = np.clip(1 - d, 0, 1) ** 2 * a
    return img * (1 - k[..., None]) + col(c) * k[..., None]

def vignette(img, a=0.55):
    yy, xx = np.mgrid[0:img.shape[0], 0:img.shape[1]].astype(np.float32)
    d = np.sqrt(((xx / img.shape[1]) - .5) ** 2 + ((yy / img.shape[0]) - .45) ** 2) * 1.6
    return img * (1 - np.clip(d, 0, 1)[..., None] ** 2 * a)

def bokeh(img, n, colors, rmin, rmax, alpha, seed=1, region=(0, 1)):
    r = np.random.default_rng(seed); lay = np.zeros_like(img)
    for _ in range(n):
        x = int(r.random() * img.shape[1]); y = int((region[0] + r.random() * (region[1] - region[0])) * img.shape[0])
        rad = int(rmin + r.random() * (rmax - rmin)); c = col(colors[r.integers(len(colors))]) * (0.4 + 0.6 * r.random())
        cv2.circle(lay, (x, y), rad, c.tolist(), -1, cv2.LINE_AA)
    lay = cv2.GaussianBlur(lay, (0, 0), rmin * 0.6)
    return img + lay * alpha

def grain(img, a=6, seed=3):
    return img + (np.random.default_rng(seed).standard_normal(img.shape[:2]).astype(np.float32) * a)[..., None]

def save(name, img, q=80):
    cv2.imwrite(os.path.join(OUT, name + ".webp"), np.clip(img, 0, 255).astype(np.uint8), [cv2.IMWRITE_WEBP_QUALITY, q])

def brushed(h, w, seed=0, stretch=60):
    n = np.random.default_rng(seed).standard_normal((h, w)).astype(np.float32)
    return cv2.GaussianBlur(n, (0, 0), sigmaX=stretch, sigmaY=0.6)

# ---------------- backgrounds ----------------
def bg_graphite():
    img = grad("#16181c", "#07080a")
    b = brushed(H, W, 1); b = (b - b.min()) / (b.max() - b.min())
    img += (b[..., None] - .5) * 26
    img = light(img, W * .5, -200, 1500, "#3a3f47", .7)
    # a faint liquid-chrome ribbon across the top third
    yy, xx = np.mgrid[0:H, 0:W].astype(np.float32)
    wave = np.sin(xx / 160 + np.sin(yy / 230) * 1.6) * 60 + 560
    rib = np.exp(-((yy - wave) / 90) ** 2) * (0.5 + 0.5 * np.sin(xx / 47))
    img += rib[..., None] * col("#9aa3ad") * .22
    return grain(vignette(img, .6), 4)

def bg_white():
    img = grad("#f6f7f9", "#e6e9ee")
    img = bokeh(img, 12, ["#c9d3e3", "#dfe6f2", "#b8c3d6"], 120, 300, .22, 4)
    img = light(img, W * .2, 260, 900, "#ffffff", .35)
    b = brushed(H, W, 2, 80); b = (b - b.min()) / (b.max() - b.min()); img += (b[..., None] - .5) * 10
    f = fbm(H, W, 512, 3, 9); img += (f[..., None] - .5) * 10
    return grain(img, 2)

def bg_stone():
    f = fbm(H, W, 256, 6, 11)
    img = grad("#ece4da", "#d9cfc2") + (f[..., None] - .5) * 40
    v = np.abs(np.sin(fbm(H, W, 400, 4, 12) * 18)); veins = np.clip(1 - v * 8, 0, 1)
    img -= cv2.GaussianBlur(veins, (0, 0), 1.5)[..., None] * 12
    speck = (np.random.default_rng(13).random((H, W)) > .996).astype(np.float32)
    img -= cv2.GaussianBlur(speck, (0, 0), 1.2)[..., None] * 120
    return vignette(img, .2)

def bg_midnight():
    img = grad("#0b1230", "#03050d")
    neb = fbm(H, W, 512, 5, 21)
    img += np.clip(neb - .45, 0, 1)[..., None] * col("#4b3f8f") * 1.3
    img += np.clip(fbm(H, W, 380, 5, 22) - .55, 0, 1)[..., None] * col("#1f5f9f") * 1.4
    r = np.random.default_rng(23); stars = np.zeros((H, W), np.float32)
    for _ in range(900):
        stars[r.integers(H), r.integers(W)] = r.random() ** 3 * 255
    img += cv2.GaussianBlur(stars, (0, 0), .8)[..., None] * 1.8
    img = light(img, W * .85, 260, 500, "#f6e7b8", .25)
    return vignette(img, .5)

def bg_christmas():
    img = grad("#0c2a1f", "#04110c")
    img += (fbm(H, W, 128, 4, 31)[..., None] - .5) * 22  # velvet
    img = bokeh(img, 26, ["#ffcf6a", "#ff5a4a", "#fff1c4"], 18, 60, .9, 32, (0, .45))
    img = light(img, W * .5, H * .1, 900, "#2f6a4a", .4)
    return grain(vignette(img, .55), 4)

def bg_halloween():
    img = grad("#1a0f22", "#07040a")
    fog = fbm(H, W, 420, 5, 41); img += np.clip(fog - .4, 0, 1)[..., None] * col("#5a3570") * 1.2
    img = light(img, W * .78, 330, 330, "#ffe8b0", .95)  # moon
    img = light(img, W * .78, 330, 760, "#ff8a2a", .22)
    img = bokeh(img, 10, ["#ff7a1a"], 6, 14, 1.4, 42, (.5, 1))
    return vignette(img, .6)

def bg_summer():
    img = grad("#8fd3ff", "#e9f8ff")
    yy, xx = np.mgrid[0:H, 0:W].astype(np.float32)
    sea = np.clip((yy - H * .62) / 200, 0, 1)
    img = img * (1 - sea[..., None]) + grad("#1aa6c9", "#0b6f9a") * sea[..., None]
    ca = np.abs(np.sin(fbm(H, W, 120, 4, 51) * 22)); caust = np.clip(1 - ca * 5, 0, 1) * sea
    img += caust[..., None] * 90
    img = light(img, W * .9, 120, 700, "#fff3b0", .8)
    return img

def bg_spring():
    img = grad("#fff4f3", "#fbe3e8")
    img = bokeh(img, 40, ["#ffd1dc", "#ffe7ec", "#f6b9c9", "#fff7d6"], 20, 90, .45, 61)
    img += (fbm(H, W, 300, 4, 62)[..., None] - .5) * 12
    return grain(img, 2)

def bg_autumn():
    img = grad("#2a170d", "#120905")
    yy, xx = np.mgrid[0:H, 0:W].astype(np.float32)
    grainw = np.sin((xx + fbm(H, W, 300, 4, 71) * 260) / 9) * .5 + .5   # wood grain
    img += (grainw[..., None] - .5) * col("#4a2a14") * .45
    img = bokeh(img, 22, ["#ff9a3c", "#e8642a", "#ffcf7a"], 14, 46, .8, 72)
    img = light(img, W * .2, 200, 900, "#a8501f", .3)
    return grain(vignette(img, .5), 5)

def bg_nature():
    img = grad("#eef5e6", "#d6e8c6")
    shade = fbm(H, W, 200, 5, 81)
    leaves = np.clip((shade - .52) * 4, 0, 1)
    img = img * (1 - leaves[..., None] * .35) + col("#6f9a54") * leaves[..., None] * .35
    img = light(img, W * .3, 200, 900, "#fffbe0", .6)
    return grain(img, 3)

def bg_cyber():
    img = grad("#05070d", "#020306")
    lay = np.zeros_like(img); hz = int(H * .58)
    for i in range(-30, 31):
        cv2.line(lay, (W // 2 + i * 26, hz), (W // 2 + i * 220, H), col("#00e5ff").tolist(), 2, cv2.LINE_AA)
    y = hz; step = 8.0
    while y < H:
        cv2.line(lay, (0, int(y)), (W, int(y)), col("#c040ff").tolist(), 2, cv2.LINE_AA); step *= 1.22; y += step
    fade = np.clip((np.arange(H) - hz) / (H - hz), 0, 1)[:, None, None]
    img += (lay * .45 + cv2.GaussianBlur(lay, (0, 0), 10) * 1.2) * fade
    img = light(img, W / 2, hz, 700, "#7a2cff", .35)
    for y in range(0, H, 4): img[y] *= .9  # scanlines
    return img

def bg_retro():
    img = grad("#f3ead7", "#e6d8bb")
    yy, xx = np.mgrid[0:H, 0:W]
    bayer = np.array([[0, 8, 2, 10], [12, 4, 14, 6], [3, 11, 1, 9], [15, 7, 13, 5]]) / 16
    g = yy / H; dither = (g * .5 > bayer[(yy // 6) % 4, (xx // 6) % 4]).astype(np.float32)
    img -= dither[..., None] * 14
    for y in range(0, H, 3): img[y] -= 4
    return img

def bg_luxury():
    img = grad("#0d0c0b", "#050505")
    v = np.abs(np.sin(fbm(H, W, 520, 5, 91) * 14 + np.linspace(0, 6, W)[None, :]))
    veins = np.clip(1 - v * 14, 0, 1)
    img += veins[..., None] * col("#c9a24a") * .8
    img += cv2.GaussianBlur(veins, (0, 0), 6)[..., None] * col("#7a5a1a") * .6
    img += (fbm(H, W, 300, 5, 92)[..., None] - .5) * 14
    img = light(img, W * .5, -100, 1400, "#2a2418", .6)
    return vignette(img, .55)

def bg_fracture():
    img = grad("#0b0e14", "#030407")
    r = np.random.default_rng(101); lay = np.zeros_like(img)
    pts = [(int(r.random() * W), int(r.random() * H)) for _ in range(60)]
    sub = cv2.Subdiv2D((0, 0, W, H))
    for p in pts: sub.insert((min(p[0], W - 1), min(p[1], H - 1)))
    for tri in sub.getTriangleList():
        p = np.array(tri, np.int32).reshape(3, 2)
        if (p < 0).any() or (p[:, 0] >= W).any() or (p[:, 1] >= H).any(): continue
        hue = r.random(); c = [180 + 60 * hue, 120 + 100 * (1 - hue), 200 * r.random()]
        cv2.fillConvexPoly(lay, p, [x * r.random() * .18 for x in c], cv2.LINE_AA)
        cv2.polylines(lay, [p], True, (255, 255, 255), 1, cv2.LINE_AA)
    img += lay * .35
    img = light(img, W * .7, H * .25, 900, "#7fd0ff", .18)
    return vignette(img, .55)

# ---------------- card textures (512 tiles, mostly grey so the app can tint them) ----------------
S = 512
def t_brushed():  b = brushed(S, S, 5, 40); b = (b - b.min()) / (b.max() - b.min()); return tileable(np.repeat(b[..., None], 3, 2) * 255)
def t_frost():    n = np.random.default_rng(6).random((S, S)).astype(np.float32); n = cv2.GaussianBlur(n, (0, 0), 1.2); return tileable(np.repeat(((n - n.min()) / (n.max() - n.min()))[..., None], 3, 2) * 255)
def t_stone():    f = fbm(S, S, 64, 5, 7); return tileable(np.repeat(f[..., None], 3, 2) * 255)
def t_velvet():   f = fbm(S, S, 24, 4, 8) * .6 + fbm(S, S, 128, 3, 9) * .4; return tileable(np.repeat(f[..., None], 3, 2) * 255)
def t_felt():     n = np.random.default_rng(10).random((S, S)).astype(np.float32); n = cv2.GaussianBlur(n, (0, 0), .7) * .6 + fbm(S, S, 32, 3, 11) * .4; return tileable(np.repeat(n[..., None], 3, 2) * 255)
def t_paper():    f = fbm(S, S, 32, 5, 12); n = cv2.GaussianBlur(np.random.default_rng(13).random((S, S)).astype(np.float32), (0, 0), .6); g = f * .7 + n * .3; return tileable(np.repeat(g[..., None], 3, 2) * 255)
def t_wood():
    yy, xx = np.mgrid[0:S, 0:S].astype(np.float32)
    g = np.sin((yy + fbm(S, S, 128, 4, 14) * 90) / 5) * .5 + .5
    return tileable(np.repeat(g[..., None], 3, 2) * 255)
def t_leaf():
    yy, xx = np.mgrid[0:S, 0:S].astype(np.float32)
    v = np.abs(np.sin((xx - yy * .6) / 14 + fbm(S, S, 128, 3, 15) * 3)); g = np.clip(v, 0, 1) * .6 + fbm(S, S, 64, 3, 16) * .4
    return tileable(np.repeat(g[..., None], 3, 2) * 255)
def t_scan():
    g = np.zeros((S, S), np.float32); g[::4] = 1; g[:, ::64] = .5
    return np.repeat(g[..., None], 3, 2) * 255
def t_dither():
    yy, xx = np.mgrid[0:S, 0:S]; g = ((yy // 4 + xx // 4) % 2).astype(np.float32); return np.repeat(g[..., None], 3, 2) * 255
def t_marble():
    v = np.abs(np.sin(fbm(S, S, 160, 5, 17) * 12)); g = np.clip(1 - v * 6, 0, 1); return tileable(np.repeat(g[..., None], 3, 2) * 255)
def t_crystal():
    r = np.random.default_rng(18); img = np.full((S, S, 3), 128, np.float32); sub = cv2.Subdiv2D((0, 0, S, S))
    for c in [(0, 0), (S - 1, 0), (0, S - 1), (S - 1, S - 1)]: sub.insert(c)
    for _ in range(26): sub.insert((r.random() * (S - 1), r.random() * (S - 1)))
    for tri in sub.getTriangleList():
        p = np.array(tri, np.int32).reshape(3, 2)
        if (p < 0).any() or (p >= S).any(): continue
        cv2.fillConvexPoly(img, p, [float(r.random() * 255)] * 3, cv2.LINE_AA)
    return cv2.GaussianBlur(img, (0, 0), 1)
def t_water():
    v = np.abs(np.sin(fbm(S, S, 96, 4, 19) * 20)); g = np.clip(1 - v * 4, 0, 1); return tileable(np.repeat(g[..., None], 3, 2) * 255)

BG = dict(graphite=bg_graphite, white=bg_white, stone=bg_stone, midnight=bg_midnight, christmas=bg_christmas, halloween=bg_halloween,
          summer=bg_summer, spring=bg_spring, autumn=bg_autumn, nature=bg_nature, cyber=bg_cyber, retro=bg_retro, luxury=bg_luxury, fracture=bg_fracture)
TX = dict(brushed=t_brushed, frost=t_frost, stone=t_stone, velvet=t_velvet, felt=t_felt, paper=t_paper, wood=t_wood, leaf=t_leaf,
          scan=t_scan, dither=t_dither, marble=t_marble, crystal=t_crystal, water=t_water)
only = sys.argv[2:] or None
for k, f in BG.items():
    if only and k not in only: continue
    save("bg_" + k, f(), 78); print("bg", k, flush=True)
for k, f in TX.items():
    if only and k not in only: continue
    save("tex_" + k, f(), 85); print("tex", k, flush=True)
