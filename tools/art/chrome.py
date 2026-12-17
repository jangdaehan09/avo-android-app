# Graphite default background: black studio with a flowing liquid-chrome form, like the reference shots.
import numpy as np, cv2, sys
W, H = 1080, 2340
def noise(h, w, cell, seed):
    r = np.random.default_rng(seed).random((h // cell + 3, w // cell + 3)).astype(np.float32)
    return cv2.resize(r, (w + 2 * cell, h + 2 * cell), interpolation=cv2.INTER_CUBIC)[:h, :w]
def fbm(h, w, cell, oct, seed):
    o = np.zeros((h, w), np.float32); a = 1; t = 0
    for i in range(oct): o += a * noise(h, w, max(2, cell >> i), seed + i); t += a; a *= .5
    return o / t
yy, xx = np.mgrid[0:H, 0:W].astype(np.float32)
# domain-warped height field -> folded liquid surface
wx = fbm(H, W, 420, 3, 3) * 380; wy = fbm(H, W, 420, 3, 9) * 380
u = (xx + wx) / 260.0; v = (yy + wy) / 260.0
h = np.sin(u * 1.3 + np.sin(v * .9) * 1.8) * .55 + np.sin(v * 1.1 - u * .6) * .45
h = cv2.GaussianBlur(h.astype(np.float32), (0, 0), 6)
gx = cv2.Sobel(h, cv2.CV_32F, 1, 0, ksize=5) * 9; gy = cv2.Sobel(h, cv2.CV_32F, 0, 1, ksize=5) * 9
n = np.dstack([-gx, -gy, np.ones_like(h)]); n /= np.linalg.norm(n, axis=2, keepdims=True)
# reflect view vector (0,0,-1) and look up a studio environment: dark room, two long softboxes, a rim light
r = n * (2 * n[..., 2:3]) - np.array([0, 0, 1], np.float32)
ry = r[..., 1]; rx = r[..., 0]
env = .04 + .9 * np.exp(-((ry + .35) / .07) ** 2) + .55 * np.exp(-((ry - .45) / .12) ** 2) + .35 * np.exp(-((rx - .55) / .1) ** 2)
env += .12 * (1 - np.abs(ry))
spec = np.clip(n[..., 2], 0, 1) ** 40 * .3
lum = np.clip(env + spec, 0, 1.4)
# the chrome form: a soft ribbon sweeping across the upper part, fading out downward
band = fbm(H, W, 600, 3, 21)
cy = H * .2 + np.sin(xx / 300 + 1.2) * 180 + (band - .5) * 500
mask = np.exp(-((yy - cy) / 260) ** 2) * np.clip(1.25 - yy / (H * .55), 0, 1)
mask = np.clip(mask * 1.6 - .25, 0, 1); mask = cv2.GaussianBlur(mask, (0, 0), 18)
tint = np.array([1.0, 0.98, 0.95], np.float32)  # very slightly cool steel (BGR)
chrome = lum[..., None] * 255 * tint
base = np.zeros((H, W, 3), np.float32)
g = np.linspace(0, 1, H, dtype=np.float32)[:, None, None]
base += (np.array([22, 20, 18], np.float32) * (1 - g) + np.array([6, 6, 5], np.float32) * g)
img = base * (1 - mask[..., None]) + chrome * mask[..., None] * .85
# soft studio glow behind the form and a fine grain
glow = cv2.GaussianBlur(mask, (0, 0), 120)[..., None] * np.array([60, 56, 52], np.float32) * .5
img += glow
img += np.random.default_rng(5).standard_normal((H, W, 1)).astype(np.float32) * 3
cv2.imwrite(sys.argv[1], np.clip(img, 0, 255).astype(np.uint8), [cv2.IMWRITE_WEBP_QUALITY, 82])
