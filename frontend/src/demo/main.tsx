import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import '@fontsource-variable/manrope'
import './demo.css'
import { Demo } from './Demo'

createRoot(document.getElementById('root')!).render(<StrictMode><Demo /></StrictMode>)
