import { test, expect } from '@playwright/test'

const username = process.env.E2E_USERNAME || 'admin'
const password = process.env.E2E_PASSWORD || ''

test.beforeEach(async ({ page }) => {
  if (!password) throw new Error('Set E2E_PASSWORD to run the Stellar browser smoke tests')
  await page.goto('/login')
  await page.locator('#login-username').fill(username)
  await page.locator('#login-password').fill(password)
  await page.getByRole('button', { name: '登录', exact: true }).click()
  await expect(page).not.toHaveURL(/\/login/)
})

test('representative pages render their primary content', async ({ page }) => {
  for (const path of ['/about', '/bookmarks/manage', '/inbox', '/system/user-profile', '/system/log']) {
    await page.goto(path)
    await expect(page.locator('h1').first()).toBeVisible()
  }
  await page.goto('/ai/chat')
  await expect(page.locator('textarea').first()).toBeVisible()
})

test('sidebar opens a grouped submenu and navigates', async ({ page }) => {
  await page.goto('/about')
  const sidebar = page.locator('aside[aria-label="侧栏"]')
  await sidebar.getByRole('button', { name: '书签' }).click()
  await expect(sidebar.getByRole('link', { name: '书签管理' })).toBeVisible()
  await sidebar.getByRole('link', { name: '书签管理' }).click()
  await expect(page).toHaveURL(/\/bookmarks\/manage/)
})

test('dark mode keeps text and surfaces readable', async ({ page }) => {
  await page.goto('/about')
  await page.getByRole('button', { name: '切换暗色模式' }).click()
  await expect(page.locator('html')).toHaveAttribute('data-theme', 'dark')
  await expect(page.locator('h1').first()).toBeVisible()
})
