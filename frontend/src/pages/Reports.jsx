import { useState } from 'react'
import { useSearchParams } from 'react-router-dom'
import { Table } from '../components/Table'
import { Button, Card, Loaded, Page } from '../components/ui'
import { date, isoDate, useMoney } from '../lib/format'
import { useGet } from '../lib/hooks'

const TABS = {
  income: 'Income statement', balance: 'Balance sheet', trial: 'Trial balance', ledger: 'Account ledger',
  receivables: 'Receivables aging', payables: 'Payables aging',
}

export function Reports() {
  const [params, setParams] = useSearchParams()
  const tab = TABS[params.get('report')] ? params.get('report') : 'income'
  const today = new Date()
  const [from, setFrom] = useState(isoDate(new Date(today.getFullYear(), 0, 1)))
  const [to, setTo] = useState(isoDate(today))
  const usesFrom = tab === 'income' || tab === 'ledger'
  const usesTo = !['receivables', 'payables'].includes(tab)
  const accountId = params.get('account') ?? ''
  const openAccount = (id) => setParams({ report: 'ledger', account: id })
  const valid = to && (!usesFrom || (from && from <= to))

  return (
    <Page title="Reports" actions={<Button onClick={() => window.print()}>Print</Button>}>
      <div className="tabs no-print" role="tablist">
        {Object.entries(TABS).map(([key, name]) => (
          <button key={key} type="button" role="tab" aria-selected={tab === key} onClick={() => setParams({ report: key })}>{name}</button>
        ))}
      </div>
      {usesTo && (
        <div className="toolbar no-print">
          {usesFrom && <label>From <input type="date" value={from} max={to} onChange={(e) => setFrom(e.target.value)} /></label>}
          <label>{usesFrom ? 'To' : 'As of'} <input type="date" value={to} min={usesFrom ? from : undefined} onChange={(e) => setTo(e.target.value)} /></label>
          {tab === 'ledger' && <AccountPicker value={accountId} onChange={openAccount} />}
        </div>
      )}
      {!valid && usesTo ? <Card><div className="empty">Choose a valid period</div></Card> : (
        <>
          {tab === 'income' && <Income from={from} to={to} onAccount={openAccount} />}
          {tab === 'balance' && <Balance asOf={to} onAccount={openAccount} />}
          {tab === 'trial' && <Trial asOf={to} onAccount={openAccount} />}
          {tab === 'ledger' && (accountId ? <Ledger id={accountId} from={from} to={to} /> : <Card><div className="empty">Choose an account</div></Card>)}
          {tab === 'receivables' && <Aging kind="CUSTOMER" />}
          {tab === 'payables' && <Aging kind="SUPPLIER" />}
        </>
      )}
    </Page>
  )
}

function AccountPicker({ value, onChange }) {
  const accounts = useGet('/finance/accounts')
  return (
    <select aria-label="Account" value={value} onChange={(e) => onChange(e.target.value)}>
      <option value="">Choose an account</option>
      {(accounts.data ?? []).map((a) => <option key={a.id} value={a.id}>{a.code} {a.name}</option>)}
    </select>
  )
}

function Section({ title, rows, total, totalLabel, onAccount, extra }) {
  const money = useMoney()
  return (
    <>
      <tr className="section"><th colSpan={2} scope="colgroup">{title}</th></tr>
      {rows.map((r) => (
        <tr key={r.accountId}>
          <td><button type="button" className="link" onClick={() => onAccount(r.accountId)}>{r.code} {r.name}</button></td>
          <td className="right">{money(r.amount)}</td>
        </tr>
      ))}
      {extra}
      <tr className="sum"><td>{totalLabel}</td><td className="right">{money(total)}</td></tr>
    </>
  )
}

const Statement = ({ title, children }) => (
  <Card title={title}><div className="table-wrap statement"><table><tbody>{children}</tbody></table></div></Card>
)

function Income({ from, to, onAccount }) {
  const money = useMoney()
  const query = useGet('/reports/income-statement', { from, to })
  return (
    <Loaded query={query}>
      {(r) => (
        <Statement title={`Income statement, ${date(r.from)} to ${date(r.to)}`}>
          <Section title="Income" rows={r.income} total={r.totalIncome} totalLabel="Total income" onAccount={onAccount} />
          <Section title="Expenses" rows={r.expenses} total={r.totalExpenses} totalLabel="Total expenses" onAccount={onAccount} />
          <tr className="grand"><td>{r.profit < 0 ? 'Loss' : 'Profit'}</td><td className="right">{money(r.profit)}</td></tr>
        </Statement>
      )}
    </Loaded>
  )
}

