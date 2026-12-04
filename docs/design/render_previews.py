#!/usr/bin/env python3
"""Renders the redesigned Kryon screens as images.

This is NOT an emulator. It is a layout renderer that draws the same structure with the same type
sizes, colours, spacing tokens and font scale as the Compose code, so the design can be reviewed
without a device. It is honest about that distinction and is only used for review.
"""
import sys, os
sys.path.insert(0, "/tmp/pil")
from PIL import Image, ImageDraw, ImageFont

# ── theme ────────────────────────────────────────────────────────────────────────────────────────
MOCHA = dict(
    primary=(0xB7, 0x94, 0xF6), onPrimary=(0x0E, 0x10, 0x18),
    primaryContainer=(0x1E, 0x22, 0x35), onPrimaryContainer=(0xEC, 0xEF, 0xF8),
    secondary=(0x38, 0xBD, 0xF8), tertiary=(0x34, 0xD3, 0x99),
    background=(0x0B, 0x0D, 0x14), onBackground=(0xF1, 0xF5, 0xF9),
    surface=(0x13, 0x17, 0x24), onSurface=(0xE2, 0xE8, 0xF0),
    surfaceVariant=(0x1C, 0x22, 0x35), onSurfaceVariant=(0xA8, 0xB3, 0xCF),
    outline=(0x3B, 0x43, 0x5E), error=(0xFB, 0x71, 0x85),
    accentIce=(0x5C, 0xC8, 0xFF),
)
LATTE = dict(
    primary=(0x88, 0x39, 0xEF), onPrimary=(0xFF, 0xFF, 0xFF),
    primaryContainer=(0xCC, 0xD0, 0xDA), onPrimaryContainer=(0x4C, 0x4F, 0x69),
    secondary=(0x1E, 0x66, 0xF5), tertiary=(0x40, 0xA0, 0x2B),
    background=(0xEF, 0xF1, 0xF5), onBackground=(0x4C, 0x4F, 0x69),
    surface=(0xE6, 0xE9, 0xEF), onSurface=(0x4C, 0x4F, 0x69),
    surfaceVariant=(0xDC, 0xE0, 0xE8), onSurfaceVariant=(0x5C, 0x5F, 0x77),
    outline=(0x9C, 0xA0, 0xB0), error=(0xD2, 0x0F, 0x39),
    accentIce=(0x02, 0x77, 0xBD),
)

# Type scale in px, from the sp values at mdpi-ish density then scaled for the render.
def px(sp, scale=1.0):
    return max(8, int(round(sp * scale)))

FONT_CANDIDATES = [
    "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf",
    "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf",
]
_REG = "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"
_BOLD = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"
_MONO = "/usr/share/fonts/truetype/dejavu/DejaVuSansMono.ttf"

def font(size, bold=False, mono=False):
    path = _MONO if mono else (_BOLD if bold else _REG)
    try:
        return ImageFont.truetype(path, size)
    except Exception:
        return ImageFont.load_default()

def text_len(d, txt, f, tracking=0.0):
    w = d.textlength(txt, font=f)
    return w + tracking * max(0, len(txt) - 1)

def draw_tracked(d, xy, txt, f, fill, tracking=0.0):
    x, y = xy
    for ch in txt:
        d.text((x, y), ch, font=f, fill=fill)
        x += d.textlength(ch, font=f) + tracking

