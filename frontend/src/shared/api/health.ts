export type Connection = 'checking' | 'ready' | 'database-error' | 'offline'
export type Result = { state: Exclude<Connection, 'checking'>; checkedAt: Date }

export async function checkConnection(signal: AbortSignal): Promise<Result> {
  const response = await fetch('/api/v1/health', {
    cache: 'no-store',
    signal: AbortSignal.any([signal, AbortSignal.timeout(7000)]),
  })
  const data: unknown = await response.json()
  if (data && typeof data === 'object' && 'status' in data && 'database' in data) {
    if (response.ok && data.status === 'UP' && data.database === 'UP') {
      return { state: 'ready', checkedAt: new Date() }
    }
    if (response.status === 503 && data.status === 'DOWN' && data.database === 'DOWN') {
      return { state: 'database-error', checkedAt: new Date() }
    }
  }
  throw new Error('Unexpected health response')
}
