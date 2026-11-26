import { test, expect } from '@playwright/test';

for (const app of [
  { name: 'OMS', url: 'http://localhost:5175', email: 'admin@novara.demo', heading: 'Store overview' },
  { name: 'storefront', url: 'http://localhost:5174', email: 'customer@novara.demo', heading: 'Your NOVARA' },
]) {
  test(`${app.name} proxies API, images and sign-in`, async ({ page, request }) => {
    const categories = await request.get(`${app.url}/api/categories`);
    expect(categories.status()).toBe(200);
    expect(Array.isArray(await categories.json())).toBeTruthy();

    const image = await request.get(`${app.url}/media/catalog/workspace.jpg`);
    expect(image.status()).toBe(200);
    expect(image.headers()['content-type']).toMatch(/^image\//);

    await page.goto(`${app.url}/login`);
    await page.getByLabel('Email address').fill(app.email);
    await page.getByLabel('Password', { exact: true }).fill(process.env.DEMO_PASSWORD || 'NovaraDemo!2026');
    const loginResponse = page.waitForResponse((response) =>
      response.url() === `${app.url}/api/auth/login` && response.request().method() === 'POST',
    );
    await page.getByRole('button', { name: 'Sign in', exact: true }).click();
    expect((await loginResponse).status()).toBe(200);
    try {
      await expect(page.getByRole('heading', { name: app.heading, exact: true })).toBeVisible();
      await page.waitForLoadState('networkidle');
      await expect(page.locator('.error-box')).toHaveCount(0);
    } finally {
      const refreshToken = await page.evaluate(() =>
        JSON.parse(sessionStorage.getItem('novara-session') || 'null')?.refreshToken,
      );
      if (refreshToken) {
        const logout = await request.post(`${app.url}/api/auth/logout`, { data: { refreshToken } });
        expect(logout.ok()).toBeTruthy();
      }
    }
  });
}