class Screen:
    """A minimal vertical layout engine mirroring the Compose structure."""
    def __init__(self, w, h, theme, font_scale=1.0):
        self.W, self.H = w, h
        self.t = theme
        self.fs = font_scale
        self.img = Image.new("RGB", (w, h), theme["background"])
        self.d = ImageDraw.Draw(self.img)
        self.y = 0
        self.pad = int(w * 0.045)  # 16dp at 360dp

    def gap(self, dp): self.y += int(dp)

    def eyebrow(self, txt, color_key="onSurfaceVariant"):
        f = font(px(10.5, self.fs), bold=True)
        draw_tracked(self.d, (self.pad, self.y), txt.upper(), f, self.t[color_key], tracking=0.9)
        self.y += int(px(14, self.fs) * 1.2)

    def title(self, txt, size=26, color_key="onBackground"):
        f = font(px(size, self.fs), bold=True)
        # crude wrap
        words, line, lines = txt.split(), "", []
        maxw = self.W - 2 * self.pad
        for wd in words:
            trial = (line + " " + wd).strip()
            if self.d.textlength(trial, font=f) <= maxw: line = trial
            else: lines.append(line); line = wd
        if line: lines.append(line)
        for ln in lines:
            self.d.text((self.pad, self.y), ln, font=f, fill=self.t[color_key])
            self.y += int(px(size, self.fs) * 1.2)
        self.y += 2

    def body(self, txt, size=12, color_key="onSurfaceVariant", maxw=None):
        f = font(px(size, self.fs))
        maxw = maxw or (self.W - 2 * self.pad)
        words, line, lines = txt.split(), "", []
        for wd in words:
            trial = (line + " " + wd).strip()
            if self.d.textlength(trial, font=f) <= maxw: line = trial
            else: lines.append(line); line = wd
        if line: lines.append(line)
        for ln in lines:
            self.d.text((self.pad, self.y), ln, font=f, fill=self.t[color_key])
            self.y += int(px(size, self.fs) * 1.55)

    def fact(self, label, value, value_color_key="onSurface", emphasize=False):
        f = font(px(12, self.fs))
        fm = font(px(12, self.fs), bold=emphasize, mono=True)
        self.d.text((self.pad, self.y), label, font=f, fill=self.t["onSurfaceVariant"])
        vw = self.d.textlength(value, font=fm)
        self.d.text((self.W - self.pad - vw, self.y), value, font=fm, fill=self.t[value_color_key])
        self.y += int(px(12, self.fs) * 1.7) + 3

    def hairline(self):
        self.d.line([(self.pad, self.y), (self.W - self.pad, self.y)], fill=self.t["outline"], width=1)
        self.y += 8

    def primary(self, label, enabled=True):
        h = 52
        bg = self.t["surfaceVariant"] if not enabled else self.t["primary"]
        fg = self.t["onSurfaceVariant"] if not enabled else self.t["onPrimary"]
        self.d.rounded_rectangle([self.pad, self.y, self.W - self.pad, self.y + h], radius=12, fill=bg)
        f = font(px(13, self.fs), bold=True)
        tw = text_len(self.d, label.upper(), f, tracking=1.2)
        self.d.text(((self.W - tw) / 2, self.y + (h - px(13, self.fs) * 1.2) / 2),
                    label.upper(), font=f, fill=fg)
        self.y += h + 10

    def segmented(self, labels, selected, consequence):
        self.eyebrow("Performance preset")
        self.gap(6)
        inner_w = self.W - 2 * self.pad
        seg_h = 38
        self.d.rounded_rectangle([self.pad, self.y, self.pad + inner_w, self.y + seg_h],
                                 radius=6, fill=self.t["surfaceVariant"])
        n = len(labels)
        cw = (inner_w - 4) / n
        f = font(px(11.5, self.fs), bold=True)
        for i, lb in enumerate(labels):
            x0 = self.pad + 2 + i * cw
            if i == selected:
                self.d.rounded_rectangle([x0, self.y + 2, x0 + cw - 2, self.y + seg_h - 2],
                                         radius=6, fill=self.t["primary"])
                col = self.t["onPrimary"]
            else:
                col = self.t["onSurfaceVariant"]
            tw = self.d.textlength(lb, font=f)
            self.d.text((x0 + (cw - tw) / 2, self.y + 12), lb, font=f, fill=col)
        self.y += seg_h + 6
        f2 = font(px(10.5, self.fs))
        self.d.text((self.pad, self.y), consequence, font=f2, fill=self.t["onSurfaceVariant"])
        self.y += int(px(10.5, self.fs) * 1.6)

    def instance_row(self, name, sub, active):
        h = 46
        if active:
            self.d.rounded_rectangle([self.pad - 2, self.y, self.pad + 1, self.y + 28],
                                     radius=2, fill=self.t["accentIce"])
        f = font(px(15, self.fs), bold=active)
        self.d.text((self.pad + 14, self.y + 2), name, font=f, fill=self.t["onSurface"])
        fm = font(px(10.5, self.fs), mono=True)
        self.d.text((self.pad + 14, self.y + 22), sub, font=fm, fill=self.t["onSurfaceVariant"])
        if active:
            fa = font(px(10.5, self.fs), bold=True)
            tw = self.d.textlength("ACTIVE", font=fa)
            self.d.text((self.W - self.pad - tw, self.y + 12), "ACTIVE", font=fa, fill=self.t["accentIce"])
        self.y += h

    def nav(self, items, selected):
        # Height is 64dp with the label inside it, plus a top separator. The five labels are long
        # ("Instances", "Controls"), so the label is 10sp and the selected state is a short bar
        # above the icon rather than anything that could clip.
        bar_h = 66
        y0 = self.H - bar_h
        self.d.rectangle([0, y0, self.W, self.H], fill=self.t["surface"])
        self.d.line([(0, y0), (self.W, y0)], fill=self.t["outline"], width=1)
        n = len(items)
        cw = self.W / n
        f = font(px(10, self.fs), bold=False)
        for i, it in enumerate(items):
            cx = cw * i + cw / 2
            sel = (i == selected)
            col = self.t["accentIce"] if sel else self.t["onSurfaceVariant"]
            if sel:
                self.d.rounded_rectangle([cx - 11, y0 + 9, cx + 11, y0 + 11], radius=1,
                                         fill=self.t["accentIce"])
            # rounded square stands in for the destination icon
            self.d.rounded_rectangle([cx - 8, y0 + 19, cx + 8, y0 + 35], radius=4, fill=col)
            tw = self.d.textlength(it, font=f)
            self.d.text((cx - tw / 2, y0 + 43), it, font=f, fill=col)
        self.y = y0

