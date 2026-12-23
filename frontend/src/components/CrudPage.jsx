import { useState } from 'react'
import { api } from '../lib/api'
import { useAction, useGet } from '../lib/hooks'
import { useSession } from '../lib/session'
import { FormModal } from './Form'
import { DataTable, Table } from './Table'
import { Button, Card, ConfirmButton, Loaded, Page } from './ui'

function DeleteButton({ path, id, name }) {
  const remove = useAction(() => api.delete(`${path}/${id}`), { success: 'Deleted' })
  return (
    <ConfirmButton small variant="danger" action={remove} question={`Delete ${name}?`} detail="This cannot be undone." confirm="Delete">
      Delete
    </ConfirmButton>
  )
}

/**
 * List, create, edit and delete for simple records.
 * With paged={false} the endpoint returns a plain array.
 */
export function CrudPage({
  title, noun, path, columns, fields, defaults, filters, write, paged = true, search,
  canDelete = true, nameOf = (r) => r.name, toForm = (r) => r, actions, rowActions,
}) {
  const { can } = useSession()
  const [editing, setEditing] = useState(null)
  const editable = can(write)
  const list = useGet(path, undefined, { enabled: !paged })
  const all = editable && (canDelete || rowActions)
    ? [...columns, {
        label: '', align: 'right',
        render: (r) => (
          <div className="row-actions" onClick={(e) => e.stopPropagation()}>
            {rowActions?.(r)}
            {canDelete && <DeleteButton path={path} id={r.id} name={nameOf(r)} />}
          </div>
        ),
      }]
    : columns
  const onRow = editable ? (r) => setEditing(toForm(r)) : undefined

  return (
    <Page title={title} actions={<>{actions}{editable && <Button variant="primary" onClick={() => setEditing(defaults ?? {})}>New {noun}</Button>}</>}>
      {paged
        ? <DataTable path={path} columns={all} filters={filters} onRow={onRow} search={search} empty={`No ${title.toLowerCase()} yet`} />
        : <Card><Loaded query={list}>{(rows) => <Table columns={all} rows={rows} onRow={onRow} empty={`No ${title.toLowerCase()} yet`} />}</Loaded></Card>}
      {editing && (
        <FormModal title={editing.id ? `Edit ${nameOf(editing)}` : `New ${noun}`} fields={fields} initial={editing}
          onClose={() => setEditing(null)}
          submit={(v) => (editing.id ? api.put(`${path}/${editing.id}`, v) : api.post(path, v))} />
      )}
    </Page>
  )
}
