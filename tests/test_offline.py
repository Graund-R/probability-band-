#!/usr/bin/env python3
"""Offline responsive end-to-end / probability checks, no network or user data."""
import json, os, pathlib
from datetime import datetime
from playwright.sync_api import sync_playwright

ROOT=pathlib.Path(__file__).resolve().parents[1]
URL=(ROOT/'assets/index.html').as_uri()
CHROMIUM=os.environ.get('CHROMIUM')

def ledger(page,key):
 return page.evaluate('(k)=>JSON.parse(localStorage.getItem(k))',key)
def btn(page,text):
 return page.get_by_role('button',name=text,exact=True)
def state(page):
 return page.evaluate('JSON.parse(JSON.stringify(db))')
def answer_math(page):
 btn(page,'Начать отсчёт').click()
 for _ in range(3):
  i=page.evaluate('db.game.correct')
  page.locator('.row button').nth(i).click()
 btn(page,'Дальше →').click()
def pick(page,index,draw=0,expect_reload=False):
 # Trigger the exact UI handler; deterministic source controls only this draw.
 page.evaluate('(x)=>{window.savedRandom=Math.random;Math.random=()=>x}',draw)
 page.locator('.row button').nth(index).click()
 page.evaluate('Math.random=window.savedRandom')
 if expect_reload:
  assert state(page)['game']['mode']=='reveal'
  page.reload()
def wheel(page,draw,reload=False):
 page.evaluate('(x)=>{window.savedRandom=Math.random;Math.random=()=>x}',draw)
 btn(page,'Крутить колесо').click()
 page.evaluate('Math.random=window.savedRandom')
 if reload:
  assert state(page)['game']['mode']=='spin'
  page.reload()

def green(page,test=False):
 btn(page,'Зелёная').click()
 if test:btn(page,'Тест ∞').click()

def assert_layout(page):
 assert page.evaluate('document.documentElement.scrollWidth <= innerWidth')
 assert page.locator('article').is_visible()

