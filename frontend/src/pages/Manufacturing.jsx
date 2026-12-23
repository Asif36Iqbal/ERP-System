import { useState } from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import { FormModal } from '../components/Form'
import { Lookup } from '../components/Lookup'
import { DataTable, Table } from '../components/Table'
import { Badge, Button, Card, ConfirmButton, Facts, Loaded, Page } from '../components/ui'
import { api } from '../lib/api'
import { date, isoDate, options, qty, useMoney } from '../lib/format'
import { useAction, useGet } from '../lib/hooks'
import { useSession } from '../lib/session'
import { productLookup } from './Inventory'

const goods = productLookup({ type: 'GOODS' })

export function Boms() {
  const { can } = useSession()
  const money = useMoney()
  const [editing, setEditing] = useState(null)
  const writable = can('MANUFACTURING_WRITE')
  return (
    <Page title="Bills of materials" actions={writable && <Button variant="primary" onClick={() => setEditing({ outputQuantity: 1, overheadCost: 0 })}>New bill of materials</Button>}>
      <DataTable path="/boms" search="Search product" empty="No bills of materials yet"
        onRow={writable ? (b) => setEditing({ ...b, productIdText: `${b.sku} ${b.productName}` }) : undefined}
        columns={[
          { label: 'Product', render: (b) => <><strong>{b.productName}</strong> <span className="muted">{b.sku}</span></> },
          { label: 'Makes', align: 'right', render: (b) => qty(b.outputQuantity) },
          { label: 'Components', render: (b) => b.lines.map((l) => `${qty(l.quantity)} ${l.unit} ${l.name}`).join(', ') },
          { label: 'Overhead', align: 'right', render: (b) => money(b.overheadCost) },
          { label: 'Cost per unit', align: 'right', render: (b) => money(b.unitCost) },
          { label: '', align: 'right', render: (b) => writable && <DeleteBom bom={b} /> },
        ]} />
      {editing && <BomForm bom={editing} onClose={() => setEditing(null)} />}
    </Page>
  )
}

function DeleteBom({ bom }) {
  const remove = useAction(() => api.delete(`/boms/${bom.id}`), { success: 'Deleted' })
  return (
    <div className="row-actions" onClick={(e) => e.stopPropagation()}>
      <ConfirmButton small variant="danger" action={remove} question={`Delete the bill of materials of ${bom.productName}?`} confirm="Delete">Delete</ConfirmButton>
    </div>
  )
}

let lineKey = 0

function BomForm({ bom, onClose }) {
  const [lines, setLines] = useState(() => (bom.lines ?? [{ quantity: 1 }]).map((l) => ({
    key: ++lineKey, componentId: l.productId ?? null, text: l.name ? `${l.sku} ${l.name}` : '', quantity: l.quantity,
  })))
  const setLine = (key, change) => setLines((old) => old.map((l) => (l.key === key ? { ...l, ...change } : l)))
  return (
    <FormModal wide title={bom.id ? `Edit ${bom.productName}` : 'New bill of materials'} onClose={onClose} initial={bom}
      submit={(v) => {
        const body = { ...v, lines: lines.filter((l) => l.componentId).map((l) => ({ componentId: l.componentId, quantity: l.quantity })) }
        return bom.id ? api.put(`/boms/${bom.id}`, body) : api.post('/boms', body)
      }}
      fields={[
        { name: 'productId', label: 'Finished product', type: 'lookup', required: true, full: true, lookup: goods },
        { name: 'outputQuantity', label: 'Quantity produced', type: 'number', step: 0.001, required: true, hint: 'The components below make this many' },
        { name: 'overheadCost', label: 'Labour and overhead', type: 'number', step: 0.01, required: true },
        { name: 'notes', label: 'Instructions', type: 'textarea', full: true, maxLength: 1000 },
      ]}
      extra={() => (
        <>
          <h3>Components</h3>
          {lines.map((l, i) => (
            <div className="line-row" key={l.key}>
              <Lookup {...goods} aria-label={`Component ${i + 1}`} text={l.text}
                onChange={(p) => setLine(l.key, { componentId: p.id, text: `${p.sku} ${p.name}` })} />
              <input type="number" className="num" step="0.001" min="0.001" required aria-label={`Quantity of component ${i + 1}`} value={l.quantity}
                onChange={(e) => setLine(l.key, { quantity: e.target.value })} />
              <button type="button" className="icon-btn" aria-label={`Remove component ${i + 1}`} disabled={lines.length === 1}
                onClick={() => setLines(lines.filter((x) => x.key !== l.key))}>✕</button>
            </div>
          ))}
          <Button className="btn-small" onClick={() => setLines([...lines, { key: ++lineKey, componentId: null, text: '', quantity: 1 }])}>Add component</Button>
        </>
      )} />
  )
}

