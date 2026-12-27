import { afterEach, expect, it, vi } from 'vitest'
import { cleanup, fireEvent, render, screen } from '@testing-library/react'
import { App } from '../src/app/App'

afterEach(cleanup)

it('shows a working connection only after a successful API and database check', async () => {
  const request = vi.fn().mockResolvedValueOnce(Response.json({ status: 'UP', database: 'UP' }))
  vi.stubGlobal('fetch', request)
  render(<App />)
  await screen.findByRole('heading', { name: 'Hệ thống sẵn sàng' })
  expect(request.mock.calls[0]?.[0]).toBe('/api/v1/health')
})

it('distinguishes a failed database check and lets the user retry', async () => {
  const request = vi.fn()
    .mockResolvedValueOnce(Response.json({ status: 'DOWN', database: 'DOWN' }, { status: 503 }))
    .mockResolvedValueOnce(Response.json({ status: 'UP', database: 'UP' }))
  vi.stubGlobal('fetch', request)
  render(<App />)
  await screen.findByRole('heading', { name: 'Cần kiểm tra dữ liệu' })
  fireEvent.click(screen.getByRole('button', { name: 'Kiểm tra lại' }))
  await screen.findByRole('heading', { name: 'Hệ thống sẵn sàng' })
})

it.each([() => Promise.reject(new Error('network')), () => Response.json({})])(
  'handles network errors and malformed responses', async (reply) => {
    vi.stubGlobal('fetch', vi.fn().mockImplementation(reply))
    render(<App />)
    await screen.findByRole('heading', { name: 'Chưa kết nối được API' })
  },
)