function Balance({ asOf, onAccount }) {
  const money = useMoney()
  const query = useGet('/reports/balance-sheet', { asOf })
  return (
    <Loaded query={query}>
      {(r) => (
        <Statement title={`Balance sheet as of ${date(r.asOf)}`}>
          <Section title="Assets" rows={r.assets} total={r.totalAssets} totalLabel="Total assets" onAccount={onAccount} />
          <Section title="Liabilities" rows={r.liabilities} total={r.totalLiabilities} totalLabel="Total liabilities" onAccount={onAccount} />
          <Section title="Equity" rows={r.equity} total={r.totalEquity} totalLabel="Total equity" onAccount={onAccount}
            extra={<tr><td>Earnings to date</td><td className="right">{money(r.earnings)}</td></tr>} />
          <tr className="grand"><td>Liabilities and equity</td><td className="right">{money(r.totalLiabilities + r.totalEquity)}</td></tr>
        </Statement>
      )}
    </Loaded>
  )
}

function Trial({ asOf, onAccount }) {
  const money = useMoney()
  const query = useGet('/reports/trial-balance', { asOf })
  return (
    <Loaded query={query}>
      {(r) => (
        <Card title={`Trial balance as of ${date(r.asOf)}`}>
          <Table rows={r.rows} rowKey={(x) => x.accountId} empty="Nothing posted yet"
            columns={[
              { label: 'Account', render: (x) => <button type="button" className="link" onClick={() => onAccount(x.accountId)}>{x.code} {x.name}</button> },
              { label: 'Debit', align: 'right', render: (x) => x.debit > 0 && money(x.debit) },
              { label: 'Credit', align: 'right', render: (x) => x.credit > 0 && money(x.credit) },
            ]}
            foot={<tr><td>Total</td><td className="right">{money(r.totalDebit)}</td><td className="right">{money(r.totalCredit)}</td></tr>} />
        </Card>
      )}
    </Loaded>
  )
}

function Ledger({ id, from, to }) {
  const money = useMoney()
  const query = useGet('/reports/account-ledger', { accountId: id, from, to })
  return (
    <Loaded query={query}>
      {(r) => (
        <Card title={`${r.code} ${r.name}`}>
          <p className="muted">Opening balance {money(r.opening)}, closing balance {money(r.closing)}</p>
          <Table rows={r.rows} rowKey={(_, i) => i} empty="No postings in this period" columns={[
            { label: 'Date', render: (x) => date(x.date) },
            { label: 'Entry', render: (x) => x.entryNumber },
            { label: 'Description', render: (x) => x.description },
            { label: 'Debit', align: 'right', render: (x) => x.debit > 0 && money(x.debit) },
            { label: 'Credit', align: 'right', render: (x) => x.credit > 0 && money(x.credit) },
            { label: 'Balance', align: 'right', render: (x) => money(x.balance) },
          ]} />
        </Card>
      )}
    </Loaded>
  )
}

const BUCKETS = [['current', 'Not due'], ['days30', '1–30 days'], ['days60', '31–60 days'], ['days90', '61–90 days'], ['older', 'Over 90 days'], ['total', 'Total']]

function Aging({ kind }) {
  const money = useMoney()
  const query = useGet('/reports/aging', { kind })
  return (
    <Loaded query={query}>
      {(rows) => (
        <Card title={`${kind === 'CUSTOMER' ? 'Receivables' : 'Payables'} by days overdue, today`}>
          <Table rows={rows} rowKey={(r) => r.partnerId} empty="Nothing is open"
            columns={[
              { label: kind === 'CUSTOMER' ? 'Customer' : 'Supplier', render: (r) => <strong>{r.name}</strong> },
              ...BUCKETS.map(([key, name]) => ({ label: name, align: 'right', render: (r) => (r[key] ? money(r[key]) : '–') })),
            ]}
            foot={<tr><td>Total</td>{BUCKETS.map(([key]) => <td key={key} className="right">{money(rows.reduce((s, r) => s + r[key], 0))}</td>)}</tr>} />
        </Card>
      )}
    </Loaded>
  )
}
