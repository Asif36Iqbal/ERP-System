import { useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router-dom'
import { Field, FormModal } from '../components/Form'
import { Lookup } from '../components/Lookup'
import { DataTable, Table } from '../components/Table'
import { Badge, Button, Card, ConfirmButton, ErrorBox, Facts, Loaded, Page } from '../components/ui'
import { api } from '../lib/api'
import { date, isoDate, label, options, qty, round2, useMoney } from '../lib/format'
import { useAction, useGet } from '../lib/hooks'
import { useSession } from '../lib/session'
import { LineTable, Totals } from './Orders'

const KINDS = {
  CUSTOMER: { base: '/invoices', title: 'Invoices', noun: 'invoice', partner: 'Customer', partnerPath: '/customers', order: '/sales-orders', orderPerm: 'SALES_READ', pay: 'Record payment', reference: 'Reference', accounts: ['INCOME'] },
  SUPPLIER: { base: '/bills', title: 'Bills', noun: 'bill', partner: 'Supplier', partnerPath: '/suppliers', order: '/purchase-orders', orderPerm: 'PURCHASE_READ', pay: 'Pay bill', reference: 'Supplier invoice number', accounts: ['EXPENSE', 'ASSET'] },
}
const METHODS = options('BANK_TRANSFER', 'CASH', 'CARD', 'CHEQUE')
const StatusBadge = ({ invoice: i }) => <Badge code={i.overdue ? 'OVERDUE' : i.status} />

export function InvoiceList({ kind }) {
  const k = KINDS[kind]
  const { can } = useSession()
  const money = useMoney()
  const navigate = useNavigate()
  return (
    <Page title={k.title} actions={can('FINANCE_WRITE') && <Button variant="primary" onClick={() => navigate(`${k.base}/new`)}>New {k.noun}</Button>}>
      <DataTable
        key={kind} path="/invoices" params={{ kind }} search={`Search number or ${k.partner.toLowerCase()}`} onRow={(r) => navigate(`${k.base}/${r.id}`)}
        empty={`No ${k.title.toLowerCase()} yet`}
        filters={[
          { name: 'status', label: 'Status', options: options('OPEN', 'PARTIALLY_PAID', 'PAID', 'VOID') },
          { name: 'overdue', label: 'Due', options: [{ value: 'true', label: 'Overdue only' }] },
        ]}
        columns={[
          { label: 'Number', render: (r) => <strong>{r.number}</strong> },
          { label: k.partner, render: (r) => r.partnerName },
          { label: 'Reference', render: (r) => r.externalReference },
          { label: 'Date', render: (r) => date(r.invoiceDate) },
          { label: 'Due', render: (r) => date(r.dueDate) },
          { label: 'Status', render: (r) => <StatusBadge invoice={r} /> },
          { label: 'Total', align: 'right', render: (r) => money(r.total) },
          { label: 'Open', align: 'right', render: (r) => money(r.balance) },
        ]} />
    </Page>
  )
}

export function InvoiceDetail() {
  const { id } = useParams()
  const query = useGet(`/invoices/${id}`)
  return <Loaded query={query}>{(invoice) => <Invoice invoice={invoice} />}</Loaded>
}

function Invoice({ invoice: i }) {
  const k = KINDS[i.kind]
  const { can, settings } = useSession()
  const money = useMoney()
  const [paying, setPaying] = useState(false)
  const voidIt = useAction(() => api.post(`/invoices/${i.id}/void`), { success: `${i.number} is void` })
  const writable = can('FINANCE_WRITE')

  return (
    <Page title={i.number} back={{ to: k.base, label: k.title }} subtitle={<StatusBadge invoice={i} />}
      actions={
        <>
          {writable && i.status !== 'VOID' && i.amountPaid === 0 && (
            <ConfirmButton action={voidIt} variant="danger" question={`Void ${i.number}?`} confirm={`Void ${k.noun}`}
              detail="The postings are reversed today. This cannot be undone.">Void</ConfirmButton>
          )}
          <Button onClick={() => window.print()}>Print</Button>
          {writable && i.balance > 0 && <Button variant="primary" onClick={() => setPaying(true)}>{k.pay}</Button>}
        </>
      }>
      <div className="print-only letterhead">
        <strong>{settings.companyName}</strong>
        <div>{settings.address}</div>
        <div>{[settings.email, settings.phone, settings.taxNumber && `Tax no. ${settings.taxNumber}`].filter(Boolean).join(' · ')}</div>
      </div>
      <Card>
        <Facts items={[
          [k.partner, <><div>{i.partnerName}</div><div className="muted pre">{i.partnerAddress}</div></>],
          ['Tax number', i.partnerTaxNumber],
          ['Date', date(i.invoiceDate)], ['Due', date(i.dueDate)], [k.reference, i.externalReference],
          ['Order', i.orderId && (can(k.orderPerm) ? <Link to={`${k.order}/${i.orderId}`}>{i.orderNumber}</Link> : i.orderNumber)],
          ['Notes', i.notes],
        ]} />
      </Card>
      <Card>
        <Table rows={i.lines} columns={[
          { label: 'Description', render: (l) => <strong>{l.description}</strong> },
          { label: 'Quantity', align: 'right', render: (l) => qty(l.quantity) },
          { label: 'Price', align: 'right', render: (l) => money(l.unitPrice) },
          { label: 'Discount', align: 'right', render: (l) => (l.discountPct > 0 ? `${qty(l.discountPct)}%` : '') },
          { label: 'Tax', align: 'right', render: (l) => `${qty(l.taxRate)}%` },
          { label: 'Net', align: 'right', render: (l) => money(l.net) },
        ]} />
        <Totals subtotal={i.subtotal} tax={i.tax} total={i.total}>
          <div><dt>Paid</dt><dd>{money(i.amountPaid)}</dd></div>
          <div><dt>Open</dt><dd>{money(i.balance)}</dd></div>
        </Totals>
      </Card>
      {i.payments.length > 0 && (
        <Card title="Payments" className="no-print">
          <PaymentTable rows={i.payments} writable={writable} />
        </Card>
      )}
      {paying && <PaymentDialog invoice={i} title={k.pay} onClose={() => setPaying(false)} />}
    </Page>
  )
}

function PaymentDialog({ invoice, title, onClose }) {
  const accounts = useGet('/finance/accounts')
  return (
    <Loaded query={accounts}>
      {(all) => {
        const cash = all.filter((a) => a.cash && a.active)
        return (
          <FormModal title={title} onClose={onClose} success="Payment recorded"
            initial={{ paymentDate: isoDate(), amount: invoice.balance, method: 'BANK_TRANSFER', accountId: cash.at(-1)?.id }}
            submit={(v) => api.post('/payments', { ...v, invoiceId: invoice.id })}
            fields={[
              { name: 'amount', label: 'Amount', type: 'number', step: 0.01, max: invoice.balance, required: true },
              { name: 'paymentDate', label: 'Date', type: 'date', required: true },
              { name: 'accountId', label: 'Account', type: 'select', required: true, options: cash.map((a) => ({ value: a.id, label: a.name })) },
              { name: 'method', label: 'Method', type: 'select', required: true, options: METHODS },
              { name: 'reference', label: 'Reference', full: true, maxLength: 120 },
            ]} />
        )
      }}
    </Loaded>
  )
}

function VoidPayment({ payment: p }) {
  const action = useAction(() => api.post(`/payments/${p.id}/void`), { success: `${p.number} is void` })
  return (
    <ConfirmButton small action={action} variant="danger" question={`Void ${p.number}?`} confirm="Void payment"
      detail="The posting is reversed and the invoice is open again.">Void</ConfirmButton>
  )
}

const paymentColumns = (money, writable) => [
  { label: 'Number', render: (p) => <strong>{p.number}</strong> },
  { label: 'Date', render: (p) => date(p.paymentDate) },
  { label: 'Method', render: (p) => label(p.method) },
  { label: 'Account', render: (p) => p.accountName },
  { label: 'Reference', render: (p) => p.reference },
  { label: 'Amount', align: 'right', render: (p) => money(p.amount) },
  { label: '', align: 'right', render: (p) => (p.voided ? <Badge code="VOID" /> : writable && <VoidPayment payment={p} />) },
]

function PaymentTable({ rows, writable }) {
  return <Table rows={rows} columns={paymentColumns(useMoney(), writable)} />
}

export function Payments() {
  const { can } = useSession()
  const money = useMoney()
  const [number, day, ...rest] = paymentColumns(money, can('FINANCE_WRITE'))
  return (
    <Page title="Payments">
      <DataTable path="/payments" search="Search number, invoice or name"
        filters={[{ name: 'kind', label: 'Direction', options: [{ value: 'CUSTOMER', label: 'Received' }, { value: 'SUPPLIER', label: 'Made' }] }]}
        columns={[
          number, day,
          { label: 'For', render: (p) => <Link to={`${KINDS[p.kind].base}/${p.invoiceId}`}>{p.invoiceNumber}</Link> },
          { label: 'Partner', render: (p) => p.partnerName },
          ...rest,
        ]} />
    </Page>
  )
}

let lineKey = 0
const emptyLine = () => ({ key: ++lineKey, accountId: '', description: '', quantity: '1', unitPrice: '', taxRate: '0' })
const lineNet = (l) => round2(Number(l.quantity || 0) * Number(l.unitPrice || 0))

/** An invoice or bill without an order. */
export function InvoiceEditor({ kind }) {
  const k = KINDS[kind]
  const navigate = useNavigate()
  const accounts = useGet('/finance/accounts')
  const choices = (accounts.data ?? []).filter((a) => k.accounts.includes(a.type) && a.active && !a.control && !a.cash)
  const [head, setHead] = useState({ partnerId: null, partnerText: '', invoiceDate: isoDate(), dueDate: '', externalReference: '', notes: '' })
  const [lines, setLines] = useState(() => [emptyLine()])
  const set = (name) => (e) => setHead({ ...head, [name]: e.target.value })
  const setLine = (key, change) => setLines((old) => old.map((l) => (l.key === key ? { ...l, ...change } : l)))
  const save = useAction(
    () => api.post('/invoices', {
      kind, partnerId: head.partnerId, invoiceDate: head.invoiceDate, dueDate: head.dueDate || null,
      externalReference: head.externalReference || null, notes: head.notes || null, lines: lines.map(({ key: _, ...l }) => l),
    }),
    { success: 'Saved', silent: true, onSuccess: (i) => navigate(`${k.base}/${i.id}`, { replace: true }) },
  )
  const subtotal = lines.reduce((sum, l) => sum + lineNet(l), 0)
  const tax = lines.reduce((sum, l) => sum + round2((lineNet(l) * Number(l.taxRate || 0)) / 100), 0)

  return (
    <Page title={`New ${k.noun}`} back={{ to: k.base, label: k.title }}
      subtitle={`For ${kind === 'CUSTOMER' ? 'income' : 'costs'} without an order. Goods are invoiced from their order.`}>
      <form onSubmit={(e) => { e.preventDefault(); save.mutate() }}>
        {save.isError && <ErrorBox error={save.error} />}
        <Card>
          <div className="form-grid">
            <Field label={k.partner} required>
              {(c) => <Lookup {...c} path={k.partnerPath} params={{ active: true }} text={head.partnerText} optionHint={(p) => p.code}
                onChange={(p) => setHead({ ...head, partnerId: p.id, partnerText: p.name })} />}
            </Field>
            <Field label={k.reference}>{(c) => <input {...c} maxLength={60} value={head.externalReference} onChange={set('externalReference')} />}</Field>
            <Field label="Date" required>{(c) => <input {...c} type="date" value={head.invoiceDate} onChange={set('invoiceDate')} />}</Field>
            <Field label="Due date" hint={`Empty uses the payment terms of the ${k.partner.toLowerCase()}`}>
              {(c) => <input {...c} type="date" min={head.invoiceDate} value={head.dueDate} onChange={set('dueDate')} />}
            </Field>
            <Field label="Notes" full>{(c) => <textarea {...c} rows={2} maxLength={1000} value={head.notes} onChange={set('notes')} />}</Field>
          </div>
        </Card>
        <Card title="Lines" actions={<Button className="btn-small" onClick={() => setLines([...lines, emptyLine()])}>Add line</Button>}>
          <LineTable lines={lines} setLines={setLines} net={lineNet} columns={[
            {
              label: 'Description', wide: true, render: (l, n) => (
                <input required maxLength={255} aria-label={`Description on line ${n}`} value={l.description} onChange={(e) => setLine(l.key, { description: e.target.value })} />
              ),
            },
            {
              label: 'Account', render: (l, n) => (
                <select required aria-label={`Account on line ${n}`} value={l.accountId} onChange={(e) => setLine(l.key, { accountId: e.target.value })}>
                  <option value="">Choose…</option>
                  {choices.map((a) => <option key={a.id} value={a.id}>{a.code} {a.name}</option>)}
                </select>
              ),
            },
            ...[['quantity', 'Quantity', 0.001], ['unitPrice', 'Price', 0.0001], ['taxRate', 'Tax %', 0.01]].map(([name, text, step]) => ({
              label: text, align: 'right', render: (l, n) => (
                <input type="number" className="num" required step={step} min={name === 'quantity' ? step : 0} max={name === 'taxRate' ? 100 : undefined}
                  aria-label={`${text} on line ${n}`} value={l[name]} onChange={(e) => setLine(l.key, { [name]: e.target.value })} />
              ),
            })),
          ]} />
          <Totals subtotal={subtotal} tax={tax} total={subtotal + tax} />
        </Card>
        <div className="form-foot">
          <Button onClick={() => navigate(-1)}>Cancel</Button>
          <Button type="submit" variant="primary" busy={save.isPending} disabled={!head.partnerId}>Save and post</Button>
        </div>
      </form>
    </Page>
  )
}