def scallop(img, w, h, a=0.02):
    from PIL import ImageFilter
    return img.filter(ImageFilter.GaussianBlur(0))


# ── screens ──────────────────────────────────────────────────────────────────────────────────────
NAV = ["Play", "Instances", "Mods", "Controls", "Skins"]

def screen_play(t, fs=1.0, W=360, H=800):
    s = Screen(W, H, t, fs)
    s.y = 22
    s.eyebrow("Ready to launch"); s.gap(2)
    s.title("Survival 1.21.1", 26)
    s.body("1.21.1 · Fabric")
    s.gap(18)
    s.fact("Java", "Java 21", "tertiary")
    s.fact("Engine", "Ready", "tertiary")
    s.fact("Heap (configured)", "2048 MB")
    s.fact("Renderer", "Glues")
    s.fact("Resolution", "100% · cap 60 FPS")
    s.gap(10)
    s.primary("Play")
    s.gap(2)
    # two quiet text actions on one row
    f = font(px(12.5, fs), bold=True)
    s.d.text((s.pad, s.y), "Browse mods", font=f, fill=t["primary"])
    s.d.text((s.pad + 130, s.y), "Manage instances", font=f, fill=t["primary"])
    s.y += int(px(12.5, fs) * 2)
    s.gap(14)
    s.segmented(["Min", "Low", "Bal", "High"], 2,
                "2048 MB heap · 100% resolution · 60 FPS cap")
    s.gap(18)
    s.eyebrow("Your instances")
    s.instance_row("Survival 1.21.1", "1.21.1 · Vanilla", True)
    s.instance_row("Fabric Test", "1.20.1 · Fabric", False)
    s.nav(NAV, 0)
    return s.img

