import { useState } from 'react'
import { CrudPage } from '../components/CrudPage'
import { FormModal } from '../components/Form'
import { DataTable } from '../components/Table'
import { Badge, Button, Page } from '../components/ui'
import { api } from '../lib/api'
import { date, isoDate, label, options, qty, useMoney } from '../lib/format'
import { useGet } from '../lib/hooks'
import { useSession } from '../lib/session'

const asOptions = (rows, name = (r) => r.name) => (rows ?? []).map((r) => ({ value: r.id, label: name(r) }))

export const productLookup = (params) => ({
  path: '/products', params: { active: true, ...params },
  optionLabel: (p) => `${p.sku} ${p.name}`,
  optionHint: (p) => (p.type === 'GOODS' ? `${qty(p.onHand)} ${p.unit} in stock` : 'Service'),
})

export function Products() {
  const money = useMoney()
  const categories = useGet('/categories')
  return (
    <CrudPage
      title="Products" noun="product" path="/products" write="INVENTORY_WRITE" search="Search SKU or name"
      defaults={{ type: 'GOODS', unit: 'pcs', salePrice: 0, purchasePrice: 0, taxRate: 0, reorderLevel: 0, active: true }}
      filters={[
        { name: 'categoryId', label: 'Category', options: asOptions(categories.data) },
        { name: 'type', label: 'Type', options: options('GOODS', 'SERVICE') },
        { name: 'active', label: 'Status', options: [{ value: 'true', label: 'Active' }, { value: 'false', label: 'Inactive' }] },
      ]}
      fields={[
        { name: 'sku', label: 'SKU', required: true, maxLength: 40 },
        { name: 'name', label: 'Name', required: true, maxLength: 160 },
        { name: 'type', label: 'Type', type: 'select', required: true, options: options('GOODS', 'SERVICE') },
        { name: 'categoryId', label: 'Category', type: 'select', placeholder: 'None', options: asOptions(categories.data) },
        { name: 'unit', label: 'Unit', required: true, maxLength: 20 },
        { name: 'taxRate', label: 'Tax rate (%)', type: 'number', step: 0.01, max: 100, required: true },
        { name: 'salePrice', label: 'Sale price', type: 'number', step: 0.0001, required: true },
        { name: 'purchasePrice', label: 'Purchase price', type: 'number', step: 0.0001, required: true },
        { name: 'reorderLevel', label: 'Reorder level', type: 'number', step: 0.001, required: true, hint: 'Shown as low stock at or below this quantity' },
        { name: 'description', label: 'Description', type: 'textarea', full: true, maxLength: 1000 },
        { name: 'active', label: 'Active', type: 'checkbox' },
      ]}
      columns={[
        { label: 'SKU', render: (r) => r.sku },
        { label: 'Name', render: (r) => <strong>{r.name}</strong> },
        { label: 'Category', render: (r) => r.categoryName },
        { label: 'Sale price', align: 'right', render: (r) => money(r.salePrice) },
        { label: 'Average cost', align: 'right', render: (r) => (r.type === 'GOODS' ? money(r.averageCost) : '') },
        { label: 'In stock', align: 'right', render: (r) => (r.type === 'GOODS' ? `${qty(r.onHand)} ${r.unit}` : 'Service') },
        { label: '', render: (r) => !r.active && <Badge code="INACTIVE" /> },
      ]} />
  )
}

