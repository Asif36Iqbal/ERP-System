import { useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { CrudPage } from '../components/CrudPage'
import { Field } from '../components/Form'
import { DataTable, Table } from '../components/Table'
import { Badge, Button, Card, ConfirmButton, ErrorBox, Facts, Modal, Page } from '../components/ui'
import { api } from '../lib/api'
import { date, isoDate, label, options, round2, useMoney } from '../lib/format'
import { useAction, useGet } from '../lib/hooks'
import { useSession } from '../lib/session'
import { LineTable } from './Orders'

export const Accounts = () => (
  <CrudPage title="Chart of accounts" noun="account" path="/finance/accounts" write="FINANCE_WRITE" paged={false} canDelete={false}
    defaults={{ type: 'EXPENSE', active: true }}
    fields={[
      { name: 'code', label: 'Code', required: true, maxLength: 20 },
      { name: 'name', label: 'Name', required: true, maxLength: 120 },
      { name: 'type', label: 'Type', type: 'select', required: true, options: options('ASSET', 'LIABILITY', 'EQUITY', 'INCOME', 'EXPENSE') },
      { name: 'cash', label: 'Cash or bank account for payments', type: 'checkbox', when: (v) => v.type === 'ASSET' && !v.control },
      { name: 'active', label: 'Active', type: 'checkbox' },
    ]}
    columns={[
      { label: 'Code', render: (a) => a.code },
      { label: 'Name', render: (a) => <strong>{a.name}</strong> },
      { label: 'Type', render: (a) => label(a.type) },
      {
        label: 'Use', render: (a) => (a.control ? 'Posted by documents only' : a.cash ? 'Cash and bank' : a.system ? 'Automatic postings' : ''),
      },
      { label: '', render: (a) => !a.active && <Badge code="INACTIVE" /> },
    ]} />
)

export function Journals() {
  const { can } = useSession()
  const money = useMoney()
  const navigate = useNavigate()
  const [open, setOpen] = useState(null)
  return (
    <Page title="Journal" actions={can('FINANCE_WRITE') && <Button variant="primary" onClick={() => navigate('/journals/new')}>New entry</Button>}>
      <DataTable path="/finance/journals" search="Search number, text or document" onRow={setOpen}
        filters={[{ name: 'source', label: 'Source', options: options('MANUAL', 'INVOICE', 'PAYMENT', 'DELIVERY', 'ADJUSTMENT', 'WORK_ORDER', 'PAYROLL') }]}
        columns={[
          { label: 'Number', render: (e) => <strong>{e.number}</strong> },
          { label: 'Date', render: (e) => date(e.entryDate) },
          { label: 'Description', render: (e) => e.description },
          { label: 'Source', render: (e) => e.sourceNumber ?? 'Manual' },
          { label: 'Amount', align: 'right', render: (e) => money(e.total) },
          { label: '', render: (e) => e.reversed && <Badge code="REVERSED" /> },
        ]} />
      {open && <Entry entry={open} onClose={() => setOpen(null)} writable={can('FINANCE_WRITE')} />}
    </Page>
  )
}

function Entry({ entry: e, onClose, writable }) {
  const money = useMoney()
  const reverse = useAction(() => api.post(`/finance/journals/${e.id}/reverse`), { success: `${e.number} reversed`, onSuccess: onClose })
  return (
    <Modal wide title={e.number} onClose={onClose}>
      <Facts items={[['Date', date(e.entryDate)], ['Description', e.description], ['Document', e.sourceNumber], ['Posted by', e.createdBy], ['Reversal of', e.reversalOf]]} />
      <Table rows={e.lines} rowKey={(_, i) => i} columns={[
        { label: 'Account', render: (l) => `${l.accountCode} ${l.accountName}` },
        { label: 'Debit', align: 'right', render: (l) => l.debit > 0 && money(l.debit) },
        { label: 'Credit', align: 'right', render: (l) => l.credit > 0 && money(l.credit) },
      ]} />
      <div className="form-foot">
        {writable && e.sourceType === 'MANUAL' && !e.reversed && !e.reversalOf && (
          <ConfirmButton action={reverse} variant="danger" question={`Reverse ${e.number}?`} detail="An opposite entry is posted today." confirm="Reverse entry">Reverse</ConfirmButton>
        )}
        <Button onClick={onClose}>Close</Button>
      </div>
    </Modal>
  )
}

let lineKey = 0
const emptyLine = () => ({ key: ++lineKey, accountId: '', debit: '', credit: '' })

export function JournalEditor() {
  const navigate = useNavigate()
  const money = useMoney()
  const accounts = useGet('/finance/accounts')
  const [day, setDay] = useState(isoDate())
  const [description, setDescription] = useState('')
  const [lines, setLines] = useState(() => [emptyLine(), emptyLine()])
  const setLine = (key, change) => setLines((old) => old.map((l) => (l.key === key ? { ...l, ...change } : l)))
  const save = useAction(
    () => api.post('/finance/journals', {
      entryDate: day, description, lines: lines.map((l) => ({ accountId: l.accountId, debit: l.debit || null, credit: l.credit || null })),
    }),
    { success: 'Entry posted', silent: true, onSuccess: () => navigate('/journals', { replace: true }) },
  )
  const total = (side) => round2(lines.reduce((sum, l) => sum + Number(l[side] || 0), 0))
  const difference = round2(total('debit') - total('credit'))
  const amount = (side, other) => ({
    label: label(side), align: 'right', render: (l, n) => (
      <input type="number" className="num" step="0.01" min="0" aria-label={`${label(side)} on line ${n}`} value={l[side]}
        onChange={(e) => setLine(l.key, { [side]: e.target.value, [other]: '' })} />
    ),
  })
  return (
    <Page title="New journal entry" back={{ to: '/journals', label: 'Journal' }}>
      <form onSubmit={(e) => { e.preventDefault(); save.mutate() }}>
        {(save.isError || accounts.isError) && <ErrorBox error={save.error ?? accounts.error} />}
        <Card>
          <div className="form-grid">
            <Field label="Date" required>{(c) => <input {...c} type="date" value={day} onChange={(e) => setDay(e.target.value)} />}</Field>
            <Field label="Description" required>{(c) => <input {...c} maxLength={255} value={description} onChange={(e) => setDescription(e.target.value)} />}</Field>
          </div>
        </Card>
        <Card title="Lines" actions={<Button className="btn-small" onClick={() => setLines([...lines, emptyLine()])}>Add line</Button>}>
          <LineTable lines={lines} setLines={setLines} columns={[
            {
              label: 'Account', wide: true, render: (l, n) => (
                <select required aria-label={`Account on line ${n}`} value={l.accountId} onChange={(e) => setLine(l.key, { accountId: e.target.value })}>
                  <option value="">Choose…</option>
                  {(accounts.data ?? []).filter((a) => a.active && !a.control).map((a) => <option key={a.id} value={a.id}>{a.code} {a.name}</option>)}
                </select>
              ),
            },
            amount('debit', 'credit'), amount('credit', 'debit'),
          ]} />
          <dl className="totals">
            <div><dt>Debit</dt><dd>{money(total('debit'))}</dd></div>
            <div><dt>Credit</dt><dd>{money(total('credit'))}</dd></div>
            <div className="grand"><dt>Difference</dt><dd>{money(difference)}</dd></div>
          </dl>
        </Card>
        <div className="form-foot">
          <Button onClick={() => navigate(-1)}>Cancel</Button>
          <Button type="submit" variant="primary" busy={save.isPending} disabled={difference !== 0 || total('debit') === 0}>Post entry</Button>
        </div>
      </form>
    </Page>
  )
}
