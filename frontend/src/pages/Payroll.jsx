import { useState } from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import { FormModal } from '../components/Form'
import { Table } from '../components/Table'
import { Badge, Button, Card, ConfirmButton, Facts, Loaded, Page } from '../components/ui'
import { api } from '../lib/api'
import { date, isoDate, month, useMoney } from '../lib/format'
import { useAction, useGet } from '../lib/hooks'
import { useSession } from '../lib/session'

export function PayrollList() {
  const { can } = useSession()
  const money = useMoney()
  const navigate = useNavigate()
  const runs = useGet('/payroll')
  const [creating, setCreating] = useState(false)
  return (
    <Page title="Payroll" actions={can('PAYROLL_WRITE') && <Button variant="primary" onClick={() => setCreating(true)}>Run payroll</Button>}>
      <Card>
        <Loaded query={runs}>
          {(rows) => (
            <Table rows={rows} empty="No payroll yet" onRow={(r) => navigate(`/payroll/${r.id}`)} columns={[
              { label: 'Month', render: (r) => <strong>{month(r.periodStart)}</strong> },
              { label: 'Number', render: (r) => r.number },
              { label: 'Status', render: (r) => <Badge code={r.status} /> },
              { label: 'Gross', align: 'right', render: (r) => money(r.gross) },
              { label: 'Tax', align: 'right', render: (r) => money(r.tax) },
              { label: 'Net', align: 'right', render: (r) => money(r.net) },
            ]} />
          )}
        </Loaded>
      </Card>
      {creating && (
        <FormModal title="Run payroll" onClose={() => setCreating(false)} submitLabel="Calculate" success="Payroll calculated"
          initial={{ period: isoDate().slice(0, 7) }} submit={(v) => api.post('/payroll', v)} onDone={(r) => navigate(`/payroll/${r.id}`)}
          fields={[{ name: 'period', label: 'Month', type: 'month', required: true, hint: 'Creates a draft that you can check before posting' }]} />
      )}
    </Page>
  )
}

export function PayrollDetail() {
  const { id } = useParams()
  const query = useGet(`/payroll/${id}`)
  return <Loaded query={query}>{(run) => <Run run={run} />}</Loaded>
}

function Run({ run: r }) {
  const { can } = useSession()
  const money = useMoney()
  const navigate = useNavigate()
  const [paying, setPaying] = useState(false)
  const writable = can('PAYROLL_WRITE')
  const accounts = useGet('/payroll/accounts', undefined, { enabled: writable })
  const post = useAction(() => api.post(`/payroll/${r.id}/post`), { success: 'Payroll posted' })
  const remove = useAction(async () => {
    await api.delete(`/payroll/${r.id}`)
    navigate('/payroll', { replace: true })
  }, { success: 'Draft deleted' })
  const cash = (accounts.data ?? []).map((a) => ({ value: a.id, label: a.name }))
  const amount = (name, text) => ({ label: text, align: 'right', render: (p) => money(p[name]) })
  return (
    <Page title={`Payroll ${month(r.periodStart)}`} back={{ to: '/payroll', label: 'Payroll' }} subtitle={<Badge code={r.status} />}
      actions={writable && (
        <>
          {r.status === 'DRAFT' && <ConfirmButton action={remove} variant="danger" question="Delete this draft?" confirm="Delete draft">Delete draft</ConfirmButton>}
          {r.status === 'DRAFT' && (
            <ConfirmButton action={post} variant="primary" question={`Post payroll for ${month(r.periodStart)}?`} confirm="Post payroll"
              detail="It can no longer be changed after posting.">Post payroll</ConfirmButton>
          )}
          {r.status === 'POSTED' && <Button variant="primary" onClick={() => setPaying(true)}>Pay wages</Button>}
        </>
      )}>
      <Card>
        <Facts items={[['Number', r.number], ['Gross', money(r.gross)], ['Tax', money(r.tax)], ['Net', money(r.net)], ['Paid on', date(r.paidOn)]]} />
      </Card>
      <Card title="Payslips">
        <Table rows={r.payslips} columns={[
          { label: 'Employee', render: (p) => <><strong>{p.employeeName}</strong> <span className="muted">{p.jobTitle}</span></> },
          { label: 'Days', align: 'right', render: (p) => `${p.employedDays - p.unpaidDays} of ${p.workingDays}` },
          amount('basic', 'Basic'), amount('allowance', 'Allowance'), amount('leaveDeduction', 'Unpaid leave'),
          amount('gross', 'Gross'), amount('tax', 'Tax'), amount('net', 'Net'),
        ]} />
      </Card>
      {paying && (
        <FormModal title="Pay wages" onClose={() => setPaying(false)} submitLabel={`Pay ${money(r.net)}`} success="Wages paid"
          initial={{ date: isoDate(), accountId: cash.at(-1)?.value }} submit={(v) => api.post(`/payroll/${r.id}/pay`, v)}
          fields={[
            { name: 'accountId', label: 'From account', type: 'select', required: true, options: cash },
            { name: 'date', label: 'Date', type: 'date', required: true },
          ]} />
      )}
    </Page>
  )
}
