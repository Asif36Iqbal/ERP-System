import { useState } from 'react'
import { Field, FormModal, RecordForm } from '../components/Form'
import { DataTable, Table } from '../components/Table'
import { Badge, Button, Card, ConfirmButton, Loaded, Page } from '../components/ui'
import { api } from '../lib/api'
import { dateTime, label } from '../lib/format'
import { useAction, useGet } from '../lib/hooks'
import { useSession } from '../lib/session'

export function Users() {
  const roles = useGet('/roles')
  const [editing, setEditing] = useState(null)
  return (
    <Page title="Users" actions={<Button variant="primary" onClick={() => setEditing({ enabled: true, roleIds: [] })}>New user</Button>}>
      <DataTable path="/users" search="Search name" onRow={(u) => setEditing({ ...u, roleIds: u.roles.map((r) => r.id) })}
        columns={[
          { label: 'User name', render: (u) => <strong>{u.username}</strong> },
          { label: 'Name', render: (u) => u.fullName },
          { label: 'Email', render: (u) => u.email },
          { label: 'Roles', render: (u) => u.roles.map((r) => r.name).join(', ') },
          { label: '', render: (u) => !u.enabled && <Badge code="DISABLED" /> },
        ]} />
      {editing && (
        <FormModal title={editing.id ? `Edit ${editing.username}` : 'New user'} initial={editing} onClose={() => setEditing(null)}
          submit={(v) => {
            const body = { ...v, roleIds: editing.roleIds }
            return editing.id ? api.put(`/users/${editing.id}`, body) : api.post('/users', body)
          }}
          fields={[
            { name: 'username', label: 'User name', required: true, maxLength: 60 },
            { name: 'fullName', label: 'Full name', required: true, maxLength: 120 },
            { name: 'email', label: 'Email', type: 'email', maxLength: 160 },
            {
              name: 'password', label: editing.id ? 'New password' : 'Password', type: 'password', required: !editing.id, maxLength: 72, autoComplete: 'new-password',
              hint: editing.id ? 'Empty keeps the current password' : 'At least 8 characters',
            },
            { name: 'enabled', label: 'Can sign in', type: 'checkbox' },
          ]}
          extra={() => (
            <fieldset>
              <legend>Roles</legend>
              <Checks items={(roles.data ?? []).map((r) => [r.id, r.name, r.description])} selected={editing.roleIds}
                onChange={(roleIds) => setEditing({ ...editing, roleIds })} />
            </fieldset>
          )} />
      )}
    </Page>
  )
}

const Checks = ({ items, selected, onChange }) => (
  <div className="checks">
    {items.map(([value, text, hint]) => (
      <label key={value} className="check" title={hint ?? undefined}>
        <input type="checkbox" checked={selected.includes(value)}
          onChange={(e) => onChange(e.target.checked ? [...selected, value] : selected.filter((x) => x !== value))} />
        {text}
      </label>
    ))}
  </div>
)

function DeleteRole({ role }) {
  const remove = useAction(() => api.delete(`/roles/${role.id}`), { success: 'Deleted' })
  return (
    <div className="row-actions" onClick={(e) => e.stopPropagation()}>
      <ConfirmButton small variant="danger" action={remove} question={`Delete the role ${role.name}?`} confirm="Delete">Delete</ConfirmButton>
    </div>
  )
}

