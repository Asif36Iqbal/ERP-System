import { useState } from 'react'
import { CrudPage } from '../components/CrudPage'
import { FormModal } from '../components/Form'
import { DataTable, Table } from '../components/Table'
import { Badge, Button, Card, ConfirmButton, Loaded, Page } from '../components/ui'
import { api } from '../lib/api'
import { date, isoDate, label, options, useMoney } from '../lib/format'
import { useAction, useGet } from '../lib/hooks'
import { useSession } from '../lib/session'

export function Employees() {
  const { can } = useSession()
  const money = useMoney()
  const departments = useGet('/hr/departments')
  const choices = (departments.data ?? []).map((d) => ({ value: d.id, label: d.name }))
  const seesPay = can('PAYROLL_READ')
  return (
    <CrudPage title="Employees" noun="employee" path="/hr/employees" write="HR_WRITE" canDelete={false} nameOf={(e) => e.fullName}
      search="Search name, code or job" defaults={{ hireDate: isoDate(), annualLeaveDays: 20, monthlySalary: 0, monthlyAllowance: 0, taxRate: 0 }}
      filters={[
        { name: 'departmentId', label: 'Department', options: choices },
        { name: 'active', label: 'Status', options: [{ value: 'true', label: 'Employed' }, { value: 'false', label: 'Left' }] },
      ]}
      fields={[
        { name: 'firstName', label: 'First name', required: true, maxLength: 80 },
        { name: 'lastName', label: 'Last name', required: true, maxLength: 80 },
        { name: 'code', label: 'Code', maxLength: 30, hint: 'Leave empty to number automatically' },
        { name: 'jobTitle', label: 'Job title', required: true, maxLength: 120 },
        { name: 'departmentId', label: 'Department', type: 'select', placeholder: 'None', options: choices },
        { name: 'email', label: 'Email', type: 'email', maxLength: 160 },
        { name: 'phone', label: 'Phone', maxLength: 60 },
        { name: 'annualLeaveDays', label: 'Annual leave (days)', type: 'number', step: 1, max: 365, required: true },
        { name: 'hireDate', label: 'Hire date', type: 'date', required: true },
        { name: 'terminationDate', label: 'Last day', type: 'date', hint: 'Only when the person leaves' },
        ...(can('PAYROLL_WRITE')
          ? [
              { name: 'monthlySalary', label: 'Monthly salary', type: 'number', step: 0.01, required: true },
              { name: 'monthlyAllowance', label: 'Monthly allowance', type: 'number', step: 0.01, required: true },
              { name: 'taxRate', label: 'Payroll tax (%)', type: 'number', step: 0.01, max: 100, required: true },
            ]
          : []),
      ]}
      columns={[
        { label: 'Code', render: (e) => e.code },
        { label: 'Name', render: (e) => <strong>{e.fullName}</strong> },
        { label: 'Job', render: (e) => e.jobTitle },
        { label: 'Department', render: (e) => e.departmentName },
        { label: 'Since', render: (e) => date(e.hireDate) },
        ...(seesPay ? [{ label: 'Salary', align: 'right', render: (e) => money(e.monthlySalary) }] : []),
        { label: '', render: (e) => !e.active && <Badge code="INACTIVE" text={e.terminationDate ? 'Left' : 'Not started'} /> },
      ]} />
  )
}

export const Departments = () => (
  <CrudPage title="Departments" noun="department" path="/hr/departments" write="HR_WRITE" paged={false}
    fields={[{ name: 'name', label: 'Name', required: true, full: true, maxLength: 80 }]}
    columns={[
      { label: 'Name', render: (d) => <strong>{d.name}</strong> },
      { label: 'Employees', align: 'right', render: (d) => d.employees },
    ]} />
)

function Decide({ leave: l, decision, text, variant }) {
  const action = useAction(() => api.post(`/hr/leave/${l.id}/${decision}`), { success: `Leave of ${l.employeeName}: ${text.toLowerCase()}` })
  return (
    <ConfirmButton small variant={variant} action={action} question={`${text} leave of ${l.employeeName}?`}
      detail={`${label(l.type)}, ${date(l.startDate)} to ${date(l.endDate)}`} confirm={`${text} leave`}>{text}</ConfirmButton>
  )
}

