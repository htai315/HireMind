import { test, expect } from '@playwright/test'

test('displays live status through the same-origin gateway', async ({ page }) => {
  await page.goto('/')
  await expect(page.getByRole('heading', { name: 'Hệ thống sẵn sàng' })).toBeVisible()
  await expect(page.getByText('Đã kết nối', { exact: true })).toHaveCount(3)
  await expect(page.getByRole('link', { name: 'Xem JSON' })).toHaveAttribute('href', '/api/v1/health')
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true)
})

test('can retry after an interrupted request', async ({ page }) => {
  await page.route('**/api/v1/health', route => route.abort(), { times: 1 })
  await page.goto('/')
  await expect(page.getByRole('heading', { name: 'Chưa kết nối được API' })).toBeVisible()
  await page.getByRole('button', { name: 'Kiểm tra lại' }).click()
  await expect(page.getByRole('heading', { name: 'Hệ thống sẵn sàng' })).toBeVisible()
})
