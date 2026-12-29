#!/usr/bin/env python3
"""下载主题用的字体到 web/fonts。全部是 SIL OFL 1.1 授权，可以随应用一起发布。

用法：python tools/fonts.py
英文数字只取拉丁字母那一小份；中文字体只有主题在用，只取仪表和 HUD 会显示的字（自动从代码里收集），别的字用系统字体。
"""
import re, sys, urllib.parse, urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / 'web/fonts'
UA = {'User-Agent': 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Safari/537.36'}
LATIN = [('Rajdhani', 600), ('Rajdhani', 700), ('Orbitron', 700), ('Barlow Condensed', 500), ('Barlow Condensed', 700), ('Baloo 2', 700), ('Cinzel', 700)]
HAN = [('ZCOOL KuaiLe', 400), ('Noto Serif SC', 700), ('Ma Shan Zheng', 400)]
SHOWN = [*sorted((ROOT / 'web/themes').glob('*.js')), *sorted((ROOT / 'web/hud').glob('*.js')), *(ROOT / 'web/js' / n for n in ('draw.js', 'live.js', 'stage.js', 'out.js'))]
get = lambda u: urllib.request.urlopen(urllib.request.Request(u, headers=UA), timeout=40).read()


def css(family, weight, text=''):
    u = f'https://fonts.googleapis.com/css2?family={urllib.parse.quote_plus(family)}:wght@{weight}' + (f'&text={urllib.parse.quote(text)}' if text else '')
    return get(u).decode()


def main():
    OUT.mkdir(parents=True, exist_ok=True); rules = ['/* 由 tools/fonts.py 生成。字体都是 SIL OFL 1.1 授权，授权全文在 OFL.txt */']
    han = ''.join(sorted(set(re.findall(r'[\u3000-\u30ff\u4e00-\u9fff\uff00-\uffef]', ''.join(p.read_text(encoding='utf-8') for p in SHOWN)))))
    for fam, w in LATIN + HAN:
        name = re.sub(r'\W', '', fam).lower() + f'-{w}.woff2'; big = (fam, w) in HAN
        c = css(fam, w, han + '0123456789%.:-' if big else '')
        # 拉丁字母的那一段总是最后一段
        url = re.findall(r'url\((https://[^)]+)\)', c)[-1]; b = get(url); (OUT / name).write_bytes(b); print(f'{fam} {w}: {len(b) // 1024} KB')
        rules.append(f"@font-face{{font-family:'{fam}';font-weight:{w};font-display:block;src:url({name}) format('woff2')}}")
    (OUT / 'fonts.css').write_text('\n'.join(rules) + '\n', encoding='utf-8', newline='\n'); print(len(han), '个汉字')


if __name__ == '__main__':
    if hasattr(sys.stdout, 'reconfigure'): sys.stdout.reconfigure(encoding='utf-8')
    main()
