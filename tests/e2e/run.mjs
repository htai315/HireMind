import { createRequire } from 'node:module'
import { spawnSync } from 'node:child_process'
import { setTimeout as delay } from 'node:timers/promises'

const cli = createRequire(import.meta.url).resolve('@playwright/test/cli')
const args = process.argv.slice(2)
function run(extra = []) {
  const result = spawnSync(process.execPath, [cli, 'test', ...extra, ...args], { stdio: 'inherit' })
  if (result.error) throw result.error
  return result.status ?? 1
}

// The two full projects share the gateway IP and together exceed the API's
// 120 writes per UTC minute. Keep individual specs and explicit CLI selections fast.
if (args.some(arg => /\.spec\.|^--(project|list|ui|help|debug|shard|grep)|^-g$/.test(arg))) {
  process.exitCode = run()
} else {
  const desktop = run(['--project=desktop'])
  const waitMs = 60000 - Date.now() % 60000 + 500
  console.log('Chờ ' + Math.ceil(waitMs / 1000) + ' giây để chạy lượt điện thoại ở phút tiếp theo.')
  await delay(waitMs)
  const mobile = run(['--project=mobile'])
  process.exitCode = desktop || mobile
}
