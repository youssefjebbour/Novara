import { test, expect, chromium } from '@playwright/test';
import fs from 'node:fs';
const env = Object.fromEntries(
  fs
    .readFileSync('.env.test', 'utf8')
    .split(/\r?\n/)
    .filter((l) => l && !l.startsWith('#'))
    .map((l) => {
      const i = l.indexOf('=');
      return [l.slice(0, i), l.slice(i + 1)];
    }),
);
const base = 'http://localhost:25175';
const api = 'http://localhost:28080/api';
async function login(page, role = 'admin') {
  await page.goto(base + '/login');
  await page.getByLabel('Email address').fill(role + '@novara.demo');
  await page.getByLabel('Password', { exact: true }).fill(env.DEMO_PASSWORD);
  await page.getByRole('button', { name: 'Sign in', exact: true }).click();
  await expect(page).not.toHaveURL(/\/login/);
}
async function answer(page, question) {
  const previousAnswers = await page.locator('.ai-answer').count();
  await page.getByLabel('Ask NOVARA Analyst').fill(question);
  await page.getByRole('button', { name: 'Send message', exact: true }).click();
  await expect(page.getByRole('button', { name: 'Send message', exact: true })).toBeDisabled();
  await expect(page.locator('.ai-thinking')).toBeHidden({ timeout: 65000 });
  // An absent answer also has zero busy elements: first wait for the new reply to mount.
  await expect(page.locator('.ai-answer')).toHaveCount(previousAnswers + 1, { timeout: 65000 });
  await expect(page.locator('.ai-answer').last()).toHaveAttribute('aria-busy', 'false', { timeout: 10000 });
  await expect(page.locator('.ai-error')).toHaveCount(0);
}

test('assistant persists real Groq conversation across refresh, logout and complete browser restart', async ({
  page,
  request,
}) => {
  test.skip(!env.GROQ_API_KEY, 'Set backend GROQ_API_KEY in .env.test for the live-provider test.');
  test.setTimeout(240000);
  await login(page);
  await expect(page.getByRole('navigation', { name: 'OMS navigation' }).getByRole('link').first()).toHaveText(
    'AI Assistant',
  );
  await page.getByRole('link', { name: 'AI Assistant', exact: true }).click();
  await expect(page.getByRole('heading', { name: /How can I help/ })).toBeVisible();
  await page.screenshot({ path: '.runtime/assistant-desktop-empty.png' });
  const session = await page.evaluate(() => JSON.parse(sessionStorage.getItem('novara-session')));
  const headers = { Authorization: 'Bearer ' + session.accessToken };
  const overview = await (await request.get(api + '/admin/analytics/overview?days=30', { headers })).json();
  const allOrders = await (await request.get(api + '/admin/orders?size=1', { headers })).json();
  const question =
    'How many orders do we have in total, and in the last 30 days? Give the exact counts from the current snapshot, with clear labels. Keep it to two short sentences.';
  await answer(page, question);
  const response = page.locator('.ai-message-assistant');
  await expect(response).toHaveCount(1);
  const first = await response.innerText();
  expect(first.replaceAll(',', '')).toContain(String(overview.totalOrders));
  expect(first.replaceAll(',', '')).toContain(String(allOrders.totalElements));
  await page.getByRole('button', { name: 'Rename conversation', exact: true }).click();
  const title = 'Persistence check ' + Date.now();
  await page.getByLabel('Conversation name').fill(title);
  await page.getByRole('button', { name: 'Save name', exact: true }).click();
  await page.reload();
  await page.getByRole('button', { name: title, exact: true }).click();
  await expect.poll(() => page.locator('.ai-message-assistant').innerText()).toBe(first);
  await answer(
    page,
    'Which two time scopes did I ask about in my previous question? Answer in one sentence without adding numbers.',
  );
  await expect(page.locator('.ai-message-assistant')).toHaveCount(2);
  await expect(page.locator('.ai-message-assistant').last()).toContainText(/30|thirty/i);
  await page.screenshot({ path: '.runtime/assistant-desktop-chat.png' });
  await page.locator('.admin-account > button').click();
  await page.getByRole('button', { name: 'Sign out', exact: true }).click();
  await login(page);
  await page.getByRole('link', { name: 'AI Assistant', exact: true }).click();
  await page.getByRole('button', { name: title, exact: true }).click();
  await expect(page.locator('.ai-message')).toHaveCount(4);
  // Close a separately launched browser process, then launch a brand-new one.
  let browser = await chromium.launch({ channel: 'chrome', headless: true });
  let reopened = await browser.newPage();
  await login(reopened);
  await reopened.goto(base + '/ai-assistant');
  await reopened.getByRole('button', { name: title, exact: true }).click();
  await expect(reopened.locator('.ai-message')).toHaveCount(4);
  await browser.close();
  browser = await chromium.launch({ channel: 'chrome', headless: true });
  reopened = await browser.newPage();
  try {
    await login(reopened);
    await reopened.goto(base + '/ai-assistant');
    await reopened.getByRole('button', { name: title, exact: true }).click();
    await expect(reopened.locator('.ai-message')).toHaveCount(4);
    await answer(
      reopened,
      'Summarize our conversation so far in two short sentences. Do not introduce new statistics.',
    );
    await expect(reopened.locator('.ai-message')).toHaveCount(6);
    await reopened.getByRole('button', { name: 'New conversation', exact: true }).click();
    await expect(reopened.getByRole('heading', { name: /How can I help/ })).toBeVisible();
    await reopened.getByRole('button', { name: title, exact: true }).click();
    await reopened.getByRole('button', { name: 'Delete conversation', exact: true }).click();
    await reopened.getByRole('button', { name: 'Delete permanently', exact: true }).click();
    await expect(reopened.getByRole('button', { name: title, exact: true })).toHaveCount(0);
    await reopened.reload();
    await expect(reopened.getByRole('button', { name: title, exact: true })).toHaveCount(0);
  } finally {
    await browser.close();
  }
});

