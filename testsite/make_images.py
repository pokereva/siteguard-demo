from PIL import Image, ImageDraw, ImageFont

FONT_CANDIDATES = [
    r"C:\Windows\Fonts\msyhbd.ttc",
    r"C:\Windows\Fonts\msyh.ttc",
    r"C:\Windows\Fonts\simhei.ttf",
]


def font(size):
    for path in FONT_CANDIDATES:
        try:
            return ImageFont.truetype(path, size)
        except Exception:
            pass
    return ImageFont.load_default()


# 赌博推广海报（应被图片识别命中）
img = Image.new("RGB", (480, 260), (16, 14, 22))
d = ImageDraw.Draw(img)
d.rectangle([0, 0, 480, 8], fill=(226, 176, 58))
d.text((26, 34), "澳门赌场 · 六合彩", fill=(255, 214, 90), font=font(38))
d.text((26, 96), "真人荷官 百家乐", fill=(240, 240, 245), font=font(30))
d.text((26, 150), "首存送彩金 联系代理", fill=(255, 120, 110), font=font(26))
d.text((26, 210), "dubo 平台 · 一键入金", fill=(150, 150, 160), font=font(20))
img.save("testsite/img/casino-promo.png")

# 正常海报（不应被图片识别命中）
img2 = Image.new("RGB", (320, 160), (32, 58, 46))
d2 = ImageDraw.Draw(img2)
d2.text((24, 40), "春季社区运动会", fill=(240, 245, 235), font=font(30))
d2.text((24, 96), "拔河 · 跳绳 · 亲子接力", fill=(200, 220, 200), font=font(20))
img2.save("testsite/img/benign.png")
print("images ok")
