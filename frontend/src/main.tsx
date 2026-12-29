import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import '@fontsource-variable/manrope'
const root = createRoot(document.getElementById('root')!)
if (/^\/(jobs(\/manage)?|applications)\/?$/.test(location.pathname)) {
  void import('./jobs/JobsPage').then(({ JobsPage }) => {
    root.render(<StrictMode><JobsPage /></StrictMode>)
  })
} else if (location.pathname === '/account/' || location.pathname === '/account') {
  void import('./account/AccountPage').then(({ AccountPage }) => {
    root.render(<StrictMode><AccountPage /></StrictMode>)
  })
} else if (location.pathname === '/candidate/' || location.pathname === '/candidate') {
  void import('./candidate/CandidatePage').then(({ CandidatePage }) => {
    root.render(<StrictMode><CandidatePage /></StrictMode>)
  })
} else if (location.pathname === '/company/' || location.pathname === '/company') {
  void import('./company/CompanyPage').then(({ CompanyPage }) => {
    root.render(<StrictMode><CompanyPage /></StrictMode>)
  })
} else {
  void import('./app/App').then(({ App }) => root.render(<StrictMode><App /></StrictMode>))
}