export function WorkOrders() {
  const { can } = useSession()
  const navigate = useNavigate()
  const warehouses = useGet('/warehouses')
  const [creating, setCreating] = useState(false)
  const choices = (warehouses.data ?? []).filter((w) => w.active).map((w) => ({ value: w.id, label: w.name }))
  return (
    <Page title="Work orders" actions={can('MANUFACTURING_WRITE') && <Button variant="primary" onClick={() => setCreating(true)}>New work order</Button>}>
      <DataTable path="/work-orders" search="Search number or product" empty="No work orders yet" onRow={(w) => navigate(`/work-orders/${w.id}`)}
        filters={[{ name: 'status', label: 'Status', options: options('PLANNED', 'IN_PROGRESS', 'COMPLETED', 'CANCELLED') }]}
        columns={[
          { label: 'Number', render: (w) => <strong>{w.number}</strong> },
          { label: 'Product', render: (w) => w.productName },
          { label: 'Quantity', align: 'right', render: (w) => `${qty(w.quantity)} ${w.unit}` },
          { label: 'Start', render: (w) => date(w.plannedStart) },
          { label: 'End', render: (w) => date(w.plannedEnd) },
          { label: 'Status', render: (w) => <Badge code={w.status} /> },
        ]} />
      {creating && (
        <FormModal title="New work order" onClose={() => setCreating(false)} success="Work order created"
          initial={{ plannedStart: isoDate(), warehouseId: choices[0]?.value }} submit={(v) => api.post('/work-orders', v)}
          onDone={(w) => navigate(`/work-orders/${w.id}`)}
          fields={[
            { name: 'productId', label: 'Product', type: 'lookup', required: true, full: true, hint: 'Needs a bill of materials', lookup: goods },
            { name: 'quantity', label: 'Quantity', type: 'number', step: 0.001, required: true },
            { name: 'warehouseId', label: 'Warehouse', type: 'select', required: true, options: choices },
            { name: 'plannedStart', label: 'Planned start', type: 'date', required: true },
            { name: 'plannedEnd', label: 'Planned end', type: 'date' },
            { name: 'notes', label: 'Notes', type: 'textarea', full: true, maxLength: 1000 },
          ]} />
      )}
    </Page>
  )
}

export function WorkOrderDetail() {
  const { id } = useParams()
  const query = useGet(`/work-orders/${id}`)
  return <Loaded query={query}>{(w) => <WorkOrder w={w} />}</Loaded>
}

function WorkOrder({ w }) {
  const { can } = useSession()
  const money = useMoney()
  const [dialog, setDialog] = useState(null)
  const url = `/work-orders/${w.id}`
  const cancel = useAction(() => api.post(`${url}/cancel`), { success: `${w.number} cancelled` })
  const writable = can('MANUFACTURING_WRITE')
  const day = (name) => ({ name, label: 'Date', type: 'date', required: true })
  return (
    <Page title={w.number} back={{ to: '/work-orders', label: 'Work orders' }} subtitle={<Badge code={w.status} />}
      actions={writable && (
        <>
          {(w.status === 'PLANNED' || w.status === 'IN_PROGRESS') && (
            <ConfirmButton action={cancel} variant="danger" question={`Cancel ${w.number}?`} confirm="Cancel work order"
              detail={w.status === 'IN_PROGRESS' ? 'The issued components go back to stock.' : undefined}>Cancel work order</ConfirmButton>
          )}
          {w.status === 'PLANNED' && <Button variant="primary" onClick={() => setDialog('start')}>Start production</Button>}
          {w.status === 'IN_PROGRESS' && <Button variant="primary" onClick={() => setDialog('complete')}>Complete</Button>}
        </>
      )}>
      <Card>
        <Facts items={[
          ['Product', w.productName], ['Planned quantity', `${qty(w.quantity)} ${w.unit}`],
          ['Produced', w.status === 'COMPLETED' ? `${qty(w.producedQty)} ${w.unit}` : null], ['Warehouse', w.warehouseName],
          ['Planned', [date(w.plannedStart), date(w.plannedEnd)].filter(Boolean).join(' – ')], ['Completed', date(w.completedOn)],
          ['Material cost', w.materialCost > 0 ? money(w.materialCost) : null], ['Overhead', money(w.overheadCost)], ['Notes', w.notes],
        ]} />
      </Card>
      <Card title="Components">
        <Table rows={w.components} rowKey={(c) => c.productId} columns={[
          { label: 'Component', render: (c) => <><strong>{c.name}</strong> <span className="muted">{c.sku}</span></> },
          { label: 'Needed', align: 'right', render: (c) => `${qty(c.quantity)} ${c.unit}` },
          ...(w.status === 'PLANNED'
            ? [
                { label: 'In stock', align: 'right', render: (c) => qty(c.available) },
                { label: '', render: (c) => c.available < c.quantity && <Badge code="LOW" text="Short" /> },
              ]
            : [{ label: 'Cost', align: 'right', render: (c) => money(c.cost) }]),
        ]} />
      </Card>
      {dialog === 'start' && (
        <FormModal title="Start production" onClose={() => setDialog(null)} submitLabel="Issue components and start" success="Production started"
          initial={{ date: isoDate() }} submit={(v) => api.post(`${url}/start`, v)} fields={[day('date')]} />
      )}
      {dialog === 'complete' && (
        <FormModal title="Complete production" onClose={() => setDialog(null)} submitLabel="Put in stock" success="Production completed"
          initial={{ date: isoDate(), producedQty: w.quantity }} submit={(v) => api.post(`${url}/complete`, v)}
          fields={[
            { name: 'producedQty', label: 'Good units produced', type: 'number', step: 0.001, max: w.quantity, required: true },
            day('date'),
          ]} />
      )}
    </Page>
  )
}