export function Leave() {
  const { can } = useSession()
  const [creating, setCreating] = useState(false)
  const writable = can('HR_WRITE')
  return (
    <Page title="Leave" actions={writable && <Button variant="primary" onClick={() => setCreating(true)}>New request</Button>}>
      <DataTable path="/hr/leave" search="Search employee" empty="No leave requests yet"
        filters={[{ name: 'status', label: 'Status', options: options('PENDING', 'APPROVED', 'REJECTED', 'CANCELLED') }]}
        columns={[
          { label: 'Employee', render: (l) => <strong>{l.employeeName}</strong> },
          { label: 'Type', render: (l) => label(l.type) },
          { label: 'From', render: (l) => date(l.startDate) },
          { label: 'To', render: (l) => date(l.endDate) },
          { label: 'Working days', align: 'right', render: (l) => l.days },
          { label: 'Reason', render: (l) => l.reason },
          { label: 'Status', render: (l) => <Badge code={l.status} /> },
          {
            label: '', align: 'right', render: (l) => writable && (
              <div className="row-actions">
                {l.status === 'PENDING' && <Decide leave={l} decision="approve" text="Approve" variant="primary" />}
                {l.status === 'PENDING' && <Decide leave={l} decision="reject" text="Reject" variant="danger" />}
                {l.status === 'APPROVED' && <Decide leave={l} decision="cancel" text="Cancel" variant="danger" />}
              </div>
            ),
          },
        ]} />
      {creating && (
        <FormModal title="New leave request" onClose={() => setCreating(false)} submit={(v) => api.post('/hr/leave', v)} success="Request saved"
          initial={{ type: 'ANNUAL' }}
          fields={[
            {
              name: 'employeeId', label: 'Employee', type: 'lookup', required: true, full: true,
              lookup: { path: '/hr/employees', params: { active: true }, optionLabel: (e) => e.fullName, optionHint: (e) => e.jobTitle },
            },
            { name: 'type', label: 'Type', type: 'select', required: true, options: options('ANNUAL', 'SICK', 'UNPAID', 'OTHER') },
            { name: 'startDate', label: 'First day', type: 'date', required: true },
            { name: 'endDate', label: 'Last day', type: 'date', required: true },
            { name: 'reason', label: 'Reason', full: true, maxLength: 500 },
          ]} />
      )}
    </Page>
  )
}

export function Attendance() {
  const [day, setDay] = useState(isoDate())
  const query = useGet('/hr/attendance', { date: day }, { enabled: Boolean(day) })
  return (
    <Page title="Attendance">
      <div className="toolbar">
        <label>Date <input type="date" value={day} max={isoDate()} onChange={(e) => setDay(e.target.value)} /></label>
      </div>
      {day && (
        <Loaded query={query}>
          {/* a new key resets the edited values when the day or the saved data changes */}
          {(rows) => <Sheet key={`${day}-${query.dataUpdatedAt}`} day={day} rows={rows} />}
        </Loaded>
      )}
    </Page>
  )
}

function Sheet({ day, rows }) {
  const { can } = useSession()
  const writable = can('HR_WRITE')
  const [changes, setChanges] = useState({})
  const value = (r) => ({
    status: r.status ?? '', checkIn: r.checkIn?.slice(0, 5) ?? '', checkOut: r.checkOut?.slice(0, 5) ?? '', ...changes[r.employeeId],
  })
  const change = (r, patch) => setChanges({ ...changes, [r.employeeId]: { ...value(r), ...patch } })
  const save = useAction(
    () => api.put('/hr/attendance', {
      date: day,
      entries: Object.entries(changes).filter(([, v]) => v.status)
        .map(([employeeId, v]) => ({ employeeId, status: v.status, checkIn: v.checkIn || null, checkOut: v.checkOut || null })),
    }),
    { success: 'Attendance saved' },
  )
  const time = (field, text) => ({
    label: text, render: (r) => (
      <input type="time" disabled={!writable} aria-label={`${text} of ${r.employeeName}`} value={value(r)[field]} onChange={(e) => change(r, { [field]: e.target.value })} />
    ),
  })
  return (
    <Card>
      <Table rows={rows} rowKey={(r) => r.employeeId} empty="Nobody was employed on this day" columns={[
        { label: 'Employee', render: (r) => <><strong>{r.employeeName}</strong> {r.onLeave && <Badge code="PENDING" text="On leave" />}</> },
        { label: 'Department', render: (r) => r.departmentName },
        {
          label: 'Status', render: (r) => (
            <select disabled={!writable} aria-label={`Status of ${r.employeeName}`} value={value(r).status} onChange={(e) => change(r, { status: e.target.value })}>
              <option value="">Not recorded</option>
              {options('PRESENT', 'REMOTE', 'HALF_DAY', 'ABSENT', 'ON_LEAVE').map((o) => <option key={o.value} value={o.value}>{o.label}</option>)}
            </select>
          ),
        },
        time('checkIn', 'In'), time('checkOut', 'Out'),
      ]} />
      {writable && (
        <div className="form-foot">
          <Button variant="primary" busy={save.isPending} disabled={!Object.values(changes).some((v) => v.status)} onClick={() => save.mutate()}>Save attendance</Button>
        </div>
      )}
    </Card>
  )
}
