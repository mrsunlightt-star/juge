#!/usr/bin/env python3
import sys, time
from pathlib import Path
from playwright.sync_api import sync_playwright
ROOT=Path(__file__).resolve().parents[2]
html=(ROOT/'promo/src/index.html').resolve().as_uri()
out=Path('/tmp/promo_preview'); out.mkdir(exist_ok=True)
times=[float(x) for x in sys.argv[1:]] if len(sys.argv)>1 else [0.6,1.8,2.8,4.4,5.5,6.8,8.4,9.8,11.5,13.2,14.6,16.5,18.3,19.2,20.3,21.6,22.4,23.9,24.9,26.0,27.6,29.3,30.6,32.0,33.5,34.9,36.2,37.2,38.6,40.5,41.5]
with sync_playwright() as pw:
    browser=pw.chromium.launch(executable_path='/Applications/Google Chrome.app/Contents/MacOS/Google Chrome', headless=True, args=['--allow-file-access-from-files','--font-render-hinting=none','--disable-lcd-text'])
    page=browser.new_page(viewport={'width':1080,'height':1920}, device_scale_factor=1)
    errs=[]
    page.on('console', lambda m: errs.append(m.type+': '+m.text) if m.type in ('error','warning') else None)
    page.on('pageerror', lambda e: errs.append('PAGEERROR: '+str(e)))
    page.goto(html, wait_until='load')
    try:
        page.wait_for_function('window.ready===true', timeout=30000)
    except Exception as e:
        print('READY TIMEOUT',e, errs)
    for t in times:
        page.evaluate('(t)=>window.renderAt(t)', t)
        page.wait_for_timeout(35)
        page.screenshot(path=str(out/f'p_{t:05.2f}.jpg'), type='jpeg', quality=90)
    print('drawn',len(times),'errors:',errs[:12])
    browser.close()
