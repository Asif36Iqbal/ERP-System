import { CrudPage } from '../components/CrudPage'
import { Badge } from '../components/ui'
import { useMoney } from '../lib/format'

const fields = (customer) => [
  { name: 'name', label: 'Name', required: true, maxLength: 160 },
  { name: 'code', label: 'Code', maxLength: 30, hint: 'Leave empty to number automatically' },
  { name: 'contactName', label: 'Contact person', maxLength: 120 },
  { name: 'email', label: 'Email', type: 'email', maxLength: 160 },
  { name: 'phone', label: 'Phone', maxLength: 60 },
  { name: 'taxNumber', label: 'Tax number', maxLength: 60 },
  { name: 'paymentTermsDays', label: 'Payment terms (days)', type: 'number', step: 1, max: 365, required: true },
  ...(customer ? [{ name: 'creditLimit', label: 'Credit limit', type: 'number', step: 0.01, hint: 'Empty means no limit' }] : []),
  { name: 'address', label: 'Address', type: 'textarea', full: true, maxLength: 500 },
  { name: 'active', label: 'Active', type: 'checkbox' },
]

function Partners({ customer }) {
  const money = useMoney()
  return (
    <CrudPage
      title={customer ? 'Customers' : 'Suppliers'} noun={customer ? 'customer' : 'supplier'}
      path={customer ? '/customers' : '/suppliers'} write={customer ? 'SALES_WRITE' : 'PURCHASE_WRITE'}
      search="Search name, code or email" fields={fields(customer)} defaults={{ paymentTermsDays: 30, active: true }}
      filters={[{ name: 'active', label: 'Status', options: [{ value: 'true', label: 'Active' }, { value: 'false', label: 'Inactive' }] }]}
      columns={[
        { label: 'Code', render: (r) => r.code },
        { label: 'Name', render: (r) => <strong>{r.name}</strong> },
        { label: 'Email', render: (r) => r.email },
        { label: 'Terms', render: (r) => `${r.paymentTermsDays} days` },
        ...(customer ? [{ label: 'Credit limit', align: 'right', render: (r) => (r.creditLimit === null ? 'None' : money(r.creditLimit)) }] : []),
        { label: 'Open balance', align: 'right', render: (r) => money(r.balance) },
        { label: '', render: (r) => !r.active && <Badge code="INACTIVE" /> },
      ]} />
  )
}

export const Customers = () => <Partners key="c" customer />
export const Suppliers = () => <Partners key="s" />
