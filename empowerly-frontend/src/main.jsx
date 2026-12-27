import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { BrowserRouter } from 'react-router-dom'
import { MotionConfig } from 'motion/react'
import '@fontsource-variable/anybody/wdth.css'
import '@fontsource-variable/instrument-sans/wght.css'
import './styles/base.css'
import './styles/site.css'
import { Providers } from './lib/providers'
import App from './App'

createRoot(document.getElementById('root')).render(
  <StrictMode>
    <BrowserRouter>
      <MotionConfig reducedMotion="user">
        <Providers><App /></Providers>
      </MotionConfig>
    </BrowserRouter>
  </StrictMode>,
)