export function Stock() {
  const { can } = useSession()
  const money = useMoney()
  const warehouses = useGet('/warehouses')
  const [form, setForm] = useState(null)
  const choices = asOptions(warehouses.data?.filter((w) => w.active))
  const product = { name: 'productId', label: 'Product', type: 'lookup', required: true, full: true, lookup: productLookup({ type: 'GOODS' }) }
  const day = { name: 'date', label: 'Date', type: 'date', required: true }

  return (
    <Page title="Stock" actions={can('INVENTORY_WRITE') && (
      <>
        <Button onClick={() => setForm('transfer')}>Transfer</Button>
        <Button variant="primary" onClick={() => setForm('adjust')}>Adjust stock</Button>
      </>
    )}>
      <DataTable
        path="/inventory/stock" search="Search SKU or name"
        filters={[
          { name: 'warehouseId', label: 'Warehouse', options: asOptions(warehouses.data) },
          { name: 'lowOnly', label: 'Level', options: [{ value: 'true', label: 'Low stock only' }] },
        ]}
        columns={[
          { label: 'SKU', render: (r) => r.sku },
          { label: 'Product', render: (r) => <strong>{r.name}</strong> },
          { label: 'On hand', align: 'right', render: (r) => `${qty(r.onHand)} ${r.unit}` },
          { label: 'Committed', align: 'right', render: (r) => qty(r.committed) },
          { label: 'Available', align: 'right', render: (r) => qty(r.onHand - r.committed) },
          { label: 'On order', align: 'right', render: (r) => qty(r.onOrder) },
          { label: 'Average cost', align: 'right', render: (r) => money(r.averageCost) },
          { label: 'Value', align: 'right', render: (r) => money(r.value) },
          { label: '', render: (r) => r.low && <Badge code="LOW" text="Low stock" /> },
        ]} />
      {form === 'adjust' && (
        <FormModal title="Adjust stock" onClose={() => setForm(null)} initial={{ date: isoDate(), warehouseId: choices.length === 1 ? choices[0].value : '' }}
          submit={(v) => api.post('/inventory/adjustments', v)} success="Stock adjusted"
          fields={[
            product,
            { name: 'warehouseId', label: 'Warehouse', type: 'select', required: true, options: choices },
            day,
            { name: 'quantity', label: 'Change in quantity', type: 'number', step: 0.001, signed: true, required: true, hint: 'Negative to remove stock' },
            { name: 'unitCost', label: 'Unit cost', type: 'number', step: 0.0001, hint: 'For added stock; empty uses the average cost' },
            { name: 'note', label: 'Reason', required: true, full: true, maxLength: 255 },
            { name: 'opening', label: 'This is opening stock', type: 'checkbox' },
          ]} />
      )}
      {form === 'transfer' && (
        <FormModal title="Transfer between warehouses" onClose={() => setForm(null)} initial={{ date: isoDate() }}
          submit={(v) => api.post('/inventory/transfers', v)} success="Stock transferred"
          fields={[
            product,
            { name: 'fromWarehouseId', label: 'From', type: 'select', required: true, options: choices },
            { name: 'toWarehouseId', label: 'To', type: 'select', required: true, options: choices },
            { name: 'quantity', label: 'Quantity', type: 'number', step: 0.001, required: true },
            day,
            { name: 'note', label: 'Note', full: true, maxLength: 255 },
          ]} />
      )}
    </Page>
  )
}

export function Movements() {
  const money = useMoney()
  const warehouses = useGet('/warehouses')
  return (
    <Page title="Stock movements">
      <DataTable
        path="/inventory/movements" search="Search product or document"
        filters={[{ name: 'warehouseId', label: 'Warehouse', options: asOptions(warehouses.data) }]}
        columns={[
          { label: 'Date', render: (r) => date(r.movementDate) },
          { label: 'Product', render: (r) => <><strong>{r.product}</strong> <span className="muted">{r.sku}</span></> },
          { label: 'Warehouse', render: (r) => r.warehouse },
          { label: 'Type', render: (r) => label(r.type) },
          { label: 'Document', render: (r) => r.reference },
          { label: 'Note', render: (r) => r.note },
          { label: 'Quantity', align: 'right', render: (r) => (r.quantity > 0 ? '+' : '') + qty(r.quantity) },
          { label: 'Value', align: 'right', render: (r) => money(r.value) },
          { label: 'By', render: (r) => r.createdBy },
        ]} />
    </Page>
  )
}

export const Warehouses = () => (
  <CrudPage title="Warehouses" noun="warehouse" path="/warehouses" write="INVENTORY_WRITE" paged={false} defaults={{ active: true }}
    fields={[
      { name: 'code', label: 'Code', required: true, maxLength: 20 },
      { name: 'name', label: 'Name', required: true, maxLength: 120 },
      { name: 'address', label: 'Address', type: 'textarea', full: true, maxLength: 500 },
      { name: 'active', label: 'Active', type: 'checkbox' },
    ]}
    columns={[
      { label: 'Code', render: (r) => r.code },
      { label: 'Name', render: (r) => <strong>{r.name}</strong> },
      { label: 'Address', render: (r) => r.address },
      { label: '', render: (r) => !r.active && <Badge code="INACTIVE" /> },
    ]} />
)

export const Categories = () => (
  <CrudPage title="Categories" noun="category" path="/categories" write="INVENTORY_WRITE" paged={false}
    fields={[{ name: 'name', label: 'Name', required: true, full: true, maxLength: 80 }]}
    columns={[{ label: 'Name', render: (r) => <strong>{r.name}</strong> }]} />
)
