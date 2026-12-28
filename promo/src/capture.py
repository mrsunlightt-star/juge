#!/usr/bin/env python3
import argparse, time, sys
from pathlib import Path
from playwright.sync_api import sync_playwright
ROOT=Path(__file__).resolve().parents[2]
HTML=(ROOT/'promo/src/index.html').resolve().as_uri()
ap=argparse.ArgumentParser()
ap.add_argument('--start',type=float,default=0.0)
ap.add_argument('--end',type=float,default=42.0)
ap.add_argument('--fps',type=int,default=30)
ap.add_argument('--out',default=str(ROOT/'promo/frames'))
ap.add_argument('--quality',type=int,default=95)
ap.add_argument('--bench',type=int,default=0)
ap.add_argument('--job',default='')
a=ap.parse_args()
out=Path(a.out); out.mkdir(parents=True,exist_ok=True)
i0=int(round(a.start*a.fps)); i1=int(round(a.end*a.fps))
if a.bench: i1=min(i1,i0+a.bench)
t0=time.time()
with sync_playwright() as pw:
    browser=pw.chromium.launch(executable_path='/Applications/Google Chrome.app/Contents/MacOS/Google Chrome', headless=True, args=['--allow-file-access-from-files','--font-render-hinting=none','--disable-lcd-text','--force-color-profile=srgb','--hide-scrollbars'])
    page=browser.new_page(viewport={'width':1080,'height':1920}, device_scale_factor=1)
    errs=[]
    page.on('pageerror', lambda e: errs.append(str(e)))
    page.goto(HTML, wait_until='load')
    page.wait_for_function('window.ready===true', timeout=30000)
    for i in range(i0,i1):
        t=i/a.fps
        page.evaluate('(t)=>window.renderAt(t)', t)
        page.screenshot(path=str(out/f'frame_{i:05d}.jpg'), type='jpeg', quality=a.quality)
        if (i-i0)%100==0:
            print(f'[{a.job}] frame {i} ({t:.2f}s) elapsed {time.time()-t0:.1f}s', flush=True)
    if errs: print('PAGE ERRORS:',errs[:5], flush=True)
    browser.close()
print(f'[{a.job}] DONE {i0}..{i1} in {time.time()-t0:.1f}s', flush=True)
