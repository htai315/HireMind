import { SystemStatus } from '../pages/public/SystemStatus'

export function App() {
  return (
    <>
      <header className="brand">
        <img src="/mark.svg" width="37" height="37" alt="" />
        HireMind
        <span className="milestone">M0</span>
      </header>
      <main><SystemStatus /></main>
    </>
  )
}
