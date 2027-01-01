#!/usr/bin/env python3
import json, os, pathlib
from playwright.sync_api import sync_playwright,expect
from test_offline import ROOT, URL, btn, green, answer_math, pick, state

KEY='polosaCheckpointV1'
def raw(page):return page.evaluate('(k)=>localStorage.getItem(k)',KEY)
def contents(page):return json.loads(raw(page))
def open_backup(page):btn(page,'Сохранения Экспорт JSON').click()
def feed(page,obj):
 data=obj if isinstance(obj,bytes) else json.dumps(obj,ensure_ascii=False).encode()
 page.locator('#backupInput').set_input_files({'name':'test.json','mimeType':'application/json','buffer':data})

def main():
 args={'args':['--no-sandbox','--disable-dev-shm-usage']}
 if os.environ.get('CHROMIUM'):args['executable_path']=os.environ['CHROMIUM']
 with sync_playwright() as pw:
  browser=pw.chromium.launch(**args)
  context=browser.new_context(viewport={'width':390,'height':844},is_mobile=True,has_touch=True,offline=True,accept_downloads=True)
  # Represent a genuine previous 0.8 installation: four distinct ledgers, older settings.
  context.add_init_script('''if(!localStorage.getItem('seedBackup')){localStorage.setItem('seedBackup','1');for(const [key,n] of [['polosa3',250],['polosaTest',17],['polosaGreen',3],['polosaGreenTest',5]])localStorage.setItem(key,JSON.stringify({balance:n,last:'',log:[],game:null}));localStorage.setItem('polosaFX',JSON.stringify({fx:0,music:0,touch:false,motion:false}))}''')
  page=context.new_page();errors=[];page.on('pageerror',lambda e: errors.append(str(e)));page.goto(URL)
  b=contents(page);assert [v['balance'] for v in b['states'].values()]==[250,17,3,5];assert b['effects']=={'fx':0,'music':0,'touch':False,'motion':False}
  # Play green daily to actual saved ready-state, then export while a result is already determined.
  green(page);btn(page,'Испытание дня · +1 шт.').click();answer_math(page)
  # Stop JS animation callback after real UI choice has persisted the selected target.
  page.evaluate('''window.savedRandom=Math.random;Math.random=()=>0''')
  page.locator('.row button').nth(0).click();page.evaluate('Math.random=window.savedRandom;clearTimeout(spinTimer)')
  assert contents(page)['states']['green']['game']['mode']=='reveal'
  page.locator('#backupButton').click()
  with page.expect_download() as dl:btn(page,'Сохранить полный JSON…').click()
  downloaded=json.loads(dl.value.path().read_bytes())
  assert downloaded==contents(page);assert downloaded['states']['green']['game']['targets']==[0,1]
  assert 'Браузеру передан JSON' in page.locator('#backupMessage').inner_text()
  # New browser profile simulates reinstall; import requires explicit second confirmation.
  fresh=browser.new_context(viewport={'width':360,'height':740},offline=True,is_mobile=True,has_touch=True)
  pg=fresh.new_page();pg.on('pageerror',lambda e:errors.append(str(e)));pg.goto(URL);prior=raw(pg);assert pg.evaluate('document.documentElement.scrollWidth<=innerWidth')
  pg.locator('#backupButton').click();feed(pg,downloaded);expect(pg.locator('#backupConfirm')).to_be_visible();assert raw(pg)==prior;btn(pg,'Заменить сохранения').click()
  assert contents(pg)==downloaded;btn(pg,'Закрыть').click()
  # Restore pre-rolled key selection, no re-roll, no balance contamination.
  green(pg);assert pg.locator('h1').inner_text()=='Ключ найден';assert state(pg)['game']['stage']==2
  btn(pg,'Дальше →').click();pick(pg,0);pg.wait_for_timeout(300);assert state(pg)['balance']==4 and len(state(pg)['log'])==1
  btn(pg,'На главную').click();assert not btn(pg,'Обновление в 00:00').is_enabled()
  # The four counters and settings survived a fresh instance; invalid JSON doesn't mutate any.
  pg.locator('#backupButton').click();baseline=raw(pg)
  for invalid in [b'not json',{'format':'polosa-backup','version':999},dict(downloaded,states=dict(downloaded['states'],green={'balance':-1,'last':'','log':[],'game':None}))]:
   feed(pg,invalid);expect(pg.locator('#backupMessage')).to_contain_text('отклонён');assert not pg.locator('#backupConfirm').is_visible();assert raw(pg)==baseline
  # Legacy single ledger replaces exactly the selected game after confirmation.
  feed(pg,{'balance':77,'last':'','log':[],'game':None});expect(pg.locator('#backupConfirm')).to_be_visible();assert 'Зелёная · основной' in pg.locator('#backupReview').inner_text();assert raw(pg)==baseline;btn(pg,'Заменить сохранения').click();result=contents(pg);assert result['states']['green']['balance']==77;assert result['states']['classic']==downloaded['states']['classic'];assert result['states']['greenTest']==downloaded['states']['greenTest'];btn(pg,'Закрыть').click()
  # Native storage-failure simulation: don't commit or display imported state as successful.
  native=browser.new_context(viewport={'width':390,'height':844},offline=True);native.add_init_script('''window.Pocket={readBundle:()=>localStorage.getItem('native')||'',writeBundle:(x)=>{if(window.failWrites)return false;localStorage.setItem('native',x);return true},backupStatus:()=>JSON.stringify({folder:'',access:false,auto:false}),effects:()=>'{"music":0,"fx":0,"motion":false,"touch":false}',read:()=>'',readTest:()=>'',readGreen:()=>'',readGreenTest:()=>'',tap:()=>{},importBackup:()=>{},exportBackup:()=>{},chooseBackupFolder:()=>{},copyBackupNow:()=>{},setAutoBackup:()=>{}}''')
  pn=native.new_page();pn.on('pageerror',lambda e:errors.append(str(e)));pn.goto(URL);pn.locator('#backupButton').click();assert 'Внешние копии не настроены; внутренние исчезнут' in pn.locator('#backupFolderStatus').inner_text();assert not btn(pn,'Записать копию сейчас').is_enabled();pn.evaluate('(b)=>window.onPolosaBackupEvent({type:"import",contents:JSON.stringify(b),message:"file",status:{folder:"",access:false}})',downloaded);prev=pn.evaluate("localStorage.getItem('native')");pn.evaluate('window.failWrites=true');btn(pn,'Заменить сохранения').click();assert pn.evaluate("localStorage.getItem('native')")==prev and 'не подтверждена' in pn.locator('#backupMessage').inner_text();assert pn.evaluate('bundle.states.classic.balance')==0
  assert not errors,errors
  print('PASS: migration, actual JSON download, clean-profile import, pre-rolled outcome, independent ledgers, effects, daily limit, invalid file, legacy file, and atomic native simulated failure.')
  pg.screenshot(path=str(ROOT.parent/'backup-mobile.png'));browser.close()
if __name__=='__main__':main()
