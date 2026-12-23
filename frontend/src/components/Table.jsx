import { useState } from 'react'
import { useDebounced, useGet } from '../lib/hooks'
import { ErrorBox, Loading } from './ui'

/** columns: { label, render(row), align: 'right' } */
export function Table({ columns, rows, onRow, empty = 'Nothing here yet', foot, rowKey = (r, i) => r.id ?? i }) {
  if (!rows.length) return <div className="empty">{empty}</div>
  return (
    <div className="table-wrap">
      <table>
        <thead>
          <tr>{columns.map((c, i) => <th key={i} className={c.align}>{c.label}</th>)}</tr>
        </thead>
        <tbody>
          {rows.map((row, i) => (
            <tr key={rowKey(row, i)} className={onRow ? 'clickable' : ''} tabIndex={onRow ? 0 : undefined}
              onClick={onRow && (() => onRow(row))}
              onKeyDown={onRow && ((e) => { if (e.key === 'Enter' && e.target === e.currentTarget) onRow(row) })}>
              {columns.map((c, j) => <td key={j} className={c.align}>{c.render(row)}</td>)}
            </tr>
          ))}
        </tbody>
        {foot && <tfoot>{foot}</tfoot>}
      </table>
    </div>
  )
}

/**
 * A searchable list that the server pages.
 * filters: { name, label, options: [{ value, label }] }
 */
export function DataTable({ path, params, columns, filters = [], onRow, search = 'Search', empty }) {
  const [text, setText] = useState('')
  const [values, setValues] = useState({})
  const [page, setPage] = useState(0)
  const q = useDebounced(text)
  const query = useGet(path, { ...params, ...values, q, page, size: 20 }, { placeholderData: (previous) => previous })
  const data = query.data
  const pages = data ? Math.max(1, Math.ceil(data.total / data.size)) : 1

  return (
    <section className="card">
      <div className="toolbar">
        {search && (
          <input type="search" placeholder={search} aria-label={search} value={text}
            onChange={(e) => { setText(e.target.value); setPage(0) }} />
        )}
        {filters.map((f) => (
          <select key={f.name} aria-label={f.label} value={values[f.name] ?? ''}
            onChange={(e) => { setValues({ ...values, [f.name]: e.target.value }); setPage(0) }}>
            <option value="">{f.label}: all</option>
            {f.options.map((o) => <option key={o.value} value={o.value}>{o.label}</option>)}
          </select>
        ))}
      </div>
      {query.isError ? <ErrorBox error={query.error} /> : !data ? <Loading /> : (
        <>
          <Table columns={columns} rows={data.content} onRow={onRow}
            empty={q || Object.values(values).some(Boolean) ? 'No matches' : empty} />
          {data.total > data.size && (
            <div className="pager">
              <span>{data.page * data.size + 1}–{Math.min(data.total, (data.page + 1) * data.size)} of {data.total}</span>
              <button type="button" className="btn btn-secondary btn-small" disabled={page === 0} onClick={() => setPage(page - 1)}>Previous</button>
              <button type="button" className="btn btn-secondary btn-small" disabled={page + 1 >= pages} onClick={() => setPage(page + 1)}>Next</button>
            </div>
          )}
        </>
      )}
    </section>
  )
}
