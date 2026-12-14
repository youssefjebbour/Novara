import { chromium } from '@playwright/test';
import fs from 'node:fs/promises';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const env = Object.fromEntries(
  (await fs.readFile(path.join(root, '.env'), 'utf8'))
    .split(/\r?\n/)
    .filter((line) => line && !line.startsWith('#'))
    .map((line) => [line.slice(0, line.indexOf('=')), line.slice(line.indexOf('=') + 1)]),
);
const output = path.join(root, 'docs', 'screenshots');
await fs.mkdir(output, { recursive: true });
const browser = await chromium.launch({ channel: 'chrome', headless: true });
try {
  const page = await browser.newPage();
  async function capture(name, width) {
    await page.setViewportSize({ width, height: width === 390 ? 844 : 1000 });
    await page.waitForLoadState('networkidle');
    await page.evaluate(() => document.fonts.ready);
    for (const image of await page.locator('img').all()) {
      await image.scrollIntoViewIfNeeded();
      await image.evaluate(async (element) => {
        if (!element.complete) await new Promise((resolve, reject) => {
          element.onload = resolve;
          element.onerror = reject;
        });
        if (!element.naturalWidth) throw new Error('Image did not decode: ' + element.src);
      });
    }
    await page.evaluate(() => window.scrollTo(0, 0));
    await page.screenshot({ path: path.join(output, `${name}-${width}.png`), fullPage: true });
  }
  await page.goto(`http://localhost:${env.STOREFRONT_PORT}`);
  await capture('storefront', 1440);
  await capture('storefront', 390);
  await page.goto(`http://localhost:${env.ADMIN_PORT}/login`);
  await page.getByLabel('Email address').fill('admin@novara.demo');
  await page.getByLabel('Password', { exact: true }).fill(env.DEMO_PASSWORD);
  await page.getByRole('button', { name: 'Sign in', exact: true }).click();
  await page.getByRole('heading', { name: 'Store overview', level: 1 }).waitFor();
  await capture('administration', 1440);
  await capture('administration', 390);
  console.log('Saved four development screenshots in ' + output);
} finally {
  await browser.close();
}