test('assistant responsive layout, navigation and safe provider failure rendering', async ({ page }) => {
  await login(page);
  await page.goto(base + '/ai-assistant');
  for (const width of [1440, 768, 390]) {
    await page.setViewportSize({ width, height: 900 });
    await expect(page.getByLabel('Ask NOVARA Analyst')).toBeVisible();
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBeTruthy();
    await page.waitForTimeout(350); // Allow the existing navigation breakpoint transition to settle.
    await page.screenshot({ path: `.runtime/assistant-${width}.png` });
  }
  await page.getByRole('button', { name: 'Show conversation history' }).click();
  await expect(page.getByRole('button', { name: 'New conversation', exact: true })).toBeVisible();
  await page.getByRole('button', { name: 'Close history', exact: true }).click();
  await page.getByRole('button', { name: 'Toggle navigation', exact: true }).click();
  await page.getByRole('link', { name: 'Orders', exact: true }).click();
  await expect(page).toHaveURL(/\/orders$/);
  await page.getByRole('button', { name: 'Toggle navigation', exact: true }).click();
  await page.getByRole('link', { name: 'AI Assistant', exact: true }).click();
  // Transport failure is simulated only in this UI-state check, never for the real-data check.
  await page.route('**/api/admin/assistant/conversations', (route) =>
    route.request().method() === 'POST'
      ? route.fulfill({
          status: 503,
          contentType: 'application/json',
          body: JSON.stringify({ message: 'Connection temporarily unavailable' }),
        })
      : route.continue(),
  );
  await page.getByLabel('Ask NOVARA Analyst').fill('Retain this unsent question');
  await page.getByRole('button', { name: 'Send message', exact: true }).click();
  await expect(page.getByRole('alert')).toContainText('Connection temporarily unavailable');
  await expect(page.getByLabel('Ask NOVARA Analyst')).toHaveValue('Retain this unsent question');
});

test('non-admin cannot see assistant navigation or open its page', async ({ page }) => {
  await login(page, 'manager');
  await expect(page.getByRole('link', { name: 'AI Assistant', exact: true })).toHaveCount(0);
  await page.goto(base + '/ai-assistant');
  await expect(page.getByRole('heading', { name: 'Access restricted' })).toBeVisible();
});

test('assistant renders Markdown safely and keeps long replies inside the chat', async ({ page }) => {
  await login(page);
  const conversation = { id: '00000000-0000-0000-0000-000000000099', title: 'Markdown safety check' };
  // A UI-only fixture tests malicious provider output without making a provider request.
  const content =
    '## Sales summary\n\n**Paid orders** and *pending orders*.\n\n- Review stock\n- Check sales\n\n```text\n' +
    'a'.repeat(500) +
    '\n```\n\n[Unsafe](javascript:alert(1))\n\n<img src=x onerror=alert(1)>\n\n![Remote image](https://example.invalid/tracker.png)';
  await page.route('**/api/admin/assistant/conversations**', (route) => {
    const isList = new URL(route.request().url()).pathname.endsWith('/conversations');
    return route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify(
        isList
          ? [conversation]
          : {
              conversation,
              messages: [{ id: 1, role: 'assistant', content, status: 'completed', days: 30 }],
            },
      ),
    });
  });
  await page.goto(base + '/ai-assistant');
  await page.getByRole('button', { name: conversation.title, exact: true }).click();
  const answer = page.locator('.ai-message-assistant');
  await expect(answer.getByRole('heading', { name: 'Sales summary' })).toBeVisible();
  await expect(answer.locator('strong')).toHaveText('Paid orders');
  await expect(answer.locator('li')).toHaveCount(2);
  await expect(answer.locator('img, script')).toHaveCount(0);
  expect(await answer.locator('a').getAttribute('href')).not.toMatch(/^javascript:/);
  for (const width of [1440, 768, 390]) {
    await page.setViewportSize({ width, height: 900 });
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBeTruthy();
  }
});