def main():
 with sync_playwright() as pw:
  browser=pw.chromium.launch(executable_path=CHROMIUM,args=['--no-sandbox','--disable-dev-shm-usage'])
  context=browser.new_context(viewport={'width':390,'height':844},is_mobile=True,has_touch=True,offline=True)
  context.add_init_script('''if(!localStorage.getItem('seeded')){localStorage.setItem('seeded','1');localStorage.setItem('polosaFX',JSON.stringify({fx:0,music:0,touch:false,motion:false}));localStorage.setItem('polosa3','{"balance":250,"last":"","log":[],"game":null}');localStorage.setItem('polosaTest','{"balance":123,"last":"","log":[],"game":null}') }''')
  page=context.new_page();errors=[];page.on('pageerror',lambda e: errors.append(str(e)))
  page.goto(URL);assert_layout(page)
  main_before=page.evaluate("localStorage.getItem('polosa3')")
  test_before=page.evaluate("localStorage.getItem('polosaTest')")
  assert btn(page,'Испытание дня · +250 ₽').is_enabled()
  green(page);assert_layout(page)
  assert page.locator('body').evaluate("el=>el.classList.contains('green')")
  assert page.locator('#balance').inner_text()=='0 шт.'
  btn(page,'Правила').click();assert '45,5%' in page.locator('#rules').inner_text();assert '65,5%' in page.locator('#rules').inner_text();assert '40,5%' in page.locator('#rules').inner_text();assert '₽' not in page.locator('#rules').inner_text();btn(page,'Понятно').click()
  btn(page,'Испытание дня · +1 шт.').click();answer_math(page)
  assert '45,5%' in page.locator('article').inner_text()
  pick(page,0,expect_reload=True) # reload always opens original; return to green, resolve saved choice
  green(page);btn(page,'Дальше →').click()
  assert '65,5%' in page.locator('article').inner_text()
  pick(page,0);page.wait_for_timeout(300)
  assert page.locator('h1').inner_text()=='Кейс открыт!'
  assert state(page)['balance']==1
  assert len(state(page)['log'])==1
  btn(page,'На главную').click();assert not btn(page,'Обновление в 00:00').is_enabled()
  btn(page,'Всё или ничего').click()
  amount=page.locator('#amount');amount.fill('0.5');assert not btn(page,'Начать игру').is_enabled();amount.fill('2');assert not btn(page,'Начать игру').is_enabled();amount.fill('1');assert btn(page,'Начать игру').is_enabled();btn(page,'Начать игру').click()
  assert state(page)['balance']==0
  btn(page,'Начать отсчёт').click();page.locator('.row button').nth(page.evaluate('(db.game.correct+1)%4')).click()
  assert '40,5%' in page.locator('article').inner_text();assert '59,5%' in page.locator('article').inner_text()
  assert page.locator('#dial').evaluate('el=>el.style.background').find('145.8deg')!=-1
  wheel(page,.4049,reload=True);green(page);assert page.locator('h1').inner_text()=='Ещё одна попытка';assert state(page)['game']['saves']==1
  btn(page,'Повторить').click();answer_math(page);pick(page,2);page.wait_for_timeout(300)  # targets [0,1] -> fail
  assert page.locator('h1').inner_text()=='Колесо судьбы'
  wheel(page,.4051,reload=True);green(page)
  assert state(page)['balance']==0 and state(page)['game'] is None
  assert len(state(page)['log'])==2 and state(page)['log'][-1]['delta']==-1
  btn(page,'На главную').click()
  # Original ledger strings remain bit-identical after all green game operations.
  assert page.evaluate("localStorage.getItem('polosa3')")==main_before
  assert page.evaluate("localStorage.getItem('polosaTest')")==test_before
  assert page.evaluate('bundle.states.classic.balance')==250 and page.evaluate('bundle.states.classicTest.balance')==123
  btn(page,'Тест ∞').click();assert btn(page,'Играть · +1 шт.').is_enabled()
  for _ in range(2):
   btn(page,'Играть · +1 шт.').click();answer_math(page);pick(page,0);btn(page,'Дальше →').click();pick(page,0);btn(page,'На главную').click()
  assert state(page)['balance']==2 and len(state(page)['log'])==2
  btn(page,'Списать расход').click();page.locator('#amount').fill('1');btn(page,'Подтвердить расход').click();assert state(page)['balance']==1
  btn(page,'Статистика').click();assert 'шт.' in page.locator('article').inner_text() and '₽' not in page.locator('article').inner_text();btn(page,'На главную').first.click()
  btn(page,'Основной').click();assert state(page)['balance']==0 and len(state(page)['log'])==2
  # Original game still plays at 250 rubles, with original storage and wheel chance.
  btn(page,'Обычная').click();assert page.locator('#balance').inner_text()=='250 ₽';btn(page,'Испытание дня · +250 ₽').click();answer_math(page);pick(page,0);btn(page,'Дальше →').click();pick(page,0);btn(page,'На главную').click();assert state(page)['balance']==500
  btn(page,'Всё или ничего').click();page.locator('#amount').fill('50');btn(page,'Начать игру').click();btn(page,'Начать отсчёт').click();page.locator('.row button').nth(page.evaluate('(db.game.correct+1)%4')).click();assert '25%' in page.locator('article').inner_text();wheel(page,.5);page.wait_for_timeout(450);assert state(page)['balance']==450;btn(page,'На главную').click()
  assert page.evaluate("localStorage.getItem('polosaTest')")==test_before
  # Check the transition to next local day without using real user time.
  green(page);assert not btn(page,'Обновление в 00:00').is_enabled()
  nextday=page.evaluate('new Date(new Date().getFullYear(),new Date().getMonth(),new Date().getDate()+1,0,0,1).toISOString()')
  page.clock.set_fixed_time(datetime.fromisoformat(nextday.replace('Z','+00:00')))
  page.wait_for_timeout(350);assert btn(page,'Испытание дня · +1 шт.').is_enabled()
  # Seeded Monte Carlo verifies symmetric fractional probabilities over all positions.
  rates=page.evaluate('''()=>{let seed=2112;const rng=()=>{seed=(Math.imul(seed,1664525)+1013904223)>>>0;return seed/4294967296};return [[3,45.5],[2,65.5]].map(([count,chance])=>{let seen=Array(count).fill(0);for(let n=0;n<200000;n++){let targets=validTargets(count,chance,rng);if(!targets.length||targets.length>2||new Set(targets).size!==targets.length)throw Error('targets');for(const t of targets)seen[t]++}return seen.map(x=>x/2000)})}''')
  print('Empirical position probabilities:',rates)
  assert all(abs(n-45.5)<.5 for n in rates[0]),rates
  assert all(abs(n-65.5)<.5 for n in rates[1]),rates
  assert not errors,errors
  page.screenshot(path=str(ROOT.parent/'green-main.png'))
  context.close()
  # Simulate the documented Android Pocket bridge; confirm four distinct write keys.
  ctx=browser.new_context(viewport={'width':360,'height':740},offline=True)
  ctx.add_init_script('''window.Pocket={readBundle:()=>localStorage.getItem('nativeCheckpoint')||'',writeBundle:(v)=>{localStorage.setItem('nativeCheckpoint',v);return true},backupStatus:()=>JSON.stringify({folder:'',access:false,auto:false}),effects:()=>'{"fx":0,"music":0,"motion":false,"touch":false}',setEffects:()=>{},tap:()=>{}};for(const [read,write,key] of [['read','write','classic'],['readTest','writeTest','classicTest'],['readGreen','writeGreen','green'],['readGreenTest','writeGreenTest','greenTest']]){Pocket[read]=()=>localStorage.getItem(key)||'';Pocket[write]=(v)=>{localStorage.setItem(key,v);return true}}''')
  pg=ctx.new_page();pg.goto(URL);assert_layout(pg)
  green(pg,True);btn(pg,'Играть · +1 шт.').click();assert pg.evaluate("JSON.parse(localStorage.getItem('nativeCheckpoint')).states.greenTest.game.amount")==1;btn(pg,'В основной').click();btn(pg,'Испытание дня · +1 шт.').click();assert pg.evaluate("JSON.parse(localStorage.getItem('nativeCheckpoint')).states.green.game.amount")==1
  assert pg.evaluate("localStorage.getItem('classic')") is None and pg.evaluate("localStorage.getItem('classicTest')") is None
  print('PASS: offline mobile UI, all ledgers, day reset, saved outcomes, fractional odds, classic regression, simulated Pocket bridge.')
  browser.close()
if __name__=='__main__':main()