def screen_instances(t, fs=1.0, W=360, H=800):
    s = Screen(W, H, t, fs)
    s.y = 22
    s.eyebrow("Manage"); s.gap(2)
    s.title("Instances", 26)
    s.body("Each instance is its own game directory, mods, worlds and memory setting.")
    s.gap(16)
    for name, sub, active in [("Survival 1.21.1", "1.21.1 · Vanilla", True),
                              ("Fabric Test", "1.20.1 · Fabric", False),
                              ("Old World", "1.16.5 · Forge", False)]:
        s.instance_row(name, sub, active)
        s.hairline()
    s.gap(8)
    s.eyebrow("Renderer & memory")
    s.fact("Renderer", "Glues")
    s.fact("Heap", "2048 MB")
    s.fact("Resolution scale", "100%")
    s.nav(NAV, 1)
    return s.img

def screen_mods(t, fs=1.0, W=360, H=800):
    s = Screen(W, H, t, fs)
    s.y = 22
    s.eyebrow("For Survival 1.21.1"); s.gap(2)
    s.title("Mods", 26)
    s.body("1.21.1 · Fabric. Every result is filtered to this version and loader before it can be installed.")
    s.gap(12)
    # search field
    self_y = s.y
    s.d.rounded_rectangle([s.pad, self_y, W - s.pad, self_y + 48], radius=10,
                          outline=t["outline"], width=1)
    f = font(px(13, fs))
    s.d.text((s.pad + 14, self_y + 16), "Search mods, shaders, resource packs…", font=f,
             fill=t["onSurfaceVariant"])
    s.y = self_y + 60
    # segmented categories
    labels = ["Mods", "Shaders", "Resource packs"]
    inner = W - 2 * s.pad
    cw = inner / 3
    for i, lb in enumerate(labels):
        x0 = s.pad + i * cw
        fill = t["primary"] if i == 0 else t["surfaceVariant"]
        s.d.rounded_rectangle([x0, s.y, x0 + cw - 6, s.y + 34], radius=17, fill=fill)
        col = t["onPrimary"] if i == 0 else t["onSurfaceVariant"]
        ff = font(px(11, fs), bold=True)
        tw = s.d.textlength(lb, font=ff)
        s.d.text((x0 + (cw - 6 - tw) / 2, s.y + 10), lb, font=ff, fill=col)
    s.y += 48
    # results
    for i, (title, meta) in enumerate([
            ("Sodium", "1.2M downloads · Fabric · 1.21.1"),
            ("Iris Shaders", "480K downloads · Fabric · 1.21.1"),
            ("Lithium", "910K downloads · Fabric · 1.21.1")]):
        s.d.text((s.pad, s.y), title, font=font(px(14, fs), bold=True), fill=t["onSurface"])
        s.y += int(px(14, fs) * 1.4)
        s.d.text((s.pad, s.y), meta, font=font(px(10.5, fs)), fill=t["onSurfaceVariant"])
        s.y += int(px(10.5, fs) * 1.8)
        fw = font(px(11.5, fs), bold=True)
        s.d.text((W - s.pad - 52, s.y - int(px(10.5, fs) * 1.8) - 6), "Install", font=fw, fill=t["primary"])
        s.hairline()
    s.nav(NAV, 2)
    return s.img

def screen_settings(t, fs=1.0, W=360, H=800):
    s = Screen(W, H, t, fs)
    s.y = 22
    s.eyebrow("Launcher"); s.gap(2)
    s.title("Controls & Settings", 26)
    s.body("Accounts, memory, renderers and the in-game touch HUD.")
    s.gap(14)
    s.eyebrow("Accounts")
    s.instance_row("Steve", "Microsoft · selected", True)
    s.hairline()
    s.gap(6)
    s.eyebrow("Memory, display & controls")
    s.fact("Profile heap", "2048 MB")
    s.fact("Resolution scale", "100%")
    s.gap(6)
    s.eyebrow("Runtime & renderers")
    s.fact("Java 21", "Installed", "tertiary")
    s.fact("Native engine", "Verified", "tertiary")
    s.gap(6)
    s.eyebrow("Theme")
    # theme swatches
    sw = [MOCHA, LATTE, dict(primary=(0xEB,0xBC,0xBA)), dict(primary=(0x60,0xCD,0xFF)), dict(primary=(0x34,0xD3,0x99))]
    for i, th in enumerate(sw[:5]):
        x0 = s.pad + i * 52
        s.d.rounded_rectangle([x0, s.y, x0 + 40, s.y + 40], radius=8, fill=th["primary"])
        if i == 0:
            s.d.rounded_rectangle([x0, s.y, x0 + 40, s.y + 40], radius=8, outline=t["onSurface"], width=2)
    s.y += 52
    s.nav(NAV, 3)
    return s.img

