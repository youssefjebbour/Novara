import { test, expect } from '@playwright/test';
import fs from 'node:fs';
const env = Object.fromEntries(fs.readFileSync('.env.test', 'utf8').split(/\r?\n/).filter(l => l && !l.startsWith('#')).map(l => [l.slice(0,l.indexOf('=')),l.slice(l.indexOf('=')+1)]));
const store = 'http://localhost:25174', admin = 'http://localhost:25175';
async function login(page, origin, role) {
  await page.goto(origin+'/login');
  await page.getByLabel('Email address').fill(role+'@novara.demo');
  await page.getByLabel('Password', {exact:true}).fill(env.DEMO_PASSWORD);
  await page.getByRole('button',{name:'Sign in',exact:true}).click();
  await expect(page).not.toHaveURL(/\/login/);
}
for (const mobile of [false,true]) {
  test(`commerce pages load persisted data ${mobile?'mobile':'desktop'}`,async({page})=>{
    test.setTimeout(180000);
    if(mobile) await page.setViewportSize({width:390,height:844});
    const errors=[];
    page.on('pageerror',e=>errors.push(e.message));
    page.on('response',r=>{if(r.url().includes('/api/')&&r.status()>=400)errors.push(r.status()+' '+r.url());});
    await login(page,admin,'admin');
    for(const route of ['returns','promotions','replenishment','delivery','cart-recovery','users','audit','support','loyalty','business-analytics','demand-forecast','marketing-ai']){
      await page.goto(admin+'/'+route); await page.waitForLoadState('networkidle');
      await expect(page.locator('h1').first()).toBeVisible();
      await expect(page.getByText('Page not found',{exact:true})).toHaveCount(0);
      expect(errors,route).toEqual([]);
      expect(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+2),route+' fits viewport').toBeTruthy();
    }
    await login(page,store,'customer');
    for(const route of ['returns','receipts','promotions','tracking','support','loyalty','saved-cart','recommendations','ai-support']){
      await page.goto(store+'/account/'+route);await page.waitForLoadState('networkidle');
      await expect(page.locator('h1').first()).toBeVisible();expect(errors,route).toEqual([]);
      expect(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+2),route+' fits viewport').toBeTruthy();
    }
    await page.screenshot({path:`.runtime/commerce-${mobile?'mobile':'desktop'}.png`,fullPage:true});
  });
}
test('customer submits support ticket and sees persisted reply',async({page,browser})=>{
  const subject='Browser support '+Date.now();
  await login(page,store,'customer');await page.goto(store+'/account/support');
  await page.getByLabel('Subject',{exact:true}).fill(subject);
  await page.getByLabel('Description',{exact:true}).fill('Please explain product compatibility.');
  await page.getByRole('button',{name:'Submit ticket',exact:true}).click();
  await expect(page.getByRole('heading',{name:new RegExp(subject)})).toBeVisible();
  const ctx=await browser.newContext();const staff=await ctx.newPage();
  await login(staff,admin,'admin');await staff.goto(admin+'/support');
  await staff.getByRole('button',{name:new RegExp(subject)}).click();
  await staff.getByLabel('Reply',{exact:true}).fill('We can help with compatibility.');
  await staff.getByRole('button',{name:'Send reply',exact:true}).click();
  await expect(staff.getByText('We can help with compatibility.',{exact:true})).toBeVisible();
  await page.reload();await page.getByRole('button',{name:new RegExp(subject)}).click();
  await expect(page.getByText('We can help with compatibility.',{exact:true})).toBeVisible();
  await ctx.close();
});
test('saved AI support reply renders and survives refresh',async({page,request})=>{
  await login(page,store,'customer');
  const token=await page.evaluate(()=>JSON.parse(sessionStorage.getItem('novara-session')).accessToken);
  const headers={Authorization:'Bearer '+token};
  const base='http://localhost:28080/api/ai/support/conversations';
  const conversations=await (await request.get(base,{headers})).json();
  let saved;
  for(const c of conversations){
    const d=await (await request.get(base+'/'+c.id,{headers})).json();
    if(d.messages.some(m=>m.role==='assistant'&&m.status==='completed')){saved=c;break;}
  }
  expect(saved,'Run the live AI integration check to create a saved reply').toBeTruthy();
  await page.goto(store+'/account/ai-support');
  await page.getByLabel('Conversation',{exact:true}).selectOption(saved.id);
  const reply=page.locator('.commerce-answer').last();
  await expect(reply).toContainText(/Power Adapter/);
  const text=await reply.innerText();
  await page.reload();
  await page.getByLabel('Conversation',{exact:true}).selectOption(saved.id);
  await expect(reply).toHaveText(text);
});
