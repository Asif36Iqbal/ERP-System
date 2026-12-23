import { useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router-dom'
import { Field } from '../components/Form'
import { Lookup } from '../components/Lookup'
import { DataTable, Table } from '../components/Table'
import { Badge, Button, Card, ConfirmButton, ErrorBox, Facts, Loaded, Loading, Modal, Page } from '../components/ui'
import { api } from '../lib/api'
import { date, isoDate, qty, round2, useMoney } from '../lib/format'
import { useAction, useGet } from '../lib/hooks'
import { useSession } from '../lib/session'
import { productLookup } from './Inventory'

const KINDS = {
  sales: {
    path: '/sales-orders', title: 'Sales orders', noun: 'sales order', partner: 'Customer', partnerPath: '/customers',
    write: 'SALES_WRITE', confirmPerm: 'SALES_WRITE', confirm: 'Confirm order', confirmHint: 'The goods are then committed to this customer.',
    fulfil: 'ship', fulfilLabel: 'Ship goods', done: 'Shipped', deliveries: 'Shipments',
    invoice: 'Create invoice', invoices: 'Invoices', invoicePath: '/invoices', price: 'salePrice',
    status: { PARTIALLY_FULFILLED: 'Partly shipped', FULFILLED: 'Shipped' },
  },
  purchase: {
    path: '/purchase-orders', title: 'Purchase orders', noun: 'purchase order', partner: 'Supplier', partnerPath: '/suppliers',
    write: 'PURCHASE_WRITE', confirmPerm: 'PURCHASE_APPROVE', confirm: 'Approve order', confirmHint: 'The order can then be sent to the supplier.',
    fulfil: 'receive', fulfilLabel: 'Receive goods', done: 'Received', deliveries: 'Receipts',
    invoice: 'Enter bill', invoices: 'Bills', invoicePath: '/bills', price: 'purchasePrice',
    status: { CONFIRMED: 'Approved', PARTIALLY_FULFILLED: 'Partly received', FULFILLED: 'Received' },
  },
}
const STATUSES = ['DRAFT', 'CONFIRMED', 'PARTIALLY_FULFILLED', 'FULFILLED', 'CLOSED', 'CANCELLED']
const StatusBadge = ({ kind, code }) => <Badge code={code} text={KINDS[kind].status[code]} />

export function OrderList({ kind }) {
  const k = KINDS[kind]
  const { can } = useSession()
  const money = useMoney()
  const navigate = useNavigate()
  const names = { DRAFT: 'Draft', CONFIRMED: 'Confirmed', CLOSED: 'Closed', CANCELLED: 'Cancelled', ...k.status }
  return (
    <Page title={k.title} actions={can(k.write) && <Button variant="primary" onClick={() => navigate(`${k.path}/new`)}>New {k.noun}</Button>}>
      <DataTable
        key={kind} path={k.path} search={`Search number or ${k.partner.toLowerCase()}`} onRow={(r) => navigate(`${k.path}/${r.id}`)}
        empty={`No ${k.title.toLowerCase()} yet`}
        filters={[{ name: 'status', label: 'Status', options: STATUSES.map((s) => ({ value: s, label: names[s] })) }]}
        columns={[
          { label: 'Number', render: (r) => <strong>{r.number}</strong> },
          { label: k.partner, render: (r) => r.partnerName },
          { label: 'Date', render: (r) => date(r.orderDate) },
          { label: 'Expected', render: (r) => date(r.expectedDate) },
          { label: 'Status', render: (r) => <StatusBadge kind={kind} code={r.status} /> },
          { label: 'Total', align: 'right', render: (r) => money(r.total) },
        ]} />
    </Page>
  )
}

export function OrderDetail({ kind }) {
  const k = KINDS[kind]
  const { id } = useParams()
  const query = useGet(`${k.path}/${id}`)
  return <Loaded query={query}>{(order) => <Order kind={kind} k={k} order={order} />}</Loaded>
}

function Order({ kind, k, order: o }) {
  const { can } = useSession()
  const money = useMoney()
  const navigate = useNavigate()
  const [dialog, setDialog] = useState(null)
  const url = `${k.path}/${o.id}`
  const confirm = useAction(() => api.post(`${url}/confirm`), { success: `${o.number} ${kind === 'sales' ? 'confirmed' : 'approved'}` })
  const cancel = useAction(() => api.post(`${url}/cancel`), { success: `${o.number} cancelled` })
  const close = useAction(() => api.post(`${url}/close`), { success: `${o.number} closed` })
  const open = o.status === 'CONFIRMED' || o.status === 'PARTIALLY_FULFILLED'

  return (
    <Page title={o.number} back={{ to: k.path, label: k.title }} subtitle={<StatusBadge kind={kind} code={o.status} />}
      actions={
        <>
          {can(k.write) && (o.status === 'DRAFT' || o.status === 'CONFIRMED') && (
            <ConfirmButton action={cancel} variant="danger" question={`Cancel ${o.number}?`} confirm="Cancel order">Cancel order</ConfirmButton>
          )}
          {can(k.write) && o.status === 'PARTIALLY_FULFILLED' && (
            <ConfirmButton action={close} question={`Close ${o.number}?`} detail="The quantities that are still open will not be delivered." confirm="Close order">Close order</ConfirmButton>
          )}
          {can(k.write) && o.status === 'DRAFT' && <Button onClick={() => navigate(`${url}/edit`)}>Edit</Button>}
          {can(k.confirmPerm) && o.status === 'DRAFT' && (
            <ConfirmButton action={confirm} variant="primary" question={`${k.confirm}?`} detail={k.confirmHint} confirm={k.confirm}>{k.confirm}</ConfirmButton>
          )}
          {o.canInvoice && can(k.write, 'FINANCE_WRITE') && <Button variant={open ? 'secondary' : 'primary'} onClick={() => setDialog('invoice')}>{k.invoice}</Button>}
          {open && can(k.write, 'INVENTORY_WRITE') && <Button variant="primary" onClick={() => setDialog('fulfil')}>{k.fulfilLabel}</Button>}
        </>
      }>
      <Card>
        <Facts items={[
          [k.partner, o.partnerName], ['Warehouse', o.warehouseName], ['Order date', date(o.orderDate)],
          ['Expected', date(o.expectedDate)], ['Notes', o.notes],
        ]} />
      </Card>
      <Card>
        <Table rows={o.lines}
          columns={[
            { label: 'Product', render: (l) => <><strong>{l.description}</strong> <span className="muted">{l.sku}</span></> },
            { label: 'Quantity', align: 'right', render: (l) => `${qty(l.quantity)} ${l.unit}` },
            { label: k.done, align: 'right', render: (l) => qty(l.fulfilledQty) },
            { label: 'Invoiced', align: 'right', render: (l) => qty(l.invoicedQty) },
            { label: 'Price', align: 'right', render: (l) => money(l.unitPrice) },
            { label: 'Discount', align: 'right', render: (l) => (l.discountPct > 0 ? `${qty(l.discountPct)}%` : '') },
            { label: 'Tax', align: 'right', render: (l) => `${qty(l.taxRate)}%` },
            { label: 'Net', align: 'right', render: (l) => money(l.net) },
          ]} />
        <Totals subtotal={o.subtotal} tax={o.tax} total={o.total} />
      </Card>
      {(o.deliveries.length > 0 || o.invoices.length > 0) && (
        <div className="split">
          <Card title={k.deliveries}>
            <Table rows={o.deliveries} columns={[
              { label: 'Number', render: (d) => <strong>{d.number}</strong> },
              { label: 'Date', render: (d) => date(d.date) },
              { label: 'Contents', render: (d) => d.lines.map((l) => `${qty(l.quantity)} × ${l.productName}`).join(', ') },
            ]} />
          </Card>
          <Card title={k.invoices}>
            <Table rows={o.invoices} empty="Not invoiced yet" columns={[
              { label: 'Number', render: (i) => <Link to={`${k.invoicePath}/${i.id}`}>{i.number}</Link> },
              { label: 'Date', render: (i) => date(i.date) },
              { label: 'Status', render: (i) => <Badge code={i.status} /> },
              { label: 'Total', align: 'right', render: (i) => money(i.total) },
            ]} />
          </Card>
        </div>
      )}
      {dialog === 'fulfil' && <FulfilDialog k={k} order={o} onClose={() => setDialog(null)} />}
      {dialog === 'invoice' && <InvoiceDialog kind={kind} k={k} order={o} onClose={() => setDialog(null)} />}
    </Page>
  )
}

export function Totals({ subtotal, tax, total, children }) {
  const money = useMoney()
  return (
    <dl className="totals">
      <div><dt>Subtotal</dt><dd>{money(subtotal)}</dd></div>
      <div><dt>Tax</dt><dd>{money(tax)}</dd></div>
      <div className="grand"><dt>Total</dt><dd>{money(total)}</dd></div>
      {children}
    </dl>
  )
}

function FulfilDialog({ k, order, onClose }) {
  const open = order.lines.filter((l) => l.quantity > l.fulfilledQty)
  const left = (l) => Math.round((l.quantity - l.fulfilledQty) * 1000) / 1000
  const [day, setDay] = useState(isoDate())
  const [amounts, setAmounts] = useState(() => Object.fromEntries(open.map((l) => [l.id, String(left(l))])))
  const save = useAction(
    () => api.post(`${k.path}/${order.id}/${k.fulfil}`, { date: day, lines: open.map((l) => ({ lineId: l.id, quantity: amounts[l.id] || 0 })) }),
    { success: `${k.done}`, onSuccess: onClose, silent: true },
  )
  return (
    <Modal title={k.fulfilLabel} onClose={onClose}>
      <form onSubmit={(e) => { e.preventDefault(); save.mutate() }}>
        {save.isError && <ErrorBox error={save.error} />}
        <Field label="Date" required>{(c) => <input {...c} type="date" value={day} onChange={(e) => setDay(e.target.value)} />}</Field>
        <Table rows={open} columns={[
          { label: 'Product', render: (l) => l.description },
          { label: 'Open', align: 'right', render: (l) => `${qty(left(l))} ${l.unit}` },
          {
            label: 'Now', align: 'right', render: (l) => (
              <input type="number" className="num" step="0.001" min="0" max={left(l)} aria-label={`Quantity of ${l.description}`}
                value={amounts[l.id]} onChange={(e) => setAmounts({ ...amounts, [l.id]: e.target.value })} />
            ),
          },
        ]} />
        <div className="form-foot">
          <Button onClick={onClose}>Cancel</Button>
          <Button type="submit" variant="primary" busy={save.isPending}>{k.fulfilLabel}</Button>
        </div>
      </form>
    </Modal>
  )
}

function InvoiceDialog({ kind, k, order, onClose }) {
  const { can } = useSession()
  const navigate = useNavigate()
  const [day, setDay] = useState(isoDate())
  const [reference, setReference] = useState('')
  const save = useAction(() => api.post(`${k.path}/${order.id}/invoice`, { date: day, reference: reference || null }), {
    success: kind === 'sales' ? 'Invoice created' : 'Bill entered', silent: true,
    onSuccess: ({ id }) => (can(kind === 'sales' ? 'SALES_READ' : 'PURCHASE_READ', 'FINANCE_READ') ? navigate(`${k.invoicePath}/${id}`) : onClose()),
  })
  return (
    <Modal title={k.invoice} onClose={onClose}>
      <form onSubmit={(e) => { e.preventDefault(); save.mutate() }}>
        {save.isError && <ErrorBox error={save.error} />}
        <p>Covers everything that was {k.done.toLowerCase()} and not invoiced yet.</p>
        <div className="form-grid">
          <Field label="Date" required>{(c) => <input {...c} type="date" value={day} onChange={(e) => setDay(e.target.value)} />}</Field>
          <Field label={kind === 'sales' ? 'Customer reference' : 'Supplier invoice number'}>
            {(c) => <input {...c} maxLength={60} value={reference} onChange={(e) => setReference(e.target.value)} />}
          </Field>
        </div>
        <div className="form-foot">
          <Button onClick={onClose}>Cancel</Button>
          <Button type="submit" variant="primary" busy={save.isPending}>{k.invoice}</Button>
        </div>
      </form>
    </Modal>
  )
}

export function OrderEditor({ kind }) {
  const k = KINDS[kind]
  const { id } = useParams()
  const order = useGet(`${k.path}/${id}`, undefined, { enabled: Boolean(id) })
  const warehouses = useGet('/warehouses')
  if (order.isError) return <ErrorBox error={order.error} />
  if (warehouses.isError) return <ErrorBox error={warehouses.error} />
  if ((id && !order.data) || !warehouses.data) return <Loading />
  return <OrderForm kind={kind} k={k} order={order.data} warehouses={warehouses.data.filter((w) => w.active)} />
}

let lineKey = 0
const emptyLine = () => ({ key: ++lineKey, productId: null, productText: '', quantity: '1', unitPrice: '', discountPct: '0', taxRate: '' })

const lineNet = (l) => round2(Number(l.quantity || 0) * Number(l.unitPrice || 0) * (1 - Number(l.discountPct || 0) / 100))

function OrderForm({ kind, k, order, warehouses }) {
  const navigate = useNavigate()
  const [head, setHead] = useState(() => ({
    partnerId: order?.partnerId ?? null, partnerText: order?.partnerName ?? '',
    warehouseId: order?.warehouseId ?? (warehouses.length ? warehouses[0].id : ''),
    orderDate: order?.orderDate ?? isoDate(), expectedDate: order?.expectedDate ?? '', notes: order?.notes ?? '',
  }))
  const [lines, setLines] = useState(() => (order
    ? order.lines.map((l) => ({
        key: ++lineKey, productId: l.productId, productText: `${l.sku} ${l.productName}`, description: l.description,
        quantity: l.quantity, unitPrice: l.unitPrice, discountPct: l.discountPct, taxRate: l.taxRate,
      }))
    : [emptyLine()]))
  const set = (name) => (e) => setHead({ ...head, [name]: e.target.value })
  const setLine = (key, change) => setLines((old) => old.map((l) => (l.key === key ? { ...l, ...change } : l)))

  const save = useAction(
    () => {
      const { partnerText: _, ...rest } = head
      const body = {
        ...rest, expectedDate: head.expectedDate || null, notes: head.notes || null,
        lines: lines.filter((l) => l.productId).map(({ key: _k, productText: _t, ...l }) => l),
      }
      return order ? api.put(`${k.path}/${order.id}`, body) : api.post(k.path, body)
    },
    { success: 'Saved', silent: true, onSuccess: (saved) => navigate(`${k.path}/${saved.id}`, { replace: true }) },
  )
  const subtotal = lines.reduce((sum, l) => sum + lineNet(l), 0)
  const tax = lines.reduce((sum, l) => sum + round2((lineNet(l) * Number(l.taxRate || 0)) / 100), 0)
  const ready = head.partnerId && lines.some((l) => l.productId)

  return (
    <Page title={order ? `Edit ${order.number}` : `New ${k.noun}`} back={{ to: order ? `${k.path}/${order.id}` : k.path, label: order ? order.number : k.title }}>
      <form onSubmit={(e) => { e.preventDefault(); save.mutate() }}>
        {save.isError && <ErrorBox error={save.error} />}
        <Card>
          <div className="form-grid">
            <Field label={k.partner} required>
              {(c) => (
                <Lookup {...c} path={k.partnerPath} params={{ active: true }} text={head.partnerText} optionHint={(p) => p.code}
                  onChange={(p) => setHead({ ...head, partnerId: p.id, partnerText: p.name })} />
              )}
            </Field>
            <Field label="Warehouse" required hint={warehouses.length ? undefined : 'Create a warehouse first'}>
              {(c) => (
                <select {...c} value={head.warehouseId} onChange={set('warehouseId')}>
                  {warehouses.map((w) => <option key={w.id} value={w.id}>{w.name}</option>)}
                </select>
              )}
            </Field>
            <Field label="Order date" required>{(c) => <input {...c} type="date" value={head.orderDate} onChange={set('orderDate')} />}</Field>
            <Field label="Expected date">{(c) => <input {...c} type="date" min={head.orderDate} value={head.expectedDate} onChange={set('expectedDate')} />}</Field>
            <Field label="Notes" full>{(c) => <textarea {...c} rows={2} maxLength={1000} value={head.notes} onChange={set('notes')} />}</Field>
          </div>
        </Card>
        <Card title="Lines" actions={<Button className="btn-small" onClick={() => setLines([...lines, emptyLine()])}>Add line</Button>}>
          <LineTable lines={lines} setLines={setLines} net={lineNet} columns={[
            {
              label: 'Product', wide: true, render: (l, n) => (
                <Lookup aria-label={`Product on line ${n}`} {...productLookup()} text={l.productText}
                  onChange={(p) => setLine(l.key, {
                    productId: p.id, productText: `${p.sku} ${p.name}`, description: p.name, unitPrice: p[k.price], taxRate: p.taxRate,
                  })} />
              ),
            },
            ...[['quantity', 'Quantity', 0.001], ['unitPrice', 'Price', 0.0001], ['discountPct', 'Discount %', 0.01], ['taxRate', 'Tax %', 0.01]]
              .map(([name, text, step]) => ({
                label: text, align: 'right', render: (l, n) => (
                  <input type="number" className="num" step={step} min={name === 'quantity' ? step : 0} max={name.endsWith('Pct') || name === 'taxRate' ? 100 : undefined}
                    required={Boolean(l.productId)} aria-label={`${text} on line ${n}`} value={l[name]}
                    onChange={(e) => setLine(l.key, { [name]: e.target.value })} />
                ),
              })),
          ]} />
          <Totals subtotal={subtotal} tax={tax} total={subtotal + tax} />
        </Card>
        <div className="form-foot">
          <Button onClick={() => navigate(-1)}>Cancel</Button>
          <Button type="submit" variant="primary" busy={save.isPending} disabled={!ready}>Save {kind === 'sales' ? 'order' : 'purchase order'}</Button>
        </div>
      </form>
    </Page>
  )
}

/** Editable rows with a net amount and a remove button. */
export function LineTable({ lines, setLines, columns, net }) {
  const money = useMoney()
  return (
    <div className="table-wrap table-edit">
      <table>
        <thead>
          <tr>
            {columns.map((c) => <th key={c.label} className={c.align}>{c.label}</th>)}
            {net && <th className="right">Net</th>}
            <th><span className="sr-only">Remove</span></th>
          </tr>
        </thead>
        <tbody>
          {lines.map((l, i) => (
            <tr key={l.key}>
              {columns.map((c) => <td key={c.label} className={`${c.align ?? ''} ${c.wide ? 'wide' : ''}`}>{c.render(l, i + 1)}</td>)}
              {net && <td className="right">{money(net(l))}</td>}
              <td>
                <button type="button" className="icon-btn" aria-label={`Remove line ${i + 1}`} disabled={lines.length === 1}
                  onClick={() => setLines(lines.filter((x) => x.key !== l.key))}>✕</button>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}
