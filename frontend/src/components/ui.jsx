import { useEffect, useRef, useState } from 'react'
import { Link } from 'react-router-dom'
import { label } from '../lib/format'

export function Button({ variant = 'secondary', busy, children, ...props }) {
  return (
    <button type="button" {...props} className={`btn btn-${variant} ${props.className ?? ''}`} disabled={busy || props.disabled}>
      {children}
    </button>
  )
}

const TONES = {
  good: ['PAID', 'FULFILLED', 'COMPLETED', 'APPROVED', 'WON', 'ACTIVE', 'RECEIVED', 'SHIPPED'],
  info: ['CONFIRMED', 'OPEN', 'IN_PROGRESS', 'POSTED', 'PLANNED', 'SENT'],
  warn: ['PARTIALLY_FULFILLED', 'PARTIALLY_PAID', 'PENDING', 'PARTLY_SHIPPED', 'PARTLY_RECEIVED', 'LOW'],
  bad: ['OVERDUE', 'REJECTED', 'LOST'],
}

export function Badge({ code, text }) {
  const tone = Object.keys(TONES).find((t) => TONES[t].includes(code)) ?? 'plain'
  return <span className={`badge badge-${tone}`}>{text ?? label(code)}</span>
}

export function Page({ title, subtitle, back, actions, children }) {
  return (
    <div className="page">
      <header className="page-head">
        <div>
          {back && <Link className="back" to={back.to}>← {back.label}</Link>}
          <h1>{title}</h1>
          {subtitle && <div className="subtitle">{subtitle}</div>}
        </div>
        {actions && <div className="actions">{actions}</div>}
      </header>
      {children}
    </div>
  )
}

export const Card = ({ title, actions, children, className = '' }) => (
  <section className={`card ${className}`}>
    {(title || actions) && (
      <div className="card-head">
        <h2>{title}</h2>
        {actions}
      </div>
    )}
    {children}
  </section>
)

/** The native dialog element keeps focus inside and closes on Escape. */
export function Modal({ title, onClose, wide, children }) {
  const ref = useRef(null)
  useEffect(() => {
    const dialog = ref.current
    dialog.showModal()
    return () => dialog.close()
  }, [])
  return (
    <dialog ref={ref} className={wide ? 'modal modal-wide' : 'modal'} aria-label={title}
      onCancel={(e) => { e.preventDefault(); onClose() }}>
      <div className="modal-head">
        <h2>{title}</h2>
        <button type="button" className="icon-btn" aria-label="Close" onClick={onClose}>✕</button>
      </div>
      {children}
    </dialog>
  )
}

/** A button that asks before it acts. */
export function ConfirmButton({ children, question, detail, confirm = 'Yes', action, variant = 'secondary', small }) {
  const [open, setOpen] = useState(false)
  return (
    <>
      <Button variant={variant} className={small ? 'btn-small' : ''} busy={action.isPending}
        onClick={(e) => { e.stopPropagation(); setOpen(true) }}>
        {children}
      </Button>
      {open && (
        <Modal title={question} onClose={() => setOpen(false)}>
          {detail && <p>{detail}</p>}
          <div className="form-foot">
            <Button onClick={() => setOpen(false)}>Back</Button>
            <Button variant={variant === 'danger' ? 'danger' : 'primary'} busy={action.isPending}
              onClick={() => action.mutate(undefined, { onSettled: () => setOpen(false) })}>
              {confirm}
            </Button>
          </div>
        </Modal>
      )}
    </>
  )
}

export const Loading = () => <div className="empty" role="status">Loading…</div>

export const ErrorBox = ({ error }) => <div className="error-box" role="alert">{error.message}</div>

/** Shows loading and error states of a query, then its content. */
export function Loaded({ query, children }) {
  if (query.isPending) return <Loading />
  if (query.isError) return <ErrorBox error={query.error} />
  return children(query.data)
}

export const Facts = ({ items }) => (
  <dl className="facts">
    {items.filter(([, v]) => v !== null && v !== undefined && v !== '').map(([k, v]) => (
      <div key={k}>
        <dt>{k}</dt>
        <dd>{v}</dd>
      </div>
    ))}
  </dl>
)
