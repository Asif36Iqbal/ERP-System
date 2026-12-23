import { useId, useState } from 'react'
import { useDebounced, useGet } from '../lib/hooks'

/** A combobox that searches on the server. onChange receives the whole record, or null when cleared. */
export function Lookup({ path, params, text, onChange, optionLabel = (o) => o.name, optionHint, ...inputProps }) {
  const [open, setOpen] = useState(false)
  const [typed, setTyped] = useState('')
  const [active, setActive] = useState(0)
  const listId = useId()
  const q = useDebounced(typed, 200)
  const query = useGet(path, { ...params, q, size: 20 }, { enabled: open, placeholderData: (previous) => previous })
  const found = query.data?.content ?? []

  const choose = (option) => {
    onChange(option)
    setOpen(false)
    setTyped('')
  }

  return (
    <div className="lookup">
      <input {...inputProps} role="combobox" aria-expanded={open} aria-controls={listId} aria-autocomplete="list" autoComplete="off"
        aria-activedescendant={open && found[active] ? `${listId}-${active}` : undefined}
        placeholder={text || 'Type to search'} value={open ? typed : (text ?? '')}
        onFocus={() => { setOpen(true); setTyped(''); setActive(0) }}
        onClick={() => setOpen(true)}
        onBlur={() => setOpen(false)}
        onChange={(e) => { setTyped(e.target.value); setActive(0); setOpen(true) }}
        onKeyDown={(e) => {
          if (!open) return
          if (e.key === 'ArrowDown') { e.preventDefault(); setActive(Math.min(active + 1, found.length - 1)) }
          if (e.key === 'ArrowUp') { e.preventDefault(); setActive(Math.max(active - 1, 0)) }
          if (e.key === 'Enter') { e.preventDefault(); if (found[active]) choose(found[active]) }
          if (e.key === 'Escape') { e.preventDefault(); e.stopPropagation(); setOpen(false) }
        }} />
      {open && (
        <ul id={listId} role="listbox" className="lookup-list">
          {found.map((o, i) => (
            <li key={o.id} id={`${listId}-${i}`} role="option" aria-selected={i === active}
              // mousedown comes before the blur that closes the list
              onMouseDown={(e) => { e.preventDefault(); choose(o) }} onMouseEnter={() => setActive(i)}>
              <span>{optionLabel(o)}</span>
              {optionHint && <small>{optionHint(o)}</small>}
            </li>
          ))}
          {!found.length && <li className="muted">{query.isFetching ? 'Searching…' : 'No matches'}</li>}
        </ul>
      )}
    </div>
  )
}
