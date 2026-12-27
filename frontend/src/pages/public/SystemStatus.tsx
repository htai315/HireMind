import { useEffect, useState } from 'react'
import { checkConnection, type Result } from '../../shared/api/health'
import illustration from '../../assets/connection.svg'

const messages = {
  checking: ['Đang kiểm tra kết nối', 'Đang chờ phản hồi từ API và cơ sở dữ liệu.'],
  ready: ['Hệ thống sẵn sàng', 'Giao diện đã kết nối với Spring Boot. PostgreSQL đã bật tiện ích tìm kiếm vector.'],
  'database-error': ['Cần kiểm tra dữ liệu', 'API đang hoạt động. Hãy kiểm tra kết nối PostgreSQL và tiện ích pgvector.'],
  offline: ['Chưa kết nối được API', 'Hãy kiểm tra tiến trình Spring Boot và cấu hình chuyển tiếp của máy chủ web.'],
} as const

function Indicator({ name, status }: { name: string; status: 'up' | 'down' | 'waiting' | 'unknown' }) {
  const labels = { up: 'Đã kết nối', down: 'Lỗi kết nối', waiting: 'Đang kiểm tra', unknown: 'Chưa xác định' }
  return (
    <li>
      <strong>{name}</strong>
      <span className={'state ' + status}><i />{labels[status]}</span>
    </li>
  )
}

export function SystemStatus() {
  const [result, setResult] = useState<Result | null>(null)
  const [attempt, setAttempt] = useState(0)
  useEffect(() => {
    const controller = new AbortController()
    checkConnection(controller.signal).then(
      value => { if (!controller.signal.aborted) setResult(value) },
      () => { if (!controller.signal.aborted) setResult({ state: 'offline', checkedAt: new Date() }) },
    )
    return () => controller.abort()
  }, [attempt])

  const state = result?.state ?? 'checking'
  const [title, detail] = messages[state]
  const api = { ready: 'up', offline: 'down', 'database-error': 'up', checking: 'waiting' } as const
  const db = { ready: 'up', offline: 'unknown', 'database-error': 'down', checking: 'waiting' } as const

  function retry() {
    setResult(null)
    setAttempt(n => n + 1)
  }

  return (
    <section aria-label="Trạng thái kết nối">
      <div className="summary">
        <div>
          <p className="eyebrow">Kiểm tra kết nối</p>
          <div aria-live="polite">
            <h1>{title}</h1>
            <p className="detail">{detail}</p>
          </div>
          <div className="actions">
            <button disabled={!result} onClick={retry}>
              <svg viewBox="0 0 24 24" aria-hidden="true">
                <path d="M20 11a8 8 0 1 0-2 6M20 4v7h-7" />
              </svg>
              Kiểm tra lại
            </button>
            <a href="/api/v1/health" target="_blank" rel="noreferrer">
              Xem JSON <span aria-hidden="true">↗</span>
            </a>
          </div>
        </div>
        <img className="illustration" src={illustration} alt="" />
      </div>
      <ul className="services">
        <Indicator name="Web · React" status="up" />
        <Indicator name="API · Spring Boot" status={api[state]} />
        <Indicator name="PostgreSQL · pgvector" status={db[state]} />
      </ul>
      <footer>
        <code>GET /api/v1/health</code>
        <span>{result ? 'Lần kiểm tra gần nhất ' + result.checkedAt.toLocaleTimeString('vi-VN') : 'Đang kết nối…'}</span>
      </footer>
    </section>
  )
}