export function Roles() {
  const roles = useGet('/roles')
  const permissions = useGet('/roles/permissions')
  const [editing, setEditing] = useState(null)
  return (
    <Page title="Roles" actions={<Button variant="primary" onClick={() => setEditing({ permissions: [] })}>New role</Button>}>
      <Card>
        <Loaded query={roles}>
          {(rows) => (
            <Table rows={rows} onRow={setEditing} columns={[
              { label: 'Name', render: (r) => <strong>{r.name}</strong> },
              { label: 'Description', render: (r) => r.description },
              { label: 'Permissions', align: 'right', render: (r) => r.permissions.length },
              { label: '', align: 'right', render: (r) => <DeleteRole role={r} /> },
            ]} />
          )}
        </Loaded>
      </Card>
      {editing && (
        <FormModal title={editing.id ? `Edit ${editing.name}` : 'New role'} initial={editing} onClose={() => setEditing(null)}
          submit={(v) => {
            const body = { ...v, permissions: editing.permissions }
            return editing.id ? api.put(`/roles/${editing.id}`, body) : api.post('/roles', body)
          }}
          fields={[
            { name: 'name', label: 'Name', required: true, maxLength: 60 },
            { name: 'description', label: 'Description', maxLength: 255 },
          ]}
          extra={() => (
            <fieldset>
              <legend>Permissions</legend>
              <Checks items={(permissions.data ?? []).map((p) => [p, label(p)])} selected={editing.permissions}
                onChange={(next) => setEditing({ ...editing, permissions: next })} />
            </fieldset>
          )} />
      )}
    </Page>
  )
}

export const Audit = () => (
  <Page title="Audit log">
    <DataTable path="/audit" search="Search user, action or record" columns={[
      { label: 'When', render: (a) => dateTime(a.occurredAt) },
      { label: 'User', render: (a) => <strong>{a.username}</strong> },
      { label: 'Action', render: (a) => label(a.action) },
      { label: 'Record', render: (a) => `${a.entity} ${a.reference ?? ''}` },
      { label: 'Details', render: (a) => a.details },
    ]} />
  </Page>
)

export function Settings() {
  const { settings } = useSession()
  return (
    <Page title="Company settings">
      <Card>
        <RecordForm initial={settings} submit={(v) => api.put('/settings', v)}
          fields={[
            { name: 'companyName', label: 'Company name', required: true, maxLength: 160 },
            { name: 'taxNumber', label: 'Tax number', maxLength: 60 },
            { name: 'email', label: 'Email', type: 'email', maxLength: 160 },
            { name: 'phone', label: 'Phone', maxLength: 60 },
            { name: 'currency', label: 'Currency code', required: true, maxLength: 3, hint: 'Changes how amounts are shown; nothing is converted' },
            { name: 'booksClosedThrough', label: 'Books closed through', type: 'date', hint: 'Nothing can be posted on or before this day' },
            { name: 'address', label: 'Address', type: 'textarea', full: true, maxLength: 500 },
          ]} />
      </Card>
    </Page>
  )
}

export function Account() {
  const { user, signOut } = useSession()
  const [values, setValues] = useState({ currentPassword: '', newPassword: '', repeat: '' })
  const save = useAction(
    () => api.post('/auth/password', { currentPassword: values.currentPassword, newPassword: values.newPassword }),
    { success: 'Password changed. Sign in again.', onSuccess: signOut },
  )
  const differs = values.repeat !== '' && values.repeat !== values.newPassword
  const input = (name, autoComplete) => (c) => (
    <input {...c} type="password" autoComplete={autoComplete} minLength={name === 'newPassword' ? 8 : undefined} maxLength={72}
      value={values[name]} onChange={(e) => setValues({ ...values, [name]: e.target.value })} />
  )
  return (
    <Page title="My account" subtitle={`${user.fullName} (${user.username})`}>
      <Card title="Change password" className="narrow">
        <form onSubmit={(e) => { e.preventDefault(); if (!differs) save.mutate() }}>
          <Field label="Current password" required>{input('currentPassword', 'current-password')}</Field>
          <Field label="New password" required hint="At least 8 characters">{input('newPassword', 'new-password')}</Field>
          <Field label="Repeat new password" required error={differs ? 'The passwords are not the same' : undefined}>{input('repeat', 'new-password')}</Field>
          <div className="form-foot"><Button type="submit" variant="primary" busy={save.isPending}>Change password</Button></div>
        </form>
      </Card>
    </Page>
  )
}
