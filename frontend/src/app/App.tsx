import { SystemStatus } from '../pages/public/SystemStatus'
import '../styles/base.css'

export function App() {
  return (
    <>
      <header className="brand">
        <img src="/mark.svg" width="37" height="37" alt="" />
        HireMind
        {import.meta.env.VITE_M0_DEMO !== 'off' && (
          <a href="/demo/" className="demo-link">Mở bản mẫu ↗</a>
        )}
        <a href="/jobs/" className="jobs-link">Tìm việc</a>
        <a href="/account/" className="milestone">Tài khoản</a>
      </header>
      <main><SystemStatus /></main>
    </>
  )
}
