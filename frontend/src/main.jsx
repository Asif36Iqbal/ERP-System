import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { StrictMode, useCallback, useState } from 'react'
import { createRoot } from 'react-dom/client'
import { BrowserRouter } from 'react-router-dom'
import App from './App'
import { ToastContext } from './lib/hooks'
import './styles.css'

const client = new QueryClient({
  defaultOptions: {
    queries: { retry: (count, e) => count < 2 && (e.status === 0 || e.status >= 500), staleTime: 10_000 },
  },
})

let nextId = 0

function Toasts({ children }) {
  const [items, setItems] = useState([])
  const add = useCallback((text, tone = 'good') => {
    const id = ++nextId
    setItems((old) => [...old, { id, text, tone }])
    setTimeout(() => setItems((old) => old.filter((t) => t.id !== id)), tone === 'error' ? 8000 : 3500)
  }, [])
  return (
    <ToastContext value={add}>
      {children}
      <div className="toasts" aria-live="polite">
        {items.map((t) => <div key={t.id} className={`toast toast-${t.tone}`}>{t.text}</div>)}
      </div>
    </ToastContext>
  )
}

createRoot(document.getElementById('root')).render(
  <StrictMode>
    <QueryClientProvider client={client}>
      <Toasts>
        <BrowserRouter>
          <App />
        </BrowserRouter>
      </Toasts>
    </QueryClientProvider>
  </StrictMode>,
)