def screen_skins(t, fs=1.0, W=360, H=800):
    s = Screen(W, H, t, fs)
    s.y = 22
    s.eyebrow("Your character"); s.gap(2)
    s.title("Skins", 26)
    s.body("The active skin is used the next time Minecraft launches. Online skins are browsed from the web and only saved when you set them.")
    s.gap(12)
    # active skin panel: figure + text
    panel_h = 170
    s.d.rounded_rectangle([s.pad, s.y, W - s.pad, s.y + panel_h], radius=16,
                          fill=t["surfaceVariant"])
    fx = s.pad + 40
    fy = s.y + 30
    s.d.rectangle([fx - 18, fy, fx + 18, fy + 40], fill=t["primary"])          # head
    s.d.rectangle([fx - 24, fy + 44, fx + 24, fy + 108], fill=t["primaryContainer"])  # body
    s.d.rectangle([fx - 24, fy + 112, fx - 4, fy + 150], fill=t["primaryContainer"])  # leg
    s.d.rectangle([fx + 4, fy + 112, fx + 24, fy + 150], fill=t["primaryContainer"])  # leg
    tx = s.pad + 100
    s.d.text((tx, s.y + 34), "Microsoft", font=font(px(10.5, fs), bold=True), fill=t["onSurfaceVariant"])
    s.d.text((tx, s.y + 54), "Default Character", font=font(px(15, fs), bold=True), fill=t["onSurface"])
    s.d.text((tx, s.y + 80), "Classic · tall", font=font(px(12, fs)), fill=t["onSurfaceVariant"])
    s.y += panel_h + 16
    s.eyebrow("Online gallery")
    # skin tiles
    for i in range(4):
        x0 = s.pad + (i % 4) * 62
        y0 = s.y + (i // 4) * 78
        s.d.rounded_rectangle([x0, y0, x0 + 54, y0 + 68], radius=8, fill=t["surfaceVariant"])
        s.d.rectangle([x0 + 18, y0 + 12, x0 + 36, y0 + 34], fill=t["primary"])
        s.d.rectangle([x0 + 14, y0 + 36, x0 + 40, y0 + 58], fill=t["primaryContainer"])
    s.y += 84
    s.nav(NAV, 4)
    return s.img

SCREENS = {
    "play": screen_play, "instances": screen_instances, "mods": screen_mods,
    "settings": screen_settings, "skins": screen_skins,
}

def main():
    out = os.path.join(os.path.dirname(__file__), "previews")
    os.makedirs(out, exist_ok=True)
    made = []
    for name, fn in SCREENS.items():
        img = fn(MOCHA, 1.0)
        p = os.path.join(out, f"{name}-dark.png")
        img.save(p); made.append(p)
    # light variant of the two most colour-heavy screens
    for name in ("play", "settings"):
        img = SCREENS[name](LATTE, 1.0)
        p = os.path.join(out, f"{name}-light.png")
        img.save(p); made.append(p)
    # large font-scale variant
    for name in ("play", "settings"):
        img = SCREENS[name](MOCHA, 1.3)
        p = os.path.join(out, f"{name}-dark-font13.png")
        img.save(p); made.append(p)
    # narrow phone
    img = screen_play(MOCHA, 1.0, W=320, H=760)
    p = os.path.join(out, "play-dark-320dp.png"); img.save(p); made.append(p)
    for m in made: print("wrote", m)

if __name__ == "__main__":
    main()
