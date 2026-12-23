import { useState } from 'react'
import { Link } from 'react-router-dom'
import { Bar, BarChart, CartesianGrid, Legend, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts'
import { Table } from '../components/Table'
import { Badge, Button, Card, Loaded, Page } from '../components/ui'
import { month, qty, useMoney } from '../lib/format'
import { useGet } from '../lib/hooks'
import { useSession } from '../lib/session'

const Tile = ({ label, value, note, to, alert }) => (
  <Link className="tile" to={to}>
    <span className="tile-label">{label}</span>
    <span className="tile-value">{value}</span>
    {note && <span className={alert ? 'tile-note alert' : 'tile-note'}>{alert && '⚠ '}{note}</span>}
  </Link>
)

export function Dashboard() {
  const query = useGet('/dashboard')
  const { user } = useSession()
  return (
    <Page title="Dashboard" subtitle={`Signed in as ${user.fullName}`}>
      <Loaded query={query}>{(d) => <Content d={d} />}</Loaded>
    </Page>
  )
}

function Content({ d }) {
  const money = useMoney()
  const { finance: f, sales: s, purchasing: p, inventory: i, hr, crm } = d
  const nothing = !f && !s && !p && !i && !hr && !crm
  if (nothing) return <Card><div className="empty">Choose a page from the menu.</div></Card>
  return (
    <>
      <div className="tiles">
        {s && <Tile label="Invoiced this month" value={money(s.invoicedThisMonth, true)} note={`${money(s.invoicedLastMonth, true)} last month`} to="/invoices" />}
        {f && <Tile label="Cash and bank" value={money(f.cash, true)} to="/reports?report=balance" />}
        {f && <Tile label="Receivables" value={money(f.receivable, true)} alert={f.receivableOverdue > 0}
          note={f.receivableOverdue > 0 ? `${money(f.receivableOverdue, true)} overdue` : 'Nothing overdue'} to="/reports?report=receivables" />}
        {f && <Tile label="Payables" value={money(f.payable, true)} alert={f.payableOverdue > 0}
          note={f.payableOverdue > 0 ? `${money(f.payableOverdue, true)} overdue` : 'Nothing overdue'} to="/reports?report=payables" />}
        {s && <Tile label="Sales orders to ship" value={s.openOrders} note={`Drafts: ${s.draftOrders}`} to="/sales-orders" />}
        {p && <Tile label="Purchase orders to receive" value={p.openOrders} note={`Awaiting approval: ${p.awaitingApproval}`} to="/purchase-orders" />}
        {i && <Tile label="Stock value" value={money(i.value, true)} alert={i.lowStockCount > 0}
          note={i.lowStockCount > 0 ? `Low products: ${i.lowStockCount}` : 'No product is low'} to="/stock" />}
        {crm && <Tile label="Open pipeline" value={money(crm.pipelineValue, true)} note={`Open leads: ${crm.openLeads}`} to="/leads" />}
        {hr && <Tile label="Employees" value={hr.employees} note={`On leave today: ${hr.onLeaveToday}, requests: ${hr.pendingLeave}`} to="/leave" />}
      </div>
      {f && <IncomeChart months={f.months} />}
      <div className="split">
        {s && <TopProducts rows={s.topProducts} />}
        {i && (
          <Card title="Low stock">
            <Table rows={i.lowStock} empty="Every product is above its reorder level" columns={[
              { label: 'Product', render: (r) => <strong>{r.name}</strong> },
              { label: 'On hand', align: 'right', render: (r) => `${qty(r.onHand)} ${r.unit}` },
              { label: 'Reorder at', align: 'right', render: (r) => qty(r.reorderLevel) },
              { label: '', render: (r) => <Badge code="LOW" text={r.onHand > 0 ? 'Low' : 'Out of stock'} /> },
            ]} />
          </Card>
        )}
      </div>
    </>
  )
}

const SERIES = [['income', 'Income', 'var(--series-1)'], ['expenses', 'Expenses', 'var(--series-2)']]

function IncomeChart({ months }) {
  const money = useMoney()
  const [table, setTable] = useState(false)
  const tick = { fill: 'var(--ink-2)', fontSize: 12 }
  return (
    <Card title="Income and expenses, last six months"
      actions={<Button className="btn-small" onClick={() => setTable(!table)}>{table ? 'Show chart' : 'Show table'}</Button>}>
      {table ? (
        <Table rows={months} rowKey={(m) => m.month} columns={[
          { label: 'Month', render: (m) => month(m.month) },
          ...SERIES.map(([key, name]) => ({ label: name, align: 'right', render: (m) => money(m[key]) })),
          { label: 'Result', align: 'right', render: (m) => money(m.income - m.expenses) },
        ]} />
      ) : (
        <div className="chart">
          <ResponsiveContainer width="100%" height="100%">
            <BarChart data={months} barGap={2} maxBarSize={24} margin={{ top: 8, right: 8, bottom: 0, left: 8 }}>
              <CartesianGrid vertical={false} stroke="var(--grid)" />
              <XAxis dataKey="month" tickFormatter={(m) => month(m).split(' ')[0].slice(0, 3)} tick={tick} tickLine={false} axisLine={{ stroke: 'var(--axis)' }} />
              <YAxis tickFormatter={(v) => money(v, true)} tick={tick} tickLine={false} axisLine={false} width={64} />
              <Tooltip isAnimationActive={false} itemSorter={null} cursor={{ fill: 'var(--hover)', stroke: 'none' }} wrapperStyle={{ zIndex: 2 }} labelFormatter={month} formatter={(v, name) => [money(v), name]}
                contentStyle={{ background: 'var(--surface)', border: '1px solid var(--line)', borderRadius: 8 }}
                labelStyle={{ color: 'var(--ink)' }} itemStyle={{ color: 'var(--ink)' }} />
              <Legend align="left" verticalAlign="top" height={32} iconType="square" iconSize={10} itemSorter={null}
                formatter={(name) => <span style={{ color: 'var(--ink-2)' }}>{name}</span>} />
              {SERIES.map(([key, name, color]) => <Bar key={key} dataKey={key} name={name} fill={color} radius={[4, 4, 0, 0]} isAnimationActive={false} />)}
            </BarChart>
          </ResponsiveContainer>
        </div>
      )}
    </Card>
  )
}

function TopProducts({ rows }) {
  const money = useMoney()
  const max = Math.max(...rows.map((r) => r.amount), 1)
  return (
    <Card title="Best sellers, last 90 days">
      {rows.length ? (
        <ul className="bars">
          {rows.map((r) => (
            <li key={r.name} title={`${r.name}: ${money(r.amount)}`}>
              <span className="bar-name">{r.name}</span>
              <span className="bar-track"><span className="bar" style={{ width: `${(r.amount / max) * 100}%` }} /></span>
              <span className="bar-value">{money(r.amount, true)}</span>
            </li>
          ))}
        </ul>
      ) : <div className="empty">Nothing invoiced yet</div>}
    </Card>
  )
}
